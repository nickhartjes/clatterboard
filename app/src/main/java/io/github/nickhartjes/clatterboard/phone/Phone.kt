package io.github.nickhartjes.clatterboard.phone

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import io.github.nickhartjes.clatterboard.R
import io.github.nickhartjes.clatterboard.SettingsStore
import io.github.nickhartjes.clatterboard.home.Plan
import io.github.nickhartjes.clatterboard.modes.Mode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.SecureRandom

/**
 * Lets phones on the home network send messages and plans. Off until the viewer asks for it, and only
 * there while the board is on screen, as app or as screensaver.
 */
class Phone private constructor(private val context: Context) {
    private val store = SettingsStore.get(context)
    private val port = MutableStateFlow<Int?>(null)
    private val serving = Mutex()

    /** The message on the board, shared by app and screensaver. */
    val note = MutableStateFlow<Note?>(null)

    /** The port phones can reach, or null while there is no server. */
    val ready: StateFlow<Int?> = port

    private val household = object : Household {
        override var note: Note?
            get() = this@Phone.note.value
            set(value) {
                this@Phone.note.value = value
            }
        override val plans get() = store.value.plans

        override fun change(edit: (List<Plan>) -> List<Plan>) = store.update {
            it.copy(
                plans = edit(it.plans),
                // The board shows at once what was changed. The first plan also brings the mode into the rotation.
                mode = Mode.HOME,
                rotation = if (it.plans.isEmpty()) it.rotation + Mode.HOME else it.rotation,
            )
        }
    }

    /** Runs the server for as long as phones are allowed. App and screensaver may overlap; one of them serves. */
    suspend fun serve() = serving.withLock {
        store.flow.map { it.phoneToken }.distinctUntilChanged().collectLatest { token ->
            if (token.isEmpty()) return@collectLatest
            val server = PhoneServer(token, PhoneApi(household), ::file)
            try {
                withContext(Dispatchers.IO) { server.start(PORT) }
                port.value = server.port
                awaitCancellation()
            } catch (e: IOException) {
                Log.w("Phone", "No server", e)
            } finally {
                port.value = null
                server.stop()
            }
        }
    }

    fun allow() = store.update { if (it.phoneToken.isEmpty()) it.copy(phoneToken = newToken()) else it }

    /** Also makes every address handed out before useless. */
    fun forbid() = store.update { it.copy(phoneToken = "") }

    /** The address for the QR code, or null without a home network. */
    fun address(port: Int): String? = localAddress()?.let { "http://$it:$port/${store.value.phoneToken}/" }

    @SuppressLint("ResourceType") // a font is a file like any other
    private fun file(name: String): ByteArray? = when (name) {
        "phone.html" -> context.assets.open(name).use { it.readBytes() }
        "font" -> context.resources.openRawResource(R.font.bebas_neue).use { it.readBytes() }
        else -> null
    }

    private fun newToken() =
        SecureRandom().let { random -> String(CharArray(12) { LETTERS[random.nextInt(LETTERS.length)] }) }

    private fun localAddress(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().asSequence()
            .filter { it.isUp && !it.isLoopback && !it.isPointToPoint }
            .sortedBy { if (it.name.startsWith("eth") || it.name.startsWith("wlan")) 0 else 1 }
            .flatMap { it.inetAddresses.asSequence() }
            .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress
    }.getOrNull()

    companion object {
        private const val PORT = 8788

        /** Without letters that look the same, for whoever has to type it. */
        private const val LETTERS = "abcdefghjkmnpqrstuvwxyz23456789"

        @Volatile private var instance: Phone? = null

        fun get(context: Context): Phone = instance ?: synchronized(this) {
            instance ?: Phone(context.applicationContext).also { instance = it }
        }
    }
}
