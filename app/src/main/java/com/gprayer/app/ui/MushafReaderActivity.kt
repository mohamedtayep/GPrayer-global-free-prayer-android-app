package com.gprayer.app.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.doOnLayout
import com.gprayer.app.R
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.MushafImages
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranAudio
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.QuranPages
import com.gprayer.app.ui.views.MushafPageImageView

/**
 * The reader: the printed page with its frame, and one way in - the drawer.
 *
 * SPEC (محمد): «لا يوجد برا غير زرار الدرج» — the page fills the screen, and everything else
 * (the two reading modes, browsing, search, marks, tafsir, recitation, khatma, memorisation,
 * the appendices, the settings and the night switch) lives in the drawer. The screens behind
 * those entries are the ones 1.0.50 already had; the reader only opens them.
 */
class MushafReaderActivity : BaseActivity() {

    override val handlesTopInset: Boolean get() = true

    companion object {
        const val EXTRA_PAGE = "page"
        const val EXTRA_SURAH = "surah"
        const val EXTRA_AYAH = "ayah"
        private const val STEP_MS = 120L
        const val AUDIO_TAG = "GPrayerAudio"
        /** عشر درجات للتمرير الرأسي: ثواني الصفحة الواحدة من الأبطأ للأسرع. */
        val VERTICAL_SECONDS = longArrayOf(180, 150, 130, 110, 90, 75, 60, 48, 40, 35)
    }

    private lateinit var palette: Palette
    private lateinit var image: MushafPageImageView
    private lateinit var drawer: View
    /** بالونة الآية (ب): الكارت تحت إطار الصفحة، والصفحة بتتزحلق فالآية تفضل ظاهرة */
    private var balloon: AyahBalloon? = null

    private var page = 1

    // SPEC (136): الآية اللي المستخدم طلب سماعها بالظبط — بتتغلب على «آخر موضع محفوظ»
    private var listenSurah = 0
    private var listenAyah = 0
    private var surah = 1
    private var ayah = 1
    private lateinit var title: TextView

    private var mineLanguage = false
    /** The one open drawer section; -1 means all closed. The first opens by itself. */
    // SPEC (136): الأقسام كلها مفتوحة على طول، فالمحتوى بيملأ الدرج ولا يوجد فراغ ميت في الآخر.
    private val collapsedSections = HashSet<Int>()

    private var player: android.media.MediaPlayer? = null

    /** المستخدم طالب تشغيل؟ (التوقف بس بأمره) */
    private var recitationWanted = false

    /** منع تكرار الانتقال لو الـonCompletion والـwatchdog اشتغلوا مع بعض. */
    private var advancing = false


    /** The reader is the page and nothing else: no app bar and no bottom bar. */
    override val showsBottomNav: Boolean get() = false
    override val showsBackArrow: Boolean get() = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        setContentView(R.layout.activity_mushaf_reader)

        image = findViewById(R.id.pageImage)
        nextImage = findViewById(R.id.pageNext)
        drawer = findViewById(R.id.drawer)
        image.palette = palette
        image.night = Prefs.theme != com.gprayer.app.core.AppTheme.WHITE
        nextImage.palette = palette
        nextImage.night = image.night
        nextImage.isClickable = false
        // السلسلة: أول ما الشاشة تعدّي آخر الصفحة، اللي بعدها بتبقى هي الصفحة، من غير قفزة
        findViewById<android.widget.ScrollView>(R.id.pageScroll).setOnScrollChangeListener { _, _, y, _, _ ->
            if (!shifting && y >= image.height && image.height > 0) advanceForward(y)
        }
        dressPaper()

        // قرار محمد (٢٨ ديسمبر): مفتاح الرجوع يقفل الكارت الأول، وبعده الدرج، وبعدها الشاشة —
        // قبل كده كان بيقفل الشاشة والكارت مفتوح، فالمستخدم يلاقي نفسه بره المصحف.
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val b = balloon
                if (b != null && b.isCardOpen()) {
                    b.closeCard()
                    return
                }
                if (b != null && b.isShowing()) {
                    closeBalloon()
                    return
                }
                if (drawer.visibility == View.VISIBLE) {
                    drawer.visibility = View.GONE
                    return
                }
                finish()
            }
        })

        // بالونة الآية (ب): كارت تحت إطار الصفحة، مش أوفرلاي فوق النص
        balloon = AyahBalloon(
            this,
            palette,
            onMark = { s, a ->
                toggleMark("$s:$a")
                // الأيقونة بقت تعكس الحالة: ممتلئة = الآية محفوظة
                val parts = "$s:$a".split(":")
                val ms = parts.getOrNull(0)?.toIntOrNull() ?: surah
                val ma = parts.getOrNull(1)?.toIntOrNull() ?: ayah
                balloon?.setMarkActive(
                    runCatching { com.gprayer.app.core.ReadingHistory.hasMark(this, ms, ma) }.getOrDefault(false)
                )
            },
            onListen = { s, a ->
                // «سماع» على آية معيّنة: نبدأ من أول كلمة فيها، مش من آخر موضع محفوظ
                surah = s
                ayah = a
                listenSurah = s
                listenAyah = a
                Prefs.continueSurah = s
                Prefs.continueAyah = a
                if (player == null) startRecitation() else {
                    player?.release()
                    player = null
                    startRecitation()
                }
            }
        ).also { b ->
            // SPEC (121): أيقونة «تجويد» في البالونة كانت مالهاش مستمع (no-op). دلوقتي بتقلب
            // تلوين الأحكام وتعيد رسم الصفحة برسالة تقول الحالة.
            // SPEC (136): المشاركة بقت صورة الصفحة كاملة، مش نص الآية (النص ليه زرار النسخ).
            b.onShareImage = { sharePageImage() }
            // عيب محمد (٢٨ ديسمبر): زرار «التجويد» في قارئ الصور كان بيقلب إعداد وبيعيد رسم
            // الصفحة — والألوان في مصحف الصور أصلًا جزء من الصورة نفسها، فالمستخدم مش شايف
            // أي تغيير غير إن البالون بيتقفل، ومعاه مستطيل أبيض على اسم السورة. دلوقتي
            // الزرار بيقول الحقيقة: التجويد للمصحف النصي، من غير ما يلمس الصفحة.
            b.onTajweed = {
                android.widget.Toast.makeText(
                    this, R.string.tajweed_text_only, android.widget.Toast.LENGTH_SHORT
                ).show()
            }
            (findViewById<android.view.View>(R.id.mushafRoot) as android.widget.FrameLayout).addView(
                b.container,
                android.widget.FrameLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT
                ).apply {
                    gravity = android.view.Gravity.BOTTOM
                    marginStart = dp(16f)
                    marginEnd = dp(16f)
                }
            )
            // شريط الصفحة ٥٦dp: الدرج يقف فوقه بالظبط، والمقبض ملزوق في حد الدرج العلوي.
            b.setBottomInset(dp(56f))
        }

        // «مسافة مفرغة فوق الشريط» (ملاحظة محمد): الشريط بقى بارتفاع محتواه + حد أدنى للمس ٤٨dp،
        // والفرق اتوزّع على الهوامش الأفقية بدل ما يبقى فراغ رأسي ميت.
        val k = resources.displayMetrics.widthPixels / 1080f
        findViewById<View>(R.id.pageBar).layoutParams =
            (findViewById<View>(R.id.pageBar).layoutParams as android.widget.FrameLayout.LayoutParams)
                .apply { height = android.view.ViewGroup.LayoutParams.WRAP_CONTENT }
        // SPEC (136): الدرج بقى BottomSheet بيطلع من تحت — الزوايا العلوية مدوّرة،
        // وخلفية بلون التطبيق، وزرار الإغلاق بلون النص (كان أبيض على أبيض في النهاري).
        findViewById<View>(R.id.drawer).background = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadii = floatArrayOf(
                dp(20f).toFloat(), dp(20f).toFloat(),
                dp(20f).toFloat(), dp(20f).toFloat(),
                0f, 0f, 0f, 0f
            )
            setColor(palette.bg)
        }
        (findViewById<View>(R.id.btnCloseDrawer) as? android.widget.ImageView)
            ?.setColorFilter(palette.text)
        findViewById<View>(R.id.drawer).layoutParams =
            (findViewById<View>(R.id.drawer).layoutParams as android.widget.FrameLayout.LayoutParams)
                .apply {
                    // الموك: لوحة من اليمين بعرض 260dp وطول الشاشة — مش شيت بعرض كامل
                    width = dp(260f)
                    height = android.view.ViewGroup.LayoutParams.MATCH_PARENT
                    gravity = Gravity.START or Gravity.TOP
                }

        // the page scrolls in the band above the bar, so the bar never covers a line
        findViewById<View>(R.id.pageScroll).layoutParams =
            (findViewById<View>(R.id.pageScroll).layoutParams as android.widget.FrameLayout.LayoutParams)
                .apply { bottomMargin = dp(56f) }
        findViewById<View>(R.id.btnDrawer).layoutParams =
            android.widget.LinearLayout.LayoutParams((88 * k).toInt(), (56 * k).toInt())
                .apply { gravity = android.view.Gravity.CENTER_VERTICAL }

        findViewById<View>(R.id.btnAutoScroll).setOnClickListener { toggleAutoScroll() }
        wireSeekBar()
        logFajrSeconds()
        findViewById<View>(R.id.btnDrawer).setOnClickListener {
            android.util.Log.d("GpDrawer", "btnDrawer tapped")
            openDrawer()
        }
        findViewById<View>(R.id.btnCloseDrawer).setOnClickListener { closeDrawer() }
        // شريط واحد للقارئين: نفس الأزرار ونفس الأسماء في وضع النص ووضع الصفحات
        findViewById<View>(R.id.barPlay).setOnClickListener { toggleRecitation() }
        // الشريط المقفول بيفتح المشغّل الكبير بنفس الهوية
        findViewById<View>(R.id.playerBar).setOnClickListener { showFullPlayer() }
        findViewById<View>(R.id.playerBar).bringToFront()
        findViewById<View>(R.id.playerExpand).setOnClickListener { showFullPlayer() }
        findViewById<View>(R.id.playerStop).setOnClickListener {
            stopRecitation()
            findViewById<View>(R.id.playerBar).visibility = View.GONE
        }
        findViewById<View>(R.id.barListen).setOnClickListener { showReciters() }

        // the thin bar over the page: it comes with a tap and leaves on its own, and the band
        // it sits in stays reserved, so the page never slides under it

        // a tap on a verse opens its sheet; the sheet leaves the page behind it
        // «ضغطتين على الصفحة تضيف علامة زي وضع النصي» — وضغطة تانية على نفس الموضع تشيلها
        // SPEC (محمد): الضغطتان اتشالت من القارئ — اللمسة الواحدة تختار، الصباعين تقريب.
        image.onVerseTapped = { verse ->
            if (drawer.visibility == View.VISIBLE) {
                closeDrawer()
            } else if (verse != null && balloon?.isShowing() == true && balloon?.verse() == verse) {
                closeBalloon()
            } else if (verse != null) {
                val parts = verse.split(":")
                val s = parts.getOrNull(0)?.toIntOrNull() ?: surah
                val a = parts.getOrNull(1)?.toIntOrNull() ?: ayah
                surah = s
                ayah = a
                image.highlight = verse
                android.util.Log.i("GPrayerReader", "highlight set to " + verse + " on page " + page)
                balloon?.show(s, a) { revealAboveCard(verse) }
            }
        }

        if (!::turnTask.isInitialized) turnTask = buildTurnTask()
        mineLanguage = Prefs.mushafMineLanguage && foreignReader()
        // a verse names its page; a bare open comes back to where the reading stopped
        val surahExtra = intent.getIntExtra(EXTRA_SURAH, 0)
        val ayahExtra = intent.getIntExtra(EXTRA_AYAH, 0)
        val start = when {
            surahExtra in 1..QuranMeta.SURAH_COUNT && ayahExtra > 0 ->
                runCatching { QuranPages.pageOf(this, surahExtra, ayahExtra) }.getOrDefault(1)
            else -> intent.getIntExtra(EXTRA_PAGE, Prefs.continuePage.takeIf { it > 0 } ?: 1)
        }
        show(start)
        if (surahExtra in 1..QuranMeta.SURAH_COUNT && ayahExtra > 0) {
            image.highlight = "$surahExtra:$ayahExtra"
            // «بحثت عن آية ٨٤» = الموضع اللي هيكمّل منه التشغيل
            Prefs.continueSurah = surahExtra
            Prefs.continueAyah = ayahExtra
            // السورة المطلوبة هي اللي تتكتب في الشريط، مش أول سورة في الصفحة
            surah = surahExtra
            ayah = ayahExtra
            paintBar()
        }
        scheduleAutoTurn()
        buildDrawer()
    }

    /**
     * (ب): الصفحة تتزحلق لحد ما الآية المختارة تبان فوق البالونة والكارت — لا يوجد حرف مغطّى.
     * البالونة كمان بتتوسّط على الآية أفقيًا.
     */
    /**
     * «المشغّل ميغطيش ولا سطر من المصحف» (قرار محمد): أي حاجة واقفة فوق الشريط
     * (المشغّل أو كارت البالونة) بتتاخد من مساحة زحلقة الصفحة، مش من نصها.
     */
    /**
     * مساحة المشغّل تحت الصفحة. القيمة مش ارتفاع المشغّل لوحده: المشغّل عايم فوق الشريط
     * السفلي بهامش ١٠٤dp، فالمساحة اللي بيغطيها بتبدأ من **أعلى** المشغّل لآخر الشاشة
     * (الهامش + الارتفاع). الأول كنت باخد `player.height` قبل الـlayout فيطلع صفر، وبعدين
     * ٧٢dp ثابتة — و٧٢ أقل من ١٦٠، فآخر سطر كان بيتغطي. دلوقتي بتتحسب من الشاشة نفسها
     * بعد الـlayout، وبتتقاس مش بتفترض.
     */
    private fun pageBottomSpace() {
        val scroll = findViewById<android.widget.ScrollView>(R.id.pageScroll) ?: return
        val player = findViewById<View>(R.id.playerBar)
        val root = findViewById<View>(R.id.mushafRoot)
        // الشريط السفلي (الجزء/الصفحة/السورة + زرار التشغيل) عايم فوق الصفحة، فلازم
        // مساحة تحته دايمًا — وإلا آخر سطر في الصفحة بيتقص وراه.
        val bottomBar = findViewById<View>(R.id.pageBar)
        val barSpace = if (bottomBar != null && bottomBar.height > 0) bottomBar.height else dp(56f)
        val playerSpace = if (player != null && player.visibility == View.VISIBLE) {
            if (player.height > 0 && root.height > 0) {
                (root.height - player.top).coerceAtLeast(0)
            } else {
                // لسه ما اترسمش: الهامش المعروف + الارتفاع المعروف من الـlayout
                dp(104f) + dp(56f)
            }
        } else 0
        val space = maxOf(barSpace, playerSpace)
        // البالونة بتحسب مساحتها بنفسها (placeAyahAboveCard)، فممنوع نصفرها هنا
        val space2 = maxOf(space, balloonSpace)
        scroll.clipToPadding = false
        if (scroll.paddingBottom != space2) {
            scroll.setPadding(scroll.paddingLeft, scroll.paddingTop, scroll.paddingRight, space2)
            scroll.requestLayout()
        }
    }

    /** للاختبارات: حاوية البالونة والكارت */
    internal fun balloonView(): View? = balloon?.container

    /**
     * SPEC (136): صورة الصفحة كاملة — الإطار واسم السورة ورقم الصفحة زي ما هما على الشاشة،
     * من غير أزرار ولا كروت ولا شريط سفلي، وتحتهم شريط صغير بأيقونة التطبيق واسمه.
     * بتترسم بدقة ٢٫٥× مش سكرين شوت، والخلفية ورق أبيض حتى في الوضع الليلي.
     */
    internal fun renderPageImage(): android.graphics.Bitmap? {
        val view = findViewById<View>(R.id.pageImage) ?: return null
        if (view.width <= 0 || view.height <= 0) return null
        val density = resources.displayMetrics.density
        val scale = 2.5f
        val rawW = (view.width * scale).toInt()
        val rawH = (view.height * scale).toInt()
        val raw = android.graphics.Bitmap.createBitmap(rawW, rawH, android.graphics.Bitmap.Config.ARGB_8888)
        val rawCanvas = android.graphics.Canvas(raw)
        rawCanvas.drawColor(android.graphics.Color.WHITE)
        val oldBackground = view.background
        view.background = android.graphics.drawable.ColorDrawable(android.graphics.Color.WHITE)
        rawCanvas.save()
        rawCanvas.scale(scale, scale)
        view.draw(rawCanvas)
        rawCanvas.restore()
        view.background = oldBackground

        // الهامش الأبيض اللي فوق وتحت بيتقص: الصورة تبدأ من إطار الصفحة نفسه
        val pixels = IntArray(rawW * rawH)
        raw.getPixels(pixels, 0, rawW, 0, 0, rawW, rawH)
        fun rowHasInk(y: Int): Boolean {
            val base = y * rawW
            for (x in 0 until rawW step 3) {
                val c = pixels[base + x]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                if (r < 245 || g < 245 || b < 245) return true
            }
            return false
        }
        var top = 0
        while (top < rawH && !rowHasInk(top)) top++
        var bottom = rawH - 1
        while (bottom > top && !rowHasInk(bottom)) bottom--
        if (top >= bottom) { top = 0; bottom = rawH - 1 }
        val page = android.graphics.Bitmap.createBitmap(raw, 0, top, rawW, bottom - top + 1)
        raw.recycle()

        val footer = (44 * density).toInt()
        val bmp = android.graphics.Bitmap.createBitmap(
            page.width, page.height + footer, android.graphics.Bitmap.Config.ARGB_8888
        )
        val canvas = android.graphics.Canvas(bmp)
        canvas.drawColor(android.graphics.Color.WHITE)
        canvas.drawBitmap(page, 0f, 0f, null)

        // شريط التطبيق تحت: أيقونة بألوانها + الاسم المعتمد
        val icon = androidx.core.content.ContextCompat.getDrawable(this, R.mipmap.ic_launcher)
        val iconSize = (18 * density).toInt()
        val textPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF8A8A8A.toInt()
            textSize = 12f * resources.displayMetrics.scaledDensity
            typeface = com.gprayer.app.core.Fonts.regular(this@MushafReaderActivity)
            textAlign = android.graphics.Paint.Align.LEFT
        }
        val text = getString(R.string.share_footer)
        val textWidth = textPaint.measureText(text).toInt()
        val gap = (8 * density).toInt()
        val total = iconSize + gap + textWidth
        var x = (bmp.width - total) / 2f
        val cy = page.height + footer / 2f
        if (icon != null) {
            icon.setBounds(x.toInt(), (cy - iconSize / 2f).toInt(), (x + iconSize).toInt(), (cy + iconSize / 2f).toInt())
            icon.draw(canvas)
            x += iconSize + gap
        }
        canvas.drawText(text, x, cy + textPaint.textSize / 3f, textPaint)
        return bmp
    }

    private fun sharePageImage() {
        val bmp = renderPageImage()
        if (bmp == null) {
            android.widget.Toast.makeText(this, R.string.share_failed, android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        try {
            ShareCard.shareBitmap(this, bmp, "page-" + page)
        } catch (t: Throwable) {
            android.util.Log.e("GpShare", "sharePageImage failed", t)
            android.widget.Toast.makeText(this, R.string.share_failed, android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    /** للاختبارات: فتح الدرج زي ما المستخدم بيفتحه */
    internal fun openDrawerForTest() = openDrawer()

    internal fun openScrollOptionsForTest() = showScrollOptions()

    internal fun startAutoScrollForTest() = scheduleAutoTurn()

    internal fun isAutoScrollingForTest(): Boolean = autoScrolling

    internal fun stopAutoScrollForTest() = stopAutoScroll()

    /** لقطات: بالونة الآية، والمشغّل بحالتيه — بدون لمس الجهاز */
    internal fun balloonStateForTest(): Pair<Boolean, String> =
        Pair(balloon?.isShowing() == true, balloon?.verse() ?: "")

    internal fun tapVerseForTest(verse: String): Boolean {
        val p = image.pointForVerseForTest(verse) ?: return false
        val now = android.os.SystemClock.uptimeMillis()
        image.dispatchTouchEvent(
            android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_DOWN, p[0], p[1], 0)
        )
        image.dispatchTouchEvent(
            android.view.MotionEvent.obtain(now, now + 40, android.view.MotionEvent.ACTION_UP, p[0], p[1], 0)
        )
        return true
    }

    /** البالونة نفسها، للاختبارات اللي بتدوس على أيقوناتها. */
    internal fun balloonInstanceForTest(): AyahBalloon? = balloon

    internal fun balloonForTest(s: Int, a: Int) {
        surah = s
        ayah = a
        image.highlight = "$s:$a"
        balloon?.show(s, a) { revealAboveCard("$s:$a") }
    }

    internal fun miniPlayerForTest() {
        findViewById<View>(R.id.playerBar).visibility = View.VISIBLE
    }

    internal fun fullPlayerForTest() = showFullPlayer()

    internal fun fullPlayerOpenForTest(): Boolean = readerPlayer?.isOpen == true

    internal fun drawerOpenForTest(): Boolean = drawer.visibility == View.VISIBLE

    /** يقفل البالونة ويرجّع مساحة الصفحة زي ما كانت */
    private fun closeBalloon() {
        balloon?.dismiss()
        // مساحة البالونة لازم تتصفّر مع قفلها، وإلا الصفحة تفضل شايلة حشو سفلي للأبد
        balloonSpace = 0
        findViewById<android.widget.ScrollView>(R.id.pageScroll)?.setPadding(0, 0, 0, 0)
        // وبعدها نحسب مساحة المشغّل من جديد (لو كان شغال، حشوه يفضل)
        pageBottomSpace()
    }

    private fun revealAboveCard(verse: String) {
        val b = balloon ?: return
        // بعد ما البالونة والكارت يتقاسوا ويتحطوا، بنحسب مكانهم الحقيقي على الشاشة
        b.container.doOnLayout { placeAyahAboveCard(verse) }
    }

    /** (ب): آخر الآية ينتهي فوق أول البالونة على الشاشة — لا يوجد حرف من المصحف مغطّى. */
    private fun placeAyahAboveCard(verse: String) {
        val b = balloon ?: return
        val scroll = findViewById<android.widget.ScrollView>(R.id.pageScroll)
        val rect = image.verseBounds(verse) ?: return
        // قبل ما نقيس مكان الكارت: سقفه لازم يسيب مساحة صفوف الأيقونات كاملة،
        // وإلا الحاوية بتمتد لفوق والشاشة تقص الصف الأول (الإعراب والبلاغة).
        val rootH = findViewById<View>(R.id.mushafRoot).height
        val rowsH = b.balloonRowsHeight()
        if (rootH > 0 && rowsH > 0) {
            // سقف الكارت: نص الشاشة كحد أقصى (SPEC 2.0.5)، مع سيبان صف الأيقونات كامل
            val half = rootH / 2
            val maxCard = minOf(rootH - dp(56f) - rowsH - dp(24f), half).coerceAtLeast(dp(140f))
            b.clampCard(maxCard)
        }
        val cardTop = b.container.top
        if (cardTop <= 0) return
        // الكارت واخد الجزء السفلي، فالصفحة محتاجة مساحة تزحلق فيها قد الكارت —
        // من غيرها الصفحة بتقف مكانها والكارت يغطي آخر الآيات
        val rootHeight = findViewById<android.view.View>(R.id.mushafRoot).height
        val extra = (rootHeight - cardTop).coerceAtLeast(0)
        balloonSpace = extra
        scroll.clipToPadding = false
        // مساحة المشغّل محفوظة، والبالونة بتضاف فوقها — مش الحشو الحالي (اللي بيكبر بس)
        // مساحة المشغّل بتتقاس من الشاشة زي pageBottomSpace بالظبط — مش أرقام ثابتة،
        // لأن الشريط بقى wrap_content وممكن يبقى أطول من ٥٦dp.
        val bar = findViewById<View>(R.id.playerBar)
        val playerSpace = if (bar != null && bar.visibility == View.VISIBLE) {
            if (bar.height > 0 && rootH > 0) (rootH - bar.top).coerceAtLeast(0)
            else dp(104f) + dp(56f)
        } else 0
        scroll.setPadding(0, 0, 0, maxOf(extra, playerSpace))
        val desired = cardTop - dp(12f)
        var target = (image.top + rect.bottom - desired).toInt().coerceAtLeast(0)
        // «النص مقصوص فوق»: بنقرّب الزحلقة لأقرب حد سطر كامل، والأولوية للآية —
        // لو التقريب نزّل الآية تحت البالونة بنسحب سطر زيادة
        val metrics = image.lineMetrics()
        if (metrics != null) {
            val firstTop = metrics.first
            val pitch = metrics.second
            val steps = Math.round((target - firstTop) / pitch)
            target = (firstTop + steps * pitch).toInt().coerceAtLeast(0)
            while (image.top + rect.bottom - target > cardTop - dp(4f)) {
                target += pitch.toInt()
            }
            target = target.coerceAtLeast(0)
        }
        // قفزة فورية مش انيميشن: القاعدة إن الآية تبان فوق الكارت
        scroll.post { scroll.scrollTo(0, target) }
        android.util.Log.i(
            "GPrayerReader",
            "balloon: ayahBottom=" + (image.top + rect.bottom) + " cardTop=" + cardTop + " target=" + target
        )

        val width = b.container.width
        if (width > 0) {
            val center = image.left + rect.centerX()
            val half = (b.container.getChildAt(0)?.width ?: 0) / 2f
            val max = (width / 2f - half - dp(4f)).coerceAtLeast(0f)
            b.container.getChildAt(0)?.translationX =
                (center - width / 2f).coerceIn(-max, max)
        }
    }

    private fun show(number: Int) {
        closeBalloon()
        val previous = page
        page = number.coerceIn(1, MushafImages.PAGE_COUNT)
        image.page = page
        if (!image.hasPage()) {
            loadFromBundle()
            if (!image.hasPage()) fetchThisPage(page)
        }
        surah = runCatching { QuranPages.surahOfPage(this, page) }.getOrDefault(1)
        ayah = 1
        // الموضع محفوظ كـ(سورة + آية) مع بعض: آية من سورة تانية ما تتقراش هنا
        Prefs.continuePage = page
        if (Prefs.continueSurah != surah) Prefs.continueAyah = 1
        Prefs.continueSurah = surah
        image.highlight = null
        paintBar()
        // اللي بعدها تحت اللي على الشاشة: الحركة تفضل مستمرة والصفحة بنفس حجمها
        if (page < MushafImages.PAGE_COUNT) {
            nextImage.page = page + 1
            if (!nextImage.hasPage()) nextImage.setBitmap(null)
            nextImage.visibility = if (nextImage.hasPage()) View.VISIBLE else View.GONE
        } else {
            nextImage.visibility = View.GONE
        }
        val scroller = findViewById<android.widget.ScrollView>(R.id.pageScroll)
        scroller.scrollTo(0, 0)
        // قلب الصفحة لازم يبان: الصفحة الجديدة بتيجي من ناحية اتجاهها وتستقر
        if (previous != page && previous != 0) {
            val dir = if (page > previous) 1f else -1f
            scroller.translationX = dir * dp(28f)
            scroller.alpha = 0.35f
            scroller.animate().translationX(0f).alpha(1f).setDuration(180).start()
        }
        pageStartedAt = android.os.SystemClock.elapsedRealtime()
        if (!autoScrolling) scheduleAutoTurn()
        paintAutoButton()
    }

    /**
     * «تمرير واحد متواصل من أول صفحة لآخر اللي بعدها»: الصفحة اللي كانت تحت بتبقى هي الصفحة،
     * والمحتوى بيتزحزح بمقدار صفحة واحدة، فالعين مش شايفة أي قفزة.
     */
    private fun advanceForward(fromScroll: Int) {
        if (page >= MushafImages.PAGE_COUNT || page < 1) { stopAutoScroll(); return }
        val height = image.height
        shifting = true
        lastTurnFrom = page
        lastTurnAt = System.currentTimeMillis()
        page += 1
        image.page = page
        if (!image.hasPage()) {
            loadFromBundle()
            if (!image.hasPage()) fetchThisPage(page)
        }
        if (page < MushafImages.PAGE_COUNT) {
            nextImage.page = page + 1
            if (!nextImage.hasPage()) nextImage.setBitmap(null)
            nextImage.visibility = if (nextImage.hasPage()) View.VISIBLE else View.GONE
        } else {
            nextImage.visibility = View.GONE
        }
        surah = runCatching { QuranPages.surahOfPage(this, page) }.getOrDefault(1)
        ayah = 1
        // الموضع محفوظ كـ(سورة + آية) مع بعض: آية من سورة تانية ما تتقراش هنا
        Prefs.continuePage = page
        if (Prefs.continueSurah != surah) Prefs.continueAyah = 1
        Prefs.continueSurah = surah
        image.highlight = null
        paintBar()
        findViewById<android.widget.ScrollView>(R.id.pageScroll)
            .scrollTo(0, (fromScroll - height).coerceAtLeast(0))
        shifting = false
        // العدّاد بيبدأ من جديد بعد كل تقليب: من غير السطر ده، الوقت يفضل «خلص» فكل نبضة
        // تقلّب صفحة، والصفحة تجري لآخر المصحف في ثواني (اللي حصل فعلاً: ٣ → ٦٠٤).
        pageStartedAt = android.os.SystemClock.elapsedRealtime()
        prefetchAhead()
    }

    /** تنزيل مسبق: الجزء اللي جاي بيتنزّل في الخلفية قبل ما المستخدم يوصله (طلب محمد ٢٨ ديسمبر). */
    private var prefetching = false

    private fun prefetchAhead() {
        val night = Prefs.theme != com.gprayer.app.core.AppTheme.WHITE
        val next = page + 1
        if (next > MushafImages.PAGE_COUNT || prefetching) return
        if (!com.gprayer.app.core.Net.online(this)) return
        // بلا واي فاي مفيش تنزيل في الخلفية من غير ما المستخدم يطلب — الباقة مش بتاعتنا
        if (!com.gprayer.app.core.Net.unmetered(this)) return
        val part = com.gprayer.app.core.MushafParts.partOf(next)
        if (com.gprayer.app.core.MushafParts.isReady(this, part, night)) return
        prefetching = true
        kotlin.concurrent.thread {
            runCatching { com.gprayer.app.core.MushafParts.fetchPart(this, part, night) }
            prefetching = false
        }
    }

    /** «نزّل المصحف كاملاً»: كل الأجزاء الناقصة ورا بعض، والبانر بيقول التقدّم. */
    private fun downloadWholeMushaf() {
        val night = Prefs.theme != com.gprayer.app.core.AppTheme.WHITE
        val missing = (1..com.gprayer.app.core.MushafParts.partOf(MushafImages.PAGE_COUNT))
            .filter { !com.gprayer.app.core.MushafParts.isReady(this, it, night) }
        val banner = findViewById<TextView>(R.id.packStateBanner)
        if (missing.isEmpty()) {
            banner.visibility = View.VISIBLE
            banner.text = getString(R.string.mushaf_download_done)
            banner.postDelayed({ banner.visibility = View.GONE }, 3000)
            return
        }
        if (!com.gprayer.app.core.Net.online(this)) {
            banner.visibility = View.VISIBLE
            banner.text = getString(R.string.mushaf_offline_banner)
            banner.postDelayed({ banner.visibility = View.GONE }, 5000)
            return
        }
        banner.visibility = View.VISIBLE
        banner.text = getString(
            R.string.mushaf_download_progress,
            Digits.of("1"), Digits.of(missing.size.toString())
        )
        kotlin.concurrent.thread {
            for ((i, part) in missing.withIndex()) {
                val label = getString(
                    R.string.mushaf_download_progress,
                    Digits.of((i + 1).toString()), Digits.of(missing.size.toString())
                )
                runOnUiThread { banner.text = label }
                val ok = runCatching {
                    com.gprayer.app.core.MushafParts.fetchPart(this, part, night)
                }.getOrDefault(false)
                if (!ok) {
                    runOnUiThread {
                        banner.text = if (com.gprayer.app.core.Net.online(this)) {
                            getString(R.string.mushaf_download_failed)
                        } else {
                            getString(R.string.mushaf_offline_banner)
                        }
                        banner.postDelayed({ banner.visibility = View.GONE }, 5000)
                    }
                    return@thread
                }
            }
            runOnUiThread {
                banner.text = getString(R.string.mushaf_download_done)
                banner.postDelayed({ banner.visibility = View.GONE }, 3000)
                if (!image.hasPage()) { image.page = page; if (!image.hasPage()) loadFromBundle() }
            }
        }
    }

    /** A page that is not on the device yet: shown from the copy that ships with the app. */
    private fun loadFromBundle() {
        image.bundlePage()?.let { image.setBitmap(it) }
    }

    /**
     * A page the device does not hold yet: the part it belongs to is fetched in the background
     * and the page appears as soon as its own bytes match the published digest.
     */
    private fun fetchThisPage(target: Int) {
        val night = Prefs.theme != com.gprayer.app.core.AppTheme.WHITE
        val banner = findViewById<TextView>(R.id.packStateBanner)
        // عيب محمد (٢٨ ديسمبر): من غير نت كانت الرسالة «التنزيل وقف» ومش بتقول السبب.
        // دلوقتي بنقولها صريح إن مفيش اتصال، والصفحة بتفضل من النسخة المدمجة.
        if (!com.gprayer.app.core.Net.online(this)) {
            banner.visibility = View.VISIBLE
            banner.text = getString(R.string.mushaf_offline_banner)
            banner.postDelayed({ if (banner.text == getString(R.string.mushaf_offline_banner)) banner.visibility = View.GONE }, 5000)
            return
        }
        banner.visibility = View.VISIBLE
        banner.text = getString(R.string.mushaf_page_fetching, Digits.of(target.toString()))
        kotlin.concurrent.thread {
            val ok = com.gprayer.app.core.MushafParts.fetchPage(this, target, night)
            runOnUiThread {
                banner.visibility = View.GONE
                if (ok && page == target) {
                    image.page = target
                    if (!image.hasPage()) loadFromBundle()
                }
                // اللي بعدها لو كانت لسه بتتنزّل: أول ما توصل تتحط تحت الصفحة والسلسلة تكمّل
                if (ok && nextImage.page == target && !nextImage.hasPage()) {
                    nextImage.page = target
                    if (nextImage.hasPage()) nextImage.visibility = View.VISIBLE
                }
                if (!ok) {
                    Toast.makeText(this, R.string.mushaf_download_failed, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    /** Three day papers: warm cream, clean white, and a deeper cream with a quieter frame. */
    private fun dressPaper() {
        // «بنفس لون خلفية الثيم»: pure white by day, the source's own near-black by night
        val night = Prefs.theme != com.gprayer.app.core.AppTheme.WHITE
        val bg = if (night) 0xFF0D0F12.toInt() else 0xFFFFFFFF.toInt()
        findViewById<View>(R.id.mushafRoot).setBackgroundColor(bg)
        findViewById<View>(R.id.pageBar).setBackgroundColor(bg)
    }

    /** التمرير التلقائي: اسم الوضع الحالي زي ما المستخدم اختاره. */
    private fun autoTurnName(): String = when (Prefs.mushafScrollMode) {
        1 -> getString(R.string.scroll_vertical_short) + " · " + verticalSpeedName(Prefs.mushafScrollSpeed)
        2 -> getString(R.string.scroll_flip_short) + " · " + Prefs.mushafFlipSeconds.toString() + "s"
        else -> getString(R.string.mushaf_state_off)
    }

    /** عشر سرعات للتمرير الرأسي المتصل: ١ أبطأ، ١٠ أسرع. */
    private fun verticalSpeedName(level: Int): String = when (level) {
        1 -> getString(R.string.scroll_speed_1)
        2 -> getString(R.string.scroll_speed_2)
        3 -> getString(R.string.scroll_speed_3)
        4 -> getString(R.string.scroll_speed_4)
        5 -> getString(R.string.scroll_speed_5)
        else -> getString(R.string.mushaf_speed, com.gprayer.app.core.Digits.of(level.coerceIn(1, 10).toString()))
    }

    /** «التمرير التلقائي مستقل تمامًا عن الصوت»: it starts the moment a speed is chosen. */
    private fun scheduleAutoTurn() {
        turnHandler.removeCallbacks(turnTask)
        autoScrolling = Prefs.mushafScrollMode != 0
        paintAutoButton()
        pageStartedAt = android.os.SystemClock.elapsedRealtime()
        if (autoScrolling) turnHandler.postDelayed(turnTask, 400)
    }

    /**
     * المدة اللي الصفحة تاخدها: في الرأسي خمس سرعات (١٨٠ · ١٣٠ · ٩٠ · ٦٠ · ٣٥ ثانية)،
     * وفي الأفقي مدة التقليب نفسها اللي المستخدم اختارها.
     */
    private fun autoSeconds(): Long = when (Prefs.mushafScrollMode) {
        // عشر درجات (ثواني الصفحة): ١ = ١٨٠ ثانية أبطأ، ١٠ = ٣٥ ثانية أسرع
        1 -> VERTICAL_SECONDS[Prefs.mushafScrollSpeed.coerceIn(1, 10) - 1]
        2 -> Prefs.mushafFlipSeconds.toLong()
        else -> 0L
    }

    /** «زرار واحد ظاهر يبدأ ويوقف التمرير»: من الشريط اللي تحت الصفحة، وحالته بتتفضل محفوظة. */
    private fun toggleAutoScroll() {
        if (autoScrolling) {
            Prefs.mushafScrollMode = 0
            stopAutoScroll()
        } else {
            if (Prefs.mushafScrollMode == 0) {
                // لا يوجد وضع محفوظ: الزر يبدأ التمرير الرأسي بالسرعة الوسطى
                Prefs.mushafScrollMode = 1
                Prefs.mushafScrollSpeed = 3
            }
            scheduleAutoTurn()
        }
        paintAutoButton()
    }

    /** الشكل بيفضل مطابق للحالة: ▶ واقف، ⏸ شغال. */
    private fun paintAutoButton() {
        val button = findViewById<TextView>(R.id.btnAutoScroll) ?: return
        if (button.visibility != android.view.View.VISIBLE) return
        val idleColor = if (button.tag is Int) button.tag as Int else button.currentTextColor
        if (button.tag !is Int) button.tag = idleColor
        button.text = if (autoScrolling) "\u23F8" else "\u25B6"
        button.alpha = 1f
        // الحالة لازم تبان من غير ما تقرا حاجة: دايرة مليانة = شغال، إطار فاضي = واقف
        val accent = resolveThemeColor(R.attr.mwAccent, idleColor)
        val bg = android.graphics.drawable.GradientDrawable()
        bg.shape = android.graphics.drawable.GradientDrawable.OVAL
        val edge: Int = Math.max(1, dp(1.5f))
        if (autoScrolling) {
            bg.setColor(accent)
            bg.setStroke(edge, accent)
        } else {
            bg.setColor(android.graphics.Color.TRANSPARENT)
            bg.setStroke(edge, (idleColor and 0x00FFFFFF) or 0x66000000)
        }
        button.background = bg
        button.setTextColor(if (autoScrolling) android.graphics.Color.WHITE else idleColor)
        // الحالة تتقرا من غير لقطة: الوصف نفسه بيتغيّر مع الحالة
        button.contentDescription = getString(if (autoScrolling) R.string.auto_off_desc else R.string.auto_on_desc)
        button.isFocusable = true
        button.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    private fun stopAutoScroll() {
        autoScrolling = false
        turnHandler.removeCallbacks(turnTask)
        paintAutoButton()
    }

    private val turnHandler = android.os.Handler(android.os.Looper.getMainLooper())

    /**
     * «التمرير الرأسي التلقائي بالسرعات»: the page drifts down at the chosen pace and turns
     * itself when the foot is reached. 90/60/35 seconds is the time a page takes.
     */
    private lateinit var turnTask: Runnable

    /** اللي بعدها: تحت اللي على الشاشة عشان الحركة تبقى مستمرة من غير ما الصفحة تصغر */
    private lateinit var nextImage: com.gprayer.app.ui.views.MushafPageImageView

    private fun buildTurnTask() = object : Runnable {
        override fun run() {
            if (!autoScrolling) return
            val seconds = autoSeconds()
            if (seconds == 0L) { autoScrolling = false; return }
            val scroll = findViewById<android.widget.ScrollView>(R.id.pageScroll)
            val pageHeight = image.height
            if (pageHeight <= 0) { turnHandler.postDelayed(turnTask, STEP_MS); return }
            // حركة مستمرة: خطوة صغيرة كل نبضة، ومجموعها الصفحة كلها في المدة المختارة.
            // في وضع التقليب الأفقي لا يوجد زحزحة — الصفحة ثابتة وبتتقلب بالمدة.
            if (Prefs.mushafScrollMode == 1) {
                val px = nextStepPx(pageHeight, seconds)
                if (px > 0) scroll.scrollBy(0, px)
            }
            // الصفحة بقت على ارتفاع الشاشة، فلا يوجد مسافة تتمرّر: التقليب بييجي من الوقت،
            // مش من scrollY — وإلا الزر يغيّر شكله بس والصفحة تفضل واقفة.
            val elapsed = android.os.SystemClock.elapsedRealtime() - pageStartedAt
            // عدّاد ظاهر على الزر: بيورّي إن المؤقت شغال وباقي كام ثانية للتقليب —
            // دليل مرئي للجهاز من غير logcat.
            val left = ((seconds * 1000 - elapsed) / 1000).coerceAtLeast(0)
            val digits = com.gprayer.app.core.Digits
            // آخر انتقال بيتعرض على الزر ٥ ثواني: «٣→٤» — دليل من غير logcat
            val lastTurn = System.currentTimeMillis() - lastTurnAt < 5000
            findViewById<TextView>(R.id.btnAutoScroll)?.text =
                if (lastTurn) {
                    digits.of(lastTurnFrom) + "\u2192" + digits.of(page)
                } else {
                    "\u23F8 " + digits.of(left.toInt())
                }
            // التقليب بيتحكم فيه الوقت في الحالتين: التمرير كان بيفشل لما المسافة القابلة
            // للتمرير أصغر من ارتفاع الصفحة (contentHeight أكبر من الشاشة بشوية بس)،
            // فـ scrollY عمره ما يوصل pageHeight والصفحة تفضل واقفة للأبد.
            if (!shifting) {
                // الرأسي مستمر: التقليب بيحصل لما القراءة توصل **آخر الصفحة** على الشاشة،
                // مش بالساعة. الوقت بقى سرعة بس (بكسل/ثانية)، فالصفحة تتحرك مع القارئ
                // وتكمّل على اللي بعدها من غير ما يقلب بنفسه.
                val atPageEnd = scroll.scrollY + scroll.height >= image.height - dp(2f)
                if (Prefs.mushafScrollMode == 1) {
                    // الصفحة اللي بتسع الشاشة مالهاش «آخر» يوصل له بالتمرير، فبتتقلب بوقتها؛
                    // والصفحة الأطول بتتقلب لما القارئ يوصل آخرها، بعد وقفة قصيرة عشان
                    // ما تقلبش زي الآلة لو الصفحة وصلت آخرها بسرعة.
                    val scrollable = image.height > scroll.height + dp(2f)
                    val dwell = if (scrollable) 1200L else seconds * 1000
                    if (atPageEnd && elapsed >= dwell) advanceForward(scroll.scrollY)
                } else if (elapsed >= seconds * 1000) {
                    advanceForward(scroll.scrollY)
                }
            }
            turnHandler.postDelayed(turnTask, STEP_MS)
        }
    }

    /** كسر البكسل بيتجمّع، فالحركة ناعمة والصفحة تاخد مدتها بالظبط. */
    private var stepCarry = 0f
    private var shifting = false
    private var lastTurnFrom = 0
    private var lastTurnAt = 0L

    private fun nextStepPx(pageHeight: Int, seconds: Long): Int {
        val ticks = (seconds * 1000L / STEP_MS).coerceAtLeast(1L)
        stepCarry += pageHeight.toFloat() / ticks
        val px = stepCarry.toInt()
        stepCarry -= px
        return px
    }

    private var repeatsDone = 0
    /** المستخدم ماسك شريط التقدم: التحديث التلقائي بيقف لحد ما يسيب. */
    private var seeking = false
    /** نبضة واحدة مجدولة بس: قبل كده كل سورة كانت تضيف سلسلة نبضات جديدة. */
    private var tickScheduled = false
    /** المساحة اللي البالونة حجزتها تحت الصفحة — بتتحفظ عشان pageBottomSpace مايمسحهاش. */
    private var balloonSpace = 0
    /**
     * المشغّل جاهز فعلاً (onPrepared وصل). أي قراءة لـduration/currentPosition قبل كده
     * بترمي INVALID_OPERATION (-38) وبتطبع «getDuration in wrong state» — وده اللي كان
     * بيولّد مئات الأخطاء في الدقيقة لأن الـtick بيقرا كل نص ثانية.
     */
    private var prepared = false
    /** أخطاء متتالية من غير تشغيل ناجح واحد — بعد ٣ بنقف بدل ما نلف على ١١٤ سورة. */
    private var consecutiveFailures = 0
    /** إعادة المحاولة بتتحسب لكل سورة لوحدها، والخطأ عمره ما بيقدّم سورة. */
    private var errorRetries = 0
    private var errorRetriesForSurah = 0
    /** التلاوة بقت بتكمّل لوحدها على السورة اللي بعدها (مش المستخدم هو اللي طلب). */
    private var autoAdvancing = false
    private var bottomSpaceListenerAdded = false
    // آخر سورة جرّبناها مرة تانية بعد خطأ، عشان ما نفضلش نعيد للأبد
    private var retriedSurah = 0
    private var autoScrolling = false
    /** When the page on screen started, so the pace is time, not pixels. */
    private var pageStartedAt = 0L

    override fun onDestroy() {
        player?.release()
        player = null
        super.onDestroy()
    }

    private fun toggleTheme() {
        Prefs.theme = if (Prefs.theme == com.gprayer.app.core.AppTheme.WHITE) {
            com.gprayer.app.core.AppTheme.DARK
        } else {
            com.gprayer.app.core.AppTheme.WHITE
        }
        recreate()
    }

    /** A compact player above the drawer band: it appears while the recitation runs. */
    /** ▶ / ⏸ بنفس سلوك وضع النص: ضغطة تبدّل الحالة، والوصف بيتغيّر معاها. */
    private fun toggleRecitation() {
        autoAdvancing = false
        // سطر تشخيصي مقصود: لو الضغطة وصلت، السطر ده لازم يظهر في اللوج. لو مش ظهر،
        // اللمسة مش واصلة للزر أصلاً — والمشكلة ساعتها مش في المشغّل.
        android.util.Log.i(AUDIO_TAG, "play tapped: player=" + (player != null) + " wanted=" + recitationWanted)
        if (player != null && recitationWanted) {
            stopRecitation()
        } else {
            startRecitation()
        }
        paintPlayButton()
    }

    private fun paintPlayButton() {
        val button = findViewById<android.widget.ImageView>(R.id.barPlay) ?: return
        val running = player != null && recitationWanted
        button.setImageResource(if (running) R.drawable.ds_pause else R.drawable.ds_play)
        button.contentDescription = getString(if (running) R.string.rec_pause_desc else R.string.rec_play_desc)
    }

    /**
     * السورة اللي المستخدم واقف عليها فعلًا: آخر سورة محفوظة لنفس الصفحة، أو السورة
     * اللي عليها التظليل (بحث/تشغيل)، مش أول سورة في الصفحة — صفحة فيها قريش والماعون
     * والكوثر كانت بتبدأ من قريش مهما كان الواقف على الماعون.
     */
    /**
     * الآية اللي التشغيل يبدأ منها: الهدف الصريح (زرار سماع) الأول، وبعده الموضع المحفوظ
     * لنفس السورة، وإلا من أول السورة.
     */
    private fun targetAyah(): Int = when {
        // التقدّم التلقائي بيبدأ من أول السورة: الموضع المحفوظ بتاع السورة اللي فاتت
        // مش مكانه في السورة الجديدة (كان بيرجع لآية ٧ في كل سورة).
        autoAdvancing -> 0
        listenAyah > 0 && listenSurah == surah -> listenAyah
        Prefs.continueSurah == surah -> Prefs.continueAyah
        else -> 0
    }

    /** للاختبارات: (السورة اللي المشغّل هيشغّلها، الآية اللي هيبدأ منها) */
    internal fun playerTargetForTest(): Pair<Int, Int> = Pair(surah, targetAyah())

    private fun resumeSurah(): Int {
        val highlighted = image.highlight?.substringBefore(':')?.toIntOrNull()
        if (highlighted != null && highlighted in 1..QuranMeta.SURAH_COUNT) return highlighted
        val saved = Prefs.continueSurah
        if (saved in 1..QuranMeta.SURAH_COUNT && (Prefs.continuePage == page || Prefs.continuePage == 0)) {
            return saved
        }
        return surah
    }

    private fun startRecitation() {
        android.util.Log.i(AUDIO_TAG, "startRecitation entered")
        val code = Prefs.quranReciter
        // الهدف الصريح (زرار سماع على آية) بيغلب الموضع المحفوظ
        surah = if (listenSurah in 1..QuranMeta.SURAH_COUNT) listenSurah else resumeSurah()
        // «بيقرأ من الملف المنزّل الأول»: السورة اللي على الجهاز بتتشغّل من ملفها
        val local = QuranAudio.surahFile(this, code, surah)
        val fileSource = if (local.exists() && local.length() > 0) local.absolutePath else null
        val source = fileSource ?: QuranAudio.url(this, code, surah)
        if (source == null) {
            android.util.Log.w(AUDIO_TAG, "no audio source for surah " + surah + " reciter " + code)
            android.widget.Toast.makeText(this, R.string.mushaf_audio_failed, android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        android.util.Log.i(
            AUDIO_TAG,
            "play surah " + surah + " from " + (if (fileSource != null) "file " else "stream ") + source
        )
        recitationWanted = true
        prepared = false
        // نكمّل من آخر موضع: نفس السورة المحفوظة؟ نبدأ من آيتها مش من ٠:٠٠
        val resumeAyah = targetAyah()
        // العلم بيخص النداء ده بس: أي تشغيل جاي (زرار سماع على آية) بيرجع للهدف الحقيقي
        autoAdvancing = false
        // المشغّل القديم بيتفكّ من مستمعيه قبل release: من غير كده مستمع الخطأ بتاعه
        // بيفضل شغال ويبلّغ عن -38 وهو ميت، والخطأ ده كان بيكمّل السورة اللي بعدها.
        player?.let { old ->
            runCatching { old.setOnErrorListener(null) }
            runCatching { old.setOnCompletionListener(null) }
            runCatching { old.setOnPreparedListener(null) }
            runCatching { old.reset() }
            runCatching { old.release() }
        }
        val mp = android.media.MediaPlayer()
        try {
            mp.setDataSource(source)
        } catch (e: Exception) {
            android.util.Log.e(AUDIO_TAG, "setDataSource failed for surah " + surah + ": " + e.message)
            runCatching { mp.release() }
            android.widget.Toast.makeText(this, R.string.mushaf_audio_failed, android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        wirePlayer(mp, code)
        player = mp
        try {
            mp.prepareAsync()
            android.util.Log.i(AUDIO_TAG, "prepareAsync called for surah " + surah)
        } catch (e: Exception) {
            android.util.Log.e(AUDIO_TAG, "prepareAsync failed for surah " + surah + ": " + e.message)
            runCatching { mp.release() }
            player = null
            android.widget.Toast.makeText(this, R.string.mushaf_audio_failed, android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    /** المستمعين على أي مشغّل: الاستعداد، والنهاية اللي بتكمّل على السورة القادمة، والخطأ. */
    private fun wirePlayer(mp: android.media.MediaPlayer, code: String) {
        mp.setOnPreparedListener {
            prepared = true
            consecutiveFailures = 0
            errorRetries = 0
            errorRetriesForSurah = 0
            android.util.Log.i(AUDIO_TAG, "prepared surah " + surah + " duration=" + it.duration + "ms, playing")
            val resume = targetAyah()
            if (resume >= 1) {
                val seg = com.gprayer.app.core.AyahTimings.segment(this, code, surah, resume)
                if (seg != null) {
                    runCatching { it.seekTo(seg.startMs.toInt()) }
                    ayah = resume
                    image.highlight = "$surah:$resume"
                    android.util.Log.i(AUDIO_TAG, "resume at ayah " + resume + " @" + seg.startMs + "ms")
                }
            }
            // الهدف بيتستهلك دايمًا — كمان لما لا يوجد توقيتات. قبل كده كان بيتصفّر جوه
            // `if (seg != null)`، فالقارئ اللي مالوش توقيتات كان يفضل «لابس» السورة
            // المدوس عليها ويعيدها في كل تشغيل بعد كده.
            listenSurah = 0
            listenAyah = 0
            runCatching { it.start() }.onFailure { e ->
                android.util.Log.e(AUDIO_TAG, "start failed for surah " + surah + ": " + e.message)
                android.widget.Toast.makeText(this, R.string.mushaf_audio_failed, android.widget.Toast.LENGTH_SHORT).show()
            }
            findViewById<View>(R.id.playerBar).visibility = View.VISIBLE
            // «المشغّل ميغطيش ولا سطر»: لما يبان، الصفحة بتاخد مساحته كزحلقة مش كتغطية
            // الصفحة تنتهي فوق شريط المشغّل، مش تحته. الحساب بعد ما المشغّل ياخد مقاسه،
            // وبعدين تاني عند أي تغيير في الـlayout (دوران الشاشة، شريط النظام).
            pageBottomSpace()
            findViewById<View>(R.id.playerBar).post { pageBottomSpace() }
            // مستمع واحد بس: كان بيتضاف مع كل prepare فيتراكم مع كل سورة
            if (!bottomSpaceListenerAdded) {
                bottomSpaceListenerAdded = true
                findViewById<View>(R.id.mushafRoot).addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                    pageBottomSpace()
                }
            }
            paintPlayButton()
            // «التلاوة: القارئ · السورة» — الشريط بيتكلم عن الصوت، مش عن الصفحة اللي على الشاشة
            findViewById<TextView>(R.id.playerSub).text = reciterName()
        findViewById<TextView>(R.id.playerLabel).text = getString(
                R.string.mushaf_player_label_running,
                QuranAudio.displayName(this, QuranAudio.reciter(this, code)),
                QuranMeta.name(surah)
            )
            paintPlayerLabel(it)
            tick()
        }
        mp.setOnCompletionListener {
            // «التلاوة ما تقفش غير باختيار المستخدم»: آخر آية في السورة → اللي بعدها.
            // الريستارت مؤجّل خطوة: release() من جوه onCompletion بتقفل الصوت على أجهزة كتير.
            // شرط prepared: مشغّل ما اشتغلش ولا مرة مش بيكمّل سورة — ده كان بيحرّك
            // التلاوة على سور مش مسموعة.
            android.util.Log.i(AUDIO_TAG, "onCompletion surah=" + surah + " -> next=" + nextSurahAfter(surah))
            if (!prepared || !recitationWanted) return@setOnCompletionListener
            if (!advancing) {
                advancing = true
                turnHandler.postDelayed({ advancing = false; onSurahFinished() }, 80)
            }
        }
        mp.setOnErrorListener { _, what, extra ->
            prepared = false
            android.util.Log.w(AUDIO_TAG, "player error what=" + what + " extra=" + extra + " surah=" + surah)
            consecutiveFailures++
            if (consecutiveFailures >= 3) {
                // «لا يوجد صوت» عمرها ما تبقى لوب على ١١٤ سورة: نقف ونقول للمستخدم
                android.util.Log.e(AUDIO_TAG, "stopping after " + consecutiveFailures + " failures")
                consecutiveFailures = 0
                stopRecitation()
                android.widget.Toast.makeText(this, R.string.mushaf_audio_failed, android.widget.Toast.LENGTH_LONG).show()
                return@setOnErrorListener true
            }
            // «الخطأ ما يقدّمش سورة»: كان الخطأ بينادي onSurahFinished فالتلاوة بتلف على
            // كل المصحف في ثواني (١ → ٢٧ في ٢٧ ثانية، وكل سورة ستريم جديد). دلوقتي:
            // إعادة محاولة لنفس السورة مرتين، وبعدها وقوف — التقدّم من onCompletion بس.
            if (recitationWanted) {
                if (errorRetriesForSurah != surah) {
                    errorRetriesForSurah = surah
                    errorRetries = 0
                }
                errorRetries++
                if (errorRetries <= 2) {
                    android.util.Log.i(AUDIO_TAG, "retry " + errorRetries + " for surah " + surah)
                    turnHandler.postDelayed({ if (recitationWanted) startRecitation() }, 600L * errorRetries)
                } else {
                    android.util.Log.e(AUDIO_TAG, "giving up on surah " + surah + " after " + errorRetries + " errors")
                    errorRetries = 0
                    stopRecitation()
                    android.widget.Toast.makeText(this, R.string.mushaf_audio_failed, android.widget.Toast.LENGTH_LONG).show()
                }
            }
            true
        }
    }

    /** آخر آية في السورة: الصفحة والتظليل على السورة اللي بعدها، والصوت يكمّل. */
    internal fun onSurahFinished() {
        if (!recitationWanted) {
            android.util.Log.i(AUDIO_TAG, "advance ignored: recitation is off")
            return
        }
        if (player == null && !recitationWanted) {
            android.util.Log.i(AUDIO_TAG, "surah finished but the reader stopped it")
            return
        }
        // «لحد آخر المصحف وبعدها تقف»: آخر الناس لا يوجد بعدها حاجة
        val next = nextSurahAfter(surah)
        if (next == 0) {
            android.util.Log.i(AUDIO_TAG, "the mushaf ended at surah " + surah + " — stopping")
            stopRecitation()
            return
        }
        android.util.Log.i(AUDIO_TAG, "advancing " + surah + " -> " + next)
        repeatsDone = 0
        autoAdvancing = true
        // الترتيب مهم: show() بتحسب السورة من الصفحة، فبنكتب السورة بعدها عشان
        // حدود الصفحات مترجّعنا لسورة قديمة (ده اللي كان بيعيد نفس السورة)
        runCatching { show(QuranPages.pageOf(this, next, 1)) }
        surah = next
        // بعد show() (اللي بتكتب continueSurah/continueAyah من الصفحة): السورة الجديدة
        // بتبدأ من أولها، فـonPrepared مايلاقيش رقم آية السورة اللي فاتت.
        Prefs.continueSurah = next
        Prefs.continueAyah = 0
        ayah = 1
        image.highlight = "$surah:1"
        android.util.Log.i(AUDIO_TAG, "starting surah " + surah + " from ayah 1")
        startRecitation()
    }

    /** بعد آخر آية في السورة: اللي بعدها، وبعد الناس الفاتحة — التلاوة مبتقفش لوحدها. */
    internal fun nextSurahAfter(current: Int): Int =
        if (current >= QuranMeta.SURAH_COUNT) 0 else current + 1

    private fun tick() {
        val mp = player ?: return
        // مش متجهز = لا يوجد قراءة للزمن خالص، بس نعيد الجدولة ونستنى onPrepared
        if (!prepared) {
            scheduleTick()
            return
        }
        paintPlayerLabel(mp)
        runCatching {
            if (mp.isPlaying && mp.duration > 0 && !seeking) {
                findViewById<android.widget.SeekBar>(R.id.playerProgress).progress =
                    (mp.currentPosition * 1000L / mp.duration).toInt()
                // «الآية اللي بتتقرأ تتظلل وتتنقل لوحدها مع الصوت»: the timing file says which
                val playing = com.gprayer.app.core.AyahTimings.at(this, Prefs.quranReciter, surah, mp.currentPosition.toLong())
                // تكرار الآية والوقوف عليها: the player obeys what the drawer says
                if (playing != null && playing.endMs > playing.startMs) {
                    val past = mp.currentPosition >= playing.endMs - 150
                    if (past) {
                        val rounds = when (Prefs.mushafRepeat) { 1 -> 2; 2 -> 3; 3 -> 5; 4 -> 3; else -> 1 }
                        if (Prefs.mushafRepeat > 0 && repeatsDone + 1 < rounds) {
                            repeatsDone++
                            mp.seekTo(playing.startMs.toInt())
                        } else if (Prefs.mushafStopAtAyah) {
                            repeatsDone = 0
                            mp.pause()
                        } else {
                            repeatsDone = 0
                        }
                    }
                }
                // التظليل يتبع التلاوة حتى لو القارئ مالوش ملف توقيتات:
                // الآية الحالية هي اللي تتظلل، مش آخر آية اتلمست
                if (playing == null && recitationWanted) {
                    image.highlight = "$surah:$ayah"
                }
                if (playing != null && playing.ayah != ayah) {
                    ayah = playing.ayah
                    Prefs.continueSurah = surah
                    Prefs.continueAyah = ayah
                    val targetPage = runCatching { QuranPages.pageOf(this, surah, ayah) }.getOrDefault(page)
                    if (targetPage != page) show(targetPage)
                    image.highlight = "$surah:$ayah"
                }
            }
        }
        scheduleTick()
    }

    /** نبضة واحدة كل نص ثانية، ومهما اتنادى الـtick تاني لا يوجد سلسلة تانية. */
    private fun scheduleTick() {
        if (tickScheduled) return
        tickScheduled = true
        findViewById<View>(R.id.playerBar).postDelayed({
            tickScheduled = false
            if (player != null) tick()
        }, 500)
    }

    /**
     * السطر بيتكلم من المشغّل نفسه: الموضع اللي هو فيه دلوقتي، وبيتحدّث حتى وهو متوقف
     * (المستخدم لازم يشوف فين وقف). ولو القارئ مالوش ملف توقيتات، بيقول كده صراحةً.
     */
    /**
     * شريط التقدم بيتسحب فعلاً: وهو ماسك التحديث التلقائي بيقف، والوقت المعروض بيتحدّث
     * مع صبعه، وأول ما يسيب بيتنقل (seekTo) والتشغيل يكمّل — والآية اللي وقف عليها
     * بتبقى هي الحالية، فالعنوان والظل والتكرار يتبعوها.
     */
    private fun wireSeekBar() {
        val bar = findViewById<android.widget.SeekBar>(R.id.playerProgress) ?: return
        bar.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onStartTrackingTouch(sb: android.widget.SeekBar) {
                seeking = true
            }

            override fun onProgressChanged(sb: android.widget.SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser || !prepared) return
                val mp = player ?: return
                val duration = runCatching { mp.duration }.getOrDefault(0)
                if (duration <= 0) return
                paintPlayerLabelAt(mp, (duration.toLong() * progress / 1000L).toInt())
            }

            override fun onStopTrackingTouch(sb: android.widget.SeekBar) {
                val mp = player
                if (!prepared) { seeking = false; return }
                val duration = runCatching { mp?.duration ?: 0 }.getOrDefault(0)
                if (mp != null && duration > 0) {
                    val ms = (duration.toLong() * sb.progress / 1000L).toInt()
                    runCatching { mp.seekTo(ms) }
                    // الآية اللي اتنقل عليها بقت الحالية — العنوان بيتحدّث لها مش يفضل على القديمة
                    val segment = com.gprayer.app.core.AyahTimings.at(
                        this@MushafReaderActivity, Prefs.quranReciter, surah, ms.toLong()
                    )
                    if (segment != null) {
                        ayah = segment.ayah
                        Prefs.continueAyah = segment.ayah
                        repeatsDone = 0
                        image.highlight = null
                        paintBar()
                    }
                    if (recitationWanted && !mp.isPlaying) runCatching { mp.start() }
                    paintPlayerLabelAt(mp, ms)
                }
                seeking = false
            }
        })
    }

    /** نفس سطر المشغّل، بس على زمن معيّن — عشان السحب يبان فورًا. */
    private fun paintPlayerLabelAt(mp: android.media.MediaPlayer, position: Int) {
        val duration = runCatching { mp.duration }.getOrDefault(0)
        if (duration <= 0) return
        val hasTimings = com.gprayer.app.core.AyahTimeline.isTimed(this, Prefs.quranReciter, surah)
        findViewById<TextView>(R.id.playerSub).text = reciterName()
        findViewById<TextView>(R.id.playerLabel).text = getString(
            if (hasTimings) R.string.mushaf_player_label_time else R.string.mushaf_player_label_running,
            QuranAudio.displayName(this, QuranAudio.reciter(this, Prefs.quranReciter)),
            QuranMeta.name(surah),
            clock(position),
            clock(duration)
        )
    }

    private fun paintPlayerLabel(mp: android.media.MediaPlayer) {
        val duration = runCatching { mp.duration }.getOrDefault(0)
        if (duration <= 0) return
        val position = runCatching { mp.currentPosition }.getOrDefault(0)
        val hasTimings = com.gprayer.app.core.AyahTimeline.isTimed(this, Prefs.quranReciter, surah)
        findViewById<TextView>(R.id.playerSub).text = reciterName()
        findViewById<TextView>(R.id.playerLabel).text = getString(
            if (hasTimings) R.string.mushaf_player_label_time else R.string.mushaf_player_label_running,
            QuranAudio.displayName(this, QuranAudio.reciter(this, Prefs.quranReciter)),
            QuranMeta.name(surah),
            clock(position),
            clock(duration)
        )
    }

    /** ٣:٠٧ — زمن المشغّل نفسه، بيتحدّث مع كل نبضة من onPrepared/tick */
    private fun clock(ms: Int): String =
        com.gprayer.app.core.Digits.of(com.gprayer.app.core.Formats.clock(ms.toLong()))

    // ------------------------------------------------------------------ المشغّل المفتوح
    /**
     * المشغّل واحد مش اتنين: الشريط المقفول ٤٢dp، ولما يتفتح بقى شيت ٢٣٩dp بنفس الهوية
     * ونفس الألوان — نفس العناصر في الحالتين (عنوان · تقدم · تحكم · قارئ).
     */
    private var readerPlayer: com.gprayer.app.ui.ReaderFullPlayer? = null
    private var repeatAyah = false
    private var reciterAccordionOpen = false
    private var fullTick: Runnable? = null

    /**
     * المشغل الكامل — نفس مكوّن القارئ النصي بالحرف (`ReaderFullPlayer`)،
     * مش نسخة تانية: شيت ١٧٦dp، عنوان وساعة في صف واحد، تقدم، تشغيل، تكرار، كارت القارئ.
     * ولما يفتح: الدرج والبالونة يتقفلوا الأول (خطأ ٢).
     */
    private fun showFullPlayer() {
        runCatching { if (drawer.visibility == View.VISIBLE) closeDrawer() }
        runCatching { closeBalloon() }
        val p = readerPlayer ?: com.gprayer.app.ui.ReaderFullPlayer(
            this,
            palette,
            onPlayPause = { toggleRecitation(); showFullPlayer() },
            onPrev = { stepAyah(-1); showFullPlayer() },
            onNext = { stepAyah(1); showFullPlayer() },
            onSeek = { },
            onReciter = { showReciters() },
            onDownload = {
                val done = runCatching {
                    com.gprayer.app.core.QuranAudio.downloadResult(this, Prefs.quranReciter, surah)
                }.isSuccess
                android.widget.Toast.makeText(
                    this,
                    if (done) getString(R.string.mushaf_recitation_downloaded, QuranMeta.name(surah)) else getString(R.string.mushaf_download_failed_short),
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            },
            onRepeatToggle = { on -> repeatAyah = on }
        ).also { readerPlayer = it }
        p.show(
            getString(R.string.balloon_header, Digits.of(ayah.toString()), QuranMeta.name(surah)),
            0L,
            0L,
            recitationWanted
        )
        startFullTick()
    }

    private fun startFullTick() {
        val root = findViewById<View>(R.id.mushafRoot)
        fullTick?.let { root?.removeCallbacks(it) }
        val tick = object : Runnable {
            override fun run() {
                val p = readerPlayer ?: return
                if (!p.isOpen) return
                val mp = player
                val pos = if (mp != null && prepared) runCatching { mp.currentPosition.toLong() }.getOrDefault(0L) else 0L
                val dur = if (mp != null && prepared) runCatching { mp.duration.toLong() }.getOrDefault(0L) else 0L
                p.update(
                    getString(R.string.balloon_header, Digits.of(ayah.toString()), QuranMeta.name(surah)),
                    pos,
                    dur,
                    recitationWanted
                )
                keepRepeat()
                root?.postDelayed(this, 400)
            }
        }
        fullTick = tick
        root?.postDelayed(tick, 300)
    }

    private fun hideFullPlayer() {
        readerPlayer?.hide()
        val root = findViewById<View>(R.id.mushafRoot)
        fullTick?.let { root?.removeCallbacks(it) }
        fullTick = null
    }

    private fun keepRepeat() {
        if (!repeatAyah) return
        val mp = player ?: return
        if (!prepared) return
        runCatching {
            val seg = com.gprayer.app.core.AyahTimings.segment(this, Prefs.quranReciter, surah, ayah)
                ?: return@runCatching
            if (mp.currentPosition >= seg.endMs.toInt()) mp.seekTo(seg.startMs.toInt())
        }
    }

    /** السابق/التالي: خطوة آية واحدة جوه نفس السورة، والتظليل يتبعها. */
    private fun stepAyah(delta: Int) {
        val mp = player ?: return
        if (!prepared) return
        val next = (ayah + delta).coerceIn(1, 286)
        if (next == ayah) return
        val seg = runCatching {
            com.gprayer.app.core.AyahTimings.segment(this, Prefs.quranReciter, surah, next)
        }.getOrNull() ?: return
        ayah = next
        runCatching { mp.seekTo(seg.startMs.toInt()) }
        runCatching { image.highlight = "$surah:$next" }
    }

    private fun stopRecitation() {
        recitationWanted = false
        prepared = false
        android.util.Log.i(AUDIO_TAG, "recitation stopped by the reader")
        player?.release()
        player = null
        findViewById<View>(R.id.playerBar).visibility = View.GONE
        pageBottomSpace()
        findViewById<android.widget.ScrollView>(R.id.pageScroll).apply {
            clipToPadding = false
            setPadding(paddingLeft, paddingTop, paddingRight, 0)
        }
        paintPlayButton()
    }

    /** The bar under the page: the juz, the page number, and the surah's name. */
    private fun paintBar() {
        val surahView = findViewById<TextView>(R.id.barSurah)
        val juzView = findViewById<TextView>(R.id.barJuz)
        val pageView = findViewById<TextView>(R.id.barPage)
        surahView.text = QuranMeta.name(surah)
        juzView.text = getString(R.string.mushaf_juz_value, Digits.of(QuranPages.juzOfPage(this, page).toString()))
        pageView.text = Digits.of(page.toString())
        Fonts.body(surahView, this)
        Fonts.body(juzView, this)
        Fonts.body(pageView, this)
    }

    /** فتح الدرج بيوقف الحركة مؤقتاً، وقفله بيرجّعها من نفس المكان. */
    private var resumeAfterDrawer = false

    /** ضغطة مزدوجة: تحط علامة على الآية اللي تحت الإصبع (أو أول آية في الصفحة)، وتشيلها لو موجودة. */
    private fun toggleMark(verse: String?) {
        val parts = verse?.split(":")
        val s = parts?.getOrNull(0)?.toIntOrNull()
        val a = parts?.getOrNull(1)?.toIntOrNull()
        // زي وضع النصي بالظبط: لو الإصبع مش على آية، العلامة على أول آية في الصفحة
        val first = runCatching { com.gprayer.app.core.QuranPages.rangeOf(this, page)?.first }.getOrNull()
        val markSurah = s ?: first?.first ?: surah
        val markAyah = a ?: first?.second ?: 1
        if (com.gprayer.app.core.ReadingHistory.hasMark(this, markSurah, markAyah)) {
            com.gprayer.app.core.ReadingHistory.removeMark(this, markSurah, markAyah)
            android.widget.Toast.makeText(this, R.string.mushaf_mark_removed, android.widget.Toast.LENGTH_SHORT).show()
        } else {
            com.gprayer.app.core.ReadingHistory.addMark(this, markSurah, markAyah)
            android.widget.Toast.makeText(this, R.string.bookmark_added, android.widget.Toast.LENGTH_SHORT).show()
        }
        image.invalidate()
    }

    private fun logFajrSeconds() {
        // SPEC (128): تشخيص فرق الدقيقة في طريقة الهيئة المصرية — نفس الرقم اللي الشاشة
        // بترسمه، بالثواني، عشان يتقارن مع اللي الودجت بيرسمه.
        runCatching {
            val t = com.gprayer.app.core.TimesRepository.day(java.time.LocalDate.now(com.gprayer.app.core.Prefs.zone()))
                .atOrNull(com.gprayer.app.core.Prayer.FAJR)
            android.util.Log.d("GpTimes", "fajr app=" + t + " epoch=" + (t?.toInstant()?.toEpochMilli() ?: -1))
        }
    }

    private fun openDrawer() {
        android.util.Log.d("GpDrawer", "openDrawer called")
        closeBalloon()
        resumeAfterDrawer = autoScrolling
        if (autoScrolling) stopAutoScroll()
        drawer.visibility = View.VISIBLE
        // تعتيم خلف الدرج: من غيره صفوف الدرج بتختلط بنص المصحف
        findViewById<View>(R.id.drawerScrim)?.visibility = View.VISIBLE
        // SPEC (121): الدرج مايسقطش التطبيق. أي استثناء في بناء صفوفه كان بيقفل الشاشة
        // ويرجّع المستخدم للهوم، فيبان كإن زر ☰ مش شغال.
        try {
            buildDrawer()
        } catch (t: Throwable) {
            android.util.Log.e("GpDrawer", "buildDrawer failed", t)
            android.widget.Toast.makeText(this, R.string.mushaf_browse, android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    private fun closeDrawer() {
        drawer.visibility = View.GONE
        findViewById<View>(R.id.drawerScrim)?.visibility = View.GONE
        // «لما بشغلو واقفل الدرج بيوقف التمرير»: القفل مبقاش يوقف التمرير
        if (resumeAfterDrawer && Prefs.mushafScrollMode != 0 && !autoScrolling) {
            autoScrolling = true
            paintAutoButton()
            turnHandler.postDelayed(turnTask, STEP_MS)
        }
        resumeAfterDrawer = false
    }

    /** Arabic reads the printed page; any other language gets the switch to its own translation. */
    private fun foreignReader(): Boolean {
        val tag = resources.configuration.locales[0].language
        return tag.isNotEmpty() && tag != "ar"
    }

    /**
     * SPEC (136): الشكل المعتمد من محمد — درج سفلي، ٣ أعمدة × ٣ صفوف، كل بند كارت أبيض
     * بأيقونة ذهبية والاسم تحته بس، ومن غير أي سطر وصف. باقي الأدوات القديمة تحت زر «المزيد»
     * عشان لا يوجد وظيفة تتوه (بحث · تفاسير · تلاوة · قراءة · تنزيل الملاحق).
     */
    private fun buildDrawer() {
        val column = findViewById<LinearLayout>(R.id.drawerColumn)
        column.removeAllViews()
        // SPEC 2.0.5: مجموعات بعناوين — الأساسي فوق، فاصل، والثانوي تحت
        // الموك: ٧ صفوف بس في الدرج — مفيش عنوان مجموعة ولا قسم «العرض»
        // قرار محمد: الدرج ٧ صفوف قايمة زي الموك — أيقونة على اليمين، الاسم، القيمة، سهم
        val rows = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // الموك: الصفوف جوه كارت مستدير أفتح من اللوحة، بهامش 6dp يمين وشمال
            background = roundedCard()
        }
        rows.addView(drawerRow(getString(R.string.panel_mushaf), if (Prefs.mushafTextMode) getString(R.string.mushaf_mode_text) else getString(R.string.mushaf_mode_image), R.drawable.ic_m_menu_book) {
            // التبديل لازم يحصل على الشاشة نفسها: الوضع التاني بيتفتح على نفس الآية
            Prefs.continueSurah = surah
            Prefs.continueAyah = ayah
            if (Prefs.mushafTextMode) {
                Prefs.mushafTextMode = false
                startActivity(Intent(this, MushafReaderActivity::class.java)
                    .putExtra(MushafReaderActivity.EXTRA_SURAH, surah)
                    .putExtra(MushafReaderActivity.EXTRA_AYAH, ayah))
            } else {
                Prefs.mushafTextMode = true
                startActivity(Intent(this, QuranReaderActivity::class.java)
                    .putExtra(QuranReaderActivity.EXTRA_SURAH, surah)
                    .putExtra(QuranReaderActivity.EXTRA_AYAH, ayah))
            }
            finish()
        })
        rows.addView(drawerRow(getString(R.string.panel_search_verses), "", R.drawable.ic_m_search, chevron = true) {
            startActivity(Intent(this, QuranSearchActivity::class.java))
        })
        rows.addView(drawerRow(getString(R.string.panel_index), "", R.drawable.ic_nav_index, chevron = true) {
            startActivity(Intent(this, QuranActivity::class.java))
        })
        // طلب محمد: قائمة القرّاء منسدلة جوه الدرج — مستطيل بنفس عرض السطر يفتح تحته،
        // تختار قارئ → يتقفل والسطر يعرض الاسم الجديد. مفيش شيت ولا صفحة جوه صفحة.
        rows.addView(drawerRow(
            getString(R.string.panel_choose_reciter),
            reciterName(),
            R.drawable.ic_reader_listen,
            chevron = true,
            chevronGlyph = if (reciterAccordionOpen) "\u25B4" else "\u25BE"
        ) {
            reciterAccordionOpen = !reciterAccordionOpen
            buildDrawer()
        })
        if (reciterAccordionOpen) {
            val list = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = roundedCard()
                setPadding(dp(6f), dp(4f), dp(6f), dp(6f))
            }
            runCatching { QuranAudio.reciters(this).filter { it.complete } }.getOrDefault(emptyList())
                .forEach { r ->
                    val picked = r.code == Prefs.quranReciter
                    list.addView(TextView(this).apply {
                        text = (if (picked) "\u2713  " else "") + QuranAudio.displayName(this@MushafReaderActivity, r)
                        textSize = 14f
                        setTextColor(if (picked) palette.gold else palette.text)
                        gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
                        setPadding(dp(12f), dp(11f), dp(12f), dp(11f))
                        isClickable = true
                        Fonts.body(this, this@MushafReaderActivity, picked)
                        setOnClickListener {
                            Prefs.quranReciter = r.code
                            reciterAccordionOpen = false
                            buildDrawer()
                        }
                    }, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                }
            val scroller = android.widget.ScrollView(this).apply {
                isFillViewport = false
                addView(list, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
            rows.addView(scroller, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(210f)).apply {
                marginStart = dp(6f); marginEnd = dp(6f); bottomMargin = dp(6f)
            })
        }
        rows.addView(drawerRow(getString(R.string.panel_marks), "", R.drawable.ds_bookmark, chevron = true) {
            startActivity(
                Intent(this, ReadingLogActivity::class.java)
                    .putExtra(ReadingLogActivity.EXTRA_MARKS_ONLY, true)
            )
        })
        rows.addView(drawerRow(getString(R.string.panel_autoscroll), if (Prefs.mushafScrollMode != 0) getString(R.string.on) else getString(R.string.off), R.drawable.ic_m_speed) {
            // نفس مسار زرار الشريط بالظبط: بيبدأ ويوقف السكرول فعلاً، مش بيحفظ الإعداد بس
            toggleAutoScroll()
            buildDrawer()
        })
        rows.addView(drawerRow(getString(R.string.panel_repeat_ayah), repeatName(), R.drawable.ic_m_repeat, divider = false, chevron = true) {
            Prefs.mushafRepeat = (Prefs.mushafRepeat + 1) % 5
            buildDrawer()
        })
        column.addView(rows, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ).apply { marginStart = dp(6f); marginEnd = dp(6f) })
        // الدرج بياخد حوالي تلت الشاشة وبيتمرّر جواه
        // اللوحة بقت كاملة الطول من اليمين — مفيش ارتفاع محسوب
    }

    /** عنوان مجموعة جوه الدرج — بيقول للمستخدم هو فين، بدل قايمة طويلة بلا تقسيم. */
    private fun drawerGroup(label: Int): View = TextView(this).apply {
        text = getString(label)
        textSize = 12.5f
        setTextColor(palette.gold)
        setPadding(dp(4f), dp(10f), dp(4f), dp(4f))
        Fonts.body(this, this@MushafReaderActivity, true)
    }

    /** فاصل رفيع بين الأساسي والثانوي. */
    private fun drawerDivider(): View = View(this).apply {
        setBackgroundColor(palette.stroke)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1f))
        ).apply { topMargin = dp(8f); bottomMargin = dp(2f) }
    }

    /** بند واحد في الشبكة: اسم + أيقونة + (اختياري) نقطة حالة */
    private class Tile(val label: String, val icon: Int, val dot: Boolean = false, val onClick: () -> Unit)

    private fun tiles(): List<Tile> = listOf(
        Tile(getString(R.string.drawer_mushaf), R.drawable.ic_m_menu_book) {
            // «المصحف» بيفتح الوضع النصي على نفس الموضع اللي القارئ واقف عليه
            Prefs.continueSurah = surah
            Prefs.continueAyah = ayah
            startActivity(
                Intent(this, QuranReaderActivity::class.java)
                    .putExtra(QuranReaderActivity.EXTRA_SURAH, surah)
                    .putExtra(QuranReaderActivity.EXTRA_AYAH, ayah)
                    .putExtra(QuranReaderActivity.EXTRA_FROM_PAGE, true)
            )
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
        // الصف التاني: الحفظ · العلامات · التمرير
        Tile(getString(R.string.drawer_scroll), R.drawable.ic_m_speed) { showScrollOptions() }
    )

    private fun tileGrid(): View {
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val gap = resources.getDimensionPixelSize(R.dimen.sheet_gap)
        val tileH = resources.getDimensionPixelSize(R.dimen.sheet_tile_height)
        // التخطيط المعتمد: ٤ فوق و٣ تحت، والصف التاني بيتوزّع على نفس عرض الأول
        val rows = listOf(tiles().take(4), tiles().drop(4))
        rows.forEach { row ->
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
        val box = android.widget.FrameLayout(this)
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
        val name = TextView(this).apply {
            text = tile.label
            textSize = resources.getDimension(R.dimen.sheet_tile_label) / resources.displayMetrics.scaledDensity
            setTextColor(palette.text)
            gravity = Gravity.CENTER
            maxLines = 1
            Fonts.body(this, this@MushafReaderActivity)
        }
        cell.addView(name, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6f) })
        box.addView(cell, android.widget.FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        if (tile.dot) {
            // نقطة خضرا صغيرة في الركن لما التجويد مفعّل
            val dot = View(this).apply {
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(0xFF34C759.toInt())
                }
            }
            box.addView(dot, android.widget.FrameLayout.LayoutParams(dp(7f), dp(7f),
                Gravity.TOP or Gravity.END).apply { topMargin = dp(8f); marginEnd = dp(8f) })
        }
        return box
    }

    private var displayOpen = false

    /** «العرض» المطوي: خمسة صفوف تظهر لما تدوس على العنوان. */
    private fun displayToggle(): View {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val head = TextView(this).apply {
            text = if (displayOpen) getString(R.string.mushaf_display_open) else getString(R.string.mushaf_display_closed)
            textSize = 13f
            setTextColor(palette.gold)
            setPadding(dp(10f), dp(12f), dp(10f), dp(8f))
            Fonts.body(this, this@MushafReaderActivity, true)
            setOnClickListener { displayOpen = !displayOpen; buildDrawer() }
        }
        wrap.addView(head)
        if (displayOpen) {
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = roundedCard()
            }
            box.addView(drawerRow(getString(R.string.mushaf_display_mode), if (Prefs.mushafTextMode) getString(R.string.mushaf_mode_text) else getString(R.string.mushaf_mode_image), 0) {
                Prefs.mushafTextMode = !Prefs.mushafTextMode
                buildDrawer()
            })
            box.addView(drawerRow(getString(R.string.mushaf_font_size), com.gprayer.app.core.Digits.of(Prefs.quranLargeSize.toString()), 0) {
                Prefs.quranLargeSize = if (Prefs.quranLargeSize >= 40) 20 else Prefs.quranLargeSize + 2
                buildDrawer()
            })
            box.addView(drawerRow(getString(R.string.mushaf_scroll_speed), com.gprayer.app.core.Digits.of(Prefs.mushafScrollSpeed.toString()), 0) {
                Prefs.mushafScrollSpeed = if (Prefs.mushafScrollSpeed >= 10) 1 else Prefs.mushafScrollSpeed + 1
                buildDrawer()
            })
            box.addView(drawerRow(getString(R.string.mushaf_page_direction), getString(R.string.mushaf_direction_horizontal), 0) {
                toastShort(getString(R.string.mushaf_vertical_next))
            })
            box.addView(drawerRow(getString(R.string.mushaf_night_mode), if (Prefs.mushafDarkPage) getString(R.string.on) else getString(R.string.off), 0) {
                Prefs.mushafDarkPage = !Prefs.mushafDarkPage
                recreate()
            })
            wrap.addView(box)
        }
        return wrap
    }

    private fun toastShort(message: String) {
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun moreSections(column: LinearLayout) {
        val sections = ArrayList<Pair<Int, List<View>>>()
        if (foreignReader()) {
            sections.add(
                R.string.mushaf_section_mode to listOf(
                    drawerRow(
                        getString(if (mineLanguage) R.string.mushaf_mode_mine else R.string.mushaf_mode_mushaf),
                        getString(if (mineLanguage) R.string.mushaf_mode_on else R.string.mushaf_mode_off),
                        R.drawable.ic_m_menu_book
                    ) {
                        mineLanguage = !mineLanguage
                        Prefs.mushafMineLanguage = mineLanguage
                        buildDrawer()
                    }
                )
            )
        }
        sections.add(
            R.string.mushaf_section_tafsir to listOf(
                drawerRow(getString(R.string.mushaf_search), "", R.drawable.ic_m_search) {
                    startActivity(Intent(this, QuranSearchActivity::class.java))
                },
                drawerRow(getString(R.string.mushaf_tafsir), "", R.drawable.ic_tool_book_leaf) { openSheet(1) },
                drawerRow(getString(R.string.panel_words), "", R.drawable.ic_b_words) { openSheet(2) },
                drawerRow(getString(R.string.panel_asbab), "", R.drawable.ic_tool_book) { openSheet(3) }
            )
        )
        sections.add(
            R.string.mushaf_section_recite to listOf(
                drawerRow(getString(R.string.panel_listen), reciterName(), R.drawable.ic_reader_listen) {
                    startRecitation()
                    closeDrawer()
                },
                drawerRow(getString(R.string.mushaf_repeat), repeatName(), R.drawable.ic_m_repeat) {
                    Prefs.mushafRepeat = (Prefs.mushafRepeat + 1) % 5
                    buildDrawer()
                },
                drawerRow(
                    getString(R.string.mushaf_stop_at_ayah),
                    getString(if (Prefs.mushafStopAtAyah) R.string.mushaf_state_on else R.string.mushaf_state_off),
                    R.drawable.ic_m_repeat
                ) {
                    Prefs.mushafStopAtAyah = !Prefs.mushafStopAtAyah
                    buildDrawer()
                },
                drawerRow(getString(R.string.mushaf_auto_turn), autoTurnName(), R.drawable.ic_m_speed) {
                    showScrollOptions()
                }
            )
        )
        val dark = Prefs.theme != com.gprayer.app.core.AppTheme.WHITE
        sections.add(
            R.string.mushaf_section_reading to listOf(
                drawerRow(
                    getString(R.string.mushaf_reading_mode),
                    getString(if (Prefs.mushafTextMode) R.string.mushaf_mode_text else R.string.mushaf_mode_pages),
                    R.drawable.ic_m_menu_book
                ) {
                    Prefs.mushafTextMode = true
                    startActivity(
                        Intent(this, QuranReaderActivity::class.java)
                            .putExtra(QuranReaderActivity.EXTRA_SURAH, surah)
                            .putExtra(QuranReaderActivity.EXTRA_AYAH, ayah)
                            .putExtra(QuranReaderActivity.EXTRA_FROM_PAGE, true)
                    )
                    finish()
                },
                drawerRow(
                    getString(R.string.mushaf_section_options_night),
                    getString(if (dark) R.string.mushaf_state_on else R.string.mushaf_state_off),
                    if (dark) R.drawable.ic_moon else R.drawable.ic_sun
                ) {
                    Prefs.theme = if (dark) com.gprayer.app.core.AppTheme.WHITE else com.gprayer.app.core.AppTheme.DARK
                    recreate()
                },
                drawerRow(getString(R.string.mushaf_settings), "", R.drawable.ic_m_settings) {
                    startActivity(Intent(this, SettingsActivity::class.java))
                }
            )
        )
        sections.add(
            R.string.mushaf_section_downloads to listOf(
                drawerRow(getString(R.string.mushaf_download_all), "", R.drawable.ic_m_download) {
                    downloadWholeMushaf()
                },
                drawerRow(getString(R.string.downloads_title), "", R.drawable.ic_m_download) {
                    startActivity(Intent(this, DownloadsActivity::class.java))
                }
            )
        )

        sections.forEachIndexed { index, (titleRes, rows) ->
            val open = index !in collapsedSections
            column.addView(drawerHeader(titleRes, open) {
                if (open) collapsedSections.add(index) else collapsedSections.remove(index)
                buildDrawer()
            })
            if (open) {
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = roundedCard()
                    setPadding(0, dp(6f), 0, dp(6f))
                }
                rows.forEach { card.addView(it) }
                column.addView(card, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginStart = dp(6f)
                    marginEnd = dp(6f)
                    bottomMargin = dp(10f)
                })
            }
        }
    }

    private fun drawerHeader(titleRes: Int, open: Boolean, onClick: () -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18f), dp(6f), dp(18f), dp(2f))
            isClickable = true
            setOnClickListener { onClick() }
        }
        val title = TextView(this).apply {
            text = getString(titleRes)
            textSize = 12f
            setTextColor(palette.muted)
            Fonts.body(this, this@MushafReaderActivity, isBold = true)
        }
        row.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val chevron = TextView(this).apply {
            text = if (open) "\u25B4" else "\u25BE"
            textSize = 12f
            setTextColor(palette.muted)
        }
        row.addView(chevron)
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        wrap.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(36f)))
        return wrap
    }

    /** The readers, right here: the recitation starts with the one that is picked. */
    private fun showReciters() {
        val reciters = QuranAudio.reciters(this).filter { it.complete }
        if (reciters.isEmpty()) return
        val current = reciters.indexOfFirst { it.code == Prefs.quranReciter }
        showReciterSheet(reciters, current)
    }

    /** للاختبارات: تفتح لستة القرّاء. */
    internal fun openReciterSheetForTest() = showReciters()

    private var reciterSheet: View? = null

    private fun closeReciterSheet() {
        reciterSheet?.let { sheet -> (sheet.parent as? ViewGroup)?.removeView(sheet) }
        reciterSheet = null
    }

    /**
     * لستة القرّاء بتصميم التطبيق: كارت بحدود مدورة، صفوف كاملة العرض،
     * وعلامة صح ذهبية على القارئ المختار — بدل حوار أندرويد الافتراضي.
     */
    private fun showReciterSheet(reciters: List<QuranAudio.Reciter>, current: Int) {
        val root = findViewById<ViewGroup>(android.R.id.content) ?: return
        closeReciterSheet()
        val scrim = android.widget.FrameLayout(this).apply {
            setBackgroundColor(0xB3000000.toInt())
            isClickable = true
            setOnClickListener { closeReciterSheet() }
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(18f).toFloat()
                setColor(palette.card)
                setStroke(Math.max(1, dp(1f)), palette.stroke)
            }
            setPadding(0, dp(8f), 0, dp(10f))
        }
        card.addView(TextView(this).apply {
            text = getString(R.string.mushaf_choose_reciter)
            textSize = 14.5f
            setTextColor(palette.gold)
            setPadding(dp(16f), dp(12f), dp(16f), dp(10f))
            Fonts.body(this, this@MushafReaderActivity, isBold = true)
        })
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        reciters.forEachIndexed { i, reciter ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(52f)
                setPadding(dp(16f), dp(10f), dp(16f), dp(10f))
                isClickable = true
            }
            row.addView(TextView(this@MushafReaderActivity).apply {
                text = QuranAudio.displayName(this@MushafReaderActivity, reciter) + if (reciter.riwayah.isNotBlank()) " · " + reciter.riwayah else ""
                textSize = 14f
                setTextColor(if (i == current) palette.gold else palette.text)
                Fonts.body(this, this@MushafReaderActivity, i == current)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (i == current) {
                row.addView(TextView(this@MushafReaderActivity).apply {
                    text = "✓"
                    textSize = 16f
                    setTextColor(palette.gold)
                }, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = dp(10f) })
            }
            row.setOnClickListener {
                closeReciterSheet()
                Prefs.quranReciter = reciter.code
                buildDrawer()
                startRecitation()
            }
            list.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        card.addView(android.widget.ScrollView(this).apply { addView(list) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(340f)))
        scrim.addView(card, android.widget.FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.CENTER
            marginStart = dp(20f)
            marginEnd = dp(20f)
        })
        root.addView(scrim, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        reciterSheet = scrim
    }

    private fun reciterName(): String =
        QuranAudio.displayName(this, QuranAudio.reciter(this, Prefs.quranReciter))

    /** A line that only says where the thing lives now; it opens nothing. */
    private fun statusRow(label: String, value: String, iconRes: Int = 0): View =
        drawerRow(label, value, iconRes, onClick = null)

    private fun drawerRow(
        label: String,
        value: String,
        iconRes: Int = 0,
        divider: Boolean = true,
        chevron: Boolean = false,
        chevronGlyph: String? = null,
        onClick: (() -> Unit)? = null
    ): View {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            // SPEC (135): صف أوسع وأهدى — أيقونة ٢٠dp وعنوان ١٥sp ومسافة ١٨dp من الجنب،
            // ومن غير خط فاصل تحت كل صف: الفصل بقى بين المجموعات بس.
            setPadding(dp(15f), dp(16f), dp(15f), dp(16f))
            isClickable = true
            onClick?.let { action -> setOnClickListener { action() } }
        }
        if (iconRes != 0) {
            // الموك: أيقونة في دايرة ملوّنة شفافة في أول الصف
            val badge = android.widget.FrameLayout(this).apply {
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor((palette.gold and 0x00FFFFFF) or 0x1F000000)
                }
            }
            badge.addView(android.widget.ImageView(this).apply {
                setImageResource(iconRes)
                setColorFilter(if (onClick == null) palette.muted else palette.gold)
            }, android.widget.FrameLayout.LayoutParams(dp(12f), dp(12f), Gravity.CENTER))
            val lp = LinearLayout.LayoutParams(dp(20f), dp(20f))
            lp.marginEnd = dp(10f)
            row.addView(badge, lp)
        }
        val name = TextView(this).apply {
            text = label
            textSize = 15f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setTextColor(palette.text)
            Fonts.body(this, this@MushafReaderActivity)
        }
        row.addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (value.isNotEmpty()) {
            val v = TextView(this).apply {
                text = value
                textSize = 12.5f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTextColor(palette.muted)
                Fonts.body(this, this@MushafReaderActivity)
            }
            row.addView(v)
        }
        if (chevronGlyph != null) {
            row.addView(TextView(this).apply {
                text = chevronGlyph
                textSize = 12f
                setTextColor(palette.muted)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(6f) })
        } else if (chevron) {
            row.addView(android.widget.ImageView(this).apply {
                setImageResource(R.drawable.ic_chevron_left)
                setColorFilter(palette.muted)
            }, LinearLayout.LayoutParams(dp(12f), dp(12f)).apply { marginStart = dp(6f) })
        }
        wrap.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52f)))
        // فاصل رفيع 1dp بين الصفوف زي الموك (ما عدا آخر صف)
        if (divider) {
            wrap.addView(View(this).apply { setBackgroundColor(palette.stroke) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1f))).apply {
                    marginStart = dp(15f)
                    marginEnd = dp(15f)
                })
        }
        return wrap
    }

    /** كارت بحواف مدوّرة — وحدة الشكل في الدرج كله */
    private fun roundedCard(): android.graphics.drawable.GradientDrawable =
        android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = dp(14f).toFloat()
            setColor(palette.card)
        }

    private fun drawerSection(titleRes: Int): View = TextView(this).apply {
        text = getString(titleRes)
        textSize = 12.5f
        setTextColor(palette.gold)
        setPadding(dp(14f), dp(14f), dp(14f), dp(6f))
        Fonts.body(this, this@MushafReaderActivity, isBold = true)
    }

    /** The verse sheet on one of its tabs: 1 tafsir, 2 the words, 3 why it came down. */
    private fun openSheet(tab: Int) {
        closeDrawer()
        AyahSheet(this, palette, surah, ayah.coerceAtLeast(1), tab).show()
    }

    /**
     * SPEC (137): كارت «التمرير» — عشر اختيارات في نافذة واحدة:
     * إيقاف · خمس سرعات للتمرير الرأسي المستمر · أربع مدد لتقليب الصفحة (٥/١٠/٢٠/٣٠ ثانية).
     * الاختيار بيبدأ فورًا، وبيتفضل محفوظ، واللمسة على الصفحة بتوقفه.
     */
    private fun showScrollOptions() {
        closeDrawer()
        val labels = ArrayList<String>(15)
        labels.add(getString(R.string.scroll_off))
        for (level in 1..10) {
            labels.add(getString(R.string.scroll_vertical_short) + " — " + verticalSpeedName(level))
        }
        for (seconds in intArrayOf(5, 10, 20, 30)) {
            labels.add(getString(R.string.scroll_flip_short) + " — " + seconds.toString() + "s")
        }
        // الاختيار الحالي: 0 إيقاف، 1..5 سرعات، 6..9 مدد
        // الفهرس 0 = إيقاف، 1..5 = السرعات، 6..9 = المدد. السرعة ١ كانت بتظهر «إيقاف»
        // لأن الفهرس كان speed−1.
        val current = when (Prefs.mushafScrollMode) {
            1 -> Prefs.mushafScrollSpeed.coerceIn(1, 10)
            2 -> 11 + when (Prefs.mushafFlipSeconds) { 5 -> 0; 10 -> 1; 20 -> 2; else -> 3 }
            else -> 0
        }
        android.app.AlertDialog.Builder(this)
            .setTitle(R.string.drawer_scroll)
            .setSingleChoiceItems(labels.toTypedArray(), current) { dialog, which ->
                when {
                    which == 0 -> { Prefs.mushafScrollMode = 0; stopAutoScroll() }
                    which <= 10 -> {
                        Prefs.mushafScrollMode = 1
                        Prefs.mushafScrollSpeed = which
                        scheduleAutoTurn()
                    }
                    else -> {
                        Prefs.mushafScrollMode = 2
                        Prefs.mushafFlipSeconds = when (which) { 11 -> 5; 12 -> 10; 13 -> 20; else -> 30 }
                        scheduleAutoTurn()
                    }
                }
                dialog.dismiss()
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    /** SPEC (135): الإعراب والبلاغة من الدرج — نفس نافذة البالونة على نفس الآية. */
    private fun openSource(kind: String) {
        closeDrawer()
        AyahSourceDialog.show(this, palette, kind, surah, ayah.coerceAtLeast(1))
    }

    private fun repeatName(): String = when (Prefs.mushafRepeat) {
        1 -> getString(R.string.mushaf_repeat_2)
        2 -> getString(R.string.mushaf_repeat_3)
        3 -> getString(R.string.mushaf_repeat_5)
        4 -> getString(R.string.mushaf_repeat_surah)
        else -> getString(R.string.mushaf_state_off)
    }

    private var downX = 0f
    private var downY = 0f
    private var downAt = 0L

    /** هل اللمسة دي على الصفحة نفسها، ولا على شريط أو زرار؟ */
    private fun onThePage(rawX: Float, rawY: Float): Boolean {
        val scroll = findViewById<android.widget.ScrollView>(R.id.pageScroll) ?: return false
        val loc = IntArray(2)
        scroll.getLocationOnScreen(loc)
        return rawX >= loc[0] && rawX <= loc[0] + scroll.width &&
            rawY >= loc[1] && rawY <= loc[1] + scroll.height
    }

    /** A swipe across the page turns it, the way the printed book turns. */
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        when (ev.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                downX = ev.x; downY = ev.y; downAt = System.currentTimeMillis()
            }
            // CANCEL بييجي لما الـScrollView ياخد الإيماءة لنفسه: من غيره سحب كتير كان بيضيع
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                val dx = ev.x - downX
                val dy = ev.y - downY
                val quick = System.currentTimeMillis() - downAt < 700
                if (Math.abs(dx) < dp(12f) && Math.abs(dy) < dp(12f) && autoScrolling &&
                    drawer.visibility != View.VISIBLE && onThePage(ev.rawX, ev.rawY)
                ) {
                    // «ويتوقف بلمسة واحدة على الشاشة» — لمسة على الصفحة نفسها، مش على الدرج
                    stopAutoScroll()
                    return super.dispatchTouchEvent(ev)
                }
                if (quick && Math.abs(dx) > dp(48f) && Math.abs(dx) > Math.abs(dy) * 1.2f) {
                    // «اتجاه السحب يتبع لغة الواجهة»: in Arabic the page turns from left to
                    // right, in a left-to-right language the other way round
                    // اتجاه السحب من لغة التطبيق نفسها (LocaleHelper) مش من layoutDirection،
                    // لأن layoutDirection بيرجع LTR لو التطبيق مش متظبّط للـRTL فيتقلب الاتجاه
                    val rtl = com.gprayer.app.core.LocaleHelper.isRtl(this)
                    val forward = if (rtl) dx > 0 else dx < 0
                    if (forward) { if (page < MushafImages.PAGE_COUNT) show(page + 1) }
                    else { if (page > 1) show(page - 1) }
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun resolveThemeColor(attr: Int, fallback: Int): Int {
        val tv = android.util.TypedValue()
        return if (theme.resolveAttribute(attr, tv, true)) {
            if (tv.resourceId != 0) androidx.core.content.ContextCompat.getColor(this, tv.resourceId) else tv.data
        } else fallback
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()
}
