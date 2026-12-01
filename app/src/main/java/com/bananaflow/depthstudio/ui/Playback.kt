package com.bananaflow.depthstudio.ui

import android.content.Context
import android.net.Uri
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.bananaflow.depthstudio.export.VideoInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToLong

/**
 * Owns the ExoPlayer of the imported video and publishes its time (mirrors iOS
 * `PlaybackController`). Composables that show the time read [currentTime], so only they
 * redraw during playback.
 */
@OptIn(UnstableApi::class)
class PlaybackController(private val context: Context) {
    var player: ExoPlayer? by mutableStateOf(null)
        private set
    var info: VideoInfo? by mutableStateOf(null)
        private set
    var currentTime by mutableDoubleStateOf(0.0)
        private set
    var duration by mutableDoubleStateOf(0.0)
        private set
    var isPlaying by mutableStateOf(false)
        private set

    /** Which preview shows the video (only one surface can show a player at a time). */
    var activeSurface by mutableStateOf("stage")

    private val scope = CoroutineScope(Dispatchers.Main)
    private var ticker: Job? = null
    private var pendingSeek: Double? = null

    val hasVideo: Boolean get() = player != null
    val frameDuration: Double get() = info?.frameDuration ?: (1.0 / 30)

    fun load(videoInfo: VideoInfo) {
        unload()
        val exo = ExoPlayer.Builder(context).build().apply {
            setSeekParameters(SeekParameters.EXACT)
            setMediaItem(MediaItem.fromUri(videoInfo.uri))
            repeatMode = Player.REPEAT_MODE_OFF
            prepare()
            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) {
                    this@PlaybackController.isPlaying = playing
                }

                override fun onPlaybackStateChanged(state: Int) {
                    val d = this@apply.duration
                    if (d > 0) this@PlaybackController.duration = d / 1000.0
                }
            })
        }
        player = exo
        info = videoInfo
        duration = videoInfo.durationSeconds
        ticker = scope.launch {
            while (isActive) {
                val exoPlayer = player ?: break
                if (pendingSeek == null) currentTime = (exoPlayer.currentPosition / 1000.0).coerceAtLeast(0.0)
                delay(1000L / 30)
            }
        }
    }

    fun unload() {
        ticker?.cancel()
        ticker = null
        player?.release()
        player = null
        info = null
        currentTime = 0.0
        duration = 0.0
        isPlaying = false
        pendingSeek = null
    }

    fun seek(seconds: Double) {
        val exo = player ?: return
        val upper = if (duration > 0) duration else maxOf(0.0, seconds)
        val safe = seconds.coerceIn(0.0, upper)
        pendingSeek = safe
        currentTime = safe
        exo.seekTo((safe * 1000).roundToLong())
        scope.launch {
            delay(150)
            if (pendingSeek == safe) pendingSeek = null
        }
    }

    fun togglePlayback() {
        val exo = player ?: return
        if (exo.isPlaying) {
            exo.pause()
        } else {
            if (duration > 0 && currentTime >= duration - 0.05) seek(0.0)
            exo.play()
        }
    }

    fun pause() {
        player?.pause()
    }

    private var releasedForExport: Double? = null

    /**
     * Frees the preview's video decoder while an export runs (phones have few hardware
     * decoders; a 4K preview decoder next to the export's decoder and encoder can fail).
     */
    fun releaseDecoderForExport() {
        val exo = player ?: return
        exo.pause()
        releasedForExport = preciseTime
        exo.stop()
    }

    /** Prepares the preview again after an export, at the same position. */
    fun restoreAfterExport() {
        val exo = player ?: return
        val position = releasedForExport ?: return
        releasedForExport = null
        exo.prepare()
        seek(position)
    }

    fun step(delta: Double) {
        pause()
        seek(currentTime + delta)
    }

    /** The player's own time (or a seek that has not finished), for capturing a time exactly. */
    val preciseTime: Double
        get() {
            pendingSeek?.let { return it }
            val exo = player ?: return currentTime
            val seconds = exo.currentPosition / 1000.0
            val upper = if (duration > 0) duration else seconds
            return seconds.coerceIn(0.0, upper)
        }

    fun stepPrecisely(delta: Double) {
        pause()
        seek(preciseTime + delta)
    }

    fun stepFrames(count: Int) = stepPrecisely(count * frameDuration)
}

/**
 * Shows the player's video filling its frame (centre crop, like the export). Only the
 * surface whose [surfaceId] is the controller's active surface is attached to the player.
 */
@OptIn(UnstableApi::class)
@Composable
fun VideoSurface(playback: PlaybackController, surfaceId: String, modifier: Modifier = Modifier) {
    val player = playback.player
    val active = playback.activeSurface == surfaceId
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                setShutterBackgroundColor(android.graphics.Color.BLACK)
                setKeepContentOnPlayerReset(true)
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            }
        },
        update = { view ->
            val target = if (active) player else null
            if (view.player !== target) view.player = target
        },
    )
}
