package com.letvtor.core

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Dbg {
    private const val MAX_ENTRIES = 200
    private val entries = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = entries

    fun log(message: String) {
        val entry = "[${SimpleDateFormat("HH:mm:ss", Locale.FRANCE).format(Date())}] $message"
        Log.i("leTVtor", entry)
        entries.update { (listOf(entry) + it).take(MAX_ENTRIES) }
    }
}

fun dbg(message: String) = Dbg.log(message)

fun formatTime(seconds: Long): String {
    if (seconds <= 0) return "0:00"
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val secs = (seconds % 60).toString().padStart(2, '0')
    return if (hours > 0) "$hours:${minutes.toString().padStart(2, '0')}:$secs" else "$minutes:$secs"
}
