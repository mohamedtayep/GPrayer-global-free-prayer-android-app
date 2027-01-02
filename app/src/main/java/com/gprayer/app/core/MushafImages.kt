package com.gprayer.app.core

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * The printed page, as it ships from SakinaDevGroup.
 *
 * SPEC (محمد): «القرار: (أ) — نكمّل على صور Sakina زي ما هي» و«الصفحة النهارية = الملف الأصلي من
 * المصدر كما هو… والصفحة الليلية = نفس ملف المصدر، والحبر الغامق فقط يتحول أبيض». So there is one
 * source and two of its own files per page: `light/p<n>.png` and `dark/p<n>.png`, 1080x2160,
 * used untouched. Each page is checked against its own SHA-256 before it is kept, and the CDN
 * mirror is only tried when the first host fails.
 */
object MushafImages {

    const val PAGE_COUNT = 604

    private const val LIGHT = "https://raw.githubusercontent.com/SakinaDevGroup/mushaf-tajweed-cdn/main/light/p"
    private const val DARK = "https://raw.githubusercontent.com/SakinaDevGroup/mushaf-tajweed-cdn/main/dark/p"
    private const val LIGHT_MIRROR = "https://cdn.jsdelivr.net/gh/SakinaDevGroup/mushaf-tajweed-cdn@main/light/p"
    private const val DARK_MIRROR = "https://cdn.jsdelivr.net/gh/SakinaDevGroup/mushaf-tajweed-cdn@main/dark/p"
    // عيب محمد (٣٠ ديسمبر): مصحف الصور ماكانش بيفتح لما الاستضافة الأولى أو التانية تتحجب على
    // شبكته. نفس الملفات من نفس المصدر عبر gcore كمان، بنفس البصمة والمقاس.
    private const val LIGHT_GCORE = "https://gcore.jsdelivr.net/gh/SakinaDevGroup/mushaf-tajweed-cdn@main/light/p"
    private const val DARK_GCORE = "https://gcore.jsdelivr.net/gh/SakinaDevGroup/mushaf-tajweed-cdn@main/dark/p"

    /**
     * الصفحات المدمجة في الـAPK: هي المصدر، ومفيش ملف محفوظ ينافسها.
     *
     * قرار محمد (٣٠ ديسمبر، النهائي): صفحة واحدة بس (١) بنسختيها النهاري والليلي جوه الـAPK —
     * عشان المصحف يفتح على صفحة حقيقية من أول لحظة بدون شبكة، وحجم التطبيق يفضل ~٣٨ ميجا.
     * الباقي كله (٢–٦٠٤) بيتنزّل عند الحاجة.
     */
    private val BUNDLED = setOf(1)

    fun isBundled(page: Int): Boolean = page in BUNDLED

    /**
     * أول تشغيل بعد تحديث: أي ملف محفوظ مقاسه مش مطابق لـpages.json (نسخ ١٠٨٠×٢٦١٢ القديمة)
     * بيتمسح، والصفحات المدمجة كمان، عشان ما يفضلش كاش قديم تحت الرسم.
     */
    fun migrateCache(context: Context) {
        runCatching {
            val dir = dir(context)
            val files = dir.listFiles() ?: return@runCatching
            for (f in files) {
                val page = Regex("p(\\d+)(dark)?\\.png").find(f.name)?.groupValues?.get(1)?.toIntOrNull()
                    ?: continue
                val night = f.name.contains("dark")
                if (isBundled(page)) { runCatching { f.delete() }; continue }
                val fact = fact(context, page, night)
                if (fact != null && f.length() != fact.size) runCatching { f.delete() }
            }
        }
    }

    fun dir(context: Context): File =
        File(context.filesDir, "mushaf-pages").apply { mkdirs() }

    /**
     * الصفحة على الجهاز — ملف واحد كامل لكل صفحة.
     *
     * قرار محمد (٢ يناير): «الصور تتنزّل كاملة، مفيش تقسيم نهاري/ليلي». بقى فيه ملف واحد
     * `p<n>.png`، والنسخة الليلية القديمة `p<n>dark.png` بتتقبل كاحتياطي عشان الصفحات اللي
     * اتنزّلت قبل التحديث تفضل ظاهرة من غير ما المستخدم ينزّلها تاني.
     */
    fun file(context: Context, page: Int, night: Boolean = false): File? {
        if (page !in 1..PAGE_COUNT) return null
        val dir = dir(context)
        val names = listOf("p$page.png", "p${page}dark.png")
        for (name in names) {
            val f = File(dir, name)
            if (!f.exists() || f.length() <= 4096) continue
            // عيب محمد (٢٩ ديسمبر): نسخة قديمة محفوظة على الجهاز من زمن ١٠٨٠×٢٦١٢ كانت بتتفضّل
            // على الـasset، فالتظليل يزحلق على الصفحات المدمجة بس (١ و٢). أي ملف مقاسه مش
            // مطابق للي في pages.json بيتمسح ويتبني من جديد (الـasset أو التحميل).
            val fact = fact(context, page, name.contains("dark"))
            if (fact != null && f.length() != fact.size) {
                android.util.Log.w(
                    "GPrayerRects",
                    "cached page " + page + " (" + f.length() + " bytes) is not the manifest's " +
                        fact.size + " - removed"
                )
                runCatching { f.delete() }
                continue
            }
            return f
        }
        return null
    }

    fun isDownloaded(context: Context, page: Int, night: Boolean = false): Boolean =
        file(context, page, night) != null

    /**
     * The hosts to try, in order. Always the full page: the day/night split is gone, so the
     * light file is the only file the app downloads and keeps.
     */
    fun urls(page: Int, night: Boolean = false): List<String> =
        listOf(LIGHT + page + ".png", LIGHT_MIRROR + page + ".png", LIGHT_GCORE + page + ".png")

    fun url(page: Int, night: Boolean = false): String = urls(page, night).first()

    private var manifest: Map<String, PageFact>? = null

    /** What the source publishes for one page: its SHA-256 and its size in bytes. */
    data class PageFact(val sha: String, val size: Long)

    private fun manifest(context: Context): Map<String, PageFact> {
        manifest?.let { return it }
        val out = HashMap<String, PageFact>()
        runCatching {
            val text = context.assets.open("mushaf/pages.json").bufferedReader().use { it.readText() }
            val root = JSONObject(text)
            for (theme in listOf("light", "dark")) {
                val t = root.optJSONObject(theme) ?: continue
                for (p in t.keys()) {
                    val row = t.getJSONObject(p)
                    out["$theme/$p"] = PageFact(row.getString("sha"), row.getLong("size"))
                }
            }
        }
        manifest = out
        return out
    }

    fun fact(context: Context, page: Int, night: Boolean): PageFact? =
        manifest(context)[(if (night) "dark" else "light") + "/" + page]

    fun expectedSha(context: Context, page: Int, night: Boolean): String? =
        fact(context, page, night)?.sha

    fun sha256(bytes: ByteArray): String {
        val d = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(d.size * 2)
        for (b in d) sb.append(String.format("%02x", b))
        return sb.toString()
    }

    /** Saves the page's bytes once they match the published digest. Null when they do not. */
    fun save(context: Context, page: Int, bytes: ByteArray, night: Boolean = false): File? {
        if (page !in 1..PAGE_COUNT || bytes.size < 4096) return null
        val want = expectedSha(context, page, false)
        if (want != null && sha256(bytes) != want) return null
        val target = File(dir(context), "p$page.png")
        return try {
            target.writeBytes(bytes)
            target
        } catch (e: Exception) {
            null
        }
    }

    fun delete(context: Context, page: Int) {
        file(context, page, false)?.delete()
        file(context, page, true)?.delete()
    }

    fun totalBytes(context: Context): Long =
        dir(context).listFiles()?.sumOf { it.length() } ?: 0L
}
