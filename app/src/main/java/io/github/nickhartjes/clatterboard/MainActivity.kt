package io.github.nickhartjes.clatterboard

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.github.nickhartjes.clatterboard.modes.Conductor
import io.github.nickhartjes.clatterboard.modes.Mode
import io.github.nickhartjes.clatterboard.ui.Panel
import io.github.nickhartjes.clatterboard.ui.Stage
import io.github.nickhartjes.clatterboard.update.Updater
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var store: SettingsStore
    private lateinit var stage: Stage
    private lateinit var conductor: Conductor
    private lateinit var updater: Updater
    private var panelOpen by mutableStateOf(false)
    private var toast by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        store = SettingsStore.get(this)
        stage = Stage(this)
        conductor = Conductor(store, stage::show)
        updater = Updater.get(this)
        val overlay = ComposeView(this).apply {
            setContent {
                BackHandler(enabled = panelOpen) { panelOpen = false }
                Panel(panelOpen, toast, store, conductor, updater)
            }
        }
        setContentView(
            FrameLayout(this).apply {
                addView(stage)
                addView(overlay)
            },
        )

        lifecycleScope.launch {
            store.flow.collect { stage.apply(it) }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { conductor.run() }
                launch {
                    while (true) {
                        delay(120_000)
                        stage.shiftPixels()
                    }
                }
                launch {
                    store.flow.map { it.autoUpdate }.distinctUntilChanged().collectLatest { on ->
                        while (on) {
                            updater.check()
                            // The TV may have started before its network did.
                            val failed = updater.state.value is Updater.State.Failed
                            delay(if (failed) Updater.RETRY_MS else Updater.INTERVAL_MS)
                        }
                    }
                }
                launch {
                    updater.state.collect {
                        if (it is Updater.State.Ready &&
                            !panelOpen
                        ) {
                            say("VERSION ${it.version} IS READY. PRESS OK, THEN GO TO UPDATES")
                        }
                    }
                }
            }
        }
        if (savedInstanceState == null) say("PRESS OK FOR MODES AND SETTINGS")
    }

    /** Leaving the board, or switching the TV off, is the moment to install a waiting update. */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && store.value.autoUpdate) updater.installQuietly()
    }

    @SuppressLint("RestrictedApi") // public on Activity; the restriction is on the androidx override
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val down = event.action == KeyEvent.ACTION_DOWN
        if (event.keyCode == KeyEvent.KEYCODE_MENU) {
            if (down && event.repeatCount == 0) panelOpen = !panelOpen
            return true
        }
        if (panelOpen) return super.dispatchKeyEvent(event)
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_CHANNEL_DOWN -> if (down) conductor.step(-1)

            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_CHANNEL_UP -> if (down) conductor.step(1)

            KeyEvent.KEYCODE_DPAD_UP -> if (down) conductor.turnPage(-1)

            KeyEvent.KEYCODE_DPAD_DOWN -> if (down) conductor.turnPage(1)

            // Opens on release; otherwise that release would land on the panel's first row.
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BUTTON_A -> if (!down) {
                panelOpen =
                    true
            }

            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE ->
                if (down && event.repeatCount == 0) toggleRotation()

            else -> return super.dispatchKeyEvent(event)
        }
        return true
    }

    private fun toggleRotation() {
        val on = store.value.rotateSeconds == 0
        store.update { it.copy(rotateSeconds = if (on) 60 else 0) }
        say(if (on) "ROTATING THROUGH MODES" else "STAYING ON ${store.value.mode.label}")
    }

    private fun say(text: String) {
        toast = text
        lifecycleScope.launch {
            delay(5_000)
            if (toast == text) toast = null
        }
    }
}
