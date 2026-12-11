package br.com.iarobot

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Small offline rules for turning clear first-person statements into editable-by-deletion facts. */
object MemoryLearning {
    data class Fact(val key: String, val value: String)
    data class Catchphrase(val trigger: String, val reply: String)
    private data class FoldedText(val text: String, val originalOffsets: IntArray)

    private val retrievalStopWords = setOf(
        "para", "como", "qual", "quais", "quando", "onde", "porque", "isso", "essa", "esse",
        "uma", "umas", "uns", "que", "com", "dos", "das", "por", "mais", "meu", "minha",
        "seu", "sua", "voce", "voces", "sobre", "quero", "pode", "fazer", "eu", "me", "te",
        "ele", "ela", "eles", "elas", "era", "foi", "ser", "ter", "tem", "tinha", "disse"
    )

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

    fun searchTerms(text: String): Set<String> = normalizePhrase(text).split(' ')
        .filter { it.length >= 3 && it !in retrievalStopWords }.toSet()

    /** Select recent dialogue plus the strongest matching memories from the full retained journal. */
    fun selectRelevantExchanges(
        question: String,
        newestFirst: List<Pair<String, String>>,
        recentCount: Int = 2,
        relevantCount: Int = 2
    ): List<Pair<String, String>> {
        if (newestFirst.isEmpty()) return emptyList()
        val recentLimit = recentCount.coerceIn(0, newestFirst.size)
        val terms = searchTerms(question)
        val selectedIndices = (0 until recentLimit).toMutableSet()
        if (terms.isNotEmpty() && relevantCount > 0) {
            newestFirst.indices.drop(recentLimit)
                .map { index -> index to searchTerms(newestFirst[index].first + " " + newestFirst[index].second).intersect(terms).size }
                .filter { it.second > 0 }
                .sortedWith(compareByDescending<Pair<Int, Int>> { it.second }.thenBy { it.first })
                .take(relevantCount)
                .forEach { selectedIndices += it.first }
        }
        return selectedIndices.sortedDescending().map { newestFirst[it] }
    }

    /** Quote a strongly matched user story for personal-history questions. */
    fun recallStory(question: String, newestFirst: List<Pair<String, String>>, maxChars: Int = 260): String? {
        val normalized = normalizePhrase(question)
        val words = normalized.split(' ').filter { it.isNotBlank() }.toSet()
        val personalWords = setOf("eu", "me", "mim", "meu", "minha", "meus", "minhas", "comigo")
        val questionWords = setOf("qual", "quem", "onde", "quando", "como", "lembra")
        val asksAboutMemory = normalized.contains("o que") || words.any { it in questionWords }
        if (!asksAboutMemory || words.none { it in personalWords }) return null
        val terms = searchTerms(question)
        if (terms.size < 2 || maxChars <= 0) return null
        val candidate = newestFirst.mapIndexedNotNull { index, exchange ->
            val source = exchange.first.trim()
            val sourceNormalized = normalizePhrase(source)
            val sourceStartsWithQuestion = sourceNormalized.startsWith("o que ") ||
                listOf("qual ", "quem ", "onde ", "como ").any(sourceNormalized::startsWith)
            if (source.endsWith("?") || sourceStartsWithQuestion) return@mapIndexedNotNull null
            val matches = searchTerms(source).intersect(terms).size
            if (matches >= 2) Triple(index, source, matches) else null
        }.sortedWith(compareByDescending<Triple<Int, String, Int>> { it.third }.thenBy { it.first })
            .firstOrNull() ?: return null
        val excerpt = excerptAround(candidate.second, terms, maxChars)
        if (excerpt.isBlank()) return null
        return "Achei no nosso diário: “$excerpt”."
    }

    /** Keep the part of a long remembered story that matches the current question. */
    fun excerptAround(text: String, terms: Set<String>, maxChars: Int = 88): String {
        if (maxChars <= 0 || text.isEmpty()) return ""
        if (text.length <= maxChars) return text
        val folded = foldWithOffsets(text)
        val foldedMatchAt = terms.asSequence().filter { it.isNotBlank() }
            .map { normalizePhrase(it) }
            .filter { it.isNotBlank() }
            .map { folded.text.indexOf(it) }
            .filter { it >= 0 }.minOrNull()
        val matchAt = foldedMatchAt?.let { folded.originalOffsets.getOrElse(it) { 0 } } ?: 0
        val contentBudget = (maxChars - 2).coerceAtLeast(1)
        val start = (matchAt - contentBudget / 3).coerceIn(0, (text.length - contentBudget).coerceAtLeast(0))
        val end = (start + contentBudget).coerceAtMost(text.length)
        return (if (start > 0) "…" else "") + text.substring(start, end) + (if (end < text.length) "…" else "")
    }

    private fun foldWithOffsets(text: String): FoldedText {
        val folded = StringBuilder()
        val offsets = mutableListOf<Int>()
        var originalOffset = 0
        while (originalOffset < text.length) {
            val codePoint = text.codePointAt(originalOffset)
            val decomposed = java.text.Normalizer.normalize(
                String(Character.toChars(codePoint)),
                java.text.Normalizer.Form.NFD
            ).lowercase(java.util.Locale.ROOT)
            var decomposedOffset = 0
            while (decomposedOffset < decomposed.length) {
                val decomposedPoint = decomposed.codePointAt(decomposedOffset)
                val type = Character.getType(decomposedPoint)
                if (type != Character.NON_SPACING_MARK.toInt() &&
                    type != Character.COMBINING_SPACING_MARK.toInt() &&
                    type != Character.ENCLOSING_MARK.toInt()
                ) {
                    val chars = String(Character.toChars(decomposedPoint))
                    folded.append(chars)
                    repeat(chars.length) { offsets += originalOffset }
                }
                decomposedOffset += Character.charCount(decomposedPoint)
            }
            originalOffset += Character.charCount(codePoint)
        }
        return FoldedText(folded.toString(), offsets.toIntArray())
    }
}

/** Answers direct personal-fact questions from local memory instead of asking the tiny LLM to recall. */
object MemoryFactAnswers {
    fun answer(question: String, facts: Map<String, String>): String? {
        val q = MemoryLearning.normalizePhrase(question)
        fun fact(key: String) = facts[key]?.takeIf { it.isNotBlank() }

        if ((q.contains("lembra") || q.contains("sabe")) && q.contains("mim")) {
            val details = listOfNotNull(
                fact("nome")?.let { "seu nome é $it" },
                fact("cidade")?.let { "você mora em $it" },
                fact("trabalho")?.let { "você trabalha com $it" },
                fact("gostos")?.let { "você gosta de $it" },
                fact("preferência")?.let { "você prefere $it" },
                fact("mãe")?.let { "sua mãe se chama $it" },
                fact("pai")?.let { "seu pai se chama $it" },
                fact("irmão")?.let { "seu irmão se chama $it" },
                fact("irmã")?.let { "sua irmã se chama $it" },
                fact("filho")?.let { "seu filho se chama $it" },
                fact("filha")?.let { "sua filha se chama $it" },
                fact("parceiro")?.let { "seu parceiro se chama $it" },
                fact("avó")?.let { "sua avó se chama $it" },
                fact("avô")?.let { "seu avô se chama $it" },
                fact("pet")?.let { "seu pet se chama $it" }
            )
            val shortSummary = details.take(8).joinToString(", ").take(320).trimEnd(' ', ',')
            return if (details.isEmpty()) "Ainda não guardei fatos sobre você." else "Lembro que $shortSummary."
        }

        if (q.contains("cidade") && (q.contains("moro") || q.contains("vivo"))) {
            return fact("cidade")?.let { "Você me contou que mora em $it." }
        }
        if (q.contains("onde moro") || q.contains("onde eu moro") || q.contains("onde vivo") || q.contains("onde eu vivo")) {
            return fact("cidade")?.let { "Você me contou que mora em $it." }
        }
        if (q.contains("meu nome") || q.contains("como me chamo") || q.contains("qual nome eu tenho")) {
            return fact("nome")?.let { "Você me contou que seu nome é $it." }
        }

        val relation = listOf(
            "minha mae" to ("mãe" to "Sua mãe"),
            "meu pai" to ("pai" to "Seu pai"),
            "meu irmao" to ("irmão" to "Seu irmão"),
            "minha irma" to ("irmã" to "Sua irmã"),
            "meu filho" to ("filho" to "Seu filho"),
            "minha filha" to ("filha" to "Sua filha"),
            "meu marido" to ("parceiro" to "Seu marido"),
            "minha esposa" to ("parceiro" to "Sua esposa"),
            "meu companheiro" to ("parceiro" to "Seu companheiro"),
            "minha companheira" to ("parceiro" to "Sua companheira"),
            "minha avo" to ("avó" to "Sua avó"),
            "meu avo" to ("avô" to "Seu avô")
        ).firstOrNull { (term, _) -> q.contains(term) }?.second
        if (relation != null && (q.contains("nome") || q.contains("chama") || q.contains("quem e"))) {
            return fact(relation.first)?.let { "${relation.second} se chama $it." }
        }

        if ((q.contains("o que eu gosto") || q.contains("do que eu gosto")) && fact("gostos") != null) {
            return "Você me contou que gosta de ${fact("gostos")}."
        }
        if ((q.contains("o que eu prefiro") || q.contains("qual minha preferencia")) && fact("preferência") != null) {
            return "Você me contou que prefere ${fact("preferência")}."
        }
        if ((q.contains("nome") || q.contains("como se chama") || q.contains("qual o nome")) &&
            (q.contains("pet") || listOf("cachorro", "cachorra", "gato", "gata", "papagaio", "calopsita").any(q::contains))) {
            return fact("pet")?.let { "Seu pet se chama $it." }
        }
        return null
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
                    (previous.split("; ").filter { it.isNotBlank() } + fact.value)
                        .distinctBy { it.lowercase() }.takeLast(5).joinToString("; ").take(240)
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

    /** Deterministic recall for clear questions about facts the person explicitly shared. */
    fun learnedFactReply(question: String): String? {
        val facts = mutableMapOf<String, String>()
        readableDatabase.rawQuery("SELECT fact_key, fact_value FROM memory_facts", null).use { c ->
            while (c.moveToNext()) facts[c.getString(0)] = c.getString(1)
        }
        return MemoryFactAnswers.answer(question, facts)
    }

    /** Return a grounded quote when a personal-history question strongly matches an old user message. */
    fun recalledStoryReply(question: String): String? {
        val rows = mutableListOf<Pair<String, String>>()
        readableDatabase.rawQuery("SELECT question, answer FROM conversations ORDER BY _id DESC LIMIT 1000", null).use { c ->
            while (c.moveToNext()) rows += c.getString(0) to c.getString(1)
        }
        return MemoryLearning.recallStory(question, rows)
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
        readableDatabase.rawQuery("SELECT question, answer FROM conversations ORDER BY _id DESC LIMIT 1000", null).use { c ->
            while (c.moveToNext()) rows += c.getString(0) to c.getString(1)
        }
        val terms = MemoryLearning.searchTerms(question)
        if (rows.isEmpty() && facts.isEmpty() && catchphrases.isEmpty()) return ""
        val selected = MemoryLearning.selectRelevantExchanges(question, rows)
        val rememberedFacts = if (facts.isEmpty()) "" else "Fatos lembrados: " + facts
            .sortedByDescending { (key, value) -> MemoryLearning.searchTerms("$key $value").intersect(terms).size }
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


