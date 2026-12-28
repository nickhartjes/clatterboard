package io.github.nickhartjes.clatterboard.ui

import androidx.annotation.FontRes
import io.github.nickhartjes.clatterboard.R
import io.github.nickhartjes.clatterboard.board.Block
import io.github.nickhartjes.clatterboard.board.Ink

/**
 * A complete look for the board. Colours are RGB, each flap half as a gradient from top to bottom and
 * the [casing] from the middle of the screen to its corners.
 * [inks] follow the order of [Ink]: main text, headings, good, bad, secondary.
 */
enum class Style(
    val label: String,
    val upper: Pair<Int, Int>,
    val lower: Pair<Int, Int>,
    val casing: Pair<Int, Int>,
    val pin: Int,
    val inks: List<Int>,
    /** Strength of the light on a flap's top edge, 0-255. */
    val shine: Int = 0x18,
    /** Corner radius as a fraction of the flap's width. */
    val corner: Float = 0.07f,
    @param:FontRes val font: Int = R.font.barlow_semi_condensed,
    /** For the large figures of the flip clock. */
    @param:FontRes val clockFont: Int = R.font.bebas_neue,
) {
    SLATE(
        "SLATE", 0x30353D to 0x2B3037, 0x282C33 to 0x24282E, 0x20252C to 0x0D1014, 0x737880,
        listOf(0xF4F2EC, 0xF0B95A, 0x74CC8B, 0xF0716A, 0x7FB9EE),
        shine = 0x14, corner = 0.1f, font = R.font.bebas_neue,
    ),
    MIDNIGHT(
        "MIDNIGHT",
        0x141415 to 0x0E0E0F,
        0x111112 to 0x0A0A0B,
        0x050506 to 0x000000,
        0x262628,
        listOf(0xF3EFE4, 0xF5B52E, 0x63C66F, 0xF0574A, 0x6DB3F2),
    ),
    CHARCOAL(
        "CHARCOAL",
        0x2C2C2E to 0x212123,
        0x29292B to 0x1C1C1E,
        0x141416 to 0x0B0B0C,
        0x4A4A4C,
        listOf(0xF3EFE4, 0xF5B52E, 0x63C66F, 0xF0574A, 0x6DB3F2),
        shine = 0x24,
    ),
    TERMINAL(
        "TERMINAL",
        0x1A1712 to 0x12100C,
        0x16130F to 0x0D0B08,
        0x35332F to 0x201F1C,
        0x6B675F,
        listOf(0xFFC238, 0xFFF0C4, 0xFFC238, 0xFF7A3C, 0xFFDD8A),
        corner = 0.03f,
        font = R.font.b612_mono,
    ),
    RAILWAY(
        "RAILWAY",
        0x173A8C to 0x102C70,
        0x14347F to 0x0D2560,
        0xF7C82D to 0xE0AC12,
        0x8A6A0C,
        listOf(0xFFFFFF, 0xFFD23F, 0x8BE39A, 0xFF9C8F, 0xA9D3FF),
        shine = 0x2C,
    ),
    AIRPORT(
        "AIRPORT", 0x16222E to 0x0F1922, 0x131E29 to 0x0B131B, 0x5C6770 to 0x3D464D, 0x9AA5AD,
        listOf(0xF2F6F8, 0xFFD84A, 0x67D7A0, 0xFF7566, 0x74C7F5),
        shine = 0x26, corner = 0.04f, font = R.font.b612_mono,
    ),
    IVORY(
        "IVORY", 0xF4ECD8 to 0xE6DCC3, 0xEFE6D0 to 0xDCD1B6, 0x4A2F1E to 0x2E1C11, 0xB08D57,
        listOf(0x231C15, 0x9A3B1B, 0x2F6B3A, 0xB3261E, 0x24528A),
        shine = 0x70, corner = 0.1f, font = R.font.arvo, clockFont = R.font.arvo,
    ),
    DAYLIGHT(
        "DAYLIGHT",
        0xFFFFFF to 0xF1F2F3,
        0xF8F9F9 to 0xE6E8EA,
        0xC9CED2 to 0xAEB4B9,
        0x7D858B,
        listOf(0x16181A, 0xC2410C, 0x1B7A3D, 0xC81E1E, 0x1D5FA8),
        shine = 0x80,
        corner = 0.1f,
    ),
    PHOSPHOR(
        "PHOSPHOR",
        0x0C140E to 0x080E0A,
        0x0A110C to 0x060A07,
        0x020403 to 0x000000,
        0x1D3A26,
        listOf(0x4DF08A, 0xC4FFD9, 0x4DF08A, 0xFFB13D, 0x35B96A),
        corner = 0.03f,
        font = R.font.b612_mono,
    ),
    ;

    fun ink(ink: Ink): Int = OPAQUE or inks[ink.ordinal]

    /** The neutral block takes the text colour, so block digits stay readable on light flaps. */
    fun block(block: Block): Int = if (block == Block.WHITE) ink(Ink.WHITE) else block.argb

    private companion object {
        const val OPAQUE = 0xFF shl 24
    }
}
