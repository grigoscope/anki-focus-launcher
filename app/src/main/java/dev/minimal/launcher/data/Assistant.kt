package dev.minimal.launcher.data

import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.os.Process
import android.widget.Toast

/** What the home-screen mic button can start. */
data class MicOption(val key: String, val title: String)

object Assistant {
    const val CLAUDE = "com.anthropic.claude"
    const val CHATGPT = "com.openai.chatgpt"
    private val preferred = listOf(CLAUDE, CHATGPT)
    private val voiceWords = listOf("voice", "talk", "speak", "голос", "говор")

    private fun installed(ctx: Context, pkg: String) = try {
        ctx.packageManager.getPackageInfo(pkg, 0); true
    } catch (e: Exception) { false }

    /** App shortcuts (the ones a long-press on the app icon shows). Only the default launcher may read them. */
    fun shortcuts(ctx: Context, pkg: String): List<ShortcutInfo> = try {
        val la = ctx.getSystemService(LauncherApps::class.java)
        if (!la.hasShortcutHostPermission()) emptyList()
        else la.getShortcuts(
            LauncherApps.ShortcutQuery().setPackage(pkg).setQueryFlags(
                LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED,
            ),
            Process.myUserHandle(),
        )?.filter { it.isEnabled } ?: emptyList()
    } catch (e: Exception) { emptyList() }

    private fun ShortcutInfo.label() = (longLabel ?: shortLabel)?.toString() ?: id
    private fun ShortcutInfo.isVoice() = voiceWords.any { label().contains(it, true) || id.contains(it, true) }

    private fun startShortcut(ctx: Context, pkg: String, id: String): Boolean = try {
        ctx.getSystemService(LauncherApps::class.java).startShortcut(pkg, id, null, null, Process.myUserHandle()); true
    } catch (e: Exception) { false }

    private fun start(ctx: Context, i: Intent): Boolean = try {
        if (i.resolveActivity(ctx.packageManager) == null) false
        else { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }
    } catch (e: Exception) { false }

    private fun openApp(ctx: Context, pkg: String): Boolean =
        ctx.packageManager.getLaunchIntentForPackage(pkg)?.let { start(ctx, it) } ?: false

    /** Voice in one app: its voice shortcut, else its assistant screen, else the app itself. */
    private fun voiceIn(ctx: Context, pkg: String): Boolean {
        if (!installed(ctx, pkg)) return false
        shortcuts(ctx, pkg).firstOrNull { it.isVoice() }?.let { if (startShortcut(ctx, pkg, it.id)) return true }
        if (start(ctx, Intent(Intent.ACTION_ASSIST).setPackage(pkg))) return true
        if (start(ctx, Intent(Intent.ACTION_VOICE_COMMAND).setPackage(pkg))) return true
        return openApp(ctx, pkg)
    }

    fun launch(ctx: Context) {
        val t = Store.micTarget
        val ok = when {
            t.startsWith("sc:") -> t.removePrefix("sc:").split('|', limit = 2).let { (p, id) -> startShortcut(ctx, p, id) || voiceIn(ctx, p) }
            t.startsWith("pkg:") -> voiceIn(ctx, t.removePrefix("pkg:"))
            t == "assist" -> start(ctx, Intent(Intent.ACTION_ASSIST)) || start(ctx, Intent(Intent.ACTION_VOICE_COMMAND))
            else -> preferred.any { voiceIn(ctx, it) } ||
                start(ctx, Intent(Intent.ACTION_ASSIST)) || start(ctx, Intent(Intent.ACTION_VOICE_COMMAND))
        }
        if (!ok) Toast.makeText(ctx, "Install Claude or ChatGPT, or long-press the mic to choose", Toast.LENGTH_LONG).show()
    }

    /** Choices for the long-press picker. */
    fun options(ctx: Context): List<MicOption> {
        val out = mutableListOf(MicOption("", "Auto: Claude voice, else ChatGPT voice"))
        preferred.filter { installed(ctx, it) }.forEach { p ->
            val name = if (p == CLAUDE) "Claude" else "ChatGPT"
            out += MicOption("pkg:$p", "$name (voice if available)")
            shortcuts(ctx, p).forEach { s -> out += MicOption("sc:$p|${s.id}", "$name: ${s.label()}") }
        }
        out += MicOption("assist", "Default assistant")
        return out
    }

    fun title(ctx: Context): String = options(ctx).firstOrNull { it.key == Store.micTarget }?.title ?: "Auto"
}
