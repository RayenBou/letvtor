package com.letvtor.providers

import com.letvtor.core.Http
import com.letvtor.core.arr
import com.letvtor.core.bustUrl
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
import org.json.JSONObject
import java.io.IOException

object Arte {
    private const val LIVE_HLS = "https://artesimulcast.akamaized.net/hls/live/2031003/artelive_fr/index.m3u8"
    private val SKIPPED_ZONES = setOf("genres_HOME", "playlists_HOME")

    suspend fun live(): Stream {
        val metadata = runCatching {
            Http.get("https://api.arte.tv/api/player/v2/config/fr/LIVE").takeIf { it.ok }
                ?.json().obj("data").obj("attributes").obj("metadata")
        }.getOrNull()
        return Stream(
            url = LIVE_HLS,
            programTitle = metadata.str("title"),
            programImage = metadata.arr("images").firstObj().str("url"),
        )
    }

    suspend fun replayCollections(): List<ReplayCollection> {
        val home = Http.get(
            bustUrl("https://api.arte.tv/api/emac/v4/fr/web/pages/HOME"),
            mapOf("Accept" to "application/json", "Cache-Control" to "no-cache"),
        ).orThrow("Arte HOME").json()
        return parseCollections(home)
    }

    suspend fun search(query: String): List<ReplayItem> {
        val results = Http.get("https://api.arte.tv/api/emac/v4/fr/web/pages/SEARCH?query=${urlEncode(query)}&page=1&limit=20")
            .orThrow("Arte recherche").json()
        return parseCollections(results).flatMap { it.items }
    }

    internal fun parseCollections(home: JSONObject): List<ReplayCollection> =
        (home.arr("zones") ?: home.obj("value").arr("zones")).objects()
            .filterNot { it.str("code") in SKIPPED_ZONES }
            .mapNotNull { zone ->
                val items = zone.obj("content").arr("data").objects().mapNotNull(::parseTeaser)
                if (items.isEmpty()) null else ReplayCollection(zone.str("title") ?: "(sans titre)", items)
            }

    private fun parseTeaser(raw: JSONObject): ReplayItem? {
        val programId = raw.str("programId") ?: raw.obj("clip").str("id") ?: return null
        return ReplayItem(
            group = ReplayGroup.ARTE,
            kind = ReplayKind.EPISODE,
            id = raw.str("id") ?: programId,
            refId = programId,
            title = raw.str("title") ?: "(sans titre)",
            programLabel = raw.str("subtitle"),
            description = raw.str("shortDescription"),
            image = raw.obj("mainImage").str("url")?.replace("__SIZE__", "720x405"),
            durationSec = raw.long("duration"),
        )
    }

    suspend fun replayUrl(programId: String): String {
        val config = Http.get(
            bustUrl("https://api.arte.tv/api/player/v2/config/fr/$programId"),
            mapOf("Cache-Control" to "no-cache"),
        ).orThrow("Arte player").json()
        val streams = config.obj("data").obj("attributes").arr("streams").objects()
        val french = streams.firstOrNull { stream ->
            stream.str("versionCode").orEmpty().contains("VF") ||
                stream.arr("versions").objects().any { it.obj("eStat").str("ml4") == "VF" }
        }
        return (french ?: streams.firstOrNull()).str("url") ?: throw IOException("Arte: pas de flux disponible")
    }
}
