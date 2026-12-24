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
import com.gprayer.app.core.AdhkarRepository
import com.gprayer.app.core.DhikrItem
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette

/** One chapter of Hisn al-Muslim: the words, how many times, and the source. */
class AdhkarChapterActivity : BaseActivity(), BottomNav.Tabbed {

    /** الشاشة بتعلن تابها بنفسها؛ البار بيقرأ منها مش بيحسبه */
    override val tab = BottomNav.LIBRARY


    companion object {
        const val EXTRA_ID = "id"
        const val EXTRA_TITLE = "title"
    }

    private lateinit var palette: Palette
    private var items: List<DhikrItem> = emptyList()

    /** How many times each remembrance has been said since the screen opened. */


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_reader_list)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        val id = intent.getIntExtra(EXTRA_ID, AdhkarRepository.MORNING_EVENING)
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
        // SPEC: the source is one line, always - a long attribution is cut with an ellipsis
        // instead of wrapping into a second line that leaves a stray word behind.
        sub.maxLines = 1
        sub.ellipsize = android.text.TextUtils.TruncateAt.END
        sub.text = getString(R.string.adhkar_source)

        chapterId = id
        // SPEC: the masbaha belongs to the morning and evening adhkar, not to a library card of
        // its own - it opens from the chapter the reader is already counting in.
        if (id == AdhkarRepository.MORNING_EVENING) {
            sub.isClickable = true
            sub.setOnClickListener {
                startActivity(android.content.Intent(this, com.gprayer.app.ui.TasbihActivity::class.java))
            }
            sub.text = getString(R.string.adhkar_source) + " · " + getString(R.string.tools_tasbih)
        }
        val chapter = AdhkarRepository.chapter(this, id)
        items = chapter?.items ?: emptyList()

        val list = findViewById<ListView>(R.id.readerList)
        list.adapter = Adapter()
        list.setOnItemClickListener { _, _, position, _ ->
            val item = items[position]
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText(title, item.text))
            Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
        }
    }

    private var chapterId = 0

    private inner class Adapter : BaseAdapter() {
        override fun getCount(): Int = items.size
        override fun getItem(position: Int): Any = items[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val density = resources.displayMetrics.density
            val item = items[position]


            // SPEC: design 05 — one flat block per remembrance: the words, then a chip with the
            // book's own entry number, and the counter when the dhikr is repeated.
            val row = LinearLayout(this@AdhkarChapterActivity)
            row.orientation = LinearLayout.VERTICAL
            row.setPadding((20 * density).toInt(), (16 * density).toInt(), (20 * density).toInt(), (16 * density).toInt())
            row.background = androidx.core.content.ContextCompat.getDrawable(
                this@AdhkarChapterActivity, R.drawable.row_bottom_border
            )

            val body = TextView(this@AdhkarChapterActivity)
            body.text = item.text
            body.textSize = 19f
            body.setTextColor(palette.text)
            body.typeface = Fonts.script(this@AdhkarChapterActivity)
            body.setLineSpacing(0f, 1.95f)
            body.gravity = Gravity.START
            row.addView(body)

            val foot = LinearLayout(this@AdhkarChapterActivity)
            foot.orientation = LinearLayout.HORIZONTAL
            foot.gravity = Gravity.CENTER_VERTICAL
            val footParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            footParams.topMargin = (6 * density).toInt()
            row.addView(foot, footParams)

            val reference = com.gprayer.app.core.AdhkarAttribution.hisnNumber(
                this@AdhkarChapterActivity, intent.getIntExtra(EXTRA_ID, AdhkarRepository.MORNING_EVENING), item.text
            )
            if (reference != null) {
                foot.addView(chip(getString(R.string.adhkar_reference, com.gprayer.app.core.Digits.of(reference))))
            }

            val repeat = TextView(this@AdhkarChapterActivity)
            repeat.text = counterLabel(item)
            repeat.textSize = 11f
            repeat.setTextColor(palette.muted)
            repeat.typeface = Fonts.regular(this@AdhkarChapterActivity)
            val repeatParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            repeatParams.marginStart = (8 * density).toInt()
            foot.addView(repeat, repeatParams)
            // SPEC: a small counter beside every remembrance — tap it once for each repetition.
            repeat.isClickable = true
            repeat.setOnClickListener {
                val done = com.gprayer.app.core.AdhkarCounts.get(this@AdhkarChapterActivity, chapterId, item.text) + 1
                val next = if (done > item.repeat) 0 else done
                com.gprayer.app.core.AdhkarCounts.set(this@AdhkarChapterActivity, chapterId, item.text, next)
                repeat.text = counterLabel(item)
                repeat.setTextColor(if (next >= item.repeat) palette.accent else palette.muted)
            }
            return row
        }

        private fun counterLabel(item: com.gprayer.app.core.DhikrItem): String {
            val done = com.gprayer.app.core.AdhkarCounts.get(this@AdhkarChapterActivity, chapterId, item.text)
            val total = item.repeat
            return if (total > 1) getString(R.string.adhkar_counter, com.gprayer.app.core.Digits.of(done), com.gprayer.app.core.Digits.of(total))
            else getString(R.string.adhkar_repeat_once)
        }

        /** The small outlined pill the design uses for a source. */
        private fun chip(text: String): TextView {
            val density = resources.displayMetrics.density
            val view = TextView(this@AdhkarChapterActivity)
            view.text = text
            view.textSize = 11f
            view.setTextColor(palette.muted)
            view.typeface = Fonts.regular(this@AdhkarChapterActivity)
            view.setPadding((8 * density).toInt(), (2 * density).toInt(), (8 * density).toInt(), (2 * density).toInt())
            val background = android.graphics.drawable.GradientDrawable()
            background.cornerRadius = 20f * density
            background.setColor(android.graphics.Color.TRANSPARENT)
            background.setStroke(density.toInt().coerceAtLeast(1), palette.divider)
            view.background = background
            return view
        }
    }
}
