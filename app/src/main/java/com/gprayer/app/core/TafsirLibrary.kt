package com.gprayer.app.core

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * SPEC: the user's decision (20 Dec) - ten commentaries (eleven entries) the reader picks from,
 * five of them inside the APK and the rest fetched once and then read with no connection. The
 * list, the authors and the sizes all come from one bundled manifest, so adding a commentary or
 * moving one from download to bundled is a line of JSON, not a code change.
 *
 * Data shape of every pack, bundled or downloaded: {"ayahs": {"<surah>:<ayah>": "<text>"}}.
 */
data class Tafsir(
    val key: String,
    val name: String,
    val author: String,
    val bundled: Boolean,
    val file: String,
    val bytes: Long,
    val sha256: String,
    val url: String,
    val entries: Int
)

object TafsirLibrary {

    private const val MANIFEST = "content/tafsir_index.json"

    private var cache: List<Tafsir>? = null
    private val ready = HashMap<String, Boolean>()
    private val maps = HashMap<String, Map<String, String>>()

    /** Every commentary the app knows about, bundled first, in the manifest's order. */
    fun list(context: Context): List<Tafsir> {
        cache?.let { return it }
        val out = ArrayList<Tafsir>()
        try {
            val root = JSONObject(Assets.text(context, MANIFEST))
            val items = root.optJSONArray("tafsirs") ?: return emptyList()
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val key = item.optString("id")
                if (key.isBlank()) continue
                out.add(
                    Tafsir(
                        key = key,
                        name = item.optString("name"),
                        author = item.optString("author"),
                        bundled = item.optBoolean("bundled", false),
                        file = item.optString("file"),
                        bytes = item.optLong("bytes", 0L),
                        sha256 = item.optString("sha256"),
                        url = item.optString("url"),
                        entries = item.optInt("entries", 0)
                    )
                )
            }
        } catch (e: Exception) {
            return emptyList()
        }
        cache = out
        return out
    }

    fun byKey(context: Context, key: String): Tafsir? =
        list(context).firstOrNull { it.key == key }

    /** True when this commentary can be read right now, offline. */
    fun isReady(context: Context, tafsir: Tafsir): Boolean {
        ready[tafsir.key]?.let { if (it) return true }
        val ok = if (tafsir.bundled) assetThere(context, tafsir.file) else downloadThere(context, tafsir)
        ready[tafsir.key] = ok
        return ok
    }

    fun dir(context: Context): File =
        File(context.filesDir, "tafsir").apply { if (!isDirectory) mkdirs() }

    fun file(context: Context, tafsir: Tafsir): File =
        File(dir(context), tafsir.file.ifBlank { "tafsir_" + tafsir.key + ".json" })

    /** The commentary the sheet shows: the reader's choice when it is on the phone, else Muyassar. */
    fun current(context: Context): Tafsir? {
        Prefs.init(context)
        val all = list(context)
        val chosen = all.firstOrNull { it.key == Prefs.tafsirSource }
        if (chosen != null && isReady(context, chosen)) return chosen
        return all.firstOrNull { isReady(context, it) }
    }

    /** Only a commentary that is on the phone can be chosen; a pick that is not there is ignored. */
    fun select(context: Context, key: String) {
        Prefs.init(context)
        val tafsir = byKey(context, key) ?: return
        if (isReady(context, tafsir)) Prefs.tafsirSource = key
    }

    /** One verse's commentary, or null when the pack is not there or does not cover it. */
    fun text(context: Context, tafsir: Tafsir, surah: Int, ayah: Int): String? =
        mapOf(context, tafsir)?.get("$surah:$ayah")

    fun count(context: Context, tafsir: Tafsir): Int = mapOf(context, tafsir)?.size ?: 0

    /**
     * Downloads one commentary. The bytes land in `<file>.part`, the size and the hash from the
     * manifest are checked, and only a matching file is renamed into place - a half-written or
     * altered download never becomes a pack the app reads.
     *
     * Call this from a worker thread; progress is the percentage of the manifest's size.
     */
    fun download(context: Context, tafsir: Tafsir, onProgress: (Int) -> Unit = {}): Boolean {
        if (tafsir.url.isBlank()) return false
        val target = file(context, tafsir)
        val part = File(dir(context), target.name + ".part")
        part.delete()
        val connection = try {
            (java.net.URL(tafsir.url).openConnection() as java.net.HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 20000
                instanceFollowRedirects = true
                setRequestProperty("Accept-Encoding", "identity")
            }
        } catch (e: Exception) {
            return false
        }
        try {
            if (connection.responseCode !in 200..299) {
                part.delete()
                return false
            }
            var seen = 0L
            var lastPct = -1
            connection.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        seen += read
                        if (tafsir.bytes > 0) {
                            val pct = ((seen * 100) / tafsir.bytes).toInt().coerceIn(0, 100)
                            if (pct != lastPct) {
                                lastPct = pct
                                onProgress(pct)
                            }
                        }
                    }
                }
            }
            if (!part.isFile || part.length() == 0L) {
                part.delete()
                return false
            }
            if (tafsir.bytes > 0 && part.length() != tafsir.bytes) {
                part.delete()
                return false
            }
            if (tafsir.sha256.isNotBlank() &&
                !ContentPacks.sha256(part).equals(tafsir.sha256, ignoreCase = true)
            ) {
                part.delete()
                return false
            }
            target.delete()
            val moved = part.renameTo(target)
            if (moved) ready[tafsir.key] = true
            return moved
        } catch (e: Exception) {
            part.delete()
            return false
        } finally {
            connection.disconnect()
        }
    }

    /** Takes a downloaded commentary off the phone; a bundled one stays where it is. */
    fun remove(context: Context, tafsir: Tafsir) {
        if (tafsir.bundled) return
        file(context, tafsir).delete()
        ready[tafsir.key] = false
        maps.remove(tafsir.key)
    }

    private fun assetThere(context: Context, name: String): Boolean {
        if (name.isBlank()) return false
        return try {
            context.assets.open("content/" + name).use { it.read() >= 0 }
        } catch (e: Exception) {
            false
        }
    }

    private fun downloadThere(context: Context, tafsir: Tafsir): Boolean {
        val f = file(context, tafsir)
        if (!f.isFile || f.length() == 0L) return false
        if (tafsir.bytes > 0 && f.length() != tafsir.bytes) return false
        if (tafsir.sha256.isNotBlank() &&
            !ContentPacks.sha256(f).equals(tafsir.sha256, ignoreCase = true)
        ) {
            return false
        }
        return true
    }

    private fun mapOf(context: Context, tafsir: Tafsir): Map<String, String>? {
        maps[tafsir.key]?.let { return it }
        val raw = try {
            if (tafsir.bundled) Assets.unxz(context, tafsir.file)
            else file(context, tafsir).takeIf { it.isFile }?.readText(Charsets.UTF_8)
        } catch (e: Exception) {
            null
        } ?: return null
        val out = HashMap<String, String>(7000)
        try {
            val root = JSONObject(raw)
            val ayahs = root.optJSONObject("ayahs") ?: return null
            for (key in ayahs.keys()) {
                val body = ayahs.optString(key, "").trim()
                if (body.isNotEmpty()) out[key] = body
            }
        } catch (e: Exception) {
            return null
        }
        if (out.isEmpty()) return null
        maps[tafsir.key] = out
        return out
    }
}
