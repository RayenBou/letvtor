package com.letvtor.player

import android.content.Context
import android.graphics.Color
import android.os.SystemClock
import android.text.Layout
import android.util.TypedValue
import android.view.SurfaceView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.HttpDataSource
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.drm.DefaultDrmSessionManager
import androidx.media3.exoplayer.drm.FrameworkMediaDrm
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.session.MediaSession
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import com.letvtor.core.dbg
import com.letvtor.model.Channel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

data class TrackOption(val label: String, val value: String)

data class TrackOptions(
    val audio: List<TrackOption> = emptyList(),
    val text: List<TrackOption> = emptyList(),
    val video: List<TrackOption> = emptyList(),
)

class PlayerEngine(private val context: Context) {
    interface Listener {
        fun onBuffering(buffering: Boolean)
        fun onFirstFrame()
        fun onEnded()
        fun onError(message: String)
        fun onVideoStall()
        fun onTracks(options: TrackOptions)
        fun onWake(sleptMs: Long)
    }

    var listener: Listener? = null
    var tunneling = false
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val trackSelector = DefaultTrackSelector(context)
    private val dataSourceFactory = httpDataSource(context)
    private var frame: AspectRatioFrameLayout? = null
    private var subtitles: SubtitleView? = null
    private var subtitleSizeSp = 18f

    val player: ExoPlayer = ExoPlayer.Builder(context, DefaultRenderersFactory(context).setEnableDecoderFallback(true))
        .setTrackSelector(trackSelector)
        .setLoadControl(
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(MIN_BUFFER_MS, MAX_BUFFER_MS, PLAYBACK_BUFFER_MS, REBUFFER_MS)
                .build(),
        )
        // Start low and let ABR ramp up: a high first segment overloads the box's secure decoder
        .setBandwidthMeter(DefaultBandwidthMeter.Builder(context).setInitialBitrateEstimate(INITIAL_BITRATE).build())
        .build()
        .apply {
            setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                true,
            )
            addListener(PlayerEvents())
        }

    private val session = MediaSession.Builder(context, player).build()

    init {
        trackSelector.parameters = trackSelector.buildUponParameters()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
        scope.launch { watchdog() }
    }

    fun attach(surface: SurfaceView, frame: AspectRatioFrameLayout, subtitles: SubtitleView) {
        this.frame = frame
        this.subtitles = subtitles
        player.setVideoSurfaceView(surface)
        styleSubtitles()
    }

    fun detach(surface: SurfaceView) {
        player.clearVideoSurfaceView(surface)
        frame = null
        subtitles = null
    }

    fun play(channel: Channel, useTunneling: Boolean) {
        tunneling = useTunneling
        trackSelector.parameters = trackSelector.buildUponParameters()
            .setTunnelingEnabled(useTunneling)
            .setMaxVideoBitrate(if (channel.drm != null) SECURE_MAX_BITRATE else CLEAR_MAX_BITRATE)
            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
            .build()

        val factory = DefaultMediaSourceFactory(dataSourceFactory)
        channel.drm?.let { drm ->
            val manager = DefaultDrmSessionManager.Builder()
                .setUuidAndExoMediaDrmProvider(C.WIDEVINE_UUID, FrameworkMediaDrm.DEFAULT_PROVIDER)
                .build(DirectDrmCallback(drm.licenseServer, drm.headers))
            factory.setDrmSessionManagerProvider { manager }
        }
        subtitles?.setCues(emptyList())
        player.setMediaSource(factory.createMediaSource(mediaItem(channel.url)))
        player.prepare()
        player.playWhenReady = true
    }

    fun stop() {
        player.stop()
        player.clearMediaItems()
    }

    fun release() {
        scope.cancel()
        session.release()
        player.release()
    }

    fun setAudioLanguage(language: String?) = updateParameters { setPreferredAudioLanguage(language) }

    fun setTextLanguage(language: String?) = updateParameters {
        setTrackTypeDisabled(C.TRACK_TYPE_TEXT, language == null).setPreferredTextLanguage(language)
    }

    fun setVideoHeight(height: Int?) {
        val override = height?.let { target ->
            player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }.firstNotNullOfOrNull { group ->
                (0 until group.length).firstOrNull { group.isTrackSupported(it) && group.getTrackFormat(it).height == target }
                    ?.let { TrackSelectionOverride(group.mediaTrackGroup, it) }
            }
        }
        updateParameters {
            clearOverridesOfType(C.TRACK_TYPE_VIDEO)
            if (override != null) addOverride(override)
            this
        }
    }

    fun setResizeMode(mode: Int) {
        frame?.resizeMode = mode
    }

    fun setSubtitleSize(sizeSp: Float) {
        subtitleSizeSp = sizeSp
        subtitles?.setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
    }

    private fun updateParameters(
        block: DefaultTrackSelector.Parameters.Builder.() -> DefaultTrackSelector.Parameters.Builder,
    ) {
        trackSelector.parameters = trackSelector.buildUponParameters().block().build()
    }

    private fun styleSubtitles() {
        subtitles?.apply {
            setApplyEmbeddedStyles(false)
            setApplyEmbeddedFontSizes(false)
            setStyle(
                CaptionStyleCompat(
                    Color.WHITE, Color.argb(160, 0, 0, 0), Color.TRANSPARENT,
                    CaptionStyleCompat.EDGE_TYPE_OUTLINE, Color.BLACK, null,
                ),
            )
            setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, subtitleSizeSp)
            setBottomPaddingFraction(0f)
        }
    }

    private suspend fun watchdog() {
        var lastTick = SystemClock.elapsedRealtime()
        var lastRendered = -1
        var progressed = false
        var stalledTicks = 0
        while (scope.isActive) {
            delay(WATCHDOG_TICK_MS)
            val now = SystemClock.elapsedRealtime()
            val gap = now - lastTick
            lastTick = now
            if (gap > WAKE_GAP_MS) {
                stalledTicks = 0
                listener?.onWake(gap)
                continue
            }
            val counters = player.videoDecoderCounters
            if (!player.isPlaying || counters == null || !player.currentTracks.isTypeSelected(C.TRACK_TYPE_VIDEO)) {
                lastRendered = -1
                progressed = false
                stalledTicks = 0
                continue
            }
            counters.ensureUpdated()
            val rendered = counters.renderedOutputBufferCount
            when {
                lastRendered < 0 || rendered < lastRendered -> stalledTicks = 0
                rendered > lastRendered -> {
                    progressed = true
                    stalledTicks = 0
                }
                // Only trust the counter once it has been seen moving: some decoders never report frames
                progressed && ++stalledTicks >= STALL_TICKS -> {
                    stalledTicks = 0
                    progressed = false
                    listener?.onVideoStall()
                }
            }
            lastRendered = rendered
        }
    }

    private inner class PlayerEvents : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            when (state) {
                Player.STATE_BUFFERING -> listener?.onBuffering(true)
                Player.STATE_READY -> listener?.onBuffering(false)
                Player.STATE_ENDED -> listener?.onEnded()
                else -> Unit
            }
        }

        override fun onRenderedFirstFrame() {
            listener?.onFirstFrame()
        }

        override fun onPlayerError(error: PlaybackException) {
            if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                dbg("Retard sur le direct — retour au live")
                player.seekToDefaultPosition()
                player.prepare()
                return
            }
            val cause = generateSequence(error.cause) { it.cause }.lastOrNull()?.message
            generateSequence(error.cause) { it.cause }.filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
                .firstOrNull()?.let { dbg("HTTP ${it.responseCode} sur ${it.dataSpec.uri.host}${it.dataSpec.uri.path}") }
            listener?.onError(listOfNotNull(error.errorCodeName, cause).joinToString(" — "))
        }

        override fun onVideoSizeChanged(size: VideoSize) {
            if (size.width > 0 && size.height > 0) {
                frame?.setAspectRatio(size.width * size.pixelWidthHeightRatio / size.height)
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            listener?.onTracks(
                TrackOptions(
                    audio = languages(tracks, C.TRACK_TYPE_AUDIO),
                    text = languages(tracks, C.TRACK_TYPE_TEXT),
                    video = heights(tracks),
                ),
            )
        }

        // Channels emit cues with their own positions that jump around: always render bottom-centered
        override fun onCues(cueGroup: CueGroup) {
            subtitles?.setCues(
                cueGroup.cues.map { cue ->
                    val builder = Cue.Builder()
                        .setTextAlignment(Layout.Alignment.ALIGN_CENTER)
                        .setMultiRowAlignment(Layout.Alignment.ALIGN_CENTER)
                        .setPosition(0.5f)
                        .setPositionAnchor(Cue.ANCHOR_TYPE_MIDDLE)
                        .setLine(1f, Cue.LINE_TYPE_FRACTION)
                        .setLineAnchor(Cue.ANCHOR_TYPE_END)
                        .setSize(0.92f)
                    cue.text?.let(builder::setText)
                    cue.bitmap?.let { builder.setBitmap(it).setBitmapHeight(cue.bitmapHeight) }
                    builder.build()
                },
            )
        }
    }

    private fun languages(tracks: Tracks, type: Int): List<TrackOption> =
        tracks.groups.filter { it.type == type }
            .flatMap { group -> (0 until group.length).map { group.getTrackFormat(it) } }
            .mapNotNull { format ->
                val language = format.language?.takeIf { it != C.LANGUAGE_UNDETERMINED } ?: return@mapNotNull null
                val name = Locale.forLanguageTag(language).getDisplayLanguage(Locale.FRENCH)
                    .replaceFirstChar { it.uppercase() }
                TrackOption(format.label ?: name.ifEmpty { language.uppercase() }, language)
            }
            .distinctBy { it.value }

    private fun heights(tracks: Tracks): List<TrackOption> =
        tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
            .flatMap { group -> (0 until group.length).filter(group::isTrackSupported).map { group.getTrackFormat(it).height } }
            .filter { it > 0 }
            .distinct()
            .sortedDescending()
            .map { TrackOption("${it}p", it.toString()) }

    private companion object {
        const val MIN_BUFFER_MS = 5_000
        const val MAX_BUFFER_MS = 30_000
        const val PLAYBACK_BUFFER_MS = 1_500
        const val REBUFFER_MS = 2_500
        const val INITIAL_BITRATE = 1_200_000L
        const val SECURE_MAX_BITRATE = 2_500_000
        const val CLEAR_MAX_BITRATE = 6_000_000
        const val WATCHDOG_TICK_MS = 5_000L
        const val STALL_TICKS = 2
        const val WAKE_GAP_MS = 90_000L
    }
}
