package io.github.nickhartjes.clatterboard.ui

import android.content.Context
import android.graphics.Color
import android.view.View
import android.widget.FrameLayout
import io.github.nickhartjes.clatterboard.Settings
import io.github.nickhartjes.clatterboard.audio.FlapSound
import io.github.nickhartjes.clatterboard.audio.Volume
import io.github.nickhartjes.clatterboard.board.Board
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.LocalTime

/** Everything that can be shown: the board, or the flip clock in its place. */
sealed interface Picture {
    data class Text(val board: Board) : Picture
    data class Clock(val time: FlipTime) : Picture

    /** Turns the whole board over on the way to [board]. */
    data class Sweep(val board: Board, val outwards: Boolean = false) : Picture

    /** Turns to [board] within half a second, all landing together, with a heavy stroke if there is a [pan]. */
    data class Snap(val board: Board, val pan: Float? = null) : Picture

    /** Sends each module to [board] after its own delay (none if negative), with a bang if there is a [pan]. */
    class Launch(val board: Board, val delaysMs: LongArray, val periodMs: Long, val pan: Float?) : Picture

    /** Something to stay up for: at full brightness, also at night. */
    data class Festive(val picture: Picture) : Picture

    /** One stroke of the hour, from [pan] 0 (left) to 1 (right); without a [board] the flip clock stays up. */
    data class Stroke(val board: Board?, val pan: Float) : Picture
}

/** Holds both displays, their shared sound, and fades from one to the other. */
class Stage(context: Context) : FrameLayout(context) {
    private val sound = FlapSound(context, Board.COLS * Board.ROWS, Board.COLS)
    private val board = BoardView(context, sound)
    private val clock = FlipClockView(context, sound).apply {
        alpha = 0f
        visibility = INVISIBLE
    }
    private val dark = View(context).apply {
        setBackgroundColor(Color.BLACK)
        alpha = 0f
        visibility = GONE
    }
    private var showsClock = false
    private var night = false
    private var festive = false
    private var dimmed = false
    private var step = 0

    init {
        addView(board)
        addView(clock)
        addView(dark)
    }

    fun show(picture: Picture) {
        festive = picture is Picture.Festive
        dim()
        display(if (picture is Picture.Festive) picture.picture else picture)
    }

    private fun display(picture: Picture) {
        val wantsClock = if (picture is Picture.Stroke) showsClock else picture is Picture.Clock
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

            is Picture.Sweep -> board.sweep(picture.board, picture.outwards)

            is Picture.Snap -> board.snap(picture.board).let { landing ->
                picture.pan?.let { sound.toll(it, landing) }
            }

            is Picture.Launch -> {
                board.launch(picture.board, picture.delaysMs, picture.periodMs)
                picture.pan?.let { sound.toll(it, System.nanoTime()) }
            }

            is Picture.Festive -> display(picture.picture)

            is Picture.Stroke -> sound.toll(picture.pan, picture.board?.let(board::strike) ?: System.nanoTime())
        }
    }

    fun apply(s: Settings, volume: Volume = s.volume) {
        sound.volume = volume
        board.speed = s.speed
        board.style = s.style
        board.stickyFlap = s.stickyFlap
        clock.style = s.style
    }

    /** Works against OLED burn-in while the board is up: moves it a little every minute and dims it at night. */
    suspend fun protect(settings: Flow<Settings>) =
        settings.map { it.night }.distinctUntilChanged().collectLatest { hours ->
            while (true) {
                night = hours.covers(LocalTime.now())
                dim()
                // On the minute, when the clocks change anyway and hide the step.
                delay(60_000 - System.currentTimeMillis() % 60_000)
                step++
                board.drift(step)
                clock.drift(step)
            }
        }

    private fun dim() {
        val on = night && !festive
        if (on == dimmed) return
        dimmed = on
        dark.visibility = VISIBLE
        dark.animate().alpha(if (on) NIGHT else 0f).setDuration(3_000)
            .withEndAction { if (!dimmed) dark.visibility = GONE }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        sound.start()
    }

    override fun onDetachedFromWindow() {
        sound.stop()
        super.onDetachedFromWindow()
    }

    private companion object {
        /** How much of the light the night takes away. */
        const val NIGHT = 0.68f
    }
}
