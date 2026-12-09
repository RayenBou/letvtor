package com.letvtor.player

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.letvtor.core.Http
import com.letvtor.core.USER_AGENT

// Dailymotion's CDN rejects the platform HTTP stack (403): streams must go through OkHttp
internal fun httpDataSource(context: Context): DataSource.Factory = DefaultDataSource.Factory(
    context,
    OkHttpDataSource.Factory(Http.client).setUserAgent(USER_AGENT),
)

internal fun mediaItem(url: String): MediaItem = MediaItem.Builder().setUri(url).setMimeType(mimeType(url)).build()

internal fun mimeType(url: String): String? = when {
    ".mpd" in url || "/dash" in url -> MimeTypes.APPLICATION_MPD
    ".mp4" in url && ".m3u8" !in url -> null
    else -> MimeTypes.APPLICATION_M3U8
}
