package com.letvtor.player

import android.net.Uri
import android.util.Base64
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.drm.ExoMediaDrm
import androidx.media3.exoplayer.drm.MediaDrmCallback
import androidx.media3.exoplayer.drm.MediaDrmCallbackException
import com.letvtor.core.Http
import com.letvtor.core.USER_AGENT
import com.letvtor.core.dbg
import com.letvtor.core.str
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.UUID

class DirectDrmCallback(
    private val licenseServer: String,
    private val headers: Map<String, String>,
) : MediaDrmCallback {

    override fun executeProvisionRequest(uuid: UUID, request: ExoMediaDrm.ProvisionRequest): ByteArray {
        val url = "${request.defaultUrl}&signedRequest=${String(request.data)}"
        return guarded(url) {
            Http.client.newCall(Request.Builder().url(url).post(ByteArray(0).toRequestBody(null)).build()).execute().use { response ->
                if (!response.isSuccessful) throw IOException("Provision HTTP ${response.code}")
                response.body?.bytes() ?: throw IOException("Provision vide")
            }
        }
    }

    override fun executeKeyRequest(uuid: UUID, request: ExoMediaDrm.KeyRequest): ByteArray {
        val url = request.licenseServerUrl.takeUnless { it.isNullOrEmpty() } ?: licenseServer
        return guarded(url) {
            val contentType = header("Content-Type")?.toMediaTypeOrNull()
            val builder = Request.Builder()
                .url(url)
                .post(request.data.toRequestBody(contentType))
                .header("User-Agent", header("User-Agent") ?: USER_AGENT)
            headers.filterKeys { key -> MANAGED_HEADERS.none { it.equals(key, ignoreCase = true) } }
                .forEach { (name, value) -> builder.addHeader(name, value) }

            Http.client.newCall(builder.build()).execute().use { response ->
                val body = response.body?.bytes() ?: ByteArray(0)
                if (!response.isSuccessful) throw IOException("DRM HTTP ${response.code}: ${String(body).take(200)}")
                if (body.isEmpty()) throw IOException("Licence vide")
                unwrapLicense(body)
            }
        }
    }

    // DRMtoday answers either with the raw licence or with JSON carrying it base64-encoded
    private fun unwrapLicense(body: ByteArray): ByteArray {
        val text = String(body)
        if (!text.trimStart().startsWith("{")) return body
        val license = JSONObject(text).str("license") ?: throw IOException("Licence absente de la réponse JSON")
        return Base64.decode(license, Base64.DEFAULT)
    }

    private fun header(name: String): String? =
        headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.takeIf { it.isNotEmpty() }

    private fun guarded(url: String, block: () -> ByteArray): ByteArray = try {
        block()
    } catch (e: Exception) {
        dbg("DRM: ${e.message}")
        throw MediaDrmCallbackException(DataSpec(Uri.parse(url)), Uri.parse(url), emptyMap(), 0L, e)
    }

    private companion object {
        val MANAGED_HEADERS = listOf("Content-Type", "Host", "User-Agent")
    }
}
