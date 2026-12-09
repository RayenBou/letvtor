package com.letvtor.providers

import com.letvtor.core.Http
import com.letvtor.core.arr
import com.letvtor.core.firstObj
import com.letvtor.core.obj
import com.letvtor.core.objects
import com.letvtor.core.str
import com.letvtor.model.Drm
import com.letvtor.model.Stream
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object Novo19 {
    private const val BASE = "https://exposure.api.redbee.live/v2/customer/OuestFrance/businessunit/novoplus"
    private const val ASSET = "novo19_565BFFb"
    private const val WIDEVINE = "com.widevine.alpha"

    suspend fun live(): Stream = coroutineScope {
        val program = async { runCatching { currentProgram() }.getOrNull() }
        val stream = entitlement(anonymousToken())
        val (title, image) = program.await() ?: (null to null)
        stream.copy(programTitle = title, programImage = image)
    }

    private suspend fun anonymousToken(): String {
        val body = """{"device":{"name":"Browser","type":"WEB"},"deviceId":"letvtor-novo19-device"}"""
        return Http.post("$BASE/auth/anonymous", body, "application/json").orThrow("Novo19 auth")
            .json().str("sessionToken") ?: throw IOException("Novo19: pas de token")
    }

    private suspend fun entitlement(token: String): Stream {
        val play = Http.get("$BASE/entitlement/$ASSET/play", mapOf("Authorization" to "Bearer $token"))
            .orThrow("Novo19 entitlement").json()
        return pickFormat(play) ?: throw IOException("Novo19: aucun format disponible")
    }

    internal fun pickFormat(play: JSONObject): Stream? {
        val formats = play.arr("formats").objects()
        val dash = formats.firstOrNull { it.str("format") == "DASH" && it.obj("drm").obj(WIDEVINE) != null }
        val hls = formats.firstOrNull { it.str("format") == "HLS" && it.obj("drm") == null }
        val format = dash ?: hls ?: formats.firstOrNull() ?: return null
        val url = format.str("mediaLocator") ?: return null
        val license = format.obj("drm").obj(WIDEVINE).str("licenseServerUrl")
        return Stream(url, drm = license?.let { Drm(it) })
    }

    private suspend fun currentProgram(): Pair<String?, String?>? {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = UTC }.format(Date())
        val epg = Http.get("$BASE/epg/$ASSET/date/$today")
        if (!epg.ok) return null
        return parseCurrentProgram(epg.json(), System.currentTimeMillis())
    }

    internal fun parseCurrentProgram(epg: JSONObject, now: Long): Pair<String?, String?>? {
        val programs = epg.arr("programs").objects()
        val current = programs.firstOrNull { now >= millis(it.str("startTime")) && now < millis(it.str("endTime")) }
            ?: programs.lastOrNull { millis(it.str("startTime")) <= now }
            ?: return null
        val localized = current.obj("asset").arr("localized").firstObj()
        val images = localized.arr("images").objects()
        val image = listOf("thumbnail", "background", "poster")
            .firstNotNullOfOrNull { type -> images.firstOrNull { it.str("type") == type }.str("url") }
        return localized.str("title") to image
    }

    private fun millis(iso: String?): Long {
        if (iso == null || iso.length < 19) return 0
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply { timeZone = UTC }
        return runCatching { format.parse(iso.substring(0, 19))?.time }.getOrNull() ?: 0
    }

    private val UTC = TimeZone.getTimeZone("UTC")
}
