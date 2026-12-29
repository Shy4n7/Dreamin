package com.shyan.dreamin.data.search

import java.text.Normalizer

/**
 * Turns words into the consonants you hear, so the same words match however they are spelled and in
 * whichever script they are written. "thamarai", "tamarai" and the Tamil spelling all give "tnr".
 * Letters that people swap when they type Indian languages in English (k/g, t/d, p/b, s/ch/j, l/zh,
 * m/n) count as the same sound, vowels and h/y are dropped, and doubled sounds become one.
 */
object SoundKey {

    private val ZH = Regex("zh")
    private val SOFT_C = Regex("ch|sh|c(?=[eiy])")
    private val GN = Regex("gn(?=[aeiou])")

    private val LATIN: Map<Char, Char> = mapOf(
        'b' to 'p', 'p' to 'p', 'f' to 'p',
        'c' to 'k', 'k' to 'k', 'g' to 'k', 'q' to 'k',
        'd' to 't', 't' to 't',
        's' to 's', 'j' to 's', 'z' to 's',
        'm' to 'n', 'n' to 'n',
        'l' to 'l', 'r' to 'r', 'v' to 'v', 'w' to 'v'
    )

    // The Unicode blocks from Devanagari to Malayalam share one layout, 128 characters each, so one
    // table indexed by the position inside the block covers Hindi, Tamil, Telugu, Malayalam and more.
    private const val INDIC_FIRST = 0x0900
    private const val INDIC_LAST = 0x0D7F
    private val INDIC = CharArray(128).also { table ->
        fun put(sound: Char, positions: Iterable<Int>) = positions.forEach { table[it] = sound }
        put('n', listOf(0x01, 0x02, 0x19, 0x1E, 0x23, 0x28, 0x29, 0x2E))
        put('k', (0x15..0x18) + (0x58..0x5A))
        put('s', (0x1A..0x1D) + (0x36..0x38) + 0x5B)
        put('t', (0x1F..0x22) + (0x24..0x27))
        put('p', (0x2A..0x2D) + 0x5E)
        put('r', listOf(0x30, 0x31, 0x5C, 0x5D))
        put('l', 0x32..0x34)
        put('v', listOf(0x35))
    }
    // Malayalam letters that stand for a final consonant sit at the end of its block.
    private val MALAYALAM_FINALS: Map<Char, Char> = mapOf(
        '\u0D7A' to 'n', '\u0D7B' to 'n', '\u0D7C' to 'r', '\u0D7D' to 'l', '\u0D7E' to 'l', '\u0D7F' to 'k'
    )

    fun isIndic(c: Char): Boolean = c.code in INDIC_FIRST..INDIC_LAST

    /** The consonant sounds of [text], with no spaces. */
    fun of(text: String): String {
        val plain = text.lowercase().let { if (it.any(::isIndic)) it else Normalizer.normalize(it, Normalizer.Form.NFD) }
        val spelled = plain.replace(ZH, "l").replace(SOFT_C, "s").replace(GN, "n")
            .replace("ph", "p").replace("x", "ks").replace("ck", "k")
        val out = StringBuilder(spelled.length)
        for (c in spelled) {
            val sound = when {
                c.code < 128 -> LATIN[c]
                isIndic(c) -> MALAYALAM_FINALS[c] ?: INDIC[c.code and 0x7F].takeIf { it != '\u0000' }
                else -> null
            } ?: continue
            if (out.isEmpty() || out.last() != sound) out.append(sound)
        }
        return out.toString()
    }

    /** Like [of] but keeps the vowels, for titles with too few consonants to tell apart ("Gerua"). */
    fun withVowels(text: String): String {
        val out = StringBuilder(text.length)
        val letters = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            .filter { it in 'a'..'z' || it in '0'..'9' }
            .replace("ee", "i").replace("oo", "u").replace("w", "v")
        for (c in letters) {
            if (c == 'h' || c == 'y') continue
            if (out.isEmpty() || out.last() != c) out.append(c)
        }
        return out.toString()
    }

    /**
     * How well [line] fits its best place inside [text], both already turned into sounds: 1 is an
     * exact fit and every wrong, missing or extra sound takes 1/length off.
     */
    fun fit(line: String, text: String): Double {
        if (line.length < MIN_FIT_LENGTH || text.isEmpty()) return 0.0
        var previous = IntArray(text.length + 1)
        var current = IntArray(text.length + 1)
        for (i in 1..line.length) {
            current[0] = i
            for (j in 1..text.length) {
                val swap = previous[j - 1] + if (line[i - 1] == text[j - 1]) 0 else 1
                current[j] = minOf(swap, previous[j] + 1, current[j - 1] + 1)
            }
            val used = previous
            previous = current
            current = used
        }
        return 1.0 - previous.min().toDouble() / line.length
    }

    private const val MIN_FIT_LENGTH = 5
}
