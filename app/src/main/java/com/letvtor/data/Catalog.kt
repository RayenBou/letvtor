package com.letvtor.data

import com.letvtor.core.Credentials
import com.letvtor.core.Store
import com.letvtor.core.dbg
import com.letvtor.model.AuthRequiredException
import com.letvtor.model.Channel
import com.letvtor.model.Provider
import com.letvtor.model.ReplayCollection
import com.letvtor.model.ReplayGroup
import com.letvtor.model.ReplayItem
import com.letvtor.model.Service
import com.letvtor.model.Stream
import com.letvtor.providers.Arte
import com.letvtor.providers.Dailymotion
import com.letvtor.providers.FranceTv
import com.letvtor.providers.Novo19
import com.letvtor.providers.RmcPlus
import com.letvtor.providers.SixPlay
import com.letvtor.providers.Tf1
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

class Catalog(private val store: Store) {
    private var sixplay: SixPlay.Session? = null
    private var tf1: Tf1.Session? = null
    private var rmc: RmcPlus.Session? = null

    fun isLoggedIn(service: Service): Boolean = when (service) {
        Service.SIXPLAY -> sixplay != null
        Service.TF1 -> tf1 != null
        Service.RMC -> rmc != null
    }

    suspend fun login(service: Service, credentials: Credentials) {
        when (service) {
            Service.SIXPLAY -> sixplay = SixPlay.login(credentials.email, credentials.password)
            Service.TF1 -> tf1 = Tf1.login(credentials.email, credentials.password)
            Service.RMC -> rmc = RmcPlus.login(credentials.email, credentials.password)
        }
        store.saveCredentials(service, credentials)
        dbg("Connecté : ${service.label}")
    }

    private suspend fun autoLogin(service: Service): Boolean {
        val credentials = store.credentials(service) ?: return false
        return attempt("Auto-login ${service.label}") { login(service, credentials) } != null
    }

    fun logoutAll() {
        store.clearCredentials()
        sixplay = null
        tf1 = null
        rmc = null
    }

    suspend fun loadAll(): List<Channel> = coroutineScope {
        val free = async { freeChannels() }
        val services = Service.entries.map { service ->
            async {
                if (!isLoggedIn(service)) autoLogin(service)
                serviceChannels(service).ifEmpty { lockedChannels(service) }
            }
        }
        (free.await() + services.awaitAll().flatten()).sortedBy { it.tnt ?: 99 }
    }

    suspend fun loadPrograms(): List<Channel> = coroutineScope {
        val free = async { freeChannels() }
        val services = Service.entries.map { async { refreshedServiceChannels(it) } }
        free.await() + services.awaitAll().flatten()
    }

    // Tokens expire after about an hour: one re-login per service when every channel failed, not one per channel.
    private suspend fun refreshedServiceChannels(service: Service): List<Channel> {
        if (!isLoggedIn(service)) return emptyList()
        val channels = serviceChannels(service)
        if (channels.isNotEmpty() || !autoLogin(service)) return channels
        return serviceChannels(service)
    }

    private suspend fun freeChannels(): List<Channel> = coroutineScope {
        val franceTv = FranceTv.CHANNELS.map { def ->
            async {
                attempt(def.name) {
                    FranceTv.live(def).toChannel("ftv_${def.id}", def.name, "France TV", Provider.FRANCE_TV, def.id, def.tnt)
                }
            }
        }
        val dailymotion = Dailymotion.CHANNELS.map { def ->
            async {
                attempt(def.name) {
                    Dailymotion.stream(def.videoId, def.embedder)
                        .toChannel(def.id, def.name, "TNT", Provider.DAILYMOTION, def.id, def.tnt)
                }
            }
        }
        val arte = async { attempt("Arte") { Arte.live().toChannel("arte", "Arte", "Arte", Provider.ARTE, "", 7) } }
        val novo = async {
            attempt("Novo 19") { Novo19.live().toChannel("novo19", "Novo 19", "TNT", Provider.NOVO19, "", 19) }
        }
        (franceTv + dailymotion + arte + novo).awaitAll().filterNotNull()
    }

    suspend fun serviceChannels(service: Service): List<Channel> = coroutineScope {
        if (!isLoggedIn(service)) return@coroutineScope emptyList()
        lockedChannels(service).map { locked ->
            async { attempt(locked.name) { locked.copy(locked = false).withStream(liveStream(locked)) } }
        }.awaitAll().filterNotNull()
    }

    fun lockedChannels(service: Service): List<Channel> = when (service) {
        Service.SIXPLAY -> SixPlay.CHANNELS.map { locked(it.id, it.name, service, it.code, it.tnt) }
        Service.TF1 -> Tf1.CHANNELS.map { locked(it.id, it.name, service, it.code, it.tnt) }
        Service.RMC -> RmcPlus.CHANNELS.map { locked(it.id, it.name, service, it.slug, it.tnt) }
    }

    private fun locked(id: String, name: String, service: Service, ref: String, tnt: Int) =
        Channel(id, name, service.category, service.provider, ref, tnt = tnt, locked = true)

    suspend fun refreshChannel(channel: Channel): Channel = try {
        channel.withStream(withRelogin(Service.of(channel.provider)) { liveStream(channel) })
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        dbg("Rafraîchissement ${channel.name} échoué : ${e.message}")
        channel
    }

    private suspend fun liveStream(channel: Channel): Stream = when (channel.provider) {
        Provider.FRANCE_TV -> FranceTv.live(FranceTv.def(channel.providerRef)!!)
        Provider.ARTE -> Arte.live()
        Provider.NOVO19 -> Novo19.live()
        Provider.DAILYMOTION -> Dailymotion.def(channel.providerRef)!!.let { Dailymotion.stream(it.videoId, it.embedder) }
        Provider.SIXPLAY -> SixPlay.live(session(sixplay, Service.SIXPLAY), SixPlay.def(channel.providerRef)!!)
        Provider.TF1 -> Tf1.live(session(tf1, Service.TF1), Tf1.def(channel.providerRef)!!)
        Provider.RMC -> rmcLive(RmcPlus.def(channel.providerRef)!!)
        Provider.REPLAY -> Stream(channel.url, channel.drm, channel.programTitle, channel.programImage)
    }

    private suspend fun rmcLive(def: RmcPlus.Def): Stream = coroutineScope {
        val thumbnail = async { Dailymotion.thumbnail(def.dailymotionId) }
        val stream = RmcPlus.live(session(rmc, Service.RMC), def)
        stream.copy(programImage = stream.programImage ?: thumbnail.await())
    }

    suspend fun replayCollections(group: ReplayGroup, franceTvSlug: String): List<ReplayCollection> = when (group) {
        ReplayGroup.FRANCETV -> FranceTv.replayCollections(franceTvSlug)
        ReplayGroup.ARTE -> Arte.replayCollections()
        ReplayGroup.SIXPLAY -> SixPlay.replayCollections()
        ReplayGroup.TF1 -> Tf1.replayCollections()
        ReplayGroup.RMC -> RmcPlus.replayCollections()
    }

    suspend fun replayHome(group: ReplayGroup): List<ReplayCollection> = attempt("Replay ${group.label}") {
        when (group) {
            ReplayGroup.FRANCETV -> coroutineScope {
                HOME_FRANCETV_SLUGS.map { slug -> async { FranceTv.replayCollections(slug).take(2) } }.awaitAll().flatten()
            }
            else -> replayCollections(group, "")
        }
    }.orEmpty()

    suspend fun searchReplay(query: String): List<ReplayItem> = coroutineScope {
        listOf(
            async { attempt("Recherche 6play") { SixPlay.search(query) } },
            async { attempt("Recherche france.tv") { FranceTv.search(query) } },
            async { attempt("Recherche RMC+") { RmcPlus.search(query) } },
            async { attempt("Recherche Arte") { Arte.search(query) } },
        ).awaitAll().flatMap { it.orEmpty() }
    }

    suspend fun replayEpisodes(program: ReplayItem): List<ReplayItem> = when (program.group) {
        ReplayGroup.SIXPLAY -> SixPlay.episodes(program)
        ReplayGroup.TF1 -> Tf1.episodes(program)
        ReplayGroup.RMC -> RmcPlus.episodes(program)
        else -> emptyList()
    }

    suspend fun replayStream(item: ReplayItem): Stream = withRelogin(item.group.service) {
        when (item.group) {
            ReplayGroup.FRANCETV -> Stream(FranceTv.videoUrl(item.refId))
            ReplayGroup.ARTE -> Stream(Arte.replayUrl(item.refId))
            ReplayGroup.SIXPLAY -> SixPlay.replayStream(sixplay, item.refId)
            ReplayGroup.TF1 -> Tf1.replayStream(session(tf1, Service.TF1), item.refId)
            ReplayGroup.RMC -> RmcPlus.replayStream(session(rmc, Service.RMC), item.refId)
        }
    }

    // Provider tokens expire within the hour: on failure, sign in again with the saved credentials and retry once.
    private suspend fun <T> withRelogin(service: Service?, block: suspend () -> T): T {
        if (service == null) return block()
        return try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val credentials = store.credentials(service) ?: throw e
            dbg("${service.label} : ${e.message} — reconnexion")
            login(service, credentials)
            block()
        }
    }

    private fun <T : Any> session(session: T?, service: Service): T = session ?: throw AuthRequiredException(service)

    private suspend fun <T> attempt(label: String, block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        dbg("ERREUR $label: ${e.message}")
        null
    }
}

private val HOME_FRANCETV_SLUGS = listOf("france-2", "france-3", "france-5")

private fun Stream.toChannel(id: String, name: String, category: String, provider: Provider, ref: String, tnt: Int) =
    Channel(id, name, category, provider, ref, url, tnt, programTitle, programImage, drm = drm)

fun Channel.withStream(stream: Stream): Channel = copy(
    url = stream.url,
    drm = stream.drm,
    locked = false,
    programTitle = stream.programTitle ?: programTitle,
    programImage = stream.programImage ?: programImage,
)
