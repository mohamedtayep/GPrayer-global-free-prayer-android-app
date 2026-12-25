package com.gprayer.app.ui

import android.content.Intent
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.RecitationController
import com.gprayer.app.core.RecitationState
import com.gprayer.app.core.QuranDisplay
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.TranslationRepository

/**
 * «بلغتك» — the reader who does not read Arabic.
 *
 * SPEC (محمد): «لو واحد أجنبي مش عايز عربي، يدخل القارئ بلغته، وفيه زرار يقلبه للمصحف العربي مع
 * خدمة الترجمة». Verse by verse: the Uthmani line with the translation of the reader's own
 * language under it, and a way back to the printed pages.
 */
class MushafTextActivity : BaseActivity() {

    companion object {
        const val EXTRA_SURAH = "surah"
        /** الآية اللي القارئ واقف عليها في الوضع المصور — بنفتح عليها هنا. */
        const val EXTRA_AYAH = "ayah"
        /** الشاشة دي اتفتحت من المصور (زرار «النص» جوه المصور) — يبقى «المصحف» رجوع له. */
        const val EXTRA_FROM_PAGE = "from_page"

        /** نفس تاج وضع الصفحات، عشان اللوج يوضّح أي قارئ اشتغل. */
        const val AUDIO_TAG = "GPrayerAudio"
    }

    private lateinit var palette: Palette
    private lateinit var list: ListView
    /** لون الحبر على ورق الصفحة (داكن على الورق الفاتح، ولون النص في الوضع الليلي). */
    private var inkColor: Int = 0xFF2A2118.toInt()
    private lateinit var title: TextView
    private var surah = 1
    private var recitation: RecitationController? = null
    private var playingAyah = 0
    private var verses: List<String> = emptyList()
    private var balloon: AyahBalloon? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        setContentView(R.layout.activity_mushaf_text)
        wireSeekBar()

        list = findViewById(R.id.verseList)
        // SPEC (محمد): القارئ النصي بيرجّع إحساس الصفحة المطبوعة — ورق دافي وإطار ذهبي.
        list.setBackgroundResource(
            if (Prefs.theme == com.gprayer.app.core.AppTheme.WHITE) R.drawable.page_paper
            else R.drawable.page_paper_dark
        )
        inkColor = if (Prefs.theme == com.gprayer.app.core.AppTheme.WHITE) 0xFF2A2118.toInt() else palette.text
        // لمس القارئ بيوقف التمرير التلقائي فورًا — زي المصوّر
        list.setOnTouchListener { _, event ->
            if (event.actionMasked == android.view.MotionEvent.ACTION_DOWN) stopAutoScroll()
            false
        }
        title = findViewById(R.id.textTitle)
        surah = intent.getIntExtra(EXTRA_SURAH, Prefs.continueSurah).coerceIn(1, QuranMeta.SURAH_COUNT)
        // التبديل من المصور بيوصل الآية كمان، فالنص المكتوب يفتح على نفس المكان
        val wantedAyah = intent.getIntExtra(EXTRA_AYAH, 0)
        // جاي من المصور؟ يبقى «المصحف» رجوع له، مش فتح شاشة تانية فوقه
        val cameFromPage = intent.getBooleanExtra(EXTRA_FROM_PAGE, false)

        findViewById<View>(R.id.btnMushaf).setOnClickListener {
            // «المصحف» هنا تبديل مش شاشة زيادة: لو جينا من المصور نرجع له (هو تحتي)،
            // ولو جينا من الفهرس نفتح المصور ونقفل النصي — الاتنين ما يتراكموش.
            Prefs.continuePage = runCatching {
                com.gprayer.app.core.QuranPages.pageOf(this, surah, (playingAyah.takeIf { it > 0 } ?: 1))
            }.getOrDefault(Prefs.continuePage)
            if (!cameFromPage) {
                startActivity(
                    Intent(this, MushafReaderActivity::class.java)
                        .putExtra(MushafReaderActivity.EXTRA_PAGE, Prefs.continuePage.takeIf { it > 0 } ?: 1)
                )
            }
            finish()
        }
        // زرار التجويد: بيقلب تلوين الأحكام في النص المكتوب، وحالته محفوظة في Prefs.tajweed
        findViewById<View>(R.id.btnTajweed).apply {
            setOnClickListener {
                Prefs.tajweed = !Prefs.tajweed
                android.widget.Toast.makeText(
                    this@MushafTextActivity,
                    if (Prefs.tajweed) R.string.tajweed_on_toast else R.string.tajweed_off_toast,
                    android.widget.Toast.LENGTH_SHORT
                ).show()
                show()
            }
            // الحالة تبان من غير ما تفتح حاجة: ذهبي لما شغال، باهت لما مقفول
            paintTajweedButton()
        }
        wireDrawer()
        findViewById<View>(R.id.btnPrevSurah).setOnClickListener { go(surah - 1) }
        findViewById<View>(R.id.btnNextSurah).setOnClickListener { go(surah + 1) }

        TranslationRepository.followLanguage(this)
        wirePlayerBar()
        wireBalloon()
        if (wantedAyah > 0) playingAyah = wantedAyah
        show()
        // الشريط بيتفلّى من أول ما الشاشة تفتح، مش بعد أول ضغطة
        paintPlayer()
    }

    /**
     * SPEC (131): نفس بالونة القارئ (تفسير · ترجمة · معاني · سبب النزول · نسخ · مشاركة ·
     * سماع · علامة) لكن على الآية نفسها بدل صورة الصفحة. الضغط على آية يفتحها.
     */
    private fun wireBalloon() {
        val root = findViewById<android.view.ViewGroup>(android.R.id.content) as? android.widget.FrameLayout
        val b = AyahBalloon(
            this,
            palette,
            onMark = { s, a ->
                val verse = "$s:$a"
                val on = runCatching { com.gprayer.app.core.ReadingHistory.hasMark(this, s, a) }.getOrDefault(false)
                if (on) {
                    com.gprayer.app.core.ReadingHistory.removeMark(this, s, a)
                    android.widget.Toast.makeText(this, R.string.mushaf_mark_removed, android.widget.Toast.LENGTH_SHORT).show()
                } else {
                    com.gprayer.app.core.ReadingHistory.addMark(this, s, a)
                    android.widget.Toast.makeText(this, R.string.bookmark_added, android.widget.Toast.LENGTH_SHORT).show()
                }
                balloon?.setMarkActive(!on)
            },
            onListen = { s, a ->
                playingAyah = a
                controller().play(s, a, QuranMeta.ayahCounts[s - 1])
            }
        )
        balloon = b
        b.container.elevation = 16f * resources.displayMetrics.density
        root?.addView(
            b.container,
            android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = android.view.Gravity.BOTTOM
                bottomMargin = (64 * resources.displayMetrics.density).toInt()
                marginStart = (12 * resources.displayMetrics.density).toInt()
                marginEnd = (12 * resources.displayMetrics.density).toInt()
            }
        )
        list.setOnItemClickListener { _, _, position, _ ->
            val a = position + 1
            val on = runCatching { com.gprayer.app.core.ReadingHistory.hasMark(this, surah, a) }.getOrDefault(false)
            b.setMarkActive(on)
            b.show(surah, a)
        }
        list.setOnScrollListener(object : android.widget.AbsListView.OnScrollListener {
            override fun onScrollStateChanged(view: android.widget.AbsListView?, state: Int) {
                if (state == android.widget.AbsListView.OnScrollListener.SCROLL_STATE_TOUCH_SCROLL) b.dismiss()
            }
            override fun onScroll(view: android.widget.AbsListView?, first: Int, visible: Int, total: Int) {}
        })
    }

    private fun go(number: Int) {
        if (number < 1 || number > QuranMeta.SURAH_COUNT) return
        surah = number
        Prefs.continueSurah = surah
        show()
    }

    private fun show() {
        title.text = QuranMeta.name(surah)
        Fonts.body(title, this)
        verses = QuranDisplay.surah(this, surah)
        list.adapter = VerseAdapter(verses)
        // «كمّل» في شاشة القرآن بتقرا continuePage: الوضع المكتوب لازم يحفظه كمان،
        // وإلا الكارت بيفضل يقول «ابدأ من الفاتحة» بعد ما المستخدم قرأ البقرة
        Prefs.continuePage = runCatching {
            com.gprayer.app.core.QuranPages.pageOf(this, surah, 1)
        }.getOrDefault(Prefs.continuePage)
        Prefs.continueSurah = surah
        Prefs.continueTime = System.currentTimeMillis()
        // القارئ بيفتح على الآية اللي بيتقالت (أو اللي جاي من المصور)، مش على أول السورة
        list.setSelection(if (playingAyah > 0) (playingAyah - 1).coerceAtLeast(0) else 0)
        paintTajweedButton()
    }

    /** زرار التجويد: ذهبي لما التلوين شغال، باهت لما مقفول — وبيتحدّث بعد كل show(). */
    private fun paintTajweedButton() {
        val b = findViewById<View>(R.id.btnTajweed) as? android.widget.ImageButton ?: return
        b.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        b.setColorFilter(if (Prefs.tajweed) palette.gold else palette.muted)
        b.contentDescription = getString(
            if (Prefs.tajweed) R.string.tajweed_on_toast else R.string.tajweed_off_toast
        )
    }

    // ------------------------------------------------------------------ player

    /**
     * مشغّل الوضع المكتوب: نفس `RecitationController` اللي بيشغّل شاشة القرآن،
     * فالصوت والتوقيتات والتظليل من مصدر واحد. الزر بيشتغل، والسطر بيتحدّث من حالة المشغّل.
     */
    private fun wirePlayerBar() {
        findViewById<View>(R.id.textPlay).setOnClickListener {
            // نفس السطر التشخيصي بتاع وضع الصفحات: الضغطة وصلت ولا لأ
            android.util.Log.i(AUDIO_TAG, "play tapped (text reader) surah=" + surah + " ayah=" + playingAyah)
            val state = recitation?.state
            when {
                state == null || state.idle -> {
                    val from = if (playingAyah > 0) playingAyah else 1
                    controller().play(surah, from, QuranMeta.ayahCounts[surah - 1])
                }
                state.playing -> recitation?.pause()
                else -> recitation?.resume()
            }
            paintPlayer()
        }
    }

    private fun controller(): RecitationController {
        recitation?.let { return it }
        val made = RecitationController.create(this)
        made.addListener(object : RecitationController.Listener {
            override fun onState(state: RecitationState) {
                if (state.ayah > 0 && state.surah == surah) {
                    val moved = playingAyah != state.ayah
                    playingAyah = state.ayah
                    // الصفوف كانت مش بتترسم تاني، فالتظليل ما كانش بيظهر ولا بيتحرك
                    if (moved) {
                        (list.adapter as? BaseAdapter)?.notifyDataSetChanged()
                        // بنتبع الآية اللي بتتقال بس لما تتغير، مش مع كل تحديث تقدم،
                        // وإلا القائمة بتخطف من إيد اللي بيقرا وبيقلب بنفسه
                        list.smoothScrollToPosition((state.ayah - 1).coerceAtLeast(0))
                    }
                }
                paintPlayer()
            }

            override fun onError(
                error: com.gprayer.app.core.RecitationError,
                surahNumber: Int,
                ayahNumber: Int
            ) {
                android.widget.Toast.makeText(
                    this@MushafTextActivity, R.string.mushaf_audio_failed, android.widget.Toast.LENGTH_SHORT
                ).show()
                paintPlayer()
            }
        })
        recitation = made
        return made
    }

    /** المستخدم ماسك الشريط: التحديث التلقائي بيقف لحد ما يسيب. */
    private var seeking = false

    /**
     * شريط التقدم بيتسحب بالآية: المشغّل هنا آية-بآية، فالسحب بيختار آية و`jumpTo`
     * بتعمل الباقي. الاسم اللي فوق بيتغيّر مع الصبع، والتشغيل يكمّل من الآية الجديدة.
     */
    private fun wireSeekBar() {
        val bar = findViewById<android.widget.SeekBar>(R.id.textBarProgress) ?: return
        bar.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onStartTrackingTouch(sb: android.widget.SeekBar) {
                seeking = true
            }

            override fun onProgressChanged(sb: android.widget.SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val target = ayahAt(progress)
                findViewById<TextView>(R.id.textBarAyah).text = getString(
                    R.string.reader_bar_verse, QuranMeta.name(surah),
                    com.gprayer.app.core.Digits.of(target)
                )
            }

            override fun onStopTrackingTouch(sb: android.widget.SeekBar) {
                val target = ayahAt(sb.progress)
                val c = recitation
                val wasPlaying = c?.state?.playing == true
                if (c != null) {
                    c.jumpTo(target)
                    if (wasPlaying) c.resume()
                }
                playingAyah = target
                seeking = false
                paintPlayer()
            }
        })
    }

    /** الآية المقابلة لنسبة على الشريط. */
    private fun ayahAt(progress: Int): Int {
        val total = QuranMeta.ayahCounts[surah.coerceIn(1, QuranMeta.SURAH_COUNT) - 1]
        // تقريب لفوق بعملية صحيحة: (progress/1000f)*total كان بيقصّ لتحت، فالسحب
        // لآخر الشريط كان بيرجّع آية قبل الأخيرة.
        return (((progress.toLong() * total + 999L) / 1000L).toInt()).coerceIn(1, total)
    }

    /** الزر والسطر والزمن والتقدّم — كلهم من المشغّل، مفيش عدّاد منفصل. */
    private fun paintPlayer() {
        val state = recitation?.state
        val playing = state?.playing == true
        findViewById<android.widget.ImageButton>(R.id.textPlay).apply {
            setImageResource(if (playing) R.drawable.ic_reader_pause else R.drawable.ic_reader_listen)
            // الأيقونة كانت بتطلع باهتة/مش باينة على الكارت الفاتح
            setColorFilter(palette.accent)
        }
        val ayahNow = when {
            state != null && !state.idle && state.ayah > 0 -> state.ayah
            playingAyah > 0 -> playingAyah
            else -> 1
        }
        findViewById<TextView>(R.id.textBarAyah).text = getString(
            R.string.reader_bar_verse, QuranMeta.name(surah), com.gprayer.app.core.Digits.of(ayahNow)
        )
        val position = recitation?.positionMs() ?: 0L
        findViewById<TextView>(R.id.textBarTime).text = getString(
            R.string.text_player_time,
            com.gprayer.app.core.Digits.of(clock(position)),
            com.gprayer.app.core.QuranAudio.current(this).arabic
        )
        val timed = com.gprayer.app.core.AyahTimeline.isTimed(this, Prefs.quranReciter, surah)
        // وهو ماسك الشريط مفيش تحديث تلقائي، وإلا الرقم بيتناطح مع صبعه
        if (!seeking) {
            findViewById<android.widget.SeekBar>(R.id.textBarProgress).progress =
                if (timed && playingAyah > 0) (ayahNow * 1000 / QuranMeta.ayahCounts[surah - 1]) else 0
        }
        if (!timed) {
            findViewById<TextView>(R.id.textBarTime).text = getString(
                R.string.text_player_no_timings, com.gprayer.app.core.QuranAudio.current(this).arabic
            )
        }
    }

    /**
     * نص الآية للعرض: عادي، أو ملوّن بأحكام التجويد لما [Prefs.tajweed] مفعّل.
     * التلوين بيستخدم نفس مصدر الأحكام اللي صفحة المصحف المصورة بتستخدمه
     * (`TajweedPack.spans(surah, ayah)`)، فالنص والمصور بيتفقوا في نفس الألوان.
     */
    private fun verseText(surah: Int, ayah: Int, raw: String): CharSequence {
        val plain = QuranDisplay.stripBasmala(this, surah, ayah, raw)
        if (!Prefs.tajweed) return plain
        val pack = runCatching { com.gprayer.app.core.TajweedPack.forContext(this) }.getOrNull() ?: return plain
        val spans = runCatching { pack.spans(surah, ayah) }.getOrNull() ?: return plain
        if (spans.isEmpty()) return plain
        val out = android.text.SpannableStringBuilder(plain)
        // فهرس نقاط الكود → فهرس الحروف في النص ده بالذات
        val points = plain.codePointCount(0, plain.length)
        val charOf = IntArray(points + 1)
        var cp = 0
        var ch = 0
        while (ch < plain.length) {
            charOf[cp++] = ch
            ch += Character.charCount(plain.codePointAt(ch))
        }
        charOf[points] = plain.length
        val night = Prefs.theme != com.gprayer.app.core.AppTheme.WHITE
        for (span in spans) {
            val category = com.gprayer.app.core.TajweedColors.categoryOf(this, span.ruleId)
            if (category == com.gprayer.app.core.TajweedColors.NONE) continue
            val color = com.gprayer.app.core.TajweedColors.colorFor(category, night) ?: continue
            val from = if (span.focusEnd > span.focusStart) span.focusStart else span.start
            val to = if (span.focusEnd > span.focusStart) span.focusEnd else span.end
            if (from < 0 || to > points || to <= from) continue
            out.setSpan(
                android.text.style.ForegroundColorSpan(color),
                charOf[from],
                charOf[to],
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        return out
    }

    private fun clock(ms: Long): String = com.gprayer.app.core.Formats.clock(ms)

    override fun onDestroy() {
        stopAutoScroll()
        runCatching { recitation?.stop() }
        recitation = null
        super.onDestroy()
    }

    /** One verse: its number, the Uthmani line, and the translation under it. */
    private inner class VerseAdapter(private val verses: List<String>) : BaseAdapter() {
        override fun getCount(): Int = verses.size
        override fun getItem(position: Int): Any = verses[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row = LinearLayout(this@MushafTextActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16f), dp(12f), dp(16f), dp(14f))
                // الآية اللي بتتقرأ بتتظلل زي وضع الصفحات
                if (position + 1 == playingAyah) {
                    setBackgroundColor(palette.highlight)
                }
            }
            val number = TextView(this@MushafTextActivity).apply {
                text = Digits.of((position + 1).toString())
                textSize = 12f
                setTextColor(palette.gold)
                gravity = Gravity.CENTER
                background = androidx.core.content.ContextCompat.getDrawable(
                    this@MushafTextActivity, R.drawable.chip_bg
                )
            }
            row.addView(number, LinearLayout.LayoutParams(dp(34f), dp(24f)))

            val arabic = TextView(this@MushafTextActivity).apply {
                text = verseText(surah, position + 1, verses[position])
                textSize = 21f
                // الحبر على ورق الصفحة: داكن على الورق الفاتح، ولون النص في الليلي
                setTextColor(inkColor)
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
                textDirection = View.TEXT_DIRECTION_RTL
                setLineSpacing(dp(8f).toFloat(), 1f)
                typeface = Fonts.mushaf(this@MushafTextActivity)
            }
            val alp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            alp.topMargin = dp(6f)
            row.addView(arabic, alp)

            return row
        }
    }

    // ---------------------------------------------------------------- الدرج
    // نفس تصميم درج المصحف المصوّر بالحرف: نفس العرض والعناوين والأيقونات والمقاسات
    // والترتيب والفاصل. البنود اللي مالهاش مقابل في الشاشة النصية مش موجودة خالص.

    private class Tile(val label: String, val icon: Int, val onClick: () -> Unit)

    private fun wireDrawer() {
        findViewById<View>(R.id.btnDrawer).setOnClickListener { openDrawer() }
        findViewById<View>(R.id.btnCloseDrawer).setOnClickListener { closeDrawer() }
        findViewById<View>(R.id.drawerScrim).setOnClickListener { closeDrawer() }
    }

    private fun openDrawer() {
        balloon?.dismiss()
        findViewById<View>(R.id.drawer).visibility = View.VISIBLE
        findViewById<View>(R.id.drawerScrim).visibility = View.VISIBLE
        runCatching { buildDrawer() }
    }

    private fun closeDrawer() {
        findViewById<View>(R.id.drawer).visibility = View.GONE
        findViewById<View>(R.id.drawerScrim).visibility = View.GONE
    }

    /** البنود اللي ليها مقابل هنا، بنفس ترتيب المصوّر: مصحف · فهرس · ختمة · حفظ · علامات */
    private fun tiles(): List<Tile> = listOf(
        Tile(getString(R.string.drawer_mushaf), R.drawable.ic_m_menu_book) {
            Prefs.continueSurah = surah
            Prefs.continueAyah = currentAyah()
            Prefs.mushafTextMode = false
            startActivity(
                Intent(this, MushafReaderActivity::class.java)
                    .putExtra(MushafReaderActivity.EXTRA_PAGE, Prefs.continuePage.takeIf { it > 0 } ?: 1)
            )
            closeDrawer()
        },
        Tile(getString(R.string.mushaf_section_browse), R.drawable.ic_nav_index) {
            startActivity(Intent(this, QuranActivity::class.java))
        },
        Tile(getString(R.string.drawer_reciter), R.drawable.ic_reader_listen) { showReciters() },
        Tile(getString(R.string.mushaf_khatma), R.drawable.ic_tool_khatma) {
            startActivity(Intent(this, KhatmaActivity::class.java))
        },
        Tile(getString(R.string.mushaf_hifz), R.drawable.ic_m_hifz) {
            startActivity(Intent(this, HifzTestActivity::class.java))
        },
        Tile(getString(R.string.drawer_marks), R.drawable.ds_bookmark) {
            startActivity(
                Intent(this, ReadingLogActivity::class.java)
                    .putExtra(ReadingLogActivity.EXTRA_MARKS_ONLY, true)
            )
        },
        Tile(getString(R.string.drawer_scroll), R.drawable.ic_m_speed) { showScrollOptions() }
    )

    private fun currentAyah(): Int = playingAyah.takeIf { it > 0 } ?: Prefs.continueAyah.coerceAtLeast(1)

    private fun buildDrawer() {
        val column = findViewById<LinearLayout>(R.id.drawerColumn)
        column.removeAllViews()
        column.addView(drawerGroup(R.string.drawer_group_reading))
        column.addView(tileGrid())
        column.addView(drawerDivider())
        column.addView(drawerGroup(R.string.drawer_group_more))
        moreSections(column)
        val scroll = findViewById<android.widget.ScrollView>(R.id.sheetScroll)
        val lp = scroll.layoutParams
        lp.height = (resources.displayMetrics.heightPixels * 0.42f).toInt()
        scroll.layoutParams = lp
    }

    private fun tileGrid(): View {
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val gap = resources.getDimensionPixelSize(R.dimen.sheet_gap)
        val tileH = resources.getDimensionPixelSize(R.dimen.sheet_tile_height)
        tiles().chunked(4).forEach { row ->
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.forEach { tile ->
                val lp = LinearLayout.LayoutParams(0, tileH, 1f)
                lp.marginStart = gap / 2
                lp.marginEnd = gap / 2
                lp.topMargin = gap / 2
                lp.bottomMargin = gap / 2
                line.addView(tileView(tile), lp)
            }
            grid.addView(line)
        }
        return grid
    }

    private fun tileView(tile: Tile): View {
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = roundedCard()
            isClickable = true
            isFocusable = true
            setOnClickListener { tile.onClick() }
        }
        cell.addView(android.widget.ImageView(this).apply {
            setImageResource(tile.icon)
            setColorFilter(palette.gold)
            contentDescription = tile.label
        }, LinearLayout.LayoutParams(
            resources.getDimensionPixelSize(R.dimen.sheet_tile_icon),
            resources.getDimensionPixelSize(R.dimen.sheet_tile_icon)
        ))
        cell.addView(TextView(this).apply {
            text = tile.label
            textSize = resources.getDimension(R.dimen.sheet_tile_label) / resources.displayMetrics.scaledDensity
            setTextColor(palette.text)
            gravity = Gravity.CENTER
            maxLines = 1
            Fonts.body(this, this@MushafTextActivity)
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6f) })
        return cell
    }

    private fun roundedCard(): android.graphics.drawable.GradientDrawable =
        android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = dp(14f).toFloat()
            setColor(palette.card)
        }

    private fun drawerGroup(label: Int): View = TextView(this).apply {
        text = getString(label)
        textSize = 12.5f
        setTextColor(palette.gold)
        setPadding(dp(4f), dp(10f), dp(4f), dp(4f))
        Fonts.body(this, this@MushafTextActivity, true)
    }

    private fun drawerDivider(): View = View(this).apply {
        setBackgroundColor(palette.stroke)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1f))
        ).apply { topMargin = dp(8f); bottomMargin = dp(2f) }
    }

    private fun drawerSection(titleRes: Int): View = TextView(this).apply {
        text = getString(titleRes)
        textSize = 12.5f
        setTextColor(palette.gold)
        setPadding(dp(14f), dp(14f), dp(14f), dp(6f))
        Fonts.body(this, this@MushafTextActivity, isBold = true)
    }

    private fun drawerRow(label: String, value: String, iconRes: Int = 0, onClick: (() -> Unit)? = null): View {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18f), 0, dp(18f), 0)
            isClickable = true
            onClick?.let { action -> setOnClickListener { action() } }
        }
        if (iconRes != 0) {
            val icon = android.widget.ImageView(this).apply {
                setImageResource(iconRes)
                setColorFilter(if (onClick == null) palette.muted else palette.gold)
            }
            val lp = LinearLayout.LayoutParams(dp(20f), dp(20f))
            lp.marginEnd = dp(14f)
            row.addView(icon, lp)
        }
        row.addView(TextView(this).apply {
            text = label
            textSize = 15f
            setTextColor(palette.text)
            Fonts.body(this, this@MushafTextActivity)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (value.isNotEmpty()) {
            row.addView(TextView(this).apply {
                text = value
                textSize = 12.5f
                setTextColor(palette.muted)
                Fonts.body(this, this@MushafTextActivity)
            })
        }
        wrap.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52f)))
        return wrap
    }

    /** الأقسام الثانوية — نفس ترتيب المصوّر، والبنود اللي مالهاش مقابل اتشالت */
    private fun moreSections(column: LinearLayout) {
        column.addView(drawerSection(R.string.mushaf_section_tafsir))
        column.addView(drawerRow(getString(R.string.mushaf_search), "", R.drawable.ic_m_search) {
            startActivity(Intent(this, QuranSearchActivity::class.java))
        })
        column.addView(drawerRow(getString(R.string.mushaf_tafsir), "", R.drawable.ic_tool_book_leaf) {
            openSection(0)
        })
        column.addView(drawerRow(getString(R.string.panel_words), "", R.drawable.ic_b_words) {
            openSection(2)
        })
        column.addView(drawerRow(getString(R.string.panel_asbab), "", R.drawable.ic_tool_book) {
            openSection(3)
        })
        column.addView(drawerSection(R.string.mushaf_section_reading))
        column.addView(
            drawerRow(
                getString(R.string.mushaf_reading_mode),
                getString(if (Prefs.mushafTextMode) R.string.mushaf_mode_text else R.string.mushaf_mode_pages),
                R.drawable.ic_m_menu_book
            ) {
                Prefs.mushafTextMode = false
                startActivity(
                    Intent(this, MushafReaderActivity::class.java)
                        .putExtra(MushafReaderActivity.EXTRA_PAGE, Prefs.continuePage.takeIf { it > 0 } ?: 1)
                )
                closeDrawer()
            }
        )
    }

    /** يفتح البالونة على قسم معيّن في الآية اللي القارئ واقف عليها. */
    private fun openSection(section: Int) {
        val ayah = currentAyah()
        closeDrawer()
        list.setSelection(ayah - 1)
        balloon?.show(surah, ayah, section)
    }

    // ------------------------------------------------- قرّاء وتلاوة

    /** نفس منتقي المصوّر بالحرف: القرّاء المنزّلين، والاختيار يكتب المفضّل ويعيد التلاوة. */
    private fun showReciters() {
        val reciters = com.gprayer.app.core.QuranAudio.reciters(this).filter { it.complete }
        if (reciters.isEmpty()) {
            android.widget.Toast.makeText(this, R.string.mushaf_no_reciter, android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val names = reciters.map {
            it.arabic + if (it.riwayah.isNotBlank()) " · " + it.riwayah else ""
        }.toTypedArray()
        val current = reciters.indexOfFirst { it.code == Prefs.quranReciter }
        android.app.AlertDialog.Builder(this)
            .setTitle(R.string.mushaf_choose_reciter)
            .setSingleChoiceItems(names, current) { dialog, which ->
                Prefs.quranReciter = reciters[which].code
                dialog.dismiss()
                buildDrawer()
                // التلاوة الشغالة تتجدّد بالصوت الجديد من نفس الآية
                val at = playingAyah.takeIf { it > 0 }
                if (at != null) {
                    runCatching { recitation?.stop() }
                    recitation = null
                    controller().play(surah, at, QuranMeta.ayahCounts[surah - 1])
                }
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    // ------------------------------------------------- تمرير تلقائي

    private val scrollHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var autoScrolling = false
    private var scrollRow = 0
    private val scrollStep = object : Runnable {
        override fun run() {
            if (!autoScrolling) return
            val count = list.adapter?.count ?: 0
            if (count <= 0) { stopAutoScroll(); return }
            scrollRow = (scrollRow + 1).coerceAtMost(count - 1)
            list.smoothScrollToPosition(scrollRow)
            scrollHandler.postDelayed(this, stepMillis())
        }
    }

    /** وتيرة التمرير: السرعة ١..٥ بتترجم لثواني بين كل آية والتالية. */
    private fun stepMillis(): Long = when (Prefs.mushafScrollSpeed.coerceIn(1, 5)) {
        1 -> 9000L
        2 -> 7000L
        3 -> 5000L
        4 -> 3500L
        else -> 2500L
    }

    private fun startAutoScroll() {
        if (autoScrolling) return
        autoScrolling = true
        scrollRow = list.firstVisiblePosition.coerceAtLeast(0)
        scrollHandler.postDelayed(scrollStep, stepMillis())
    }

    private fun stopAutoScroll() {
        autoScrolling = false
        scrollHandler.removeCallbacks(scrollStep)
    }

    /** نفس إعدادات المصوّر: إيقاف · ٥ سرعات رأسية · ٤ مدد تقليب. */
    private fun showScrollOptions() {
        closeDrawer()
        val labels = ArrayList<String>(10)
        labels.add(getString(R.string.scroll_off))
        for (level in 1..5) {
            labels.add(getString(R.string.scroll_vertical_short) + " — " + verticalSpeedName(level))
        }
        for (seconds in intArrayOf(5, 10, 20, 30)) {
            labels.add(getString(R.string.scroll_flip_short) + " — " + seconds.toString() + "s")
        }
        val current = when (Prefs.mushafScrollMode) {
            1 -> Prefs.mushafScrollSpeed.coerceIn(1, 5)
            2 -> 6 + when (Prefs.mushafFlipSeconds) { 5 -> 0; 10 -> 1; 20 -> 2; else -> 3 }
            else -> 0
        }
        android.app.AlertDialog.Builder(this)
            .setTitle(R.string.drawer_scroll)
            .setSingleChoiceItems(labels.toTypedArray(), current) { dialog, which ->
                when {
                    which == 0 -> {
                        Prefs.mushafScrollMode = 0
                        stopAutoScroll()
                    }
                    which <= 5 -> {
                        // الوضع الرأسي فقط هو اللي ليه معنى في قايمة: تمرير سطر بسطر.
                        Prefs.mushafScrollMode = 1
                        Prefs.mushafScrollSpeed = which
                        stopAutoScroll()
                        startAutoScroll()
                    }
                    else -> {
                        // التقليب بالمدد مالهوش مقابل في القايمة — بنسجّله ونقول للمستخدم.
                        Prefs.mushafScrollMode = 2
                        Prefs.mushafFlipSeconds = when (which) { 6 -> 5; 7 -> 10; 8 -> 20; else -> 30 }
                        stopAutoScroll()
                        android.widget.Toast.makeText(
                            this, R.string.scroll_flip_text_only, android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                }
                dialog.dismiss()
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    private fun verticalSpeedName(level: Int): String = getString(
        when (level) {
            1 -> R.string.scroll_speed_1
            2 -> R.string.scroll_speed_2
            3 -> R.string.scroll_speed_3
            4 -> R.string.scroll_speed_4
            else -> R.string.scroll_speed_5
        }
    )

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()
}
