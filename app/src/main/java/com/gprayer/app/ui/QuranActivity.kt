package com.gprayer.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.Digits
import com.gprayer.app.core.QuranPages
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.QuranRepository

/** Surah and juz index for the reader. */
class QuranActivity : BaseActivity(), BottomNav.Tabbed {

    /** الشاشة بتعلن تابها بنفسها؛ البار بيقرأ منها مش بيحسبه */
    override val tab = BottomNav.QURAN


    private lateinit var palette: Palette
    private lateinit var list: ListView
    private lateinit var tabSurahs: TextView
    private lateinit var tabJuz: TextView
    private lateinit var tabPages: TextView
    private var mode = MODE_SURAHS

    private companion object {
        const val MODE_SURAHS = 0
        const val MODE_JUZ = 1
        const val MODE_PAGES = 2
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_quran)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        findViewById<com.gprayer.app.ui.views.BottomTabsView>(R.id.bottomTabs).show(BottomNav.QURAN)

        findViewById<ImageButton>(R.id.btnBack).apply {
            setColorFilter(palette.text)
            setOnClickListener { finish() }
        }
        // SPEC: the header says what the tab is - one word - and carries one door: the log.
        val screenTitle = findViewById<TextView>(R.id.screenTitle)
        Fonts.headline(screenTitle, this)
        screenTitle.text = getString(R.string.quran_title)
        list = findViewById(R.id.quranList)
        // الكارتان: المكتوب والمصوّر — كل واحدة بتفتح القارئ بتاعها من آخر موضع
        findViewById<View>(R.id.cardText).setOnClickListener {
            Prefs.mushafTextMode = true
            openPage(Prefs.continuePage.takeIf { it > 0 } ?: 1)
        }
        findViewById<View>(R.id.cardPages).setOnClickListener {
            Prefs.mushafTextMode = false
            openPage(Prefs.continuePage.takeIf { it > 0 } ?: 1)
        }
        // بند ل (٣١ ديسمبر): مدخل مسمّى — شيب «المكتوب» وشيب «المصور» في الهيدر، كل واحد
        // بيفتح القارئ بتاعه من آخر موضع. قبل كده كانت أيقونة واحدة بتقلب الوضع من غير
        // ما تقول هي بتقلب إيه.
        findViewById<TextView>(R.id.btnModeText).setOnClickListener {
            Prefs.mushafTextMode = true
            paintModeToggle()
            openPage(Prefs.continuePage.takeIf { it > 0 } ?: 1)
        }
        findViewById<TextView>(R.id.btnModePages).setOnClickListener {
            Prefs.mushafTextMode = false
            paintModeToggle()
            openPage(Prefs.continuePage.takeIf { it > 0 } ?: 1)
        }
        paintModeToggle()

        // SPEC: one search box, and it says what it searches.
        findViewById<TextView>(R.id.quranSearchBox).setOnClickListener {
            startActivity(Intent(this@QuranActivity, QuranSearchActivity::class.java))
        }
        tabSurahs = findViewById(R.id.tabSurahs)
        tabJuz = findViewById(R.id.tabJuz)
        tabPages = findViewById(R.id.tabPages)
        for (tab in arrayOf(tabSurahs, tabJuz, tabPages)) Fonts.body(tab, this, true)
        tabSurahs.setOnClickListener { mode = MODE_SURAHS; showMode() }
        tabJuz.setOnClickListener { mode = MODE_JUZ; showMode() }
        tabPages.setOnClickListener { mode = MODE_PAGES; showMode() }
        showMode()

        list.setOnItemClickListener { _, _, position, _ ->
            when (mode) {
                MODE_JUZ -> {
                    val (surah, ayah) = QuranRepository.juzStart(position + 1)
                    open(surah, ayah)
                }
                MODE_PAGES -> openPage(position + 1)
                else -> open(position + 1, 1)
            }
        }
        wireResume()

        // SPEC: the header's one door is the reading log, and it opens the log itself.
        findViewById<View>(R.id.btnLog).apply {
            if (this is ImageButton) setColorFilter(palette.gold)
            setOnClickListener {
                startActivity(Intent(this@QuranActivity, ReadingLogActivity::class.java))
            }
        }
    }

    /**
     * SPEC: the block the tab opens on. With a reading behind him it carries the surah, the
     * verse and the page, the share of the mushaf read so far, and one button that carries on;
     * with no reading yet it offers the Fatiha and nothing else is invented.
     */
    private fun wireResume() {
        val title = findViewById<TextView>(R.id.resumeTitle)
        val meta = findViewById<TextView>(R.id.resumeMeta)
        val progress = findViewById<android.widget.ProgressBar>(R.id.resumeProgress)
        val go = findViewById<TextView>(R.id.resumeGo)
        Fonts.body(title, this, true)
        Fonts.body(go, this, true)
        val page = Prefs.continuePage
        if (page in 1..QuranPages.PAGE_COUNT) {
            val surah = QuranPages.surahOfPage(this, page)
            val ayah = QuranPages.rangeOf(this, page)?.first?.second ?: 1
            title.text = getString(R.string.quran_resume)
            meta.text = getString(
                R.string.quran_resume_meta,
                QuranMeta.name(surah),
                Digits.of(ayah),
                Digits.of(page)
            )
            progress.visibility = View.VISIBLE
            progress.max = QuranPages.PAGE_COUNT
            progress.progress = page
            go.text = getString(R.string.quran_resume_go)
            go.setOnClickListener { openPage(page) }
        } else {
            // SPEC 2.0.5: لا يوجد قراءة سابقة؟ الكارت يختفي خالص — قايمة السور تبقى أول حاجة
            // على الشاشة بدل بلوك فاضي بياخد نص الشاشة.
            findViewById<View>(R.id.resumeBlock).visibility = View.GONE
            title.text = getString(R.string.quran_start_fatiha)
            meta.text = ""
            progress.visibility = View.GONE
            go.text = getString(R.string.quran_resume_go)
            go.setOnClickListener { openPage(1) }
        }
    }

    /** الشيب المختار بياخد اللون الذهبي، والتاني يفضل باهت — الوضع الحالي باين بنظرة. */
    private fun paintModeToggle() {
        findViewById<TextView>(R.id.btnModeText)?.setTextColor(
            if (Prefs.mushafTextMode) palette.gold else palette.muted
        )
        findViewById<TextView>(R.id.btnModePages)?.setTextColor(
            if (Prefs.mushafTextMode) palette.muted else palette.gold
        )
    }

    private fun showMode() {
        tabSurahs.setTextColor(if (mode == MODE_SURAHS) palette.gold else palette.muted)
        tabJuz.setTextColor(if (mode == MODE_JUZ) palette.gold else palette.muted)
        tabPages.setTextColor(if (mode == MODE_PAGES) palette.gold else palette.muted)
        list.adapter = when (mode) {
            MODE_JUZ -> JuzAdapter()
            MODE_PAGES -> PageAdapter()
            else -> SurahAdapter()
        }
    }

    // شاشتين بس: المصحف المصوّر والنصي. لا يوجد قارئ تالت.
    private fun openPage(page: Int) {
        if (Prefs.mushafTextMode) {
            // الصفحة المطلوبة نفسها، مش أول صفحة في سورتها — ده اللي كان بيرجّع لصفحة ١
            // وبيفتح ديالوج «تكمل من صفحة ١؟» وهو داخل على صفحة صريحة.
            startActivity(
                Intent(this, QuranReaderActivity::class.java)
                    .putExtra(MushafReaderActivity.EXTRA_PAGE, page)
            )
            return
        }
        startActivity(
            Intent(this, MushafReaderActivity::class.java)
                .putExtra(MushafReaderActivity.EXTRA_PAGE, page)
        )
    }

    private fun open(surah: Int, ayah: Int) {
        if (Prefs.mushafTextMode) {
            startActivity(
                Intent(this, QuranReaderActivity::class.java)
                    .putExtra(QuranReaderActivity.EXTRA_SURAH, surah)
                    .putExtra(QuranReaderActivity.EXTRA_AYAH, ayah)
            )
            return
        }
        startActivity(
            Intent(this, MushafReaderActivity::class.java)
                .putExtra(MushafReaderActivity.EXTRA_SURAH, surah)
                .putExtra(MushafReaderActivity.EXTRA_AYAH, ayah)
        )
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    /** SPEC: every row is a card of its own, with air between the cards. */
    private fun cardOf(row: View): View {
        val card = FrameLayout(this)
        card.setPadding(dp(14f), dp(4f), dp(14f), dp(4f))
        row.background = androidx.core.content.ContextCompat.getDrawable(this, R.drawable.card_bg)
        // SPEC: the row opens something, so it carries the small chevron at its end.
        val chevron = android.widget.ImageView(this)
        chevron.setImageResource(R.drawable.ic_chevron_left)
        chevron.setColorFilter(palette.gold)
        val chevronLp = LinearLayout.LayoutParams(dp(14f), dp(14f))
        chevronLp.marginStart = dp(8f)
        (row as? LinearLayout)?.addView(chevron, chevronLp)
        card.addView(
            row,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        return card
    }

    private inner class SurahAdapter : BaseAdapter() {
        override fun getCount(): Int = QuranMeta.SURAH_COUNT
        override fun getItem(position: Int): Any = position
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row = LinearLayout(this@QuranActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(18f), dp(12f), dp(18f), dp(12f))
            }
            val number = TextView(this@QuranActivity).apply {
                // «أرقام عربية زي باقي الشاشة»: كل الأرقام في التطبيق عربية-هندية
                // «أرقام عربية زي باقي الشاشة»: كل الأرقام في التطبيق عربية-هندية
                text = com.gprayer.app.core.Digits.of((position + 1).toString())
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(palette.gold)
                Fonts.body(this, this@QuranActivity, true)
            }
            row.addView(number, LinearLayout.LayoutParams(dp(34f), ViewGroup.LayoutParams.WRAP_CONTENT))

            val title = TextView(this@QuranActivity).apply {
                text = getString(R.string.surah_title, QuranMeta.name(position + 1))
                textSize = 18f
                setTextColor(palette.text)
                Fonts.headline(this, this@QuranActivity)
            }
            row.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            val meta = TextView(this@QuranActivity).apply {
                text = getString(if (QuranMeta.meccan[position]) R.string.meccan else R.string.medinan) + " · " +
                    getString(R.string.verses_count, QuranMeta.ayahCounts[position])
                textSize = 11.5f
                setTextColor(palette.muted)
                Fonts.body(this, this@QuranActivity)
            }
            row.addView(meta)
            return cardOf(row)
        }
    }

    /** SPEC: the third way into the same list - the pages, each with the surah it opens on. */
    private inner class PageAdapter : BaseAdapter() {
        override fun getCount(): Int = QuranPages.PAGE_COUNT
        override fun getItem(position: Int): Any = position
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val page = position + 1
            val row = LinearLayout(this@QuranActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(18f), dp(14f), dp(18f), dp(14f))
            }
            val title = TextView(this@QuranActivity).apply {
                text = getString(R.string.reader_page_word) + " " + Digits.of(page)
                textSize = 17f
                setTextColor(palette.text)
                Fonts.body(this, this@QuranActivity, true)
            }
            row.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val meta = TextView(this@QuranActivity).apply {
                text = QuranMeta.name(QuranPages.surahOfPage(this@QuranActivity, page))
                textSize = 12f
                setTextColor(palette.muted)
                Fonts.body(this, this@QuranActivity)
            }
            row.addView(meta)
            return cardOf(row)
        }
    }

    private inner class JuzAdapter : BaseAdapter() {
        override fun getCount(): Int = QuranMeta.JUZ_COUNT
        override fun getItem(position: Int): Any = position
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val (surah, ayah) = QuranRepository.juzStart(position + 1)
            val row = LinearLayout(this@QuranActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(18f), dp(14f), dp(18f), dp(14f))
            }
            val title = TextView(this@QuranActivity).apply {
                text = getString(R.string.juz_label, position + 1)
                textSize = 17f
                setTextColor(palette.text)
                Fonts.body(this, this@QuranActivity, true)
            }
            row.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val meta = TextView(this@QuranActivity).apply {
                text = QuranMeta.name(surah) + " · " + Digits.of(ayah)
                textSize = 12f
                setTextColor(palette.muted)
                Fonts.body(this, this@QuranActivity)
            }
            row.addView(meta)
            return cardOf(row)
        }
    }

}
