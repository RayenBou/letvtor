package com.letvtor

import android.app.Application
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.letvtor.core.Credentials
import com.letvtor.core.FuzzySearch
import com.letvtor.core.Store
import com.letvtor.core.dbg
import com.letvtor.data.Catalog
import com.letvtor.model.AuthRequiredException
import com.letvtor.model.Channel
import com.letvtor.model.Provider
import com.letvtor.model.ReplayCollection
import com.letvtor.model.ReplayGroup
import com.letvtor.model.ReplayItem
import com.letvtor.model.ReplayKind
import com.letvtor.model.Service
import com.letvtor.model.withoutNews
import com.letvtor.player.PlaybackController
import com.letvtor.player.PlayerEngine
import com.letvtor.providers.FranceTv
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch

enum class Screen { SPLASH, GRID, PLAYER, SETTINGS, LOGS, REPLAY_HUB, REPLAY_LIST, REPLAY_EPISODES }

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = Store(app)
    val catalog = Catalog(store)
    private val engine = PlayerEngine(app)
    val playback = PlaybackController(viewModelScope, engine, catalog::refreshChannel, ::onWake, ::onPlaybackEnded)

    var screen by mutableStateOf(Screen.SPLASH)
        private set
    var channels by mutableStateOf<List<Channel>>(emptyList())
        private set
    var hideNews by mutableStateOf(store.hideNews)
        private set
    var loginService by mutableStateOf<Service?>(null)
        private set
    var replayGroup by mutableStateOf(ReplayGroup.FRANCETV)
        private set
    var replaySlug by mutableStateOf(FranceTv.REPLAY_CHANNELS.first().first)
        private set
    var replayStack by mutableStateOf<List<ReplayItem>>(emptyList())
        private set
    val replayProgram: ReplayItem? get() = replayStack.lastOrNull()
    var replayHome by mutableStateOf<Map<ReplayGroup, List<ReplayCollection>>>(emptyMap())
        private set
    var replayHomeLoading by mutableStateOf(false)
        private set
    var replayQuery by mutableStateOf("")
        private set
    var replayResults by mutableStateOf<List<ReplayItem>>(emptyList())
        private set
    var replaySearching by mutableStateOf(false)
        private set

    val replayHomeRows: List<ReplayCollection>
        get() = (0 until HOME_ROWS_PER_GROUP).flatMap { index ->
            HOME_ORDER.mapNotNull { group ->
                replayHome[group]?.getOrNull(index)?.let { it.copy(label = "${it.label} · ${group.label}") }
            }
        }
    var busy by mutableStateOf(false)
        private set
    var accounts by mutableStateOf<Set<Service>>(emptySet())
        private set
    var toast by mutableStateOf<String?>(null)
        private set

    val visibleChannels: List<Channel> get() = channels.withoutNews(hideNews)

    private var playerOrigin = Screen.GRID
    private var afterLogin: (() -> Unit)? = null
    private val replayCollections = mutableMapOf<String, List<ReplayCollection>>()
    private val replayEpisodes = mutableMapOf<String, List<ReplayItem>>()
    private val replayFocus = mutableMapOf<String, String>()
    private var replayRoot = Screen.REPLAY_LIST
    private var searchJob: Job? = null
    private var lastProgramRefresh = SystemClock.elapsedRealtime()
    private var foreground = true
    private var programJob: Job? = null

    init {
        viewModelScope.launch {
            val minimumSplash = launch { delay(SPLASH_MS) }
            channels = catalog.loadAll()
            dbg("${channels.size} chaînes chargées, ${channels.count { it.locked }} verrouillées")
            syncAccounts()
            minimumSplash.join()
            screen = Screen.GRID
            while (true) {
                delay(PROGRAM_CHECK_MS)
                if (foreground && screen == Screen.GRID) refreshPrograms()
            }
        }
    }

    fun onForeground() {
        foreground = true
        playback.onForeground()
        if (screen == Screen.GRID) refreshPrograms()
    }

    fun onBackground() {
        foreground = false
        playback.onBackground()
    }

    fun navigate(target: Screen) {
        if (target != Screen.GRID && target != Screen.PLAYER) playback.close()
        screen = target
        if (target == Screen.GRID) refreshPrograms()
        if (target == Screen.REPLAY_HUB) loadReplayHome()
    }

    private fun loadReplayHome() {
        if (replayHomeLoading || replayHome.isNotEmpty()) return
        replayHomeLoading = true
        viewModelScope.launch {
            HOME_ORDER.map { group ->
                launch {
                    val collections = catalog.replayHome(group)
                    if (collections.isNotEmpty()) replayHome = replayHome + (group to collections)
                }
            }.joinAll()
            replayHomeLoading = false
        }
    }

    fun updateReplayQuery(query: String) {
        replayQuery = query
        searchJob?.cancel()
        val needle = query.trim()
        if (needle.length < MIN_QUERY_LENGTH) {
            replayResults = emptyList()
            replaySearching = false
            return
        }
        val local = replayHome.values.flatten().flatMap { it.items }.filter { score(it, needle) > 0 }
        replayResults = ranked(local, needle)
        replaySearching = true
        searchJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            val remote = catalog.searchReplay(needle)
            replayResults = ranked(local + remote, needle)
            replaySearching = false
        }
    }

    private fun score(item: ReplayItem, needle: String): Int =
        maxOf(FuzzySearch.score(needle, item.title), FuzzySearch.score(needle, item.programLabel.orEmpty()))

    // Provider engines return their own matches: keep them, but list the titles closest to the query first
    private fun ranked(items: List<ReplayItem>, needle: String): List<ReplayItem> =
        items.distinctBy { it.group to it.id }.sortedByDescending { score(it, needle) }

    fun savedCredentials(service: Service): Credentials? = store.credentials(service)

    fun openChannel(channel: Channel) {
        if (channel.locked) {
            loginService = Service.of(channel.provider)
            return
        }
        launchBusy {
            val refreshed = catalog.refreshChannel(channel)
            channels = channels.map { if (it.id == refreshed.id) refreshed else it }
            val playable = visibleChannels.filterNot { it.locked }
            playback.open(playable, playable.indexOfFirst { it.id == refreshed.id }.coerceAtLeast(0))
            playerOrigin = Screen.GRID
            screen = Screen.PLAYER
        }
    }

    fun resumePlayer() {
        if (playback.hasSession) screen = Screen.PLAYER
    }

    fun playerBack() {
        if (playerOrigin != Screen.GRID) playback.close()
        screen = playerOrigin
        if (screen == Screen.GRID) refreshPrograms()
    }

    suspend fun login(email: String, password: String) {
        val service = loginService ?: return
        catalog.login(service, Credentials(email, password))
        val resolved = catalog.serviceChannels(service).associateBy { it.id }
        channels = channels.map { resolved[it.id] ?: it }
        syncAccounts()
        loginService = null
        afterLogin?.invoke()
        afterLogin = null
    }

    fun requestLogin(service: Service) {
        loginService = service
    }

    private fun syncAccounts() {
        accounts = Service.entries.filter(catalog::isLoggedIn).toSet()
    }

    fun dismissLogin() {
        loginService = null
        afterLogin = null
    }

    fun openReplayGroup(group: ReplayGroup) {
        replayGroup = group
        replayStack = emptyList()
        replayCollections.clear()
        screen = Screen.REPLAY_LIST
    }

    fun selectReplaySlug(slug: String) {
        replaySlug = slug
    }

    val replayListKey: String get() = "$replayGroup:$replaySlug"

    suspend fun loadReplayCollections(): List<ReplayCollection> =
        replayCollections[replayListKey] ?: catalog.replayCollections(replayGroup, replaySlug)
            .also { replayCollections[replayListKey] = it }

    suspend fun loadReplayEpisodes(program: ReplayItem): List<ReplayItem> =
        replayEpisodes[program.refId] ?: catalog.replayEpisodes(program).also { replayEpisodes[program.refId] = it }

    fun replayFocusId(key: String): String? = replayFocus[key]

    fun pickReplay(item: ReplayItem, key: String) {
        replayFocus[key] = item.id
        if (item.kind == ReplayKind.PROGRAM) {
            if (replayStack.isEmpty()) replayRoot = screen
            replayStack = replayStack + item
            screen = Screen.REPLAY_EPISODES
        } else {
            playReplay(item)
        }
    }

    fun replayBack() {
        replayStack = replayStack.dropLast(1)
        if (replayStack.isEmpty()) screen = replayRoot
    }

    private fun playReplay(item: ReplayItem) {
        val origin = screen
        launchBusy {
            try {
                val stream = catalog.replayStream(item)
                val channel = Channel(
                    id = "replay_${item.group}_${item.id}",
                    name = item.programLabel ?: item.title,
                    category = "Replay ${item.group.label}",
                    provider = Provider.REPLAY,
                    url = stream.url,
                    programTitle = item.title,
                    programImage = item.image,
                    drm = stream.drm,
                )
                playback.open(listOf(channel), 0)
                playerOrigin = origin
                screen = Screen.PLAYER
            } catch (e: AuthRequiredException) {
                afterLogin = { playReplay(item) }
                loginService = e.service
            }
        }
    }

    fun toggleHideNews() {
        hideNews = !hideNews
        store.hideNews = hideNews
    }

    fun resetCredentials() {
        catalog.logoutAll()
        playback.close()
        channels = channels.map { channel ->
            if (Service.of(channel.provider) == null) channel else channel.copy(url = "", drm = null, locked = true)
        }
        syncAccounts()
        dbg("Identifiants réinitialisés")
        screen = Screen.GRID
    }

    fun showToast(message: String?) {
        toast = message
    }

    // Program titles and thumbnails are only resolved at startup: refresh them when the grid comes back
    private fun refreshPrograms(force: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (programJob?.isActive == true) return
        if (!force && now - lastProgramRefresh < PROGRAM_REFRESH_MS) return
        lastProgramRefresh = now
        programJob = viewModelScope.launch {
            val fresh = catalog.loadPrograms().associateBy { it.id }
            dbg("Programmes rafraîchis : ${fresh.size} chaînes")
            // Right after waking up the box often has no network yet: try again at the next check
            if (fresh.size < channels.size / 2) lastProgramRefresh = 0L
            channels = channels.map { channel ->
                val update = fresh[channel.id] ?: return@map channel
                if (channel.locked) channel
                else channel.copy(
                    programTitle = update.programTitle ?: channel.programTitle,
                    programImage = update.programImage ?: channel.programImage,
                )
            }
        }
    }

    private fun onPlaybackEnded() {
        if (screen == Screen.PLAYER && playerOrigin != Screen.GRID) playerBack()
    }

    private fun onWake() {
        if (!playback.hasSession) return
        playback.close()
        if (screen == Screen.PLAYER) screen = playerOrigin
        if (screen == Screen.GRID) refreshPrograms(force = true)
    }

    private fun launchBusy(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                dbg("ERREUR : ${e.message}")
                toast = e.message ?: "Erreur"
            } finally {
                busy = false
            }
        }
    }

    override fun onCleared() {
        engine.release()
    }

    private companion object {
        const val SPLASH_MS = 1_500L
        const val PROGRAM_REFRESH_MS = 5 * 60 * 1000L
        const val PROGRAM_CHECK_MS = 60 * 1000L
        const val SEARCH_DEBOUNCE_MS = 450L
        const val MIN_QUERY_LENGTH = 2
        const val HOME_ROWS_PER_GROUP = 6
        val HOME_ORDER = listOf(ReplayGroup.SIXPLAY, ReplayGroup.FRANCETV, ReplayGroup.TF1, ReplayGroup.RMC, ReplayGroup.ARTE)
    }
}
