package com.gprayer.app.core

import android.content.Context
import android.os.StatFs
import com.gprayer.app.R
import java.io.File
import java.util.Locale

/**
 * SPEC: settings → space and downloads — one screen that says what every downloaded pack
 * takes on the device, the total, and lets the reader delete a pack without leaving it.
 *
 * The list is read from the disk, not from a hand-kept table: every folder the app writes
 * under its own files directory shows up with its real size, so a pack added later needs no
 * change here. Whatever ships inside the APK counts as the app itself and is never offered
 * for deletion.
 */
object Storage {

    /** One row on the space screen. */
    data class Pack(
        val key: String,
        val title: String,
        val bytes: Long,
        val files: Int,
        val roots: List<File>,
        val deletable: Boolean
    )

    /** Folder names the app writes, with the label each one shows. */
    private val KNOWN = mapOf(
        "tajweed" to R.string.space_pack_tajweed,
        "tafsir" to R.string.space_pack_tafsir,
        "translation" to R.string.space_pack_translation,
        "hadith" to R.string.space_pack_hadith,
        "audio" to R.string.space_pack_audio,
        "update" to R.string.space_pack_update,
        "backup" to R.string.space_pack_backup
    )

    private fun measure(file: File): Pair<Long, Int> {
        if (file.isFile) return file.length() to 1
        if (!file.isDirectory) return 0L to 0
        var bytes = 0L
        var count = 0
        for (child in file.listFiles().orEmpty()) {
            val inner = measure(child)
            bytes += inner.first
            count += inner.second
        }
        return bytes to count
    }

    private fun label(context: Context, folder: String): String {
        val res = KNOWN[folder]
        return if (res != null) context.getString(res) else folder
    }

    /** Every downloaded pack on the device, biggest first. */
    fun packs(context: Context): List<Pack> {
        val out = ArrayList<Pack>()
        val files = context.filesDir

        // Recitations arrive one reciter at a time, so each reciter is a pack of its own.
        val audioRoot = File(files, "quran")
        val reciters = try {
            QuranAudio.reciters(context)
        } catch (e: Exception) {
            emptyList()
        }
        for (dir in audioRoot.listFiles().orEmpty().filter { it.isDirectory }) {
            val known = reciters.firstOrNull { it.code == dir.name }
            val name = when {
                known == null -> dir.name
                known.arabic.isNotBlank() -> known.arabic
                else -> known.latin
            }
            val measured = measure(dir)
            if (measured.second == 0) continue
            out.add(
                Pack(
                    key = "quran/" + dir.name,
                    title = name,
                    bytes = measured.first,
                    files = measured.second,
                    roots = listOf(dir),
                    deletable = true
                )
            )
        }

        for (dir in files.listFiles().orEmpty()) {
            if (!dir.isDirectory || dir.name == "quran") continue
            val measured = measure(dir)
            if (measured.second == 0) continue
            out.add(
                Pack(
                    key = dir.name,
                    title = label(context, dir.name),
                    bytes = measured.first,
                    files = measured.second,
                    roots = listOf(dir),
                    deletable = true
                )
            )
        }

        // The downloaded update file sits on the app's external storage, not under filesDir.
        val update = File(context.getExternalFilesDir(null) ?: files, "update.apk")
        if (update.isFile && update.length() > 0) {
            out.add(
                Pack(
                    key = "update.apk",
                    title = context.getString(R.string.space_pack_update),
                    bytes = update.length(),
                    files = 1,
                    roots = listOf(update),
                    deletable = true
                )
            )
        }

        // Cache entries are downloaded or rebuilt on demand, so they are shown and removable:
        // the tajweed pack and the share card images live here, not under filesDir.
        for (entry in context.cacheDir.listFiles().orEmpty().sortedBy { it.name }) {
            val measured = measure(entry)
            if (measured.second == 0) continue
            // A few bytes of bookkeeping are not a pack; the list is about what weighs.
            if (measured.first < 64L * 1024L) continue
            val title = when {
                entry.name.startsWith("tajweed") -> context.getString(R.string.space_pack_tajweed)
                entry.name == "shared" -> context.getString(R.string.space_pack_cache)
                else -> context.getString(R.string.space_pack_cache_named, entry.name)
            }
            out.add(
                Pack(
                    key = "cache/" + entry.name,
                    title = title,
                    bytes = measured.first,
                    files = measured.second,
                    roots = listOf(entry),
                    deletable = true
                )
            )
        }
        return out.sortedByDescending { it.bytes }
    }

    /**
     * SPEC: space and downloads — the content that ships inside the APK, listed with its own
     * size so the screen is one list of packs rather than two ideas. These are never
     * downloaded and never deleted; the note under them says so.
     */
    fun bundled(context: Context): List<Pack> {
        val known = listOf(
            "content/quran_uthmani.json.gz" to R.string.space_pack_quran_text,
            "content/mushaf_pages.json.gz" to R.string.space_pack_mushaf,
            "content/tafsir_muyassar.json.xz" to R.string.space_pack_tafsir,
            "content/asbab_wahidi.json.xz" to R.string.space_pack_asbab,
            "content/translation_en.xz" to R.string.space_pack_translation
        )
        val out = ArrayList<Pack>()
        for ((path, res) in known) {
            val size = assetSize(context, path)
            if (size <= 0L) continue
            out.add(
                Pack(
                    key = "asset/" + path,
                    title = context.getString(res),
                    bytes = size,
                    files = 1,
                    roots = emptyList(),
                    deletable = false
                )
            )
        }
        return out.sortedByDescending { it.bytes }
    }

    /** Asset sizes are compressed in the APK, so the length is counted from the stream. */
    private fun assetSize(context: Context, path: String): Long = try {
        context.assets.openFd(path).use { it.length }
    } catch (e: Exception) {
        try {
            context.assets.open(path).use { input ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    total += read
                }
                total
            }
        } catch (e2: Exception) {
            0L
        }
    }

    /** The APK itself: the bundled text, translations and fonts all live in here. */
    fun appBytes(context: Context): Long = try {
        File(context.applicationInfo.sourceDir).length()
    } catch (e: Exception) {
        0L
    }

    fun packsBytes(context: Context): Long = packs(context).sumOf { it.bytes }

    fun totalBytes(context: Context): Long = appBytes(context) + packsBytes(context)

    fun freeBytes(context: Context): Long = try {
        val stat = StatFs(context.filesDir.absolutePath)
        stat.availableBlocksLong * stat.blockSizeLong
    } catch (e: Exception) {
        0L
    }

    /** Deletes one pack. Returns true only when nothing of it is left behind. */
    fun delete(pack: Pack): Boolean {
        var ok = true
        for (root in pack.roots) {
            if (root.isDirectory) {
                for (child in root.listFiles().orEmpty()) {
                    if (!child.deleteRecursively()) ok = false
                }
                if (root.listFiles().orEmpty().isEmpty()) root.delete()
                if (root.exists()) ok = false
            } else if (root.exists() && !root.delete()) {
                ok = false
            }
        }
        return ok
    }

    /**
     * The mushaf is text now: the page images an older version downloaded are dead weight, so the
     * folder they sat in is removed once, on start, and the space comes back to the reader.
     */
    fun purgeLegacy(context: Context) {
        val old = File(context.filesDir, "mushaf")
        if (old.isDirectory) old.deleteRecursively()
    }

    /** "12.4 م.ب" / "480 ك.ب" / "11.8 ج.ب", written in the digits the rest of the app uses. */
    fun sizeText(context: Context, bytes: Long): String {
        val gb = bytes / (1024.0 * 1024.0 * 1024.0)
        val mb = bytes / (1024.0 * 1024.0)
        val text = when {
            gb >= 1.0 -> String.format(Locale.US, "%.1f", gb) + " " + context.getString(R.string.space_unit_gb)
            mb >= 1.0 -> String.format(Locale.US, "%.1f", mb) + " " + context.getString(R.string.space_unit_mb)
            else -> String.format(Locale.US, "%.0f", bytes / 1024.0) + " " + context.getString(R.string.space_unit_kb)
        }
        return Digits.of(text)
    }
}
