package com.gprayer.app.ui

import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.HadithRepository
import com.gprayer.app.core.Palette
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.TranslationRepository

/**
 * بند ٢٨ (3.0.0): بحث واحد فوق كل المحتوى — أسماء السور، الآيات (بالترجمة المختارة)،
 * الكتب، والأحاديث — والنتايج مقسّمة بالنوع، كل قسم بعنوانه وعدّاده.
 */
class UnifiedSearchActivity : BaseActivity() {

    private lateinit var palette: Palette
    private lateinit var results: LinearLayout
    private var query = ""

    override val showsBackArrow: Boolean get() = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.of(this)
        setContentView(R.layout.activity_unified_search)
        results = findViewById(R.id.searchResults)
        val field = findViewById<EditText>(R.id.searchField)
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val next = s?.toString().orEmpty().trim()
                if (next == query) return
                query = next
                paint()
            }
        })
        paint()
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

    private var generation = 0

    /**
     * بند ١٦ (مراجعة ١ يناير): البحث في الترجمة والأحاديث كان بيتنفّذ على المين ثريد مع كل
     * حرف بيكتبه المستخدم — تحميل ملفات كبيرة + مسح نص كامل. البحث بقى في ثريد خلفي بحارس
     * generation (نفس نمط HadithSearchActivity)، وبناء الصفوف بس هو اللي على المين ثريد.
     */
    private fun paint() {
        results.removeAllViews()
        if (query.length < 2) {
            results.addView(note(getString(R.string.search_unified_hint)))
            return
        }
        generation += 1
        val mine = generation
        val q = query
        Thread {
            val verses = runCatching { TranslationRepository.search(this, q, 8) }.getOrDefault(emptyList())
            val hadiths = runCatching { HadithRepository.search(this, q, 6) }.getOrDefault(emptyList())
            runOnUiThread {
                if (mine != generation) return@runOnUiThread
                paintResults(q, verses, hadiths)
            }
        }.apply { name = "unified-search"; isDaemon = true }.start()
    }

    private fun paintResults(
        q: String,
        verses: List<Triple<Int, Int, String>>,
        hadiths: List<HadithRepository.Hit>
    ) {
        var total = 0

        // ١) السور
        val surahs = (1..QuranMeta.SURAH_COUNT).filter {
            QuranMeta.name(it).contains(q) || QuranMeta.name(it, english = true).contains(q, true)
        }.take(6)
        if (surahs.isNotEmpty()) {
            total += surahs.size
            results.addView(section(getString(R.string.search_section_surahs), surahs.size))
            surahs.forEach { n ->
                results.addView(row(QuranMeta.name(n), getString(R.string.search_surah_meta, Digits.of(n.toString()))) {
                    startActivity(
                        Intent(this, MushafReaderActivity::class.java)
                            .putExtra(MushafReaderActivity.EXTRA_SURAH, n)
                            .putExtra(MushafReaderActivity.EXTRA_AYAH, 1)
                    )
                })
            }
        }

        // ٢) الآيات — بالترجمة المختارة في القارئ
        if (verses.isNotEmpty()) {
            total += verses.size
            results.addView(section(getString(R.string.search_section_verses), verses.size))
            verses.forEach { hit ->
                val (surah, ayah, text) = hit
                results.addView(row(QuranMeta.name(surah) + " · " + Digits.of(ayah.toString()), text.take(90)) {
                    startActivity(
                        Intent(this, MushafReaderActivity::class.java)
                            .putExtra(MushafReaderActivity.EXTRA_SURAH, surah)
                            .putExtra(MushafReaderActivity.EXTRA_AYAH, ayah)
                    )
                })
            }
        }

        // ٣) الأحاديث
        if (hadiths.isNotEmpty()) {
            total += hadiths.size
            results.addView(section(getString(R.string.search_section_hadith), hadiths.size))
            hadiths.forEach { hit ->
                results.addView(row(getString(R.string.search_section_hadith), hit.text.take(90)) {
                    startActivity(Intent(this, HadithSearchActivity::class.java).putExtra("q", q))
                })
            }
        }

        // ٤) الكتب
        val books = bookTitles().filter { it.first.contains(q) }
        if (books.isNotEmpty()) {
            total += books.size
            results.addView(section(getString(R.string.search_section_books), books.size))
            books.forEach { (title, open) -> results.addView(row(title, getString(R.string.search_section_books)) { open() }) }
        }

        if (total == 0) results.addView(note(getString(R.string.search_no_results) + " (" + q + ")"))
    }

    private fun bookTitles(): List<Pair<String, () -> Unit>> = listOf(
        getString(R.string.lib_book_nawawi) to { openBook(BookActivity.NAWAWI) },
        getString(R.string.lib_book_riyad) to { openBook(BookActivity.RIYAD) },
        getString(R.string.lib_book_seerah) to { openBook(BookActivity.SEERAH) },
        getString(R.string.lib_book_tibb) to { openBook(BookActivity.TIBB) },
        getString(R.string.lib_book_qisas) to { openBook(BookActivity.QISAS) },
        getString(R.string.lib_book_sahaba) to { openBook(BookActivity.SAHABA) },
        getString(R.string.lib_book_ummahat) to { openBook(BookActivity.UMMAHAT) },
        getString(R.string.lib_book_kids) to { openBook(BookActivity.KIDS) },
        getString(R.string.lib_book_ta3lim) to { openBook(BookActivity.TA3LIM) },
        getString(R.string.lib_book_shamail) to { openBook(BookActivity.SHAMAIL) },
        getString(R.string.lib_book_adab) to { openBook(BookActivity.ADAB) },
        getString(R.string.lib_book_malik) to { openBook(BookActivity.MALIK) },
        getString(R.string.lib_book_bulugh) to { openBook(BookActivity.BULUGH) },
        getString(R.string.lib_book_mishkat) to { openBook(BookActivity.MISHKAT) },
        getString(R.string.lib_book_duas) to { openBook(BookActivity.DUAS) },
        getString(R.string.talqeen_title) to { startActivity(Intent(this, TalqeenActivity::class.java)) }
    )

    private fun openBook(key: String) {
        startActivity(Intent(this, BookActivity::class.java).putExtra(BookActivity.EXTRA_BOOK, key))
    }

    private fun section(title: String, count: Int): TextView = TextView(this).apply {
        text = title + "  ·  " + Digits.of(count.toString())
        textSize = 11.5f
        setTextColor(palette.muted)
        gravity = Gravity.START
        setPadding(dp(18f), dp(12f), dp(18f), dp(4f))
        Fonts.body(this, this@UnifiedSearchActivity, isBold = true)
    }

    private fun note(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 13f
        setTextColor(palette.muted)
        gravity = Gravity.CENTER
        setPadding(dp(20f), dp(28f), dp(20f), dp(20f))
        Fonts.body(this, this@UnifiedSearchActivity)
    }

    private fun row(title: String, sub: String, onTap: () -> Unit): LinearLayout {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            isFocusable = true
            setPadding(dp(18f), dp(11f), dp(18f), dp(11f))
            setOnClickListener { onTap() }
        }
        wrap.addView(TextView(this).apply {
            text = title
            textSize = 14.5f
            setTextColor(palette.text)
            gravity = Gravity.START
            typeface = Typeface.DEFAULT_BOLD
            Fonts.body(this, this@UnifiedSearchActivity, isBold = true)
        })
        if (sub.isNotBlank()) wrap.addView(TextView(this).apply {
            text = sub
            textSize = 11.5f
            setTextColor(palette.muted)
            gravity = Gravity.START
            maxLines = 2
            setPadding(0, dp(2f), 0, 0)
            Fonts.body(this, this@UnifiedSearchActivity)
        })
        return wrap
    }
}
