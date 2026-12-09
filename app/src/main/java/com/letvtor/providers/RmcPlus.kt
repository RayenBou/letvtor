package com.letvtor.providers

import com.letvtor.core.Http
import com.letvtor.core.arr
import com.letvtor.core.dbg
import com.letvtor.core.firstObj
import com.letvtor.core.obj
import com.letvtor.core.objects
import com.letvtor.core.str
import com.letvtor.core.urlEncode
import com.letvtor.model.Drm
import com.letvtor.model.ReplayCollection
import com.letvtor.model.ReplayGroup
import com.letvtor.model.ReplayItem
import com.letvtor.model.ReplayKind
import com.letvtor.model.Service
import com.letvtor.model.AuthRequiredException
import com.letvtor.model.Stream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

object RmcPlus {
    data class Def(val id: String, val name: String, val slug: String, val tnt: Int, val dailymotionId: String)
    data class Session(val token: String)

    val CHANNELS = listOf(
        Def("rmc_bfmtv", "BFM TV", "bfmtv", 13, "xgz4t1"),
        Def("rmc_story", "RMC Story", "rmc_story", 23, "x13p3qi"),
        Def("rmc_decouverte", "RMC Decouverte", "rmc_decouverte", 24, "x90cjq"),
        Def("rmc_life", "RMC Life", "rmc_life", 25, "x90cjq"),
    )

    // Cognito app client id published in rmcplus.fr's JS bundle (getEffectiveAuthenticationClientId)
    private const val CLIENT_ID = "6vkrdqltsl3uknu1d7ahra1lta"
    private const val SIGN_IN = "https://connect.rmcbfm.com/api/sign-in?model=androidtv-ott"
    private const val BFF = "https://bff.rmcplus.fr/v1"
    private const val MODEL = "model=androidtv-ott"
    private const val LICENSE_SERVER = "https://lic.drmtoday.com/license-proxy-widevine/cenc/"
    private const val MAX_RAILS = 10
    private val SKIPPED_RAILS = setOf("direct", "reprise-de-lecture")

    fun def(slug: String): Def? = CHANNELS.firstOrNull { it.slug == slug }

    suspend fun login(email: String, password: String): Session {
        val body = JSONObject().put("email", email).put("password", password).put("clientId", CLIENT_ID)
        val response = Http.post(SIGN_IN, body.toString(), "application/json; charset=UTF-8", mapOf("Accept" to "application/json"))
        if (response.code in listOf(400, 401, 403)) throw IOException("Email ou mot de passe incorrect (RMC+).")
        val result = response.orThrow("RMC+ sign-in").json().obj("AuthenticationResult")
        val token = result.str("IdToken") ?: result.str("AccessToken") ?: throw IOException("Impossible d'obtenir le token RMC+")
        return Session(token)
    }

    suspend fun live(session: Session, def: Def): Stream {
        val payload = Http.get(bffUrl("/composant/contenu/${def.slug}?source=cms&type=player"), bearer(session))
            .orThrow("RMC+ player").json()
        return parseStream(payload) ?: throw AuthRequiredException(Service.RMC)
    }

    internal fun parseStream(payload: JSONObject): Stream? {
        val holder = if (payload.obj("video") != null) payload
        else payload.arr("sections").objects().firstOrNull { it.obj("video") != null } ?: return null
        val video = holder.obj("video")
        val stream = video.obj("stream")
        val url = video.str("url") ?: stream.str("hls") ?: stream.str("dash") ?: return null
        val drm = video.obj("drm")
        val playToken = drm.str("play_token")
        return Stream(
            url = url,
            drm = playToken?.let {
                Drm(drm.obj("widevine").str("license_server_url") ?: LICENSE_SERVER, mapOf("x-dt-auth-token" to it))
            },
            programTitle = holder.str("titre"),
            programImage = holder.obj("background_image").str("url"),
        )
    }

    suspend fun replayCollections(): List<ReplayCollection> = coroutineScope {
        val home = Http.get(bffUrl("/page?page_type=default&page_id=accueil")).orThrow("RMC+ accueil").json()
        home.arr("sections").objects()
            .filter { it.str("type") == "rail" && it.str("titre") != null && it.str("type_tuile") !in SKIPPED_RAILS }
            .take(MAX_RAILS)
            .map { rail -> async { loadRail(rail) } }
            .awaitAll()
            .filterNotNull()
    }

    suspend fun search(query: String): List<ReplayItem> {
        val results = Http.get(bffUrl("/recherche?page_id=recherche&page_type=recherche&query=${urlEncode(query)}"))
            .orThrow("RMC+ recherche").json()
        return results.arr("sections").objects().flatMap { parseItems(it, null) }
    }

    private suspend fun loadRail(rail: JSONObject): ReplayCollection? = try {
        var items = parseItems(rail, null)
        val endpoint = rail.str("endpoint")
        if (items.isEmpty() && endpoint != null) {
            val response = Http.get(bffUrl(endpoint))
            if (response.ok) items = parseItems(response.json(), null)
        }
        if (items.isEmpty()) null else ReplayCollection(rail.str("titre").orEmpty().trim(), items)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        dbg("[RMC+] rail ${rail.str("titre")}: ${e.message}")
        null
    }

    internal fun parseItems(container: JSONObject, programLabel: String?): List<ReplayItem> =
        container.arr("items").objects().mapNotNull { parseItem(it, programLabel) }

    private fun parseItem(raw: JSONObject, programLabel: String?): ReplayItem? {
        val endpoint = raw.arr("call_to_actions").firstObj().str("endpoint") ?: return null
        val image = raw.obj("background_image")
        val label = image.str("alt") ?: raw.str("titre") ?: raw.obj("immersif").str("titre") ?: raw.str("id") ?: return null
        val tag = raw.obj("etiquette")
        val episode = tag.str("saison_episode")
        val numbers = Regex("S(\\d+)\\D+E(\\d+)").find(episode.orEmpty())?.groupValues
        return ReplayItem(
            group = ReplayGroup.RMC,
            kind = if (isPlayer(endpoint)) ReplayKind.EPISODE else ReplayKind.PROGRAM,
            id = raw.str("id") ?: endpoint,
            refId = endpoint,
            title = if (episode != null && numbers == null) "$episode · $label" else label,
            season = numbers?.get(1)?.toIntOrNull(),
            episode = numbers?.get(2)?.toIntOrNull(),
            programLabel = programLabel,
            description = raw.str("description"),
            image = image.str("url"),
            durationSec = parseDuration(tag.str("duree")),
        )
    }

    internal fun parseDuration(label: String?): Long? {
        if (label == null) return null
        val hours = Regex("(\\d+)\\s*h").find(label)?.groupValues?.get(1)?.toLongOrNull() ?: 0
        val minutes = Regex("(\\d+)\\s*m").find(label)?.groupValues?.get(1)?.toLongOrNull() ?: 0
        return (hours * 3600 + minutes * 60).takeIf { it > 0 }
    }

    suspend fun episodes(program: ReplayItem): List<ReplayItem> = coroutineScope {
        val page = Http.get(bffUrl(program.refId)).orThrow("RMC+ programme").json()
        val sections = page.arr("sections").objects()
        // Seasons and category rails are sent empty and loaded on demand
        val loaded = sections.take(MAX_RAILS + 2).map { section ->
            async {
                val endpoint = section.str("endpoint")
                if (section.str("type") != "rail" || section.arr("items").objects().isNotEmpty() || endpoint == null) section
                else runCatching { Http.get(bffUrl(endpoint)).takeIf { it.ok }?.json() }.getOrNull() ?: section
            }
        }.awaitAll()
        val episodes = parseEpisodes(JSONObject().put("sections", JSONArray(loaded)), program.title)
        val items = episodes.ifEmpty { loaded.flatMap { parseItems(it, it.str("titre")) }.distinctBy { it.refId } }
        items.filterNot { it.refId == program.refId }.map { it.copy(image = it.image ?: program.image) }
    }

    internal fun parseEpisodes(page: JSONObject, programLabel: String): List<ReplayItem> {
        val sections = page.arr("sections").objects()
        val episodes = sections
            .filter { it.str("type_tuile") == "episode" || it.str("type") == "mosaique" }
            .flatMap { parseItems(it, programLabel) }
        if (episodes.isNotEmpty()) return episodes
        val hero = sections.firstOrNull { it.str("type") == "herobannerFIP" }.obj("item") ?: return emptyList()
        val item = parseItem(hero, programLabel) ?: return emptyList()
        return listOf(item.copy(title = hero.str("titre") ?: item.title, kind = ReplayKind.EPISODE))
    }

    suspend fun replayStream(session: Session, endpoint: String): Stream {
        val playerEndpoint = if (isPlayer(endpoint)) endpoint else playerEndpoint(endpoint)
        val page = Http.get(bffUrl(playerEndpoint), bearer(session)).orThrow("RMC+ replay").json()
        return parseStream(page) ?: throw AuthRequiredException(Service.RMC)
    }

    private suspend fun playerEndpoint(endpoint: String): String {
        val page = Http.get(bffUrl(endpoint)).orThrow("RMC+ fiche").json()
        return parseEpisodes(page, "").map { it.refId }.firstOrNull(::isPlayer)
            ?: throw IOException("RMC+: aucun contenu lisible")
    }

    private fun isPlayer(endpoint: String) = "page_type=player" in endpoint

    private fun bffUrl(endpoint: String): String {
        if (endpoint.startsWith("http")) return endpoint
        return "$BFF$endpoint${if ('?' in endpoint) '&' else '?'}$MODEL"
    }

    private fun bearer(session: Session) =
        mapOf("Accept" to "application/json", "Authorization" to "Bearer ${session.token}")
}
