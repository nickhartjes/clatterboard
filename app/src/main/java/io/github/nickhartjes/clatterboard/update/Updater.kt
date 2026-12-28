package io.github.nickhartjes.clatterboard.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import io.github.nickhartjes.clatterboard.data.Http
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.IOException
import java.security.MessageDigest

/**
 * Keeps the app up to date from its GitHub releases.
 *
 * A new version is downloaded into an install session, ready to go. Installing closes the app, so
 * that waits until the viewer leaves the board or turns the TV off, or asks for it in the panel.
 * Android itself refuses any file that is not signed with the same key as the installed app.
 */
class Updater private constructor(private val context: Context) {
    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object UpToDate : State
        data class Downloading(val version: String) : State
        data class Ready(val version: String, val session: Int) : State
        data class Installing(val version: String) : State
        data class Failed(val reason: String) : State
    }

    private val mutable = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = mutable

    val installed: String = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0"
    private val installer get() = context.packageManager.packageInstaller

    /** Whether the viewer has let this app install apps, which Android requires even for updates. */
    val allowed: Boolean get() = context.packageManager.canRequestPackageInstalls()

    /** Looks for a newer version and downloads it. */
    suspend fun check() {
        when (state.value) {
            is State.Checking, is State.Downloading, is State.Ready, is State.Installing -> return
            else -> mutable.value = State.Checking
        }
        try {
            val release = Release.parse(Http.text(LATEST)) ?: throw IOException("The release has no app file")
            if (!Release.isNewer(release.version, installed)) {
                mutable.value = State.UpToDate
                return
            }
            mutable.value = State.Downloading(release.version)
            val session = withContext(Dispatchers.IO) { download(release) }
            mutable.value = State.Ready(release.version, session)
        } catch (e: CancellationException) {
            mutable.value = State.Idle
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Update check failed", e)
            mutable.value = State.Failed("Update check failed")
        }
    }

    private suspend fun download(release: Release): Int {
        val apk = Http.get(release.apkUrl)
        if (release.sha256 != null) {
            val hash = MessageDigest.getInstance("SHA-256").digest(apk).joinToString("") { "%02x".format(it) }
            if (!hash.equals(release.sha256, ignoreCase = true)) throw IOException("Download is damaged")
        }
        // Leftovers of earlier runs.
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }

        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        params.setSize(apk.size.toLong())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("base.apk", 0, apk.size.toLong()).use {
                it.write(apk)
                session.fsync(it)
            }
        }
        return id
    }

    /** Installs a downloaded update. May bring up Android's own confirmation. */
    fun install() {
        val ready = state.value as? State.Ready ?: return
        mutable.value = State.Installing(ready.version)
        try {
            val result = PendingIntent.getBroadcast(
                context,
                ready.session,
                Intent(context, UpdateReceiver::class.java),
                // The system adds the outcome to this intent, so it has to be mutable.
                PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0,
            )
            installer.openSession(ready.session).use { it.commit(result.intentSender) }
        } catch (e: Exception) {
            Log.w(TAG, "Install failed", e)
            mutable.value = State.Failed("Install failed")
        }
    }

    /** Installs only if that needs no confirmation, for when nobody is looking. */
    fun installQuietly() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && allowed) install()
    }

    /** The system screen where installing can be allowed, or null if this TV has none. */
    fun permissionScreen(): Intent? = listOf(
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")),
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES),
        Intent(Settings.ACTION_SECURITY_SETTINGS),
    ).firstOrNull { it.resolveActivity(context.packageManager) != null }

    internal fun onResult(intent: Intent) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }

            PackageInstaller.STATUS_SUCCESS -> Unit // this process is about to be replaced

            else -> {
                Log.w(TAG, "Install status $status: ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                mutable.value = State.Failed(
                    when (status) {
                        PackageInstaller.STATUS_FAILURE_ABORTED -> "Update cancelled"

                        PackageInstaller.STATUS_FAILURE_CONFLICT ->
                            "Update has a different signature. Reinstall the app."

                        PackageInstaller.STATUS_FAILURE_STORAGE -> "Not enough storage for the update"

                        else -> "Install failed"
                    },
                )
            }
        }
    }

    companion object {
        private const val TAG = "Updater"
        private const val LATEST = "https://api.github.com/repos/nickhartjes/clatterboard/releases/latest"
        const val INTERVAL_MS = 6 * 60 * 60 * 1000L
        const val RETRY_MS = 5 * 60 * 1000L

        @Volatile private var instance: Updater? = null

        fun get(context: Context): Updater = instance ?: synchronized(this) {
            instance ?: Updater(context.applicationContext).also { instance = it }
        }
    }
}

/** Receives the outcome of an install from the system. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Updater.get(context).onResult(intent)
}
