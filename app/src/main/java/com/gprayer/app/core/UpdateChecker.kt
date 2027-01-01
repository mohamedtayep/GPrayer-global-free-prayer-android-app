package com.gprayer.app.core

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * The app's only network call: one plain GET for our own version file.
 * No identifiers, no analytics, and every failure is swallowed silently.
 */
object UpdateChecker {

    /**
     * SPEC: the manifest is the user's own file on their Drive, not a repo that needs a token
     * to publish. It carries no secret: a version number, a public download link, notes.
     */
    const val MANIFEST_URL =
        "https://drive.google.com/uc?export=download&id=19PhxI7tYJ0IQMFSVZGA5uTCk8zXME0Ff"

    /** The file in the repo: the copy published with every build, and the one read first. */
    const val MANIFEST_FALLBACK_URL =
        "https://raw.githubusercontent.com/mohamedtayep/GPrayer-global-free-prayer-android-app/main/version.json"

    /**
     * SPEC: the repo's version.json is read first, because it is published with the build it
     * describes; the Drive copy is only a fallback for when GitHub is unreachable.
     */
    val MANIFEST_URLS = listOf(MANIFEST_FALLBACK_URL, MANIFEST_URL)

    private const val WEEK_MS = 7L * 24L * 60L * 60L * 1000L

    data class Remote(
        val versionCode: Int,
        val versionName: String,
        val downloadUrl: String,
        val notes: String,
        val sha256: String = ""
    )

    private const val DAY_MS = 24L * 60 * 60 * 1000

    fun currentVersionCode(context: Context): Int = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionCode
    } catch (e: Exception) {
        1
    }

    fun parse(body: String): Remote? = try {
        val json = JSONObject(body)
        val code = json.optInt("versionCode", 0)
        if (code <= 0) null else Remote(
            code,
            json.optString("versionName", code.toString()),
            // SPEC: update notice — an http or malformed link is dropped, so the bar can
            // only ever open an https page.
            UpdateNotice.safeDownloadUrl(json.optString("downloadUrl", "")),
            json.optString("notes", ""),
            json.optString("sha256", "")
        )
    } catch (e: Exception) {
        null
    }

    /** Runs off the main thread; [onResult] gets null on any failure. */
    fun fetch(context: Context, onResult: (Remote?) -> Unit) {
        val app = context.applicationContext
        Thread {
            var remote: Remote? = null
            for (url in MANIFEST_URLS) {
                if (remote != null) break
                try {
                    val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 6000
                        readTimeout = 6000
                        instanceFollowRedirects = true
                    }
                    try {
                        if (connection.responseCode in 200..299) {
                            val body = connection.inputStream.bufferedReader().use { it.readText() }
                            remote = parse(body)
                        }
                    } finally {
                        connection.disconnect()
                    }
                } catch (t: Throwable) {
                    // Try the next address; a manifest that cannot be read is not an error.
                }
            }
            try {
                Prefs.init(app)
                Prefs.updateCheckedAt = System.currentTimeMillis()
                if (remote != null) {
                    Prefs.updateVersionCode = remote.versionCode
                    Prefs.updateVersionName = remote.versionName
                    Prefs.updateUrl = remote.downloadUrl
                }
            } catch (t: Throwable) {
                // Preferences unavailable: still report what we fetched.
            }
            Handler(Looper.getMainLooper()).post { onResult(remote) }
        }.start()
    }

    /** Once a day at most, quietly. */
    fun checkIfDue(context: Context, onResult: (Remote?) -> Unit = {}) {
        Prefs.init(context)
        val now = System.currentTimeMillis()
        val elapsed = now - Prefs.updateCheckedAt
        if (elapsed in 0 until DAY_MS) return
        // بند ٣٣ (مراجعة ١ يناير): لو الساعة رجعت لورا (elapsed سالب) كان بيفضل يحاول مع كل
        // فتح، ولو الطلب نفسه فشل الوقت ماكانش بيتسجّل فبيرجع كل مرة. بنسجّل المحاولة قبل
        // الطلب — «مرة في اليوم» تبقى مرة فعلًا، والنجاح أو الفشل مش بيفرق.
        Prefs.updateCheckedAt = now
        fetch(context, onResult)
    }

    /**
     * SPEC: update notice — what the home bar should show, if anything. Nothing is offered
     * for the version already installed, and nothing for a release the reader hid.
     */
    fun notice(context: Context): Remote? {
        Prefs.init(context)
        val remote = pending(context) ?: return null
        return if (
            UpdateNotice.shouldOffer(
                currentVersionCode(context),
                remote.versionCode,
                Prefs.updateDismissedCode
            )
        ) {
            remote
        } else {
            null
        }
    }

    /** The reader closed the notice: it stays away until a newer release appears. */
    fun dismiss(context: Context) {
        Prefs.init(context)
        Prefs.updateDismissedCode = Prefs.updateVersionCode
    }

    fun pending(context: Context): Remote? {
        Prefs.init(context)
        val code = Prefs.updateVersionCode
        if (code <= currentVersionCode(context)) return null
        return Remote(code, Prefs.updateVersionName, Prefs.updateUrl, "")
    }
}
