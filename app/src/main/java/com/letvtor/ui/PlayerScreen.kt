package com.letvtor.ui

import android.view.Gravity
import android.view.SurfaceView
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.SubtitleView
import com.letvtor.R
import com.letvtor.core.formatTime
import com.letvtor.player.PlaybackController
import com.letvtor.player.PlayerEngine
import com.letvtor.player.TrackOption
import kotlinx.coroutines.delay

private const val BANNER_MS = 3_000L
private const val SEEK_BAR_TIMEOUT_MS = 5_000L
private const val CONTROLS_TIMEOUT_MS = 60_000L
private const val HELD_SEEK_INTERVAL_MS = 180L
private const val LIVE_EDGE_SEC = 30L

private enum class Overlay { NONE, SEEK, CONTROLS }

private enum class Menu { AUDIO, SUBTITLES, SUBTITLE_SIZE, QUALITY, RESIZE }

@Composable
fun PlayerSurface(engine: PlayerEngine) {
    AndroidView(
        factory = { context ->
            val surface = SurfaceView(context)
            val frame = AspectRatioFrameLayout(context).apply {
                addView(surface, MATCH_PARENT, MATCH_PARENT)
            }
            val subtitles = SubtitleView(context)
            FrameLayout(context).apply {
                setBackgroundColor(android.graphics.Color.BLACK)
                addView(frame, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, Gravity.CENTER))
                addView(subtitles, MATCH_PARENT, MATCH_PARENT)
                tag = surface
                engine.attach(surface, frame, subtitles)
            }
        },
        onRelease = { view -> engine.detach(view.tag as SurfaceView) },
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
fun PlayerOverlay(playback: PlaybackController, onBack: () -> Unit) {
    var overlay by remember { mutableStateOf(Overlay.NONE) }
    var menu by remember { mutableStateOf<Menu?>(null) }
    var banner by remember { mutableStateOf(true) }
    var activity by remember { mutableIntStateOf(0) }
    var lastHeldSeek by remember { mutableLongStateOf(0L) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var live by remember { mutableStateOf(false) }
    val root = remember { FocusRequester() }
    val playButton = remember { FocusRequester() }
    val showBar = overlay != Overlay.NONE

    LaunchedEffect(playback.navIndex, playback.paused) {
        banner = true
        delay(BANNER_MS)
        banner = false
    }
    LaunchedEffect(overlay, activity, menu) {
        if (overlay == Overlay.NONE || menu != null) return@LaunchedEffect
        delay(if (overlay == Overlay.SEEK) SEEK_BAR_TIMEOUT_MS else CONTROLS_TIMEOUT_MS)
        overlay = Overlay.NONE
    }
    LaunchedEffect(showBar) {
        while (showBar) {
            positionMs = playback.positionMs
            durationMs = playback.durationMs
            live = playback.isLive
            delay(500)
        }
    }
    LaunchedEffect(overlay, menu) {
        if (menu != null) return@LaunchedEffect
        runCatching { (if (overlay == Overlay.CONTROLS) playButton else root).requestFocus() }
    }

    fun heldSeek(event: KeyEvent, direction: Int) {
        val now = event.nativeKeyEvent.eventTime
        val repeating = event.nativeKeyEvent.repeatCount > 0
        if (repeating && now - lastHeldSeek < HELD_SEEK_INTERVAL_MS) return
        lastHeldSeek = now
        playback.seekHeld(direction, repeating)
    }

    fun onKey(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        val firstPress = event.nativeKeyEvent.repeatCount == 0
        if (event.key in listOf(Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause)) {
            if (firstPress) playback.togglePause()
            return true
        }
        if (playback.error != null && event.key in listOf(Key.DirectionCenter, Key.Enter)) {
            if (firstPress) playback.retry()
            return true
        }
        if (overlay != Overlay.CONTROLS && event.key in listOf(Key.ChannelUp, Key.ChannelDown, Key.PageUp, Key.PageDown)) {
            if (firstPress) playback.zap(if (event.key == Key.ChannelUp || event.key == Key.PageUp) 1 else -1)
            return true
        }
        return when (overlay) {
            Overlay.CONTROLS -> false
            Overlay.SEEK -> when (event.key) {
                Key.DirectionLeft -> true.also { heldSeek(event, -1) }
                Key.DirectionRight -> true.also { heldSeek(event, 1) }
                Key.DirectionUp -> true.also { overlay = Overlay.NONE }
                Key.DirectionCenter, Key.Enter -> true.also { if (firstPress) overlay = Overlay.CONTROLS }
                else -> false
            }
            Overlay.NONE -> when (event.key) {
                Key.DirectionDown -> true.also { overlay = Overlay.SEEK }
                Key.DirectionCenter, Key.Enter -> true.also { if (firstPress) overlay = Overlay.CONTROLS }
                Key.DirectionLeft -> true.also {
                    if (playback.channels.size > 1) { if (firstPress) playback.zap(-1) } else heldSeek(event, -1)
                }
                Key.DirectionRight -> true.also {
                    if (playback.channels.size > 1) { if (firstPress) playback.zap(1) } else heldSeek(event, 1)
                }
                else -> false
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .onBack { if (overlay != Overlay.NONE) overlay = Overlay.NONE else onBack() }
            .onPreviewKeyEvent {
                activity++
                false
            }
            .focusRequester(root)
            .focusable()
            .onKeyEvent(::onKey),
    ) {
        val error = playback.error
        when {
            error != null -> Column(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.75f)).padding(horizontal = 60.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Label("Impossible de lire ${playback.current?.name.orEmpty()}", size = 20.sp, weight = FontWeight.Bold)
                Label(error, Palette.textDim, 12.sp, align = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
                Label("Appuyez sur OK pour réessayer", Palette.text, 13.sp, modifier = Modifier.padding(top = 16.dp))
            }
            playback.loading -> Spinner(Modifier.background(Color.Black.copy(alpha = 0.75f)))
        }

        val channel = playback.navChannel
        if (channel != null && (banner || showBar)) {
            Column(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 16.dp, end = 20.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Palette.panel)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Label((channel.tnt?.let { "$it. " } ?: "") + channel.name, Color.White, 15.sp, FontWeight.Bold)
                channel.programTitle?.let { Label(it, Palette.textDim, 11.sp) }
                if (playback.paused && !showBar) Label("PAUSE", Palette.accent, 11.sp, FontWeight.ExtraBold)
            }
        }

        if (showBar) {
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(Palette.panel)
                    .padding(start = 28.dp, end = 28.dp, top = 10.dp, bottom = 12.dp),
            ) {
                SeekBar(
                    positionMs = positionMs,
                    durationMs = durationMs,
                    pendingMs = playback.pendingSeekMs,
                    live = live,
                    focusable = overlay == Overlay.CONTROLS,
                    onSeek = ::heldSeek,
                )
                if (overlay == Overlay.CONTROLS) {
                    Box(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                        Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            IconButton(R.drawable.ic_backward, "Reculer") { playback.seekBy(-15) }
                            IconButton(
                                if (playback.paused) R.drawable.ic_play else R.drawable.ic_pause,
                                "Lecture / pause",
                                playButton,
                                playback::togglePause,
                            )
                            IconButton(R.drawable.ic_forward, "Avancer") { playback.seekBy(15) }
                        }
                        Row(Modifier.align(Alignment.CenterEnd), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton("Langue") { menu = Menu.AUDIO }
                            TextButton("Sous-titres") { menu = Menu.SUBTITLES }
                            TextButton("Qualité") { menu = Menu.QUALITY }
                            TextButton("Taille") { menu = Menu.RESIZE }
                        }
                    }
                }
            }
        }
    }

    when (menu) {
        Menu.AUDIO -> OptionsDialog(
            "Langue audio",
            listOf(TrackOption("Auto", "")) + playback.tracks.audio,
            playback.audioLanguage.orEmpty(),
            onSelect = {
                playback.selectAudio(it.ifEmpty { null })
                menu = null
            },
            onDismiss = { menu = null },
        )
        Menu.SUBTITLES -> OptionsDialog(
            "Sous-titres",
            listOf(TrackOption("Désactivés", "")) + playback.tracks.text + TrackOption("Taille du texte  ▸", SUBTITLE_SIZE_ENTRY),
            playback.textLanguage.orEmpty(),
            onSelect = {
                if (it == SUBTITLE_SIZE_ENTRY) {
                    menu = Menu.SUBTITLE_SIZE
                } else {
                    playback.selectText(it.ifEmpty { null })
                    menu = null
                }
            },
            onDismiss = { menu = null },
        )
        Menu.SUBTITLE_SIZE -> OptionsDialog(
            "Taille des sous-titres",
            listOf(TrackOption("Petit", "14"), TrackOption("Normal", "18"), TrackOption("Grand", "22"), TrackOption("Très grand", "28")),
            playback.subtitleSize.toInt().toString(),
            onSelect = {
                playback.selectSubtitleSize(it.toFloat())
                menu = Menu.SUBTITLES
            },
            onDismiss = { menu = Menu.SUBTITLES },
        )
        Menu.QUALITY -> OptionsDialog(
            "Qualité vidéo",
            listOf(TrackOption("Auto", "")) + playback.tracks.video,
            playback.videoHeight?.toString().orEmpty(),
            onSelect = {
                playback.selectHeight(it.toIntOrNull())
                menu = null
            },
            onDismiss = { menu = null },
        )
        Menu.RESIZE -> OptionsDialog(
            "Taille de l'image",
            listOf(
                TrackOption("Ajuster", AspectRatioFrameLayout.RESIZE_MODE_FIT.toString()),
                TrackOption("Remplir", AspectRatioFrameLayout.RESIZE_MODE_ZOOM.toString()),
                TrackOption("Étirer", AspectRatioFrameLayout.RESIZE_MODE_FILL.toString()),
            ),
            playback.resizeMode.toString(),
            onSelect = {
                playback.selectResizeMode(it.toInt())
                menu = null
            },
            onDismiss = { menu = null },
        )
        null -> Unit
    }
}

private const val SUBTITLE_SIZE_ENTRY = "__size__"

@Composable
private fun SeekBar(
    positionMs: Long,
    durationMs: Long,
    pendingMs: Long?,
    live: Boolean,
    focusable: Boolean,
    onSeek: (KeyEvent, Int) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val fraction = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val pendingFraction = pendingMs?.let { if (durationMs > 0) (it.toFloat() / durationMs).coerceIn(0f, 1f) else 0f }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(if (focused) Color.White.copy(alpha = 0.04f) else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .focusable(focusable)
            .onKeyEvent { event ->
                if (!focused || event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> true.also { onSeek(event, -1) }
                    Key.DirectionRight -> true.also { onSeek(event, 1) }
                    else -> false
                }
            }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val shownMs = pendingMs ?: positionMs
        val behindSec = (durationMs - shownMs) / 1000
        if (live) TimeLabel(if (behindSec > LIVE_EDGE_SEC) "-${formatTime(behindSec)}" else "", Palette.textDim)
        else TimeLabel(formatTime(shownMs / 1000), Palette.textDim)
        Box(Modifier.weight(1f).padding(horizontal = 8.dp).height(15.dp), contentAlignment = Alignment.CenterStart) {
            val trackHeight = if (focused) 5.dp else 3.dp
            Box(Modifier.fillMaxWidth().height(trackHeight).clip(CircleShape).background(Color.White.copy(alpha = 0.15f)))
            Box(Modifier.fillMaxWidth(fraction).height(trackHeight).clip(CircleShape).background(Palette.accent))
            Head(fraction, if (focused) 15.dp else 11.dp, Palette.accent, focused)
            if (pendingFraction != null) Head(pendingFraction, 9.dp, Color.White, false)
        }
        if (live) TimeLabel("DIRECT", if (behindSec > LIVE_EDGE_SEC) Palette.textDim else Palette.accent)
        else TimeLabel(formatTime(durationMs / 1000), Palette.textDim)
    }
}

@Composable
private fun Head(fraction: Float, size: androidx.compose.ui.unit.Dp, color: Color, outlined: Boolean) {
    Box(Modifier.fillMaxWidth(), contentAlignment = BiasAlignment(fraction * 2 - 1, 0f)) {
        Box(
            Modifier
                .offset(x = size * (fraction - 0.5f))
                .size(size)
                .clip(CircleShape)
                .background(color)
                .then(if (outlined) Modifier.border(2.dp, Color.White, CircleShape) else Modifier),
        )
    }
}

@Composable
private fun TimeLabel(text: String, color: Color) {
    Label(text, color, 11.sp, FontWeight.SemiBold, maxLines = 1, align = TextAlign.Center, modifier = Modifier.width(56.dp))
}

@Composable
private fun IconButton(icon: Int, description: String, focusRequester: FocusRequester? = null, onClick: () -> Unit) {
    Focusable(onClick, focusRequester = focusRequester) { focused ->
        Box(Modifier.size(42.dp, 32.dp), contentAlignment = Alignment.Center) {
            Image(
                painterResource(icon),
                description,
                colorFilter = ColorFilter.tint(if (focused) Color.White else Palette.textMuted),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun TextButton(text: String, onClick: () -> Unit) {
    Focusable(onClick) { focused ->
        Label(
            text,
            if (focused) Color.White else Palette.textMuted,
            12.sp,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}
