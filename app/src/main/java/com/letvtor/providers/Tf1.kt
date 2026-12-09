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
import com.letvtor.core.queryString
import com.letvtor.core.str
import com.letvtor.core.urlEncode
import com.letvtor.model.Drm
import com.letvtor.model.ReplayCollection
import com.letvtor.model.ReplayGroup
import com.letvtor.model.ReplayItem
import com.letvtor.model.ReplayKind
import com.letvtor.model.Stream
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

object Tf1 {
    data class Def(val id: String, val name: String, val code: String, val tnt: Int)
    data class Session(val token: String)

    val CHANNELS = listOf(
        Def("tf1_tf1", "TF1", "TF1", 1),
        Def("tf1_tmc", "TMC", "TMC", 10),
        Def("tf1_tfx", "TFX", "TFX", 11),
        Def("tf1_lci", "LCI", "LCI", 15),
        Def("tf1_series", "TF1 Series Films", "TF1-SERIES-FILMS", 20),
    )

    private const val GIGYA_API_KEY = "3_hWgJdARhz_7l1oOp3a8BDLoR9cuWZpUaKG4aqF7gum9_iK3uTZ2VlDBl8ANf8FVk"
    private const val GRAPHQL = "https://www.tf1.fr/graphql/web"
    private const val MEDIAINFO = "https://mediainfo.tf1.fr/mediainfocombo"
    private val CONSENT_IDS = listOf(
        "1", "2", "3", "4", "10001", "10003", "10005", "10007", "10013", "10015", "10017", "10019", "10009",
        "10011", "13002", "13001", "10004", "10014", "10016", "10018", "10020", "10010", "10012", "10006", "10008",
    )
    private val GRAPHQL_HEADERS = mapOf(
        "content-type" to "application/json",
        "referer" to "https://www.tf1.fr/programmes-tv",
        "Cache-Control" to "no-cache",
    )
    private val LICENSE_HEADERS = mapOf("Content-Type" to "application/octet-stream")
    private val REPLAY_CHANNELS = listOf(
        "tf1" to "TF1", "tmc" to "TMC", "tfx" to "TFX", "lci" to "LCI", "tf1-series-films" to "TF1 Séries Films",
    )

    fun def(code: String): Def? = CHANNELS.firstOrNull { it.code == code }

    suspend fun login(email: String, password: String): Session {
        val form = formBody(
            "loginID" to email, "password" to password, "apiKey" to GIGYA_API_KEY,
            "format" to "json", "targetEnv" to "jssdk",
        )
        val gigya = Http.post("https://compte.tf1.fr/accounts.login", form, "application/x-www-form-urlencoded")
            .orThrow("TF1 Gigya").json()
        Gigya.check(gigya, "TF1+")

        val body = JSONObject()
            .put("uid", gigya.str("UID"))
            .put("signature", gigya.str("UIDSignature"))
            .put("timestamp", gigya.str("signatureTimestamp")?.toLongOrNull() ?: 0)
            .put("consent_ids", JSONArray(CONSENT_IDS))
        val token = Http.post("https://www.tf1.fr/token/gigya/web", body.toString(), "application/json")
            .orThrow("TF1 token").json().str("token") ?: throw IOException("Impossible d'obtenir le token TF1")
        return Session(token)
    }

    suspend fun live(session: Session, def: Def): Stream {
        val url = "$MEDIAINFO/L_${def.code}?context=MYTF1&pver=5014000&platform=web&format=hls"
        val info = Http.get(url, bearer(session)).orThrow("TF1 mediainfo").json()
        return parseLive(info) ?: throw IOException("Pas de flux pour ${def.name}")
    }

    internal fun parseLive(info: JSONObject): Stream? {
        val delivery = info.obj("delivery")
        val url = delivery.str("url") ?: return null
        val media = info.obj("media")
        val license = delivery.obj("drms").obj("widevine").str("url")
        return Stream(
            url = url,
            drm = license?.let { Drm(it, LICENSE_HEADERS) },
            programTitle = media.str("title") ?: info.obj("channel").str("name"),
            programImage = media.str("preview") ?: media.obj("image").str("url") ?: media.str("image")
                ?: info.obj("decoration").obj("image").str("url"),
        )
    }

    suspend fun replayCollections(): List<ReplayCollection> = REPLAY_CHANNELS.mapNotNull { (slug, label) ->
        try {
            val variables = """{"context":{"persona":"PERSONA_2","application":"WEB","device":"DESKTOP","os":"WINDOWS"},""" +
                """"filter":{"channel":"$slug"},"offset":0,"limit":100}"""
            val response = Http.get("$GRAPHQL?id=483ce0f&variables=${urlEncode(variables)}", GRAPHQL_HEADERS)
            val programs = if (response.ok) parsePrograms(response.json()) else emptyList()
            if (programs.isEmpty()) null else ReplayCollection(label, programs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            dbg("[TF1] replay $slug: ${e.message}")
            null
        }
    }

    internal fun parsePrograms(response: JSONObject): List<ReplayItem> =
        response.obj("data").obj("programs").arr("items").objects().mapNotNull { program ->
            val slug = program.str("slug") ?: return@mapNotNull null
            val decoration = program.obj("decoration")
            ReplayItem(
                group = ReplayGroup.TF1,
                kind = ReplayKind.PROGRAM,
                id = slug,
                refId = slug,
                title = program.str("name") ?: decoration.str("label") ?: program.str("label") ?: "(sans titre)",
                description = decoration.str("description"),
                image = pickImage(program),
            )
        }

    suspend fun episodes(program: ReplayItem): List<ReplayItem> {
        val variables = """{"programSlug":"${program.refId}","offset":0,"limit":50,""" +
            """"sort":{"type":"DATE","order":"DESC"},"types":["REPLAY"]}"""
        val response = Http.get("$GRAPHQL?id=a6f9cf0e&variables=${urlEncode(variables)}", GRAPHQL_HEADERS)
            .orThrow("TF1 videos").json()
        return response.obj("data").obj("programBySlug").obj("videos").arr("items").objects().mapNotNull { video ->
            val id = video.str("id") ?: return@mapNotNull null
            val decoration = video.obj("decoration")
            ReplayItem(
                group = ReplayGroup.TF1,
                kind = ReplayKind.EPISODE,
                id = id,
                refId = id,
                title = decoration.str("label") ?: video.str("title") ?: "(sans titre)",
                programLabel = program.title,
                description = decoration.str("description"),
                image = pickImage(video) ?: program.image,
                durationSec = video.long("duration"),
            )
        }
    }

    suspend fun replayStream(session: Session, videoId: String): Stream {
        val query = queryString(
            "context" to "MYTF1", "pver" to "5010000", "platform" to "web", "device" to "desktop",
            "os" to "linux", "osVersion" to "unknown", "topDomain" to "https://www.tf1.fr",
            "playerVersion" to "5.19.0", "productName" to "mytf1", "productVersion" to "3.22.0",
        )
        val delivery = Http.get("$MEDIAINFO/$videoId?$query", bearer(session) + ("Cache-Control" to "no-cache"))
            .orThrow("TF1 mediainfo").json().obj("delivery")
        val code = delivery.int("code") ?: 0
        if (code >= 400) throw IOException("TF1 delivery error $code")
        val url = delivery.str("url") ?: throw IOException("TF1: pas de flux")
        val license = delivery.arr("drms").firstObj().str("url")
        return Stream(url, drm = license?.let { Drm(it, LICENSE_HEADERS) })
    }

    private fun bearer(session: Session) = mapOf("Authorization" to "Bearer ${session.token}")

    private fun pickImage(item: JSONObject): String? {
        val decoration = item.obj("decoration").obj("image")
        val image = item.obj("image")
        return listOf(
            decoration.arr("sources"), decoration.arr("sourcesWithScales"),
            image.arr("sources"), image.arr("sourcesWithScales"),
        ).firstNotNullOfOrNull { it.firstObj().str("url") }
            ?: decoration.str("url")
            ?: item.obj("decoration").obj("background").arr("sources").firstObj().str("url")
            ?: image.str("url")
    }
}
