package com.letvtor.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.letvtor.R
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Palette {
    val bg = Color(0xFF0B0C10)
    val accent = Color(0xFFFF2D46)
    val accentSoft = Color(0x33FF2D46)
    val glow = Color(0xFF4A6CFF)
    val text = Color(0xFFF2F2F7)
    val textDim = Color(0xFFA9ABBD)
    val textMuted = Color(0xFF6B6D82)
    val card = Color(0x14FFFFFF)
    val surface = Color(0xFF1A1B21)
    val panel = Color(0xE6121318)
}

@Composable
fun AppBackground() {
    Box(
        Modifier.fillMaxSize().drawBehind {
            drawRect(Brush.linearGradient(listOf(Color(0xFF15161D), Color(0xFF0A0A0D)), Offset.Zero, Offset(size.width, size.height)))
            drawRect(
                Brush.radialGradient(
                    listOf(Palette.accent.copy(alpha = 0.06f), Color.Transparent),
                    Offset(size.width * 0.04f, -size.height * 0.12f),
                    size.width * 0.55f,
                ),
            )
            drawRect(
                Brush.radialGradient(
                    listOf(Palette.glow.copy(alpha = 0.07f), Color.Transparent),
                    Offset(size.width * 0.98f, size.height * 1.08f),
                    size.width * 0.62f,
                ),
            )
        },
    )
}

// Fades an image into whatever sits behind it (left and bottom edges) instead of painting a flat colour over it
fun Modifier.fadeEdges(): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.5f to Color.Black), blendMode = BlendMode.DstIn)
        drawRect(Brush.verticalGradient(0.55f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
    }

@Composable
fun Label(
    text: String,
    color: Color = Palette.text,
    size: TextUnit = 14.sp,
    weight: FontWeight = FontWeight.Normal,
    maxLines: Int = Int.MAX_VALUE,
    align: TextAlign = TextAlign.Start,
    modifier: Modifier = Modifier,
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = TextStyle(color = color, fontSize = size, fontWeight = weight, textAlign = align),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

private val LogoFont = FontFamily(Font(R.font.outfit_bold, FontWeight.Bold))

@Composable
fun Logo(size: TextUnit = 22.sp, modifier: Modifier = Modifier) {
    val unit = with(LocalDensity.current) { size.toDp() }
    val style = TextStyle(color = Palette.text, fontSize = size, fontFamily = LogoFont, fontWeight = FontWeight.Bold)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        BasicText("le", style = style)
        Box(
            Modifier
                .padding(horizontal = unit * 0.10f)
                .background(Palette.accent, RoundedCornerShape(unit * 0.22f))
                .padding(horizontal = unit * 0.18f, vertical = unit * 0.02f),
        ) { BasicText("TV", style = style.copy(color = Color.White)) }
        BasicText("tor", style = style)
    }
}

@Composable
fun Focusable(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    focusedScale: Float = 1f,
    onFocused: () -> Unit = {},
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) focusedScale else 1f, tween(140), label = "focus")
    Box(
        modifier
            .zIndex(if (focused) 1f else 0f)
            .scale(scale)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick),
    ) { content(focused) }
}

// Compose spends the first Back press on clearing focus: act on the key itself so one press is enough
@Composable
fun Modifier.onBack(action: () -> Unit): Modifier {
    BackHandler(onBack = action)
    return onPreviewKeyEvent { event ->
        if (event.key != Key.Back && event.key != Key.Escape) return@onPreviewKeyEvent false
        if (event.type == KeyEventType.KeyUp) action()
        true
    }
}

@Composable
fun RequestFocus(requester: FocusRequester, key: Any? = Unit) {
    LaunchedEffect(key) { runCatching { requester.requestFocus() } }
}

@Composable
fun Clock(modifier: Modifier = Modifier) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(10_000)
        }
    }
    Label(
        SimpleDateFormat("HH:mm", Locale.FRANCE).format(Date(now)),
        Palette.textDim,
        18.sp,
        FontWeight.SemiBold,
        modifier = modifier,
    )
}

@Composable
fun Retry(message: String, onRetry: () -> Unit) {
    val button = remember { FocusRequester() }
    Column(
        Modifier.fillMaxSize().padding(horizontal = 60.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Label(message, Palette.textDim, 14.sp, align = TextAlign.Center)
        MenuButton("Réessayer", onRetry, Modifier.padding(top = 16.dp).width(160.dp), button)
    }
    RequestFocus(button)
}

@Composable
fun Spinner(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = Palette.accent)
    }
}

@Composable
fun CenterMessage(text: String) {
    Box(Modifier.fillMaxSize().padding(horizontal = 60.dp), contentAlignment = Alignment.Center) {
        Label(text, Palette.textDim, 14.sp, align = TextAlign.Center)
    }
}

@Composable
fun Thumbnail(url: String?, fallback: String, modifier: Modifier = Modifier) {
    if (url != null) {
        AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
    } else {
        Box(modifier.background(Palette.card), contentAlignment = Alignment.Center) {
            Label(fallback.take(2), Palette.textMuted, 26.sp, FontWeight.ExtraBold)
        }
    }
}

@Composable
fun CardCaption(title: String, subtitle: String?, focused: Boolean, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(0f to Color.Transparent, 0.55f to Color.Black.copy(alpha = if (focused) 0.92f else 0.78f)))
            .padding(start = 12.dp, end = 12.dp, top = 26.dp, bottom = 8.dp),
    ) {
        Label(title, Color.White, 14.sp, FontWeight.Bold, maxLines = 1)
        if (subtitle != null) {
            Label(subtitle, if (focused) Color.White.copy(alpha = 0.75f) else Palette.textDim, 11.sp, maxLines = 1)
        }
    }
}

val CardShape = RoundedCornerShape(12.dp)

fun Modifier.card(focused: Boolean): Modifier =
    shadow(if (focused) 10.dp else 0.dp, CardShape, ambientColor = Color.Black, spotColor = Color.Black)
        .clip(CardShape)
        .background(Palette.card)
        .then(if (focused) Modifier.border(2.5.dp, Color.White, CardShape) else Modifier)

fun Modifier.glassPanel(): Modifier = clip(RoundedCornerShape(20.dp))
    .background(Color.White.copy(alpha = 0.05f))
    .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(20.dp))

@Composable
fun MenuButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    focusedBackground: Color = Color.White,
    focusedText: Color = Palette.bg,
) {
    Focusable(onClick, modifier, focusRequester) { focused ->
        Label(
            text,
            if (focused) focusedText else Palette.textDim,
            15.sp,
            FontWeight.SemiBold,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(if (focused) focusedBackground else Color.Transparent)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
val ScrollOnlyWhenNeeded = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val margin = containerSize * 0.06f
        val end = offset + size
        return when {
            size > containerSize - 2 * margin -> offset - margin
            offset < margin -> offset - margin
            end > containerSize - margin -> end - (containerSize - margin)
            else -> 0f
        }
    }
}
