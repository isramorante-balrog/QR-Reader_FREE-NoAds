package io.github.isramorantebalrog.qrreader

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageProxy
import androidx.camera.core.TorchState
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import java.io.IOException
import java.util.concurrent.ExecutionException

class MainActivity : ComponentActivity() {
    private var camera: LifecycleCameraController? = null
    private var shown: Scan? = null
    private val updates by lazy { Updates(this) }

    /** Mientras hay un resultado o una imagen en proceso, los cuadros de la cámara se ignoran. */
    @Volatile
    private var paused = false

    // Solo desde worker: evita que el código recién cerrado vuelva a saltar mientras sigue enfrente.
    private var lastText: String? = null
    private var lastSeen = 0L

    private val panel by lazy { findViewById<View>(R.id.panel) }
    private val closePanel = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = hideResult()
    }

    private val askCamera = registerForActivityResult(RequestPermission()) { granted ->
        if (granted) startCamera() else showPermissionMessage()
    }
    private val pickImage = registerForActivityResult(PickVisualMedia()) { uri -> uri?.let(::readImage) }
    private val openHistory = registerForActivityResult(StartActivityForResult()) { result ->
        val text = result.data?.getStringExtra(HistoryActivity.EXTRA_TEXT) ?: return@registerForActivityResult
        showResult(Scan(text, result.data?.getStringExtra(HistoryActivity.EXTRA_FORMAT).orEmpty()))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        applyInsets()
        worker.execute { scanner } // Carga el lector nativo mientras abre la cámara.

        findViewById<View>(R.id.gallery).setOnClickListener {
            pickImage.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
        }
        findViewById<View>(R.id.history).setOnClickListener {
            openHistory.launch(Intent(this, HistoryActivity::class.java))
        }
        findViewById<View>(R.id.torch).setOnClickListener {
            camera?.let { it.enableTorch(it.torchState.value != TorchState.ON) }
        }
        findViewById<View>(R.id.about).setOnClickListener { showAbout() }
        findViewById<View>(R.id.update).setOnClickListener { openDownloads() }
        findViewById<View>(R.id.update_close).setOnClickListener {
            updates.pending?.let(updates::dismiss)
            showUpdate()
        }
        findViewById<View>(R.id.scrim).setOnClickListener { hideResult() }
        findViewById<View>(R.id.close).setOnClickListener { hideResult() }
        onBackPressedDispatcher.addCallback(this, closePanel)

        val restored = savedInstanceState?.getString(STATE_TEXT)
        when {
            restored != null -> showResult(Scan(restored, savedInstanceState.getString(STATE_FORMAT).orEmpty()))
            savedInstanceState == null -> readShared(intent)
        }
        if (hasCameraPermission()) startCamera()
        else if (savedInstanceState == null && !isShare(intent)) askCamera.launch(Manifest.permission.CAMERA)
        else showPermissionMessage()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readShared(intent)
    }

    override fun onStart() {
        super.onStart()
        // El permiso pudo cambiar en Ajustes.
        if (camera == null && hasCameraPermission()) startCamera()
        showUpdate()
        updates.checkDaily { runOnUiThread { if (!isDestroyed) showUpdate() } }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        shown?.let {
            // Un Bundle tiene tope de tamaño, pero ningún código llega a 8 KB.
            outState.putString(STATE_TEXT, it.text)
            outState.putString(STATE_FORMAT, it.format)
        }
    }

    override fun onDestroy() {
        camera?.unbind()
        super.onDestroy()
    }

    // --- Cámara ---

    private fun hasCameraPermission() =
        checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun startCamera() {
        if (camera != null) return
        findViewById<View>(R.id.message).isVisible = false
        setGuideVisible(true)
        val controller = LifecycleCameraController(this)
        camera = controller
        controller.setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
        controller.imageAnalysisResolutionSelector = ResolutionSelector.Builder()
            .setResolutionStrategy(
                ResolutionStrategy(
                    android.util.Size(1920, 1080),
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER,
                ),
            ).build()
        controller.setImageAnalysisAnalyzer(worker, ::analyze)
        findViewById<PreviewView>(R.id.preview).controller = controller
        controller.initializationFuture.addListener({
            if (isDestroyed || camera !== controller) return@addListener
            try {
                controller.initializationFuture.get()
                if (!controller.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                    controller.cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA
                }
                controller.bindToLifecycle(this)
                val torch = findViewById<View>(R.id.torch)
                torch.visibility = if (controller.cameraInfo?.hasFlashUnit() == true) View.VISIBLE else View.INVISIBLE
                controller.torchState.observe(this) { torch.isActivated = it == TorchState.ON }
            } catch (_: ExecutionException) {
                showCameraError()
            } catch (_: IllegalStateException) {
                showCameraError()
            } catch (_: IllegalArgumentException) {
                showCameraError()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun analyze(image: ImageProxy) {
        val scan = image.use { if (paused) null else scanner.read(it) } ?: return
        val now = SystemClock.elapsedRealtime()
        val repeated = scan.text == lastText && now - lastSeen < REPEAT_MILLIS
        lastText = scan.text
        lastSeen = now
        if (repeated) return
        paused = true
        runOnUiThread { if (!isDestroyed) onRead(scan) }
    }

    private fun showCameraError() {
        camera?.unbind()
        camera = null
        showMessage(R.string.camera_error, R.string.retry) { startCamera() }
    }

    private fun showPermissionMessage() {
        val canAsk = shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)
        showMessage(R.string.camera_needed, if (canAsk) R.string.allow_camera else R.string.open_settings) {
            if (canAsk) askCamera.launch(Manifest.permission.CAMERA)
            else launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
        }
    }

    private fun showMessage(text: Int, button: Int, action: () -> Unit) {
        setGuideVisible(false)
        findViewById<TextView>(R.id.message_text).setText(text)
        findViewById<Button>(R.id.message_button).apply {
            setText(button)
            setOnClickListener { action() }
        }
        findViewById<View>(R.id.message).isVisible = true
    }

    private fun setGuideVisible(visible: Boolean) {
        findViewById<View>(R.id.overlay).isVisible = visible
        findViewById<View>(R.id.hint).isVisible = visible
    }

    // --- Imágenes ---

    private fun isShare(intent: Intent) = intent.action == Intent.ACTION_SEND

    private fun readShared(intent: Intent) {
        if (!isShare(intent)) return
        val uri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        if (uri?.scheme == "content") readImage(uri) else toast(R.string.image_error)
    }

    private fun readImage(uri: Uri) {
        hideResult()
        worker.execute {
            paused = true
            val found = try {
                scanner.read(contentResolver, uri)
            } catch (_: IOException) {
                null
            } catch (_: SecurityException) {
                null
            } catch (_: OutOfMemoryError) {
                null
            }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                when (found?.size) {
                    null -> resumeWith(R.string.image_error)
                    0 -> resumeWith(R.string.no_code_in_image)
                    1 -> onRead(found[0])
                    else -> choose(found)
                }
            }
        }
    }

    private fun resumeWith(message: Int) {
        paused = false
        toast(message)
    }

    private fun choose(found: List<Scan>) {
        val labels = found.map { scan -> scan.present(this).let { it.title.ifEmpty { it.detail } } }
        AlertDialog.Builder(this)
            .setTitle(R.string.choose_code)
            .setItems(labels.toTypedArray()) { _, index -> onRead(found[index]) }
            .setOnCancelListener { paused = false }
            .show()
    }

    // --- Resultado ---

    private fun onRead(scan: Scan) {
        val history = History.get(this)
        worker.execute { history.add(scan) }
        panel.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        showResult(scan)
    }

    private fun showResult(scan: Scan) {
        paused = true
        shown = scan
        val p = scan.present(this)
        fun text(id: Int, value: String) = findViewById<TextView>(id).apply {
            text = value
            isVisible = value.isNotEmpty()
        }
        text(R.id.type, getString(p.type))
        text(R.id.title, p.title)
        text(R.id.detail, p.detail)
        text(R.id.warning, p.warning?.let(::getString).orEmpty())
        findViewById<Button>(R.id.primary).apply {
            setText(p.actionLabel)
            setOnClickListener { p.action(this@MainActivity) }
        }
        findViewById<Button>(R.id.copy).apply {
            setText(p.copyLabel)
            setOnClickListener { copy(p.copyText, p.isSecret) }
        }
        findViewById<View>(R.id.share).setOnClickListener {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, scan.text)
            launch(Intent.createChooser(send, null))
        }
        (findViewById<View>(R.id.title).parent.parent as ScrollView).scrollTo(0, 0)

        findViewById<View>(R.id.scrim).isVisible = true
        panel.isVisible = true
        panel.translationY = 120 * resources.displayMetrics.density
        panel.alpha = 0f
        panel.animate().translationY(0f).alpha(1f).setDuration(150).start()
        ViewCompat.setAccessibilityPaneTitle(panel, getString(p.type))
        closePanel.isEnabled = true
    }

    private fun hideResult() {
        if (shown == null) return
        shown = null
        closePanel.isEnabled = false
        panel.isVisible = false
        findViewById<View>(R.id.scrim).isVisible = false
        worker.execute {
            lastSeen = SystemClock.elapsedRealtime()
            paused = false
        }
    }

    // --- Versiones nuevas ---

    private fun showUpdate() {
        val version = updates.pending
        findViewById<View>(R.id.update).isVisible = version != null
        if (version != null) {
            findViewById<TextView>(R.id.update_text).text = getString(R.string.update_available, version)
        }
    }

    private fun openDownloads() = launch(Intent(Intent.ACTION_VIEW, Updates.PAGE.toUri()))

    private fun showAbout() {
        AlertDialog.Builder(this)
            .setTitle("${getString(R.string.app_name)} ${updates.installed}")
            .setMultiChoiceItems(arrayOf(getString(R.string.update_automatic)), booleanArrayOf(updates.automatic)) { _, _, on ->
                updates.automatic = on
            }
            .setPositiveButton(R.string.close, null)
            .setNeutralButton(R.string.update_check) { _, _ -> checkNow() }
            .show()
    }

    private fun checkNow() = updates.check { latest ->
        runOnUiThread {
            if (isDestroyed) return@runOnUiThread
            when {
                latest == null -> toast(R.string.update_failed)
                Updates.isNewer(latest, updates.installed) -> openDownloads()
                else -> toast(R.string.update_none)
            }
        }
    }

    private fun toast(message: Int) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    private fun applyInsets() {
        val pad = (20 * resources.displayMetrics.density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.root)) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            findViewById<View>(R.id.controls).updatePadding(bars.left, bars.top, bars.right, bars.bottom)
            panel.updatePadding(pad + bars.left, pad / 2, pad + bars.right, pad + bars.bottom)
            panel.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin = bars.top + 2 * pad }
            WindowInsetsCompat.CONSUMED
        }
    }

    private companion object {
        const val STATE_TEXT = "text"
        const val STATE_FORMAT = "format"
        const val REPEAT_MILLIS = 1500L
    }
}
