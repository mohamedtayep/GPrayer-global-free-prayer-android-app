package com.gprayer.app.ui

import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.gprayer.app.R
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.HifzPrefs
import com.gprayer.app.core.KhatmaScheduler
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranAudio
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.ReadingHistory
import com.gprayer.app.core.ReadingMark

/**
 * SPEC: reader v19 — the six tabs that replaced the standalone reader screens
 * (modes, tajweed, memorisation, self test, recitation bar).
 *
 * Everything here is built in code so the sheet stays one sheet: it opens on the tab whose
 * icon was tapped and never leaves the page.
 */
internal class ReaderSheet(
    private val activity: QuranReaderActivity,
    private val palette: Palette
) {

    companion object {
        const val TAB_SETTINGS = 0
        const val TAB_TAJWEED = 1
        const val TAB_LISTEN = 2
        const val TAB_HIFZ = 3
        const val TAB_KHATMA = 4
        /** Not a tab: the reader bar's bookmark opens this panel on its own. */
        const val TAB_MARKS = 5

        /** The five tabs the sheet shows; the marks are reached from the reader bar alone. */
        const val COUNT = 5

        val TAB_LABELS = intArrayOf(
            R.string.sheet_tab_settings,
            R.string.sheet_tab_tajweed,
            R.string.sheet_tab_listen,
            R.string.sheet_tab_hifz,
            R.string.sheet_tab_khatma
        )
    }

    /**
     * SPEC: one sheet, one list. The reader scrolls it; the sections run down it in reading order,
     * and there are no tabs to squeeze. A control that opens the sheet lands on its own section.
     */
    fun buildAll(): View {
        val column = column()
        appendInto(column, settingsBody())
        appendInto(column, tajweedBody())
        appendInto(column, listenBody())
        appendInto(column, hifzBody())
        appendInto(column, khatmaBody())
        regroup(column)
        return scroll(column)
    }

    /** Where a control's section starts in the one list, as a child index. */
    fun sectionIndexFor(tab: Int): Int = when (tab) {
        TAB_TAJWEED -> 1
        TAB_LISTEN -> 2
        TAB_HIFZ -> 3
        TAB_KHATMA -> 4
        else -> 0
    }

    /**
     * SPEC: each section is one rounded card of rows, with the heading above it and a hairline
     * between the rows - the same shape as the settings screen.
     */
    private fun regroup(column: LinearLayout) {
        val children = (0 until column.childCount).map { column.getChildAt(it) }
        column.removeAllViews()
        var card: LinearLayout? = null
        for (child in children) {
            if (child.tag == "section") {
                column.addView(child)
                val group = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    background = androidx.core.content.ContextCompat.getDrawable(activity, R.drawable.card_bg)
                    setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE)
                    dividerDrawable = androidx.core.content.ContextCompat.getDrawable(activity, R.drawable.card_divider)
                    dividerPadding = dp(14)
                }
                val lp = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                )
                lp.bottomMargin = dp(10)
                lp.marginStart = dp(2)
                lp.marginEnd = dp(2)
                column.addView(group, lp)
                card = group
            } else {
                (card ?: column).addView(child)
            }
        }
    }

    /** Moves a section's rows from its own body into the one list. */
    private fun appendInto(target: LinearLayout, view: View) {
        val group = when (view) {
            is android.widget.ScrollView -> view.getChildAt(0) as? ViewGroup
            else -> view as? ViewGroup
        } ?: return
        while (group.childCount > 0) {
            val child = group.getChildAt(0)
            group.removeViewAt(0)
            target.addView(child)
        }
    }

    fun build(tab: Int): View = when (tab) {
        TAB_SETTINGS -> scroll(settingsBody())
        TAB_TAJWEED -> scroll(tajweedBody())
        TAB_LISTEN -> listenBody()
        TAB_HIFZ -> scroll(hifzBody())
        TAB_KHATMA -> scroll(khatmaBody())
        else -> marksBody()
    }

    // ---------------------------------------------------------------- settings

    private fun settingsBody(): View {
        val column = column()
        column.addView(section(activity.getString(R.string.sheet_settings_reading)))

        column.addView(row(
            activity.getString(R.string.mushaf_reading_mode),
            activity.getString(R.string.mushaf_mode_text)
        ) {
            Prefs.mushafTextMode = false
            activity.startActivity(
                android.content.Intent(activity, MushafReaderActivity::class.java)
                    .putExtra(MushafReaderActivity.EXTRA_PAGE, Prefs.continuePage.takeIf { it > 0 } ?: 1)
            )
            activity.finish()
        })

        column.addView(row(
            activity.getString(R.string.sheet_setting_mode),
            activity.getString(if (palette.night) R.string.sheet_mode_night else R.string.sheet_mode_day)
        ) {
            Prefs.nightTheme = !Prefs.nightTheme
            activity.recreate()
        })

        column.addView(row(
            activity.getString(R.string.sheet_setting_font),
            activity.getString(
                if (Prefs.quranFontFamily == "amiri") R.string.font_amiri else R.string.font_scheherazade
            )
        ) {
            Prefs.quranFontFamily = if (Prefs.quranFontFamily == "amiri") "scheherazade" else "amiri"
            activity.reloadPage()
            activity.rebuildSheet()
        })

        // SPEC: three sizes with their own names, so the choice is a size and not a percentage.
        column.addView(sizeRow())

        // SPEC: continuous reading and the automatic scroll are one thing, so they are one row:
        // on or off, and how fast it moves (1-10). The page still turns by hand when it is off.
        column.addView(scrollRow())

        // SPEC: the reading that moves by itself has its own switch, and only exists in the
        // continuous reading it moves through. Off by default: the page never drifts on its own
        // unless the reader asked for it.
        if (Prefs.quranContinuous) column.addView(autoScrollRow())

        // SPEC: the direction of reading is one switch with two named states, not a hidden mode.
        column.addView(row(
            activity.getString(R.string.sheet_setting_direction),
            activity.getString(
                if (Prefs.quranContinuous) R.string.sheet_direction_vertical else R.string.sheet_direction_horizontal
            )
        ) {
            Prefs.quranContinuous = !Prefs.quranContinuous
            activity.reloadPage()
            activity.rebuildSheet()
        })

        // SPEC: the page keeps its own way up unless the reader says otherwise.
        column.addView(switchRow(
            activity.getString(R.string.sheet_setting_rotation),
            Prefs.quranRotationLocked
        ) { on ->
            Prefs.quranRotationLocked = on
            activity.applyRotationLock()
            activity.rebuildSheet()
        })

        // SPEC: one switch quiets every animation in the reader, and each motion keeps its own.
        column.addView(section(activity.getString(R.string.sheet_settings_motion)))
        column.addView(switchRow(
            activity.getString(R.string.sheet_setting_reduce_motion),
            Prefs.reduceMotion
        ) { on ->
            Prefs.reduceMotion = on
            activity.rebuildSheet()
        })
        if (!Prefs.reduceMotion) {
            column.addView(switchRow(
                activity.getString(R.string.sheet_setting_pulse),
                Prefs.motionPulse
            ) { on ->
                Prefs.motionPulse = on
                activity.reloadPage()
                activity.rebuildSheet()
            })
            column.addView(switchRow(
                activity.getString(R.string.sheet_setting_sheet_rise),
                Prefs.motionSheet
            ) { on ->
                Prefs.motionSheet = on
                activity.rebuildSheet()
            })
        }

        // SPEC: the loupe is a reading aid of its own, and the reader switches it on or off.
        column.addView(section(activity.getString(R.string.sheet_settings_aid)))
        column.addView(switchRow(
            activity.getString(R.string.sheet_setting_loupe),
            Prefs.loupe
        ) { on ->
            Prefs.loupe = on
            activity.rebuildSheet()
        })
        // and when it is on, its magnification sits right under it: five steps, 1x to 3x
        if (Prefs.loupe) column.addView(loupeZoomRow())

        // SPEC: the translation is one switch and one language, side by side with the rest.
        column.addView(switchRow(
            activity.getString(R.string.sheet_setting_translation),
            Prefs.translationOn
        ) { on ->
            // SPEC: the switch the reader sees is the switch the page obeys. It used to set a
            // different flag, so turning it off left the translation drawn on the page.
            Prefs.translationOn = on
            Prefs.translationPrimary = on
            activity.reloadPage()
            activity.rebuildSheet()
        })
        if (Prefs.translationOn) {
            column.addView(row(
                activity.getString(R.string.sheet_setting_language),
                com.gprayer.app.core.TranslationRepository.index(activity)
                    .firstOrNull { it.code == Prefs.translationLanguage }
                    ?.let { if (Prefs.language == "ar") it.nameAr else it.nameEn }
                    ?: Prefs.translationLanguage
            ) {
                activity.showTranslationPicker()
            })
        }

        // SPEC: every on/off row in this sheet is a switch, never the words on/off.
        column.addView(switchRow(
            activity.getString(R.string.sheet_setting_two_page),
            Prefs.quranTwoPage
        ) { on ->
            Prefs.quranTwoPage = on
            activity.reloadPage()
            activity.rebuildSheet()
        })

        return column
    }

    /** SPEC: small, medium and large - three buttons, the current one in gold. */
    private fun sizeRow(): View {
        val wrap = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(6), dp(16), dp(6))
            minimumHeight = dp(56)
        }
        wrap.addView(TextView(activity).apply {
            text = activity.getString(R.string.sheet_setting_size)
            textSize = 15f
            setTextColor(palette.text)
            Fonts.body(this, activity)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val sizes = listOf(
            R.string.size_small to 0.85f,
            R.string.size_medium to 1f,
            R.string.size_large to 0f
        )
        for ((label, scale) in sizes) {
            val chip = chip(activity.getString(label))
            // SPEC: large is the reading mode of its own; the two smaller sizes are the page.
            val current = if (scale == 0f) Prefs.quranLargeReading
            else !Prefs.quranLargeReading && kotlin.math.abs(Prefs.quranTextScale - scale) < 0.01f
            chip.setTextColor(if (current) palette.gold else palette.muted)
            chip.isClickable = true
            chip.setOnClickListener {
                if (scale == 0f) {
                    Prefs.quranLargeReading = true
                } else {
                    Prefs.quranLargeReading = false
                    Prefs.quranTextScale = scale
                }
                activity.reloadPage()
                activity.rebuildSheet()
            }
            val params = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.marginStart = dp(6)
            wrap.addView(chip, params)
        }
        return wrap
    }

    /** The loupe's magnification: five steps from 1x to 3x, the current one in gold. */
    private fun loupeZoomRow(): View {
        val wrap = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(6), dp(16), dp(6))
            minimumHeight = dp(56)
        }
        wrap.addView(TextView(activity).apply {
            text = activity.getString(R.string.sheet_setting_loupe_zoom)
            textSize = 15f
            setTextColor(palette.text)
            Fonts.body(this, activity)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        for (zoom in Prefs.LOUPE_ZOOMS) {
            val chip = chip(Digits.of(zoomLabel(zoom)) + "\u00D7")
            val current = kotlin.math.abs(Prefs.loupeZoom - zoom) < 0.01f
            chip.setTextColor(if (current) palette.gold else palette.muted)
            chip.isClickable = true
            chip.setOnClickListener {
                Prefs.loupeZoom = zoom
                activity.rebuildSheet()
            }
            val params = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.marginStart = dp(5)
            wrap.addView(chip, params)
        }
        return wrap
    }

    /** 1 / 1.5 / 2 / 2.5 / 3, without a trailing .0 */
    private fun zoomLabel(zoom: Float): String =
        if (kotlin.math.abs(zoom - zoom.toInt()) < 0.01f) zoom.toInt().toString() else zoom.toString()

    /** The automatic scroll itself: a switch, and the speed it moves at. */
    private fun autoScrollRow(): View {
        val wrap = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(6), dp(16), dp(6))
            minimumHeight = dp(56)
        }
        wrap.addView(TextView(activity).apply {
            text = activity.getString(R.string.sheet_setting_autoscroll)
            textSize = 15f
            setTextColor(palette.text)
            Fonts.body(this, activity)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val toggle = com.gprayer.app.ui.views.LampSwitchView(activity).apply {
            isChecked = activity.isAutoScrolling()
            offColor = palette.muted
            ringColor = palette.stroke
            onToggle = { on ->
                if (on) activity.startAutoScroll() else activity.stopAutoScroll()
                activity.rebuildSheet()
            }
        }
        wrap.addView(toggle)
        val value = TextView(activity).apply {
            text = Digits.of(Prefs.quranAutoScroll)
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(palette.gold)
            Fonts.body(this, activity, isBold = true)
        }
        fun step(delta: Int) {
            Prefs.quranAutoScroll = (Prefs.quranAutoScroll + delta).coerceIn(1, 10)
            value.text = Digits.of(Prefs.quranAutoScroll)
            activity.rebuildSheet()
        }
        fun addChip(label: String, delta: Int) {
            val chip = chip(label)
            chip.isClickable = true
            chip.setOnClickListener { step(delta) }
            wrap.addView(chip, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(6) })
        }
        addChip("−", -1)
        wrap.addView(value, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginStart = dp(6); marginEnd = dp(6) })
        addChip("+", 1)
        return wrap
    }

    /**
     * One row for the reading that moves by itself: the label switches it on and off, and the
     * stepper beside it sets the speed from ١ to ١٠. Nothing is offered twice.
     */
    private fun scrollRow(): View {
        val wrap = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(6), dp(16), dp(6))
            minimumHeight = dp(56)
        }
        val label = TextView(activity).apply {
            text = activity.getString(R.string.sheet_setting_continuous)
            textSize = 15f
            setTextColor(palette.text)
            Fonts.body(this, activity)
        }
        wrap.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        // SPEC: an explicit on/off switch; the speed stepper appears only while it is on.
        // SPEC: the lamp is green when it is on, in the reader as everywhere else - gold is
        // the accent for a value, not for a state.
        val toggle = com.gprayer.app.ui.views.LampSwitchView(activity).apply {
            isChecked = Prefs.quranContinuous
            offColor = if (palette.night) palette.bgDeep else palette.stroke
            ringColor = if (palette.night) palette.stroke else palette.muted
            onToggle = { on ->
                Prefs.quranContinuous = on
                if (!on) activity.stopAutoScroll()
                activity.reloadPage()
                activity.rebuildSheet()
            }
        }
        wrap.addView(toggle)
        if (!Prefs.quranContinuous) return wrap

        val value = TextView(activity).apply {
            text = Digits.of(Prefs.quranAutoScroll)
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(if (Prefs.quranContinuous) palette.gold else palette.muted)
            Fonts.body(this, activity, isBold = true)
        }
        fun step(delta: Int) {
            Prefs.quranAutoScroll = (Prefs.quranAutoScroll + delta).coerceIn(1, 10)
            value.text = Digits.of(Prefs.quranAutoScroll)
            if (Prefs.quranContinuous) activity.reloadPage()
            activity.rebuildSheet()
        }
        fun stepChip(label: String, delta: Int): TextView {
            val view = chip(label)
            view.isClickable = true
            view.setOnClickListener { step(delta) }
            return view
        }
        val minus = stepChip("−", -1)
        val plus = stepChip("+", 1)
        val enabled = Prefs.quranContinuous
        for (view in listOf(minus, plus)) {
            view.alpha = if (enabled) 1f else 0.4f
            view.isEnabled = enabled
        }
        wrap.addView(minus)
        wrap.addView(value, LinearLayout.LayoutParams(dp(34), ViewGroup.LayoutParams.WRAP_CONTENT))
        wrap.addView(plus)
        return wrap
    }

    // ---------------------------------------------------------------- tajweed

    private fun tajweedBody(): View {
        val column = column()
        // SPEC (محمد): «هنلغي كود التجويد لأنه مطبوع أصلاً» - the colours live in the page
        // image itself, so the reader no longer paints them over the text.
        // tokens.json → reader.tajweed.rules; the six rules the pack carries. They sit in two
        // cards of three so neither card grows past the five rows a card is allowed.
        val basic = listOf(
            R.string.tajweed_madd to 0xFFE3A857.toInt(),
            R.string.tajweed_ghunna to 0xFF6FBF8B.toInt(),
            R.string.tajweed_qalqala to 0xFF62A8DB.toInt()
        )
        val more = listOf(
            R.string.tajweed_ikhfa to 0xFFB48BD6.toInt(),
            R.string.tajweed_idgham to 0xFFD98A6A.toInt(),
            R.string.tajweed_iqlab to 0xFFE2738C.toInt()
        )
        column.addView(section(activity.getString(R.string.sheet_tajweed_basic)))
        for ((name, color) in basic) column.addView(legendRow(activity.getString(name), color))
        column.addView(section(activity.getString(R.string.sheet_tajweed_more)))
        for ((name, color) in more) column.addView(legendRow(activity.getString(name), color))
        column.addView(note(activity.getString(R.string.sheet_tajweed_note)))
        return column
    }

    /** The state of the recitation in one line, for a reader reporting "it does not follow". */
    private fun diagnosticLine(code: String, surah: Int, downloaded: Boolean): String {
        val cut = com.gprayer.app.core.AyahTimeline.of(activity, code, surah)
        val timed = if (cut.isEmpty()) "غير متوقّتة" else "متوقّتة (${cut.size})"
        val fileMs = if (downloaded) com.gprayer.app.core.AudioLibrary.durationMs(activity, code, surah) else 0
        val lastMs = cut.lastOrNull()?.endMs ?: 0L
        val (state, position) = activity.recitationSnapshot()
        return buildString {
            append("تشخيص: ").append(code)
            append(" · ").append(timed)
            append(" · مدة الملف ").append(if (fileMs > 0) "${fileMs / 1000}ث" else "—")
            append(" · آخر توقيت ${lastMs / 1000}ث")
            append(" · الموضع ${position / 1000}ث")
            append(" · الآية ${Digits.of(state.ayah.coerceAtLeast(1))}")
        }
    }

    // ---------------------------------------------------------------- listen

    /** SPEC: the listen tab — reciter, the surah's download state, and the whole panel. */
    private fun listenBody(): View {
        val outer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        val (surah, ayah) = activity.currentVerse()
        val reciter = QuranAudio.current(activity)
        val available = QuranAudio.isAvailable(activity, reciter.code, surah)
        val downloaded = QuranAudio.isDownloaded(activity, reciter.code, surah)
        val size = QuranAudio.sizeBytes(activity, reciter.code, surah)

        // SPEC: three short rows answer "why is the wash not moving?" at a glance - the reader,
        // the timing, the file, the position - instead of one long diagnostic sentence.
        val cut = com.gprayer.app.core.AyahTimeline.of(activity, reciter.code, surah)
        val lastMs = cut.lastOrNull()?.endMs ?: 0L
        val (state, position) = activity.recitationSnapshot()

        val head = column()
        head.addView(row(activity.getString(R.string.listen_reciter), reciter.arabic) {
            val names = QuranAudio.reciters(activity).map { it.arabic }.toTypedArray()
            android.app.AlertDialog.Builder(activity)
                .setTitle(R.string.listen_reciter)
                .setItems(names) { _, index ->
                    // SPEC: the file on the player belongs to the old reader; switching without
                    // stopping left the wash reading the new reader's timings over the old file.
                    activity.stopRecitation()
                    Prefs.quranReciter = QuranAudio.reciters(activity)[index].code
                    activity.rebuildSheet()
                }
                .show()
        })
        head.addView(row(
            activity.getString(R.string.listen_timing_row),
            if (!available) activity.getString(R.string.listen_unavailable)
            else if (cut.isEmpty()) activity.getString(R.string.listen_untimed)
            else activity.getString(R.string.listen_timed, Digits.of(cut.size))
        ) {})
        head.addView(row(
            activity.getString(R.string.listen_file_row),
            if (downloaded) activity.getString(
                R.string.listen_file_value,
                formatSize(size),
                if (lastMs > 0) Digits.of((lastMs / 1000).toInt()) + "ث" else activity.getString(R.string.listen_none)
            ) else activity.getString(R.string.listen_not_downloaded)
        ) {})
        head.addView(row(
            activity.getString(R.string.listen_pos_row),
            activity.getString(
                R.string.listen_pos_value,
                Digits.of((position / 1000).toInt()) + "ث",
                Digits.of(state.ayah.coerceAtLeast(1))
            )
        ) {})
        if (available) {
            head.addView(row(
                activity.getString(if (downloaded) R.string.listen_delete else R.string.listen_download),
                ""
            ) {
                if (downloaded) {
                    QuranAudio.delete(activity, reciter.code, surah)
                    activity.rebuildSheet()
                } else {
                    activity.downloadSurah(reciter.code, surah)
                }
            })
        }
        outer.addView(head)

        // SPEC: the recitation bar is one view that the reader keeps for itself. Adding it to
        // the sheet a second time throws "child already has a parent" — and because that throw
        // lands inside the tap handler, the app dies and the user is dropped back to the index.
        outer.addView(activity.freshRecitationPanel())
        // The tab can be taller than the sheet: it scrolls instead of pushing the header off.
        val scroller = ScrollView(activity)
        scroller.addView(outer)
        scroller.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        return scroller
    }

    private fun formatSize(bytes: Long): String = when {
        bytes <= 0L -> "0"
        bytes >= 1024L * 1024L -> Digits.of((bytes / (1024L * 1024L)).toInt()) + " MB"
        else -> Digits.of((bytes / 1024L).toInt()) + " KB"
    }

    // ---------------------------------------------------------------- hifz

    private fun hifzBody(): View {
        // SPEC: the daily item comes first, then the numbers that explain it, then what to do.
        // Five rows at most, each a name and a short value, so the sheet reads at a glance.
        val column = column()
        val items = HifzPrefs.items(activity)
        val due = HifzPrefs.dueToday(activity).size
        column.addView(section(activity.getString(R.string.sheet_hifz_plan)))
        if (items.isEmpty()) {
            // An empty plan says so once, instead of three rows of zeros that read as broken.
            column.addView(note(activity.getString(R.string.sheet_hifz_empty)))
            column.addView(row(activity.getString(R.string.sheet_hifz_open), "") {
                activity.startActivity(Intent(activity, MemorizationActivity::class.java))
            })
            return column
        }
        column.addView(row(
            activity.getString(R.string.sheet_hifz_due_label),
            Digits.of(due)
        ) {})
        column.addView(row(
            activity.getString(R.string.sheet_hifz_solid_label),
            Digits.of(HifzPrefs.solidPercent(activity)) + "%"
        ) {})
        column.addView(row(
            activity.getString(R.string.sheet_hifz_items_label),
            Digits.of(items.size)
        ) {})
        column.addView(section(activity.getString(R.string.sheet_hifz_actions)))
        column.addView(row(activity.getString(R.string.sheet_hifz_open), "") {
            activity.startActivity(Intent(activity, MemorizationActivity::class.java))
        })
        column.addView(row(activity.getString(R.string.sheet_hifz_test), "") {
            activity.startActivity(Intent(activity, HifzTestActivity::class.java))
        })
        return column
    }

    // ---------------------------------------------------------------- khatma

    private fun khatmaBody(): View {
        // SPEC: today's portion first, then progress, then what is left.
        val column = column()
        val plan = KhatmaScheduler.plan(activity)
        // The sheet header already names the section, so the card starts with its first row.
        column.addView(row(
            activity.getString(R.string.sheet_khatma_today_label),
            activity.getString(
                R.string.sheet_khatma_daily_value,
                Digits.of(KhatmaScheduler.dailyAyahs(activity))
            )
        ) {})
        column.addView(row(
            activity.getString(R.string.sheet_khatma_done_label),
            activity.getString(
                R.string.sheet_khatma_done_value,
                Digits.of(plan.done),
                Digits.of(KhatmaScheduler.TOTAL)
            )
        ) {})
        column.addView(row(
            activity.getString(R.string.sheet_khatma_left_label),
            activity.getString(R.string.sheet_khatma_left_value, Digits.of(KhatmaScheduler.daysLeft(activity)))
        ) {})
        column.addView(row(activity.getString(R.string.sheet_khatma_open), "") {
            activity.startActivity(Intent(activity, KhatmaActivity::class.java))
        })
        return column
    }

    // ---------------------------------------------------------------- marks

    /** SPEC: reader v19 — a mark on the verse on screen: four colours, three labels. */
    /** The labels the sheet offers, by key. The break is a mark too, but it is named elsewhere. */
    private val LABEL_NAMES = mapOf(
        "tadabbur" to R.string.mark_tadabbur,
        "wird" to R.string.mark_wird,
        "murajaa" to R.string.mark_murajaa
    )

    private fun marksBody(): View {
        val outer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        val (surah, ayah) = activity.currentVerse()
        val existing = ReadingHistory.markOf(activity, surah, ayah)
        var color = existing?.color ?: ReadingMark.COLOR_BRASS
        var label = existing?.label ?: ""

        val head = column()
        head.addView(section(activity.getString(
            R.string.sheet_marks_add,
            QuranMeta.name(surah),
            Digits.of(ayah)
        )))

        val colors = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val colorDots = ArrayList<TextView>()
        for (value in ReadingMark.MARK_COLORS) {
            val dot = TextView(activity).apply {
                text = " "
                layoutParams = LinearLayout.LayoutParams(dp(32), dp(32)).apply {
                    marginEnd = dp(10)
                }
                setOnClickListener {
                    color = value
                    colorDots.forEachIndexed { index, view ->
                        view.alpha = if (ReadingMark.MARK_COLORS[index] == color) 1f else 0.45f
                        view.scaleX = if (ReadingMark.MARK_COLORS[index] == color) 1.12f else 1f
                        view.scaleY = view.scaleX
                    }
                }
            }
            dot.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(value)
                setStroke(dp(2), palette.stroke)
            }
            dot.alpha = if (value == color) 1f else 0.45f
            colorDots.add(dot)
            colors.addView(dot)
        }
        head.addView(colors)

        val labels = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, 0)
        }
        val labelChips = ArrayList<TextView>()
        // A label the sheet does not offer (the reading break, which the index names for itself)
        // is left out of the chips instead of indexing past the end of a parallel array.
        val offered = ReadingMark.MARK_LABELS.filter { LABEL_NAMES.containsKey(it) }
        offered.forEachIndexed { index, key ->
            val chip = chip(activity.getString(LABEL_NAMES.getValue(key)))
            chip.setOnClickListener {
                label = if (label == key) "" else key
                labelChips.forEachIndexed { i, view ->
                    val on = offered[i] == label
                    view.setTextColor(if (on) palette.card else palette.text)
                    view.background = GradientDrawable().apply {
                        cornerRadius = dp(14).toFloat()
                        setColor(if (on) palette.gold else 0x00000000)
                        setStroke(dp(1), palette.stroke)
                    }
                }
            }
            if (key == label) {
                chip.setTextColor(palette.card)
                chip.background = GradientDrawable().apply {
                    cornerRadius = dp(14).toFloat()
                    setColor(palette.gold)
                    setStroke(dp(1), palette.stroke)
                }
            }
            labelChips.add(chip)
            labels.addView(chip)
        }
        head.addView(labels)

        head.addView(primaryButton(
            activity.getString(if (existing == null) R.string.sheet_marks_save else R.string.sheet_marks_update)
        ) {
            if (existing == null) {
                ReadingHistory.addMark(activity, surah, ayah, color, label)
            } else {
                ReadingHistory.updateMark(activity, surah, ayah, color = color, label = label)
            }
            Toast.makeText(activity, R.string.bookmark_saved, Toast.LENGTH_SHORT).show()
            activity.rebuildSheet()
        })
        outer.addView(head)

        val marks = ReadingHistory.marks(activity)
        if (marks.isEmpty()) {
            outer.addView(note(activity.getString(R.string.sheet_marks_empty)))
        } else {
            val list = column()
            list.addView(section(activity.getString(R.string.sheet_marks_list)))
            for (mark in marks) {
                list.addView(markRow(mark))
            }
            val scroller = ScrollView(activity)
            scroller.addView(list)
            outer.addView(scroller, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            ))
        }
        return outer
    }

    private fun markRow(mark: ReadingMark): View {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
            setOnClickListener { activity.goToVerse(mark.surah, mark.ayah) }
            // SPEC: the saved marks are managed where they are listed — a long press asks once,
            // then removes the mark and the tab stays open on the list.
            setOnLongClickListener {
                android.app.AlertDialog.Builder(activity)
                    .setMessage(R.string.bookmark_remove_confirm)
                    .setPositiveButton(R.string.bookmark_remove) { _, _ ->
                        com.gprayer.app.core.ReadingHistory.removeMark(activity, mark.surah, mark.ayah)
                        android.widget.Toast.makeText(activity, R.string.index_mark_removed, android.widget.Toast.LENGTH_SHORT).show()
                        activity.rebuildSheet()
                    }
                    .setNegativeButton(R.string.close, null)
                    .show()
                true
            }
        }
        val dot = View(activity).apply {
            layoutParams = LinearLayout.LayoutParams(dp(10), dp(10)).apply { marginEnd = dp(10) }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(mark.color)
            }
        }
        row.addView(dot)
        val title = TextView(activity).apply {
            text = activity.getString(
                R.string.sheet_mark_item,
                QuranMeta.name(mark.surah),
                Digits.of(mark.ayah)
            )
            textSize = 14f
            setTextColor(palette.text)
            
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        row.addView(title)
        if (mark.label.isNotEmpty()) {
            row.addView(TextView(activity).apply {
                text = activity.getString(labelString(mark.label))
                textSize = 11f
                setTextColor(palette.gold)
                
            })
        }
        return row
    }

    private fun labelString(key: String): Int = when (key) {
        "break" -> R.string.mark_break
        "tadabbur" -> R.string.mark_tadabbur
        "wird" -> R.string.mark_wird
        else -> R.string.mark_murajaa
    }

    // ---------------------------------------------------------------- small parts

    private fun scroll(content: View): View {
        val scroller = ScrollView(activity)
        scroller.addView(content)
        scroller.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        return scroller
    }

    private fun column(): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(18), dp(4), dp(18), dp(18))
    }

    private fun section(title: String): TextView = TextView(activity).apply {
        tag = "section"
        text = title
        textSize = 12f
        letterSpacing = 0.06f
        setTextColor(palette.muted)
        
        setPadding(0, dp(14), 0, dp(6))
    }

    private fun info(text: String): TextView = TextView(activity).apply {
        this.text = text
        textSize = 14f
        setTextColor(palette.text)
        
        setPadding(0, dp(4), 0, dp(4))
    }

    private fun note(text: String): TextView = TextView(activity).apply {
        this.text = text
        textSize = 12f
        setTextColor(palette.muted)
        
        setPadding(0, dp(8), 0, dp(4))
    }

    /**
     * An on/off row: the name on one side, the green lamp switch on the other. Used wherever the
     * old row printed the word on or off instead of a control the reader can actually flip.
     */
    private fun switchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit): View {
        val wrap = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(6), dp(16), dp(6))
            minimumHeight = dp(56)
        }
        wrap.addView(TextView(activity).apply {
            text = title
            textSize = 15f
            // the switch says on or off; a grey label would read as a disabled row
            setTextColor(palette.text)
            Fonts.body(this, activity)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        wrap.addView(com.gprayer.app.ui.views.LampSwitchView(activity).apply {
            isChecked = checked
            onColor = palette.gold
            // off is an empty track with the thumb at the near end: dark in the night look, a
            // visible warm grey on the light card - a cream track on white read as disabled
            offColor = if (palette.night) palette.bgDeep else palette.stroke
            ringColor = if (palette.night) palette.stroke else palette.muted
            onToggle = onChange
        })
        return wrap
    }

    /**
     * One line of the settings table: the name in its own column, the value in a column of fixed
     * width so every value starts at the same place, and a hairline under the row.
     */
    private fun row(title: String, value: String, onClick: () -> Unit): View {
        val wrap = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(48)
            setPadding(dp(4), dp(12), dp(4), dp(12))
            setOnClickListener { onClick() }
        }
        row.addView(TextView(activity).apply {
            text = title
            textSize = 15f
            setTextColor(palette.text)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        row.addView(TextView(activity).apply {
            text = value
            textSize = 14f
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setTextColor(palette.gold)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(dp(120), ViewGroup.LayoutParams.WRAP_CONTENT)
        })
        wrap.addView(row)
        wrap.addView(divider())
        return wrap
    }

    /** The one action in a section that commits something: a gold pill, full width. */
    private fun primaryButton(text: String, onClick: () -> Unit): View {
        val wrap = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(4))
        }
        wrap.addView(TextView(activity).apply {
            this.text = text
            textSize = 15f
            gravity = Gravity.CENTER
            setTextColor(palette.card)
            typeface = Fonts.bold(activity)
            minimumHeight = dp(48)
            setPadding(dp(20), dp(14), dp(20), dp(14))
            background = GradientDrawable().apply {
                cornerRadius = dp(24).toFloat()
                setColor(palette.gold)
            }
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setOnClickListener { onClick() }
        })
        return wrap
    }

    private fun divider(): View = View(activity).apply {
        setBackgroundColor(palette.stroke)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)))
    }

    private fun stepper(title: String, value: String, onStep: (Int) -> Unit): View {
        val wrap = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(48)
            setPadding(dp(4), dp(8), dp(4), dp(8))
        }
        row.addView(TextView(activity).apply {
            text = title
            textSize = 15f
            setTextColor(palette.text)
            
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        row.addView(stepButton("−") { onStep(-1) })
        row.addView(TextView(activity).apply {
            text = value
            textSize = 15f
            gravity = Gravity.CENTER
            setTextColor(palette.gold)
            
            width = dp(56)
        })
        row.addView(stepButton("+") { onStep(1) })
        wrap.addView(row)
        wrap.addView(divider())
        return wrap
    }

    private fun stepButton(symbol: String, onClick: () -> Unit): TextView = TextView(activity).apply {
        text = symbol
        textSize = 18f
        gravity = Gravity.CENTER
        setTextColor(palette.gold)
        
        background = GradientDrawable().apply {
            cornerRadius = dp(16).toFloat()
            setColor(0x00000000)
            setStroke(dp(1), palette.stroke)
        }
        layoutParams = LinearLayout.LayoutParams(dp(32), dp(32))
        setOnClickListener { onClick() }
    }

    private fun chip(text: String): TextView = TextView(activity).apply {
        this.text = text
        textSize = 12.5f
        gravity = Gravity.CENTER
        setTextColor(palette.text)
        
        setPadding(dp(12), dp(6), dp(12), dp(6))
        background = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(0x00000000)
            setStroke(dp(1), palette.stroke)
        }
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = dp(8) }
    }

    private fun legendRow(name: String, color: Int): View {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(6), dp(4), dp(6))
        }
        row.addView(View(activity).apply {
            layoutParams = LinearLayout.LayoutParams(dp(12), dp(12)).apply { marginEnd = dp(10) }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(color)
            }
        })
        row.addView(TextView(activity).apply {
            text = name
            textSize = 14f
            setTextColor(palette.text)
            
        })
        return row
    }

    private fun dp(value: Int): Int =
        (value * activity.resources.displayMetrics.density).toInt()
}
