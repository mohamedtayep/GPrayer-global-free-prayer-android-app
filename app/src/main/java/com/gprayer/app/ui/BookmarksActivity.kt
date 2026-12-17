package com.gprayer.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.QuranPages
import com.gprayer.app.core.ReadingHistory

/** Every ayah the reader marked, newest first; tap to open, long press to remove. */
class BookmarksActivity : BaseActivity() {

    /** This screen draws its own arrow in the header. */
    override val showsBackArrow: Boolean = false

    private lateinit var palette: Palette
    private lateinit var body: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.bg)
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8f), dp(12f), dp(16f), dp(4f))
        }
        bar.addView(ImageButton(this).apply {
            setImageResource(R.drawable.ic_arrow_back)
            contentDescription = getString(R.string.back)
            setBackgroundResource(0)
            setColorFilter(palette.text)
            setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
            setOnClickListener { finish() }
        })
        val title = TextView(this).apply {
            text = getString(R.string.bookmarks_title)
            setTextColor(palette.gold)
            textSize = 21f
            setPadding(dp(6f), 0, 0, 0)
        }
        Fonts.headline(title, this)
        bar.addView(title)
        root.addView(bar)

        val scroll = ScrollView(this)
        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(8f), dp(16f), dp(28f))
        }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        render()
    }

    private fun render() {
        body.removeAllViews()
        addContinueCard()
        val marks = ReadingHistory.marks(this)
        if (marks.isEmpty()) {
            body.addView(TextView(this).apply {
                text = getString(R.string.bookmarks_empty)
                setTextColor(palette.muted)
                textSize = 14f
                setPadding(dp(4f), dp(24f), dp(4f), 0)
            }.also { Fonts.body(it, this) })
            return
        }
        for (mark in marks) {
            val surahName = QuranMeta.names[mark.surah.coerceIn(1, 114) - 1]
            val page = if (mark.page > 0) mark.page else QuranPages.pageOf(this, mark.surah, mark.ayah)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
                setBackgroundResource(R.drawable.chip_bg)
            }
            val name = TextView(this).apply {
                text = surahName + " · " + getString(R.string.ayah_word) + " " + Digits.of(mark.ayah)
                setTextColor(palette.gold)
                textSize = 16f
            }
            Fonts.headline(name, this)
            row.addView(name)
            val sub = TextView(this).apply {
                text = getString(R.string.reader_page_word) + " " + Digits.of(page)
                setTextColor(palette.muted)
                textSize = 12f
                setPadding(0, dp(4f), 0, 0)
            }
            Fonts.body(sub, this)
            row.addView(sub)
            row.setOnClickListener {
                startActivity(
                    Intent(this, QuranReaderActivity::class.java)
                        .putExtra(QuranReaderActivity.EXTRA_SURAH, mark.surah)
                        .putExtra(QuranReaderActivity.EXTRA_AYAH, mark.ayah)
                        .putExtra(QuranReaderActivity.EXTRA_PAGE, page)
                )
            }
            row.setOnLongClickListener {
                ReadingHistory.removeMark(this, mark.surah, mark.ayah)
                render()
                true
            }
            body.addView(row, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8f) })
        }
    }

    /** The place the reader left off, at the top so it is the first thing in sight. */
    private fun addContinueCard() {
        val page = Prefs.continuePage
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(14f), dp(16f), dp(14f))
            setBackgroundResource(R.drawable.card_bg)
        }
        val head = TextView(this).apply {
            text = getString(R.string.continue_section)
            setTextColor(palette.gold)
            textSize = 13f
        }
        head.typeface = Fonts.bold(this)
        card.addView(head)

        if (page <= 0) {
            card.addView(TextView(this).apply {
                text = getString(R.string.continue_none)
                setTextColor(palette.muted)
                textSize = 13f
                setPadding(0, dp(6f), 0, 0)
            }.also { Fonts.body(it, this) })
            body.addView(card, margin())
            return
        }

        val surah = Prefs.continueSurah.coerceIn(1, QuranMeta.SURAH_COUNT)
        val name = QuranMeta.names[surah - 1]
        val where = TextView(this).apply {
            text = getString(R.string.continue_where, name, Digits.of(page.coerceIn(1, QuranPages.PAGE_COUNT)))
            setTextColor(palette.text)
            textSize = 16f
            setPadding(0, dp(8f), 0, 0)
        }
        Fonts.headline(where, this)
        card.addView(where)

        val whenText = if (Prefs.continueTime > 0L) Prefs.continueTime
        else ReadingHistory.log(this).firstOrNull()?.time ?: 0L
        if (whenText > 0) {
            card.addView(TextView(this).apply {
                text = getString(
                    R.string.continue_when,
                    java.text.SimpleDateFormat("d MMM yyyy · HH:mm", java.util.Locale.getDefault())
                        .format(java.util.Date(whenText))
                )
                setTextColor(palette.muted)
                textSize = 12f
                setPadding(0, dp(4f), 0, 0)
            }.also { Fonts.body(it, this) })
        }

        val go = TextView(this).apply {
            text = getString(R.string.continue_open)
            setTextColor(palette.gold)
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(dp(18f), dp(10f), dp(18f), dp(10f))
            setBackgroundResource(R.drawable.chip_bg)
            setOnClickListener {
                startActivity(
                    Intent(this@BookmarksActivity, QuranReaderActivity::class.java)
                        .putExtra(QuranReaderActivity.EXTRA_PAGE, page)
                )
            }
        }
        go.typeface = Fonts.bold(this)
        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12f) }
        card.addView(go, params)

        body.addView(card, margin())
    }

    private fun margin(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(14f) }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()
}
