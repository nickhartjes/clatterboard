package io.github.nickhartjes.clatterboard.board

/** One complete picture for the display: a face and an ink for every module. */
class Board(val cols: Int = COLS, val rows: Int = ROWS) {
    val faces = IntArray(cols * rows)
    val inks = Array(cols * rows) { Ink.WHITE }

    fun set(col: Int, row: Int, face: Int, ink: Ink = Ink.WHITE) {
        if (col !in 0 until cols || row !in 0 until rows) return
        faces[row * cols + col] = face
        inks[row * cols + col] = ink
    }

    fun block(col: Int, row: Int, block: Block) = set(col, row, block.face)

    fun text(col: Int, row: Int, text: String, ink: Ink = Ink.WHITE, width: Int = cols - col) {
        Drum.normalize(text).take(width).trimEnd().forEachIndexed { i, c ->
            set(col + i, row, Drum.faceOf(c), ink)
        }
    }

    /** Right-aligns so that the last character lands in [endCol]. */
    fun right(endCol: Int, row: Int, text: String, ink: Ink = Ink.WHITE) {
        val t = Drum.normalize(text)
        text(endCol - t.length + 1, row, t, ink)
    }

    fun center(row: Int, text: String, ink: Ink = Ink.WHITE) {
        val t = Drum.normalize(text).trim().take(cols)
        text((cols - t.length) / 2, row, t, ink)
    }

    /** Word-wraps and centres [text] inside the given rows. */
    fun paragraph(rowRange: IntRange, text: String, ink: Ink = Ink.WHITE) {
        val available = rowRange.count()
        var lines = wrap(text, cols)
        if (lines.size > available) {
            lines = lines.take(available).toMutableList().also {
                it[available - 1] = it[available - 1].take(cols - 3).trimEnd() + "..."
            }
        }
        val top = rowRange.first + (available - lines.size) / 2
        lines.forEachIndexed { i, line -> center(top + i, line, ink) }
    }

    /** Draws [digits] (0-9, ':' and ' ') five rows tall out of colour flaps. */
    fun bigDigits(topRow: Int, digits: String, block: Block) {
        val width = digits.sumOf { if (it == ':') 2 else 5 } - 1
        var col = (cols - width + 1) / 2
        for (d in digits) {
            if (d == ':') {
                block(col, topRow + 1, block)
                block(col, topRow + 3, block)
                col += 2
                continue
            }
            BIG[d]?.forEachIndexed { r, line ->
                line.forEachIndexed { c, on -> if (on == '#') block(col + c, topRow + r, block) }
            }
            col += 5
        }
    }

    /** Draws [n] (0-99) over the full height. */
    fun hugeNumber(n: Int, block: Block) {
        val glyphs = n.toString().map { HUGE.getValue(it) }
        var col = (cols - glyphs.sumOf { it[0].length + 2 } + 2) / 2
        for (glyph in glyphs) {
            glyph.forEachIndexed { r, line ->
                line.forEachIndexed { c, on -> if (on == '#') block(col + c, r, block) }
            }
            col += glyph[0].length + 2
        }
    }

    /** Readable form for tests. Colour flaps become '#'. */
    fun row(row: Int): String = (0 until cols).joinToString("") {
        val f = faces[row * cols + it]
        if (f >= Drum.FIRST_BLOCK) "#" else Drum.CHARS[f].toString()
    }

    companion object {
        const val COLS = 26
        const val ROWS = 8

        fun wrap(text: String, width: Int): List<String> {
            val lines = mutableListOf<String>()
            var line = ""
            for (word in Drum.normalize(text).split(' ').filter { it.isNotEmpty() }.flatMap { it.chunked(width) }) {
                line = when {
                    line.isEmpty() -> word

                    line.length + 1 + word.length <= width -> "$line $word"

                    else -> {
                        lines += line
                        word
                    }
                }
            }
            if (line.isNotEmpty()) lines += line
            return lines
        }

        private val BIG = mapOf(
            '0' to listOf("####", "#  #", "#  #", "#  #", "####"),
            '1' to listOf("  # ", " ## ", "  # ", "  # ", " ###"),
            '2' to listOf("####", "   #", "####", "#   ", "####"),
            '3' to listOf("####", "   #", " ###", "   #", "####"),
            '4' to listOf("#  #", "#  #", "####", "   #", "   #"),
            '5' to listOf("####", "#   ", "####", "   #", "####"),
            '6' to listOf("####", "#   ", "####", "#  #", "####"),
            '7' to listOf("####", "   #", "  # ", " #  ", " #  "),
            '8' to listOf("####", "#  #", "####", "#  #", "####"),
            '9' to listOf("####", "#  #", "####", "   #", "####"),
        )

        private const val BAR = "########"
        private const val BOTH = "##    ##"
        private const val LEFT = "##      "
        private const val RIGHT = "      ##"
        private val HUGE = mapOf(
            '0' to listOf(BAR, BOTH, BOTH, BOTH, BOTH, BOTH, BOTH, BAR),
            '1' to listOf("  ##", "####", "  ##", "  ##", "  ##", "  ##", "  ##", "  ##"),
            '2' to listOf(BAR, RIGHT, RIGHT, BAR, LEFT, LEFT, LEFT, BAR),
            '3' to listOf(BAR, RIGHT, RIGHT, BAR, RIGHT, RIGHT, RIGHT, BAR),
            '4' to listOf(BOTH, BOTH, BOTH, BAR, RIGHT, RIGHT, RIGHT, RIGHT),
            '5' to listOf(BAR, LEFT, LEFT, BAR, RIGHT, RIGHT, RIGHT, BAR),
            '6' to listOf(BAR, LEFT, LEFT, BAR, BOTH, BOTH, BOTH, BAR),
            '7' to listOf(BAR, RIGHT, RIGHT, RIGHT, RIGHT, RIGHT, RIGHT, RIGHT),
            '8' to listOf(BAR, BOTH, BOTH, BAR, BOTH, BOTH, BOTH, BAR),
            '9' to listOf(BAR, BOTH, BOTH, BAR, RIGHT, RIGHT, RIGHT, BAR),
        )
    }
}
