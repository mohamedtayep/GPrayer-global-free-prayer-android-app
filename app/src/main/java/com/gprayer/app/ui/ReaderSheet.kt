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

        column.addView(stepper(
            activity.getString(R.string.sheet_setting_size),
            Digits.of((Prefs.quranTextScale * 100).toInt()) + "%"
        ) { delta ->
            Prefs.quranTextScale = Prefs.quranTextScale + delta * Prefs.QURAN_SCALE_STEP
            activity.reloadPage()
            // The page grows, but the number beside it is drawn by this sheet: without this the
            // label sat at 100% while the text changed under it.
            activity.rebuildSheet()
        })

        // SPEC: the user's decision (19 Dec) - the translation is a reading setting, so it
        // lives here: a switch, and the language under it. Off is a choice of its own.
        column.addView(translationRow())

        // SPEC: continuous reading and the automatic scroll are one thing, so they are one row:
        // on or off, and how fast it moves (1-10). The page still turns by hand when it is off.
        column.addView(scrollRow())
        column.addView(autoReadRow())

        column.addView(row(
            activity.getString(R.string.sheet_setting_two_page),
            activity.getString(if (Prefs.quranTwoPage) R.string.on else R.string.off)
        ) {
            Prefs.quranTwoPage = !Prefs.quranTwoPage
            activity.reloadPage()
            activity.rebuildSheet()
        })

        return column
    }

    /**
     * SPEC: the user's decision (20 Dec) - the page reads in three ways, and the row is the three
     * of them: the Arabic alone, the translation alone, or both together. The same three stand at
     * the top of the language list the globe opens, and both write the same setting.
     */
    private fun translationRow(): View {
        val wrap = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(8))
        }
        val mode = com.gprayer.app.core.TranslationMode.of(activity)
        val labels = com.gprayer.app.core.TranslationMode.labels(activity)
        val segmented = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            minimumHeight = dp(52)
            setPadding(dp(5), dp(5), dp(5), dp(5))
            background = card()
        }
        for (i in labels.indices) {
            val chosen = i == mode
            segmented.addView(TextView(activity).apply {
                text = labels[i]
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(if (chosen) palette.bg else palette.muted)
                Fonts.body(this, activity)
                if (chosen) {
                    background = GradientDrawable().apply {
                        cornerRadius = dp(11).toFloat()
                        setColor(palette.gold)
                    }
                }
                isClickable = true
                setOnClickListener {
                    com.gprayer.app.core.TranslationMode.set(activity, i)
                    activity.reloadPage()
                    activity.rebuildSheet()
                }
                layoutParams = LinearLayout.LayoutParams(0, dp(42), 1f)
            })
        }
        wrap.addView(segmented)
        val language = com.gprayer.app.core.TranslationRepository.current(activity)?.nameAr
            ?: activity.getString(R.string.translation_none)
        wrap.addView(row(
            activity.getString(R.string.sheet_setting_translation_language),
            language
        ) { activity.showTranslationPicker() })
        return wrap
    }

    /**
     * One row for the page's own layout: continuous scrolling, or one page at a time. The
     * automatic reading and its speed are the row below.
     */
    private fun scrollRow(): View {
        val wrap = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(4), dp(14), dp(4))
            minimumHeight = dp(52)
            background = card()
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).also { it.bottomMargin = dp(8) }
        }
        val label = TextView(activity).apply {
            text = activity.getString(R.string.sheet_setting_continuous)
            textSize = 15f
            setTextColor(if (Prefs.quranContinuous) palette.text else palette.muted)
            Fonts.body(this, activity)
        }
        wrap.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        // SPEC: an explicit on/off switch; the speed stepper appears only while it is on.
        val toggle = com.gprayer.app.ui.views.LampSwitchView(activity).apply {
            isChecked = Prefs.quranContinuous
            onColor = palette.gold
            offColor = palette.muted
            ringColor = palette.stroke
            onToggle = { on ->
                Prefs.quranContinuous = on
                if (!on) activity.stopAutoScroll()
                activity.reloadPage()
                activity.rebuildSheet()
            }
        }
        wrap.addView(toggle, LinearLayout.LayoutParams(dp(44), dp(44)))
        return wrap
    }

    /**
     * The reading that moves by itself: the switch turns the text into a slow, steady read and
     * the stepper beside it sets how fast it goes from ١ to ١٠. A touch on the page stops it.
     * The engine was in the reader all along, but nothing turned it on after the settings rows
     * were removed, so the switch here is the one that starts it.
     */
    private fun autoReadRow(): View {
        val wrap = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = card()
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).also { it.bottomMargin = dp(8) }
        }
        val head = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(4), dp(14), dp(4))
            minimumHeight = dp(52)
        }
        wrap.addView(head)
        val running = activity.isAutoScrolling()
        val label = TextView(activity).apply {
            text = activity.getString(R.string.sheet_setting_auto_read)
            textSize = 15f
            setTextColor(if (running) palette.text else palette.muted)
            Fonts.body(this, activity)
        }
        head.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val toggle = com.gprayer.app.ui.views.LampSwitchView(activity).apply {
            isChecked = running
            onColor = palette.gold
            offColor = palette.muted
            ringColor = palette.stroke
            onToggle = { on ->
                if (on != activity.isAutoScrolling()) activity.toggleAutoScroll()
                activity.rebuildSheet()
            }
        }
        head.addView(toggle, LinearLayout.LayoutParams(dp(44), dp(44)))

        val value = TextView(activity).apply {
            text = Digits.of(Prefs.quranAutoScroll)
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(palette.gold)
            Fonts.body(this, activity, isBold = true)
        }
        head.addView(value, LinearLayout.LayoutParams(dp(34), ViewGroup.LayoutParams.WRAP_CONTENT))

        // SPEC: the user's decision (20 Dec) - the speed is a slider, not a pair of buttons: the
        // finger sets it and the strip follows at once. The sheet is not rebuilt under the finger,
        // so the slider keeps its place while it is dragged.
        val slider = android.widget.SeekBar(activity).apply {
            max = 9
            progress = (Prefs.quranAutoScroll - 1).coerceIn(0, 9)
            progressTintList = android.content.res.ColorStateList.valueOf(palette.gold)
            thumbTintList = android.content.res.ColorStateList.valueOf(palette.gold)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(palette.stroke)
            setPadding(dp(14), 0, dp(14), dp(4))
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: android.widget.SeekBar, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val level = (progress + 1).coerceIn(1, 10)
                    value.text = Digits.of(level)
                    activity.setAutoScrollSpeed(level)
                }
                override fun onStartTrackingTouch(bar: android.widget.SeekBar) { }
                override fun onStopTrackingTouch(bar: android.widget.SeekBar) { }
            })
        }
        wrap.addView(slider, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        return wrap
    }

    // ---------------------------------------------------------------- tajweed

    private fun tajweedBody(): View {
        val column = column()
        column.addView(row(
            activity.getString(R.string.sheet_tajweed_switch),
            activity.getString(if (Prefs.tajweed) R.string.on else R.string.off)
        ) {
            Prefs.tajweed = !Prefs.tajweed
            activity.reloadPage()
            activity.rebuildSheet()
        })
        column.addView(section(activity.getString(R.string.sheet_tajweed_rules)))
        // SPEC: tokens.json → reader.tajweed.rules; the six rules the pack carries. The dot is
        // the colour the page is actually drawn with - TajweedColors holds the dark values and
        // the light ones checked against the day paper, so the legend cannot drift from the page.
        val rules = listOf(
            R.string.tajweed_madd to com.gprayer.app.core.TajweedColors.MADD,
            R.string.tajweed_ghunna to com.gprayer.app.core.TajweedColors.GHUNNAH,
            R.string.tajweed_qalqala to com.gprayer.app.core.TajweedColors.QALQALAH,
            R.string.tajweed_ikhfa to com.gprayer.app.core.TajweedColors.IKHFA,
            R.string.tajweed_idgham to com.gprayer.app.core.TajweedColors.IDGHAM,
            R.string.tajweed_iqlab to com.gprayer.app.core.TajweedColors.IQLAB
        )
        for ((name, category) in rules) {
            val color = com.gprayer.app.core.TajweedColors.colorFor(category, palette.night) ?: palette.text
            column.addView(legendRow(activity.getString(name), color))
        }
        column.addView(note(activity.getString(R.string.sheet_tajweed_note)))
        return column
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

        val head = column()
        head.addView(section(activity.getString(R.string.sheet_tab_listen)))
        head.addView(row(
            activity.getString(R.string.listen_reciter),
            reciter.arabic
        ) {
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
        head.addView(info(activity.getString(R.string.listen_surah, QuranMeta.name(surah), Digits.of(ayah))))
        head.addView(info(
            when {
                !available -> activity.getString(R.string.listen_unavailable)
                downloaded -> activity.getString(R.string.listen_downloaded, formatSize(size))
                else -> activity.getString(R.string.listen_not_downloaded)
            }
        ))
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
        val column = column()
        val items = HifzPrefs.items(activity)
        val due = HifzPrefs.dueToday(activity).size
        column.addView(section(activity.getString(R.string.sheet_tab_hifz)))
        column.addView(info(activity.getString(R.string.sheet_hifz_items, Digits.of(items.size))))
        column.addView(info(activity.getString(R.string.sheet_hifz_due, Digits.of(due))))
        column.addView(info(
            activity.getString(R.string.sheet_hifz_solid, Digits.of(HifzPrefs.solidPercent(activity)) + "%")
        ))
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
        val column = column()
        val plan = KhatmaScheduler.plan(activity)
        column.addView(section(activity.getString(R.string.sheet_tab_khatma)))
        column.addView(info(activity.getString(
            R.string.sheet_khatma_progress,
            Digits.of(plan.done),
            Digits.of(KhatmaScheduler.TOTAL)
        )))
        column.addView(info(activity.getString(
            R.string.sheet_khatma_today,
            Digits.of(KhatmaScheduler.dailyAyahs(activity))
        )))
        column.addView(info(activity.getString(
            R.string.sheet_khatma_left,
            Digits.of(KhatmaScheduler.daysLeft(activity))
        )))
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
        // SPEC: the user's decision (20 Dec) - the page is saved on its own, from the panel that
        // lists the marks, without a verse having to be picked first.
        val pageNumber = activity.currentPageNumber()
        head.addView(row(
            activity.getString(
                if (ReadingHistory.hasPageBookmark(activity, pageNumber)) R.string.sheet_marks_page_remove
                else R.string.sheet_marks_page_save,
                Digits.of(pageNumber)
            ),
            ""
        ) {
            val saved = ReadingHistory.togglePageBookmark(activity, pageNumber)
            Toast.makeText(
                activity,
                if (saved) R.string.bookmark_saved else R.string.index_mark_removed,
                Toast.LENGTH_SHORT
            ).show()
            activity.rebuildSheet()
        })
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

        head.addView(row(
            activity.getString(if (existing == null) R.string.sheet_marks_save else R.string.sheet_marks_update),
            ""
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
        val pages = ReadingHistory.pageBookmarks(activity)
        if (marks.isEmpty() && pages.isEmpty()) {
            outer.addView(note(activity.getString(R.string.sheet_marks_empty)))
        } else {
            val list = column()
            if (marks.isNotEmpty()) {
                list.addView(section(activity.getString(R.string.sheet_marks_list)))
                for (mark in marks) {
                    list.addView(markRow(mark))
                }
            }
            if (pages.isNotEmpty()) {
                list.addView(section(activity.getString(R.string.sheet_marks_pages)))
                for (bookmark in pages) {
                    list.addView(pageRow(bookmark))
                }
            }
            val scroller = ScrollView(activity)
            scroller.addView(list)
            outer.addView(scroller, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            ))
        }
        return outer
    }

    /** One saved page: its number, the way back to it, and a long press that takes it off. */
    private fun pageRow(bookmark: com.gprayer.app.core.PageBookmark): View {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(10))
            setOnClickListener { activity.goToPage(bookmark.page) }
            setOnLongClickListener {
                android.app.AlertDialog.Builder(activity)
                    .setMessage(R.string.bookmark_remove_confirm)
                    .setPositiveButton(R.string.bookmark_remove) { _, _ ->
                        com.gprayer.app.core.ReadingHistory.removePageBookmark(activity, bookmark.page)
                        android.widget.Toast.makeText(
                            activity, R.string.index_mark_removed, android.widget.Toast.LENGTH_SHORT
                        ).show()
                        activity.rebuildSheet()
                    }
                    .setNegativeButton(R.string.close, null)
                    .show()
                true
            }
        }
        row.addView(View(activity).apply {
            layoutParams = LinearLayout.LayoutParams(dp(10), dp(10)).apply { marginEnd = dp(10) }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(palette.gold)
            }
        })
        row.addView(TextView(activity).apply {
            text = activity.getString(R.string.sheet_marks_page_item, Digits.of(bookmark.page))
            textSize = 14f
            setTextColor(palette.text)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        return row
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


    /** SPEC: the user's decision (19 Dec) - every setting sits in its own card, gold on dark. */
    private fun card(): android.graphics.drawable.GradientDrawable =
        android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(palette.card)
            setStroke(dp(1), palette.stroke)
        }
    private fun column(): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(18), dp(4), dp(18), dp(18))
    }

    private fun section(title: String): TextView = TextView(activity).apply {
        text = title
        textSize = 13f
        letterSpacing = 0.04f
        setTextColor(palette.gold)
        typeface = Fonts.bold(activity)
        setPadding(dp(2), dp(16), dp(2), dp(8))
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
     * One line of the settings table: the name in its own column, the value in a column of fixed
     * width so every value starts at the same place, and a hairline under the row.
     */
    private fun row(title: String, value: String, onClick: () -> Unit): View {
        val wrap = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(8))
        }
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(52)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = card()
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

    private fun divider(): View = View(activity).apply {
        setBackgroundColor(palette.stroke)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)))
    }

    private fun stepper(title: String, value: String, onStep: (Int) -> Unit): View {
        val wrap = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(8))
        }
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(52)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = card()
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
