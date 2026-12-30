package com.gprayer.app.ui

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
import com.gprayer.app.core.AppIndex
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.HadithRepository
import com.gprayer.app.core.Palette

/** Searches every bundled collection. Runs off the main thread; each book is read once. */
class HadithSearchActivity : BaseActivity(), BottomNav.Tabbed {

    /** الشاشة بتعلن تابها بنفسها؛ البار بيقرأ منها مش بيحسبه */
    override val tab = BottomNav.LIBRARY


    private data class Hit(val collection: String, val collectionName: String, val number: Int, val chapter: Int, val text: String)

    private lateinit var palette: Palette
    private lateinit var list: ListView
    private lateinit var hint: TextView
    private var hits: List<Hit> = emptyList()
    private var generation = 0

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
        title.text = getString(R.string.hadith_search_title)
        Fonts.headline(title, this)

        val input = findViewById<EditText>(R.id.searchInput)
        input.hint = getString(R.string.hadith_search_hint)
        input.setTextColor(palette.text)
        input.setHintTextColor(palette.muted)
        Fonts.body(input, this)

        hint = findViewById(R.id.searchHint)
        Fonts.body(hint, this)
        hint.text = getString(R.string.hadith_search_note)

        list = findViewById(R.id.searchList)
        list.adapter = Adapter()
        list.setOnItemClickListener { _, _, position, _ ->
            val hit = hits[position]
            HadithSheet.show(this, palette, hit.collection, hit.collectionName, hit.chapter, hit.number, hit.text)
        }

        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                search(s?.toString().orEmpty())
            }
        })
    }

    private fun search(query: String) {
        val needle = AppIndex.normalize(query).trim()
        if (needle.length < 2) {
            hits = emptyList()
            hint.text = getString(R.string.hadith_search_note)
            (list.adapter as Adapter).notifyDataSetChanged()
            return
        }
        generation += 1
        val mine = generation
        hint.text = getString(R.string.loading)
        Thread {
            var failed = false
            val found = try {
                HadithRepository.search(this, query, 150).map {
                    Hit(it.collection, it.collectionName, it.number, it.chapter, it.text)
                }
            } catch (e: Exception) {
                failed = true
                emptyList()
            }
            runOnUiThread {
                if (mine != generation) return@runOnUiThread
                hits = found
                hint.text = when {
                    failed -> getString(R.string.search_failed)
                    found.isEmpty() -> getString(R.string.search_no_results)
                    else -> getString(R.string.search_results, Digits.of(found.size))
                }
                (list.adapter as Adapter).notifyDataSetChanged()
            }
        }.start()
    }

    /** First ~150 characters, ended on a whole word with an ellipsis. */
    private fun snippet(text: String): String {
        val clean = text.replace('\n', ' ').trim()
        if (clean.length <= 150) return clean
        val cut = clean.substring(0, 150)
        val space = cut.lastIndexOf(' ')
        return (if (space > 90) cut.substring(0, space) else cut).trimEnd() + " \u2026"
    }

    private inner class Adapter : BaseAdapter() {
        override fun getCount(): Int = hits.size
        override fun getItem(position: Int): Any = hits[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val density = resources.displayMetrics.density
            val hit = hits[position]
            val row = LinearLayout(this@HadithSearchActivity)
            row.orientation = LinearLayout.VERTICAL
            row.setPadding((20 * density).toInt(), (12 * density).toInt(), (20 * density).toInt(), (12 * density).toInt())

            val meta = TextView(this@HadithSearchActivity)
            meta.text = getString(R.string.share_card_hadith, hit.collectionName, hit.number)
            meta.textSize = 11.5f
            meta.setTextColor(palette.gold)
            meta.typeface = Fonts.bold(this@HadithSearchActivity)
            row.addView(meta)

            val body = TextView(this@HadithSearchActivity)
            // Cut at a word boundary: TextView's own ellipsis breaks mid-word, which
            // looked like a typo in the list.
            body.text = snippet(hit.text)
            body.textSize = 16f
            body.maxLines = 3
            body.setTextColor(palette.text)
            body.typeface = Fonts.script(this@HadithSearchActivity)
            body.setLineSpacing((4 * density).toFloat(), 1.62f)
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
