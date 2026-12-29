package dev.minimal.launcher.data

import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One unlock question: a card from your AnkiDroid deck, multiple choice. [anki] set = due today, the answer is saved. */
sealed interface Question {
    data class Word(val prompt: String, val options: List<String>, val correct: Int, val anki: AnkiCard? = null, val reverse: Boolean = false) : Question
}

data class AnkiCard(val noteId: Long, val ord: Int)

object Challenge {
    // ---------- daily overrun counter ----------
    private fun today() = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())

    /** How many times today the time limit ran out for this app. */
    fun overrunsToday(pkg: String): Int {
        val v = Store.overruns[pkg] ?: return 0
        val (day, n) = v.split(':').let { it[0] to (it.getOrNull(1)?.toIntOrNull() ?: 0) }
        return if (day == today()) n else 0
    }

    fun addOverrun(pkg: String) {
        Store.overruns = Store.overruns + (pkg to "${today()}:${overrunsToday(pkg) + 1}")
    }

    /** Questions to answer before this app opens now; 0 = no challenge. */
    fun questionsFor(pkg: String): Int {
        if (!Store.challengeOn) return 0
        val n = overrunsToday(pkg)
        return if (n == 0) 0 else (n * Store.challengeStep).coerceAtMost(20)
    }

    // ---------- words: AnkiDroid, else the built-in list ----------
    const val ANKI_PKG = "com.ichi2.anki"
    const val ANKI_PERMISSION = "com.ichi2.anki.permission.READ_WRITE_DATABASE"
    private val base = Uri.parse("content://com.ichi2.anki.flashcards")

    fun ankiInstalled(ctx: Context) = try { ctx.packageManager.getPackageInfo(ANKI_PKG, 0); true } catch (e: Exception) { false }
    fun ankiAllowed(ctx: Context) = ContextCompat.checkSelfPermission(ctx, ANKI_PERMISSION) == PackageManager.PERMISSION_GRANTED

    data class Deck(val id: Long, val name: String)

    fun ankiDecks(ctx: Context): List<Deck> = try {
        ctx.contentResolver.query(Uri.withAppendedPath(base, "decks"), arrayOf("deck_id", "deck_name"), null, null, null)?.use { c ->
            buildList { while (c.moveToNext()) add(Deck(c.getLong(0), c.getString(1))) }
        }?.sortedBy { it.name.lowercase() } ?: emptyList()
    } catch (e: Exception) { emptyList() }

    private fun clean(html: String): String = html
        .replace(Regex("(?is)<(style|script)[^>]*>.*?</\\1>"), " ")
        .replace(Regex("(?i)<br\\s*/?>|</div>|</p>"), "\n")
        .replace(Regex("<[^>]+>"), " ")
        .replace(Regex("\\[sound:[^]]*]"), " ")
        .replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'")
        .lines().map { it.trim().replace(Regex("\\s+"), " ") }.filter { it.isNotEmpty() }.joinToString("\n")
        .take(1000)

    private val labelLine = Regex("^(перевод|translation|meaning|значение|definition|определение)\\s*(?::\\s*(.*))?$", RegexOption.IGNORE_CASE)

    /**
     * The short meaning out of a rich card back ("Перевод:\nдостигать\nИспользование:…" → "достигать").
     * Falls back to the first line that isn't a bare "Label:".
     */
    fun shortMeaning(text: String): String {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        lines.forEachIndexed { i, l ->
            labelLine.find(l)?.let { m ->
                val inline = m.groupValues[2].trim()
                return (inline.ifEmpty { lines.getOrNull(i + 1) ?: "" }).take(90)
            }
        }
        return (lines.firstOrNull { !it.endsWith(":") } ?: lines.firstOrNull() ?: "").take(90)
    }

    /** Front of the card: the word line(s), kept short. */
    private fun shortPrompt(text: String) = text.lines().take(2).joinToString("\n").take(80)

    private fun card(ctx: Context, noteId: Long, ord: Int): Pair<String, String>? = try {
        ctx.contentResolver.query(Uri.withAppendedPath(base, "notes/$noteId/cards/$ord"), arrayOf("question_simple", "answer_pure"), null, null, null)?.use { c ->
            if (c.moveToFirst()) clean(c.getString(0) ?: "") to clean(c.getString(1) ?: "") else null
        }
    } catch (e: Exception) { null }

    /** A note of the deck: id, English side (word + transcription line), Russian side (short meaning). */
    private data class Note(val id: Long, val front: String, val back: String)

    private fun cyrillic(s: String) = s.count { it in 'а'..'я' || it in 'А'..'Я' || it == 'ё' } > s.count { it in 'a'..'z' || it in 'A'..'Z' }

    /** Cards whose front is the Russian side (reversed templates) are turned so front = English. */
    private fun oriented(front: String, back: String) = if (cyrillic(front) && !cyrillic(back)) back to front else front to back

    private fun deckNotes(ctx: Context, deck: String, limit: Int = 300): List<Note> = try {
        ctx.contentResolver.query(Uri.withAppendedPath(base, "notes"), arrayOf("_id", "flds"), "deck:\"$deck\"", null, null)?.use { c ->
            val out = ArrayList<Note>()
            while (c.moveToNext() && out.size < limit * 3) {
                val f = (c.getString(1) ?: "").split('\u001f')
                val (fr, bk) = oriented(clean(f.getOrNull(0) ?: ""), clean(f.getOrNull(1) ?: ""))
                val front = shortPrompt(fr); val back = shortMeaning(bk)
                if (front.isNotBlank() && back.isNotBlank()) out += Note(c.getLong(0), front, back)
            }
            out.shuffled().take(limit)
        } ?: emptyList()
    } catch (e: Exception) { emptyList() }

    /** Up to [n] word questions: cards due today in the chosen AnkiDroid deck, then practice from the deck. */
    fun ankiQuestions(ctx: Context, n: Int): List<Question.Word> {
        if (!ankiInstalled(ctx) || !ankiAllowed(ctx) || Store.ankiDeckId == 0L) return emptyList()
        if (n <= 0) return emptyList()
        val due = try {
            ctx.contentResolver.query(Uri.withAppendedPath(base, "schedule"), arrayOf("note_id", "ord"),
                "limit=?,deckID=?", arrayOf(n.toString(), Store.ankiDeckId.toString()), null)?.use { c ->
                buildList { while (c.moveToNext()) add(AnkiCard(c.getLong(0), c.getInt(1))) }
            } ?: emptyList()
        } catch (e: Exception) { emptyList() }
        val notes = deckNotes(ctx, Store.ankiDeckName)
        val fromDue = due.mapNotNull { ac ->
            val (qRaw, aRaw) = card(ctx, ac.noteId, ac.ord) ?: return@mapNotNull null
            val (fr, bk) = oriented(qRaw, aRaw)
            ask(shortPrompt(fr), shortMeaning(bk), ac.noteId, notes, ac)
        }
        if (fromDue.size >= n || notes.size < 4) return fromDue
        // Not enough cards due today: other cards of the same deck, as practice that doesn't touch their schedule.
        val dueIds = due.map { it.noteId }.toSet()
        val practice = notes.filter { it.id !in dueIds }.mapNotNull { ask(it.front, it.back, it.id, notes, null) }.take(n - fromDue.size)
        return fromDue + practice
    }

    /** The word itself, without the transcription line under it. */
    private fun word(front: String) = front.lines().firstOrNull()?.trim().orEmpty()

    private fun same(a: String) = a.lowercase().replace("(to)", "").replace(Regex("^to "), "").replace(Regex("[^\\p{L}\\d]"), "")

    /** "достигать; добираться до" → {достигать, добиратьсядо}: the separate meanings, to spot synonyms. */
    private fun meanings(back: String) = back.split(Regex("[;,/]|\\bили\\b")).map { same(it) }.filter { it.length >= 3 }.toSet()

    /**
     * One multiple-choice question from a card, in the chosen direction:
     * English → Russian (pick the translation) or Russian → English (pick the word).
     * Wrong options never come from the same note, the same word, or a word sharing a meaning (synonyms),
     * so exactly one option is right.
     */
    private fun ask(front: String, back: String, noteId: Long, notes: List<Note>, card: AnkiCard?): Question.Word? {
        if (front.isBlank() || back.isBlank()) return null
        val reverse = when (Store.wordDirection) { 1 -> true; 2 -> kotlin.random.Random.nextBoolean(); else -> false }
        val prompt = if (reverse) back else front
        val right = if (reverse) word(front) else back
        val myWord = same(word(front)); val myMeanings = meanings(back)
        val wrong = notes.asSequence()
            .filter { it.id != noteId && same(word(it.front)) != myWord && same(it.back) != same(back) && meanings(it.back).none { m -> m in myMeanings } }
            .map { if (reverse) word(it.front) else it.back }
            .filter { it.isNotBlank() && same(it) != same(right) }
            .distinctBy { same(it) }
            .take(3).toList()
        if (wrong.size < 3) return null
        val opts = (wrong + right).shuffled()
        return Question.Word(prompt, opts, opts.indexOf(right), card, reverse)
    }

    /** Tell AnkiDroid how it went: ease 1 = Again, 3 = Good. Runs off the main thread. Returns true if AnkiDroid took it. */
    fun answerAnki(ctx: Context, card: AnkiCard, correct: Boolean, tookMs: Long): Boolean {
        val ok = try {
            ctx.contentResolver.update(Uri.withAppendedPath(base, "schedule"), ContentValues().apply {
                put("note_id", card.noteId); put("ord", card.ord)
                put("answer_ease", if (correct) 3 else 1) // FlashCardsContract.ReviewInfo.EASE
                put("time_taken", tookMs.coerceAtMost(60_000))
            }, null, null) > 0
        } catch (e: Exception) {
            Store.ankiLastError = "${e.javaClass.simpleName}: ${e.message}".take(160); false
        }
        if (ok) {
            Store.ankiSaved = "${today()}:${ankiSavedToday() + 1}"
            Store.ankiLastError = ""
        } else if (Store.ankiLastError.isEmpty()) Store.ankiLastError = "AnkiDroid didn't accept the answer"
        return ok
    }

    fun ankiSavedToday(): Int = Store.ankiSaved.split(':').let { if (it[0] == today()) it.getOrNull(1)?.toIntOrNull() ?: 0 else 0 }

    /**
     * Words for an unlock, all from the AnkiDroid deck: cards due today first (answers saved), then other
     * cards of the deck. [n] to answer plus spares for wrong answers. Empty = AnkiDroid isn't set up.
     * Call off the main thread.
     */
    fun build(ctx: Context, n: Int): List<Question.Word> = ankiQuestions(ctx, n + 20)
}
