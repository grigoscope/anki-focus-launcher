package dev.minimal.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.minimal.launcher.data.Challenge
import dev.minimal.launcher.data.Question
import dev.minimal.launcher.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Answer [count] AnkiDroid cards to unlock [appLabel]. A wrong answer adds one more, and the missed card comes back.
 * [level] = how many times the limit ran out today.
 */
@Composable
fun ChallengeView(appLabel: String, count: Int, level: Int, onSolved: () -> Unit, onGiveUp: () -> Unit) {
    val t = LocalT.current
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var questions by remember { mutableStateOf<List<Question.Word>?>(null) }
    var idx by remember { mutableIntStateOf(0) }
    var left by remember { mutableIntStateOf(count) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var shownAt by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var ankiOk by remember { mutableStateOf<Boolean?>(null) }

    LaunchedEffect(Unit) { questions = withContext(Dispatchers.IO) { Challenge.build(ctx, count) } }

    fun next(correct: Boolean, q: Question.Word) {
        val took = System.currentTimeMillis() - shownAt
        val saving = if (q.anki != null) scope.launch(Dispatchers.IO) { ankiOk = Challenge.answerAnki(ctx, q.anki, correct, took) } else null
        scope.launch {
            feedback = if (correct) "✓ Correct" else "✗ It's: ${q.options[q.correct]}\nOne more question added."
            saving?.join()
            val synced = ankiOk
            synced?.let { feedback = feedback + if (it) "\nSaved to AnkiDroid" else "\nNot saved to AnkiDroid" }
            ankiOk = null
            delay(if (!correct) 2200 else if (synced != null) 1000 else 500)
            feedback = null
            if (correct) left -= 1 else {
                left += 1
                // The missed card comes back at the end (its "Again" is already saved, so not sent twice).
                // Put it back a few questions later, not right away, with the options shuffled.
                val again = q.copy(anki = null, options = q.options.shuffled()).let { it.copy(correct = it.options.indexOf(q.options[q.correct])) }
                val list = questions.orEmpty().toMutableList()
                list.add((idx + 4).coerceAtMost(list.size), again)
                questions = list
            }
            if (left <= 0) onSolved() else { idx += 1; shownAt = System.currentTimeMillis() }
        }
    }

    Text("Answer $left more to open $appLabel", fontSize = sz(17), fontWeight = FontWeight.Medium)
    Text("Limit ran out ${level}× today, so there are more cards each time.", fontSize = sz(12), color = t.dim)
    Spacer(Modifier.height(14.dp))

    val qs = questions
    when {
        qs == null -> Text("Getting cards from AnkiDroid…", color = t.dim, fontSize = sz(14))
        qs.isEmpty() -> {
            Text("Can't get cards from AnkiDroid.", fontSize = sz(17), fontWeight = FontWeight.Medium)
            Text(
                "Open the launcher's Settings → Unlock challenges: allow access to AnkiDroid and choose your deck. Until then $appLabel stays closed after the limit.",
                fontSize = sz(13), color = t.dim,
            )
        }
        else -> {
            val q = qs[idx.coerceAtMost(qs.lastIndex)]
            Text(q.prompt, Modifier.fillMaxWidth(), fontSize = sz(24), textAlign = TextAlign.Center, fontWeight = FontWeight.Medium)
            Text(
                (if (q.reverse) "pick the English word" else "pick the translation") + " · " +
                    if (q.anki != null) "due today, saved to AnkiDroid" else "practice, not counted",
                Modifier.fillMaxWidth(), fontSize = sz(11), color = t.dim, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(10.dp))
            q.options.forEachIndexed { i, o ->
                Box(
                    Modifier.fillMaxWidth().padding(vertical = 3.dp).border(1.dp, t.faint, RoundedCornerShape(10.dp))
                        .clickable(enabled = feedback == null) { next(i == q.correct, q) }.padding(12.dp),
                ) { Text(o, fontSize = sz(15)) }
            }
            feedback?.let { Text(it, Modifier.fillMaxWidth().padding(top = 8.dp), fontSize = sz(14), textAlign = TextAlign.Center) }
        }
    }
    Spacer(Modifier.height(12.dp))
    OutlineBtn("Give up, close $appLabel", Modifier.fillMaxWidth()) { onGiveUp() }
}

@Composable
fun ChallengeSettings(onBack: () -> Unit) {
    val t = LocalT.current
    val ctx = LocalContext.current
    @Suppress("UNUSED_VARIABLE") val tick = dev.minimal.launcher.Nav.resumeTick
    var permTick by remember { mutableIntStateOf(0) }
    val perm = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { permTick++ }
    var decks by remember { mutableStateOf<List<Challenge.Deck>?>(null) }
    var trying by remember { mutableStateOf(false) }
    val installed = Challenge.ankiInstalled(ctx)
    val allowed = Challenge.ankiAllowed(ctx)
    LaunchedEffect(allowed, permTick) { if (allowed) decks = withContext(Dispatchers.IO) { Challenge.ankiDecks(ctx) } }

    Screen("Unlock challenges", onBack) {
        Column(Modifier.androidxVerticalScroll()) {
            SwitchRow("Unlock challenges", Store.challengeOn,
                sub = "When an app's time limit runs out, the next time you open it today you first answer questions. Every new overrun adds more. All questions are cards from your AnkiDroid deck.") {
                Store.challengeOn = it
            }
            Text("Direction", Modifier.padding(start = 20.dp, top = 12.dp), fontSize = sz(17))
            listOf("English → Russian", "Russian → English", "Both, mixed").forEachIndexed { i, n ->
                RadioRow(n, Store.wordDirection == i, 8) { Store.wordDirection = i }
            }
            Hint("Either way the answer counts in AnkiDroid as a review of that card.")
            Text("Questions added per overrun", Modifier.padding(start = 20.dp, top = 12.dp), fontSize = sz(17))
            Row(Modifier.padding(start = 20.dp, top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 2, 3).forEach { n -> OutlineBtn("$n", filled = Store.challengeStep == n) { Store.challengeStep = n } }
            }
            Hint("With 2: 1st overrun → 2 questions, 2nd → 4, 3rd → 6 (max 20). Resets at midnight.")
            Text("Words from AnkiDroid", Modifier.padding(start = 20.dp, top = 16.dp), fontSize = sz(17))
            Hint("Words come from cards due today in your deck, and your answers go back into AnkiDroid as reviews (wrong = Again, right = Good), so your progress there stays in sync. Cards due today come first; when they run out, other cards of the deck are asked as practice (not counted).")
            when {
                !installed -> Box(Modifier.padding(20.dp)) {
                    OutlineBtn("Install AnkiDroid") {
                        try { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=${Challenge.ANKI_PKG}")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
                    }
                }
                !allowed -> Box(Modifier.padding(20.dp)) { OutlineBtn("Allow access to AnkiDroid", filled = true) { perm.launch(Challenge.ANKI_PERMISSION) } }
                decks == null -> Hint("Loading decks…")
                decks!!.isEmpty() -> Hint("No decks found. Open AnkiDroid once, import your IELTS deck, then come back.")
                else -> decks!!.forEach { d ->
                    RadioRow(d.name, Store.ankiDeckId == d.id, 8) { Store.ankiDeckId = d.id; Store.ankiDeckName = d.name }
                }
            }
            if (installed && allowed) {
                Hint("Saved to AnkiDroid today: ${Challenge.ankiSavedToday()} answers")
                if (Store.ankiLastError.isNotEmpty()) Hint("Last error: ${Store.ankiLastError}")
            }

            val today = dev.minimal.launcher.data.Apps.packages().map { it to Challenge.overrunsToday(it.pkg) }.filter { it.second > 0 }
            Text("Today", Modifier.padding(start = 20.dp, top = 16.dp), fontSize = sz(17))
            if (today.isEmpty()) Hint("No limits ran out today.")
            today.forEach { (a, n) -> Hint("${a.label}: ran out ${n}× · next open: ${Challenge.questionsFor(a.pkg)} questions") }
            Box(Modifier.fillMaxWidth().padding(20.dp)) { OutlineBtn("Try a challenge (3 questions)") { trying = true } }
            Spacer(Modifier.height(40.dp))
        }
    }
    if (trying) PanelDialog({ trying = false }) {
        Column(Modifier.padding(18.dp)) { ChallengeView("the test", 3, 2, onSolved = { trying = false }, onGiveUp = { trying = false }) }
    }
}

@Composable
private fun Modifier.androidxVerticalScroll() = this.then(Modifier.verticalScroll(rememberScrollState()))
