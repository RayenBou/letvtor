package com.letvtor.ui

import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.letvtor.AppViewModel
import com.letvtor.R
import com.letvtor.Screen
import com.letvtor.model.Channel
import com.letvtor.player.httpDataSource
import com.letvtor.player.mediaItem
import kotlinx.coroutines.delay

private const val COLUMNS = 4
private const val PREVIEW_DELAY_MS = 2_500L
private const val EXIT_HINT_MS = 1_000L
private const val EXIT_HOLD_MS = 3_000L

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GridScreen(vm: AppViewModel, onExit: () -> Unit) {
    val channels = vm.visibleChannels
    val hasBackgroundVideo = vm.playback.hasSession
    val focusTarget = remember { FocusRequester() }
    val focusIndex = remember { channels.indexOfFirst { it.id == vm.playback.current?.id }.coerceAtLeast(0) }
    val gridState = rememberLazyGridState(initialFirstVisibleItemIndex = focusIndex - focusIndex % COLUMNS)
    var backHeldSince by remember { mutableLongStateOf(0L) }
    BackHandler(onBack = vm::resumePlayer)

    Column(
        Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                if (event.key != Key.Back) return@onPreviewKeyEvent false
                val now = System.currentTimeMillis()
                if (event.type == KeyEventType.KeyDown) {
                    if (backHeldSince == 0L) backHeldSince = now
                    val held = now - backHeldSince
                    if (held >= EXIT_HOLD_MS) onExit() else if (held >= EXIT_HINT_MS) vm.showToast("Maintenez pour quitter")
                } else {
                    if (now - backHeldSince < EXIT_HINT_MS) vm.resumePlayer()
                    backHeldSince = 0L
                    vm.showToast(null)
                }
                true
            },
    ) {
        Row(
            Modifier.padding(start = 40.dp, end = 40.dp, top = 28.dp, bottom = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Logo(modifier = Modifier.padding(end = 16.dp))
            Label("En direct", size = 22.sp, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Clock(Modifier.padding(end = 20.dp))
            Focusable({ vm.navigate(Screen.REPLAY_HUB) }, Modifier.padding(end = 10.dp)) { focused ->
                Label(
                    "Replay",
                    if (focused) Palette.accent else Color.White,
                    13.sp,
                    FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (focused) Color.White else Palette.accent)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            Focusable({ vm.navigate(Screen.SETTINGS) }) { focused ->
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (focused) Color.White else Color.Transparent)
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    Image(
                        painterResource(R.drawable.ic_gear),
                        contentDescription = "Paramètres",
                        colorFilter = ColorFilter.tint(if (focused) Palette.bg else Palette.textDim),
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
        // Android TV's default pivot scrolling moves the whole grid on every focus change
        CompositionLocalProvider(LocalBringIntoViewSpec provides ScrollOnlyWhenNeeded) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(COLUMNS),
                state = gridState,
                contentPadding = PaddingValues(start = 40.dp, end = 40.dp, top = 8.dp, bottom = 60.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(channels, key = { _, channel -> channel.id }) { index, channel ->
                    ChannelCard(
                        channel = channel,
                        previewEnabled = !hasBackgroundVideo,
                        focusRequester = if (index == focusIndex) focusTarget else null,
                        onClick = { vm.openChannel(channel) },
                    )
                }
            }
        }
    }
    if (channels.isNotEmpty()) RequestFocus(focusTarget)
}

@Composable
private fun ChannelCard(channel: Channel, previewEnabled: Boolean, focusRequester: FocusRequester?, onClick: () -> Unit) {
    Focusable(onClick, Modifier.aspectRatio(1 / 0.56f), focusRequester, focusedScale = 1.08f) { focused ->
        var preview by remember { mutableStateOf(false) }
        // Only clear streams are previewed: a second secure decoder is what destabilises the box
        val canPreview = focused && previewEnabled && !channel.locked && channel.drm == null && channel.url.isNotEmpty()
        LaunchedEffect(canPreview) {
            preview = false
            if (canPreview) {
                delay(PREVIEW_DELAY_MS)
                preview = true
            }
        }
        Box(Modifier.fillMaxSize().card(focused)) {
            when {
                channel.locked -> Column(
                    Modifier.fillMaxSize().padding(bottom = 44.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Image(
                        painterResource(R.drawable.ic_lock),
                        "Verrouillé",
                        Modifier.size(28.dp).alpha(0.7f),
                        colorFilter = ColorFilter.tint(Color.White),
                    )
                }
                preview -> ChannelPreview(channel.url)
                else -> Thumbnail(channel.programImage, channel.name, Modifier.fillMaxSize())
            }
            CardCaption(
                title = (channel.tnt?.let { "$it. " } ?: "") + channel.name,
                subtitle = if (channel.locked) "Connexion requise" else channel.programTitle,
                focused = focused,
                modifier = Modifier.align(Alignment.BottomStart),
            )
        }
    }
}

@Composable
private fun ChannelPreview(url: String) {
    val context = LocalContext.current
    val player = remember(url) {
        val selector = DefaultTrackSelector(context).apply {
            parameters = buildUponParameters().setMaxVideoSize(854, 480).build()
        }
        ExoPlayer.Builder(context)
            .setTrackSelector(selector)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpDataSource(context)))
            .build()
            .apply {
                volume = 0f
                setMediaItem(mediaItem(url))
                prepare()
                playWhenReady = true
            }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    AndroidView(
        factory = { TextureView(it).also(player::setVideoTextureView) },
        modifier = Modifier.fillMaxSize(),
    )
}
