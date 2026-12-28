package io.github.nickhartjes.clatterboard

import android.service.dreams.DreamService
import io.github.nickhartjes.clatterboard.audio.Volume
import io.github.nickhartjes.clatterboard.modes.Conductor
import io.github.nickhartjes.clatterboard.phone.Phone
import io.github.nickhartjes.clatterboard.ui.Stage
import io.github.nickhartjes.clatterboard.update.Updater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.map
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
        val updater = Updater.get(this)
        updater.shown()
        val phone = Phone.get(this)
        val conductor = Conductor(store, phone.note, stage::show)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main).apply {
            launch {
                store.flow.collect {
                    stage.apply(it, if (it.screensaverSound) it.volume else Volume.OFF)
                }
            }
            launch { conductor.run() }
            launch { stage.protect(store.flow) }
            launch { phone.serve() }
            launch { updater.keepCurrent(store.flow.map { it.autoUpdate }) }
        }
    }

    override fun onDreamingStopped() {
        scope?.let {
            it.cancel()
            Updater.get(this).hidden(mayInstall = SettingsStore.get(this).value.autoUpdate)
        }
        scope = null
        super.onDreamingStopped()
    }
}
