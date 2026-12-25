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
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.Symbols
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
    private val onNote: () -> Unit = {},
    startTab: Int = TAB_MENU
) {

    private var tab = startTab

    /** Set once the panel's repaint function exists; the back row is built before it. */
    private var repaintRef: () -> Unit = {}

    /**
     * ارتفاع منطقة الإجراءات الحقيقي بعد الـlayout. الأول كنا بنطرح ٦٤dp ثابتة، والصفين
     * الحقيقيين بياخدوا أكتر من كده (وأكتر بكتير مع خط النظام الكبير)، فالشيت كان ممكن
     * يوصل سقفه ويتقص من تحت. القيمة دي بتتقاس مرة وبتتستخدم في سقف جسم الشيت.
     */
    private var actionsReservePx = -1

    /** صفوف الإجراءات — بتتحفظ هنا لأن `repaint` بتتعرف قبل ما الصفوف تتبني. */
    private var actionsRef: LinearLayout? = null
    /** جسم الشيت — بيتسقّف في onMeasure بتاع اللوحة عشان الصف الأخير ما يتقصش. */
    private var bodyRef: ScrollView? = null
    private var clampingBody = false

    companion object {
        const val TAB_TAFSIR = 0
        const val TAB_ASBAB = 1
        const val TAB_TRANSLATION = 2
        const val TAB_MEANINGS = 3

        /** The panel opens on its own list of sections, the way the reader expects a panel to. */
        const val TAB_MENU = -1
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
        // SPEC: the sheet is as tall as what it holds, and only reaches its 80% ceiling when
        // the commentary is long. A short menu no longer leaves a screen of empty card.
        val panel = object : LinearLayout(activity) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val cap = MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.AT_MOST)
                super.onMeasure(widthMeasureSpec, cap)
                // لو المحتوى عدّى السقف، الجسم هو اللي بيتقصّر — مش الصف الأخير.
                // (من غير ده كان «معاني الكلمات» الطويل بيمدّ الشيت ويقصّ الإجراءات من تحت.)
                if (!clampingBody && measuredHeight >= maxHeight) {
                    val bodyView = bodyRef ?: return
                    // مجموع ارتفاع كل حاجة **مش** الجسم (العنوان + الرجوع + الشيبس + الفاصل
                    // + الإجراءات). الطرح من measuredHeight كان غلط لأن measuredHeight
                    // مسقوفة أصلاً، فالمجموع بيطلع صغير والقص بيوقع على الإجراءات من تحت.
                    var others = 0
                    for (i in 0 until childCount) {
                        val child = getChildAt(i)
                        if (child === bodyView || child.visibility == View.GONE) continue
                        others += child.measuredHeight
                        val lp = child.layoutParams as? ViewGroup.MarginLayoutParams
                        if (lp != null) others += lp.topMargin + lp.bottomMargin
                    }
                    val room = (maxHeight - others).coerceAtLeast(dp(120))
                    if (bodyView.measuredHeight > room) {
                        clampingBody = true
                        bodyView.layoutParams = bodyView.layoutParams.apply { height = room }
                        super.onMeasure(widthMeasureSpec, cap)
                        clampingBody = false
                    }
                }
            }
        }.apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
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
                QuranMeta.name(surah),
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
        val back = TextView(activity).apply {
            text = activity.getString(R.string.tafsir_back_to_sections)
            textSize = 12.5f
            setTextColor(palette.gold)
            typeface = Fonts.bold(activity)
            setPadding(dp(20), dp(2), dp(20), dp(6))
            isClickable = true
            setOnClickListener { tab = TAB_MENU; repaintRef() }
        }
        panel.addView(back)

        val body = object : ScrollView(activity) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                // the list takes the room it needs, and scrolls only when it passes the cap
                // سقف مبدئي واسع؛ التضييق الحقيقي بيحصل في onMeasure بتاع اللوحة بعد ما
                // تعرف ارتفاع الإجراءات والعنوان، فاللي بيتقصّر هو الجسم مش الإجراءات.
                val cap = MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.AT_MOST)
                super.onMeasure(widthMeasureSpec, cap)
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            isFillViewport = false
        }
        bodyRef = body
        panel.addView(body)

        fun repaint() {
            repaintRef = { repaint() }
            // الصفوف ترجع للبداية مع كل تبديل تاب: الحالة المسحوبة مش بتفضل معلّقة
            actionsRef?.let { rows ->
                for (i in 0 until rows.childCount) {
                    (rows.getChildAt(i) as? android.widget.HorizontalScrollView)?.scrollTo(0, 0)
                }
            }
            // the menu's first row already names the commentary and its source: no second copy
            picker.visibility = if (tab == TAB_MENU) View.GONE else View.VISIBLE
            if (tab == TAB_MENU) {
                val menu = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(14), dp(2), dp(14), dp(8))
                }
                fun sectionRow(title: String, subtitle: String, open: () -> Unit) {
                    val rowView = LinearLayout(activity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = android.view.Gravity.CENTER_VERTICAL
                        setPadding(dp(12), dp(9), dp(12), dp(9))
                        isClickable = true
                        setOnClickListener { open() }
                    }
                    val labels = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
                    labels.addView(TextView(activity).apply {
                        text = title
                        textSize = 15.5f
                        setTextColor(palette.text)
                        typeface = Fonts.bold(activity)
                    })
                    if (subtitle.isNotBlank()) labels.addView(TextView(activity).apply {
                        text = subtitle
                        textSize = 11.5f
                        setTextColor(palette.muted)
                        Fonts.body(this, activity)
                    })
                    rowView.addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    rowView.addView(TextView(activity).apply {
                        text = "‹"
                        textSize = 20f
                        setTextColor(palette.gold)
                    })
                    menu.addView(rowView)
                }

                // Only what we actually ship: no greyed "coming soon" rows for things we lack.
                sectionRow(
                    activity.getString(R.string.tafsir_tab_tafsir),
                    com.gprayer.app.core.TafsirSources.current(activity).name
                ) { tab = TAB_TAFSIR; repaint() }
                sectionRow(
                    activity.getString(R.string.sheet_setting_translation),
                    com.gprayer.app.core.TranslationRepository.current(activity)?.nameAr.orEmpty()
                ) { tab = TAB_TRANSLATION; repaint() }
                if (com.gprayer.app.core.TafsirPack.hasAsbab(activity, surah, ayah)) {
                    sectionRow(activity.getString(R.string.tafsir_tab_asbab), "") { tab = TAB_ASBAB; repaint() }
                }
                if (com.gprayer.app.core.WordMeanings.hasAyah(activity, surah, ayah)) {
                    sectionRow(
                        com.gprayer.app.core.WordMeanings.title(activity),
                        activity.getString(R.string.word_meanings_sub)
                    ) { tab = TAB_MEANINGS; repaint() }
                }
                body.removeAllViews()
                body.addView(menu)
                return
            }

            val bodyText = when (tab) {
                TAB_ASBAB -> TafsirPack.asbab(activity, surah, ayah)
                TAB_TRANSLATION -> com.gprayer.app.core.TranslationRepository.ayah(activity, surah, ayah)
                TAB_MEANINGS -> null
                else -> TafsirPack.tafsir(activity, surah, ayah)
            }
            val column = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(20), dp(10), dp(20), dp(14))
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
            if (tab != TAB_MEANINGS) column.addView(TextView(activity).apply {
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
            // SPEC: word meanings are their own section of this panel — not a tappable word,
            // so the verse's own touch stays untouched.
            if (tab == TAB_MEANINGS) {
                val meanings = com.gprayer.app.core.WordMeanings.forAyah(activity, surah, ayah)
                if (meanings.isNotEmpty()) {
                    column.addView(TextView(activity).apply {
                        text = com.gprayer.app.core.WordMeanings.title(activity)
                        textSize = 13f
                        setTextColor(palette.gold)
                        typeface = Fonts.bold(activity)
                        setPadding(0, dp(16), 0, dp(6))
                    })
                    for (meaning in meanings) {
                        if (meaning.bookTitle.isNotBlank()) {
                            column.addView(TextView(activity).apply {
                                text = if (meaning.author.isNotBlank()) {
                                    activity.getString(R.string.word_meaning_book, meaning.bookTitle, meaning.author)
                                } else meaning.bookTitle
                                textSize = 11.5f
                                setTextColor(palette.muted)
                                setPadding(0, dp(8), 0, dp(2))
                                Fonts.body(this, activity)
                            })
                        }
                        column.addView(TextView(activity).apply {
                            text = meaning.text
                            textSize = 14f
                            setLineSpacing(dp(4).toFloat(), 1.85f)
                            setTextColor(palette.text)
                            Fonts.body(this, activity)
                        })
                    }
                    val notice = com.gprayer.app.core.WordMeanings.notice(activity)
                    if (notice.isNotBlank()) {
                        column.addView(TextView(activity).apply {
                            text = notice
                            textSize = 11f
                            setTextColor(palette.muted)
                            setPadding(0, dp(8), 0, 0)
                            Fonts.body(this, activity)
                        })
                    }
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
        tafsirTab.setOnClickListener { this.tab = TAB_TAFSIR; repaint() }
        asbabTab?.setOnClickListener { this.tab = TAB_ASBAB; repaint() }
        translationTab.setOnClickListener { this.tab = TAB_TRANSLATION; repaint() }

        // إجراءات الآية: صفين مش صف واحد. الصف الواحد كان بيسيب «بلاغة» و«التجويد» بره
        // الشاشة، والمستخدم مش مطلوب منه يخمّن إن فيه سحب. ٥ فوق و٤ تحت = الكل ظاهر
        // كامل على ٣٦٠dp، وكل صف ملفوف في سكرول كاحتياطي لو الشاشة أضيق من كده.
        val actionCells = ArrayList<View>(9)
        val actions = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(10))
            background = GradientDrawable().apply {
                setColor(palette.card)
            }
        }
        fun add(cell: View) {
            actionCells.add(cell)
        }
        add(
            action(Symbols.HEADPHONES, activity.getString(R.string.reader_action_listen)) { onListen() }
        )
        add(
            action(Symbols.EDIT_NOTE, activity.getString(R.string.reader_action_note)) { onNote() }
        )
        add(
            action(Symbols.BOOKMARK, activity.getString(R.string.reader_action_mark)) { onMark() }
        )
        add(
            action(Symbols.CONTENT_COPY, activity.getString(R.string.reader_action_copy)) { onCopy() }
        )
        add(
            action(Symbols.SHARE, activity.getString(R.string.reader_action_share)) { onShare() }
        )
        // الإعراب والبلاغة وسبب النزول والتجويد: كل سطح فيه إجراءات آية لازم يكون فيه
        // نفس الإجراءات — الشيت ده كان ناقصهم فبقوا ستة أزرار بس.
        add(
            action(Symbols.INFO, activity.getString(R.string.balloon_asbab)) {
                this.tab = TAB_ASBAB
                repaint()
            }
        )
        add(
            action(Symbols.MENU_BOOK, activity.getString(R.string.balloon_irab)) {
                AyahSourceDialog.show(activity, palette, com.gprayer.app.core.QuranSources.IRAB, surah, ayah)
            }
        )
        add(
            action(Symbols.ABC, activity.getString(R.string.balloon_balagha)) {
                AyahSourceDialog.show(activity, palette, com.gprayer.app.core.QuranSources.BALAGHA, surah, ayah)
            }
        )
        add(
            action(Symbols.PALETTE, activity.getString(R.string.drawer_tajweed)) {
                activity.openSheet(ReaderSheet.TAB_TAJWEED)
            }
        )
        add(
            action(Symbols.CLOSE, activity.getString(R.string.close)) { close() }
        )
        // الصفوف: ٥ فوق و٤ تحت، وكل صف في سكرول أفقي كاحتياطي على الشاشات الأضيق من ٣٦٠dp
        actionCells.chunked(5).forEach { chunk ->
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            chunk.forEach { row.addView(it) }
            actions.addView(android.widget.HorizontalScrollView(activity).apply {
                isHorizontalScrollBarEnabled = false
                addView(row)
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        // the hairline that separates the verse's text from its actions
        panel.addView(View(activity).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
            setBackgroundColor(palette.stroke)
        })
        actionsRef = actions
        panel.addView(actions)
        // أول ما منطقة الإجراءات تاخد ارتفاعها الحقيقي، بنستخدمه في سقف الجسم ونعيد القياس
        actions.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
            val measured = bottom - top
            if (measured > 0 && measured != actionsReservePx) {
                actionsReservePx = measured
                body.requestLayout()
            }
        }

        repaint()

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

    /**
     * SPEC: one action is an icon over its name. The name never breaks inside a word and never
     * carries an ellipsis: it comes down in size until the widest word fits its share.
     */
    private fun action(icon: Int, title: String, onClick: () -> Unit): View {
        val cell = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(2), dp(4), dp(2), dp(2))
            isClickable = true
            isFocusable = true
            contentDescription = title
            setOnClickListener { onClick() }
            // عرض ثابت للخلية: الصف بيتسحب أفقيًا بدل ما عشرة أزرار تتزاحم وتتكسر أسماؤها
            layoutParams = LinearLayout.LayoutParams(
                (activity.resources.displayMetrics.density * 64).toInt(),
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        cell.addView(TextView(activity).apply {
            text = String(Character.toChars(icon))
            typeface = Fonts.symbols(activity)
            textSize = 22f
            setTextColor(palette.gold)
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(dp(26), dp(26)))
        val name = TextView(activity).apply {
            text = title
            textSize = 11.5f
            gravity = Gravity.CENTER
            setTextColor(palette.gold)
            maxLines = 1
            setPadding(0, dp(4), 0, 0)
            Fonts.body(this, activity)
            breakStrategy = android.text.Layout.BREAK_STRATEGY_SIMPLE
            hyphenationFrequency = android.text.Layout.HYPHENATION_FREQUENCY_NONE
        }
        cell.addView(name)
        // once the row knows its width, bring the name down until its widest word fits
        cell.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val inner = cell.width - cell.paddingStart - cell.paddingEnd
            if (inner <= 0) return@addOnLayoutChangeListener
            var guard = 0
            while (guard++ < 40) {
                val widest = name.text.split(' ').maxOfOrNull { name.paint.measureText(it) } ?: 0f
                if (widest <= inner) break
                name.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, name.textSize * 0.94f)
            }
        }
        return cell
    }

    private fun close() {
        activity.closeTafsir()
    }
}
