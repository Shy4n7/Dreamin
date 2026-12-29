package com.shyan.dreamin.data.local

import android.content.Context

/**
 * Counts the languages of the songs that were played, on this phone only. The play history has no
 * language, and a search for a film that exists in five languages needs to know which one to show.
 */
class HeardLanguages(context: Context) {
    private val prefs by lazy { context.applicationContext.getSharedPreferences("dreamin_heard_languages", Context.MODE_PRIVATE) }

    fun add(language: String) {
        val name = language.trim().lowercase()
        if (name.isEmpty() || name in NOT_A_LANGUAGE) return
        prefs.edit().putInt(name, prefs.getInt(name, 0) + 1).apply()
    }

    fun counts(): Map<String, Int> = prefs.all.mapNotNull { (name, count) -> (count as? Int)?.let { name to it } }.toMap()

    companion object {
        /** YouTube songs carry this in place of a language. */
        private val NOT_A_LANGUAGE = setOf("youtube", "instrumental", "unknown")

        /**
         * The languages this person listens to, the most heard first. [saved] are those of their downloads.
         * Those of the [charts], which the app picks, come last.
         */
        fun ranked(heard: Map<String, Int>, saved: List<String>, charts: List<String>): List<String> {
            fun clean(languages: List<String>) = languages.map { it.trim().lowercase() }.filter { it.isNotEmpty() && it !in NOT_A_LANGUAGE }
            val counts = HashMap(heard)
            clean(saved).forEach { counts[it] = (counts[it] ?: 0) + 1 }
            val own = counts.entries.sortedByDescending { it.value }.map { it.key }
            val offered = clean(charts).groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
            return (own + offered).distinct()
        }
    }
}
