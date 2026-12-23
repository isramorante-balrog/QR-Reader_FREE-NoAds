package io.github.isramorantebalrog.qrreader

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ListView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import java.text.DateFormat
import java.util.Date

class HistoryActivity : ComponentActivity() {
    private class Row(val entry: History.Entry, val title: String, val info: String)

    private val history by lazy { History.get(this) }
    private var rows = emptyList<Row>()

    private val adapter = object : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(position: Int) = rows[position]
        override fun getItemId(position: Int) = rows[position].entry.id
        override fun hasStableIds() = true
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = convertView ?: LayoutInflater.from(parent.context).inflate(R.layout.item_history, parent, false)
            view.findViewById<TextView>(R.id.item_title).text = rows[position].title
            view.findViewById<TextView>(R.id.item_info).text = rows[position].info
            return view
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.root)) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.updatePadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }

        findViewById<View>(R.id.back).setOnClickListener { finish() }
        findViewById<View>(R.id.clear).setOnClickListener {
            confirm(R.string.clear_all_question, R.string.clear_all) { history.clear() }
        }
        findViewById<ListView>(R.id.list).apply {
            adapter = this@HistoryActivity.adapter
            setOnItemClickListener { _, _, position, _ ->
                val scan = rows[position].entry.scan
                setResult(RESULT_OK, Intent().putExtra(EXTRA_TEXT, scan.text).putExtra(EXTRA_FORMAT, scan.format))
                finish()
            }
            setOnItemLongClickListener { _, _, position, _ ->
                val id = rows[position].entry.id
                confirm(R.string.delete_question, R.string.delete) { history.delete(id) }
                true
            }
        }
        reload()
    }

    private fun confirm(question: Int, button: Int, change: () -> Unit) {
        AlertDialog.Builder(this)
            .setMessage(question)
            .setPositiveButton(button) { _, _ -> reload(change) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun reload(change: () -> Unit = {}) {
        worker.execute {
            change()
            val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            val loaded = history.all().map {
                val shown = it.scan.present(this)
                Row(it, shown.title.ifEmpty { shown.detail }, "${getString(shown.type)} · ${date.format(Date(it.time))}")
            }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                rows = loaded
                adapter.notifyDataSetChanged()
                findViewById<View>(R.id.empty).visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
                findViewById<View>(R.id.clear).visibility = if (rows.isEmpty()) View.INVISIBLE else View.VISIBLE
            }
        }
    }

    companion object {
        const val EXTRA_TEXT = "text"
        const val EXTRA_FORMAT = "format"
    }
}
