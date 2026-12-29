package dev.minimal.launcher.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.minimal.launcher.Nav
import dev.minimal.launcher.data.Assistant
import dev.minimal.launcher.data.Store
import dev.minimal.launcher.data.Voice
import kotlinx.coroutines.delay

private fun onDeviceAvailable(ctx: Context) =
    Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx)

private fun recognizeIntent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Store.voiceLang)
    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)

/** Ask the phone to download the offline speech pack for the chosen language (Android 13+). */
private fun downloadPack(ctx: Context): Boolean {
    if (Build.VERSION.SDK_INT < 33 || !onDeviceAvailable(ctx)) return false
    return try {
        val sr = SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx)
        sr.triggerModelDownload(recognizeIntent())
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ sr.destroy() }, 5000)
        true
    } catch (e: Exception) { false }
}

private fun granted(ctx: Context, p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

/**
 * Ways to recognize speech, best first: the one that worked last time, the on-device recognizer, every
 * recognition service installed (Google's first), the phone's default, and finally Google's voice popup.
 * Phones like ColorOS often have a default service that refuses other apps (error 5), so we keep trying.
 */
private fun engines(ctx: Context): List<String> {
    val out = ArrayList<String>()
    if (Store.voiceOnDevice && onDeviceAvailable(ctx)) out += "ondevice"
    val services = try {
        ctx.packageManager.queryIntentServices(Intent(android.speech.RecognitionService.SERVICE_INTERFACE), 0)
            .map { "svc:${it.serviceInfo.packageName}/${it.serviceInfo.name}" }
    } catch (e: Exception) { emptyList() }
    out += services.sortedBy { when { "googlequicksearchbox" in it -> 0; "com.google" in it -> 1; else -> 2 } }
    out += "default"
    out += "popup"
    val last = Store.voiceEngine
    return (if (last.isNotEmpty() && last in out) listOf(last) + (out - last) else out).distinct()
}

private fun engineName(ctx: Context, e: String) = when {
    e == "ondevice" -> "on-device"
    e == "default" -> "system default"
    e == "popup" -> "Google voice popup"
    e.startsWith("svc:") -> e.removePrefix("svc:").substringBefore('/').let { pkg ->
        try { ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString() } catch (_: Exception) { pkg }
    }
    else -> e
}

/** Listens once, runs the command, shows what happened. Long-press the mic on the home screen. */
@Composable
fun VoiceSheet(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val t = LocalT.current
    var status by remember { mutableStateOf("Listening…") }
    var heard by remember { mutableStateOf("") }
    var listening by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Voice.Result?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var allowed by remember { mutableStateOf(granted(ctx, Manifest.permission.RECORD_AUDIO)) }
    val list = remember { engines(ctx) }
    var stage by remember { mutableIntStateOf(0) }
    val engine = list.getOrNull(stage)
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        allowed = ok; if (!ok) status = "Microphone access is needed for voice commands"
    }
    fun got(all: List<String>, from: String) {
        listening = false
        if (all.isEmpty()) { status = "Didn't hear anything"; return }
        Store.voiceEngine = from // this one works on this phone: start with it next time
        heard = all.first()
        result = Voice.handle(ctx, all)
    }
    val popup = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val all = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS).orEmpty()
        if (all.isEmpty()) status = "Didn't hear anything" else got(all, "popup")
    }
    LaunchedEffect(Unit) { if (!allowed) perm.launch(Manifest.permission.RECORD_AUDIO) }

    DisposableEffect(allowed, attempt, stage) {
        if (!allowed || engine == null) {
            if (engine == null) status = "No speech recognition works on this phone"
            return@DisposableEffect onDispose {}
        }
        result = null; heard = ""; status = "Listening…"
        if (engine == "popup") {
            val i = recognizeIntent().putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a command")
            try { popup.launch(i) } catch (e: Exception) { stage++ }
            return@DisposableEffect onDispose {}
        }
        val sr = try {
            when {
                engine == "ondevice" && Build.VERSION.SDK_INT >= 31 -> SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx)
                engine.startsWith("svc:") -> SpeechRecognizer.createSpeechRecognizer(ctx, android.content.ComponentName.unflattenFromString(engine.removePrefix("svc:")))
                else -> SpeechRecognizer.createSpeechRecognizer(ctx)
            }
        } catch (e: Exception) { null }
        if (sr == null) { stage++; return@DisposableEffect onDispose {} }
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(p: Bundle?) { listening = true }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() { listening = false; status = "…" }
            override fun onEvent(type: Int, p: Bundle?) {}
            override fun onPartialResults(b: Bundle?) {
                b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { heard = it }
            }
            override fun onResults(b: Bundle?) = got(b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty(), engine)
            override fun onError(code: Int) {
                listening = false
                when (code) {
                    // You were heard, just nothing understood: stay on this engine.
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> status = "Didn't catch that"
                    // The engine itself failed (5 client, 4 server, 8 busy, 9 its own mic access, 12/13 no language,
                    // network…): move on to the next one by itself.
                    else -> {
                        if (Store.voiceEngine == engine) Store.voiceEngine = ""
                        stage++
                    }
                }
            }
        })
        // Only the on-device engine is told to stay offline; the others may use the network.
        val intent = recognizeIntent().putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, engine == "ondevice")
        try { sr.startListening(intent) } catch (e: Exception) { stage++ }
        onDispose { try { sr.destroy() } catch (_: Exception) {} }
    }

    LaunchedEffect(result) {
        val r = result ?: return@LaunchedEffect
        if (r.ok) { delay(if (r.close) 400 else 1600); onClose() }
    }

    val pulse by rememberInfiniteTransition(label = "mic").animateFloat(1f, 1.18f, infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "p")
    PanelDialog(onClose) {
        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(72.dp).scale(if (listening) pulse else 1f).border(1.dp, if (listening) t.fg else t.faint, CircleShape)
                    .clickable(enabled = !listening) { if (engine == null) stage = 0; attempt++ },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Default.Mic, "Listen again", tint = if (listening) t.fg else t.dim, modifier = Modifier.size(32.dp)) }
            Spacer(Modifier.height(14.dp))
            Text(heard.ifEmpty { " " }, Modifier.fillMaxWidth(), fontSize = sz(19), textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            val r = result
            Text(r?.text ?: status, Modifier.fillMaxWidth(), fontSize = sz(14), color = if (r?.ok == true) t.fg else t.dim, textAlign = TextAlign.Center)
            if (r != null && !r.ok || (!listening && result == null && status != "Listening…")) {
                Spacer(Modifier.height(10.dp))
                Text("Tap the mic to try again", fontSize = sz(12), color = t.dim)
            }
            engine?.let { Text(engineName(ctx, it), Modifier.padding(top = 10.dp), fontSize = sz(10), color = t.faint) }
        }
    }
}

@Composable
fun VoiceSettings(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    @Suppress("UNUSED_VARIABLE") val resume = Nav.resumeTick
    val perms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { tick++ }
    val mic = remember(tick, resume) { granted(ctx, Manifest.permission.RECORD_AUDIO) }
    val contacts = remember(tick, resume) { granted(ctx, Manifest.permission.READ_CONTACTS) && granted(ctx, Manifest.permission.CALL_PHONE) }
    var trying by remember { mutableStateOf(false) }

    Screen("Voice commands", onBack) {
        LazyColumn {
            item {
                Hint("Long-press the mic on the home screen and say a command. A short tap still opens ${Assistant.title(ctx)}.")
                Text("Language", Modifier.padding(start = 20.dp, top = 12.dp), fontSize = sz(17))
                RadioRow("Русский", Store.voiceLang == "ru-RU", 8) { Store.voiceLang = "ru-RU" }
                RadioRow("English", Store.voiceLang == "en-US", 8) { Store.voiceLang = "en-US" }
                SwitchRow(
                    "Recognize on the phone", Store.voiceOnDevice,
                    sub = if (onDeviceAvailable(ctx)) "Works offline, nothing leaves the phone. Falls back to the system recognizer if the language isn't downloaded."
                    else "This phone has no on-device recognizer; the system one is used (may need internet).",
                ) { Store.voiceOnDevice = it }
                if (Build.VERSION.SDK_INT >= 33 && onDeviceAvailable(ctx)) Box(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                    OutlineBtn("Download offline speech (${if (Store.voiceLang == "ru-RU") "Русский" else "English"})") {
                        ctx.toast(if (downloadPack(ctx)) "Download requested: watch for a system prompt or notification" else "This phone can't download it from here")
                    }
                }
                Text("Access", Modifier.padding(start = 20.dp, top = 12.dp), fontSize = sz(17))
                SwitchRow("Microphone", mic, sub = "To hear the command") { if (!mic) perms.launch(arrayOf(Manifest.permission.RECORD_AUDIO)) }
                SwitchRow("Contacts and calls", contacts, sub = "For “позвони маме”: find the contact and call right away") {
                    if (!contacts) perms.launch(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE))
                }
                Box(Modifier.fillMaxWidth().padding(20.dp)) { OutlineBtn("Try it", Modifier.fillMaxWidth(), filled = true) { trying = true } }
                Text("What you can say", Modifier.padding(start = 20.dp, top = 4.dp), fontSize = sz(17))
                listOf(
                    "открой телеграм · запусти анки · open YouTube",
                    "позвони маме · call Ivan",
                    "включи радио · выключи музыку",
                    "фонарик · выключи фонарик",
                    "будильник на 7:30 · разбуди в 8 утра",
                    "таймер на 10 минут · таймер полчаса",
                    "заблокируй инстаграм на час",
                    "уведомления · недавние · заблокируй экран",
                ).forEach { Hint(it) }
                Spacer(Modifier.height(40.dp))
            }
        }
    }
    if (trying) VoiceSheet { trying = false }
}
