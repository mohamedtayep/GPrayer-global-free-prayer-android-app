package com.gprayer.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import com.gprayer.app.R
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.HadithRepository
import com.gprayer.app.core.Palette

/** The hadith of one chapter, read straight from the bundled table. */
class HadithChapterActivity : BaseActivity(), BottomNav.Tabbed {

    /** الشاشة بتعلن تابها بنفسها؛ البار بيقرأ منها مش بيحسبه */
    override val tab = BottomNav.LIBRARY


    companion object {
        const val EXTRA_KEY = "collection"
        const val EXTRA_CHAPTER = "chapter"
        const val EXTRA_TITLE = "title"
    }

    private lateinit var palette: Palette
    private lateinit var list: ListView
    private var items: List<Pair<Int, String>> = emptyList()
    private var collectionName = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_reader_list)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        val key = intent.getStringExtra(EXTRA_KEY) ?: "bukhari"
        val chapterId = intent.getIntExtra(EXTRA_CHAPTER, 0)
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()

        findViewById<ImageButton>(R.id.btnBack).apply {
            setColorFilter(palette.text)
            setOnClickListener { finish() }
        }
        val header = findViewById<TextView>(R.id.screenTitle)
        header.text = title
        Fonts.headline(header, this)
        val sub = findViewById<TextView>(R.id.screenSub)
        Fonts.body(sub, this)
        list = findViewById(R.id.readerList)
        list.adapter = Adapter()

        collectionName = HadithRepository.collection(this, key)?.name.orEmpty()
        sub.text = getString(R.string.loading)

        Thread {
            val loaded = try {
                HadithRepository.hadiths(this, key, chapterId)
            } catch (e: Exception) {
                emptyList()
            }
            runOnUiThread {
                items = loaded
                sub.text = "$collectionName (" + Digits.of(getString(R.string.hadith_count, loaded.size)) + ")"
                (list.adapter as Adapter).notifyDataSetChanged()
            }
        }.start()

        list.setOnItemClickListener { _, _, position, _ ->
            val (number, text) = items[position]
            HadithSheet.show(this, palette, key, collectionName, chapterId, number, text)
        }
    }

    private inner class Adapter : BaseAdapter() {
        override fun getCount(): Int = items.size
        override fun getItem(position: Int): Any = items[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val density = resources.displayMetrics.density
            val (number, text) = items[position]
            val row = LinearLayout(this@HadithChapterActivity)
            row.orientation = LinearLayout.VERTICAL
            row.setPadding((20 * density).toInt(), (14 * density).toInt(), (20 * density).toInt(), (14 * density).toInt())

            val badge = TextView(this@HadithChapterActivity)
            badge.text = getString(R.string.hadith_number, number)
            badge.textSize = 11.5f
            badge.setTextColor(palette.gold)
            badge.typeface = Fonts.bold(this@HadithChapterActivity)
            row.addView(badge)

            val body = TextView(this@HadithChapterActivity)
            body.text = com.gprayer.app.core.BookText.clean(text)
            body.textSize = 17f
            body.setTextColor(palette.text)
            body.typeface = Fonts.script(this@HadithChapterActivity)
            body.setLineSpacing(0f, 1.38f)
            body.gravity = Gravity.START
            body.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (6 * density).toInt() }
            row.addView(body)
            return row
        }
    }
}
