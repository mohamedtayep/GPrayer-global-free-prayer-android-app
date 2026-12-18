package com.gprayer.app.ui

import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.TafsirPack

/**
 * SPEC: the tafsir sheet — one sheet, two tabs (commentary / occasion of revelation), the
 * occasion tab only for the verses that have one. The credit line at the foot is part of the
 * licence, not decoration.
 */
internal class TafsirSheet(
    private val activity: QuranReaderActivity,
    private val palette: Palette,
    private val surah: Int,
    private val ayah: Int,
    private val onCopy: () -> Unit,
    private val onShare: () -> Unit,
    private val onMark: () -> Unit = {},
    private val onListen: () -> Unit = {},
    private val onNote: () -> Unit = {}
) {

    private var tab = TAB_TAFSIR

    companion object {
        const val TAB_TAFSIR = 0
        const val TAB_ASBAB = 1
        const val TAB_TRANSLATION = 2
        const val TAG = "tafsir_sheet"

        /** Room left under the text so the last line never hides behind the buttons. */
        private const val ACTION_ROW_HEIGHT = 64
    }

    private fun dp(value: Int): Int = (value * activity.resources.displayMetrics.density).toInt()

    fun build(): View {
        val scrim = View(activity).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(if (palette.night) 0x94000000.toInt() else 0x47000000.toInt())
            setOnClickListener { close() }
        }
        val maxHeight = (activity.resources.displayMetrics.heightPixels * 0.8f).toInt()
        val panel = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                maxHeight,
                Gravity.BOTTOM
            )
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(palette.card)
                setStroke(dp(1), palette.stroke)
            }
        }

        panel.addView(View(activity).apply {
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = dp(8)
            }
            background = GradientDrawable().apply {
                cornerRadius = dp(2).toFloat()
                setColor(palette.muted)
            }
        })

        panel.addView(TextView(activity).apply {
            text = activity.getString(
                R.string.tafsir_title,
                QuranMeta.names[surah - 1],
                Digits.of(ayah)
            )
            textSize = 17f
            setTextColor(palette.gold)
            typeface = Fonts.bold(activity)
            setPadding(dp(20), dp(10), dp(20), dp(6))
        })

        // SPEC: the commentary is chosen here. With one bundled source this is a short list,
        // and anything not on the device is shown greyed rather than silently substituted.
        val picker = TextView(activity).apply {
            val current = com.gprayer.app.core.TafsirSources.current(activity)
            text = activity.getString(R.string.tafsir_pick, current.name)
            textSize = 12.5f
            setTextColor(palette.gold)
            typeface = Fonts.bold(activity)
            setPadding(dp(20), 0, dp(20), dp(8))
            isClickable = true
            setOnClickListener {
                val sources = com.gprayer.app.core.TafsirSources.all()
                val labels = sources.map {
                    if (it.available) it.name else activity.getString(R.string.tafsir_not_bundled, it.name)
                }.toTypedArray()
                androidx.appcompat.app.AlertDialog.Builder(activity)
                    .setTitle(R.string.tafsir_pick_title)
                    .setItems(labels) { _, which ->
                        val source = sources[which]
                        if (source.available) {
                            com.gprayer.app.core.TafsirSources.select(activity, source.key)
                            text = activity.getString(R.string.tafsir_pick, source.name)
                        } else {
                            android.widget.Toast.makeText(activity, R.string.tafsir_not_bundled_toast, android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                    .setNegativeButton(R.string.close, null)
                    .show()
            }
        }
        panel.addView(picker)

        val hasAsbab = TafsirPack.hasAsbab(activity, surah, ayah)
        val tabs = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(16), 0, dp(16), 0)
        }
        val tafsirTab = tabLabel(activity.getString(R.string.tafsir_tab_tafsir)).apply { tag = "tab_tafsir" }
        tabs.addView(tafsirTab)
        val asbabTab = if (hasAsbab) tabLabel(activity.getString(R.string.tafsir_tab_asbab)).apply { tag = "tab_asbab" } else null
        asbabTab?.let { tabs.addView(it) }
        // SPEC: the translation is its own tab beside the commentary — the same verse, and
        // never mixed into the Arabic tafsir.
        val translationTab = tabLabel(activity.getString(R.string.tafsir_tab_translation)).apply { tag = "tab_translation" }
        tabs.addView(translationTab)
        panel.addView(tabs)

        val body = ScrollView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            isFillViewport = true
        }
        panel.addView(body)

        fun paint() {
            val bodyText = when (tab) {
                TAB_ASBAB -> TafsirPack.asbab(activity, surah, ayah)
                TAB_TRANSLATION -> com.gprayer.app.core.TranslationRepository.ayah(activity, surah, ayah)
                else -> TafsirPack.tafsir(activity, surah, ayah)
            }
            val column = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(20), dp(10), dp(20), dp(14) + ACTION_ROW_HEIGHT)
            }
            if (tab == TAB_ASBAB) {
                column.addView(TextView(activity).apply {
                    text = activity.getString(R.string.tafsir_asbab_heading, Digits.of(ayah))
                    textSize = 13f
                    setTextColor(palette.gold)
                    typeface = Fonts.bold(activity)
                    setPadding(0, 0, 0, dp(6))
                })
            }
            column.addView(TextView(activity).apply {
                text = bodyText ?: activity.getString(R.string.tafsir_empty)
                textSize = if (tab == TAB_TRANSLATION) 14f else 15f
                setLineSpacing(dp(4).toFloat(), if (tab == TAB_TRANSLATION) 1.6f else 1.95f)
                setTextColor(palette.text)
                if (tab == TAB_TRANSLATION) textDirection = View.TEXT_DIRECTION_LTR
                Fonts.body(this, activity)
            })
            // SPEC: the occasion of revelation belongs to the same verse, so it is shown with
            // the commentary instead of hiding behind a tab the reader may never open.
            if (tab == TAB_TAFSIR) {
                val occasion = TafsirPack.asbab(activity, surah, ayah)
                if (!occasion.isNullOrBlank()) {
                    column.addView(TextView(activity).apply {
                        text = activity.getString(R.string.tafsir_tab_asbab)
                        textSize = 13f
                        setTextColor(palette.gold)
                        typeface = Fonts.bold(activity)
                        setPadding(0, dp(14), 0, dp(6))
                    })
                    column.addView(TextView(activity).apply {
                        text = occasion
                        textSize = 14f
                        setLineSpacing(dp(4).toFloat(), 1.9f)
                        setTextColor(palette.text)
                        Fonts.body(this, activity)
                    })
                }
            }
            if (tab == TAB_TAFSIR) {
                val note = com.gprayer.app.core.AyahNotes.get(activity, surah, ayah)
                if (!note.isNullOrBlank()) {
                    column.addView(TextView(activity).apply {
                        text = activity.getString(R.string.ayah_note_heading)
                        textSize = 13f
                        setTextColor(palette.gold)
                        typeface = Fonts.bold(activity)
                        setPadding(0, dp(14), 0, dp(6))
                    })
                    column.addView(TextView(activity).apply {
                        text = note
                        textSize = 14f
                        setLineSpacing(dp(4).toFloat(), 1.8f)
                        setTextColor(palette.text)
                        Fonts.body(this, activity)
                    })
                }
            }
            if (tab == TAB_TRANSLATION) {
                column.addView(TextView(activity).apply {
                    text = com.gprayer.app.core.TranslationRepository.credit(activity)
                    textSize = 11f
                    setTextColor(palette.muted)
                    textDirection = View.TEXT_DIRECTION_LTR
                    setPadding(0, dp(8), 0, 0)
                    Fonts.body(this, activity)
                })
            }
            column.addView(footer())
            body.removeAllViews()
            body.addView(column)
            paintTabs(tafsirTab, asbabTab, translationTab, tab)
        }
        tafsirTab.setOnClickListener { this.tab = TAB_TAFSIR; paint() }
        asbabTab?.setOnClickListener { this.tab = TAB_ASBAB; paint() }
        translationTab.setOnClickListener { this.tab = TAB_TRANSLATION; paint() }

        val actions = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12), dp(4), dp(12), dp(10))
        }
        // SPEC: one panel per verse — commentary, occasion, mark and listening all act on the
        // same surah and ayah, so the reader never has to leave the verse to use them.
        actions.addView(action(activity.getString(R.string.reader_action_listen)) { onListen() })
        actions.addView(action(activity.getString(R.string.reader_action_note)) { onNote() })
        actions.addView(action(activity.getString(R.string.reader_action_mark)) { onMark() })
        actions.addView(action(activity.getString(R.string.reader_action_copy)) { onCopy() })
        actions.addView(action(activity.getString(R.string.reader_action_share)) { onShare() })
        actions.addView(action(activity.getString(R.string.close)) { close() })
        panel.addView(actions)

        paint()

        val overlay = FrameLayout(activity).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            tag = TAG
        }
        overlay.addView(scrim)
        overlay.addView(panel)
        return overlay
    }

    private fun footer(): View {
        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(14), 0, 0)
        }
        column.addView(View(activity).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
            setBackgroundColor(palette.stroke)
        })
        column.addView(TextView(activity).apply {
            text = activity.getString(
                if (tab == TAB_ASBAB) R.string.tafsir_credit_asbab else R.string.tafsir_credit_tafsir
            )
            textSize = 11f
            setTextColor(palette.muted)
            Fonts.body(this, activity)
            setPadding(0, dp(8), 0, 0)
        })
        // The licence requires the encyclopaedia's name and the dump date, in Latin, LTR.
        column.addView(TextView(activity).apply {
            text = activity.getString(R.string.tafsir_credit_source_ar)
            textSize = 11f
            setTextColor(palette.muted)
            Fonts.body(this, activity)
            setPadding(0, dp(2), 0, 0)
        })
        column.addView(TextView(activity).apply {
            text = TafsirPack.CREDIT_LATIN
            textSize = 11f
            setTextColor(palette.muted)
            Fonts.body(this, activity)
            textDirection = View.TEXT_DIRECTION_LTR
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            setPadding(0, dp(2), 0, 0)
        })
        return column
    }

    private fun tabLabel(title: String): TextView = TextView(activity).apply {
        text = title
        textSize = 12.5f
        gravity = Gravity.CENTER
        setPadding(dp(4), dp(10), dp(4), dp(8))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = dp(22) }
    }

    private fun paintTabs(tafsirTab: TextView, asbabTab: TextView?, translationTab: TextView?, selected: Int = tab) {
        for ((view, index) in listOfNotNull(
            tafsirTab to TAB_TAFSIR,
            asbabTab?.let { it to TAB_ASBAB },
            translationTab?.let { it to TAB_TRANSLATION }
        )) {
            val active = index == selected
            view.setTextColor(if (active) palette.gold else palette.muted)
            view.typeface = if (active) Fonts.bold(activity) else Fonts.regular(activity)
            view.background = GradientDrawable().apply {
                setColor(0x00000000)
                if (active) {
                    setStroke(0, 0)
                }
            }
        }
    }

    private fun action(title: String, onClick: () -> Unit): TextView = TextView(activity).apply {
        text = title
        textSize = 13f
        gravity = Gravity.CENTER
        setTextColor(palette.gold)
        typeface = Fonts.bold(activity)
        setPadding(dp(12), dp(8), dp(12), dp(8))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = dp(8) }
        setOnClickListener { onClick() }
    }

    private fun close() {
        activity.closeTafsir()
    }
}
