package com.shyan.dreamin.data.search

import com.shyan.dreamin.data.recommendation.IntelliMatchEngine

/**
 * Names typed in Tamil script or another Indian one, in the English letters that the catalog lists them
 * under: "கத்தி" is "Kaththi" there. [lookUp] gives the video titles that YouTube Music finds for a name.
 * It reads the scripts, and most titles have the usual spelling in them. Without its help a Tamil name
 * is spelled out by [TamilSpelling].
 */
class LatinNames(private val lookUp: suspend (String) -> List<String>) {
    private val known = object : LinkedHashMap<String, String>() {
        override fun removeEldestEntry(eldest: Map.Entry<String, String>) = size > MOST_KNOWN
    }

    /** [name] itself when it is in English letters already, or when nobody knows how to spell it. */
    suspend fun of(name: String): String {
        if (name.none(SoundKey::isIndic)) return name
        synchronized(known) { known[name] }?.let { return it }
        val titles = lookUp(name)
        val spelled = pick(name, titles) ?: TamilSpelling.of(name) ?: name
        if (titles.isNotEmpty()) synchronized(known) { known[name] = spelled }
        return spelled
    }

    companion object {
        private const val MOST_KNOWN = 30
        private const val SAME_NAME = 0.86
        /** A name that is shorter or longer by more than this is another one. */
        private const val SAME_LENGTH = 0.87
        private const val PER_TITLE = 0.01
        private const val MOST_TITLES = 5
        private val BETWEEN_NAMES = Regex("""\s+[-–—:]\s+|[|()\[\]{}"“”,#•]""")
        private val SPACE = Regex("\\s+")

        /** The words in [titles] that sound most like the Tamil [name]. How often they are there counts a little. */
        fun pick(name: String, titles: List<String>): String? {
            val wanted = TamilSpelling.of(name)?.let(::soundsOf)?.takeIf { it.isNotEmpty() } ?: return null
            val size = name.trim().split(SPACE).size
            val count = HashMap<String, Int>()
            val first = LinkedHashMap<String, String>()
            for (title in titles) {
                val here = HashSet<String>()
                for (part in title.split(BETWEEN_NAMES)) {
                    val words = part.trim().split(SPACE).filter { it.isNotEmpty() }
                    for (length in (size - 1).coerceAtLeast(1)..size + 1) for (group in words.windowed(length)) {
                        val text = group.joinToString(" ")
                        if (text.any(SoundKey::isIndic)) continue
                        first.putIfAbsent(text.lowercase(), text)
                        if (here.add(text.lowercase())) count.merge(text.lowercase(), 1, Int::plus)
                    }
                }
            }
            return first.entries
                .map { (key, text) -> Triple(text, IntelliMatchEngine.jaroWinkler(soundsOf(text), wanted), count.getValue(key)) }
                .filter { (text, likeness) -> likeness >= SAME_NAME && isAsLong(soundsOf(text), wanted) }
                .maxByOrNull { (_, likeness, times) -> likeness + PER_TITLE * times.coerceAtMost(MOST_TITLES) }
                ?.first
        }

        private fun isAsLong(a: String, b: String) = a.first() == b.first() && minOf(a.length, b.length) >= maxOf(a.length, b.length) * SAME_LENGTH

        /** Tamil script does not tell b from p or g from k, and English spells its vowels in many ways, so those are one here. */
        internal fun soundsOf(text: String): String {
            var plain = text.lowercase().filter { it in 'a'..'z' || it in '0'..'9' }
            for ((spelling, sound) in SOUNDS) plain = plain.replace(spelling, sound)
            return plain.fold(StringBuilder()) { out, c -> if (out.isEmpty() || out.last() != c) out.append(c) else out }.toString()
        }

        private val SOUNDS = listOf(
            "zh" to "l", "sh" to "s", "ch" to "s", "ce" to "se", "ci" to "si", "ph" to "p", "x" to "ks",
            "avu" to "u", "ai" to "i", "ay" to "i", "ei" to "i", "ey" to "i", "ee" to "i", "oo" to "u", "ou" to "u", "ow" to "u", "au" to "u",
            "h" to "", "y" to "i", "e" to "i", "o" to "u", "b" to "p", "f" to "p", "d" to "t", "g" to "k", "c" to "k", "q" to "k",
            "j" to "s", "z" to "s", "w" to "v"
        )
    }
}

/**
 * Writes Tamil script in English letters. Tamil has one letter for k and g, so where it stands in the
 * word says which one it is: hard at the start and when doubled, soft between vowels and after n or m.
 */
object TamilSpelling {
    private const val SILENT = '்'
    private val VOWELS = mapOf(
        'அ' to "a", 'ஆ' to "aa", 'இ' to "i", 'ஈ' to "ee", 'உ' to "u", 'ஊ' to "oo",
        'எ' to "e", 'ஏ' to "e", 'ஐ' to "ai", 'ஒ' to "o", 'ஓ' to "o", 'ஔ' to "au"
    )
    private val SIGNS = mapOf(
        'ா' to "aa", 'ி' to "i", 'ீ' to "ee", 'ு' to "u", 'ூ' to "oo",
        'ெ' to "e", 'ே' to "e", 'ை' to "ai", 'ொ' to "o", 'ோ' to "o", 'ௌ' to "au"
    )
    private val CONSONANTS = mapOf(
        'க' to "k", 'ங' to "n", 'ச' to "s", 'ஞ' to "n", 'ட' to "t", 'ண' to "n", 'த' to "th", 'ந' to "n",
        'ப' to "p", 'ம' to "m", 'ய' to "y", 'ர' to "r", 'ல' to "l", 'வ' to "v", 'ழ' to "zh", 'ள' to "l",
        'ற' to "r", 'ன' to "n", 'ஜ' to "j", 'ஷ' to "sh", 'ஸ' to "s", 'ஹ' to "h"
    )
    private val SOFT = mapOf('க' to "g", 'ட' to "d", 'த' to "dh", 'ப' to "b")
    private val NASAL = "ஙஞணநமன"

    /** Null when [text] has no Tamil in it. */
    fun of(text: String): String? =
        if (text.none { it.code in 0x0B80..0x0BFF }) null else text.trim().split(Regex("\\s+")).joinToString(" ", transform = ::word)

    private fun word(word: String): String {
        val out = StringBuilder()
        for ((i, c) in word.withIndex()) {
            val next = word.getOrNull(i + 1)
            val isAfterSilent = i > 0 && word[i - 1] == SILENT
            val before = if (isAfterSilent) word.getOrNull(i - 2) else null
            val consonant = CONSONANTS[c]
            when {
                consonant != null -> {
                    out.append(
                        when {
                            c == 'ங' && next == SILENT && i + 2 == word.length -> "ng"
                            c == 'ற' && next == SILENT && word.getOrNull(i + 2) == 'ற' -> "t"
                            c == 'ற' && before == 'ன' -> "dr"
                            c == 'ச' && before == 'ச' -> "ch"
                            c == 'ச' && next == SILENT && word.getOrNull(i + 2) == 'ச' -> ""
                            c == 'ச' && before == 'ஞ' -> "j"
                            c == 'த' && next == SILENT && word.getOrNull(i + 2) == 'த' -> "t"
                            before != null && before in NASAL -> SOFT[c] ?: consonant
                            i > 0 && !isAfterSilent && next != SILENT -> SOFT[c] ?: consonant
                            else -> consonant
                        }
                    )
                    // A consonant without a sign is followed by an a.
                    if (next != SILENT && next !in SIGNS) out.append('a')
                }
                c in VOWELS -> out.append(VOWELS[c])
                c in SIGNS -> out.append(SIGNS[c])
                c != SILENT -> out.append(c)
            }
        }
        return out.toString()
    }
}
