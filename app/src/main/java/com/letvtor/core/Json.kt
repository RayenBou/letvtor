package com.letvtor.core

import org.json.JSONArray
import org.json.JSONObject

fun JSONObject?.obj(key: String): JSONObject? = this?.optJSONObject(key)

fun JSONObject?.arr(key: String): JSONArray? = this?.optJSONArray(key)

fun JSONObject?.str(key: String): String? = when (val value = this?.opt(key)) {
    is String -> value.takeIf { it.isNotEmpty() }
    is Number, is Boolean -> value.toString()
    else -> null
}

fun JSONObject?.int(key: String): Int? = (this?.opt(key) as? Number)?.toInt()

fun JSONObject?.long(key: String): Long? = (this?.opt(key) as? Number)?.toLong()

fun JSONArray?.objects(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

fun JSONArray?.firstObj(): JSONObject? = this?.optJSONObject(0)
