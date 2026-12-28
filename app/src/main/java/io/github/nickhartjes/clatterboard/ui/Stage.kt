package io.github.nickhartjes.clatterboard.ui

import android.content.Context
import android.widget.FrameLayout
import io.github.nickhartjes.clatterboard.Settings
import io.github.nickhartjes.clatterboard.audio.FlapSound
import io.github.nickhartjes.clatterboard.audio.Volume
import io.github.nickhartjes.clatterboard.board.Board

/** Everything that can be shown: the board, or the flip clock in its place. */
sealed interface Picture {
    data class Text(val board: Board) : Picture
    data class Clock(val time: FlipTime) : Picture
}

/** Holds both displays, their shared sound, and fades from one to the other. */
class Stage(context: Context) : FrameLayout(context) {
    private val sound = FlapSound(context, Board.COLS * Board.ROWS, Board.COLS)
    private val board = BoardView(context, sound)
    private val clock = FlipClockView(context, sound).apply {
        alpha = 0f
        visibility = INVISIBLE
    }
    private var showsClock = false

    init {
        addView(board)
        addView(clock)
    }

    fun show(picture: Picture) {
        val wantsClock = picture is Picture.Clock
        if (wantsClock != showsClock) {
            showsClock = wantsClock
            if (wantsClock) {
                clock.clear()
                clock.visibility = VISIBLE
            }
            clock.animate().alpha(if (wantsClock) 1f else 0f).setDuration(500)
                .withEndAction { if (!showsClock) clock.visibility = INVISIBLE }
        }
        when (picture) {
            is Picture.Text -> board.show(picture.board)
            is Picture.Clock -> clock.show(picture.time)
        }
    }

    fun apply(s: Settings, volume: Volume = s.volume) {
        sound.volume = volume
        board.speed = s.speed
        board.style = s.style
        clock.style = s.style
    }

    /** Nudges the picture by a few pixels, against OLED burn-in. */
    fun shiftPixels() {
        board.shiftPixels()
        clock.shiftPixels()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        sound.start()
    }

    override fun onDetachedFromWindow() {
        sound.stop()
        super.onDetachedFromWindow()
    }
}
