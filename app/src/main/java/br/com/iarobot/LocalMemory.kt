package br.com.iarobot

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Small offline rules for turning clear first-person statements into editable-by-deletion facts. */
object MemoryLearning {
    data class Fact(val key: String, val value: String)
    data class Catchphrase(val trigger: String, val reply: String)

    private val patterns = listOf(
        "nome" to Regex("(?i)(?:meu nome é|me chamo)\\s+([^,;.!?\\n]{2,64})"),
        "cidade" to Regex("(?i)(?:eu moro em|moro em|eu vivo em|vivo em)\\s+([^,;.!?\\n]{2,80})"),
        "trabalho" to Regex("(?i)(?:eu trabalho como|trabalho como|eu trabalho em|trabalho em)\\s+([^,;.!?\\n]{2,80})"),
        "gostos" to Regex("(?i)(?:eu gosto de|gosto de|eu adoro|adoro)\\s+([^,;.!?\\n]{2,96})"),
        "preferência" to Regex("(?i)(?:eu prefiro|prefiro)\\s+([^,;.!?\\n]{2,96})"),
        "pet" to Regex("(?i)(?:meu|minha) (?:cachorro|cachorra|gato|gata|pet|papagaio|calopsita) (?:se chama|chama)\\s+([^,;.!?\\n]{2,64})"),
        "mãe" to Regex("(?i)minha mãe (?:se chama|chama|é)\\s+([^,;.!?\\n]{2,64})"),
        "pai" to Regex("(?i)meu pai (?:se chama|chama|é)\\s+([^,;.!?\\n]{2,64})"),
        "irmão" to Regex("(?i)meu irmão (?:se chama|chama|é)\\s+([^,;.!?\\n]{2,64})"),
        "irmã" to Regex("(?i)minha irmã (?:se chama|chama|é)\\s+([^,;.!?\\n]{2,64})"),
        "filho" to Regex("(?i)meu filho (?:se chama|chama|é)\\s+([^,;.!?\\n]{2,64})"),
        "filha" to Regex("(?i)minha filha (?:se chama|chama|é)\\s+([^,;.!?\\n]{2,64})"),
        "parceiro" to Regex("(?i)(?:meu marido|minha esposa|minha companheira|meu companheiro) (?:se chama|chama|é)\\s+([^,;.!?\\n]{2,64})"),
        "avó" to Regex("(?i)minha avó (?:se chama|chama|é)\\s+([^,;.!?\\n]{2,64})"),
        "avô" to Regex("(?i)meu avô (?:se chama|chama|é)\\s+([^,;.!?\\n]{2,64})")
    )
    private val catchphrasePattern = Regex(
        "(?i)(?:quando|se) eu (?:disser|falar)\\s+['\"“]?([^,'\".!?\\n]{2,80})['\"”]?\\s*,?\\s*(?:você\\s+)?(?:responda(?:\\s+com)?|diga|fale)\\s+['\"“]?([^.!?\\n]{1,120})"
    )

    fun extract(text: String): List<Fact> = patterns.mapNotNull { (key, regex) ->
        regex.find(text)?.groupValues?.getOrNull(1)?.trim(' ', ',', ':', ';', '!', '?', '.')
            ?.takeIf { it.length >= 2 }
            ?.let { Fact(key, it.take(96)) }
    }

    fun extractCatchphrase(text: String): Catchphrase? = catchphrasePattern.find(text)?.let { match ->
        val trigger = match.groupValues[1].trim(' ', '\'', '"', '“', '”', ',', ':', ';')
        val reply = match.groupValues[2].trim(' ', '\'', '"', '“', '”', ',', ':', ';', '.')
        if (trigger.length < 2 || normalizePhrase(trigger).isBlank() || reply.isBlank()) null
        else Catchphrase(trigger.take(80), reply.take(120))
    }

    fun normalizePhrase(text: String): String = java.text.Normalizer.normalize(text.lowercase(java.util.Locale.ROOT), java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()

    /** Keep the part of a long remembered story that matches the current question. */
    fun excerptAround(text: String, terms: Set<String>, maxChars: Int = 88): String {
        if (maxChars <= 0 || text.isEmpty()) return ""
        if (text.length <= maxChars) return text
        val matchAt = terms.asSequence().filter { it.isNotBlank() }
            .map { text.indexOf(it, ignoreCase = true) }.filter { it >= 0 }.minOrNull() ?: 0
        val contentBudget = (maxChars - 2).coerceAtLeast(1)
        val start = (matchAt - contentBudget / 3).coerceIn(0, (text.length - contentBudget).coerceAtLeast(0))
        val end = (start + contentBudget).coerceAtMost(text.length)
        return (if (start > 0) "…" else "") + text.substring(start, end) + (if (end < text.length) "…" else "")
    }
}

/** Keeps a small, searchable conversation journal on this device only. */
class LocalMemory(context: Context) : SQLiteOpenHelper(context, "robot-memory.db", null, 3) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE conversations (_id INTEGER PRIMARY KEY AUTOINCREMENT, question TEXT NOT NULL, answer TEXT NOT NULL, created INTEGER NOT NULL)")
        createFactsTable(db)
        createCatchphrasesTable(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createFactsTable(db)
        if (oldVersion < 3) createCatchphrasesTable(db)
    }

    private fun createFactsTable(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS memory_facts (fact_key TEXT PRIMARY KEY, fact_value TEXT NOT NULL, updated INTEGER NOT NULL)")
    }

    private fun createCatchphrasesTable(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS memory_catchphrases (trigger_key TEXT PRIMARY KEY, trigger_text TEXT NOT NULL, reply_text TEXT NOT NULL, updated INTEGER NOT NULL)")
    }

    fun remember(question: String, answer: String) {
        writableDatabase.beginTransaction()
        try {
            writableDatabase.execSQL(
                "INSERT INTO conversations(question, answer, created) VALUES(?, ?, ?)",
                arrayOf(question.take(2_000), answer.take(600), System.currentTimeMillis())
            )
            MemoryLearning.extract(question).forEach { fact ->
                val value = if (fact.key == "gostos") {
                    val previous = writableDatabase.rawQuery(
                        "SELECT fact_value FROM memory_facts WHERE fact_key=?", arrayOf(fact.key)
                    ).use { c -> if (c.moveToFirst()) c.getString(0) else "" }
                    (previous.split("; ") + fact.value).distinctBy { it.lowercase() }.takeLast(5).joinToString("; ").take(240)
                } else fact.value
                writableDatabase.execSQL(
                    "INSERT OR REPLACE INTO memory_facts(fact_key, fact_value, updated) VALUES(?, ?, ?)",
                    arrayOf(fact.key, value, System.currentTimeMillis())
                )
            }
            MemoryLearning.extractCatchphrase(question)?.let { phrase ->
                writableDatabase.execSQL(
                    "INSERT OR REPLACE INTO memory_catchphrases(trigger_key, trigger_text, reply_text, updated) VALUES(?, ?, ?, ?)",
                    arrayOf(MemoryLearning.normalizePhrase(phrase.trigger), phrase.trigger, phrase.reply, System.currentTimeMillis())
                )
            }
            // A longer local journal gives the robot room to remember life stories instead of only a short recent chat.
            writableDatabase.execSQL("DELETE FROM conversations WHERE _id NOT IN (SELECT _id FROM conversations ORDER BY _id DESC LIMIT 1000)")
            writableDatabase.setTransactionSuccessful()
        } finally { writableDatabase.endTransaction() }
    }

    /** Exact normalized phrase matching avoids surprising replies to unrelated sentences. */
    fun learnedCatchphraseReply(question: String): String? {
        val key = MemoryLearning.normalizePhrase(question)
        if (key.isBlank()) return null
        readableDatabase.rawQuery(
            "SELECT reply_text FROM memory_catchphrases WHERE trigger_key=? LIMIT 1", arrayOf(key)
        ).use { c -> return if (c.moveToFirst()) c.getString(0) else null }
    }

    /** Return a few recent or keyword-relevant exchanges, bounded for the small on-device model. */
    fun contextFor(question: String, maxChars: Int = 420): String {
        val facts = mutableListOf<Pair<String, String>>()
        readableDatabase.rawQuery("SELECT fact_key, fact_value FROM memory_facts ORDER BY updated DESC LIMIT 32", null).use { c ->
            while (c.moveToNext()) facts += c.getString(0) to c.getString(1)
        }
        val catchphrases = mutableListOf<String>()
        readableDatabase.rawQuery("SELECT trigger_text, reply_text FROM memory_catchphrases ORDER BY updated DESC LIMIT 3", null).use { c ->
            while (c.moveToNext()) catchphrases += "${c.getString(0)} → ${c.getString(1)}"
        }
        val rows = mutableListOf<Pair<String, String>>()
        readableDatabase.rawQuery("SELECT question, answer FROM conversations ORDER BY _id DESC LIMIT 500", null).use { c ->
            while (c.moveToNext()) rows += c.getString(0) to c.getString(1)
        }
        val stop = setOf("para", "como", "qual", "quais", "quando", "onde", "porque", "isso", "essa", "esse", "uma", "umas", "uns", "que", "com", "dos", "das", "por", "mais", "meu", "minha", "seu", "sua", "voce", "voces", "sobre", "quero", "pode", "fazer")
        fun words(text: String) = Regex("[\\p{L}\\p{N}]{3,}").findAll(text.lowercase())
            .map { it.value }.filterNot { it in stop }.toSet()
        val terms = words(question)
        if (rows.isEmpty() && facts.isEmpty() && catchphrases.isEmpty()) return ""
        val recent = rows.take(2)
        val relevant = if (terms.isEmpty()) emptyList() else rows.drop(2)
            .mapIndexed { index, row -> row to (words(row.first + " " + row.second).intersect(terms).size * 100 - index) }
            .filter { it.second > 0 }.sortedByDescending { it.second }.take(2).map { it.first }
        val selected = (relevant + recent).distinct().reversed()
        val rememberedFacts = if (facts.isEmpty()) "" else "Fatos lembrados: " + facts
            .sortedByDescending { (key, value) -> words("$key $value").intersect(terms).size }
            .take(3).joinToString("; ") { (key, value) -> "$key: $value".take(80) }.take(240)
        val rememberedCatchphrases = if (catchphrases.isEmpty()) "" else "Bordões aprendidos: " + catchphrases.joinToString("; ").take(140)
        val remembered = listOf(rememberedFacts, rememberedCatchphrases).filter { it.isNotBlank() }.joinToString("\n")
        val exchanges = selected.joinToString("\n") { (q, a) ->
            "Pessoa: ${MemoryLearning.excerptAround(q, terms)}\nNilo: ${MemoryLearning.excerptAround(a, terms)}"
        }
        if (remembered.isBlank()) return exchanges.takeLast(maxChars)
        if (exchanges.isBlank()) return remembered.take(maxChars)
        val exchangeBudget = (maxChars - remembered.length - 1).coerceAtLeast(80)
        return "$remembered\n${exchanges.takeLast(exchangeBudget)}"
    }

    fun clearAll() {
        writableDatabase.beginTransaction()
        try {
            writableDatabase.delete("conversations", null, null)
            writableDatabase.delete("memory_facts", null, null)
            writableDatabase.delete("memory_catchphrases", null, null)
            writableDatabase.setTransactionSuccessful()
        } finally { writableDatabase.endTransaction() }
    }

    /** A user-facing view of durable facts and learned catchphrases; raw conversations stay private. */
    fun learnedSummary(): String {
        val facts = mutableListOf<String>()
        readableDatabase.rawQuery("SELECT fact_key, fact_value FROM memory_facts ORDER BY updated DESC LIMIT 12", null).use { c ->
            while (c.moveToNext()) facts += "• ${c.getString(0)}: ${c.getString(1)}"
        }
        val catchphrases = mutableListOf<String>()
        readableDatabase.rawQuery("SELECT trigger_text, reply_text FROM memory_catchphrases ORDER BY updated DESC LIMIT 12", null).use { c ->
            while (c.moveToNext()) catchphrases += "• ‘${c.getString(0)}’ → ‘${c.getString(1)}’"
        }
        val conversationCount = readableDatabase.rawQuery("SELECT COUNT(*) FROM conversations", null).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
        val sections = listOfNotNull(
            "Diário local: $conversationCount conversa(s) guardada(s).",
            facts.takeIf { it.isNotEmpty() }?.joinToString("\n", prefix = "Fatos que aprendi:\n"),
            catchphrases.takeIf { it.isNotEmpty() }?.joinToString("\n", prefix = "Bordões:\n")
        )
        return if (facts.isEmpty() && catchphrases.isEmpty() && conversationCount == 0) {
            "Ainda não guardei fatos nem bordões. As conversas do modo IA ficam só neste aparelho."
        } else sections.joinToString("\n\n")
    }
}
