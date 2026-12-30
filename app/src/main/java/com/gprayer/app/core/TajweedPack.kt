package com.gprayer.app.core

import org.tukaani.xz.XZInputStream
import java.io.File
import java.io.RandomAccessFile

/**
 * حزمة التجويد: شرائح الأحكام لكل آية، مولَّدة على نص التطبيق نفسه (نقاط كود، مش بايتات).
 *
 * الشكل الثنائي `TJW1`: رأس JSON + سجلات varint لكل آية. التحميل بيبني فهرس مواضع بس،
 * والشرائح بتتفكّ عند الطلب لآية واحدة — فمفيش ١٧٨ ألف كائن في الذاكرة.
 *
 * الحزمة مش جوّه الـAPK: بتتنزّل بضغطة زي باقي حزم المحتوى، والتطبيق بيفتح من غيرها عادي.
 */
class TajweedPack private constructor(
    private val file: File,
    val corpusVersion: String,
    val riwayah: String,
    val editionSha256: String,
    val editionAyahCount: Int,
    val ruleIds: List<String>,
    private val index: Map<Long, LongArray>,
    val ayahCount: Int,
    val spanCount: Int
) {

    /** شريحة واحدة: مواضع نقاط كود في نص الآية، و`end` غير شامل. اللي بيتلوّن هو الـfocus. */
    data class Span(
        val start: Int,
        val end: Int,
        val ruleId: String,
        val focusStart: Int,
        val focusEnd: Int
    )

    fun spans(surah: Int, ayah: Int): List<Span> {
        val entry = index[key(surah, ayah)] ?: return emptyList()
        val offset = entry[0]
        val count = entry[1].toInt()
        if (count == 0) return emptyList()
        return try {
            RandomAccessFile(file, "r").use { raf ->
                raf.seek(offset)
                val reader = VarintReader(raf)
                val out = ArrayList<Span>(count)
                var prev = 0
                for (i in 0 until count) {
                    val ruleIdx = reader.read()
                    val start = prev + reader.read()
                    val end = start + reader.read()
                    val hasFocus = reader.read()
                    var focusStart = start
                    var focusEnd = end
                    if (hasFocus == 1) {
                        focusStart = start + reader.read()
                        focusEnd = focusStart + reader.read()
                    }
                    out.add(
                        Span(
                            start = start,
                            end = end,
                            ruleId = ruleIds.getOrElse(ruleIdx) { "" },
                            focusStart = focusStart,
                            focusEnd = focusEnd
                        )
                    )
                    prev = start
                }
                out
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private class VarintReader(private val raf: RandomAccessFile) {
        fun read(): Int {
            var shift = 0
            var value = 0
            while (true) {
                val b = raf.read()
                if (b < 0) throw IllegalStateException("truncated varint")
                value = value or ((b and 0x7f) shl shift)
                if (b and 0x80 == 0) return value
                shift += 7
                if (shift > 35) throw IllegalStateException("varint too long")
            }
        }
    }

    companion object {

        /**
         * The pack that ships inside the app, unpacked once into the cache.
         *
         * SPEC: the annotations are generated on this app's own text, so they are read
         * straight from the assets — no download, no network.
         */
        @Volatile private var shipped: TajweedPack? = null
        @Volatile private var shippedTried = false

        fun forContext(context: android.content.Context): TajweedPack? {
            shipped?.let { return it }
            if (shippedTried) return null
            shippedTried = true
            return try {
                val target = java.io.File(context.cacheDir, "tajweed_hafs.bin.xz")
                if (!target.exists() || target.length() == 0L) {
                    context.assets.open("content/tajweed_hafs.bin.xz").use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    }
                }
                open(target)?.also { shipped = it }
            } catch (e: Exception) {
                null
            }
        }

        private fun key(surah: Int, ayah: Int): Long = (surah.toLong() shl 32) or (ayah.toLong() and 0xffffffffL)

        /** يفتح الحزمة ويبني الفهرس. بيرجع null لو الملف مش موجود أو تالف — التطبيق بيفتح من غيرها. */
        fun open(packed: File): TajweedPack? {
            if (!packed.exists() || packed.length() == 0L) return null
            val plain = File(packed.parentFile, packed.nameWithoutExtension + ".bin")
            return try {
                if (!plain.exists() || plain.length() == 0L) {
                    XZInputStream(packed.inputStream()).use { input ->
                        plain.outputStream().use { output -> input.copyTo(output) }
                    }
                }
                parse(plain)
            } catch (e: Exception) {
                null
            }
        }

        private fun parse(file: File): TajweedPack? = RandomAccessFile(file, "r").use { raf ->
            val magic = ByteArray(4)
            raf.readFully(magic)
            if (String(magic) != "TJW1") return null
            val reader = VarintReader(raf)
            val headerLen = reader.read()
            val headerBytes = ByteArray(headerLen)
            raf.readFully(headerBytes)
            val header = String(headerBytes, Charsets.UTF_8)

            val corpusVersion = jsonString(header, "corpusVersion")
            val riwayah = jsonString(header, "riwayah")
            val editionSha = jsonString(header, "sha256")
            val editionAyahs = jsonInt(header, "ayahCount")
            val rules = jsonStringArray(header, "ruleIds")

            val ayahCount = reader.read()
            val index = HashMap<Long, LongArray>(ayahCount * 2)
            var spans = 0
            for (i in 0 until ayahCount) {
                val surah = reader.read()
                val ayah = reader.read()
                val count = reader.read()
                val recordStart = raf.filePointer
                index[key(surah, ayah)] = longArrayOf(recordStart, count.toLong())
                spans += count
                repeat(count) {
                    reader.read()          // ruleIdx
                    reader.read()          // start - prev
                    reader.read()          // end - start
                    if (reader.read() == 1) { // hasFocus
                        reader.read()
                        reader.read()
                    }
                }
            }
            TajweedPack(file, corpusVersion, riwayah, editionSha, editionAyahs, rules, index, ayahCount, spans)
        }

        // --- قراءة الحقول من رأس JSON بدون مكتبة: الرأس صغير وبسيط ومولَّد آليًا ---

        private fun jsonString(header: String, field: String): String {
            val m = Regex("\"$field\"\\s*:\\s*\"([^\"]*)\"").find(header) ?: return ""
            return m.groupValues[1]
        }

        private fun jsonInt(header: String, field: String): Int {
            val m = Regex("\"$field\"\\s*:\\s*(\\d+)").find(header) ?: return 0
            return m.groupValues[1].toIntOrNull() ?: 0
        }

        private fun jsonStringArray(header: String, field: String): List<String> {
            val start = header.indexOf("\"$field\"")
            if (start < 0) return emptyList()
            val open = header.indexOf('[', start)
            val close = header.indexOf(']', open)
            if (open < 0 || close < 0) return emptyList()
            return Regex("\"([^\"]*)\"").findAll(header.substring(open + 1, close)).map { it.groupValues[1] }.toList()
        }
    }
}
