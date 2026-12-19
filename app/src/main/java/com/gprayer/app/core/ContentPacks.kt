package com.gprayer.app.core

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * A content pack the app can download after install.
 *
 * SPEC: content that is not needed on the first launch does not ride in the APK. Every pack
 * carries its own size and hash in the bundled manifest, and a pack's bytes are only ever read
 * after they match the hash the manifest names.
 */
data class ContentPack(
    val id: String,
    val kind: String,
    val lang: String,
    val edition: String,
    val translator: String,
    val url: String,
    val fallbackUrl: String,
    val bytes: Long,
    val sha256: String,
    val entries: Int,
    val bundled: Boolean,
    val needs: List<String>
)

object ContentPacks {

    private const val MANIFEST = "content/content_packs.json"

    private var cache: List<ContentPack>? = null

    fun all(context: Context): List<ContentPack> {
        cache?.let { return it }
        val list = ArrayList<ContentPack>()
        try {
            val root = JSONObject(Assets.text(context, MANIFEST))
            val packs = root.optJSONArray("packs") ?: return emptyList()
            for (i in 0 until packs.length()) {
                val item = packs.optJSONObject(i) ?: continue
                val needs = ArrayList<String>()
                val needed = item.optJSONArray("needs")
                if (needed != null) {
                    for (j in 0 until needed.length()) needs.add(needed.optString(j))
                }
                list.add(
                    ContentPack(
                        id = item.optString("id"),
                        kind = item.optString("kind"),
                        lang = item.optString("lang"),
                        edition = item.optString("edition"),
                        translator = item.optString("translator"),
                        url = item.optString("url"),
                        fallbackUrl = item.optString("fallbackUrl"),
                        bytes = item.optLong("bytes", 0L),
                        sha256 = item.optString("sha256"),
                        entries = item.optInt("entries", 0),
                        bundled = item.optBoolean("bundled", false),
                        needs = needs
                    )
                )
            }
        } catch (e: Exception) {
            return emptyList()
        }
        cache = list
        return list
    }

    /** The Quran translation pack for an interface language, or null when we ship none. */
    fun quranTranslation(context: Context, lang: String): ContentPack? =
        all(context).firstOrNull { it.kind == "quran_translation" && it.lang == lang }

    fun dir(context: Context): File =
        File(context.filesDir, "content").apply { if (!isDirectory) mkdirs() }

    fun file(context: Context, pack: ContentPack): File = File(dir(context), pack.id + ".json")

    /**
     * True when the pack is on the phone and its bytes are still the ones the manifest names.
     * A pack that fails this check is never read; the next download attempt replaces it.
     */
    fun isDownloaded(context: Context, pack: ContentPack): Boolean {
        val f = file(context, pack)
        if (!f.isFile) return false
        if (pack.bytes > 0 && f.length() != pack.bytes) return false
        return pack.sha256.isBlank() || sha256(f).equals(pack.sha256, ignoreCase = true)
    }

    /** The pack's JSON as it was downloaded, or null. Never throws. */
    fun text(context: Context, pack: ContentPack): String? = try {
        val f = file(context, pack)
        if (f.isFile) f.readText(Charsets.UTF_8) else null
    } catch (e: Exception) {
        null
    }

    fun sha256(file: File): String = try {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    } catch (e: Exception) {
        ""
    }

    /**
     * Downloads one pack. The bytes land in `<id>.part`, the hash is checked against the
     * manifest, and only a matching file is renamed into place — a half-written or altered
     * download never becomes a pack the app can read.
     *
     * Call this from a worker thread. Nothing on screen waits for it: until it returns true the
     * language it belongs to reads the Arabic page, which is what the reader shows anyway.
     */
    fun download(context: Context, pack: ContentPack, onBytes: (Long) -> Unit = {}): Boolean {
        if (pack.url.isBlank()) return false
        val target = file(context, pack)
        val part = File(dir(context), pack.id + ".part")
        part.delete()
        try {
            val fetched = copy(pack.url, part, onBytes) ||
                (pack.fallbackUrl.isNotBlank() && copy(pack.fallbackUrl, part, onBytes))
            if (!fetched || !part.isFile) {
                part.delete()
                return false
            }
            if (pack.bytes > 0 && part.length() != pack.bytes) {
                part.delete()
                return false
            }
            if (pack.sha256.isNotBlank() && !sha256(part).equals(pack.sha256, ignoreCase = true)) {
                part.delete()
                return false
            }
            target.delete()
            return part.renameTo(target)
        } catch (e: Exception) {
            part.delete()
            return false
        }
    }

    private fun copy(url: String, into: File, onBytes: (Long) -> Unit): Boolean {
        val connection = try {
            (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 20000
                instanceFollowRedirects = true
                setRequestProperty("Accept-Encoding", "identity")
            }
        } catch (e: Exception) {
            return false
        }
        return try {
            if (connection.responseCode !in 200..299) return false
            var seen = 0L
            connection.inputStream.use { input ->
                into.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        seen += read
                        onBytes(seen)
                    }
                }
            }
            true
        } catch (e: Exception) {
            false
        } finally {
            connection.disconnect()
        }
    }
}
