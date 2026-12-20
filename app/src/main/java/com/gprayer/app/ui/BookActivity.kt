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
    }

    private lateinit var palette: Palette
    private lateinit var title: TextView
    private lateinit var body: TextView
    private lateinit var footer: TextView
    private lateinit var scroller: ScrollView

    private var pages: List<String> = emptyList()
    private var chapters: List<Triple<String, Int, Int>> = emptyList()
    private var loadError = false
    private var page = 1
    private var bookTitle = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        val key = intent.getStringExtra(EXTRA_BOOK) ?: TIBB
        openBook(key)
    }

    /**
     * SPEC: the book is a 300KB compressed asset - it is unpacked and parsed off the main thread,
     * and a book that cannot be read says so with a retry instead of showing a blank page.
     */
    private fun openBook(key: String) {
        showNotice(getString(R.string.book_loading))
        Thread {
            load(key)
            runOnUiThread {
                if (loadError) {
                    showNotice(getString(R.string.book_missing), retry = true, key = key)
                } else {
                    buildUi()
                    show(1)
                }
            }
        }.apply { name = "book-load"; isDaemon = true }.start()
    }

    private fun showNotice(message: String, retry: Boolean = false, key: String = TIBB) {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24f), dp(48f), dp(24f), dp(24f))
            setBackgroundColor(palette.bg)
        }
        root.addView(TextView(this).apply {
            text = message
            textSize = 16f
            setTextColor(palette.muted)
            gravity = Gravity.CENTER
            Fonts.body(this, this@BookActivity)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
            gravity = Gravity.CENTER
        })
        if (retry) {
            root.addView(TextView(this).apply {
                text = getString(R.string.book_retry)
                textSize = 16f
                setTextColor(palette.gold)
                gravity = Gravity.CENTER
                setPadding(0, dp(16f), 0, dp(16f))
                Fonts.body(this, this@BookActivity, isBold = true)
                setOnClickListener { openBook(key) }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        setContentView(root)
    }

    private fun load(key: String) {
        val asset = when (key) {
            else -> "content/book_tibb_nabawi.json.gz"
        }
        try {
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
            // A missing asset is reported to the screen, not hidden behind an empty page.
            loadError = true
        }
    }

    /**
     * AAPT unpacks a .gz asset at build time and stores it without the suffix, so the file in
     * the APK is «book_tibb_nabawi.json» while the source is «book_tibb_nabawi.json.gz».
     * Asking for the source name alone left the book empty and the screen said «غير متاح».
     * The name is tried as written, then without .gz, then with it.
     */
    private fun openAsset(name: String): ByteArray {
        val candidates = listOf(name, name.removeSuffix(".gz"), name + ".gz").distinct()
        for (candidate in candidates) {
            try {
                return assets.open(candidate).use { it.readBytes() }
            } catch (e: Exception) {
                // Try the next spelling.
            }
        }
        throw java.io.FileNotFoundException(name)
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
        bar.addView(iconButton(R.drawable.ic_reader_listen, getString(R.string.book_index)) { showIndex() })
        title = TextView(this).apply {
            text = bookTitle
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(palette.text)
            typeface = Fonts.bold(this@BookActivity)
        }
        bar.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(iconButton(R.drawable.ic_reader_marks, getString(R.string.book_smaller)) { stepSize(-1) })
        bar.addView(iconButton(R.drawable.ic_reader_tajweed, getString(R.string.book_larger)) { stepSize(1) })
        root.addView(bar)

        scroller = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            // The page is printed text, not a list: no grey bar down its edge.
            isVerticalScrollBarEnabled = false
        }
        body = TextView(this).apply {
            textSize = Prefs.bookTextScale
            setTextColor(palette.text)
            typeface = Fonts.regular(this@BookActivity)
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
        body.text = pages[page - 1]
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
