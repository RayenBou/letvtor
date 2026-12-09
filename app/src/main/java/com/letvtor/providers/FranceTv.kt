package com.letvtor.providers

import com.letvtor.core.Http
import com.letvtor.core.NO_CACHE
import com.letvtor.core.arr
import com.letvtor.core.bustUrl
import com.letvtor.core.dbg
import com.letvtor.core.firstObj
import com.letvtor.core.long
import com.letvtor.core.obj
import com.letvtor.core.objects
import com.letvtor.core.str
import com.letvtor.core.urlEncode
import com.letvtor.model.ReplayCollection
import com.letvtor.model.ReplayGroup
import com.letvtor.model.ReplayItem
import com.letvtor.model.ReplayKind
import com.letvtor.model.Stream
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

object FranceTv {
    data class Def(val id: String, val name: String, val slug: String, val broadcastId: String, val tnt: Int)

    val CHANNELS = listOf(
        Def("france2", "France 2", "france-2", "006194ea-117d-4bcf-94a9-153d999c59ae", 2),
        Def("france3", "France 3", "france-3", "29bdf749-7082-4426-a4f3-595cc436aa0d", 3),
        Def("france4", "France 4", "france-4", "9a6a7670-dde9-4264-adbc-55b89558594b", 4),
        Def("france5", "France 5", "france-5", "45007886-f3ff-4b3e-9706-1ef1014c5a60", 5),
        Def("franceinfo", "France Info", "franceinfo", "35be22fb-1569-43ff-857c-99bf81defa2e", 16),
        Def("lcp", "LCP", "lcp", "733d60e7-914f-40ed-b296-0ddbc4b6d414", 8),
    )

    fun def(id: String): Def? = CHANNELS.firstOrNull { it.id == id }

    suspend fun live(def: Def): Stream {
        val program = currentProgram(def)
        return Stream(videoUrl(def.broadcastId), programTitle = program?.first, programImage = program?.second)
    }

    private suspend fun currentProgram(def: Def): Pair<String?, String?>? = try {
        val response = Http.get(channelUrl(def.slug))
        if (response.ok) parseLiveProgram(response.json()) else null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        dbg("[FranceTV] programme ${def.name}: ${e.message}")
        null
    }

    internal fun parseLiveProgram(channel: JSONObject): Pair<String?, String?>? {
        val live = channel.arr("collections").objects().firstOrNull { it.str("type") == "live" }
        val item = live.arr("items").firstObj() ?: return null
        return item.str("title") to pickImage(item.arr("images"))
    }

    internal fun pickImage(images: JSONArray?): String? {
        val all = images.objects()
        val wide = all.firstOrNull { it.str("type") == "vignette_16x9" && it.obj("urls") != null }
        val urls = (wide ?: all.firstOrNull { it.obj("urls") != null }).obj("urls")
        return urls.str("w:800") ?: urls.str("w:400") ?: urls.str("w:1024")
    }

    suspend fun videoUrl(videoId: String): String {
        val api = "https://k7.ftven.fr/videos/$videoId?country_code=FR&capabilities=drm&os=androidtv" +
            "&diffusion_mode=tunnel_first&offline=false"
        val video = Http.get(bustUrl(api), NO_CACHE).orThrow("k7.ftven.fr").json().obj("video")
        val url = video.str("url") ?: throw IOException("Pas de flux disponible")
        val tokenBase = video.str("token") ?: video.obj("token").let { it.str("akamai") ?: it.str("drm") }
            ?: return url
        val tokenUrl = bustUrl("$tokenBase${if ('?' in tokenBase) '&' else '?'}url=${urlEncode(url)}")
        val token = Http.get(tokenUrl, NO_CACHE)
        if (!token.ok) return url
        return token.json().str("url") ?: url
    }

    val REPLAY_CHANNELS = CHANNELS.map { it.slug to it.name }

    suspend fun replayCollections(slug: String): List<ReplayCollection> {
        val channel = Http.get(bustUrl(channelUrl(slug)), NO_CACHE).orThrow("FTV channel").json()
        return parseReplayCollections(channel)
    }

    suspend fun search(query: String): List<ReplayItem> {
        val results = Http.get("https://api-mobile.yatta.francetv.fr/apps/search?term=${urlEncode(query)}&platform=apps")
            .orThrow("FTV recherche").json()
        return parseReplayCollections(results).flatMap { it.items }
    }

    internal fun parseReplayCollections(channel: JSONObject): List<ReplayCollection> =
        channel.arr("collections").objects()
            .filter { it.str("type") != "live" }
            .mapNotNull { collection ->
                val items = collection.arr("items").objects().mapNotNull(::parseReplayItem)
                if (items.isEmpty()) null else ReplayCollection(collection.str("label") ?: "(sans titre)", items)
            }

    private fun parseReplayItem(raw: JSONObject): ReplayItem? {
        val siId = raw.str("si_id") ?: return null
        return ReplayItem(
            group = ReplayGroup.FRANCETV,
            kind = ReplayKind.EPISODE,
            id = raw.str("id") ?: siId,
            refId = siId,
            title = raw.str("episode_title") ?: raw.str("title") ?: raw.str("headline_title") ?: "(sans titre)",
            programLabel = raw.obj("program").str("label"),
            description = raw.str("description"),
            image = pickImage(raw.arr("images")),
            durationSec = raw.long("duration"),
        )
    }

    private fun channelUrl(slug: String) = "https://api-mobile.yatta.francetv.fr/apps/channels/$slug?platform=apps"
}
