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
 * SPEC (محمد): «مفيش برا غير زرار الدرج» — the page fills the screen, and everything else
 * (the two reading modes, browsing, search, marks, tafsir, recitation, khatma, memorisation,
 * the appendices, the settings and the night switch) lives in the drawer. The screens behind
 * those entries are the ones 1.0.50 already had; the reader only opens them.
 */
class MushafReaderActivity : BaseActivity() {

    companion object {
        const val EXTRA_PAGE = "page"
        const val EXTRA_SURAH = "surah"
        const val EXTRA_AYAH = "ayah"
        private const val STEP_MS = 120L
        const val AUDIO_TAG = "GPrayerAudio"
    }

    private lateinit var palette: Palette
    private lateinit var image: MushafPageImageView
    private lateinit var drawer: View
    /** بالونة الآية (ب): الكارت تحت إطار الصفحة، والصفحة بتتزحلق فالآية تفضل ظاهرة */
    private var balloon: AyahBalloon? = null

    private var page = 1
    private var surah = 1
    private var ayah = 1
    private lateinit var title: TextView

    private var mineLanguage = false
    /** The one open drawer section; -1 means all closed. The first opens by itself. */
    private var openSection = 0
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
                surah = s
                ayah = a
                if (player == null) startRecitation() else toggleRecitation()
            }
        ).also { b ->
            // SPEC (121): أيقونة «تجويد» في البالونة كانت مالهاش مستمع (no-op). دلوقتي بتقلب
            // تلوين الأحكام وتعيد رسم الصفحة برسالة تقول الحالة.
            b.onTajweed = {
                com.gprayer.app.core.Prefs.tajweed = !com.gprayer.app.core.Prefs.tajweed
                android.widget.Toast.makeText(
                    this,
                    if (com.gprayer.app.core.Prefs.tajweed) R.string.tajweed_on_toast else R.string.tajweed_off_toast,
                    android.widget.Toast.LENGTH_SHORT
                ).show()
                show(page)
            }
            (findViewById<android.view.View>(R.id.mushafRoot) as android.widget.FrameLayout).addView(
                b.container,
                android.widget.FrameLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    gravity = android.view.Gravity.BOTTOM
                    bottomMargin = dp(56f)
                    marginStart = dp(16f)
                    marginEnd = dp(16f)
                }
            )
        }

        // «مسافة مفرغة فوق الشريط» (ملاحظة محمد): الشريط بقى بارتفاع محتواه + حد أدنى للمس ٤٨dp،
        // والفرق اتوزّع على الهوامش الأفقية بدل ما يبقى فراغ رأسي ميت.
        val k = resources.displayMetrics.widthPixels / 1080f
        findViewById<View>(R.id.pageBar).layoutParams =
            (findViewById<View>(R.id.pageBar).layoutParams as android.widget.FrameLayout.LayoutParams)
                .apply { height = android.view.ViewGroup.LayoutParams.WRAP_CONTENT }
        // the drawer takes four fifths of the width, so it fits any screen
        findViewById<View>(R.id.drawer).layoutParams =
            (findViewById<View>(R.id.drawer).layoutParams as android.widget.FrameLayout.LayoutParams)
                .apply { width = (resources.displayMetrics.widthPixels * 0.80f).toInt() }

        // the page scrolls in the band above the bar, so the bar never covers a line
        findViewById<View>(R.id.pageScroll).layoutParams =
            (findViewById<View>(R.id.pageScroll).layoutParams as android.widget.FrameLayout.LayoutParams)
                .apply { bottomMargin = dp(56f) }
        findViewById<View>(R.id.btnDrawer).layoutParams =
            android.widget.LinearLayout.LayoutParams((88 * k).toInt(), (56 * k).toInt())
                .apply { gravity = android.view.Gravity.CENTER_VERTICAL }

        findViewById<View>(R.id.btnAutoScroll).setOnClickListener { toggleAutoScroll() }
        logFajrSeconds()
        findViewById<View>(R.id.btnDrawer).setOnClickListener {
            android.util.Log.d("GpDrawer", "btnDrawer tapped")
            openDrawer()
        }
        findViewById<View>(R.id.btnCloseDrawer).setOnClickListener { closeDrawer() }
        // شريط واحد للقارئين: نفس الأزرار ونفس الأسماء في وضع النص ووضع الصفحات
        findViewById<View>(R.id.barPlay).setOnClickListener { toggleRecitation() }
        findViewById<View>(R.id.barListen).setOnClickListener { showReciters() }

        // the thin bar over the page: it comes with a tap and leaves on its own, and the band
        // it sits in stays reserved, so the page never slides under it

        // a tap on a verse opens its sheet; the sheet leaves the page behind it
        // «ضغطتين على الصفحة تضيف علامة زي وضع النصي» — وضغطة تانية على نفس الموضع تشيلها
        image.onDoubleTapped = { verse -> toggleMark(verse) }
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
     * (ب): الصفحة تتزحلق لحد ما الآية المختارة تبان فوق البالونة والكارت — مفيش حرف مغطّى.
     * البالونة كمان بتتوسّط على الآية أفقيًا.
     */
    /**
     * «المشغّل ميغطيش ولا سطر من المصحف» (قرار محمد): أي حاجة واقفة فوق الشريط
     * (المشغّل أو كارت البالونة) بتتاخد من مساحة زحلقة الصفحة، مش من نصها.
     */
    private fun pageBottomSpace() {
        val scroll = findViewById<android.widget.ScrollView>(R.id.pageScroll) ?: return
        val player = findViewById<View>(R.id.playerBar)
        val playerSpace = if (player != null && player.visibility == View.VISIBLE) player.height else 0
        val current = scroll.paddingBottom
        // البالونة بتحسب مساحتها بنفسها؛ هنا بنضيف مساحة المشغّل فوقها
        scroll.clipToPadding = false
        if (playerSpace > 0) {
            scroll.setPadding(scroll.paddingLeft, scroll.paddingTop, scroll.paddingRight,
                current.coerceAtLeast(playerSpace))
        }
    }

    /** للاختبارات: حاوية البالونة والكارت */
    internal fun balloonView(): View? = balloon?.container

    /** للاختبارات: فتح الدرج زي ما المستخدم بيفتحه */
    internal fun openDrawerForTest() = openDrawer()

    /** يقفل البالونة ويرجّع مساحة الصفحة زي ما كانت */
    private fun closeBalloon() {
        balloon?.dismiss()
        findViewById<android.widget.ScrollView>(R.id.pageScroll)?.setPadding(0, 0, 0, 0)
    }

    private fun revealAboveCard(verse: String) {
        val b = balloon ?: return
        // بعد ما البالونة والكارت يتقاسوا ويتحطوا، بنحسب مكانهم الحقيقي على الشاشة
        b.container.doOnLayout { placeAyahAboveCard(verse) }
    }

    /** (ب): آخر الآية ينتهي فوق أول البالونة على الشاشة — مفيش حرف من المصحف مغطّى. */
    private fun placeAyahAboveCard(verse: String) {
        val b = balloon ?: return
        val scroll = findViewById<android.widget.ScrollView>(R.id.pageScroll)
        val rect = image.verseBounds(verse) ?: return
        val cardTop = b.container.top
        if (cardTop <= 0) return
        // الكارت واخد الجزء السفلي، فالصفحة محتاجة مساحة تزحلق فيها قد الكارت —
        // من غيرها الصفحة بتقف مكانها والكارت يغطي آخر الآيات
        val rootHeight = findViewById<android.view.View>(R.id.mushafRoot).height
        val extra = (rootHeight - cardTop).coerceAtLeast(0)
        scroll.clipToPadding = false
        scroll.setPadding(0, 0, 0, extra)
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

    /** التمرير التلقائي: a page turns on its own at the speed the reader picked. */
    private fun autoTurnName(): String = when (Prefs.mushafAutoTurn) {
        1 -> getString(R.string.mushaf_auto_slow)
        2 -> getString(R.string.mushaf_auto_medium)
        3 -> getString(R.string.mushaf_auto_fast)
        else -> getString(R.string.mushaf_state_off)
    }

    /** «التمرير التلقائي مستقل تمامًا عن الصوت»: it starts the moment a speed is chosen. */
    private fun scheduleAutoTurn() {
        turnHandler.removeCallbacks(turnTask)
        autoScrolling = Prefs.mushafAutoTurn != 0
        paintAutoButton()
        pageStartedAt = android.os.SystemClock.elapsedRealtime()
        if (autoScrolling) turnHandler.postDelayed(turnTask, 400)
    }

    private fun autoSeconds(): Long = when (Prefs.mushafAutoTurn) {
        1 -> 90L
        2 -> 60L
        3 -> 35L
        else -> 0L
    }

    /** «زرار واحد ظاهر يبدأ ويوقف التمرير»: من الشريط اللي تحت الصفحة، وحالته بتتفضل محفوظة. */
    private fun toggleAutoScroll() {
        if (autoScrolling) {
            Prefs.mushafAutoTurn = 0
            stopAutoScroll()
        } else {
            if (Prefs.mushafAutoTurn == 0) Prefs.mushafAutoTurn = 3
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
            // حركة مستمرة: خطوة صغيرة كل نبضة، ومجموعها الصفحة كلها في المدة المختارة
            val px = nextStepPx(pageHeight, seconds)
            if (px > 0) scroll.scrollBy(0, px)
            // الصفحة بقت على ارتفاع الشاشة، فمفيش مسافة تتمرّر: التقليب بييجي من الوقت،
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
            if (elapsed >= seconds * 1000 && !shifting) {
                advanceForward(scroll.scrollY)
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
        val code = Prefs.quranReciter
        surah = resumeSurah()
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
        // نكمّل من آخر موضع: نفس السورة المحفوظة؟ نبدأ من آيتها مش من ٠:٠٠
        val resumeAyah = if (Prefs.continueSurah == surah) Prefs.continueAyah else 0
        player?.release()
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

    /** المستمعين على أي مشغّل: الاستعداد، والنهاية اللي بتكمّل على السورة الجاية، والخطأ. */
    private fun wirePlayer(mp: android.media.MediaPlayer, code: String) {
        mp.setOnPreparedListener {
            android.util.Log.i(AUDIO_TAG, "prepared surah " + surah + " duration=" + it.duration + "ms, playing")
            val resume = if (Prefs.continueSurah == surah) Prefs.continueAyah else 0
            if (resume > 1) {
                val seg = com.gprayer.app.core.AyahTimings.segment(this, code, surah, resume)
                if (seg != null) {
                    runCatching { it.seekTo(seg.startMs.toInt()) }
                    ayah = resume
                    image.highlight = "$surah:$resume"
                    android.util.Log.i(AUDIO_TAG, "resume at ayah " + resume + " @" + seg.startMs + "ms")
                }
            }
            runCatching { it.start() }.onFailure { e ->
                android.util.Log.e(AUDIO_TAG, "start failed for surah " + surah + ": " + e.message)
                android.widget.Toast.makeText(this, R.string.mushaf_audio_failed, android.widget.Toast.LENGTH_SHORT).show()
            }
            findViewById<View>(R.id.playerBar).visibility = View.VISIBLE
            // «المشغّل ميغطيش ولا سطر»: لما يبان، الصفحة بتاخد مساحته كزحلقة مش كتغطية
            pageBottomSpace()
            // الصفحة تنتهي فوق شريط المشغّل، مش تحته: آخر آية كانت بتتقص
            findViewById<android.widget.ScrollView>(R.id.pageScroll).apply {
                clipToPadding = false
                setPadding(paddingLeft, paddingTop, paddingRight, dp(72f))
            }
            paintPlayButton()
            // «التلاوة: القارئ · السورة» — الشريط بيتكلم عن الصوت، مش عن الصفحة اللي على الشاشة
            findViewById<TextView>(R.id.playerLabel).text = getString(
                R.string.mushaf_player_label_running,
                QuranAudio.reciter(this, code)?.arabic ?: QuranAudio.DEFAULT,
                QuranMeta.name(surah)
            )
            paintPlayerLabel(it)
            tick()
        }
        mp.setOnCompletionListener {
            // «التلاوة ما تقفش غير باختيار المستخدم»: آخر آية في السورة → اللي بعدها.
            // الريستارت مؤجّل خطوة: release() من جوه onCompletion بتقفل الصوت على أجهزة كتير.
            android.util.Log.i(AUDIO_TAG, "onCompletion surah=" + surah + " -> next=" + nextSurahAfter(surah))
            if (!advancing) {
                advancing = true
                turnHandler.postDelayed({ advancing = false; onSurahFinished() }, 80)
            }
        }
        mp.setOnErrorListener { _, what, extra ->
            android.util.Log.w(AUDIO_TAG, "player error what=" + what + " extra=" + extra + " surah=" + surah)
            if (recitationWanted && !advancing) {
                // محاولة تانية لنفس السورة قبل ما نتخطاها: السورة كانت بتتخطى في صمت
                if (retriedSurah != surah) {
                    retriedSurah = surah
                    advancing = true
                    turnHandler.postDelayed({ advancing = false; startRecitation() }, 300)
                } else {
                    advancing = true
                    turnHandler.postDelayed({ advancing = false; onSurahFinished() }, 200)
                }
            }
            true
        }
    }

    /** آخر آية في السورة: الصفحة والتظليل على السورة اللي بعدها، والصوت يكمّل. */
    internal fun onSurahFinished() {
        if (player == null && !recitationWanted) {
            android.util.Log.i(AUDIO_TAG, "surah finished but the reader stopped it")
            return
        }
        // «لحد آخر المصحف وبعدها تقف»: آخر الناس مفيش بعدها حاجة
        val next = nextSurahAfter(surah)
        if (next == 0) {
            android.util.Log.i(AUDIO_TAG, "the mushaf ended at surah " + surah + " — stopping")
            stopRecitation()
            return
        }
        android.util.Log.i(AUDIO_TAG, "advancing " + surah + " -> " + next)
        repeatsDone = 0
        // الترتيب مهم: show() بتحسب السورة من الصفحة، فبنكتب السورة بعدها عشان
        // حدود الصفحات مترجّعنا لسورة قديمة (ده اللي كان بيعيد نفس السورة)
        runCatching { show(QuranPages.pageOf(this, next, 1)) }
        surah = next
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
        paintPlayerLabel(mp)
        runCatching {
            if (mp.isPlaying && mp.duration > 0) {
                findViewById<android.widget.ProgressBar>(R.id.playerProgress).progress =
                    (mp.currentPosition * 1000 / mp.duration)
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
                // التظليل يفضل على الآية الحالية حتى لو ملف التوقيتات مفيهوش السورة
                if (playing == null && recitationWanted && image.highlight == null) {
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
        findViewById<View>(R.id.playerBar).postDelayed({ if (player != null) tick() }, 500)
    }

    /**
     * السطر بيتكلم من المشغّل نفسه: الموضع اللي هو فيه دلوقتي، وبيتحدّث حتى وهو متوقف
     * (المستخدم لازم يشوف فين وقف). ولو القارئ مالوش ملف توقيتات، بيقول كده صراحةً.
     */
    private fun paintPlayerLabel(mp: android.media.MediaPlayer) {
        val duration = runCatching { mp.duration }.getOrDefault(0)
        if (duration <= 0) return
        val position = runCatching { mp.currentPosition }.getOrDefault(0)
        val hasTimings = com.gprayer.app.core.AyahTimeline.isTimed(this, Prefs.quranReciter, surah)
        findViewById<TextView>(R.id.playerLabel).text = getString(
            if (hasTimings) R.string.mushaf_player_label_time else R.string.mushaf_player_no_timings,
            QuranAudio.reciter(this, Prefs.quranReciter)?.arabic ?: QuranAudio.DEFAULT,
            QuranMeta.name(surah),
            clock(position),
            clock(duration)
        )
    }

    /** ٣:٠٧ — زمن المشغّل نفسه، بيتحدّث مع كل نبضة من onPrepared/tick */
    private fun clock(ms: Int): String =
        com.gprayer.app.core.Digits.of(com.gprayer.app.core.Formats.clock(ms.toLong()))

    private fun stopRecitation() {
        recitationWanted = false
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
        if (resumeAfterDrawer && Prefs.mushafAutoTurn != 0 && !autoScrolling) {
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

    private fun buildDrawer() {
        val column = findViewById<LinearLayout>(R.id.drawerColumn)
        column.removeAllViews()

        // ثماني مجموعات بأسماء مباشرة، كل واحدة تتقفل وتتفتح، ومجموعة واحدة مفتوحة في المرة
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

        // SPEC (135): ترتيب محمد النهائي — تسعة بنود بالأسماء اللي طلبها، وباقي الأدوات
        // في مجموعات تحتها. الترتيب مش تفصيلة: هو اللي بيخلي الدرج يتقرأ في نظرة.
        sections.add(
            R.string.mushaf_section_tools to listOf(
                // ١ المصحف: مطبوع · نص — السويتش بين المصحف المطبوع والوضع النصي
                drawerRow(getString(R.string.drawer_mushaf), getString(R.string.mushaf_printed), R.drawable.ic_m_menu_book) {
                    startActivity(
                        Intent(this, MushafTextActivity::class.java)
                            .putExtra(MushafTextActivity.EXTRA_SURAH, surah)
                    )
                },
                // ٢ الفهرس
                drawerRow(getString(R.string.mushaf_section_browse), QuranMeta.name(surah), R.drawable.ic_m_layers) {
                    startActivity(Intent(this, QuranActivity::class.java))
                },
                // ٣ اختيار القارئ
                drawerRow(getString(R.string.mushaf_choose_reciter), reciterName(), R.drawable.ic_b_tajweed) {
                    showReciters()
                },
                // ٤ الختمة
                drawerRow(getString(R.string.mushaf_khatma), "", R.drawable.ic_tool_calendar) {
                    startActivity(Intent(this, KhatmaActivity::class.java))
                },
                // ٥ الحفظ
                drawerRow(getString(R.string.mushaf_hifz), "", R.drawable.ic_m_hifz) {
                    startActivity(Intent(this, HifzTestActivity::class.java))
                },
                // ٦ سجل القراءة والعلامات
                drawerRow(getString(R.string.drawer_marks_log), "", R.drawable.ds_bookmark) {
                    startActivity(
                        Intent(this, ReadingLogActivity::class.java)
                            .putExtra(ReadingLogActivity.EXTRA_MARKS_ONLY, true)
                    )
                },
                // ٧ الإعراب — على الآية اللي القارئ واقف عليها
                drawerRow(getString(R.string.balloon_irab), "", R.drawable.ic_tool_book) {
                    openSource(com.gprayer.app.core.QuranSources.IRAB)
                },
                // ٨ البلاغة
                drawerRow(getString(R.string.balloon_balagha), "", R.drawable.ic_tool_book_leaf) {
                    openSource(com.gprayer.app.core.QuranSources.BALAGHA)
                },
                // ٩ التجويد — يلوّن الوضع النصي
                drawerRow(
                    getString(R.string.drawer_tajweed),
                    getString(if (com.gprayer.app.core.Prefs.tajweed) R.string.mushaf_state_on else R.string.mushaf_state_off),
                    R.drawable.ic_b_tajweed
                ) {
                    com.gprayer.app.core.Prefs.tajweed = !com.gprayer.app.core.Prefs.tajweed
                    buildDrawer()
                }
            )
        )

        // ٣) المحتوى: البحث والتفسير والمعاني
        sections.add(
            R.string.mushaf_section_tafsir to listOf(
                drawerRow(getString(R.string.mushaf_search), "", R.drawable.ic_m_search) {
                    startActivity(Intent(this, QuranSearchActivity::class.java))
                },
                drawerRow(getString(R.string.mushaf_tafsir), "", R.drawable.ic_tool_book_leaf) { openSheet(1) },
                drawerRow(getString(R.string.panel_words), "", R.drawable.ic_m_copy) { openSheet(2) },
                drawerRow(getString(R.string.panel_asbab), "", R.drawable.ic_tool_book) { openSheet(3) }
            )
        )

        // ٤) تلاوة وتحفيظ
        sections.add(
            R.string.mushaf_section_recite to listOf(
                drawerRow(getString(R.string.panel_listen), reciterName(), R.drawable.ic_reader_listen) {
                    startRecitation()
                    closeDrawer()
                },
                drawerRow(getString(R.string.mushaf_choose_reciter), reciterName(), R.drawable.ic_m_menu_book) {
                    showReciters()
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
                drawerRow(getString(R.string.mushaf_auto_turn), autoTurnName(), R.drawable.ic_m_repeat) {
                    Prefs.mushafAutoTurn = (Prefs.mushafAutoTurn + 1) % 4
                    scheduleAutoTurn()
                    buildDrawer()
                }
            )
        )

        val dark = Prefs.theme != com.gprayer.app.core.AppTheme.WHITE

        // ٧) خيارات
        sections.add(
            R.string.mushaf_section_reading to listOf(
                drawerRow(getString(R.string.mushaf_auto_turn), autoTurnName(), R.drawable.ic_m_repeat) {
                    Prefs.mushafAutoTurn = (Prefs.mushafAutoTurn + 1) % 4
                    scheduleAutoTurn()
                    buildDrawer()
                },
                drawerRow(
                    getString(R.string.mushaf_reading_mode),
                    getString(if (Prefs.mushafTextMode) R.string.mushaf_mode_text else R.string.mushaf_mode_pages),
                    R.drawable.ic_m_menu_book
                ) {
                    // «وضع القراءة: صور / مكتوب» — the choice is kept and opens where the reader is
                    Prefs.mushafTextMode = true
                    startActivity(
                        Intent(this, QuranReaderActivity::class.java)
                            .putExtra(QuranReaderActivity.EXTRA_PAGE, page)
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

        // ٨) تنزيل الملحقات
        sections.add(
            R.string.mushaf_section_downloads to listOf(
                drawerRow(getString(R.string.downloads_title), "", R.drawable.ic_m_download) {
                    // one screen for every download in the app
                    startActivity(Intent(this, DownloadsActivity::class.java))
                }
            )
        )

        if (openSection !in sections.indices) openSection = 0
        sections.forEachIndexed { index, (titleRes, rows) ->
            val open = index == openSection
            column.addView(drawerHeader(titleRes, open) {
                openSection = if (open) -1 else index
                buildDrawer()
            })
            if (open) rows.forEach { column.addView(it) }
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
        // خط واحد رفيع قبل كل مجموعة — ده كل الفصل اللي محتاجه الدرج
        wrap.addView(View(this).apply { setBackgroundColor(palette.divider) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1).apply { topMargin = dp(10f) })
        wrap.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40f)))
        return wrap
    }

    /** The readers, right here: the recitation starts with the one that is picked. */
    private fun showReciters() {
        val reciters = QuranAudio.reciters(this).filter { it.complete }
        val names = reciters.map { it.arabic + if (it.riwayah.isNotBlank()) " · " + it.riwayah else "" }.toTypedArray()
        val current = reciters.indexOfFirst { it.code == Prefs.quranReciter }
        android.app.AlertDialog.Builder(this)
            .setTitle(R.string.mushaf_choose_reciter)
            .setSingleChoiceItems(names, current) { dialog, which ->
                Prefs.quranReciter = reciters[which].code
                dialog.dismiss()
                buildDrawer()
                if (player != null) startRecitation()
                if (player == null) {
                    startRecitation()
                }
            }
            .show()
    }

    private fun reciterName(): String =
        QuranAudio.reciter(this, Prefs.quranReciter)?.arabic ?: QuranAudio.DEFAULT

    /** A line that only says where the thing lives now; it opens nothing. */
    private fun statusRow(label: String, value: String, iconRes: Int = 0): View =
        drawerRow(label, value, iconRes, null)

    private fun drawerRow(
        label: String,
        value: String,
        iconRes: Int = 0,
        onClick: (() -> Unit)? = null
    ): View {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            // SPEC (135): صف أوسع وأهدى — أيقونة ٢٠dp وعنوان ١٥sp ومسافة ١٨dp من الجنب،
            // ومن غير خط فاصل تحت كل صف: الفصل بقى بين المجموعات بس.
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
        val name = TextView(this).apply {
            text = label
            textSize = 15f
            setTextColor(palette.text)
            Fonts.body(this, this@MushafReaderActivity)
        }
        row.addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (value.isNotEmpty()) {
            val v = TextView(this).apply {
                text = value
                textSize = 12.5f
                setTextColor(palette.muted)
                Fonts.body(this, this@MushafReaderActivity)
            }
            row.addView(v)
        }
        wrap.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52f)))
        return wrap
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
