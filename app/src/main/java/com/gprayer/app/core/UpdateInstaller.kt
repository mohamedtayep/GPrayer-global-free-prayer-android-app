package com.gprayer.app.core

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Downloads the newer APK inside the app and hands it to PackageInstaller, so the
 * install is an in-place update: settings, khatma and bookmarks stay.
 */
object UpdateInstaller {

    @Volatile
    private var cancelled = false

    fun cancel() {
        cancelled = true
    }

    fun canInstall(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else true

    /** Off the main thread: progress in percent, then the verified file or an error. */
    fun download(
        context: Context,
        url: String,
        expectedSha256: String,
        onProgress: (Int) -> Unit,
        onDone: (File) -> Unit,
        onError: (String) -> Unit
    ) {
        cancelled = false
        val app = context.applicationContext
        Thread {
            try {
                if (url.isBlank()) {
                    onError("no-url")
                    return@Thread
                }
                val target = File(app.getExternalFilesDir(null) ?: app.filesDir, "update.apk")
                if (target.exists()) target.delete()
                val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10000
                    readTimeout = 20000
                    instanceFollowRedirects = true
                }
                try {
                    if (connection.responseCode !in 200..299) {
                        onError("http-" + connection.responseCode)
                        return@Thread
                    }
                    val total = connection.contentLengthLong
                    val digest = MessageDigest.getInstance("SHA-256")
                    connection.inputStream.use { input ->
                        target.outputStream().use { out ->
                            val buffer = ByteArray(64 * 1024)
                            var read: Int
                            var written = 0L
                            while (true) {
                                if (cancelled) {
                                    out.flush()
                                    target.delete()
                                    onError("cancelled")
                                    return@Thread
                                }
                                read = input.read(buffer)
                                if (read <= 0) break
                                out.write(buffer, 0, read)
                                digest.update(buffer, 0, read)
                                written += read
                                if (total > 0) onProgress(((written * 100) / total).toInt())
                            }
                        }
                    }
                    val hash = digest.digest().joinToString("") { "%02x".format(it) }
                    if (expectedSha256.isNotBlank() && !hash.equals(expectedSha256, ignoreCase = true)) {
                        target.delete()
                        onError("sha-mismatch")
                        return@Thread
                    }
                    onProgress(100)
                    onDone(target)
                } finally {
                    connection.disconnect()
                }
            } catch (t: Throwable) {
                onError(t.javaClass.simpleName)
            }
        }.start()
    }

    /** Opens the system installer on the downloaded file. Returns false when it cannot. */
    fun install(context: Context, file: File): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                val installer = context.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                params.setAppPackageName(context.packageName)
                val sessionId = installer.createSession(params)
                installer.openSession(sessionId).use { session ->
                    file.inputStream().use { input ->
                        session.openWrite("base.apk", 0, file.length()).use { out ->
                            input.copyTo(out)
                            session.fsync(out)
                        }
                    }
                    val callback = PendingIntent.getBroadcast(
                        context,
                        sessionId,
                        Intent(context, InstallResultReceiver::class.java).putExtra("session", sessionId),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    session.commit(callback.intentSender)
                }
                true
            } else false
        } catch (e: Exception) {
            false
        }
    }
}
