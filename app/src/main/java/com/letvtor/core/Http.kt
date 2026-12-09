package com.letvtor.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

const val USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

class HttpResult(val code: Int, val body: String) {
    val ok: Boolean get() = code in 200..299
    fun json(): JSONObject = JSONObject(body)
    fun jsonArray(): JSONArray = JSONArray(body)

    fun orThrow(label: String): HttpResult {
        if (!ok) throw IOException("$label HTTP $code")
        return this
    }
}

object Http {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun get(url: String, headers: Map<String, String> = emptyMap()): HttpResult =
        execute(Request.Builder().url(url).get(), headers)

    suspend fun post(
        url: String,
        body: String,
        contentType: String,
        headers: Map<String, String> = emptyMap(),
    ): HttpResult = execute(Request.Builder().url(url).post(body.toRequestBody(contentType.toMediaType())), headers)

    private suspend fun execute(builder: Request.Builder, headers: Map<String, String>): HttpResult =
        withContext(Dispatchers.IO) {
            builder.header("User-Agent", USER_AGENT)
            headers.forEach { (name, value) -> builder.header(name, value) }
            client.newCall(builder.build()).execute().use { response ->
                HttpResult(response.code, response.body?.string().orEmpty())
            }
        }
}

val NO_CACHE = mapOf("Cache-Control" to "no-cache, no-store, must-revalidate", "Pragma" to "no-cache")

fun bustUrl(url: String): String = "$url${if ('?' in url) '&' else '?'}_=${System.currentTimeMillis()}"

fun urlEncode(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

fun formBody(vararg pairs: Pair<String, String>): String =
    pairs.joinToString("&") { (key, value) -> "${urlEncode(key)}=${urlEncode(value)}" }

fun queryString(vararg pairs: Pair<String, String>): String = formBody(*pairs)
