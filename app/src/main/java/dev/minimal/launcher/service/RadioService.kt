package dev.minimal.launcher.service

import android.content.ComponentName
import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionToken
import dev.minimal.launcher.data.Store

/** Background internet radio with the standard media notification. */
class RadioService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        session = MediaSession.Builder(this, player).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onDestroy() {
        session?.run { player.release(); release() }
        session = null
        super.onDestroy()
    }
}

data class Station(val name: String, val url: String)

object Radio {
    val stations = listOf(
        Station("Lofi Radio", "https://boxradio-edge-00.streamafrica.net/lofi"),
        Station("I Love Chillhop", "https://streams.ilovemusic.de/iloveradio17.mp3"),
        Station("laut.fm lofi", "https://stream.laut.fm/lofi"),
    )

    /** True while playing or buffering, for the button icon. */
    val on = mutableStateOf(false)
    private var controller: MediaController? = null

    fun stationName(): String = stations.firstOrNull { it.url == Store.radioUrl }?.name ?: "Custom stream"

    private fun withController(ctx: Context, block: (MediaController) -> Unit) {
        controller?.takeIf { it.isConnected }?.let { block(it); return }
        val app = ctx.applicationContext
        val future = MediaController.Builder(app, SessionToken(app, ComponentName(app, RadioService::class.java))).buildAsync()
        future.addListener({
            val c = try { future.get() } catch (e: Exception) { null } ?: return@addListener
            controller = c
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) { on.value = player.playWhenReady && player.playbackState != Player.STATE_IDLE }
                override fun onPlayerError(error: PlaybackException) {
                    on.value = false
                    Toast.makeText(app, "Radio: can't play this stream (${error.errorCodeName})", Toast.LENGTH_LONG).show()
                }
            })
            on.value = c.playWhenReady && c.playbackState != Player.STATE_IDLE
            block(c)
        }, ContextCompat.getMainExecutor(app))
    }

    fun toggle(ctx: Context) = withController(ctx) { c ->
        if (c.playWhenReady && c.playbackState != Player.STATE_IDLE) { c.stop(); c.clearMediaItems() } else play(c)
    }

    fun set(ctx: Context, playing: Boolean) = withController(ctx) { c ->
        if (playing) play(c) else { c.stop(); c.clearMediaItems() }
    }

    /** Switch station; keeps playing if the radio is on. */
    fun restartIfOn(ctx: Context) { if (on.value) withController(ctx) { play(it) } }

    private fun play(c: MediaController) {
        c.setMediaItem(
            MediaItem.Builder().setUri(Store.radioUrl)
                .setMediaMetadata(MediaMetadata.Builder().setTitle(stationName()).setArtist("Lofi radio · Minimal").build())
                .build(),
        )
        c.prepare()
        c.play()
    }

    /** Pick up the state of a service that is already playing (after the launcher restarts). */
    fun sync(ctx: Context) = withController(ctx) {}
}
