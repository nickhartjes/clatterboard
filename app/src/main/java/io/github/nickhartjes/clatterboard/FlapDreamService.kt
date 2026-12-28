package io.github.nickhartjes.clatterboard

import android.service.dreams.DreamService
import io.github.nickhartjes.clatterboard.audio.Volume
import io.github.nickhartjes.clatterboard.modes.Conductor
import io.github.nickhartjes.clatterboard.ui.BoardView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The board as the TV's screensaver, with the same modes and settings as the app. */
class FlapDreamService : DreamService() {
    private var scope: CoroutineScope? = null
    private lateinit var board: BoardView

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        board = BoardView(this)
        setContentView(board)
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        val store = SettingsStore.get(this)
        val conductor = Conductor(store, board::show)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main).apply {
            launch {
                store.flow.collect {
                    board.sound.volume = if (it.screensaverSound) it.volume else Volume.OFF
                    board.speed = it.speed
                    board.style = it.style
                }
            }
            launch { conductor.run() }
            launch { while (true) { delay(120_000); board.shiftPixels() } }
        }
    }

    override fun onDreamingStopped() {
        scope?.cancel()
        scope = null
        super.onDreamingStopped()
    }
}
