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
class AdhkarChapterActivity : BaseActivity() {

    companion object {
        const val EXTRA_ID = "id"
        const val EXTRA_TITLE = "title"
    }

    private lateinit var palette: Palette
    private var items: List<DhikrItem> = emptyList()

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
        sub.text = getString(R.string.adhkar_source)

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

    private inner class Adapter : BaseAdapter() {
        override fun getCount(): Int = items.size
        override fun getItem(position: Int): Any = items[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val density = resources.displayMetrics.density
            val item = items[position]
            val row = LinearLayout(this@AdhkarChapterActivity)
            row.orientation = LinearLayout.VERTICAL
            row.setPadding((20 * density).toInt(), (14 * density).toInt(), (20 * density).toInt(), (14 * density).toInt())

            val body = TextView(this@AdhkarChapterActivity)
            body.text = item.text
            body.textSize = 17f
            body.setTextColor(palette.text)
            body.typeface = Fonts.script(this@AdhkarChapterActivity)
            body.setLineSpacing(0f, 1.5f)
            body.gravity = Gravity.START
            row.addView(body)

            val repeat = TextView(this@AdhkarChapterActivity)
            repeat.text = if (item.repeat > 1) getString(R.string.adhkar_repeat, item.repeat)
            else getString(R.string.adhkar_repeat_once)
            repeat.textSize = 11.5f
            repeat.setTextColor(palette.gold)
            repeat.typeface = Fonts.bold(this@AdhkarChapterActivity)
            repeat.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (6 * density).toInt() }
            row.addView(repeat)
            return row
        }
    }
}
