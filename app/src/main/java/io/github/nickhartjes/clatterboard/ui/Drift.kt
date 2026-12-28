package io.github.nickhartjes.clatterboard.ui

import kotlin.math.PI
import kotlin.math.sin

/**
 * Wanders over the screen against OLED burn-in, one small step a minute. The two directions have
 * different periods, so the path fills an area instead of retracing one line.
 */
object Drift {
    fun x(step: Int): Float = wave(step, 61)
    fun y(step: Int): Float = wave(step, 47)

    /** From -1 to 1, starting in the middle. */
    private fun wave(step: Int, period: Int) = sin(2 * PI * (step % period) / period).toFloat()
}
