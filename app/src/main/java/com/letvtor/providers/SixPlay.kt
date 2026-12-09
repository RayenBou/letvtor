package com.letvtor.providers

import com.letvtor.core.Http
import com.letvtor.core.arr
import com.letvtor.core.dbg
import com.letvtor.core.firstObj
import com.letvtor.core.formBody
import com.letvtor.core.int
import com.letvtor.core.long
import com.letvtor.core.obj
import com.letvtor.core.objects
import com.letvtor.core.str
import com.letvtor.model.AuthRequiredException
import com.letvtor.model.Drm
import com.letvtor.model.ReplayCollection
import com.letvtor.model.ReplayGroup
import com.letvtor.model.ReplayItem
import com.letvtor.model.ReplayKind
import com.letvtor.model.Service
import com.letvtor.model.Stream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.UUID

object SixPlay {
    data class Def(val id: String, val name: String, val code: String, val tnt: Int, val layoutId: String = code.lowercase())
    data class Session(val jwt: String, val uid: String)

    val CHANNELS = listOf(
        Def("6p_m6", "M6", "M6", 6),
        Def("6p_w9", "W9", "W9", 9),
        Def("6p_6ter", "6ter", "6T", 22, layoutId = "6ter"),
        Def("6p_gulli", "Gulli", "gulli", 12),
    )

    private const val FALLBACK_API_KEY = "3_hH5KBv25qZTd_sURpixbQW6a4OsiIzIEF2Ei_2H7TXTGLJb_1Hr4THKZianCQhWK"
    private const val LAYOUT = "https://layout.6cloud.fr/front/v1/m6web/m6group_web"
    private const val MIDDLEWARE = "https://android.middleware.6play.fr/6play/v2/platforms/m6group_androidmob/services/6play"
    private const val LICENSE_SERVER = "https://lic.drmtoday.com/license-proxy-widevine/cenc/"
    private const val IMAGES = "https://images.6play.fr/v1/images"
    private val CUSTOMER = mapOf("x-customer-name" to "m6web")
    private val IMAGE_ROLES = listOf("vignette", "flat_rectangle", "jumbotron", "carrousel", "totem", "logo")
    private val BACKDROP_ROLES = listOf("backdropWide", "jumbotron", "mea", "cover")
    private val NUMBERED_TITLE = Regex("^S(\\d+)\\s*E(\\d+)\\s*-\\s*(.+)$")
    // The API lists brand folders first; surface the genres people actually browse
    private val FOLDERS = listOf(
        "Séries", "Divertissement", "Info et Société", "Séries-réalité", "Cinéma", "Téléfilms", "Magazine",
        "Documentaire", "Séries françaises", "Séries US", "Policier", "Humour", "Jeunesse", "Cuisine",
        "Maison & Déco", "Sport",
    )

    fun def(code: String): Def? = CHANNELS.firstOrNull { it.code == code }

    suspend fun login(email: String, password: String): Session {
        val gigya = gigyaLogin(email, password, apiKey())
        val uid = gigya.str("UID").orEmpty()
        val deviceId = "_luid_${UUID.randomUUID()}"
        val userJwt = jwt(gigya, deviceId, null)
        val profile = firstProfile(uid, userJwt)
        dbg("6play : profil ${if (profile != null) "trouvé" else "absent"}")
        return Session(profile?.let { jwt(gigya, deviceId, it) } ?: userJwt, uid)
    }

    private suspend fun jwt(gigya: JSONObject, deviceId: String, profileUid: String?): String = Http.get(
        "https://front-auth.6cloud.fr/v2/platforms/m6group_web/getJwt",
        CUSTOMER + mapOf(
            "x-auth-gigya-signature" to gigya.str("UIDSignature").orEmpty(),
            "x-auth-gigya-signature-timestamp" to gigya.str("signatureTimestamp").orEmpty(),
            "x-auth-gigya-uid" to gigya.str("UID").orEmpty(),
            "x-auth-device-id" to deviceId,
        ) + (profileUid?.let { mapOf("X-Auth-profile-id" to it) } ?: emptyMap()),
    ).orThrow("JWT").json().str("token") ?: throw IOException("Impossible d'obtenir le token JWT")

    private suspend fun firstProfile(uid: String, jwt: String): String? = try {
        val result = Http.get(
            "https://6play-users.6play.fr/v2/platforms/m6group_web/users/$uid/profiles",
            CUSTOMER + mapOf("Authorization" to "Bearer $jwt"),
        )
        dbg("6play profils HTTP ${result.code}")
        val body = result.body.trim()
        val list = if (body.startsWith("[")) JSONArray(body).objects() else JSONObject(body).let { o ->
            o.keys().asSequence().map { o.opt(it) }.filterIsInstance<JSONArray>().firstOrNull()?.objects().orEmpty()
        }
        list.firstOrNull()?.let { it.str("uid") ?: it.str("profileUid") ?: it.str("id") }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        dbg("6play profils : ${e.message}")
        null
    }

    private suspend fun apiKey(): String = try {
        val html = Http.get("https://www.6play.fr/connexion").body
        val bundle = Regex("main-(.*?)\\.bundle\\.js").find(html)?.groupValues?.get(1)
        val script = bundle?.let { Http.get("https://www.6play.fr/main-$it.bundle.js").body }.orEmpty()
        Regex("\"eu1\\.gigya\\.com\",key:\"(.*?)\"").find(script)?.groupValues?.get(1) ?: FALLBACK_API_KEY
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        FALLBACK_API_KEY
    }

    private suspend fun gigyaLogin(email: String, password: String, apiKey: String): JSONObject {
        val body = formBody(
            "loginID" to email, "password" to password, "apiKey" to apiKey,
            "format" to "json", "targetEnv" to "jssdk",
        )
        val response = Http.post("https://login-gigya.m6.fr/accounts.login", body, "application/x-www-form-urlencoded")
            .orThrow("Gigya").json()
        Gigya.check(response, "6play")
        return response
    }

    suspend fun live(session: Session, def: Def): Stream {
        val url = "$MIDDLEWARE/live?channel=${def.code}&with=service_display_images,nextdiffusion,extra_data"
        val live = parseLive(Http.get(url, CUSTOMER).orThrow("Live API").json())
            ?: throw IOException("Pas de flux live pour ${def.name}")
        val signed = signedLiveUrl(session, def)
        dbg("6play ${def.name} : ${if (signed != null) "flux signé" else "flux non signé"}")
        val stream = live.stream.copy(url = signed ?: live.stream.url)
        if (!live.needsDrm && signed == null) return stream
        return stream.copy(drm = drm(session, "live/dashcenc_${def.code}", "6play"))
    }

    // Since December 2026 the stream router rejects live manifests without the srtoken that only the layout API hands out.
    private suspend fun signedLiveUrl(session: Session, def: Def): String? = try {
        val url = "$LAYOUT/main/token-web-32/live/${def.layoutId}/layout?nbPages=2&blockPage=1"
        parseLayoutLive(Http.get(url, CUSTOMER + mapOf("Authorization" to "Bearer ${session.jwt}")).orThrow("Layout live").json())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        dbg("6play ${def.name} : layout indisponible (${e.message})")
        null
    }

    internal fun parseLayoutLive(response: JSONObject): String? {
        val assets = mutableListOf<JSONObject>()
        fun walk(node: Any?) {
            when (node) {
                is JSONObject -> {
                    node.optJSONObject("video")?.optJSONArray("assets")?.let { assets += it.objects() }
                    node.keys().forEach { walk(node.opt(it)) }
                }
                is JSONArray -> for (i in 0 until node.length()) walk(node.opt(i))
            }
        }
        walk(response)
        val dash = assets.filter { it.str("format") == "dashcenc" && "srtoken=" in it.str("path").orEmpty() }
        return (dash.firstOrNull { it.str("video_quality") == "sd" } ?: dash.firstOrNull())?.str("path")
    }

    internal class Live(val stream: Stream, val needsDrm: Boolean)

    internal fun parseLive(response: JSONObject): Live? {
        val key = response.keys().asSequence().firstOrNull() ?: return null
        val item = response.arr(key).firstObj() ?: return null
        val assets = item.obj("live").arr("assets").objects()
        if (assets.isEmpty()) return null

        val program = item.obj("program")
        val imageKey = item.obj("display_image").str("external_key") ?: program.arr("images").objects().let { images ->
            (images.firstOrNull { it.str("role") == "vignette" }
                ?: images.firstOrNull { it.str("role") == "jumbotron" }
                ?: images.firstOrNull()).str("external_key")
        }
        val title = program.str("title") ?: item.str("title")
        val image = imageKey?.let { "$IMAGES/$it/raw" }

        fun type(asset: JSONObject) = asset.str("type").orEmpty()
        val hls = assets.firstOrNull { type(it) == "delta_hls_h264" && it.str("video_quality") == "hd" }
            ?: assets.firstOrNull { type(it) == "delta_hls_h264" }
            ?: assets.firstOrNull { type(it) == "usp_hls_h264" }
            ?: assets.firstOrNull { "hls" in type(it) && "cenc" !in type(it) }
        val dash = assets.firstOrNull { type(it) == "delta_dashcenc_h264" }
            ?: assets.firstOrNull { type(it) == "usp_dashcenc_h264" }
            ?: assets.firstOrNull { "dash" in type(it) }
        val asset = hls ?: dash ?: assets.first()
        val url = asset.str("full_physical_path") ?: return null
        return Live(Stream(url, programTitle = title, programImage = image), needsDrm = hls == null && dash != null)
    }

    private suspend fun drm(session: Session, path: String, service: String): Drm {
        val url = "https://drm.6cloud.fr/v1/customers/m6web/platforms/m6group_web/services/$service" +
            "/users/${session.uid}/$path/upfront-token"
        val token = Http.get(
            url,
            mapOf(
                "X-Customer-Name" to "m6web",
                "X-Client-Release" to "5.103.3",
                "Authorization" to "Bearer ${session.jwt}",
            ),
        ).orThrow("6play DRM token").json().str("token") ?: throw IOException("Impossible d'obtenir le token DRM")
        return Drm(LICENSE_SERVER, mapOf("x-dt-auth-token" to token))
    }

    suspend fun replayCollections(): List<ReplayCollection> = coroutineScope {
        val folders = Http.get(
            "https://pc.middleware.6play.fr/6play/v2/platforms/m6group_web/services/6play/folders?limit=80&offset=0",
            CUSTOMER,
        ).orThrow("6play folders").jsonArray().objects().filter { it.int("id") != null && it.str("name") != null }
        val wanted = FOLDERS.mapNotNull { name -> folders.firstOrNull { it.str("name") == name } }

        wanted.ifEmpty { folders.take(12) }.map { folder ->
            async {
                try {
                    val url = "$MIDDLEWARE/folders/${folder.int("id")}/programs?limit=30&offset=0&csa=6&with=parentcontext"
                    val response = Http.get(url, CUSTOMER)
                    val programs = if (response.ok) parsePrograms(response.jsonArray()) else emptyList()
                    if (programs.isEmpty()) null else ReplayCollection(folder.str("name").orEmpty(), programs)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    dbg("[6play] dossier ${folder.int("id")}: ${e.message}")
                    null
                }
            }
        }.awaitAll().filterNotNull()
    }

    // 6play's own search index (Algolia): typo-tolerant and covers the whole catalogue
    suspend fun search(query: String): List<ReplayItem> {
        val request = JSONObject()
            .put("indexName", "rtlmutu_prod_bedrock_layout_items_v2_m6web_main")
            .put("query", query)
            .put("params", "hitsPerPage=30&facetFilters=[[\"metadata.item_type:program\"],[\"metadata.platforms_assets:m6group_web\"]]")
        val body = JSONObject().put("requests", JSONArray().put(request)).toString()
        val response = Http.post(
            "https://nhacvivxxk-dsn.algolia.net/1/indexes/*/queries",
            body,
            "application/x-www-form-urlencoded",
            mapOf("x-algolia-api-key" to "6ef59fc6d78ac129339ab9c35edd41fa", "x-algolia-application-id" to "NHACVIVXXK"),
        ).orThrow("6play recherche").json()
        return parseSearch(response)
    }

    internal fun parseSearch(response: JSONObject): List<ReplayItem> =
        response.arr("results").firstObj().arr("hits").objects().mapNotNull { hit ->
            val id = hit.obj("content").str("id") ?: return@mapNotNull null
            val content = hit.obj("item").obj("itemContent")
            val image = content.obj("image").str("id")?.let { "$IMAGES/$it/raw" }
            ReplayItem(
                group = ReplayGroup.SIXPLAY,
                kind = ReplayKind.PROGRAM,
                id = id,
                refId = id,
                title = content.str("title") ?: return@mapNotNull null,
                description = content.str("description"),
                image = image,
                backdrop = image,
            )
        }

    internal fun parsePrograms(programs: JSONArray): List<ReplayItem> = programs.objects().mapNotNull { program ->
        val id = program.str("id") ?: return@mapNotNull null
        ReplayItem(
            group = ReplayGroup.SIXPLAY,
            kind = ReplayKind.PROGRAM,
            id = id,
            refId = id,
            title = program.str("label") ?: program.str("title") ?: "(sans titre)",
            description = program.str("description"),
            image = pickImage(program),
            backdrop = pickImage(program, BACKDROP_ROLES),
        )
    }

    suspend fun episodes(program: ReplayItem): List<ReplayItem> {
        val url = "$MIDDLEWARE/programs/${program.refId}/videos?csa=6&with=clips,freemiumpacks&type=vi&limit=50&offset=0"
        return Http.get(url, CUSTOMER).orThrow("6play episodes").jsonArray().objects().mapNotNull { video ->
            val id = video.str("id") ?: return@mapNotNull null
            val numbered = NUMBERED_TITLE.find(video.str("title").orEmpty())?.groupValues
            ReplayItem(
                group = ReplayGroup.SIXPLAY,
                kind = ReplayKind.EPISODE,
                id = id,
                refId = id,
                title = numbered?.get(3) ?: episodeLabel(video),
                programLabel = program.title,
                description = video.str("description"),
                image = pickImage(video) ?: program.image,
                durationSec = video.long("duration"),
                backdrop = program.backdrop,
                season = numbered?.get(1)?.toIntOrNull() ?: video.int("season")?.takeIf { it > 0 },
                episode = numbered?.get(2)?.toIntOrNull() ?: video.int("episode")?.takeIf { it > 0 },
                date = video.str("publication_date")?.take(10)?.split("-")?.reversed()?.joinToString("/"),
            )
        }
    }

    internal fun episodeLabel(video: JSONObject): String {
        val title = video.str("title") ?: "(sans titre)"
        val season = video.int("season")
        val episode = video.int("episode")
        val subtitle = video.str("subtitle")
        return when {
            season != null && season > 0 && episode != null && episode > 0 -> "S${season}E$episode · $title"
            subtitle != null -> "$title — $subtitle"
            else -> title
        }
    }

    suspend fun replayStream(session: Session?, videoId: String): Stream {
        val video = Http.get("$MIDDLEWARE/videos/$videoId?csa=6&with=clips,freemiumpacks", CUSTOMER)
            .orThrow("6play manifest").json()
        val assets = video.arr("clips").firstObj().arr("assets").objects()
        fun type(asset: JSONObject) = asset.str("type").orEmpty().lowercase()
        val hls = assets.firstOrNull { "hls" in type(it) && "cenc" !in type(it) }
        hls?.str("full_physical_path")?.let { return Stream(it) }
        val dash = assets.firstOrNull { type(it) == "usp_dashcenc_h264" }
            ?: assets.firstOrNull { type(it) == "delta_dashcenc_h264" }
            ?: assets.firstOrNull { "dash" in type(it) && "cenc" in type(it) }
        val url = dash.str("full_physical_path") ?: throw IOException("Aucun flux DASH/HLS exploitable")
        return Stream(url, drm = drm(session ?: throw AuthRequiredException(Service.SIXPLAY), "videos/$videoId", "m6replay"))
    }

    private fun pickImage(item: JSONObject, roles: List<String> = IMAGE_ROLES): String? {
        val images = item.arr("images").objects().filter { it.str("external_key") != null }
        val image = roles.firstNotNullOfOrNull { role -> images.firstOrNull { it.str("role") == role } }
            ?: images.firstOrNull()
        return image.str("external_key")?.let { "$IMAGES/$it/raw" }
    }
}

internal object Gigya {
    fun check(response: JSONObject, label: String) {
        val code = response.int("errorCode") ?: 0
        if (code == 0) return
        throw IOException(
            when (code) {
                403042 -> "Email ou mot de passe incorrect ($label)."
                403043 -> "Mot de passe incorrect ($label)."
                403120 -> "Compte bloqué, trop de tentatives ($label)."
                else -> response.str("errorMessage") ?: "Erreur Gigya $label ($code)"
            },
        )
    }
}
