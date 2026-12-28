package io.github.nickhartjes.clatterboard.board

import java.text.Normalizer

/** Solid colour flaps, in the order they sit on the drum. */
enum class Block(val argb: Int) {
    RED(0xFFD2352B.toInt()),
    ORANGE(0xFFE8792B.toInt()),
    YELLOW(0xFFF2BE3A.toInt()),
    GREEN(0xFF3F9B4F.toInt()),
    BLUE(0xFF2E78C7.toInt()),
    VIOLET(0xFF7B4BA8.toInt()),
    WHITE(0xFFF0ECE0.toInt()),
    ;

    val face: Int get() = Drum.FIRST_BLOCK + ordinal
}

/** Role of the ink a character is printed in; the style decides the actual colour. */
enum class Ink { WHITE, AMBER, GREEN, RED, BLUE }

/**
 * The fixed sequence of flaps on every module. As on a real board a module only turns one way, so
 * reaching a face means passing every face in between.
 */
object Drum {
    const val UP = '▲'
    const val DOWN = '▼'

    const val CHARS = " ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789.,:;-+/'\"!?&%°()#@*=€$£$UP$DOWN"
    val FIRST_BLOCK = CHARS.length
    val SIZE = CHARS.length + Block.entries.size
    const val BLANK = 0
    val UP_FACE = CHARS.indexOf(UP)

    private val marks = Regex("\\p{M}+")
    private val replacements = mapOf(
        '‘' to "'", '’' to "'", '‚' to ",", '`' to "'", '´' to "'",
        '“' to "\"", '”' to "\"", '„' to "\"", '«' to "\"", '»' to "\"",
        '–' to "-", '—' to "-", '‑' to "-", '−' to "-", '…' to "...", '·' to "-", '•' to "-",
        'ß' to "SS", 'Æ' to "AE", 'æ' to "AE", 'Ø' to "O", 'ø' to "O", 'Œ' to "OE", 'œ' to "OE",
        'Ł' to "L", 'ł' to "L", 'Đ' to "D", 'đ' to "D", 'ı' to "I", 'þ' to "TH", 'Þ' to "TH",
        '[' to "(", ']' to ")", '_' to "-", '|' to "/", '\u00A0' to " ", '\n' to " ", '\t' to " ",
        'º' to "°",
    )

    /** Rewrites arbitrary text using only characters that exist on the drum. */
    fun normalize(text: String): String {
        val swapped = buildString { for (c in text) append(replacements[c] ?: c) }
        val plain = Normalizer.normalize(swapped, Normalizer.Form.NFD).replace(marks, "").uppercase()
        return plain.filter { it in CHARS }
    }

    fun faceOf(c: Char): Int = CHARS.indexOf(c).coerceAtLeast(BLANK)

    /** Number of flaps that must fall to turn [from] into [to]. */
    fun distance(from: Int, to: Int): Int = Math.floorMod(to - from, SIZE)
}
