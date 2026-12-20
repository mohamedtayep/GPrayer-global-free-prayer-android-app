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
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.QuranRepository
import com.gprayer.app.core.TranslationRepository

/** Full-text search over the 6,236 ayat, ignoring diacritics. */
class QuranSearchActivity : BaseActivity() {

    companion object {
        const val EXTRA_QUERY = "query"
    }

    private data class Hit(val surah: Int, val ayah: Int, val text: String, val language: String? = null)

    private lateinit var palette: Palette
    private lateinit var list: ListView
    private lateinit var hint: TextView
    private var hits: List<Hit> = emptyList()

    /** One worker for the searches, and the number of the newest one so a stale answer is dropped. */
    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var seq = 0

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
        Fonts.title(title, this)

        val input = findViewById<EditText>(R.id.searchInput)
        input.hint = getString(R.string.quran_search_hint)
        input.setTextColor(palette.text)
        input.setHintTextColor(palette.muted)
        Fonts.body(input, this)

        hint = findViewById(R.id.searchHint)
        Fonts.body(hint, this)
        hint.text = getString(R.string.quran_search_hint_all)

        list = findViewById(R.id.searchList)
        list.adapter = Adapter()
        list.setOnItemClickListener { _, _, position, _ ->
            val hit = hits[position]
            startActivity(
                Intent(this, QuranReaderActivity::class.java)
                    .putExtra(QuranReaderActivity.EXTRA_SURAH, hit.surah)
                    .putExtra(QuranReaderActivity.EXTRA_AYAH, hit.ayah)
            )
        }

        intent.getStringExtra(EXTRA_QUERY)?.takeIf { it.isNotBlank() }?.let { initial ->
            input.setText(initial)
            input.setSelection(initial.length)
        }

        // SPEC: the screen is opened to search, so the field is ready to type in.
        input.requestFocus()
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)

        // SPEC: the first search reads every bundled language off the disk, so the scan runs on one
        // background thread and only the newest query's answer reaches the list. A keystroke never
        // blocks the field it was typed into.
        fun run(query: String) {
            seq++
            val token = seq
            val needle = query.trim()
            if (needle.length < 2) {
                hits = emptyList()
                hint.text = getString(R.string.quran_search_hint_all)
                (list.adapter as Adapter).notifyDataSetChanged()
                return
            }
            hint.text = getString(R.string.search_running)
            worker.execute {
                // SPEC: one box searches the Quran text and every translation bundled with the app;
                // a translation hit carries its language so the row can say where it came from.
                val quran = QuranRepository.search(this, needle).map { Hit(it.first, it.second, it.third) }
                val translations = TranslationRepository.search(this, needle)
                    .map { Hit(it.surah, it.ayah, it.text, it.language) }
                val merged = (quran + translations).take(120)
                list.post {
                    if (token != seq) return@post
                    hits = merged
                    hint.text = if (merged.isEmpty()) getString(R.string.search_no_results)
                    else getString(R.string.search_results, merged.size)
                    (list.adapter as Adapter).notifyDataSetChanged()
                }
            }
        }

        intent.getStringExtra(EXTRA_QUERY)?.takeIf { it.isNotBlank() }?.let { run(it) }

        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                run(s?.toString().orEmpty())
            }
        })
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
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
            // SPEC: the surah and the ayah number in the app's own digits, as everywhere else.
            meta.text = getString(
                R.string.share_ayah_one,
                QuranMeta.name(hit.surah),
                com.gprayer.app.core.Digits.of(hit.ayah)
            )
            meta.textSize = 11.5f
            meta.setTextColor(palette.gold)
            meta.typeface = Fonts.bold(this@QuranSearchActivity)
            row.addView(meta)

            val tag = hit.language
            if (tag != null) {
                val line = TextView(this@QuranSearchActivity)
                line.text = getString(R.string.search_translation_tag, tag)
                line.textSize = 11f
                line.setTextColor(palette.muted)
                Fonts.body(line, this@QuranSearchActivity)
                row.addView(line)
            }

            val body = TextView(this@QuranSearchActivity)
            body.text = hit.text
            body.textSize = 16f
            body.maxLines = 3
            body.ellipsize = android.text.TextUtils.TruncateAt.END
            body.setTextColor(palette.text)
            Fonts.body(body, this@QuranSearchActivity)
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
