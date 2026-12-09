package com.letvtor.player

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.ui.AspectRatioFrameLayout
import com.letvtor.core.dbg
import com.letvtor.model.Channel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.pow

class PlaybackController(
    private val scope: CoroutineScope,
    val engine: PlayerEngine,
    private val refresh: suspend (Channel) -> Channel,
    private val onWake: () -> Unit,
    private val onEnded: () -> Unit,
) : PlayerEngine.Listener {

    var channels by mutableStateOf<List<Channel>>(emptyList())
        private set
    var index by mutableIntStateOf(0)
        private set
    var navIndex by mutableIntStateOf(0)
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var paused by mutableStateOf(false)
        private set
    var pendingSeekMs by mutableStateOf<Long?>(null)
        private set
    var tracks by mutableStateOf(TrackOptions())
        private set
    var audioLanguage by mutableStateOf<String?>(null)
        private set
    var textLanguage by mutableStateOf<String?>(null)
        private set
    var videoHeight by mutableStateOf<Int?>(null)
        private set
    var resizeMode by mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT)
        private set
    var subtitleSize by mutableFloatStateOf(18f)
        private set

    val hasSession: Boolean get() = channels.isNotEmpty()
    val current: Channel? get() = channels.getOrNull(index)
    val navChannel: Channel? get() = channels.getOrNull(navIndex) ?: current
    val positionMs: Long get() = engine.player.currentPosition.coerceAtLeast(0)
    val durationMs: Long get() = engine.player.duration.coerceAtLeast(0)
    val isLive: Boolean get() = engine.player.isCurrentMediaItemLive

    private val attempts = mutableMapOf<String, Int>()
    private val noTunnel = mutableSetOf<String>()
    private var tunnelCheckJob: Job? = null
    private var firstFrameSeen = false
    private var commitJob: Job? = null
    private var retryJob: Job? = null
    private var stableJob: Job? = null
    private var seekJob: Job? = null
    private var playing: Channel? = null
    private var heldSteps = 0
    private var lastHeldAt = 0L
    private var foreground = true

    init {
        engine.listener = this
    }

    fun open(list: List<Channel>, startIndex: Int) {
        val target = list.getOrNull(startIndex) ?: return
        cancelJobs()
        channels = list
        index = startIndex
        navIndex = startIndex
        // Re-selecting the channel already on air must not rebuild the decoder
        if (playing?.id == target.id && playing?.url == target.url && error == null) return
        start(target)
    }

    fun close() {
        cancelJobs()
        engine.stop()
        playing = null
        channels = emptyList()
        loading = false
        error = null
    }

    fun zap(direction: Int) {
        if (channels.size <= 1) return
        val target = (navIndex + direction).mod(channels.size)
        navIndex = target
        retryJob?.cancel()
        error = null
        loading = true
        // Debounced: the decoder is rebuilt once, for the channel the user settles on
        commitJob?.cancel()
        commitJob = scope.launch {
            delay(ZAP_DEBOUNCE_MS)
            retryJob?.cancel()
            stableJob?.cancel()
            index = target
            loading = true
            error = null
            val refreshed = refresh(channels[target])
            replace(refreshed)
            start(refreshed)
        }
    }

    fun retry() {
        val channel = current ?: return
        attempts.remove(channel.id)
        loading = true
        error = null
        retryJob?.cancel()
        retryJob = scope.launch {
            val refreshed = refresh(channel)
            replace(refreshed)
            start(refreshed)
        }
    }

    fun togglePause() {
        paused = !paused
        engine.player.playWhenReady = !paused
    }

    fun seekBy(deltaSec: Int) {
        val duration = durationMs
        if (duration <= 0) return
        val target = ((pendingSeekMs ?: positionMs) + deltaSec * 1000L).coerceIn(0, duration)
        pendingSeekMs = target
        seekJob?.cancel()
        seekJob = scope.launch {
            delay(SEEK_COMMIT_MS)
            engine.player.seekTo(target)
            pendingSeekMs = null
        }
    }

    // Holding the key doubles the jump every few repeats: 10 s, 20 s, 40 s... up to 10 min per step
    fun seekHeld(direction: Int, repeating: Boolean) {
        val now = SystemClock.elapsedRealtime()
        heldSteps = if (repeating && now - lastHeldAt < HELD_GAP_MS) heldSteps + 1 else 0
        lastHeldAt = now
        val step = (SEEK_STEP_SEC * 2.0.pow(heldSteps / 4.0)).toInt().coerceAtMost(MAX_SEEK_STEP_SEC)
        seekBy(direction * step)
    }

    fun selectAudio(language: String?) {
        audioLanguage = language
        engine.setAudioLanguage(language)
    }

    fun selectText(language: String?) {
        textLanguage = language
        engine.setTextLanguage(language)
    }

    fun selectHeight(height: Int?) {
        videoHeight = height
        engine.setVideoHeight(height)
    }

    fun selectResizeMode(mode: Int) {
        resizeMode = mode
        engine.setResizeMode(mode)
    }

    fun selectSubtitleSize(sizeSp: Float) {
        subtitleSize = sizeSp
        engine.setSubtitleSize(sizeSp)
    }

    // The box tears the secure decoder down as soon as the app leaves the foreground: release it ourselves
    // and rebuild from a fresh stream on return, instead of resuming a dead decoder (sound without picture).
    fun onBackground() {
        foreground = false
        cancelJobs()
        engine.stop()
        playing = null
    }

    fun onForeground() {
        if (foreground) return
        foreground = true
        val channel = current ?: return
        loading = true
        error = null
        retryJob = scope.launch {
            val refreshed = refresh(channel)
            replace(refreshed)
            start(refreshed)
        }
    }

    override fun onBuffering(buffering: Boolean) {
        if (error == null) loading = buffering
        if (!buffering) watchTunnel()
    }

    // On some streams the box's tunnelled renderer plays sound over a frozen picture and never reports a frame:
    // replay that channel through the regular renderer.
    private fun watchTunnel() {
        val channel = playing ?: return
        if (!engine.tunneling || firstFrameSeen || tunnelCheckJob?.isActive == true) return
        tunnelCheckJob = scope.launch {
            delay(TUNNEL_FIRST_FRAME_MS)
            if (firstFrameSeen || playing?.id != channel.id) return@launch
            dbg("Aucune image en mode tunnel sur ${channel.name} — relance sans tunnel")
            noTunnel += channel.id
            start(channel)
        }
    }

    override fun onFirstFrame() {
        val channel = playing ?: return
        dbg("Image affichée : ${channel.name} (tunnel=${engine.tunneling})")
        firstFrameSeen = true
        tunnelCheckJob?.cancel()
        stableJob?.cancel()
        stableJob = scope.launch {
            delay(STABLE_PLAYBACK_MS)
            attempts.remove(channel.id)
        }
    }

    override fun onEnded() {
        dbg("Fin de lecture : ${playing?.name}")
        onEnded.invoke()
    }

    override fun onError(message: String) {
        dbg("ERREUR lecture [${playing?.name}] : $message")
        recover(message)
    }

    override fun onVideoStall() {
        val channel = playing ?: return
        // Tunnelled decoders do not report rendered frames reliably: only act on the regular path
        if (engine.tunneling) return
        dbg("Image figée détectée sur ${channel.name}")
        recover("Image figée")
    }

    override fun onTracks(options: TrackOptions) {
        tracks = options
    }

    override fun onWake(sleptMs: Long) {
        dbg("Sortie de veille (~${sleptMs / 1000}s) — retour à la grille")
        onWake()
    }

    private fun start(channel: Channel) {
        dbg("--- Lecture : ${channel.name} (${channel.category}) drm=${channel.drm != null} ---")
        playing = channel
        loading = true
        error = null
        paused = false
        pendingSeekMs = null
        tracks = TrackOptions()
        videoHeight = null
        firstFrameSeen = false
        tunnelCheckJob?.cancel()
        if (!foreground) return
        engine.play(channel, useTunneling = channel.drm != null && channel.id !in noTunnel)
    }

    private fun recover(message: String) {
        val channel = playing ?: return
        stableJob?.cancel()
        val attempt = attempts.getOrDefault(channel.id, 0)
        if (attempt >= MAX_RETRIES) {
            error = message
            loading = false
            return
        }
        attempts[channel.id] = attempt + 1
        dbg("Nouvel essai ${attempt + 1}/$MAX_RETRIES pour ${channel.name}")
        loading = true
        error = null
        retryJob?.cancel()
        // Back off: retrying instantly on a persistent error churns the hardware decoder
        retryJob = scope.launch {
            delay(RETRY_BACKOFF_MS * (attempt + 1))
            val refreshed = refresh(channel)
            replace(refreshed)
            if (current?.id == refreshed.id) start(refreshed)
        }
    }

    private fun replace(channel: Channel) {
        channels = channels.map { if (it.id == channel.id) channel else it }
    }

    private fun cancelJobs() {
        commitJob?.cancel()
        retryJob?.cancel()
        stableJob?.cancel()
        seekJob?.cancel()
        tunnelCheckJob?.cancel()
        pendingSeekMs = null
    }

    private companion object {
        const val ZAP_DEBOUNCE_MS = 500L
        const val SEEK_COMMIT_MS = 400L
        const val RETRY_BACKOFF_MS = 1_500L
        const val STABLE_PLAYBACK_MS = 20_000L
        const val MAX_RETRIES = 3
        const val SEEK_STEP_SEC = 10
        const val MAX_SEEK_STEP_SEC = 600
        const val HELD_GAP_MS = 700L
        const val TUNNEL_FIRST_FRAME_MS = 6_000L
    }
}
