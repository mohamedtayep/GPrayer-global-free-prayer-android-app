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

    /** The book's index as a tree: books, chapters and sections, each with where it starts. */
    private var roots: List<com.gprayer.app.core.BookIndex.Node> = emptyList()
    private var bookKey = TIBB
    private var collapsed = LinkedHashSet<String>()
    private var page = 1
    private var bookTitle = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        bookKey = intent.getStringExtra(EXTRA_BOOK) ?: TIBB
        // the corrected reading order moves the reader's own place with the text it belongs to
        com.gprayer.app.core.BookMigration.apply(this)
        load(bookKey)
        collapsed = Prefs.bookCollapsed(bookKey).toMutableSet() as LinkedHashSet<String>
        buildUi()
        // SPEC: a book opens where the reader left it, not at its first page every time.
        show(Prefs.bookPage(bookKey))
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
            // Where each page starts in the book's own text, so an index row's character offset
            // lands on the page that really carries it.
            val offsets = ArrayList<Int>(list.size)
            var at = 0
            for (pageText in list) {
                offsets.add(at)
                at += pageText.length
            }
            roots = com.gprayer.app.core.BookIndex.parse(text, offsets)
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
        if (roots.isNotEmpty()) {
            // SPEC: the bar says what its buttons do. A headphone drew the index, a star drew the
            // type size - so the reader could not tell which button was which.
            bar.addView(textButton("فهرس", getString(R.string.book_index)) { showIndex() })
        }
        title = TextView(this).apply {
            text = bookTitle
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(palette.text)
            Fonts.headline(this, this@BookActivity)
        }
        bar.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(textButton("أ−", getString(R.string.book_smaller)) { stepSize(-1) })
        bar.addView(textButton("أ+", getString(R.string.book_larger)) { stepSize(1) })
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

    /** A button that carries its own word, so nothing has to be guessed from a picture. */
    private fun textButton(text: String, label: String, action: () -> Unit): View =
        TextView(this).apply {
            this.text = text
            textSize = 17f
            setTextColor(palette.gold)
            gravity = Gravity.CENTER
            contentDescription = label
            val side = dp(48f)
            layoutParams = LinearLayout.LayoutParams(side, side)
            isClickable = true
            Fonts.body(this, this@BookActivity, true)
            setOnClickListener { action() }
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
        Prefs.setBookPage(bookKey, page)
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

    /**
     * SPEC: the index is a tree the reader opens and closes. A closed row shows nothing under it,
     * an open one shows its chapters, the row the reader is standing in is marked, and a tap on a
     * row takes them to the position it starts at.
     */
    private fun showIndex() {
        if (roots.isEmpty()) return
        val dialog = android.app.AlertDialog.Builder(this).create()
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { addView(column) }

        fun rebuild() {
            column.removeAllViews()
            val current = com.gprayer.app.core.BookIndex.currentAt(roots, page)
            for (row in com.gprayer.app.core.BookIndex.rows(roots, collapsed)) {
                val here = current != null && current.id == row.node.id
                val line = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(6f) + dp(14f) * row.depth, dp(4f), dp(10f), dp(4f))
                    setBackgroundColor(if (here) (palette.gold and 0x00FFFFFF) or (0x22 shl 24) else 0)
                }
                val marker = TextView(this).apply {
                    text = when {
                        row.hasChildren && row.open -> "▾"
                        row.hasChildren -> "▸"
                        else -> "•"
                    }
                    textSize = 15f
                    setTextColor(palette.gold)
                    setPadding(dp(6f), dp(10f), dp(8f), dp(10f))
                    isClickable = row.hasChildren
                    if (row.hasChildren) setOnClickListener {
                        if (row.open) collapsed.add(row.node.id) else collapsed.remove(row.node.id)
                        Prefs.setBookCollapsed(bookKey, collapsed)
                        rebuild()
                    }
                }
                val label = TextView(this).apply {
                    text = row.node.title
                    textSize = if (row.depth == 0) 16f else 14.5f
                    setTextColor(if (here) palette.gold else palette.text)
                    Fonts.body(this, this@BookActivity, row.depth == 0)
                    setPadding(dp(4f), dp(10f), dp(6f), dp(10f))
                    setOnClickListener {
                        show(row.node.page)
                        dialog.dismiss()
                    }
                }
                line.addView(marker, LinearLayout.LayoutParams(dp(28f), ViewGroup.LayoutParams.WRAP_CONTENT))
                line.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                column.addView(line)
            }
        }
        rebuild()
        dialog.setTitle(R.string.book_index)
        dialog.setView(scroll)
        dialog.show()
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()
}
