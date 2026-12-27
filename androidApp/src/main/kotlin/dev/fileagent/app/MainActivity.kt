package dev.fileagent.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.fileagent.app.chat.ChatIntent
import dev.fileagent.app.chat.ChatViewModel
import dev.fileagent.app.settings.SettingsViewModel
import dev.fileagent.app.ui.AgentScreen
import dev.fileagent.app.ui.SuiTheme
import dev.fileagent.app.ui.SystemBarIcons
import dev.fileagent.app.ui.drawBehindSystemBars
import dev.fileagent.app.ui.isDark
import dev.fileagent.app.viewer.ViewerIntent
import dev.fileagent.app.viewer.ViewerViewModel

class MainActivity : ComponentActivity() {
    private val chat: ChatViewModel by viewModels { ChatViewModel.Factory }
    private val settings: SettingsViewModel by viewModels { SettingsViewModel.Factory }
    private val viewer: ViewerViewModel by viewModels { ViewerViewModel.Factory }
    private var hasAccess by mutableStateOf(false)
    private var askedNotifications = false
    private val askNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    // Android 10 only: the old storage permission. If it was turned down for good, open the app's settings.
    private val askStorage =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            hasAccess = hasFilesAccess(this)
            if (!hasAccess && !shouldShowRequestPermissionRationale(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
                runCatching {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                }
            }
        }

    // The app's part of the splash: covers the app until Android's splash animation ends, then plays.
    private var splashShown by mutableStateOf(false)
    private var splashGo by mutableStateOf(false)
    private var splashLands = true

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        splashShown = savedInstanceState == null
        splash.setOnExitAnimationListener { view ->
            // Let the logo animation finish even if the app was ready sooner, then hand over.
            val left = view.iconAnimationStartMillis + view.iconAnimationDurationMillis - android.os.SystemClock.uptimeMillis()
            view.view.postDelayed({
                view.remove()
                splashGo = true
            }, left.coerceIn(0L, 1000L))
        }
        // If the app ever crashes, keep the reason so it can be shown (and sent) next time.
        val crashFile = java.io.File(filesDir, "last-crash.txt")
        val before = Thread.getDefaultUncaughtExceptionHandler()
        if (before !is CrashSaver) Thread.setDefaultUncaughtExceptionHandler(CrashSaver(crashFile, before))
        window.drawBehindSystemBars()
        askedNotifications = savedInstanceState?.getBoolean(ASKED_NOTIFICATIONS) == true
        // Opened from another app's "Open with" or "Share". Not again when the screen is only rebuilt (turning the phone).
        if (savedInstanceState == null) {
            splashLands = incomingFrom(intent) == null
            handleIncoming(intent)
        }
        setContent {
            val prefs by settings.state.collectAsStateWithLifecycle()
            val viewing by viewer.state.collectAsStateWithLifecycle()
            // Follows the app's own light or dark setting, not the phone's. The file viewer is always black.
            // Again once Android's splash ends: on Android 12 it puts the phone's icon colours back.
            SystemBarIcons(dark = !prefs.theme.isDark() && viewing.viewing == null, again = splashGo)
            // Ask after the first-run guide, not over its first screen, and only once per app open
            // (turning the phone used to ask again).
            LaunchedEffect(prefs.onboarded) { if (prefs.onboarded) askNotificationsOnce() }
            SuiTheme(prefs.theme, prefs.font, dev.fileagent.app.ui.GlassLook.of(prefs.style, prefs.glassEasyRead), prefs.textScale) {
                dev.fileagent.app.ui.SplashHost(splashShown, splashGo, land = splashLands, onDone = { splashShown = false }) {
                    dev.fileagent.app.ui.FlyAwayHost {
                        AgentScreen(
                            chatVm = chat,
                            hasAccess = hasAccess,
                            onGrantAccess = ::requestAllFilesAccess,
                            viewer = viewer,
                            settingsVm = settings,
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncoming(intent)
    }

    /** "Open with" shows the file in the viewer; "Share" starts a chat with the files. */
    private fun handleIncoming(intent: Intent?) {
        when (val incoming = incomingFrom(intent)) {
            is Incoming.View -> viewer.onIntent(ViewerIntent.OpenExternal(incoming.uri))
            is Incoming.Share -> {
                viewer.onIntent(ViewerIntent.Close)
                chat.onIntent(ChatIntent.ShareIn(incoming.uris))
            }
            null -> Unit
        }
    }

    // Cloud backup only runs while the app is on screen, never in the background.
    override fun onStart() {
        super.onStart()
        val graph = AppGraph.get(this)
        graph.inForeground = true
        graph.backupSoon()
    }

    override fun onStop() {
        val graph = AppGraph.get(this)
        graph.inForeground = false
        graph.stopBackup()
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(ASKED_NOTIFICATIONS, askedNotifications)
    }

    /** Lets the background run show "Planning…" and "Plan ready" notifications. */
    private fun askNotificationsOnce() {
        if (askedNotifications) return
        askedNotifications = true
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onResume() {
        super.onResume()
        hasAccess = hasFilesAccess(this)
    }

    private fun requestAllFilesAccess() {
        if (Build.VERSION.SDK_INT < 30) {
            askStorage.launch(legacyStoragePermissions)
            return
        }
        val intent = Intent(
            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            Uri.parse("package:$packageName"),
        )
        runCatching { startActivity(intent) }
            .onFailure { startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
    }

    private companion object {
        const val ASKED_NOTIFICATIONS = "asked_notifications"
    }
}

/** Writes the crash reason to a file, then lets Android close the app as usual. */
private class CrashSaver(private val file: java.io.File, private val next: Thread.UncaughtExceptionHandler?) :
    Thread.UncaughtExceptionHandler {
    override fun uncaughtException(t: Thread, e: Throwable) {
        runCatching { file.writeText(android.util.Log.getStackTraceString(e).take(6000)) }
        next?.uncaughtException(t, e)
    }
}

/** What another app sent: one file to open, or files to share. */
internal sealed interface Incoming {
    data class View(val uri: String) : Incoming

    data class Share(val uris: List<String>) : Incoming
}

/**
 * Reads an "Open with" (VIEW) or "Share" (SEND, SEND_MULTIPLE) intent. Null for anything else, like the launcher.
 * Coming back from the recent apps list hands over the old intent again: that file was already dealt with,
 * and the other app no longer lends it.
 */
internal fun incomingFrom(intent: Intent?): Incoming? {
    intent ?: return null
    if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
    fun ok(u: Uri?) = u != null && (u.scheme == "content" || u.scheme == "file")
    return when (intent.action) {
        Intent.ACTION_VIEW -> intent.data?.takeIf(::ok)?.let { Incoming.View(it.toString()) }
        Intent.ACTION_SEND -> {
            @Suppress("DEPRECATION")
            val u = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM) ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            u?.takeIf(::ok)?.let { Incoming.Share(listOf(it.toString())) }
        }
        Intent.ACTION_SEND_MULTIPLE -> {
            @Suppress("DEPRECATION")
            val list = intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty().ifEmpty {
                val clip = intent.clipData
                if (clip == null) emptyList() else (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
            }
            list.filter(::ok).map { it.toString() }.distinct().takeIf { it.isNotEmpty() }?.let { Incoming.Share(it) }
        }
        else -> null
    }
}
