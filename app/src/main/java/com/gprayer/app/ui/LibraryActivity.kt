package com.gprayer.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.AdhkarRepository
import com.gprayer.app.core.AppIndex
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.HadithCollection
import com.gprayer.app.core.HadithRepository
import com.gprayer.app.core.Palette
import com.gprayer.app.core.RecentLog
import com.gprayer.app.core.SunnahContent

/**
 * The library — design v19 screen 04.
 *
 * Five flat lines, one per kind of content, each opening its own page: the book, the
 * hadith collections, the remembrances, the names and the on-device times. No cards,
 * no grids; every line is a 56dp row with a 1dp rule under it, exactly as the design.
 */
class LibraryActivity : BaseActivity(), BottomNav.Tabbed {

    /** الشاشة بتعلن تابها بنفسها؛ البار بيقرأ منها مش بيحسبه */
    override val tab = BottomNav.LIBRARY


    private enum class Mode { HOME, BOOKS, CHAPTERS, ADHKAR, SUNNAH, TOOLS }

    private lateinit var palette: Palette
    private lateinit var container: LinearLayout
    private lateinit var scroller: android.widget.ScrollView
    // بند ٢٦ (3.0.0): عناوين الأقسام بتفضل ظاهرة أثناء التمرير
    private val sectionHeads = mutableListOf<TextView>()
    private lateinit var screenTitle: TextView
    private lateinit var screenSub: TextView
    private var mode = Mode.HOME
    private var openCollection: String? = null

    private val sunanKeys = listOf("abudawud", "tirmidhi", "nasai", "ibnmajah")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_library)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        container = findViewById(R.id.libraryContainer)
        scroller = findViewById(R.id.libraryScroll)
        scroller.setOnScrollChangeListener { _, _, y, _, _ -> pinSections(y) }
        findViewById<android.widget.ImageButton>(R.id.libHome).apply {
            setColorFilter(palette.gold)
            setOnClickListener {
                startActivity(
                    android.content.Intent(this@LibraryActivity, MainActivity::class.java)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
                )
            }
        }
        screenTitle = findViewById(R.id.screenTitle)
        screenSub = findViewById(R.id.screenSub)
        Fonts.headline(screenTitle, this)
        Fonts.body(screenSub, this)
        findViewById<com.gprayer.app.ui.views.BottomTabsView>(R.id.bottomTabs)?.show(BottomNav.LIBRARY)
        build()
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    /** بند ٢٥ (3.0.0): شبكة واحدة — ٣ في السطر على التليفون و٤ على التابلت، في كل قسم */
    private fun columns(): Int = if (resources.configuration.screenWidthDp >= 600) 4 else 3


    // ------------------------------------------------------------------ the library grid

    // المكتبة عربية بالكامل بقرار محمد: العناوين وأسماء الكتب عربية مهما كانت لغة الجهاز
    // عيب محمد (٢٨ ديسمبر): «اللغة بتتغير وفيه حاجات مش بتتغير» — الدالة دي كانت بترجّع
    // العربي دايمًا، فكل عنوان مجموعة وكل كارت في المكتبة كان عربي مهما كانت اللغة.
    private fun text(ar: String, en: String): String =
        if (com.gprayer.app.core.Texts.isArabic()) ar else en

    /** One search field over the whole library. */
    private fun searchField() {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(14f).toFloat()
                setColor(palette.card)
                setStroke(Math.max(1, dp(1f)), palette.stroke)
            }
            isClickable = true
            setOnClickListener { startActivity(Intent(this@LibraryActivity, UnifiedSearchActivity::class.java)) }
        }
        wrap.addView(android.widget.ImageView(this).apply {
            setImageResource(R.drawable.ds_search)
            setColorFilter(palette.muted)
        }, LinearLayout.LayoutParams(dp(18f), dp(18f)).apply { marginEnd = dp(10f) })
        wrap.addView(TextView(this).apply {
            text = getString(R.string.lib_search_hint)
            textSize = 14f
            setTextColor(palette.muted)
            Fonts.body(this, this@LibraryActivity)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        container.addView(wrap, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            marginStart = dp(12f); marginEnd = dp(12f); topMargin = dp(6f); bottomMargin = dp(4f)
        })
    }

    /** A group: its coloured title, then its cards three to a row. */
    private fun group(titleAr: String, titleEn: String, vararg cards: Pair<Triple<Int, Int, () -> Unit>, String>) {
        val head = TextView(this).apply {
            // بند ٢٧ (3.0.0): سطر صغير جنب عنوان القسم — عدد العناصر
            text = text(titleAr, titleEn) + "  ·  " +
                com.gprayer.app.core.Digits.of(cards.size.toString()) + " " + getString(R.string.lib_items_count)
            textSize = 12.5f
            // بند ٤ و٢٤ (3.0.0): عنوان القسم بلون واحد هادي — مفيش لون لكل قسم
            setTextColor(palette.muted)
            setPadding(dp(16f), dp(10f), dp(16f), dp(6f))
            Fonts.body(this, this@LibraryActivity, isBold = true)
            // خلفية بلون الشاشة: العنوان لما يثبت فوق المحتوى مايتشافش من وراه حاجة
            setBackgroundColor(palette.bg)
        }
        container.addView(head)
        sectionHeads.add(head)
        // بند ٢٥ (3.0.0): شبكة واحدة لكل الأقسام. قسم مابيكمّلش السطر الأخير بيتوسّط،
        // فمفيش صف بيطلع فيه كارت واحد على الحافة. (جرّبت تقسيم ٢+٢: بيسيب فراغ كبير
        // على جنب الصف وبيخلّي مقاسات الكروت مختلفة، فالمتوسّط أنضف.)
        val chunks = cards.toList().chunked(columns())
        for (chunk in chunks) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(dp(10f), 0, dp(10f), dp(10f))
            }
            val gap = dp(6f)
            // الصف الأخير الناقص بيتوسّط: فراغات متساوية قبله وبعده، فالكروت تحافظ على
            // نفس مقاس شبكة الخمسة ولا يوجد حافة مقطوعة على اليمين
            val missing = columns() - chunk.size
            repeat(missing / 2) {
                row.addView(View(this), LinearLayout.LayoutParams(0, 0).apply { weight = 1f })
            }
            for ((index, card) in chunk.withIndex()) {
                val cell = FrameLayout(this)
                val view = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    isClickable = true
                    isFocusable = true
                    background = android.graphics.drawable.GradientDrawable().apply {
                        cornerRadius = dp(14f).toFloat()
                        setColor(palette.card)
                        setStroke(Math.max(1, dp(1f)), palette.stroke)
                    }
                    setOnClickListener { card.first.third() }
                }
                // بند ٤ و٥ (3.0.0): دايرة السطح المرتفع، والأيقونة بالذهبي — لون واحد للقسم كله
                val circle = FrameLayout(this).apply {
                    background = android.graphics.drawable.GradientDrawable().apply {
                        shape = android.graphics.drawable.GradientDrawable.OVAL
                        setColor(palette.surface3)
                    }
                }
                circle.addView(android.widget.ImageView(this).apply {
                    setImageResource(card.first.first)
                    setColorFilter(palette.gold)
                }, FrameLayout.LayoutParams(dp(16f), dp(16f), Gravity.CENTER))
                view.addView(circle, LinearLayout.LayoutParams(dp(30f), dp(30f)).apply { bottomMargin = dp(4f) })
                val label = TextView(this).apply {
                    text = text(card.second, card.second)
                    gravity = Gravity.CENTER
                    setTextColor(palette.text)
                    maxLines = 2
                    // عيب محمد (٢٨ ديسمبر): «Memorization» كانت بتتكسر في نص الكلمة
                    // («Memoratio / n»). التقسيم المتوازن + عدم كسر الكلمة.
                    breakStrategy = android.graphics.text.LineBreaker.BREAK_STRATEGY_BALANCED
                    hyphenationFrequency = android.text.Layout.HYPHENATION_FREQUENCY_NONE
                    ellipsize = null
                    includeFontPadding = false
                    setPadding(dp(6f), 0, dp(6f), dp(6f))
                    Fonts.body(this, this@LibraryActivity, isBold = true)
                }
                // عيب جولة اللغات (٣٠ ديسمبر): الفرنسي كان بيطلع «Les Quatre Hadiths de Nawa…»
                // و«Télécharg/ements». الملاءمة بقت بالحساب: الحجم ينزل لحد ما **أطول كلمة**
                // تدخل عرض السطر والنص كله يدخل في سطرين — من غير قص ومن غير كسر كلمة.
                cardLabels.add(label)
                label.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fitCardLabels() }
                view.addView(label)
                cell.addView(view, FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                ))
                row.addView(cell, LinearLayout.LayoutParams(0, dp(82f)).apply {
                    weight = 1f
                    if (index < chunk.size - 1) marginEnd = gap
                })
            }
            for (i in 0 until (missing - missing / 2)) {
                row.addView(View(this), LinearLayout.LayoutParams(0, 0).apply { weight = 1f })
            }
            container.addView(row)
        }
    }

    /** A hadith book as a card: it opens that collection's chapters. */
    private fun hadithCard(key: String, ar: String, en: String): Pair<Triple<Int, Int, () -> Unit>, String> =
        Triple(R.drawable.ds_hadith, 0) {
            openCollection = key
            mode = Mode.CHAPTERS
            build()
        } to text(ar, en)

    // ------------------------------------------------------------------ rows

    /** A heading above a group of cards. */
    private fun sectionTitle(titleRes: Int) {
        val title = TextView(this).apply {
            text = getString(titleRes)
            textSize = 12.5f
            setTextColor(palette.gold)
            // إيقاع رأسي واحد: ١٦ فوق العنوان و٨ تحته، فالمسافات بين الصفوف والأقسام متساوية
            setPadding(dp(16f), dp(10f), dp(16f), dp(6f))
            Fonts.body(this, this@LibraryActivity, isBold = true)
            setBackgroundColor(palette.bg)
        }
        container.addView(title)
        sectionHeads.add(title)
    }

    /**
     * بند ٢٦ (3.0.0): عنوان القسم يفضل ظاهر أثناء التمرير.
     * مفيش RecyclerView هنا — الشاشة LinearLayout جوه ScrollView، فالعنوان اللي عدّينا عليه
     * بيتزح لقمة الشاشة بـ translationY، والعنوان اللي بعده بيدفعه لفوق بالتدريج.
     */
    private fun pinSections(y: Int) {
        if (sectionHeads.isEmpty()) return
        var active: TextView? = null
        for (h in sectionHeads) {
            if (h.top <= y) active = h else break
        }
        for ((i, h) in sectionHeads.withIndex()) {
            var shift = 0
            if (h === active) {
                shift = y - h.top
                val next = sectionHeads.getOrNull(i + 1)
                if (next != null) {
                    val room = next.top - h.height - h.top
                    if (shift > room) shift = room.coerceAtLeast(0)
                }
            }
            if (h.translationY != shift.toFloat()) h.translationY = shift.toFloat()
            h.translationZ = if (h === active) dp(4f).toFloat() else 0f
        }
    }

    /** Square cards, three to a row: the icon above, the name under it. */
    private fun cardRow(vararg cards: Triple<Int, Int, () -> Unit>) {
        // أكتر من ٣ كروت في الصف بتتقسم: صف ٤ كروت كان بيعمل كروت أضيق من الباقي
        if (cards.size > 3) {
            for (chunk in cards.toList().chunked(3)) {
                cardRow(*chunk.toTypedArray())
            }
            return
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(10f), 0, dp(10f), dp(10f))
        }
        val gap = dp(8f).toInt()
        // Three equal columns, laid out by weight instead of a measured side: a side computed
        // from displayMetrics came out a few pixels too wide on a real phone, and the leftmost
        // card of every three-card row was cut at the edge. A weighted column can never overflow
        // the row, whatever the screen says its width is.
        // عيب محمد (٢٨ ديسمبر): «خانتين فاضيتين في صفين». الصف اللي فيه كارتين كان بيسيب
        // الخانة التالتة فاضية. دلوقتي الكروت بتملأ الصف: ٣ كروت = تلت، كارتين = نص،
        // وكارت واحد = الصف كله — مفيش خانة فاضية في أي صف.
        val columns = cards.size.coerceAtLeast(1)
        for ((index, card) in cards.withIndex()) {
            val view = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = dp(14f).toFloat()
                    setColor(palette.card)
                    // حدود الهوية: ١dp بلون الحدود الرسمي، مش رمادي تقيل
                    setStroke(Math.max(1, dp(1f)), palette.stroke)
                }
                setOnClickListener { card.third() }
            }
            val icon = android.widget.ImageView(this).apply {
                setImageResource(card.first)
                setColorFilter(palette.gold)
            }
            view.addView(icon, LinearLayout.LayoutParams(dp(22f).toInt(), dp(22f).toInt()))
            val label = TextView(this).apply {
                text = getString(card.second)
                gravity = Gravity.CENTER
                setTextColor(palette.text)
                // اسم طويل بيصغر تلقائيًا لحد ٣ سطور بدل ما يتقطع: «صلوات المناسبات» و«الأسماء الحسنى»
                androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                    this, 9, 11, 1, android.util.TypedValue.COMPLEX_UNIT_SP
                )
                maxLines = 3
                ellipsize = android.text.TextUtils.TruncateAt.END
                includeFontPadding = false
                setPadding(dp(6f).toInt(), dp(6f).toInt(), dp(6f).toInt(), dp(6f).toInt())
                Fonts.body(this, this@LibraryActivity, isBold = true)
            }
            view.addView(label)
            // كارت بارتفاع ثابت: المربّع كان بيكبر مع طول الاسم، فكروت الصف الواحد
            // كانت بتطلع ٢٥٠px في صف و١٨٧px في صف تاني. الارتفاع الثابت بيوحّدهم.
            val cell = android.widget.FrameLayout(this).apply {
                addView(view, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                ))
            }
            row.addView(cell, LinearLayout.LayoutParams(0, dp(96f).toInt()).apply {
                weight = 1f
                // SPEC: every column is the same width in every row - the empty slot of a
                // two-card row keeps its gap, so no card is ever a different size.
                if (index < columns - 1) marginEnd = gap
            })
        }
        container.addView(row)
    }

    /**
     * بند ٤٨ (3.0.0): مجموعة كتب بأغلفة جلد — كل كتاب غلاف بلونه والاسم محفور عليه بالذهبي،
     * مرسوم بالكود (`BookCoverView`) مش صورة، فمفيش زيادة في الحجم.
     */
    private fun groupBooks(titleAr: String, titleEn: String, vararg books: Pair<String, () -> Unit>) {
        val head = TextView(this).apply {
            text = text(titleAr, titleEn) + "  ·  " +
                com.gprayer.app.core.Digits.of(books.size.toString()) + " " + getString(R.string.lib_items_count)
            textSize = 12.5f
            setTextColor(palette.muted)
            setPadding(dp(16f), dp(10f), dp(16f), dp(6f))
            Fonts.body(this, this@LibraryActivity, isBold = true)
        }
        container.addView(head)
        val gap = dp(8f).toInt()
        books.toList().chunked(3).forEach { chunk ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(dp(10f), 0, dp(10f), dp(10f))
            }
            chunk.forEachIndexed { index, book ->
                val cover = com.gprayer.app.ui.views.BookCoverView(this, book.first, palette).apply {
                    isClickable = true
                    isFocusable = true
                    contentDescription = book.first
                    setOnClickListener { book.second() }
                }
                row.addView(cover, LinearLayout.LayoutParams(0, dp(96f).toInt()).apply {
                    weight = 1f
                    if (index < chunk.size - 1) marginEnd = gap
                })
            }
            // الصف الأخير الناقص بيفضل بنفس مقاسات الكروت: خانة فاضية بوزن واحد
            for (i in chunk.size until 3) {
                row.addView(View(this), LinearLayout.LayoutParams(0, dp(96f).toInt()).apply {
                    weight = 1f
                    if (i < 2) marginEnd = gap
                })
            }
            container.addView(row)
        }
    }

    private fun row(title: String, sub: String, accent: Boolean = false, open: () -> Unit) {
        // SPEC screen 04: the name sits on the right, the detail on the left of the same line.
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.HORIZONTAL
        wrap.gravity = Gravity.CENTER_VERTICAL
        wrap.minimumHeight = dp(56f)
        wrap.setPadding(dp(20f), dp(16f), dp(20f), dp(16f))
        wrap.isClickable = true
        wrap.isFocusable = true
        wrap.background = androidx.core.content.ContextCompat.getDrawable(this, R.drawable.row_bottom_border)
        wrap.setOnClickListener { open() }

        val name = TextView(this)
        name.text = title
        name.textSize = 16f
        name.setTextColor(if (accent) palette.gold else palette.text)
        Fonts.body(name, this)
        wrap.addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        if (sub.isNotBlank()) {
            val detail = TextView(this)
            detail.text = sub
            detail.textSize = 12f
            detail.gravity = Gravity.END
            detail.setTextColor(palette.muted)
            Fonts.body(detail, this)
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.marginStart = dp(10f)
            wrap.addView(detail, lp)
        }

        container.addView(wrap, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    /**
     * قرار محمد (١٠:٤٣): مفيش نص رجوع مكتوب في أي مكان — زرار رجوع واحد موحّد (دايرة بسهم)
     * فوق على اليمين، والرجوع في المكتبة بيرجع للصفحة الرئيسية للمكتبة مش بيقفل التطبيق.
     */
    private fun back() {
        // لا شيء: السهم الموحّد اللي بيحطه BaseActivity هو المدخل الوحيد للرجوع
    }

    override val showsBackArrow: Boolean
        get() = mode != Mode.HOME

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (mode != Mode.HOME) {
            mode = Mode.HOME
            build()
            return
        }
        @Suppress("DEPRECATION")
        super.onBackPressed()
    }

    private fun header(title: String, sub: String) {
        screenTitle.text = title
        screenSub.text = sub
        screenSub.visibility = if (sub.isBlank()) View.GONE else View.VISIBLE
    }

    // ------------------------------------------------------------------ pages

    /** تسميات كروت المكتبة — بتملّى بالحساب بعد التوزيع عشان تمنع القص وكسر الكلمة. */
    private val cardLabels = ArrayList<TextView>()

    /**
     * قرار جولة اللغات (٣٠ ديسمبر): كل تسمية كارت تنزل بحجمها لحد ما:
     *  • أطول كلمة فيها تدخل عرض السطر (مفيش كسر في نص الكلمة)، و
     *  • النص كله يدخل في سطرين (مفيش «…»).
     * الحد الأدنى ٧sp — أقل من كده مش مقروء، وساعتها السطر التالت مسموح بدل القص.
     */
    private var fittingCards = false

    private fun fitCardLabels() {
        if (fittingCards) return
        fittingCards = true
        try {
            fitCardLabelsOnce()
        } finally {
            fittingCards = false
        }
    }

    private fun fitCardLabelsOnce() {
        val density = resources.displayMetrics.density
        for (label in cardLabels) {
            val width = label.width - label.paddingLeft - label.paddingRight
            if (width <= 0) continue
            var size = 12f * resources.displayMetrics.scaledDensity / density
            label.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, size)
            var guard = 0
            while (guard++ < 24) {
                val paint = label.paint
                val widest = label.text.split(' ').maxOfOrNull { paint.measureText(it) } ?: 0f
                val lines = runCatching {
                    android.text.StaticLayout.Builder
                        .obtain(label.text, 0, label.text.length, paint, width)
                        .setIncludePad(false)
                        .build().lineCount
                }.getOrDefault(1)
                if (widest <= width && lines <= 2) break
                size -= 0.5f
                if (size <= 7f) break
                label.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, size)
            }
            label.maxLines = if (size <= 7.5f) 3 else 2
        }
    }

    private fun build() {
        container.removeAllViews()
        sectionHeads.clear()
        cardLabels.clear()
        when (mode) {
            Mode.HOME -> {
                // بند ٢٣ (3.0.0): سطر «كله على الجهاز · بلا نت» اتشال — عنوان أنضف وشاشة أقصر
                header(getString(R.string.library_title), "")
                searchField()
                // التصنيف المعتمد (محمد): ٥ مجموعات، ٣٠ كرت، ولون لكل مجموعة
                group(getString(R.string.lib_group_quran), getString(R.string.lib_group_quran),
                    // كرت «فهرس القرآن» اتشال: الفهرس موجود جوه القارئ نفسه، فالكرت كان مدخل مكرر.
                    Triple(R.drawable.ic_tool_calendar, 0) { startActivity(Intent(this, KhatmaActivity::class.java)) } to getString(R.string.log_khatma_row),
                    // توجيه محمد (١ يناير): التنزيلات مدخل واحد بس في الضبط ← البيانات والمساحة.
                    // كرت التنزيلات اتشال من المكتبة.
                    // قرار محمد (٢ يناير): «تحفيظ» و«خطة الحفظ» بقوا شاشة واحدة اسمها
                    // «الحفظ» — الخطة فوق، والاختبار جواها على نفس المدى. كرت واحد بس،
                    // وكل وظايف الشاشتين زي ما هي.
                    Triple(R.drawable.ds_calendar, 0) { startActivity(Intent(this, MemorizationActivity::class.java)) } to getString(R.string.hifz_title),
                    // قرار محمد (٢ يناير): «التلقين» كرت لوحده في قسم القرآن، مش وضع جوه «الحفظ».
                    Triple(R.drawable.ds_quran, 0) { startActivity(Intent(this, TalqeenActivity::class.java)) } to getString(R.string.talqeen_title),
                    // قرار محمد (٢ يناير): «أدعية الأنبياء» — كتاب في قسم القرآن، بترتيب المصحف.
                    Triple(R.drawable.ds_quran, 0) { openBook(BookActivity.DUAS) } to getString(R.string.lib_book_duas)
                )
                groupBooks(getString(R.string.lib_group_hadith), getString(R.string.lib_group_hadith),
                    getString(R.string.lib_bukhari) to {
                        openCollection = "bukhari"; mode = Mode.CHAPTERS; build()
                    },
                    getString(R.string.lib_muslim) to {
                        openCollection = "muslim"; mode = Mode.CHAPTERS; build()
                    },
                    getString(R.string.lib_abudawud) to {
                        openCollection = "abudawud"; mode = Mode.CHAPTERS; build()
                    },
                    getString(R.string.lib_tirmidhi) to {
                        openCollection = "tirmidhi"; mode = Mode.CHAPTERS; build()
                    },
                    getString(R.string.lib_nasai) to {
                        openCollection = "nasai"; mode = Mode.CHAPTERS; build()
                    },
                    getString(R.string.lib_ibnmajah) to {
                        openCollection = "ibnmajah"; mode = Mode.CHAPTERS; build()
                    },
                    getString(R.string.lib_book_nawawi) to { openBook(BookActivity.NAWAWI) },
                    getString(R.string.lib_book_shamail) to { openBook(BookActivity.SHAMAIL) },
                    getString(R.string.lib_book_adab) to { openBook(BookActivity.ADAB) },
                    getString(R.string.lib_book_malik) to { openBook(BookActivity.MALIK) },
                    getString(R.string.lib_book_bulugh) to { openBook(BookActivity.BULUGH) },
                    getString(R.string.lib_book_mishkat) to { openBook(BookActivity.MISHKAT) }
                )
                // قرار محمد (٢ يناير): الأذكار كارتين بس — الأذكار · الأسماء الحسنى.
                // «المسبحة» راحت الأدوات، و«سنن مهجورة» و«الحج والعمرة» راحوا كتب.
                group(getString(R.string.lib_group_dhikr), getString(R.string.lib_group_dhikr),
                    Triple(R.drawable.ds_adhkar, 0) { mode = Mode.ADHKAR; build() } to getString(R.string.lib_row_adhkar),
                    Triple(R.drawable.ds_asma_99, 0) { startActivity(Intent(this, NamesActivity::class.java)) } to getString(R.string.lib_book_names99)
                )
                // ترتيب كتب بالموضوع (قرار محمد، ٢ يناير): السيرة والسِّيَر أولًا،
                // ثم الأخلاق والطب والسنن، ثم المناسك والصلاة والحكايات.
                groupBooks(getString(R.string.lib_group_books), getString(R.string.lib_group_books),
                    getString(R.string.lib_book_seerah) to { openBook(BookActivity.SEERAH) },
                    getString(R.string.lib_book_sahaba) to { openBook(BookActivity.SAHABA) },
                    getString(R.string.lib_book_ummahat) to { openBook(BookActivity.UMMAHAT) },
                    getString(R.string.lib_book_qisas) to { openBook(BookActivity.QISAS) },
                    getString(R.string.lib_book_riyad) to { openBook(BookActivity.RIYAD) },
                    getString(R.string.lib_book_tibb) to { openBook(BookActivity.TIBB) },
                    getString(R.string.lib_sunnah_title) to { mode = Mode.SUNNAH; build() },
                    // بند ١٠: باب «الحج والعمرة» — مختصر نصي (مناسك بترتيبها + تنبيه إن التفاصيل
                    // فيها خلاف وفدية بتختلف)، مش دليل كامل.
                    getString(R.string.lib_hajj_umrah) to { showHajj() },
                    getString(R.string.lib_book_ta3lim) to { openBook(BookActivity.TA3LIM) },
                    getString(R.string.lib_book_kids) to { openBook(BookActivity.KIDS) }
                )
                group(getString(R.string.lib_group_tools), getString(R.string.lib_group_tools),
                    // «المسبحة» جت من الأذكار (قرار محمد، ٢ يناير) — الأدوات بقيت ٧ كروت.
                    Triple(R.drawable.ds_adhkar, 0) { startActivity(Intent(this, TasbihActivity::class.java)) } to getString(R.string.tools_tasbih),
                    Triple(R.drawable.ic_tool_qibla, 0) { startActivity(Intent(this, QiblaActivity::class.java)) } to getString(R.string.tools_qibla),
                    Triple(R.drawable.ic_tool_calendar, 0) { startActivity(Intent(this, HijriActivity::class.java)) } to getString(R.string.lib_calendar),
                    Triple(R.drawable.ic_tool_calendar, 0) { startActivity(Intent(this, MonthActivity::class.java)) } to getString(R.string.lib_month_table),
                    Triple(R.drawable.ds_moon, 0) { startActivity(Intent(this, ImsakiyyaActivity::class.java)) } to getString(R.string.lib_imsakiyya),
                    Triple(R.drawable.ic_tool_zakat, 0) { startActivity(Intent(this, ZakatActivity::class.java)) } to getString(R.string.tools_zakat),
                    Triple(R.drawable.ds_radio, 0) { startActivity(Intent(this, RadioActivity::class.java)) } to getString(R.string.radio_title)
                )
            }

            Mode.BOOKS -> {
                header(getString(R.string.lib_row_hadith), getString(R.string.lib_row_hadith_sub))
                back()
                row(getString(R.string.lib_row_search), getString(R.string.lib_hint_chapter)) {
                    startActivity(Intent(this, HadithSearchActivity::class.java))
                }
                for (key in listOf("bukhari", "muslim") + sunanKeys) {
                    val collection = HadithRepository.collection(this, key) ?: continue
                    row(collection.name, getString(R.string.hadith_count, collection.count)) {
                        openCollection = key
                        mode = Mode.CHAPTERS
                        build()
                    }
                }
                row(getString(R.string.lib_section_sunnah), getString(R.string.lib_hint_sunnah)) {
                    mode = Mode.SUNNAH; build()
                }
            }

            Mode.CHAPTERS -> {
                val key = openCollection
                val collection = key?.let { HadithRepository.collection(this, it) }
                if (collection == null) { mode = Mode.BOOKS; build(); return }
                header(collection.name, getString(R.string.hadith_count, collection.count))
                back()
                val marks = com.gprayer.app.core.HadithMarks.all(this).size
                if (marks > 0) row(getString(R.string.marks_title), com.gprayer.app.core.Digits.of(marks)) { showMarks() }
                for (chapter in collection.chapters) {
                    row(chapter.title, getString(R.string.hadith_count, chapter.last - chapter.first + 1)) {
                        openChapter(collection, chapter.id, chapter.title)
                    }
                }
            }

            Mode.ADHKAR -> {
                header(getString(R.string.lib_row_adhkar), getString(R.string.lib_row_adhkar_sub))
                back()
                // SPEC: the duas and the ruqya live inside the adhkar, not beside them on the front.
                row(getString(R.string.lib_row_duas), getString(R.string.lib_hint_duas)) {
                    startActivity(Intent(this, DuasActivity::class.java))
                }
                row(getString(R.string.lib_row_ruqya), getString(R.string.lib_hint_ruqya)) {
                    startActivity(Intent(this, RuqyaActivity::class.java))
                }
                // SPEC: the tasbih is reachable from the adhkar, and the adhkar from the tasbih.
                row(getString(R.string.tools_tasbih), getString(R.string.lib_tool_tasbih_sub)) {
                    startActivity(Intent(this, TasbihActivity::class.java))
                }
                val morning = AdhkarRepository.chapter(this, AdhkarRepository.MORNING_EVENING)
                if (morning != null) {
                    row(morning.title, getString(R.string.adhkar_count, morning.items.size)) {
                        openAdhkar(morning.id, morning.title)
                    }
                }
                for (chapter in AdhkarRepository.chapters(this)) {
                    if (morning != null && chapter.id == morning.id) continue
                    row(chapter.title, getString(R.string.adhkar_count, chapter.items.size)) {
                        openAdhkar(chapter.id, chapter.title)
                    }
                }
            }

            Mode.SUNNAH -> {
                // «سنن مهجورة»: محتوى «السنن والصلوات» + محتوى «صلوات المناسبات» مع بعض
                header(getString(R.string.lib_sunnah_title), getString(R.string.lib_hint_sunnah))
                back()
                for (item in SunnahContent.nawafil + SunnahContent.occasions) {
                    row(item.title, item.time) {
                        showSunnah(item.title, item.rakats, item.time, item.note, item.source)
                    }
                }
            }

            // (قرار محمد ٣٠ ديسمبر) قسم «المناسبات» المستقل اتشال نهائيًا: محتواه موجود كامل
            // جوه «السنن والصلوات» (Mode.SUNNAH بيجمع nawafil + occasions)، ومفاتيح تنبيهاته
            // في كارت الإشعارات. كان قسم مكرر ومش موصول بأي كارت أصلًا.

            Mode.TOOLS -> {
                header(getString(R.string.lib_row_times), getString(R.string.lib_row_times_sub))
                back()
                row(getString(R.string.tools_month), getString(R.string.lib_tool_month_sub)) {
                    startActivity(Intent(this, MonthActivity::class.java))
                }
                row(getString(R.string.tools_qibla), getString(R.string.lib_tool_qibla_sub)) {
                    startActivity(Intent(this, QiblaActivity::class.java))
                }
                row(getString(R.string.tools_hijri), getString(R.string.lib_tool_hijri_sub)) {
                    startActivity(Intent(this, HijriActivity::class.java))
                }
                row(getString(R.string.tools_zakat), getString(R.string.lib_tool_zakat_sub)) {
                    startActivity(Intent(this, ZakatActivity::class.java))
                }
                row(getString(R.string.khatma_title), getString(R.string.lib_tool_khatma_sub)) {
                    startActivity(Intent(this, KhatmaActivity::class.java))
                }
                row(getString(R.string.log_title), getString(R.string.lib_tool_log_sub)) {
                    startActivity(Intent(this, ReadingLogActivity::class.java))
                }
                row(getString(R.string.tools_radio), getString(R.string.lib_tool_radio_sub)) {
                    startActivity(Intent(this, RadioActivity::class.java))
                }
            }
        }
    }

    private fun openBook(key: String) {
        startActivity(
            Intent(this, BookActivity::class.java).putExtra(BookActivity.EXTRA_BOOK, key)
        )
    }

    private fun goHome() {
        mode = Mode.HOME
        openCollection = null
        build()
    }

    private fun openChapter(collection: HadithCollection, chapterId: Int, title: String) {
        RecentLog.push(this, RecentLog.Entry(AppIndex.KIND_HADITH, collection.key, chapterId, title, collection.name))
        startActivity(
            Intent(this, HadithChapterActivity::class.java)
                .putExtra(HadithChapterActivity.EXTRA_KEY, collection.key)
                .putExtra(HadithChapterActivity.EXTRA_CHAPTER, chapterId)
                .putExtra(HadithChapterActivity.EXTRA_TITLE, title)
        )
    }

    private fun showMarks() {
        val marks = com.gprayer.app.core.HadithMarks.all(this)
        if (marks.isEmpty()) {
            android.widget.Toast.makeText(this, R.string.marks_empty, android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val labels = marks.map { "${it.collection} · ${it.number}" }.toTypedArray()
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.marks_title)
            .setItems(labels) { _, which ->
                val mark = marks[which]
                val collection = HadithRepository.collection(this, mark.collection)
                val rows = HadithRepository.hadiths(this, mark.collection, mark.chapter)
                val text = rows.firstOrNull { it.first == mark.number }?.second ?: mark.preview
                HadithSheet.show(this, palette, mark.collection, collection?.name.orEmpty(), mark.chapter, mark.number, text)
            }
            .show()
    }

    private fun openAdhkar(id: Int, title: String) {
        RecentLog.push(this, RecentLog.Entry(AppIndex.KIND_ADHKAR, "", id, title, getString(R.string.lib_row_adhkar)))
        startActivity(
            Intent(this, AdhkarChapterActivity::class.java)
                .putExtra(AdhkarChapterActivity.EXTRA_ID, id)
                .putExtra(AdhkarChapterActivity.EXTRA_TITLE, title)
        )
    }

    private fun showHajj() {
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.lib_hajj_umrah)
            .setMessage(R.string.hajj_umrah_body)
            .setPositiveButton(R.string.close, null)
            .show()
    }

    private fun showSunnah(title: String, rakats: String, time: String, note: String, source: String) {
        val body = buildString {
            append(rakats); append("\n\n"); append(time)
            if (note.isNotBlank()) { append("\n\n"); append(note) }
            append("\n\n"); append(getString(R.string.hadith_source, source))
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(body)
            .setPositiveButton(R.string.close, null)
            .show()
    }
}
