package com.letvtor.providers

import com.letvtor.core.Http
import com.letvtor.core.arr
import com.letvtor.core.firstObj
import com.letvtor.core.obj
import com.letvtor.core.str
import com.letvtor.core.urlEncode
import com.letvtor.model.Stream
import org.json.JSONObject
import java.io.IOException

object Dailymotion {
    data class Def(val id: String, val name: String, val tnt: Int, val videoId: String, val embedder: String? = null)

    val CHANNELS = listOf(
        Def("dm_publicsenat", "Public Senat", 8, "xkxbzc", "https://www.publicsenat.fr/"),
        Def("dm_cnews", "CNews", 14, "x3b68jn"),
        Def("dm_cstar", "CStar", 17, "x5gv5v0"),
        Def("dm_t18", "T18", 18, "x9jhhyc", "https://t18.fr/"),
        Def("dm_lequipe", "L'Equipe", 21, "x2lefik"),
    )

    fun def(id: String): Def? = CHANNELS.firstOrNull { it.id == id }

    suspend fun stream(videoId: String, embedder: String? = null): Stream {
        val metadata = metadata(videoId, embedder)
        val hls = metadata.obj("qualities").arr("auto").firstObj().str("url")
            ?: throw IOException("No HLS stream in DM metadata")
        return Stream(hls, programTitle = metadata.str("title"), programImage = thumbnail(metadata))
    }

    suspend fun thumbnail(videoId: String): String? =
        runCatching { thumbnail(metadata(videoId, null)) }.getOrNull()

    private suspend fun metadata(videoId: String, embedder: String?): JSONObject {
        val url = "https://www.dailymotion.com/player/metadata/video/$videoId" +
            (embedder?.let { "?embedder=${urlEncode(it)}" } ?: "")
        val headers = embedder?.let { mapOf("Referer" to it) } ?: emptyMap()
        val metadata = Http.get(url, headers).orThrow("DM metadata").json()
        metadata.obj("error")?.let { error ->
            throw IOException("DM error ${error.str("code")}: ${error.str("raw_message") ?: error.str("message")}")
        }
        return metadata
    }

    internal fun thumbnail(metadata: JSONObject): String? {
        val posters = metadata.obj("posters")
        val thumbnails = metadata.obj("thumbnails")
        return posters.str("720") ?: posters.str("480") ?: posters.str("240")
            ?: thumbnails.str("720") ?: thumbnails.str("480") ?: thumbnails.str("360") ?: thumbnails.str("240")
            ?: metadata.str("poster_url") ?: metadata.str("thumbnail_url")
    }
}
