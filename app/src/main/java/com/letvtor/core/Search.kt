package com.letvtor.core

import java.text.Normalizer

object FuzzySearch {
    private const val EXACT = 100
    private const val PREFIX = 80
    private const val CONTAINS = 60
    private const val WORDS = 40

    // 0 means no match. Tolerates missing accents, apostrophes and spaces ("lamour") and small typos ("capitl").
    fun score(query: String, text: String): Int {
        val needle = compact(query)
        val haystack = compact(text)
        if (needle.isEmpty() || haystack.isEmpty()) return 0
        if (haystack == needle) return EXACT
        if (haystack.startsWith(needle)) return PREFIX
        if (needle in haystack) return CONTAINS
        val queryWords = words(query)
        val textWords = words(text)
        if (queryWords.isEmpty() || textWords.isEmpty()) return 0
        val matched = queryWords.count { word -> textWords.any { close(word, it) } }
        return if (matched == queryWords.size) WORDS else 0
    }

    private fun close(queryWord: String, textWord: String): Boolean {
        if (textWord.startsWith(queryWord)) return true
        val allowed = when {
            queryWord.length >= 8 -> 2
            queryWord.length >= 4 -> 1
            else -> 0
        }
        if (allowed == 0) return false
        val candidate = if (textWord.length > queryWord.length + allowed) textWord.take(queryWord.length) else textWord
        return distance(queryWord, candidate) <= allowed
    }

    private fun distance(a: String, b: String): Int {
        var previous = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val current = IntArray(b.length + 1)
            current[0] = i
            for (j in 1..b.length) {
                val substitution = previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(previous[j] + 1, current[j - 1] + 1, substitution)
            }
            previous = current
        }
        return previous[b.length]
    }

    private fun plain(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()

    private fun compact(text: String): String = plain(text).replace(Regex("[^a-z0-9]+"), "")

    private fun words(text: String): List<String> = plain(text).split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
}
