package com.letvtor.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import androidx.compose.ui.platform.LocalContext
import coil.request.ImageRequest
import com.letvtor.AppViewModel
import com.letvtor.R
import com.letvtor.Screen
import com.letvtor.core.dbg
import com.letvtor.core.formatTime
import com.letvtor.model.ReplayCollection
import com.letvtor.model.ReplayGroup
import com.letvtor.model.ReplayItem
import com.letvtor.providers.FranceTv
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

private const val COLUMNS = 4

private sealed interface Load<out T> {
    data object Pending : Load<Nothing>
    data class Failed(val message: String) : Load<Nothing>
    data class Ready<T>(val value: T) : Load<T>
}

private suspend fun <T> load(empty: String, block: suspend () -> List<T>): Load<List<T>> = try {
    block().let { if (it.isEmpty()) Load.Failed(empty) else Load.Ready(it) }
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    dbg("ERREUR replay : ${e.message}")
    Load.Failed(e.message ?: "Erreur de chargement")
}

@Composable
fun ReplayHubScreen(vm: AppViewModel) {
    val key = "home"
    val focusedId = vm.replayFocusId(key)
    val firstTile = remember { FocusRequester() }
    val restored = remember { FocusRequester() }
    val rows = vm.replayHomeRows
    val query = vm.replayQuery
    val searching = query.trim().length >= 2

    Column(Modifier.onBack { vm.navigate(Screen.GRID) }.fillMaxSize()) {
        Row(
            Modifier.padding(start = 40.dp, end = 40.dp, top = 24.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Logo(modifier = Modifier.padding(end = 16.dp))
            Label("Replay", size = 22.sp, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Field(
                value = query,
                onChange = vm::updateReplayQuery,
                placeholder = "Rechercher un programme, une série…",
                options = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.width(360.dp).padding(end = 20.dp),
            )
            Clock()
        }
        if (searching) {
            SearchResults(vm, key)
        } else {
            val focusRow = rows.indexOfFirst { row -> row.items.any { it.id == focusedId } }
            LazyColumn(
                state = rememberLazyListState(initialFirstVisibleItemIndex = (focusRow + 1).coerceAtLeast(0)),
                contentPadding = PaddingValues(bottom = 80.dp),
            ) {
                item {
                    Row(
                        Modifier.padding(horizontal = 40.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        PROVIDERS.forEachIndexed { index, provider ->
                            ProviderTile(provider, Modifier.weight(1f), if (index == 0) firstTile else null) {
                                vm.openReplayGroup(provider.group)
                            }
                        }
                    }
                }
                itemsIndexed(rows) { row, collection ->
                    Label(
                        collection.label,
                        size = 15.sp,
                        weight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 40.dp, top = 12.dp, bottom = 4.dp),
                    )
                    val focusColumn = if (row == focusRow) collection.items.indexOfFirst { it.id == focusedId } else -1
                    LazyRow(
                        state = rememberLazyListState(focusColumn.coerceAtLeast(0)),
                        contentPadding = PaddingValues(horizontal = 40.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        itemsIndexed(collection.items) { column, item ->
                            PosterCard(
                                item = item,
                                focusRequester = if (column == focusColumn) restored else null,
                                onClick = { vm.pickReplay(item, key) },
                            )
                        }
                    }
                }
                if (vm.replayHomeLoading) item { Spinner(Modifier.height(120.dp)) }
            }
            RequestFocus(if (focusRow >= 0) restored else firstTile, rows.isEmpty())
        }
    }
}

@Composable
private fun SearchResults(vm: AppViewModel, key: String) {
    val results = vm.replayResults
    if (results.isEmpty()) {
        if (vm.replaySearching) Spinner() else CenterMessage("Aucun résultat pour « ${vm.replayQuery.trim()} »")
        return
    }
    Label(
        "${results.size} résultat${if (results.size > 1) "s" else ""}",
        Palette.textDim,
        13.sp,
        FontWeight.SemiBold,
        modifier = Modifier.padding(start = 40.dp, bottom = 6.dp),
    )
    LazyVerticalGrid(
        columns = GridCells.Fixed(COLUMNS),
        contentPadding = PaddingValues(start = 40.dp, end = 40.dp, top = 8.dp, bottom = 60.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        itemsIndexed(results, key = { _, item -> "${item.group}:${item.id}" }) { _, item ->
            PosterCard(item, null, Modifier.fillMaxWidth(), badge = item.group.label) { vm.pickReplay(item, key) }
        }
    }
}

// Logos are fetched from Wikimedia Commons instead of being shipped: the repository holds no third-party trademarks
private class ProviderLogo(val group: ReplayGroup, val file: String, val background: Color, val text: Color) {
    val url get() = "https://commons.wikimedia.org/wiki/Special:FilePath/$file?width=400"
}

private val PROVIDERS = listOf(
    ProviderLogo(ReplayGroup.SIXPLAY, "Logo_M6_(2020).svg", Color(0xFF15161C), Color.White),
    ProviderLogo(ReplayGroup.FRANCETV, "France.tv_-_logo_2022.svg", Color.White, Color.Black),
    ProviderLogo(ReplayGroup.TF1, "Logo_TF1+.svg", Color.White, Color(0xFF0A1A6B)),
    ProviderLogo(ReplayGroup.RMC, "RMC_2025.svg", Color(0xFF15161C), Color.White),
    ProviderLogo(ReplayGroup.ARTE, "Arte_logo.svg", Color.White, Color(0xFFF47920)),
)

@Composable
private fun ProviderTile(provider: ProviderLogo, modifier: Modifier, focusRequester: FocusRequester?, onClick: () -> Unit) {
    Focusable(onClick, modifier.height(74.dp), focusRequester, focusedScale = 1.08f) { focused ->
        var failed by remember(provider.file) { mutableStateOf(false) }
        val context = LocalContext.current
        val request = remember(provider.file) {
            ImageRequest.Builder(context).data(provider.url).addHeader("User-Agent", "leTVtor (Android TV)").build()
        }
        Box(
            Modifier
                .fillMaxSize()
                .clip(CardShape)
                .background(provider.background)
                .border(2.5.dp, if (focused) Palette.accent else Color.White.copy(alpha = 0.12f), CardShape)
                .padding(horizontal = 22.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (failed) {
                Label(provider.group.label, provider.text, 18.sp, FontWeight.Bold)
            } else {
                AsyncImage(
                    request, provider.group.label, Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit, onError = { failed = true },
                )
            }
        }
    }
}

@Composable
fun ReplayListScreen(vm: AppViewModel) {
    val group = vm.replayGroup
    val key = vm.replayListKey
    var state by remember { mutableStateOf<Load<List<ReplayCollection>>>(Load.Pending) }
    var attempt by remember { mutableStateOf(0) }
    var focusedItem by remember { mutableStateOf<ReplayItem?>(null) }
    val target = remember { FocusRequester() }

    LaunchedEffect(key, attempt) {
        state = Load.Pending
        state = load("Aucun contenu disponible") { vm.loadReplayCollections() }
    }

    Column(Modifier.onBack { vm.navigate(Screen.REPLAY_HUB) }.fillMaxSize()) {
        Hero(focusedItem, heading = "Replay ${group.label}", modifier = Modifier.height(if (group == ReplayGroup.FRANCETV) 176.dp else 204.dp))
        if (group == ReplayGroup.FRANCETV) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 40.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(FranceTv.REPLAY_CHANNELS) { _, (slug, name) ->
                    Chip(name, active = slug == vm.replaySlug) { vm.selectReplaySlug(slug) }
                }
            }
        }
        when (val current = state) {
            Load.Pending -> Spinner()
            is Load.Failed -> Retry(current.message) { attempt++ }
            is Load.Ready -> {
                val focusedId = vm.replayFocusId(key)
                val focusRow = current.value.indexOfFirst { row -> row.items.any { it.id == focusedId } }.coerceAtLeast(0)
                val focusColumn = current.value[focusRow].items.indexOfFirst { it.id == focusedId }.coerceAtLeast(0)
                LazyColumn(
                    state = rememberLazyListState(initialFirstVisibleItemIndex = focusRow),
                    contentPadding = PaddingValues(bottom = 80.dp),
                ) {
                    itemsIndexed(current.value) { row, collection ->
                        Label(
                            collection.label,
                            size = 15.sp,
                            weight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 40.dp, top = 10.dp, bottom = 4.dp),
                        )
                        LazyRow(
                            state = rememberLazyListState(if (row == focusRow) focusColumn else 0),
                            contentPadding = PaddingValues(horizontal = 40.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            itemsIndexed(collection.items) { column, item ->
                                PosterCard(
                                    item = item,
                                    focusRequester = if (row == focusRow && column == focusColumn) target else null,
                                    onFocused = { focusedItem = item },
                                    onClick = { vm.pickReplay(item, key) },
                                )
                            }
                        }
                    }
                }
                RequestFocus(target, current)
            }
        }
    }
}

@Composable
private fun Hero(item: ReplayItem?, heading: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth()) {
        Crossfade(
            item?.backdrop ?: item?.image,
            Modifier.align(Alignment.CenterEnd).fillMaxWidth(0.6f).fillMaxSize().fadeEdges(),
            label = "hero",
        ) { url ->
            if (url != null) {
                AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
            }
        }
        Column(Modifier.fillMaxWidth(0.52f).padding(start = 40.dp, top = 22.dp)) {
            Label(heading, Palette.accent, 13.sp, FontWeight.Bold)
            if (item != null) {
                Label(item.title.clean(), Color.White, 24.sp, FontWeight.Bold, maxLines = 2, modifier = Modifier.padding(top = 6.dp))
                val details = listOfNotNull(item.programLabel, item.durationSec?.let(::formatTime), item.date)
                if (details.isNotEmpty()) {
                    Label(details.joinToString("  ·  "), Palette.text, 12.sp, FontWeight.SemiBold, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
                }
                item.description?.let {
                    Label(it.clean(), Palette.textDim, 12.sp, maxLines = 3, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
    }
}

private fun String.clean(): String = replace(Regex("\\s+"), " ").trim()

@Composable
private fun PosterCard(
    item: ReplayItem,
    focusRequester: FocusRequester?,
    modifier: Modifier = Modifier.width(188.dp),
    badge: String? = null,
    onFocused: () -> Unit = {},
    onClick: () -> Unit,
) {
    Focusable(onClick, modifier.aspectRatio(16 / 9f), focusRequester, focusedScale = 1.08f, onFocused = onFocused) { focused ->
        Box(Modifier.fillMaxSize().card(focused)) {
            Thumbnail(item.image, item.title, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.9f))))
            if (badge != null) {
                Label(
                    badge,
                    Color.White,
                    10.sp,
                    FontWeight.Bold,
                    modifier = Modifier
                        .padding(8.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                )
            }
            Label(
                item.title.clean(),
                Color.White,
                12.sp,
                FontWeight.SemiBold,
                maxLines = 2,
                modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 10.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun Chip(text: String, active: Boolean, focusRequester: FocusRequester? = null, onClick: () -> Unit) {
    Focusable(onClick, focusRequester = focusRequester) { focused ->
        Label(
            text,
            when {
                focused -> Palette.bg
                active -> Palette.accent
                else -> Palette.textDim
            },
            13.sp,
            FontWeight.SemiBold,
            modifier = Modifier
                .clip(CircleShape)
                .background(
                    when {
                        focused -> Color.White
                        active -> Palette.accentSoft
                        else -> Palette.card
                    },
                )
                .border(1.dp, if (active && !focused) Palette.accent else Color.Transparent, CircleShape)
                .padding(horizontal = 18.dp, vertical = 8.dp),
        )
    }
}

@Composable
fun ReplayEpisodesScreen(vm: AppViewModel) {
    val program = vm.replayProgram ?: return
    val key = "episodes:${program.refId}"
    var state by remember(program) { mutableStateOf<Load<List<ReplayItem>>>(Load.Pending) }
    var attempt by remember { mutableStateOf(0) }
    var season by remember(program) { mutableStateOf<Int?>(null) }
    var focusedEpisode by remember(program) { mutableStateOf<ReplayItem?>(null) }
    val target = remember { FocusRequester() }

    LaunchedEffect(program, attempt) {
        state = Load.Pending
        state = load("Aucun épisode disponible") { vm.loadReplayEpisodes(program) }
    }

    Box(Modifier.onBack(vm::replayBack).fillMaxSize()) {
        (program.backdrop ?: program.image)?.let {
            AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.45f)
        }
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Palette.bg.copy(alpha = 0.92f), 1f to Palette.bg.copy(alpha = 0.55f))))

        Row(Modifier.fillMaxSize()) {
            Column(Modifier.width(330.dp).fillMaxHeight().padding(start = 40.dp, top = 36.dp, end = 20.dp, bottom = 28.dp)) {
                Label("Replay ${program.group.label}", Palette.accent, 13.sp, FontWeight.Bold)
                Label(program.title.clean(), Color.White, 24.sp, FontWeight.Bold, maxLines = 2, modifier = Modifier.padding(top = 8.dp))
                (state as? Load.Ready)?.let { ready ->
                    val count = ready.value.size
                    Label(
                        if (count > 1) "$count vidéos disponibles" else "1 vidéo disponible",
                        Palette.text,
                        12.sp,
                        FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                val episode = focusedEpisode
                if (episode != null) {
                    Label(
                        episode.title.clean(),
                        Color.White,
                        15.sp,
                        FontWeight.Bold,
                        maxLines = 3,
                        modifier = Modifier.padding(top = 18.dp),
                    )
                }
                (episode?.description ?: program.description)?.let { summary ->
                    AutoScrollText(summary.clean(), Modifier.padding(top = 8.dp).weight(1f))
                }
            }
            when (val current = state) {
                Load.Pending -> Spinner()
                is Load.Failed -> Retry(current.message) { attempt++ }
                is Load.Ready -> {
                    val focusedId = vm.replayFocusId(key)
                    val seasons = current.value.mapNotNull { it.season }.distinct().sortedDescending()
                    val shownSeason = season ?: current.value.firstOrNull { it.id == focusedId }?.season ?: seasons.firstOrNull()
                    val episodes = if (seasons.size > 1) current.value.filter { it.season == shownSeason } else current.value
                    val focusIndex = episodes.indexOfFirst { it.id == focusedId }.coerceAtLeast(0)
                    Column(Modifier.fillMaxSize().padding(top = 28.dp)) {
                        if (seasons.size > 1) {
                            LazyRow(
                                contentPadding = PaddingValues(start = 8.dp, end = 40.dp, bottom = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                itemsIndexed(seasons) { _, number ->
                                    Chip("Saison $number", active = number == shownSeason) { season = number }
                                }
                            }
                        }
                        androidx.compose.runtime.key(shownSeason) {
                            LazyColumn(
                                state = rememberLazyListState(focusIndex),
                                contentPadding = PaddingValues(start = 8.dp, end = 40.dp, top = 4.dp, bottom = 60.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                itemsIndexed(episodes) { index, episode ->
                                    EpisodeRow(
                                        item = episode,
                                        focusRequester = if (index == focusIndex) target else null,
                                        onFocused = { focusedEpisode = episode },
                                        onClick = { vm.pickReplay(episode, key) },
                                    )
                                }
                            }
                        }
                    }
                    RequestFocus(target, current)
                }
            }
        }
    }
}

// A remote has no way to scroll a side panel: long summaries scroll by themselves, then start over
@Composable
private fun AutoScrollText(text: String, modifier: Modifier = Modifier) {
    val scroll = rememberScrollState()
    LaunchedEffect(text, scroll.maxValue) {
        scroll.scrollTo(0)
        if (scroll.maxValue == 0) return@LaunchedEffect
        while (true) {
            delay(3_500)
            scroll.animateScrollTo(scroll.maxValue, tween(scroll.maxValue * 45, easing = LinearEasing))
            delay(3_500)
            scroll.scrollTo(0)
        }
    }
    Box(modifier.verticalScroll(scroll, enabled = false)) {
        Label(text, Palette.textDim, 12.sp)
    }
}

@Composable
private fun EpisodeRow(item: ReplayItem, focusRequester: FocusRequester?, onFocused: () -> Unit, onClick: () -> Unit) {
    Focusable(onClick, Modifier.fillMaxWidth(), focusRequester, onFocused = onFocused) { focused ->
        Row(
            Modifier
                .fillMaxWidth()
                .clip(CardShape)
                .background(if (focused) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.06f))
                .then(if (focused) Modifier.border(2.dp, Color.White, CardShape) else Modifier)
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Thumbnail(item.image, item.title, Modifier.width(150.dp).aspectRatio(16 / 9f).clip(RoundedCornerShape(8.dp)))
            Column(Modifier.padding(start = 14.dp, end = 8.dp)) {
                val number = when {
                    item.season != null && item.episode != null -> "S${item.season} · E${item.episode}"
                    item.episode != null -> "Épisode ${item.episode}"
                    else -> null
                }
                val details = listOfNotNull(number, item.durationSec?.let(::formatTime), item.date)
                if (details.isNotEmpty()) Label(details.joinToString("  ·  "), Palette.accent, 11.sp, FontWeight.Bold, maxLines = 1)
                Label(item.title.clean(), Color.White, 14.sp, FontWeight.Bold, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
                item.description?.let {
                    Label(it.clean(), if (focused) Palette.text else Palette.textDim, 11.sp, maxLines = 2, modifier = Modifier.padding(top = 3.dp))
                }
            }
        }
    }
}
