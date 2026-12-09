package br.com.iarobot

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Keeps a small, searchable conversation journal on this device only. */
class LocalMemory(context: Context) : SQLiteOpenHelper(context, "robot-memory.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE conversations (_id INTEGER PRIMARY KEY AUTOINCREMENT, question TEXT NOT NULL, answer TEXT NOT NULL, created INTEGER NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun remember(question: String, answer: String) {
        writableDatabase.beginTransaction()
        try {
            writableDatabase.execSQL(
                "INSERT INTO conversations(question, answer, created) VALUES(?, ?, ?)",
                arrayOf(question.take(480), answer.take(480), System.currentTimeMillis())
            )
            writableDatabase.execSQL("DELETE FROM conversations WHERE _id NOT IN (SELECT _id FROM conversations ORDER BY _id DESC LIMIT 200)")
            writableDatabase.setTransactionSuccessful()
        } finally { writableDatabase.endTransaction() }
    }

    /** Return a few recent or keyword-relevant exchanges, bounded for the small on-device model. */
    fun contextFor(question: String, maxChars: Int = 320): String {
        val rows = mutableListOf<Pair<String, String>>()
        readableDatabase.rawQuery("SELECT question, answer FROM conversations ORDER BY _id DESC LIMIT 40", null).use { c ->
            while (c.moveToNext()) rows += c.getString(0) to c.getString(1)
        }
        if (rows.isEmpty()) return ""
        val stop = setOf("para", "como", "qual", "quais", "quando", "onde", "porque", "isso", "essa", "esse", "uma", "umas", "uns", "que", "com", "dos", "das", "por", "mais", "meu", "minha", "seu", "sua", "voce", "voces", "sobre", "quero", "pode", "fazer")
        fun words(text: String) = Regex("[\\p{L}\\p{N}]{3,}").findAll(text.lowercase())
            .map { it.value }.filterNot { it in stop }.toSet()
        val terms = words(question)
        val recent = rows.take(2)
        val relevant = if (terms.isEmpty()) emptyList() else rows.drop(2)
            .mapIndexed { index, row -> row to (words(row.first + " " + row.second).intersect(terms).size * 100 - index) }
            .filter { it.second > 0 }.sortedByDescending { it.second }.take(2).map { it.first }
        val selected = (relevant + recent).distinct().reversed()
        return selected.joinToString("\n") { (q, a) -> "Pessoa: ${q.take(100)}\nNilo: ${a.take(100)}" }.takeLast(maxChars)
    }

    fun clearAll() = writableDatabase.delete("conversations", null, null)
}
