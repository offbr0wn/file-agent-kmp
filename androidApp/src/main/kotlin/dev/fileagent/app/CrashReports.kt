package dev.fileagent.app

import android.content.Context
import io.sentry.SentryEvent
import io.sentry.android.core.SentryAndroid

/**
 * Crash reports (Sentry). Off unless the build has a DSN (CI sets it from the SENTRY_DSN
 * repository variable), and never on debug builds.
 *
 * Privacy: a report holds the crash's stack trace, the app version and the phone model and
 * Android version. No file names, paths, chat text, screenshots or breadcrumbs: those are
 * switched off below, and [CrashScrub] cleans every exception message before it is sent.
 */
object CrashReports {
    fun start(context: Context) {
        val dsn = BuildConfig.SENTRY_DSN
        if (dsn.isBlank() || BuildConfig.DEBUG) return
        SentryAndroid.init(context) { o ->
            o.dsn = dsn
            o.environment = BuildConfig.STORE // "play" or "github"
            o.isSendDefaultPii = false
            // Breadcrumbs could carry screen names, network calls or log lines. None are kept.
            o.maxBreadcrumbs = 0
            o.isEnableActivityLifecycleBreadcrumbs = false
            o.isEnableAppLifecycleBreadcrumbs = false
            o.isEnableSystemEventBreadcrumbs = false
            o.isEnableAppComponentBreadcrumbs = false
            o.isEnableNetworkEventBreadcrumbs = false
            o.isEnableUserInteractionBreadcrumbs = false
            o.isAttachScreenshot = false
            o.isAttachViewHierarchy = false
            o.tracesSampleRate = null // no performance tracing
            o.setBeforeSend { event, _ -> scrub(event) }
        }
    }

    private fun scrub(event: SentryEvent): SentryEvent {
        event.message?.let { m ->
            m.formatted = m.formatted?.let(CrashScrub::clean)
            m.message = m.message?.let(CrashScrub::clean)
            m.params = null
        }
        event.exceptions?.forEach { e -> e.value = e.value?.let(CrashScrub::clean) }
        event.breadcrumbs = null
        event.request = null
        return event
    }
}

/** Takes anything that could be a file name, path, link, email, API key or chat text out of a message. */
object CrashScrub {
    // The app's own errors name the file after these words ("Missing Photos/a.jpg").
    private val namedAfter = Regex(
        "(Missing|Already exists:|Not found:|Could not create|could not remove|Copy check failed for|Bad path:|" +
            "Protected path:|Path escapes storage root:|is not an allowed place)\\s.*",
    )
    private val quoted = Regex("\"[^\"]*\"|(?<!\\w)'[^']*'|‘[^’]*’|“[^”]*”")
    private val link = Regex("\\b[a-zA-Z][a-zA-Z0-9+.-]*://\\S+")
    private val email = Regex("[\\w.+-]+@[\\w-]+\\.[\\w.-]+")
    private val path = Regex("\\S*[/\\\\]\\S*")
    private val fileName = Regex("(?<!\\S)\\S+\\.[A-Za-z][A-Za-z0-9]{0,5}(?=[.,;:!?)\\]]*(\\s|$))")
    private val longNumber = Regex("\\b[0-9a-fA-F-]{12,}\\b")

    // API keys and tokens, whole or masked ("sk-proj-...", "sk-ant-...", "AIza...", "gsk_...", "xai-...", "fa_...",
    // "sk-pr*****ab12"), and any other long run of letters and digits that looks like one.
    private val keyLike = Regex("(?<![\\w-])(sk|gsk|xai|fa|pk|rk)[-_][\\w*.-]{4,}|AIza[\\w-]{8,}")
    private val longToken = Regex("(?<![\\w.-])(?=[\\w-]*\\d)(?=[\\w-]*[A-Za-z])[\\w-]{24,}(?![\\w.-])")

    fun clean(text: String): String {
        var t = text
        t = keyLike.replace(t, "<key>")
        t = longToken.replace(t, "<key>")
        t = namedAfter.replace(t) { it.groupValues[1] + " <file>" }
        t = link.replace(t, "<link>")
        t = email.replace(t, "<email>")
        t = quoted.replace(t, "<text>")
        t = path.replace(t, "<path>")
        t = fileName.replace(t) { if (it.value.isJavaName()) it.value else "<file>" }
        t = longNumber.replace(t, "<id>")
        return t.take(300)
    }

    // Keeps class names such as java.lang.IllegalStateException, which say what went wrong.
    private fun String.isJavaName() = split('.').size > 2 && split('.').dropLast(1).all { it.isNotEmpty() && it[0].isLowerCase() }
}
