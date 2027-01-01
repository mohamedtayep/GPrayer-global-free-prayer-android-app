package com.gprayer.app.ui

import android.content.Context
import androidx.appcompat.app.AppCompatActivity
import com.gprayer.app.R
import com.gprayer.app.core.LocaleHelper
import com.gprayer.app.core.Prefs

open class BaseActivity : AppCompatActivity() {

    override fun attachBaseContext(newBase: Context) {
        Prefs.init(newBase)
        com.gprayer.app.core.Digits.init(newBase)
        val wrapped = LocaleHelper.wrap(newBase)
        val scale = Prefs.fontScale
        val base = if (scale != 1f) {
            val config = android.content.res.Configuration(wrapped.resources.configuration)
            config.fontScale = scale
            wrapped.createConfigurationContext(config)
        } else {
            wrapped
        }
        super.attachBaseContext(base)
    }

    /** التاب اللي الشاشة بتعلنه بنفسها، أو -1 لو الشاشة مش من الأربعة. */
    private fun declaredTab(): Int = (this as? BottomNav.Tabbed)?.tab ?: -1

    /** The theme in force: the user's pick, or day/night following the system. */
    protected open val activeTheme: com.gprayer.app.core.AppTheme
        get() {
            val chosen = Prefs.theme
            if (!Prefs.autoNight) return chosen
            val mode = resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
            return if (mode == android.content.res.Configuration.UI_MODE_NIGHT_YES) {
                com.gprayer.app.core.AppTheme.DARK
            } else {
                com.gprayer.app.core.AppTheme.WHITE
            }
        }

    /**
     * SPEC (محمد، ٢٩ ديسمبر): «التبويبات الأربعة اللي تحت عايزها ظاهرة في القارئ» — القارئ بقى
     * زي أي شاشة تانية، شريط التابات تحت المحتوى. الشاشة الوحيدة اللي من غير شريط هي
     * الأونبوردنج، لأنها شاشة أول تشغيل مش وجهة.
     */
    protected open val showsBottomNav: Boolean
        get() = this !is FirstRunActivity

    /** Every screen except the main one gets its own way back, above the content. */
    protected open val showsBackArrow: Boolean
        get() = this !is MainActivity && this !is FirstRunActivity

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        setTheme(activeTheme.styleRes)
        super.onCreate(savedInstanceState)
    }

    /**
     * بند ٢٦ (من المراجعة): الشريط والسهم كانوا بيتحطوا جوه `content.post` — يعني الشجرة
     * بتترسم مرة، وبعد أول رسم بتتشال وتتبني من جديد، فالشاشة بتترسم مرتين.
     * البناء بقى متزامن هنا (أول ما المحتوى يتحدد وقبل أي تخطيط أو رسم)، واللي محتاج
     * قياس فعلي بعد التوزيع (الخطوط والـinsets) فضل في post.
     */
    override fun onContentChanged() {
        super.onContentChanged()
        val content = findViewById<android.view.ViewGroup>(android.R.id.content) ?: return
        installChrome(content)
        content.post {
            applyFont(content)
            applyInsets(content)
        }
    }

    /**
     * Puts the four-destination bar at the bottom of the screen, under whatever the
     * activity drew. Layouts that already carry the bar are left alone.
     */
    private fun installChrome(content: android.view.ViewGroup) {
        run {
            val root = content.getChildAt(0) as? android.view.ViewGroup ?: return
            // SPEC: design v19 — a screen that already carries the four-tab bar needs no second
            // bar; the pill is only for the screens that have neither.
            if (root.findViewById<android.view.View>(R.id.bottomTabs) != null) return
            val hasNav = root.findViewById<android.view.View>(R.id.bottomNavHost) != null
            val ownBack = root.findViewById<android.view.View>(R.id.btnBack)
            if (ownBack != null) {
                // The layout already carries its arrow; give it a proper description **and** the
                // one look the whole app uses: a circle with the arrow inside it.
                (ownBack as? android.widget.ImageButton)?.let { arrow ->
                    arrow.contentDescription = getString(R.string.back)
                    arrow.background = android.graphics.drawable.GradientDrawable().apply {
                        shape = android.graphics.drawable.GradientDrawable.OVAL
                        setColor(palette().card)
                        setStroke(Math.max(1, resources.displayMetrics.density.toInt()), palette().stroke)
                    }
                    arrow.setColorFilter(palette().text)
                }
            }
            if ((!showsBackArrow || ownBack != null) && (hasNav || !showsBottomNav)) {
                if (hasNav) BottomNav.attach(this, declaredTab())
                return
            }
            content.removeView(root)
            val column = android.widget.LinearLayout(this)
            column.orientation = android.widget.LinearLayout.VERTICAL
            if (showsBackArrow && ownBack == null) column.addView(backRow())
            root.layoutParams = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            column.addView(root)
            if (showsBottomNav && !hasNav) {
                column.addView(layoutInflater.inflate(R.layout.view_bottom_nav, column, false))
            }
            content.addView(
                column,
                android.view.ViewGroup.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            if (hasNav || showsBottomNav) BottomNav.attach(this, declaredTab())
            // عيب محمد (٢٩ ديسمبر): الحشو كان بيتحسب قبل ما الشريط يتولد، فالشريط ياخد
            // ارتفاعه القديم (46dp) والـinset يروح حشو على المحتوى = فراغ ميت تحته.
            // إعادة التوزيع بعد إضافة الشريط بتخلي الارتفاع = الصف + inset بالظبط.
            androidx.core.view.ViewCompat.requestApplyInsets(content)
        }
    }

    /**
     * Every screen gets the phone's own font shapes and the system bars' space:
     * - a TextView drawn with the system typeface is switched to the bundled Arabic font, so a
     *   phone without an Arabic system font cannot break the letter joining;
     * - the content gets bottom padding the height of the system bar, so the last row of a list
     *   never ends up under the navigation buttons.
     */
    private fun applyFont(view: android.view.View) {
        if (view is android.widget.TextView) {
            val tf = view.typeface
            val system = tf == null || tf == android.graphics.Typeface.DEFAULT || tf == android.graphics.Typeface.DEFAULT_BOLD
            if (system) {
                view.typeface = if (tf == android.graphics.Typeface.DEFAULT_BOLD) {
                    com.gprayer.app.core.Fonts.bold(this)
                } else {
                    com.gprayer.app.core.Fonts.regular(this)
                }
            }
        }
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) applyFont(view.getChildAt(i))
        }
    }

    /** حشو المحتوى العلوي الأصلي — بيتقاس مرة واحدة عشان ما يتراكمش. */
    private var baseTopPadding = -1

    /** الشاشتين دول بيحطوا مساحة شريط الحالة بنفسهم، فالمحتوى ما ياخدهاش تاني. */
    protected open val handlesTopInset: Boolean
        get() = false

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun applyInsets(content: android.view.ViewGroup) {
        // الشريط السفلي: inset النظام **مرة واحدة**، والشريط يفضل آخر حاجة في الشاشة.
        // (قبل كده: المحتوى كان بياخد حشو، والشريط بياخد حشو تاني، وبعد كده يفضل فراغ
        // تحته — ٢٤٠px على لقطة الإعدادات ١٠٨٠×٢٣٤٠.)
        val navHost = content.findViewById<android.view.View>(R.id.bottomNavHost)
        val tabs = content.findViewById<android.view.View>(R.id.bottomTabs)
        val bar = navHost ?: tabs

        if (baseTopPadding < 0) baseTopPadding = content.paddingTop
        fun apply(top: Int, bottom: Int) {
            val inset = bottom.coerceAtLeast(0)
            // شريط الحالة: بيتحسب مرة واحدة على المحتوى (targetSdk 35 = edge-to-edge، فالنافذة
            // بتبدأ من تحت شريط الحالة). الشاشتين اللي بيتصرفوا في الـtop بنفسهم بياخدوا ٠.
            val topPad = if (handlesTopInset) baseTopPadding else baseTopPadding + top.coerceAtLeast(0)
            content.setPadding(content.paddingLeft, topPad, content.paddingRight, 0)
            if (navHost != null) {
                val lp = navHost.layoutParams
                // SPEC (محمد، ٢٩ ديسمبر): الارتفاع = ارتفاع الصف الحقيقي + الـinset، مش رقم ثابت.
                // قبل كده كان 46/56dp ثابت والصف بيتوسّط جوه، فباقي الارتفاع يبقى فراغ ميت بين
                // آخر تسمية وأزرار النظام (قياس محمد: ١٥٣px ≈ ٥١dp على ١٠٨٠×٢٣٤٠).
                // دلوقتي الشريط WRAP_CONTENT والـinset حشو تحته، فالصف بيلزق في الأزرار.
                if (lp.height != android.view.ViewGroup.LayoutParams.WRAP_CONTENT) {
                    lp.height = android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                    navHost.layoutParams = lp
                }
                navHost.setPadding(navHost.paddingLeft, navHost.paddingTop, navHost.paddingRight, inset)
            } else if (tabs != null) {
                val lp = tabs.layoutParams
                // نفس القاعدة على الشاشات اللي بتحمل شريطها بنفسها.
                if (lp.height != android.view.ViewGroup.LayoutParams.WRAP_CONTENT) {
                    lp.height = android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                    tabs.layoutParams = lp
                }
                tabs.setPadding(tabs.paddingLeft, tabs.paddingTop, tabs.paddingRight, inset)
            } else {
                content.setPadding(content.paddingLeft, content.paddingTop, content.paddingRight, inset + dp(8))
            }
            pinBarToBottom(bar)
            listClearOfBar(content, bar)
            // ارتفاع الشريط مايبانش غير بعد التوزيع، وأول حساب بياخد ٠ فيسيب آخر صف
            // في القايمة تحت الشريط (عيب المكتبة ٣٠ ديسمبر: قسم «كتب» بيتقطع).
            // مرة واحدة لكل شريط: كل تغيّر في ارتفاعه بيعيد الحساب.
            if (bar != null && bar.getTag(R.id.bottomTabs) == null) {
                bar.setTag(R.id.bottomTabs, true)
                bar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                    listClearOfBar(content, bar)
                }
            }
        }

        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(content) { _, insets ->
            val bars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            apply(bars.top, bars.bottom)
            insets
        }
        // المستمع اللي بيتسجّل بعد أول توزيع مابيتنادىش تاني، فبنقرا القيمة الحالية كمان.
        content.post {
            val root = androidx.core.view.ViewCompat.getRootWindowInsets(content)
            val bars = root?.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            apply(bars?.top ?: 0, bars?.bottom ?: 0)
            // الارتفاع الحقيقي للشريط مابيبانش غير بعد التوزيع: أول نداء لـlistClearOfBar
            // بياخد bar.height = 0 فيحسب فراغ صغير، وآخر عنصر في القايمة يتقص تحت الشريط.
            content.post { listClearOfBar(content, bar) }
        }
        androidx.core.view.ViewCompat.requestApplyInsets(content)
    }

    /**
     * الشريط يفضل آخر حاجة في الشاشة: لو فيه أي حشو أو عنصر تحته في نفس الأب، بيتشال.
     * الفراغ الميت اللي المستخدم بيشوفه تحت الشريط مصدره إن الشريط مش آخر عنصر فعلاً.
     */
    private fun pinBarToBottom(bar: android.view.View?) {
        if (bar == null) return
        val parent = bar.parent as? android.view.ViewGroup ?: return
        if (parent.paddingBottom != 0) {
            parent.setPadding(parent.paddingLeft, parent.paddingTop, parent.paddingRight, 0)
        }
        val lp = bar.layoutParams
        if (lp is android.view.ViewGroup.MarginLayoutParams && lp.bottomMargin != 0) {
            lp.bottomMargin = 0
            bar.layoutParams = lp
        }
        // آخر عنصر: لا يوجد حاجة بعد الشريط تدفعه لفوق
        if (parent is android.widget.LinearLayout && parent.childCount > 0 &&
            parent.getChildAt(parent.childCount - 1) !== bar
        ) {
            parent.removeView(bar)
            parent.addView(bar)
        }
    }

    /**
     * آخر عنصر في أي قائمة مايتمدّدش تحت الشريط: الحشو = التداخل الحقيقي بالبكسل + ١٦dp،
     * ولو الشريط مش فوقها فـ١٦dp بس (الزيادة بتتحوّل فراغ ميت في آخر القائمة).
     */
    private fun listClearOfBar(content: android.view.ViewGroup, bar: android.view.View?) {
        val lists = ArrayList<android.view.View>()
        fun walk(v: android.view.View) {
            if (v === bar) return
            if (v is android.widget.ScrollView || v is android.widget.ListView) {
                lists.add(v)
                return
            }
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(content)
        if (lists.isEmpty()) return
        val barLoc = IntArray(2)
        bar?.getLocationInWindow(barLoc)
        for (l in lists) {
            val loc = IntArray(2)
            l.getLocationInWindow(loc)
            val overlap = if (bar != null && bar.height > 0) (loc[1] + l.height) - barLoc[1] else 0
            val pad = (if (overlap > 0) overlap else 0) + dp(16)
            if (l.paddingBottom != pad) l.setPadding(l.paddingLeft, l.paddingTop, l.paddingRight, pad)
        }
    }

    /** A plain arrow above the content: the phone may have no back button at all. */
    private fun backRow(): android.view.View {
        val palette = com.gprayer.app.core.Palette.of(this)
        val density = resources.displayMetrics.density
        val row = android.widget.LinearLayout(this)
        row.orientation = android.widget.LinearLayout.HORIZONTAL
        row.gravity = android.view.Gravity.CENTER_VERTICAL
        row.setBackgroundColor(palette.bg)
        val back = android.widget.ImageButton(this)
        // بند ٧ (3.0.0): نفس مقاس السهم اللي في اللِيّاوتس (44dp صندوق و10dp حشو) —
        // السهم كان 38dp هنا و44dp في الشاشات التانية، فالمكان والحجم كانوا بيختلفوا.
        val size = (44 * density).toInt()
        back.layoutParams = android.widget.LinearLayout.LayoutParams(size, size)
        back.setImageResource(R.drawable.ic_arrow_back)
        // قرار محمد (١٠:٤٣): زرار رجوع واحد في التطبيق كله — **دايرة** بأيقونة سهم بس،
        // فوق على اليمين، نفس المقاس ونفس المسافة من الحافة في كل شاشة.
        back.background = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.OVAL
            setColor(palette.card)
            setStroke(Math.max(1, (density).toInt()), palette.stroke)
        }
        back.setColorFilter(palette.text)
        back.contentDescription = getString(R.string.back)
        back.setPadding((10 * density).toInt(), (10 * density).toInt(), (10 * density).toInt(), (10 * density).toInt())
        back.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        row.gravity = android.view.Gravity.END or android.view.Gravity.CENTER_VERTICAL
        row.addView(back)
        row.layoutParams = android.widget.LinearLayout.LayoutParams(
            android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
            (44 * density).toInt()
        )
        return row
    }

    private fun palette(): com.gprayer.app.core.Palette = com.gprayer.app.core.Palette.of(this)

    protected fun applyPaletteToStatusBar() {
        val palette = com.gprayer.app.core.Palette.of(this)
        window.statusBarColor = palette.bg
        window.navigationBarColor = palette.bg
        // SPEC: لون الشريط لوحده مش كفاية — أيقوناته بتفضل بيضا على خلفية فاتحة في الوضع
        // النهاري. الوضع بيتحدد مع كل تبديل ثيم، مش مرة واحدة في الـXML.
        try {
            androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                .isAppearanceLightStatusBars = !palette.night
            androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                .isAppearanceLightNavigationBars = !palette.night
        } catch (e: Exception) {
            // جهاز قديم من غير دعم: اللون الغامق نفسه بيحل معظم الحالة.
        }
    }
}
