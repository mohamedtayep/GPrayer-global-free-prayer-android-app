package com.gprayer.app.ui

import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import org.json.JSONObject
import java.io.InputStream
import javax.xml.parsers.DocumentBuilderFactory
import java.io.ByteArrayInputStream

/**
 * A book from the library: page by page, with its own chapter index and a text size the reader
 * sets. The book's own words stay Arabic; the screen's words follow the app's language.
 */
class BookActivity : BaseActivity() {

    companion object {
        const val EXTRA_BOOK = "book"
        const val TIBB = "tibb"
        const val RIYAD = "riyad"
        const val NAWAWI = "nawawi"
    }

    private lateinit var palette: Palette
    private lateinit var title: TextView
    private lateinit var body: TextView
    private lateinit var footer: TextView
    private lateinit var scroller: ScrollView

    private var pages: List<String> = emptyList()
    private var chapters: List<Triple<String, Int, Int>> = emptyList()
    private var page = 1
    private var bookTitle = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        val key = intent.getStringExtra(EXTRA_BOOK) ?: TIBB
        load(key)
        buildUi()
        show(1)
    }

    private fun load(key: String) {
        val asset = when (key) {
            RIYAD -> "content/book_riyad_salihin"
            NAWAWI -> "content/book_nawawi40"
            else -> "content/book_tibb_nabawi"
        }
        try {
            // The build unpacks a `.gz` asset while it packages the APK, so the name inside the
            // app has no `.gz` - asking for the compressed name found nothing and every book
            // opened on "الكتاب غير متاح". Both names are tried, and the bytes are only
            // decompressed when they really are gzip.
            val raw = openAsset(asset)
            val text = org.json.JSONTokener(
                String(decompress(raw), Charsets.UTF_8)
            ).nextValue() as JSONObject
            bookTitle = text.optString("title")
            val pageArray = text.optJSONArray("pages")
            val list = ArrayList<String>()
            if (pageArray != null) for (i in 0 until pageArray.length()) list.add(pageArray.optString(i))
            pages = list
            val chapterArray = text.optJSONArray("chapters")
            val chapterList = ArrayList<Triple<String, Int, Int>>()
            if (chapterArray != null) for (i in 0 until chapterArray.length()) {
                val c = chapterArray.optJSONObject(i) ?: continue
                chapterList.add(Triple(c.optString("title"), c.optInt("level", 1), c.optInt("page", 1)))
            }
            chapters = chapterList
        } catch (e: Exception) {
            // A missing asset leaves an empty book rather than a crash.
        }
    }

    /** The book's bytes, under the name the APK actually carries. */
    private fun openAsset(base: String): ByteArray {
        for (name in listOf("$base.json", "$base.json.gz")) {
            try {
                return assets.open(name).use { it.readBytes() }
            } catch (e: Exception) {
                // Try the other name.
            }
        }
        throw java.io.FileNotFoundException(base)
    }

    /** The book ships gzipped; the platform decoder reads it without a dependency. */
    private fun decompress(bytes: ByteArray): ByteArray = try {
        java.util.zip.GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() }
    } catch (e: Exception) {
        bytes
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.bg)
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12f), dp(10f), dp(12f), dp(8f))
        }
        // A book whose text carries no chapter boundaries opens without an index button,
        // rather than with a button that opens an empty list.
        if (chapters.isNotEmpty()) {
            bar.addView(iconButton(R.drawable.ic_reader_listen, getString(R.string.book_index)) { showIndex() })
        }
        title = TextView(this).apply {
            text = bookTitle
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(palette.text)
            Fonts.headline(this, this@BookActivity)
        }
        bar.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(iconButton(R.drawable.ic_reader_marks, getString(R.string.book_smaller)) { stepSize(-1) })
        bar.addView(iconButton(R.drawable.ic_reader_tajweed, getString(R.string.book_larger)) { stepSize(1) })
        root.addView(bar)

        scroller = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        body = TextView(this).apply {
            textSize = Prefs.bookTextScale
            setTextColor(palette.text)
            typeface = Fonts.script(this@BookActivity)
            setLineSpacing(dp(6f).toFloat(), 1.35f)
            setPadding(dp(20f), dp(8f), dp(20f), dp(24f))
        }
        scroller.addView(body)
        root.addView(scroller)

        footer = TextView(this).apply {
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(palette.muted)
            setPadding(dp(8f), dp(8f), dp(8f), dp(12f))
            Fonts.body(this, this@BookActivity)
            isClickable = true
        }
        root.addView(footer)
        setContentView(root)
    }

    private fun iconButton(iconRes: Int, label: String, action: () -> Unit): View =
        android.widget.ImageButton(this).apply {
            setImageResource(iconRes)
            setColorFilter(palette.gold)
            contentDescription = label
            background = null
            val side = dp(48f)
            layoutParams = LinearLayout.LayoutParams(side, side)
            setOnClickListener { action() }
        }

    private fun stepSize(delta: Int) {
        Prefs.bookTextScale = (Prefs.bookTextScale + delta * 1.5f).coerceIn(14f, 30f)
        body.textSize = Prefs.bookTextScale
    }

    private fun show(number: Int) {
        if (pages.isEmpty()) {
            body.text = getString(R.string.book_missing)
            footer.text = ""
            return
        }
        page = number.coerceIn(1, pages.size)
        val text = pages[page - 1]
        // SPEC: a page with nothing on it says so - never a blank sheet the reader has to guess at.
        body.text = if (text.isBlank()) getString(R.string.book_page_empty) else text
        scroller.scrollTo(0, 0)
        footer.text = getString(
            R.string.book_page_of,
            Digits.of(page),
            Digits.of(pages.size)
        )
        footer.setOnClickListener {
            if (page < pages.size) show(page + 1) else show(1)
        }
    }

    private fun showIndex() {
        if (chapters.isEmpty()) return
        val labels = chapters.map { (name, level, _) ->
            (if (level > 1) "    " else "") + name
        }.toTypedArray()
        val dialog = android.app.AlertDialog.Builder(this)
            .setTitle(R.string.book_index)
            .setItems(labels) { _, which -> show(chapters[which].third) }
            .create()
        dialog.show()
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()
}
