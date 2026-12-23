package com.gprayer.app.ui

import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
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
        const val SEERAH = "seerah"
        const val QISAS = "qisas_anbiya"
        const val SAHABA = "sahaba"
        const val UMMAHAT = "ummahat"
        const val KIDS = "kids"
    }

    private lateinit var palette: Palette
    private lateinit var title: TextView
    private lateinit var body: TextView
    private lateinit var footer: TextView
    private lateinit var scroller: ScrollView
    private lateinit var prevButton: TextView
    private lateinit var nextButton: TextView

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
            SEERAH -> "content/book_seerah"
            QISAS -> "content/book_qisas_anbiya"
            SAHABA -> "content/book_sahaba"
            UMMAHAT -> "content/book_ummahat"
            KIDS -> "content/book_kids"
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
            id = R.id.book_body
            textSize = Prefs.bookTextScale
            setTextColor(palette.text)
            typeface = Fonts.script(this@BookActivity)
            // SPEC: the printed page is justified; a book that ragged-rights every line reads
            // like a web page, not like a book.
            justificationMode = android.text.Layout.JUSTIFICATION_MODE_INTER_WORD
            setLineSpacing(dp(8f).toFloat(), 1.5f)
            setPadding(dp(22f), dp(10f), dp(22f), dp(28f))
        }
        scroller.addView(body)
        root.addView(scroller)

        // SPEC: the user asked for two page-turn buttons, one on each side. In an RTL page the
        // right one goes back and the left one goes on, which is the way the book is read.
        val pager = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10f), dp(6f), dp(10f), dp(10f))
        }
        prevButton = turnButton("\u203A", getString(R.string.book_prev)) {
            if (page > 1) show(page - 1)
        }.apply { id = R.id.book_prev_btn }
        footer = TextView(this).apply {
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(palette.muted)
            Fonts.body(this, this@BookActivity)
            isClickable = true
        }.apply { id = R.id.book_footer }
        nextButton = turnButton("\u2039", getString(R.string.book_next)) {
            if (page < pages.size) show(page + 1)
        }.apply { id = R.id.book_next_btn }
        // The row is pinned left-to-right so the arrows never depend on the interface language:
        // «السابق» stands at the right and points right, «التالي» at the left and points left.
        pager.layoutDirection = View.LAYOUT_DIRECTION_LTR
        pager.addView(nextButton)
        pager.addView(footer, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        pager.addView(prevButton)
        root.addView(pager)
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
            // a word, not a glyph: the box has to fit «فهرس» on one line at any font scale
            val side = dp(48f)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                side
            )
            minWidth = side
            setPadding(dp(8f), 0, dp(8f), 0)
            maxLines = 1
            isClickable = true
            Fonts.body(this, this@BookActivity, true)
            setOnClickListener { action() }
        }

    /** A page-turn button: round, gold on the card, big enough for a thumb. */
    private fun turnButton(glyph: String, label: String, action: () -> Unit): TextView =
        TextView(this).apply {
            text = glyph
            textSize = 26f
            textDirection = View.TEXT_DIRECTION_LTR
            setTextColor(palette.gold)
            gravity = Gravity.CENTER
            contentDescription = label
            background = androidx.core.content.ContextCompat.getDrawable(this@BookActivity, R.drawable.chip_bg)
            val side = dp(52f)
            layoutParams = LinearLayout.LayoutParams(side, side).apply {
                marginStart = dp(4f)
                marginEnd = dp(4f)
            }
            isClickable = true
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
        body.text = if (text.isBlank()) getString(R.string.book_page_empty) else formatted(text)
        scroller.scrollTo(0, 0)
        // the two buttons show where the book ends instead of doing nothing when pressed
        prevButton.isEnabled = page > 1
        prevButton.alpha = if (page > 1) 1f else 0.35f
        nextButton.isEnabled = page < pages.size
        nextButton.alpha = if (page < pages.size) 1f else 0.35f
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
     * SPEC: the user asked for the page itself to look typeset, not like raw text poured in.
     *
     * The book's own marks carry the shape: a bracketed title or a «فصل» / «باب» line is a
     * heading in gold, the hadith's takhrij «((رواه البخاري))» steps back in a smaller muted
     * size, every paragraph gets a gap, and the page is set justified with a comfortable
     * leading. Nothing is added to the book's words - only their weight and their air.
     */
    private fun formatted(raw: String): CharSequence {
        val lines = raw.replace("\r", "").split("\n").map { it.trim() }.filter { it.isNotEmpty() }
        val sb = SpannableStringBuilder()
        if (lines.size <= 1) {
            sb.append(raw.trim())
        } else {
            lines.forEachIndexed { i, line ->
                if (i > 0) sb.append("\n\n")
                sb.append(line)
            }
        }
        val plain = sb.toString()

        fun mark(regex: Regex, colour: Int, size: Float, bold: Boolean) {
            for (m in regex.findAll(plain)) {
                val a = m.range.first
                val b = m.range.last + 1
                sb.setSpan(ForegroundColorSpan(colour), a, b, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(RelativeSizeSpan(size), a, b, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                if (bold) sb.setSpan(StyleSpan(android.graphics.Typeface.BOLD), a, b, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }

        // the hadith's attribution steps back
        mark(Regex("""\(\(.{0,300}?\)\)"""), palette.muted, 0.86f, false)
        // bracketed titles: [مقدمة المحقق], [كتاب الإيمان]
        mark(Regex("""\[[^\]]{2,80}\]"""), palette.gold, 1.12f, true)
        // a chapter line standing on its own
        mark(Regex("""(?m)^\s*(فَصْلٌ|فصل|بَابٌ|باب|الباب|كتاب|الكتاب|تنبيه|فائدة)[^\n]{0,70}$"""), palette.gold, 1.16f, true)
        // a verse or a hadith quoted between quotes
        mark(Regex(""""[^"]{2,400}"|«[^»]{2,400}»"""), palette.text, 1.0f, true)
        return sb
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
