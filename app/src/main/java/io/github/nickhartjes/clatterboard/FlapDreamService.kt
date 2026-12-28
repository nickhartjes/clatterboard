package io.github.nickhartjes.clatterboard

import android.service.dreams.DreamService
import io.github.nickhartjes.clatterboard.audio.Volume
import io.github.nickhartjes.clatterboard.modes.Conductor
import io.github.nickhartjes.clatterboard.ui.Stage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The board as the TV's screensaver, with the same modes and settings as the app. */
class FlapDreamService : DreamService() {
    private var scope: CoroutineScope? = null
    private lateinit var stage: Stage

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        stage = Stage(this)
        setContentView(stage)
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        val store = SettingsStore.get(this)
        val conductor = Conductor(store, stage::show)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main).apply {
            launch {
                store.flow.collect {
                    stage.apply(it, if (it.screensaverSound) it.volume else Volume.OFF)
                }
            }
            launch { conductor.run() }
            launch {
                while (true) {
                    delay(120_000)
                    stage.shiftPixels()
                }
            }
        }
    }

    override fun onDreamingStopped() {
        scope?.cancel()
        scope = null
        super.onDreamingStopped()
    }
}
