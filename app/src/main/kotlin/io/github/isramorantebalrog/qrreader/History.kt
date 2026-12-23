package io.github.isramorantebalrog.qrreader

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Historial local, sin límite. Releer un código lo sube al principio en vez de duplicarlo. */
class History private constructor(context: Context) : SQLiteOpenHelper(context, "history.db", null, 1) {
    data class Entry(val id: Long, val scan: Scan, val time: Long)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE scan (id INTEGER PRIMARY KEY, text TEXT NOT NULL UNIQUE, format TEXT NOT NULL, time INTEGER NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun add(scan: Scan) {
        val values = ContentValues().apply {
            put("text", scan.text)
            put("format", scan.format)
            put("time", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("scan", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun all(): List<Entry> =
        readableDatabase.rawQuery("SELECT id, text, format, time FROM scan ORDER BY time DESC, id DESC", null).use { c ->
            List(c.count) {
                c.moveToNext()
                Entry(c.getLong(0), Scan(c.getString(1), c.getString(2)), c.getLong(3))
            }
        }

    fun delete(id: Long) {
        writableDatabase.delete("scan", "id = ?", arrayOf(id.toString()))
    }

    fun clear() {
        writableDatabase.delete("scan", null, null)
    }

    companion object {
        @Volatile
        private var instance: History? = null

        fun get(context: Context): History = instance ?: synchronized(this) {
            instance ?: History(context.applicationContext).also { instance = it }
        }
    }
}
