package com.gprayer.app.ui

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.QuranRepository

/** Full-text search over the 6,236 ayat, ignoring diacritics. */
class QuranSearchActivity : BaseActivity(), BottomNav.Tabbed {

    /** الشاشة بتعلن تابها بنفسها؛ البار بيقرأ منها مش بيحسبه */
    override val tab = BottomNav.QURAN


    companion object {
        const val EXTRA_QUERY = "query"
    }

    private data class Hit(val surah: Int, val ayah: Int, val text: String)

    private lateinit var palette: Palette
    private lateinit var list: ListView
    private lateinit var hint: TextView
    private var hits: List<Hit> = emptyList()

    /** بحث واحد في الخلفية، وأحدث ضغطة هي اللي تظهر (بند ٥٠). */
    private var searchGeneration = 0
    private val searchExecutor: java.util.concurrent.ExecutorService =
        java.util.concurrent.Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_search)
        palette = Palette.of(this)
        applyPaletteToStatusBar()

        findViewById<ImageButton>(R.id.btnBack).apply {
            setColorFilter(palette.text)
            setOnClickListener { finish() }
        }
        val title = findViewById<TextView>(R.id.screenTitle)
        title.text = getString(R.string.quran_search_title)
        Fonts.headline(title, this)

        val input = findViewById<EditText>(R.id.searchInput)
        input.hint = getString(R.string.quran_search_hint)
        input.setTextColor(palette.text)
        input.setHintTextColor(palette.muted)
        Fonts.body(input, this)

        hint = findViewById(R.id.searchHint)
        Fonts.body(hint, this)
        hint.text = getString(R.string.quran_search_hint_long)

        list = findViewById(R.id.searchList)
        list.adapter = Adapter()
        list.setOnItemClickListener { _, _, position, _ ->
            val hit = hits[position]
            // بند ٤١ + ٥١ (من المراجعة): نتيجة البحث كانت بتفتح **وضع الصور** دايمًا حتى لو
            // المستخدم شغال في الوضع النصي. دلوقتي بتفتح الوضع المختار، زي أي مدخل تاني للقارئ.
            if (Prefs.mushafTextMode) {
                startActivity(
                    Intent(this, QuranReaderActivity::class.java)
                        .putExtra(QuranReaderActivity.EXTRA_SURAH, hit.surah)
                        .putExtra(QuranReaderActivity.EXTRA_AYAH, hit.ayah)
                )
                return@setOnItemClickListener
            }
            startActivity(
                Intent(this, MushafReaderActivity::class.java)
                    .putExtra(MushafReaderActivity.EXTRA_SURAH, hit.surah)
                    .putExtra(MushafReaderActivity.EXTRA_AYAH, hit.ayah)
                    .putExtra(
                        MushafReaderActivity.EXTRA_PAGE,
                        com.gprayer.app.core.QuranPages.pageOf(this, hit.surah, hit.ayah)
                    )
            )
        }

        intent.getStringExtra(EXTRA_QUERY)?.takeIf { it.isNotBlank() }?.let { initial ->
            input.setText(initial)
            input.setSelection(initial.length)
        }

        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val query = s?.toString().orEmpty()
                if (query.trim().length < 2) {
                    hits = emptyList()
                    hint.text = getString(R.string.quran_search_hint_long)
                    (list.adapter as Adapter).notifyDataSetChanged()
                    return
                }
                // بند ٥٠: البحث على المين ثريد كان بيمسح ٦٢٣٦ آية مع كل حرف. دلوقتي بيتنفّذ
                // على ثريد واحد خلفي، ورقم الجيل بيتأكد إن نتيجة قديمة ما تسبقش الأحدث.
                val generation = ++searchGeneration
                // قرار محمد: البحث بيشتغل على اللغة اللي المصحف معروض بيها. لو الصفحة
                // بتقرأ بالترجمة (وضع النص + الترجمة أساسية) البحث بيبقى في نص الترجمة
                // ونتيجته بلغتها بس؛ غير كده عربي زي الأصل.
                val searchTranslation = Prefs.mushafTextMode && Prefs.translationPrimary &&
                    com.gprayer.app.core.TranslationRepository.current(this@QuranSearchActivity) != null
                searchExecutor.execute {
                    val found = if (searchTranslation) {
                        com.gprayer.app.core.TranslationRepository
                            .search(this@QuranSearchActivity, query)
                            .map { Hit(it.first, it.second, it.third) }
                    } else {
                        QuranRepository.search(this@QuranSearchActivity, query)
                            .map { Hit(it.first, it.second, it.third) }
                    }
                    runOnUiThread {
                        if (generation != searchGeneration) return@runOnUiThread
                        hits = found
                        hint.text = if (hits.isEmpty()) getString(R.string.search_no_results)
                        else getString(R.string.search_results, Digits.of(hits.size))
                        (list.adapter as Adapter).notifyDataSetChanged()
                    }
                }
            }
        })
    }

    private inner class Adapter : BaseAdapter() {
        override fun getCount(): Int = hits.size
        override fun getItem(position: Int): Any = hits[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val density = resources.displayMetrics.density
            val hit = hits[position]
            val row = LinearLayout(this@QuranSearchActivity)
            row.orientation = LinearLayout.VERTICAL
            row.setPadding((20 * density).toInt(), (12 * density).toInt(), (20 * density).toInt(), (12 * density).toInt())

            val meta = TextView(this@QuranSearchActivity)
            // SPEC: a result says where it is - the surah, the verse and the page it opens on.
            meta.text = getString(
                R.string.search_hit_meta,
                QuranMeta.name(hit.surah),
                com.gprayer.app.core.Digits.of(hit.ayah),
                com.gprayer.app.core.Digits.of(
                    com.gprayer.app.core.QuranPages.pageOf(this@QuranSearchActivity, hit.surah, hit.ayah)
                )
            )
            meta.textSize = 11.5f
            meta.setTextColor(palette.gold)
            meta.typeface = Fonts.bold(this@QuranSearchActivity)
            row.addView(meta)

            val body = TextView(this@QuranSearchActivity)
            body.text = hit.text
            body.textSize = 16f
            body.maxLines = 3
            body.ellipsize = android.text.TextUtils.TruncateAt.END
            body.setTextColor(palette.text)
            body.typeface = Fonts.script(this@QuranSearchActivity)
            body.setLineSpacing(6f, 1.62f)
            body.gravity = Gravity.START
            body.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (4 * density).toInt() }
            row.addView(body)
            return row
        }
    }
}
