package io.github.isramorantebalrog.qrreader

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Environment
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Recorre la app como un usuario y deja capturas en Pictures/qr-reader. */
@RunWith(AndroidJUnit4::class)
class AppTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)

    @Before
    fun setUp() {
        device.executeShellCommand("pm grant ${app.packageName} ${Manifest.permission.CAMERA}")
        History.get(app).clear()
        updatePrefs().edit().clear().putBoolean("automatic", false).commit()
    }

    private fun updatePrefs() = app.getSharedPreferences("updates", Context.MODE_PRIVATE)

    private fun openApp() =
        app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))

    private fun id(name: String) = By.res(app.packageName, name)
    private fun find(name: String) =
        device.wait(Until.findObject(id(name)), 15_000).also { assertNotNull("No aparece $name", it) }!!

    private fun screenshot(name: String) {
        device.waitForIdle()
        val file = File(app.cacheDir, "$name.png")
        assertTrue(device.takeScreenshot(file))
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$name.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/qr-reader")
        }
        val uri = app.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
        app.contentResolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
    }

    private fun shareImage(name: String) {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$name-${System.nanoTime()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        }
        val uri = app.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
        app.contentResolver.openOutputStream(uri)!!.use { out ->
            instrumentation.context.assets.open("codes/$name.png").use { it.copyTo(out) }
        }
        app.startActivity(
            Intent(app, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("image/png")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION),
        )
    }

    @Test
    fun requestsOnlyCameraAndInternet() {
        val info = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
        val system = info.requestedPermissions.orEmpty().filter { it.startsWith("android.permission.") }
        assertEquals(setOf(Manifest.permission.CAMERA, Manifest.permission.INTERNET), system.toSet())
    }

    @Test
    fun cameraOpens() {
        app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        find("gallery")
        find("hint")
        Thread.sleep(3_000)
        screenshot("1-camara")
        assertEquals(null, device.findObject(id("message")))
    }

    @Test
    fun readsSharedImagesAndKeepsHistory() {
        shareImage("simple")
        assertEquals("github.com", find("title").text)
        screenshot("2-enlace")
        find("close").click()
        assertTrue(device.wait(Until.gone(id("title")), 5_000))

        shareImage("wifi")
        assertEquals("Gym Balrog", find("title").text)
        assertTrue(find("detail").text.contains("pesado123"))
        screenshot("3-wifi")
        device.pressBack()
        assertTrue(device.wait(Until.gone(id("title")), 5_000))

        shareImage("dense")
        find("detail")
        find("primary")
        screenshot("4-texto-largo")
        find("close").click()
        assertTrue(device.wait(Until.gone(id("type")), 5_000))

        // Releer no duplica.
        shareImage("simple")
        find("title")
        find("close").click()
        find("history").click()
        find("list")
        device.wait(Until.hasObject(id("item_title")), 5_000)
        screenshot("5-historial")
        assertEquals(3, device.findObjects(id("item_title")).size)
        assertEquals("github.com", device.findObjects(id("item_title")).first().text)

        device.findObjects(id("item_title"))[2].click()
        assertEquals("Gym Balrog", find("title").text)
    }

    @Test
    fun imageWithoutCodeLetsYouContinue() {
        shareImage("nothing")
        find("gallery")
        Thread.sleep(2_000)
        assertEquals(null, device.findObject(id("panel")))
        shareImage("ean13")
        assertEquals("7501031311309", find("title").text)
    }

    @Test
    fun findsTheLatestPublishedVersion() {
        val latest = Updates.fetchLatest()
        assertNotNull("GitHub no contestó con una versión", latest)
        assertTrue(latest!!, Updates.isNewer(latest, "0.9"))
    }

    @Test
    fun checksOnItsOwnWhenOpened() {
        updatePrefs().edit().clear().commit()
        openApp()
        find("gallery")
        repeat(30) {
            if (updatePrefs().contains("latest")) return
            Thread.sleep(500)
        }
        throw AssertionError("No revisó si hay versión nueva")
    }

    @Test
    fun announcesNewVersionUntilSkipped() {
        updatePrefs().edit().putString("latest", "99.1").commit()
        openApp()
        assertTrue(find("update_text").text.contains("99.1"))
        screenshot("8-version-nueva")
        find("update_close").click()
        assertTrue(device.wait(Until.gone(id("update_text")), 5_000))
        openApp()
        find("gallery")
        Thread.sleep(1_000)
        assertEquals(null, device.findObject(id("update_text")))
        find("about").click()
        assertTrue(device.wait(Until.hasObject(By.checkable(true)), 5_000))
        screenshot("9-acerca-de")
        device.pressBack()
    }
}
