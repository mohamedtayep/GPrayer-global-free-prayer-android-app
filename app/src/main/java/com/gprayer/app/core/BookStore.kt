package com.gprayer.app.core

import android.content.Context
import org.json.JSONObject
import java.io.ByteArrayInputStream

/**
 * الكتاب بيتقرا ويتفكّ **بره المين ثريد**، والنتيجة بتتقري من الكاش بعد كده.
 *
 * السبب: السيرة النبوية ٤٫٢ ميجا JSON مضغوطة لـ٨٧٥ كيلو. فكّ الضغط + `org.json` على مين
 * ثريد واحد معناها إن أول ما الفهرس يتفتح الشاشة بتقف لحد ما الكتاب كله يتفكّ.
 * كل الكتب بتعدي من هنا، فكلهم بيتحسنوا مرة واحدة.
 */
object BookStore {

    /** كتاب جاهز للعرض: العنوان، صفحاته، وفهرسه كشجرة. */
    data class Book(
        val key: String,
        val title: String,
        // بند ٧ (مراجعة 3.0.66): المؤلف كان مكتوب في الملفات وبيتقرا للعنوان بس — الكتب
        // الجديدة (مشكاة، الموطأ، الشمائل…) المؤلف جزء من هويتها، فبقى يتقرا ويتعرض.
        val author: String,
        val pages: List<String>,
        val roots: List<BookIndex.Node>
    )

    /** كتابين في الذاكرة بالكتير (السيرة لوحدها ٤ ميجا نص)، والأكثر استخدامًا يفضل. */
    private const val MAX_CACHED = 2

    private val cache = object : LinkedHashMap<String, Book>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Book>?): Boolean =
            size > MAX_CACHED
    }

    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "book-load").apply { priority = Thread.MIN_PRIORITY }
    }

    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    /** الكتاب لو محمّل قبل كده — يعني فتح تاني فوري من غير أي قراءة. */
    fun cached(key: String): Book? = synchronized(cache) { cache[key] }

    /**
     * يحمّل الكتاب في الخلفية وبعدين بينادي `onDone` على المين ثريد.
     * `null` معناها إن الملف مش موجود أو تالف — الشاشة بتقول «الكتاب غير متاح».
     */
    fun load(context: Context, key: String, onDone: (Book?) -> Unit) {
        val app = context.applicationContext
        // Robolectric: الشاشة لازم تكون جاهزة بعد setup() في الاختبار، فبنقرا في نفس الخيط.
        if (inlineForTest) {
            val book = read(app, key)
            if (book != null) synchronized(cache) { cache[key] = book }
            onDone(book)
            return
        }
        worker.execute {
            val book = read(app, key)
            if (book != null) synchronized(cache) { cache[key] = book }
            main.post { onDone(book) }
        }
    }

    /** هل إحنا جوه Robolectric؟ (نفس اللي بيحدد بيئة الاختبار عند أندرويد) */
    private val inlineForTest: Boolean
        get() = android.os.Build.FINGERPRINT?.contains("robolectric") == true ||
            android.os.Build.PRODUCT?.contains("robolectric") == true

    /** اسم الـasset لكل كتاب، والاسم اللي الـAPK شايله فعلًا (aapt بيشيل `.gz`). */
    private fun assetFor(key: String): String = when (key) {
        "riyad" -> "content/book_riyad_salihin"
        "nawawi" -> "content/book_nawawi40"
        "seerah" -> "content/book_seerah"
        "qisas_anbiya" -> "content/book_qisas_anbiya"
        "sahaba" -> "content/book_sahaba"
        "ummahat" -> "content/book_ummahat"
        "kids" -> "content/book_kids"
        "ta3lim" -> "content/book_ta3lim"
        "shamail" -> "content/book_shamail"
        "adab" -> "content/book_adab"
        "malik" -> "content/book_malik"
        "bulugh" -> "content/book_bulugh"
        "mishkat" -> "content/book_mishkat"
        "duas" -> "content/book_duas"
        else -> "content/book_tibb_nabawi"
    }

    private fun read(context: Context, key: String): Book? {
        val base = assetFor(key)
        return try {
            // الـbuild بيفكّ الـ`.gz` وهو بيجهّز الـAPK، فالاسم جوه التطبيق من غير `.gz`؛
            // بنجرّب الاتنين، وبنفكّ الضغط بس لو البايتات مضغوطة فعلًا.
            val raw = openAsset(context, base)
            val root = org.json.JSONTokener(
                String(decompress(raw), Charsets.UTF_8)
            ).nextValue() as JSONObject
            val pages = ArrayList<String>()
            root.optJSONArray("pages")?.let { array ->
                for (i in 0 until array.length()) pages.add(array.optString(i))
            }
            // مكان بداية كل صفحة في نص الكتاب، عشان رقم الحرف في الفهرس يقع على صفحته.
            val offsets = ArrayList<Int>(pages.size)
            var at = 0
            for (pageText in pages) {
                offsets.add(at)
                at += pageText.length
            }
            Book(
                key = key,
                title = root.optString("title"),
                author = root.optString("author"),
                pages = pages,
                roots = BookIndex.parse(root, offsets)
            )
        } catch (e: Exception) {
            null
        }
    }

    private fun openAsset(context: Context, base: String): ByteArray {
        for (name in listOf("$base.json", "$base.json.gz")) {
            try {
                return context.assets.open(name).use { it.readBytes() }
            } catch (e: Exception) {
                // جرّب الاسم التاني.
            }
        }
        throw java.io.FileNotFoundException(base)
    }

    private fun decompress(bytes: ByteArray): ByteArray = try {
        java.util.zip.GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() }
    } catch (e: Exception) {
        bytes
    }
}
