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

    // بند ٧ (3.0.0): الشاشة دي مش بترسم سهم بنفسها، وكانت من غير أي طريق رجوع على تليفون
    // مافيهوش زرار رجوع. السهم الموحّد بييجي من BaseActivity.
    override val showsBackArrow: Boolean = true

    companion object {
        const val EXTRA_BOOK = "book"

        /** صفحة تفتح عليها الشاشة — للاختبار على جهاز حقيقي (Test Lab) وللروابط من برة. */
        const val EXTRA_PAGE = "page"
        const val TIBB = "tibb"
        const val RIYAD = "riyad"
        const val NAWAWI = "nawawi"
        const val SEERAH = "seerah"
        const val QISAS = "qisas_anbiya"
        const val SAHABA = "sahaba"
        const val UMMAHAT = "ummahat"
        const val KIDS = "kids"
        const val TA3LIM = "ta3lim"
        const val SHAMAIL = "shamail"
        const val ADAB = "adab"
        const val MALIK = "malik"
        const val BULUGH = "bulugh"
        const val MISHKAT = "mishkat"
        const val DUAS = "duas"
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
    private var bookAuthor = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        bookKey = intent.getStringExtra(EXTRA_BOOK) ?: TIBB
        // the corrected reading order moves the reader's own place with the text it belongs to
        com.gprayer.app.core.BookMigration.apply(this)
        collapsed = Prefs.bookCollapsed(bookKey).toMutableSet() as LinkedHashSet<String>
        // الكتاب بيتقرا ويتفكّ في الخلفية: السيرة ٤٫٢ ميجا JSON، وفكّها على المين ثريد
        // كان بيوقّف الشاشة لحد ما تخلص — وده اللي كان بيتحس كـ«لاج في الفهرس».
        val ready = com.gprayer.app.core.BookStore.cached(bookKey)
        if (ready != null) {
            apply(ready)
            openReader()
        } else {
            showLoading()
            com.gprayer.app.core.BookStore.load(this, bookKey) { book ->
                if (isFinishing || isDestroyed) return@load
                // عيب (٢ يناير): لو الكتاب مفتحش (ملف ناقص/تالف)، الشاشة كانت بتفضل
                // فاضية من غير أي كلمة. بقى فيه سطر خطأ وزرار «حاول تاني».
                if (book == null || book.pages.isEmpty()) {
                    showLoadError()
                    return@load
                }
                apply(book)
                openReader()
            }
        }
    }

    private fun apply(book: com.gprayer.app.core.BookStore.Book) {
        bookTitle = book.title
        bookAuthor = book.author
        pages = book.pages
        roots = book.roots
    }

    private fun openReader() {
        buildUi()
        // SPEC: a book opens where the reader left it, not at its first page every time.
        // لو الطالب حدد صفحة (اختبار/رابط)، هي اللي تفتح.
        val wanted = intent.getIntExtra(EXTRA_PAGE, 0)
        show(if (wanted in 1..pages.size) wanted else Prefs.bookPage(bookKey))
    }

    /** شاشة الانتظار: الكتاب بيتفكّ في الخلفية، والقراءة تبدأ أول ما يخلص. */
    private fun showLoading() {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(palette.bg)
        }
        column.addView(
            android.widget.ProgressBar(this),
            LinearLayout.LayoutParams(dp(36f), dp(36f))
        )
        column.addView(
            TextView(this).apply {
                text = getString(R.string.book_loading)
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(palette.muted)
                Fonts.body(this, this@BookActivity)
                setPadding(0, dp(14f), 0, 0)
            }
        )
        setContentView(column)
    }

    /** فشل فك الكتاب: سبب واضح وزرار إعادة، بدل صفحة فاضية. */
    private fun showLoadError() {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(palette.bg)
            setPadding(dp(24f), dp(24f), dp(24f), dp(24f))
        }
        column.addView(
            TextView(this).apply {
                text = getString(R.string.book_load_failed)
                textSize = 15f
                gravity = Gravity.CENTER
                setTextColor(palette.text)
                Fonts.body(this, this@BookActivity)
            }
        )
        column.addView(
            textButton(getString(R.string.book_load_retry), "") {
                recreate()
            },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.CENTER; topMargin = dp(14f) }
        )
        setContentView(column)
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
            bar.addView(textButton(getString(R.string.book_index), getString(R.string.book_index)) { showIndex() })
        }
        // بند ٧ (مراجعة 3.0.66): العنوان وتحته المؤلف — الكتاب اللي من غير مؤلف بيبان زي ما هو.
        val heading = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        title = TextView(this).apply {
            text = bookTitle
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(palette.text)
            Fonts.headline(this, this@BookActivity)
        }
        heading.addView(title)
        if (bookAuthor.isNotBlank()) {
            val by = TextView(this).apply {
                text = bookAuthor
                textSize = 11f
                gravity = Gravity.CENTER
                setTextColor(palette.muted)
                Fonts.body(this, this@BookActivity)
            }
            heading.addView(by)
        }
        bar.addView(heading, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(textButton(getString(R.string.font_minus), getString(R.string.book_smaller)) { stepSize(-1) })
        bar.addView(textButton(getString(R.string.font_plus), getString(R.string.book_larger)) { stepSize(1) })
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
            justificationMode = android.graphics.text.LineBreaker.JUSTIFICATION_MODE_INTER_WORD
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
            // بند ي (٣١ ديسمبر): «صفحة ٥ من ٣٢» كانت بتظهر بترتيب مقلوب جوه صف محبوس
            // على LTR (عشان الأسهم). الاتجاه هنا صريح على حسب لغة الواجهة.
            val locale = com.gprayer.app.core.LocaleHelper.locale(this@BookActivity)
            textDirection = if (android.text.TextUtils.getLayoutDirectionFromLocale(locale) == View.LAYOUT_DIRECTION_RTL)
                View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
            textAlignment = View.TEXT_ALIGNMENT_CENTER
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
        // التنظيف في مكان واحد (BookText): <br> الحرفي، مراجع [رقم:N]، والأقواس المقلوبة.
        val clean = com.gprayer.app.core.BookText.clean(raw)
        val lines = clean.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
        val sb = SpannableStringBuilder()
        if (lines.size <= 1) {
            sb.append(clean.trim())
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

        // ﴿ ﴾: خط الكتب مالوش الجليفين دول، فكانوا بيطلعوا مربعات فاضية في وش القارئ
        // (Test Lab، ٢ يناير). بنرسمهم بخط المصحف اللي بيرسمهم زي المطبوع — عرض بس،
        // والنص زي ما هو.
        for (i in plain.indices) {
            if (plain[i] != '\uFD3E' && plain[i] != '\uFD3F') continue
            val face = if (android.os.Build.VERSION.SDK_INT >= 28) {
                android.text.style.TypefaceSpan(Fonts.ayahMark(this))
            } else {
                android.text.style.TypefaceSpan("serif")
            }
            sb.setSpan(face, i, i + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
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
    /**
     * الفهرس كقائمة قابلة لإعادة الاستخدام، مش صفوف بتتبني كلها مرة واحدة.
     *
     * فهرس السيرة ٢١٦٣ صف، وبناء صفّين TextView + حاوية لكل صف كان بيعمل ~٦٥٠٠ View
     * في لفة واحدة على المين ثريد — وده اللاج نفسه. ListView بيرسم اللي على الشاشة بس.
     */
    private fun showIndex() {
        if (roots.isEmpty()) return
        val dialog = android.app.AlertDialog.Builder(this).create()
        val current = com.gprayer.app.core.BookIndex.currentAt(roots, page)
        var visible = com.gprayer.app.core.BookIndex.rows(roots, collapsed)

        val list = android.widget.ListView(this).apply {
            divider = null
            setBackgroundColor(palette.bg)
        }
        val adapter = object : android.widget.BaseAdapter() {
            override fun getCount(): Int = visible.size
            override fun getItem(position: Int): Any = visible[position]
            override fun getItemId(position: Int): Long = position.toLong()

            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val row = visible[position]
                val line = convertView as? LinearLayout ?: LinearLayout(this@BookActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(
                        TextView(this@BookActivity).apply {
                            textSize = 15f
                            setTextColor(palette.gold)
                            setPadding(dp(6f), dp(10f), dp(8f), dp(10f))
                        },
                        LinearLayout.LayoutParams(dp(28f), ViewGroup.LayoutParams.WRAP_CONTENT)
                    )
                    addView(
                        TextView(this@BookActivity).apply {
                            setPadding(dp(4f), dp(10f), dp(6f), dp(10f))
                        },
                        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    )
                }
                val here = current != null && current.id == row.node.id
                line.setPadding(dp(6f) + dp(14f) * row.depth, dp(4f), dp(10f), dp(4f))
                line.setBackgroundColor(if (here) (palette.gold and 0x00FFFFFF) or (0x22 shl 24) else 0)

                val marker = line.getChildAt(0) as TextView
                marker.text = when {
                    row.hasChildren && row.open -> "▾"
                    row.hasChildren -> "▸"
                    else -> "•"
                }
                marker.isClickable = row.hasChildren
                marker.setOnClickListener(
                    if (!row.hasChildren) null else {
                        View.OnClickListener {
                            if (row.open) collapsed.add(row.node.id) else collapsed.remove(row.node.id)
                            Prefs.setBookCollapsed(bookKey, collapsed)
                            visible = com.gprayer.app.core.BookIndex.rows(roots, collapsed)
                            notifyDataSetChanged()
                        }
                    }
                )

                val label = line.getChildAt(1) as TextView
                label.text = row.node.title
                label.textSize = if (row.depth == 0) 16f else 14.5f
                label.setTextColor(if (here) palette.gold else palette.text)
                Fonts.body(label, this@BookActivity, row.depth == 0)
                label.setOnClickListener {
                    show(row.node.page)
                    dialog.dismiss()
                }
                return line
            }
        }
        list.adapter = adapter
        val here = visible.indexOfFirst { current != null && it.node.id == current.id }
        dialog.setTitle(R.string.book_index)
        dialog.setView(list)
        dialog.show()
        // بعد ما الـListView يبقى متعمّل: setSelection قبله كان بيسيب الفهرس على الأول
        if (here > 0) list.setSelection(here)
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()
}
