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
        // بند ٦٣: درجات التمرير كانت مكتوبة في مكانين (هنا وفي Prefs.AUTO_SCROLL_SECONDS)
        // بترتيب مختلف. مصدر واحد: Prefs.AUTO_SCROLL_SECONDS.
        val VERTICAL_SECONDS: LongArray
            get() = com.gprayer.app.core.Prefs.AUTO_SCROLL_SECONDS.map { it.toLong() }.toLongArray()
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
    // السورة المطلوبة صراحةً (زرار «سماع») ولسه مستنية حالة من المشغّل توافقها.
    // أي حالة واصلة من طلب قديم لسورة تانية بتتطنّش، وإلا بترجّع الشاشة للموضع المحفوظ.
    private var requestedSurah = 0
    private var surah = 1
    private var ayah = 1
    private lateinit var title: TextView

    private var mineLanguage = false
    /** The one open drawer section; -1 means all closed. The first opens by itself. */
    // SPEC (136): الأقسام كلها مفتوحة على طول، فالمحتوى بيملأ الدرج ولا يوجد فراغ ميت في الآخر.
    private val collapsedSections = HashSet<Int>()


    /**
     * قرار محمد (٢٩ ديسمبر): قارئ الصور بقى بيستخدم نفس مشغّل التلاوة المشترك
     * (RecitationController.shared) اللي بيستخدمه القارئ النصي — فالصوت بيكمّل في الخلفية
     * من خلال RecitationService، وما بيتقفلش لما الشاشة تتقفل.
     */
    private val recitationController by lazy {
        com.gprayer.app.core.RecitationController.shared(this)
    }

    private val recitationListener = object : com.gprayer.app.core.RecitationController.Listener {
        override fun onState(state: com.gprayer.app.core.RecitationState) {
            // عيب محمد (٣٠ ديسمبر): بعد «سماع» على آية في سورة تانية، حالة قديمة من
            // طلب سابق (٢:١) كانت بتخطف surah والصفحة وترجّع المشغّل للموضع المحفوظ.
            if (requestedSurah > 0 && state.surah > 0 && state.surah != requestedSurah) {
                android.util.Log.i(
                    AUDIO_TAG,
                    "stale state ignored: " + state.surah + ":" + state.ayah + " while " + requestedSurah + " was requested"
                )
                return
            }
            if (requestedSurah > 0 && state.surah == requestedSurah) requestedSurah = 0
            if (state.surah > 0 && state.ayah > 0) {
                surah = state.surah
                ayah = state.ayah
                recitationWanted = state.loaded || state.playing
                val verse = state.surah.toString() + ":" + state.ayah
                runCatching {
                    val playingPage = com.gprayer.app.core.QuranPages.pageOf(
                        this@MushafReaderActivity, state.surah, state.ayah
                    )
                    if (playingPage in 1..MushafImages.PAGE_COUNT && playingPage != page) show(playingPage)
                }
                // عيب محمد (٢٩ ديسمبر): الظل كان بيتحط **قبل** show()، وshow() بتمسحه
                // (image.highlight = null) لأنها صفحة جديدة — فأول آية في الصفحة الجديدة
                // كانت تعدّي من غير تظليل. الترتيب بقى: الصفحة الأول، وبعدها الظل.
                // SPEC (محمد، ٢٩ ديسمبر): من غير توقيتات آيات مفيش ظل — الظل الغلط أسوأ من مفيش.
                if (state.timed) {
                    image.highlight = verse
                    if (!state.idle) runCatching { revealVerse(verse) }
                } else {
                    image.highlight = null
                    if (!state.idle && noTimingNoticed != Prefs.quranReciter) {
                        noTimingNoticed = Prefs.quranReciter
                        runCatching {
                            android.widget.Toast.makeText(
                                this@MushafReaderActivity,
                                R.string.rec_wash_needs_timing,
                                android.widget.Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
                runCatching {
                    findViewById<TextView>(R.id.playerLabel).text = getString(
                        R.string.mushaf_player_label_running,
                        QuranAudio.displayName(this@MushafReaderActivity, QuranAudio.reciter(this@MushafReaderActivity, Prefs.quranReciter)),
                        QuranMeta.name(state.surah)
                    )
                }
            }
            runCatching {
                // بند ٢٣: مفتاح «شريط التلاوة» في الدرج بيحكم ظهوره — الافتراضي ظاهر.
                findViewById<View>(R.id.playerBar).visibility =
                    if (com.gprayer.app.core.Prefs.quranShowRecitationBar && (state.loaded || state.playing)) {
                        View.VISIBLE
                    } else {
                        View.GONE
                    }
            }
            paintPlayButton()
        }

        override fun onError(error: com.gprayer.app.core.RecitationError, surah: Int, ayah: Int) {
            // الطلب الصريح خلص (نجح أو فشل): مفيش حالة مستنية تتحاكم عليه بعد كده
            requestedSurah = 0
            if (error == com.gprayer.app.core.RecitationError.NO_VERSE_TIMING) {
                runCatching {
                    android.widget.Toast.makeText(
                        this@MushafReaderActivity,
                        R.string.rec_no_verse_timing,
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                }
                return
            }
            runCatching {
                android.widget.Toast.makeText(
                    this@MushafReaderActivity, R.string.mushaf_audio_failed, android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    /**
     * SPEC (محمد، ٢٩ ديسمبر): «التمرير يتبع الآية لو كانت تحت الشاشة» — في وضع الصور الصفحة
     * أطول من الشاشة، فلو الآية اللي بتتلا بره الجزء الظاهر، الصفحة بتزحلق لها. لو ظاهرة
     * مفيش أي حركة، عشان الصفحة ما تترعش مع كل آية.
     */
    private fun revealVerse(verse: String) {
        val scroll = findViewById<android.widget.ScrollView>(R.id.pageScroll) ?: return
        if (image.height <= 0 || scroll.height <= 0) return
        val rect = image.verseBounds(verse) ?: return
        val top = image.top + rect.top
        val bottom = image.top + rect.bottom
        val viewTop = scroll.scrollY
        // الشريط السفلي والمشغّل بيغطوا آخر الشاشة، فحد الرؤية بيتقصّر بمقدارهم
        val viewBottom = scroll.scrollY + scroll.height - dp(96f)
        if (top >= viewTop + dp(6f) && bottom <= viewBottom) return
        val target = (top - scroll.height * 0.30f).toInt().coerceAtLeast(0)
        scroll.smoothScrollTo(0, target)
    }

    /** المستخدم طالب تشغيل؟ (التوقف بس بأمره) */
    private var recitationWanted = false

    /** آخر قارئ اتقال للمستخدم إن تظليله مش متاح — الرسالة مرة واحدة لكل قارئ. */
    private var noTimingNoticed: String? = null

    /** منع تكرار الانتقال لو الـonCompletion والـwatchdog اشتغلوا مع بعض. */
    private var advancing = false


    /** The reader is the page and nothing else: no app bar and no bottom bar. */
    // SPEC (محمد، ٢٩ ديسمبر): التبويبات الأربعة ظاهرة في القارئ — النصي والصور. الشريط بييجي
    // من BaseActivity زي أي شاشة تانية، وpageScroll بياخد حشو سفلي بقدره من listClearOfBar
    // فالصفحة ما تتغطاش، والمشغّل والبالونة فوقه مش تحته.
    override val showsBackArrow: Boolean get() = false

    // بند ١٥ (3.0.0، الشكل المعتمد ٧:٥٩): شريط التنقل السفلي ثابت في القارئ زي كل الشاشات.
    // اللي اتشال من تحت الصفحة هو شريط أدوات القارئ (pageBar) — أدواته انتقلت للدرج،
    // فبقى تحت الصفحة شريط واحد بس، وشريط التلاوة المؤقت فوقه وقت الصوت.

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // عيب محمد (٣٠ ديسمبر): أي استثناء هنا كان بيقفل التطبيق قبل أول رسم، والمستخدم يشوف
        // «مفيش حاجة حصلت» ومن غير أي أثر نقدر نقراه. بقى: الاستثناء بيتسجل في crash.log
        // وبيتعرض على الشاشة بدل ما العملية تقع.
        try {
            buildReader()
        } catch (t: Throwable) {
            reportFailure("onCreate", t)
            showFailureScreen(t)
        }
    }

    /** جسم الشاشة — بيتنادى من onCreate جوه try/catch. */
    private fun buildReader() {
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        setContentView(R.layout.activity_mushaf_reader)

        // بند ١٧ (3.0.0): مدخل الدرج بقى زرار مكتوب عليه اسمه فوق يمين، ومدخله القديم
        // في الشريط السفلي بيتشال — وظيفة واحدة، مدخل واحد، والاسم ظاهر.
        findViewById<View>(R.id.btnMenu)?.setOnClickListener { openDrawer() }
        // بند ٢٠: الصفحة بتاخد عرض الشاشة **ناقص الحواف الآمنة** (نتشة الشاشة/الكاميرا)،
        // فمفيش سطر بيتقص تحت حافة النظام. التكبير بإصبعين موجود أصلاً في
        // `MushafPageImageView` (pageZoom + pinch)، فالبند ده بيظبط العرض بس.
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(
            findViewById<View>(R.id.mushafRoot)
        ) { v, insets ->
            val bars = insets.getInsets(
                androidx.core.view.WindowInsetsCompat.Type.systemBars() or
                    androidx.core.view.WindowInsetsCompat.Type.displayCutout()
            )
            if (v.paddingLeft != bars.left || v.paddingRight != bars.right) {
                v.setPadding(bars.left, v.paddingTop, bars.right, v.paddingBottom)
            }
            insets
        }
        // بند ٢١: خط الورد/الختمة أعلى الشاشة — الطول بنسبة ما اتقرا، واللمسة تفتح ورد اليوم
        paintWirdHairline()
        // بند ١٥ (الموك المعتمد): تحت الصفحة شريط التنقل بس. أدوات الشريط القديم كلها بقت
        // صفوف في الدرج (الجزء · الصفحة · الفهرس · العلامات · وضع القراءة · حجم الخط ·
        // التمرير التلقائي بالسرعة · تكرار الآية · القارئ · الاستماع · البحث · المصحف · التنزيل)
        // فالشريط بيتشال من غير ما تتشال أي وظيفة.
        findViewById<View>(R.id.pageBar)?.visibility = View.GONE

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
            // بند ١٩: تظليل خفيف للآية اللي في نص الشاشة أثناء القراءة بدون صوت
            highlightCenterAyah()
        }
        dressPaper()
        // بند ٢٢: ضغط مطوّل على آية = اختيارها، وشريط نسخ/مشاركة يظهر فوق شريط التنقل
        image.onVerseLongPressed = { verse -> showSelectionBar(verse) }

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
                // (السورة، الآية) بتوصل للمشغّل كبارامتر — المسار ده مش بيقرا موضع محفوظ
                startRecitation(s, a)
            }
        ).also { b ->
            // SPEC (121): أيقونة «تجويد» في البالونة كانت مالهاش مستمع (no-op). دلوقتي بتقلب
            // تلوين الأحكام وتعيد رسم الصفحة برسالة تقول الحالة.
            // SPEC (136): المشاركة بقت صورة الصفحة كاملة، مش نص الآية (النص ليه زرار النسخ).
            b.onShareImage = { sharePageImage() }
            // توحيد البالونة (قرار محمد): الملاحظة والحفظ/الاختبار كانوا موصولين في القارئ
            // النصي بس، وأيقوناتهم في وضع الصور كانت ظاهرة وميتة. بقوا شغالين هنا كمان.
            b.onNote = { s, a -> com.gprayer.app.core.AyahNotes.editDialog(this, s, a) }
            b.onHifz = { _, _ ->
                startActivity(Intent(this, com.gprayer.app.ui.HifzTestActivity::class.java))
            }
            // «التمرير»: نفس نافذة التمرير (متصل شغال/واقف + سرعة ١–١٠).
            b.onAutoScroll = { showScrollOptions() }
            // «المصحف المكتوب»: من الصور للنص على نفس الآية.
            b.onModeSwitch = {
                startActivity(
                    Intent(this, QuranReaderActivity::class.java)
                        .putExtra(QuranReaderActivity.EXTRA_SURAH, surah)
                        .putExtra(QuranReaderActivity.EXTRA_AYAH, ayah)
                )
            }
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

        // SPEC (محمد، ٢٩ ديسمبر): «لا انقله فالدرج» — الزرار الخارجي بيتشال، والتحكم من الدرج.
        findViewById<View>(R.id.btnAutoScroll)?.visibility = View.GONE
        // عيب محمد (٢٩ ديسمبر): «مفيش مكان أعدّل منه سرعة التمرير» — ضغطة مطولة على نفس الزر
        // بتفتح الخمس سرعات، والاختيار بيتحفظ.
        findViewById<View>(R.id.btnAutoScroll).setOnLongClickListener {
            showSpeedChooser()
            true
        }
        wireSeekBar()
        logFajrSeconds()
        findViewById<android.view.View?>(R.id.btnHome)?.setOnClickListener {
            startActivity(
                android.content.Intent(this, MainActivity::class.java)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        }
        findViewById<View>(R.id.btnDrawer).setOnClickListener {
            android.util.Log.d("GpDrawer", "btnDrawer tapped")
            openDrawer()
        }
        findViewById<View>(R.id.btnCloseDrawer).setOnClickListener { closeDrawer() }
        // شريط واحد للقارئين: نفس الأزرار ونفس الأسماء في وضع النص ووضع الصفحات
        findViewById<View>(R.id.barPlay).setOnClickListener { toggleRecitation() }
        // الشريط المقفول بيفتح المشغّل الكبير بنفس الهوية
        recitationController.addListener(recitationListener)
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
        // قرار محمد (٨:١٣): **الصفحة متتقلّصش** — نفس المقاس والعرض دايمًا. البالونة بتاخد
        // المساحة الفاضية تحت، ولو مش كافية الصفحة بتزحلق لفوق بنفس مقاسها (الحشو السفلي
        // اللي فوق هو اللي بيسمح بالزحلقة دي) — مفيش تصغير ومفيش تراكب على نص المصحف.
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
        android.util.Log.i("GPrayerReader", "show page=" + page + " from=" + number + " night=" + image.night)
        image.page = page
        // فك الصفحة المدمجة بيحصل على ثريد الفك جوه decodePage؛ النداء المتزامن القديم
        // (loadFromBundle) كان بيفك صورة ١٠٨٠×٢١٦٠ على الـmain thread في كل تقليبة → تقطيع
        // وANR على الأجهزة البطيئة.
        ensurePageBytes(page)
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
        if (previous != page && previous != 0 && !Prefs.reduceMotion) {
            val dir = if (page > previous) 1f else -1f
            scroller.translationX = dir * dp(28f)
            scroller.alpha = 0.35f
            scroller.animate().translationX(0f).alpha(1f).setDuration(180).start()
        } else if (previous != page && previous != 0) {
            // بند ٢٣: «تقليل الحركة» — الصفحة تظهر في مكانها من غير قلب.
            scroller.translationX = 0f
            scroller.alpha = 1f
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
        ensurePageBytes(page)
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
                // الفك بقى على ثريد الفك بس — إعادة الإسناد كفاية لتشغيل decodePage في الخلفية.
                if (!image.hasPage()) image.page = page
            }
        }
    }

    // (قرار ٣٠ ديسمبر) `loadFromBundle` اتشالت: كانت بتفك صورة الصفحة على الـmain thread،
    // والفك دلوقتي كله على decodeExecutor جوه decodePage (المدمج والمنزّل من نفس المكان).

    /**
     * A page the device does not hold yet: the part it belongs to is fetched in the background
     * and the page appears as soon as its own bytes match the published digest.
     */
    /** سجل سبب وقوع الشاشة: crash.log + logcat تحت tag واحد. */
    private fun reportFailure(where: String, t: Throwable) {
        // الاستثناء كامل (١٢ فريم) مش أول فريم بس: الرسالة لوحدها مش كفاية نعرف مكان الـMap.
        val frames = t.stackTrace.take(12).joinToString("\n    at ") { it.toString() }
        val line = where + " · " + t.javaClass.name + " · " + (t.message ?: "") + "\n    at " + frames
        android.util.Log.e("GPrayerReader", line, t)
        runCatching {
            java.io.File(filesDir, "crash.log").appendText(
                java.text.SimpleDateFormat("dd-MM HH:mm:ss", java.util.Locale.US).format(java.util.Date()) +
                    " · " + line + "\n"
            )
        }
    }

    /** أول ٣ فريمات كسطر واحد — تتعرض على شاشة الخطأ عشان السكرين يقول المكان بالظبط. */
    private fun firstFrames(t: Throwable, count: Int = 3): String =
        t.stackTrace.take(count).joinToString("\n") { "at " + it.toString() }

    /** شاشة بديلة مقروءة بدل ما التطبيق يقفل من غير كلام. */
    private fun showFailureScreen(t: Throwable) {
        runCatching {
            val box = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                gravity = android.view.Gravity.CENTER
                setPadding(dp(20f), dp(20f), dp(20f), dp(20f))
                setBackgroundColor(0xFFFFFFFF.toInt())
            }
            box.addView(android.widget.TextView(this).apply {
                text = getString(R.string.mushaf_download_failed) + "\n\n" +
                    t.javaClass.simpleName + ": " + (t.message ?: "") + "\n\n" + firstFrames(t)
                setTextColor(0xFF222222.toInt())
                textSize = 12f
                gravity = android.view.Gravity.CENTER
                setTextIsSelectable(true)
            })
            setContentView(box)
        }
    }

    /** كارت «الصفحة مش موجودة» — رسالة واضحة + زر إعادة المحاولة بدل شاشة فاضية. */
    private var pageErrorCard: android.widget.LinearLayout? = null
    private var pageErrorText: android.widget.TextView? = null
    private var pageErrorReason: android.widget.TextView? = null

    /**
     * عيب محمد (٣٠ ديسمبر): لما الصفحة ما تنزّلش، الشاشة كانت تفضل فاضية من غير أي كلمة.
     * الكارت ده بيقول السبب وبيحطّ زر إعادة محاولة، وفوق الصفحة مش بدالها.
     */
    private fun buildPageErrorCard() {
        if (pageErrorCard != null) return
        val card = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER
            setPadding(dp(18f), dp(16f), dp(18f), dp(14f))
            background = androidx.core.content.ContextCompat.getDrawable(this@MushafReaderActivity, R.drawable.card_bg)
            visibility = View.GONE
        }
        val message = android.widget.TextView(this).apply {
            text = getString(R.string.mushaf_download_failed)
            gravity = android.view.Gravity.CENTER
            setTextColor(palette.text)
            textSize = 14f
            com.gprayer.app.core.Fonts.body(this, this@MushafReaderActivity)
        }
        val reason = android.widget.TextView(this).apply {
            text = ""
            gravity = android.view.Gravity.CENTER
            setTextColor(palette.muted)
            textSize = 11f
            setPadding(0, dp(6f), 0, 0)
            com.gprayer.app.core.Fonts.body(this, this@MushafReaderActivity)
        }
        val retry = android.widget.TextView(this).apply {
            text = getString(R.string.radio_retry)
            gravity = android.view.Gravity.CENTER
            setTextColor(palette.gold)
            textSize = 14f
            setPadding(dp(18f), dp(9f), dp(18f), dp(9f))
            background = androidx.core.content.ContextCompat.getDrawable(this@MushafReaderActivity, R.drawable.chip_bg)
            isClickable = true
            setOnClickListener {
                hidePageError()
                ensurePageBytes(page)
            }
            com.gprayer.app.core.Fonts.body(this, this@MushafReaderActivity, true)
        }
        card.addView(message, android.widget.LinearLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        card.addView(reason, android.widget.LinearLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        card.addView(retry, android.widget.LinearLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10f); gravity = android.view.Gravity.CENTER_HORIZONTAL })
        (findViewById<View>(R.id.mushafRoot) as android.widget.FrameLayout).addView(
            card,
            android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { gravity = android.view.Gravity.CENTER; marginStart = dp(24f); marginEnd = dp(24f) }
        )
        pageErrorCard = card
        pageErrorText = message
        pageErrorReason = reason
    }

    private fun showPageError(offline: Boolean) {
        buildPageErrorCard()
        pageErrorText?.text = getString(if (offline) R.string.mushaf_offline_banner else R.string.mushaf_download_failed)
        pageErrorReason?.text = com.gprayer.app.core.MushafParts.MushafLog.last(this).orEmpty()
        pageErrorCard?.visibility = View.VISIBLE
    }

    private fun hidePageError() {
        pageErrorCard?.visibility = View.GONE
    }

    /** الصفحة على الجهاز؟ (مدمجة في الـAPK أو منزّلة بنفس بصمة المصدر) */
    private fun pageAvailable(target: Int): Boolean {
        val night = Prefs.theme != com.gprayer.app.core.AppTheme.WHITE
        // المدمجة (١) بنسختيها، والباقي منزّل أو بيتنزّل.
        return MushafImages.isBundled(target) ||
            com.gprayer.app.core.MushafImages.isDownloaded(this, target, night)
    }

    /**
     * عيب محمد (٣٠ ديسمبر): «مصحف الصور مش بيفتح». السبب إن قرار التنزيل كان معلّق على
     * `image.hasPage()` — وده بيسأل عن الصورة اللي على الشاشة دلوقتي، مش عن الصفحة المطلوبة.
     * أول ما الصفحة تتغيّر، الصورة القديمة لسه موجودة، فالقرار بيطلع «فيه صورة» والتنزيل
     * مايتطلبش أبدًا؛ وبعدها الفك بيرجّع null فالشاشة تفضل فاضية. القرار بقى على **ملفات
     * الصفحة نفسها**: مدمجة أو منزّلة، وإلا تتنزّل.
     */
    private fun ensurePageBytes(target: Int) {
        if (pageAvailable(target)) return
        fetchThisPage(target)
    }

    private fun fetchThisPage(target: Int) {
        val night = Prefs.theme != com.gprayer.app.core.AppTheme.WHITE
        val banner = findViewById<TextView>(R.id.packStateBanner)
        // عيب محمد (٢٨ ديسمبر): من غير نت كانت الرسالة «التنزيل وقف» ومش بتقول السبب.
        // دلوقتي بنقولها صريح إن مفيش اتصال، والصفحة بتفضل من النسخة المدمجة.
        hidePageError()
        if (!com.gprayer.app.core.Net.online(this)) {
            banner.visibility = View.VISIBLE
            banner.text = getString(R.string.mushaf_offline_banner)
            banner.postDelayed({ if (banner.text == getString(R.string.mushaf_offline_banner)) banner.visibility = View.GONE }, 5000)
            showPageError(offline = true)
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
                    if (!image.hasPage()) image.page = target
                }
                // اللي بعدها لو كانت لسه بتتنزّل: أول ما توصل تتحط تحت الصفحة والسلسلة تكمّل
                if (ok && nextImage.page == target && !nextImage.hasPage()) {
                    nextImage.page = target
                    if (nextImage.hasPage()) nextImage.visibility = View.VISIBLE
                }
                if (ok) {
                    hidePageError()
                } else {
                    Toast.makeText(this, R.string.mushaf_download_failed, Toast.LENGTH_SHORT).show()
                    showPageError(offline = !com.gprayer.app.core.Net.online(this))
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
        findViewById<View>(R.id.pageBar)?.setBackgroundColor(bg)
        findViewById<View>(R.id.pageBar)?.visibility = View.GONE
    }

    /** التمرير التلقائي: اسم الوضع الحالي زي ما المستخدم اختاره. */
    private fun autoTurnName(): String = when (Prefs.mushafScrollMode) {
        1 -> getString(R.string.scroll_vertical_short) + " · " + verticalSpeedName(Prefs.mushafScrollSpeed)
        2 -> getString(R.string.scroll_flip_short) + " · " + Prefs.mushafFlipSeconds.toString() + "s"
        else -> getString(R.string.mushaf_state_off)
    }

    /** صف شرائح السرعات الخمسة (٩٠ / ٧٥ / ٦٠ / ٤٥ / ٣٠ ثانية للصفحة) تحت صف التمرير. */
    private fun speedChipsRow(): View {
        val row = android.widget.LinearLayout(this)
        row.orientation = android.widget.LinearLayout.HORIZONTAL
        row.gravity = android.view.Gravity.CENTER_VERTICAL
        val pad = dp(12f)
        row.setPadding(pad, dp(4f), pad, dp(10f))
        val digits = com.gprayer.app.core.Digits
        val accent = resolveThemeColor(R.attr.mwGold, android.graphics.Color.GRAY)
        val muted = resolveThemeColor(R.attr.mwTextMuted, android.graphics.Color.GRAY)
        // شريحة «إيقاف/تشغيل»: الشرائح كانت بتشغّل بس (mode = 1) ومفيش رجوع لـ0 من الدرج
        val running = Prefs.mushafScrollMode != 0
        val toggle = TextView(this).apply {
            text = getString(if (running) R.string.scroll_off else R.string.reader_action_play)
            textSize = 12f
            setTextColor(if (running) accent else muted)
            setBackgroundResource(R.drawable.chip_bg)
            setPadding(dp(10f), dp(6f), dp(10f), dp(6f))
            isClickable = true
            alpha = 1f
            setOnClickListener {
                if (Prefs.mushafScrollMode != 0) {
                    Prefs.mushafScrollMode = 0
                    stopAutoScroll()
                } else {
                    Prefs.mushafScrollMode = 1
                    scheduleAutoTurn()
                }
                paintAutoButton()
                buildDrawer()
            }
        }
        row.addView(toggle, android.widget.LinearLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = dp(10f) })
        // قرار محمد (٢٦ ديسمبر): السرعة ١..١٠ — عدّاد بضغطتين بدل عشر شرائح.
        fun step(delta: Int) {
            Prefs.mushafScrollSpeed = (Prefs.mushafScrollSpeed + delta).coerceIn(1, 10)
            Prefs.mushafScrollMode = 1
            scheduleAutoTurn()
            buildDrawer()
        }
        val minus = TextView(this).apply {
            text = "\u2212"
            textSize = 16f
            setTextColor(accent)
            setBackgroundResource(R.drawable.chip_bg)
            setPadding(dp(12f), dp(4f), dp(12f), dp(4f))
            isClickable = true
            setOnClickListener { step(-1) }
        }
        val levelLabel = TextView(this).apply {
            text = getString(
                R.string.mushaf_speed,
                digits.of(Prefs.mushafScrollSpeed.coerceIn(1, 10).toString())
            )
            textSize = 13f
            setTextColor(accent)
            gravity = android.view.Gravity.CENTER
            setPadding(dp(8f), 0, dp(8f), 0)
        }
        val plus = TextView(this).apply {
            text = "+"
            textSize = 16f
            setTextColor(accent)
            setBackgroundResource(R.drawable.chip_bg)
            setPadding(dp(12f), dp(4f), dp(12f), dp(4f))
            isClickable = true
            setOnClickListener { step(1) }
        }
        row.addView(minus, android.widget.LinearLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = dp(6f) })
        row.addView(levelLabel)
        row.addView(plus, android.widget.LinearLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginStart = dp(6f) })
        return row
    }

    /** عشر سرعات للتمرير الرأسي المتصل: ١ أبطأ، ١٠ أسرع. */
    private fun verticalSpeedName(level: Int): String = getString(
        R.string.mushaf_speed,
        com.gprayer.app.core.Digits.of(level.coerceIn(1, 10).toString())
    )

    /** «التمرير التلقائي مستقل تمامًا عن الصوت»: it starts the moment a speed is chosen. */
    private fun scheduleAutoTurn() {
        turnHandler.removeCallbacks(turnTask)
        autoScrolling = Prefs.mushafScrollMode != 0
        // الشاشة تفضل صاحية طول ما التمرير شغال (SPEC محمد)
        if (autoScrolling) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            hideResumeChip()
        } else {
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        paintAutoButton()
        pageStartedAt = android.os.SystemClock.elapsedRealtime()
        if (autoScrolling) turnHandler.postDelayed(turnTask, 400)
    }

    /**
     * المدة اللي الصفحة تاخدها: في الرأسي خمس سرعات (١٨٠ · ١٣٠ · ٩٠ · ٦٠ · ٣٥ ثانية)،
     * وفي الأفقي مدة التقليب نفسها اللي المستخدم اختارها.
     */
    private fun autoSeconds(): Long = when (Prefs.mushafScrollMode) {
        // خمس درجات (ثواني الصفحة): ١ = ٩٠ أبطأ، ٥ = ٣٠ أسرع، والافتراضي ٣ = ٦٠.
        // أي قيمة برة المدى بتتقص لأقرب حد — والقسمة على صفر ممنوعة.
        1 -> VERTICAL_SECONDS[Prefs.mushafScrollSpeed.coerceIn(1, 10) - 1].coerceIn(30L, 300L)
        2 -> Prefs.mushafFlipSeconds.toLong().coerceIn(5L, 90L)
        else -> 0L
    }

    /** شريط السرعات الخمسة — من ضغطة مطولة على زر التمرير، والاختيار بيتحفظ للوضع الحالي. */
    private fun showSpeedChooser() {
        val speeds = VERTICAL_SECONDS.map { it to getString(
            R.string.auto_scroll_page_seconds, com.gprayer.app.core.Digits.of(it.toString())
        ) }
        val labels = speeds.map { it.second }.toTypedArray()
        val checked = (Prefs.mushafScrollSpeed.coerceIn(1, 10)) - 1
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.auto_scroll_title)
            .setSingleChoiceItems(labels, checked) { d, which ->
                Prefs.mushafScrollSpeed = which + 1
                if (autoScrolling) {
                    turnHandler.removeCallbacks(turnTask)
                    pageStartedAt = android.os.SystemClock.elapsedRealtime()
                    turnHandler.postDelayed(turnTask, STEP_MS)
                }
                paintAutoButton()
                d.dismiss()
            }
            .setNegativeButton(R.string.close, null)
            .show()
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
                Prefs.mushafScrollSpeed = 1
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
        if (!autoScrolling) {
            // واقف: الزر بيقول السرعة الحالية بالثواني، مش رمز مبهم
            button.text = "\u25B6 " + com.gprayer.app.core.Digits.of(autoSeconds().toString())
        }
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
        window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        paintAutoButton()
        showResumeChip()
    }

    /** زر «كمّل»: نفس الموضع بالظبط، الحركة بس اللي كانت وقفت. */
    private var resumeChip: View? = null

    private fun showResumeChip() {
        if (Prefs.mushafScrollMode == 0) return
        val chip = resumeChip ?: run {
            val view = TextView(this).apply {
                text = getString(R.string.continue_yes)
                textSize = 13f
                setTextColor(resolveThemeColor(R.attr.mwGold, android.graphics.Color.WHITE))
                setBackgroundResource(R.drawable.chip_bg)
                setPadding(dp(16f), dp(8f), dp(16f), dp(8f))
                isClickable = true
                setOnClickListener {
                    scheduleAutoTurn()
                    paintAutoButton()
                    hideResumeChip()
                }
            }
            val params = android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(120f)
            }
            findViewById<android.view.ViewGroup>(R.id.mushafRoot).addView(view, params)
            resumeChip = view
            view
        }
        chip.visibility = View.VISIBLE
    }

    private fun hideResumeChip() {
        resumeChip?.visibility = View.GONE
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
            // التلاوة شغالة؟ الصوت هو اللي بيحرّك الصفحة (revealVerse)، مش السرعة الثابتة.
            if (recitationController.state.playing) {
                pageStartedAt = android.os.SystemClock.elapsedRealtime()
                turnHandler.postDelayed(turnTask, STEP_MS)
                return
            }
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

    /**
     * بند ١٩ (مراجعة ١ يناير): الشاشة مكانش فيها onPause/onStop، فمؤقت التمرير التلقائي
     * (turnHandler) وFLAG_KEEP_SCREEN_ON كانوا بيفضلوا شغالين والتطبيق في الخلفية.
     */
    override fun onPause() {
        if (autoScrolling) stopAutoScroll()
        super.onPause()
    }

    override fun onDestroy() {
        // التلاوة ملك الخدمة المشتركة، مش الشاشة: بنفصل المستمع بس.
        runCatching { recitationController.removeListener(recitationListener) }
        super.onDestroy()
    }

    /** A compact player above the drawer band: it appears while the recitation runs. */
    /** ▶ / ⏸ بنفس سلوك وضع النص: ضغطة تبدّل الحالة، والوصف بيتغيّر معاها. */
    private fun toggleRecitation() {
        autoAdvancing = false
        // سطر تشخيصي مقصود: لو الضغطة وصلت، السطر ده لازم يظهر في اللوج. لو مش ظهر،
        // اللمسة مش واصلة للزر أصلاً — والمشكلة ساعتها مش في المشغّل.
        android.util.Log.i(AUDIO_TAG, "play tapped: playing=" + recitationController.state.playing + " wanted=" + recitationWanted)
        if (recitationController.state.playing) {
            stopRecitation()
        } else {
            startRecitation()
        }
        paintPlayButton()
    }

    private fun paintPlayButton() {
        val button = findViewById<android.widget.ImageView>(R.id.barPlay) ?: return
        val running = recitationController.state.playing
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

    /**
     * التشغيل. [explicitSurah]/[explicitAyah] لما المستخدم يدوس «سماع» على آية بعينها:
     * القيمتين بيوصلوا للمشغّل زي ما هم، ومفيش قراءة لأي موضع محفوظ في المسار ده (SPEC 137).
     * النداء من غير بارامترات هو «شغّل من مكاني» وده الوحيد اللي بيقرا المحفوظ.
     */
    private fun startRecitation(explicitSurah: Int = 0, explicitAyah: Int = 0) {
        // المسار الجديد: المشغّل المشترك (نفس اللي في القارئ النصي).
        runCatching {
            val explicit = explicitSurah in 1..QuranMeta.SURAH_COUNT
            surah = when {
                explicit -> explicitSurah
                listenSurah in 1..QuranMeta.SURAH_COUNT -> listenSurah
                else -> resumeSurah()
            }
            val from = when {
                explicit && explicitAyah >= 1 -> explicitAyah
                else -> targetAyah().takeIf { it >= 1 } ?: 1
            }
            requestedSurah = if (explicit) explicitSurah else 0
            val last = QuranMeta.ayahCounts[(surah - 1).coerceIn(0, QuranMeta.SURAH_COUNT - 1)]
            recitationWanted = true
            autoAdvancing = false
            listenSurah = 0
            listenAyah = 0
            applyRepeatToController()
            recitationController.play(surah, from, last)
            findViewById<View>(R.id.playerBar).visibility = View.VISIBLE
            pageBottomSpace()
            paintPlayButton()
            return
        }
    }

    /** آخر آية في السورة: الصفحة والتظليل على السورة اللي بعدها، والصوت يكمّل. */
    internal fun onSurahFinished() {
        if (!recitationWanted) {
            android.util.Log.i(AUDIO_TAG, "advance ignored: recitation is off")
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
        // المشغّل المشترك هو المصدر الوحيد: هو اللي بيعرف الموضع والمدة والآية الحالية،
        // وهو اللي بيعمل التكرار والوقوف (setRepeatAyah/setWaitForGap). الشاشة بتعرض بس.
        val state = recitationController.state
        if (state.surah == 0) {
            scheduleTick()
            return
        }
        val duration = recitationController.durationMs()
        val position = recitationController.positionMs()
        if (duration > 0) {
            if (!seeking) {
                findViewById<android.widget.SeekBar>(R.id.playerProgress).progress =
                    (position * 1000L / duration).toInt()
            }
            paintPlayerLabelAt(position)
        }
        logAudioDrift()
        scheduleTick()
    }

    /**
     * قياس وقفة الصوت (قرار محمد ٣٠ ديسمبر): كل ١٠ ثواني بنسجّل في سجل الأخطاء الفرق بين
     * موضع المشغّل الحقيقي (`currentPosition`) والفرق في ساعة الجهاز (`elapsedRealtime`).
     * لو الرقمين متساويين، الصوت شغال والعدّاد صح. لو ساعة الجهاز سبقت الموضع، الصوت
     * واقف فعلًا. التسجيل في السجل المحفوظ بس (٢٤ سطر)، مش على الشاشة.
     */
    private var driftWall = 0L
    private var driftPos = 0L
    private var driftSlot = 0

    private fun logAudioDrift() {
        val wall = android.os.SystemClock.elapsedRealtime()
        val pos = recitationController.positionMs()
        if (driftWall == 0L) {
            driftWall = wall
            driftPos = pos
            return
        }
        val wallSeconds = (wall - driftWall) / 1000
        if (wallSeconds < 10) return
        val posSeconds = (pos - driftPos) / 1000
        driftWall = wall
        driftPos = pos
        driftSlot = (driftSlot % 20) + 1
        runCatching {
            com.gprayer.app.core.RecentLog.push(this, com.gprayer.app.core.RecentLog.Entry(
                com.gprayer.app.core.RecentLog.KIND_AUDIO,
                "drift",
                driftSlot,
                "التلاوة: الموضع +" + posSeconds + "ث",
                "ساعة الجهاز +" + wallSeconds + "ث · سورة " + surah + " · آية " + ayah
            ))
        }
    }

    /** نبضة واحدة كل نص ثانية، ومهما اتنادى الـtick تاني لا يوجد سلسلة تانية. */
    private fun scheduleTick() {
        if (tickScheduled) return
        tickScheduled = true
        findViewById<View>(R.id.playerBar).postDelayed({
            tickScheduled = false
            if (recitationController.state.playing || recitationController.state.waitingForGap) tick()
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
                if (!fromUser) return
                val duration = recitationController.durationMs()
                if (duration <= 0) return
                paintPlayerLabelAt(duration * progress / 1000L)
            }

            override fun onStopTrackingTouch(sb: android.widget.SeekBar) {
                val duration = recitationController.durationMs()
                if (duration > 0) {
                    val ms = duration * sb.progress / 1000L
                    // المشغّل المشترك بينتقل بالآية (jumpTo)، مش بالميلي ثانية: بنحوّل الزمن
                    // لآية من ملف التوقيتات، والآية دي بتبقى هي الحالية في العنوان والظل.
                    val segment = com.gprayer.app.core.AyahTimings.at(
                        this@MushafReaderActivity, Prefs.quranReciter, surah, ms
                    )
                    if (segment != null) {
                        ayah = segment.ayah
                        Prefs.continueAyah = segment.ayah
                        repeatsDone = 0
                        image.highlight = "$surah:${segment.ayah}"
                        paintBar()
                        runCatching { recitationController.jumpTo(segment.ayah) }
                    }
                    paintPlayerLabelAt(ms)
                }
                seeking = false
            }
        })
    }

    /** نفس سطر المشغّل، بس على زمن معيّن — عشان السحب يبان فورًا. */
    private fun paintPlayerLabelAt(position: Long) {
        val duration = recitationController.durationMs()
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

    /** ٣:٠٧ — زمن المشغّل نفسه، بيتحدّث مع كل نبضة من onPrepared/tick */
    private fun clock(ms: Long): String =
        com.gprayer.app.core.Digits.of(com.gprayer.app.core.Formats.clock(ms))

    // ------------------------------------------------------------------ المشغّل المفتوح
    /**
     * المشغّل واحد مش اتنين: الشريط المقفول ٤٢dp، ولما يتفتح بقى شيت ٢٣٩dp بنفس الهوية
     * ونفس الألوان — نفس العناصر في الحالتين (عنوان · تقدم · تحكم · قارئ).
     */
    private var readerPlayer: com.gprayer.app.ui.ReaderFullPlayer? = null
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
            // بند ٥٤: الشريط بقى بيسحب فعلًا (كان `onSeek = {}`) — بنسبة السحب جوه ملف الآية.
            onSeek = { pct ->
                val total = recitationController.durationMs()
                if (total > 0L) recitationController.seekToMs(total * pct.toLong() / 1000L)
            },
            onReciter = { showReciters() },
            onDownload = {
                // بند ٥٧: `runCatching{}.isSuccess` بيبقى true لمجرد إن مفيش استثناء،
                // فكانت رسالة «تم تنزيل السورة» تطلع حتى لما التنزيل يفشل. بنقرا النتيجة.
                val done = runCatching {
                    com.gprayer.app.core.QuranAudio.downloadResult(this, Prefs.quranReciter, surah).ok
                }.getOrDefault(false)
                android.widget.Toast.makeText(
                    this,
                    if (done) getString(R.string.mushaf_recitation_downloaded, QuranMeta.name(surah)) else getString(R.string.mushaf_download_failed_short),
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            },
            // تكرار الآية ملك المشغّل المشترك: setRepeatAyah(0) = مرة واحدة، و2 = تكرار
            onRepeatToggle = { on -> runCatching { recitationController.setRepeatAyah(if (on) 2 else 0) } },
            onSpeed = { v -> runCatching { recitationController.setSpeed(v) } }
        ).also { readerPlayer = it }
        p.show(
            getString(R.string.balloon_header, Digits.of(ayah.toString()), QuranMeta.name(surah)),
            0L,
            0L,
            recitationWanted,
            recitationController.state.speed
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
                val state = recitationController.state
                p.update(
                    getString(R.string.balloon_header, Digits.of(ayah.toString()), QuranMeta.name(surah)),
                    recitationController.positionMs(),
                    recitationController.durationMs(),
                    state.playing || state.waitingForGap,
                    state.speed
                )
                root?.postDelayed(this, 400)
            }
        }
        fullTick = tick
        root?.postDelayed(tick, 300)
    }

    /** السابق/التالي: خطوة آية واحدة جوه نفس السورة، والتظليل يتبعها. */
    private fun stepAyah(delta: Int) {
        val next = (ayah + delta).coerceIn(1, 286)
        if (next == ayah) return
        ayah = next
        Prefs.continueSurah = surah
        Prefs.continueAyah = next
        runCatching { image.highlight = "$surah:$next" }
        // المشغّل المشترك بينتقل بالآية نفسها — مفيش حساب زمن ولا seekTo هنا.
        runCatching { recitationController.jumpTo(next) }
    }

    private fun stopRecitation() {
        runCatching { recitationController.stop() }
        requestedSurah = 0
        recitationWanted = false
        prepared = false
        android.util.Log.i(AUDIO_TAG, "recitation stopped by the reader")
        findViewById<View>(R.id.playerBar).visibility = View.GONE
        pageBottomSpace()
        findViewById<android.widget.ScrollView>(R.id.pageScroll).apply {
            clipToPadding = false
            setPadding(paddingLeft, paddingTop, paddingRight, 0)
        }
        paintPlayButton()
    }

    /** بند ١٦ (3.0.0): الشريط تحت الصفحة فيه الجزء ورقم الصفحة — اسم السورة مرة واحدة بس،
     *  جوه شريط إطار الصفحة زي المرجع اللي اتفق عليه. */
    private fun paintBar() {
        val juzView = findViewById<TextView>(R.id.barJuz)
        val pageView = findViewById<TextView>(R.id.barPage)
        juzView.text = getString(R.string.mushaf_juz_value, Digits.of(QuranPages.juzOfPage(this, page).toString()))
        pageView.text = Digits.of(page.toString())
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

    /**
     * الدرج اتشال من القارئ نهائيًا (قرار محمد، ٢ يناير): القارئ = البالونة + المشغّل +
     * زر الرجوع للرئيسية. الدالتان باقيتان فاضيتين عشان النداءات القديمة تفضل آمنة.
     */
    private fun openDrawer() {
        closeBalloon()
    }

    @Suppress("unused")
    private fun openDrawerOld() {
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
        findViewById<View>(R.id.drawer)?.visibility = View.GONE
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
    /**
     * بند ١٥ (الموك المعتمد ٨:٠٥): الدرج أربع مجموعات بكروت مرتفعة — التنقل، القراءة،
     * الصوت، المحتوى — وكل الصفوف بنفس الارتفاع: أيقونة دائرية ذهبية باهتة على اليمين،
     * الاسم بخط عربي واحد، القيمة وسهم ‹ على الشمال، فواصل رفيعة بين الصفوف.
     * الـ١٣ خيار كلهم موجودين وموصولين؛ مفيش خيار اتشال ولا اتدمج.
     */
    /**
     * بند ك (٣١ ديسمبر): درج قارئ الصور بقى نفس مكوّن قارئ النص (ReaderPanel) — نفس
     * المجموعات ونفس الترتيب (التنقل · القراءة · الصوت) ونفس شكل الصفوف. الصف اللي
     * مالوش وجود في وضع الصور (وضع القراءة النصي) مبيتبنيش، وعدّاد السكرول التلقائي
     * بيدخل مكانه في مجموعة القراءة.
     */
    private fun buildDrawer() {
        val column = findViewById<LinearLayout>(R.id.drawerColumn)
        column.removeAllViews()
        val panel = ReaderPanel(
            this, palette,
            onCell = { cell ->
                when (cell) {
                    ReaderPanel.CELL_MUSHAF -> switchToTextMushaf()
                    ReaderPanel.CELL_INDEX -> {
                        closeDrawer()
                        startActivity(Intent(this, QuranActivity::class.java))
                    }
                    ReaderPanel.CELL_MARKS -> {
                        closeDrawer()
                        startActivity(
                            Intent(this, ReadingLogActivity::class.java)
                                .putExtra(ReadingLogActivity.EXTRA_MARKS_ONLY, true)
                        )
                    }
                    ReaderPanel.CELL_SEARCH -> {
                        closeDrawer()
                        startActivity(Intent(this, QuranSearchActivity::class.java))
                    }
                    ReaderPanel.CELL_AUTOSCROLL -> toggleAutoScroll()
                    ReaderPanel.CELL_REPEAT -> {
                        Prefs.mushafRepeat = (Prefs.mushafRepeat + 1) % 5
                        applyRepeatToController()
                        buildDrawer()
                    }
                }
            },
            reciters = { QuranAudio.reciters(this).filter { it.complete } },
            currentReciter = { Prefs.quranReciter },
            onReciterPicked = { code -> pickReciter(code) },
            imageMode = true,
            cellValue = { cell ->
                when (cell) {
                    ReaderPanel.CELL_INDEX ->
                        com.gprayer.app.core.Digits.of(
                            com.gprayer.app.core.QuranPages.juzOfPage(this, page).toString()
                        )
                    ReaderPanel.CELL_REPEAT -> repeatName()
                    ReaderPanel.CELL_AUTOSCROLL -> if (autoScrolling) getString(R.string.on) else getString(R.string.off)
                    else -> ""
                }
            },
            // عيب حرج (٢ يناير): خطة الحفظ كان مفيش أي مدخل بيفتح شاشتها، فالتذكير
            // كان بيطلب خطة محفوظة ومستحيل المستخدم يعملها. صف «خطة الحفظ» في درج
            // القارئ جانب عدّاد السكرول.
            extraReadingRow = {
                android.widget.LinearLayout(this).apply {
                    orientation = android.widget.LinearLayout.VERTICAL
                    addView(autoScrollRow())
                    addView(hifzPlanRow())
                }
            },
            showRecitationBar = { Prefs.quranShowRecitationBar },
            onShowRecitationBar = { on ->
                Prefs.quranShowRecitationBar = on
                applyRecitationBarVisibility()
                buildDrawer()
            },
            reduceMotionOn = { Prefs.reduceMotion },
            onReduceMotion = { on -> Prefs.reduceMotion = on; buildDrawer() }
        )
        column.addView(panel.rows())
    }

    /** بند ٢٣: شريط التلاوة يظهر بس لما يكون فيه تلاوة محمّلة أو شغالة والمفتاح مفتوح. */
    private fun applyRecitationBarVisibility() {
        val bar = findViewById<View>(R.id.playerBar) ?: return
        val state = runCatching { recitationController.state }.getOrNull()
        val active = state != null && (state.loaded || state.playing)
        bar.visibility = if (Prefs.quranShowRecitationBar && active) View.VISIBLE else View.GONE
    }

    /** «المكتوب» من درج الصور: يفتح المصحف النصي على نفس الآية اللي الواقف عليها. */
    private fun switchToTextMushaf() {
        Prefs.continueSurah = surah
        Prefs.continueAyah = ayah
        Prefs.mushafTextMode = true
        startActivity(
            Intent(this, QuranReaderActivity::class.java)
                .putExtra(QuranReaderActivity.EXTRA_SURAH, surah)
                .putExtra(QuranReaderActivity.EXTRA_AYAH, ayah)
        )
        finish()
    }

    /**
     * تغيير القارئ من الدرج: يوقف الصوت، يثبّت الآية الشغالة، يصفّر توقيتات القارئ القديم،
     * ويبدأ من نفس الآية على القارئ الجديد (نفس منطق لستة القرّاء، بقى في مكان واحد).
     */
    private fun pickReciter(code: String) {
        if (code == Prefs.quranReciter) return
        val st = recitationController.state
        val keepSurah = if (st.surah in 1..QuranMeta.SURAH_COUNT) st.surah else surah
        val keepAyah = if (st.ayah > 0) st.ayah else ayah
        recitationController.stop()
        Prefs.quranReciter = code
        com.gprayer.app.core.AyahTimeline.forget()
        surah = keepSurah
        val timed = com.gprayer.app.core.AyahTimeline.isTimed(this, code, keepSurah)
        val downloaded = com.gprayer.app.core.AudioLibrary.isReady(this, code, keepSurah)
        val startAyah = if (!timed && !downloaded && keepAyah > 1) {
            Toast.makeText(this, R.string.rec_switch_no_timings, Toast.LENGTH_LONG).show()
            1
        } else {
            keepAyah
        }
        ayah = startAyah
        listenSurah = keepSurah
        listenAyah = startAyah
        buildDrawer()
        startRecitation()
    }

    /** عنوان مجموعة صغير رمادي فوق الكارت. */
    private fun drawerGroupTitle(titleRes: Int): View = TextView(this).apply {
        text = getString(titleRes)
        textSize = 11.5f
        setTextColor(palette.muted)
        gravity = Gravity.START
        setPadding(dp(18f), dp(10f), dp(18f), dp(6f))
        Fonts.body(this, this@MushafReaderActivity, isBold = true)
    }

    /** الكارت: زوايا ٢٤، حدود رفيعة، وظل ناعم (مش أسود). */
    private fun drawerCard(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = dp(24f).toFloat()
            setColor(palette.card)
            setStroke(Math.max(1, dp(1f)), palette.stroke)
        }
        clipToOutline = true
        setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE)
        dividerDrawable = android.graphics.drawable.ColorDrawable(palette.divider)
        dividerPadding = dp(14f)
        elevation = dp(3f).toFloat()
    }

    private fun drawerCardParams(): LinearLayout.LayoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply {
        marginStart = dp(12f)
        marginEnd = dp(12f)
        bottomMargin = dp(6f)
    }

    /** صف واحد بالشكل المعتمد: أيقونة دائرية ذهبية باهتة، الاسم، القيمة، وسهم ‹. */
    private fun menuRow(
        iconRes: Int,
        label: String,
        value: String,
        divider: Boolean = true,
        onTap: (() -> Unit)? = null
    ): View {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), dp(13f), dp(14f), dp(13f))
            isClickable = true
            isFocusable = true
            onTap?.let { action -> setOnClickListener { action() } }
        }
        // الأيقونة الدائرية على اليمين (RTL): خلفية ذهبية باهتة والأيقونة ذهبية
        val icon = android.widget.ImageView(this).apply {
            setImageResource(iconRes)
            setColorFilter(palette.gold)
            setPadding(dp(9f), dp(9f), dp(9f), dp(9f))
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor((0x1FFFFFFF and palette.gold) or 0x14000000)
            }
        }
        row.addView(icon, LinearLayout.LayoutParams(dp(34f), dp(34f)).apply { marginStart = dp(4f) })
        row.addView(TextView(this).apply {
            text = label
            textSize = 14.5f
            setTextColor(palette.text)
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            maxLines = 1
            setPadding(dp(10f), 0, dp(8f), 0)
            Fonts.body(this, this@MushafReaderActivity)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (value.isNotEmpty()) {
            row.addView(TextView(this).apply {
                text = value
                textSize = 13f
                setTextColor(palette.muted)
                gravity = Gravity.LEFT or Gravity.CENTER_VERTICAL
                Fonts.body(this, this@MushafReaderActivity)
            })
        }
        row.addView(TextView(this).apply {
            text = "‹"
            textSize = 16f
            setTextColor(palette.muted)
            setPadding(dp(6f), 0, 0, 0)
        })
        wrap.addView(row, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        if (divider) {
            wrap.addView(View(this).apply { setBackgroundColor(palette.divider) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.6f))).apply {
                    marginStart = dp(60f)
                })
        }
        return wrap
    }

    /** صف التمرير التلقائي: الاسم والقيمة، وجواه كنترول − ٣ + بدل الشرائح الأربعة. */
    private fun autoScrollRow(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), dp(9f), dp(14f), dp(9f))
            isClickable = true
        }
        val icon = android.widget.ImageView(this).apply {
            setImageResource(R.drawable.ic_m_speed)
            setColorFilter(palette.gold)
            setPadding(dp(9f), dp(9f), dp(9f), dp(9f))
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor((0x1FFFFFFF and palette.gold) or 0x14000000)
            }
        }
        row.addView(icon, LinearLayout.LayoutParams(dp(34f), dp(34f)).apply { marginStart = dp(4f) })
        row.addView(TextView(this).apply {
            text = getString(R.string.panel_autoscroll)
            textSize = 14.5f
            setTextColor(palette.text)
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            setPadding(dp(10f), 0, dp(8f), 0)
            Fonts.body(this, this@MushafReaderActivity)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        fun stepper(glyph: String, onTap: () -> Unit): TextView = TextView(this).apply {
            text = glyph
            textSize = 17f
            setTextColor(palette.gold)
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            setOnClickListener { onTap() }
            layoutParams = LinearLayout.LayoutParams(dp(34f), dp(34f))
        }
        val speed = TextView(this).apply {
            text = com.gprayer.app.core.Digits.of(Prefs.mushafScrollSpeed.coerceIn(1, 4).toString())
            textSize = 14f
            setTextColor(palette.text)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(26f), dp(34f))
            Fonts.body(this, this@MushafReaderActivity, isBold = true)
        }
        row.addView(stepper("\u2212") {
            Prefs.mushafScrollSpeed = (Prefs.mushafScrollSpeed - 1).coerceIn(1, 4)
            buildDrawer()
        })
        row.addView(speed)
        row.addView(stepper("+") {
            Prefs.mushafScrollSpeed = (Prefs.mushafScrollSpeed + 1).coerceIn(1, 4)
            buildDrawer()
        })
        // لمسة على الاسم بتشغّل/توقف التمرير نفسه — نفس مسار الشريط القديم بالحرف
        row.setOnClickListener {
            toggleAutoScroll()
            buildDrawer()
        }
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        wrap.addView(row, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        wrap.addView(View(this).apply { setBackgroundColor(palette.divider) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.6f))).apply {
                marginStart = dp(60f)
            })
        return wrap
    }

    private fun readingModeNow(): Int = when {
        Prefs.quranLargeReading -> 2
        Prefs.quranContinuous -> 1
        else -> 0
    }

    private fun readingModeName(): String = getString(
        when (readingModeNow()) {
            2 -> R.string.reading_mode_large
            1 -> R.string.reading_mode_continuous
            else -> R.string.reading_mode_page
        }
    )

    private fun chooseReadingMode() {
        val options = listOf(
            0 to getString(R.string.reading_mode_page),
            1 to getString(R.string.reading_mode_continuous),
            2 to getString(R.string.reading_mode_large)
        )
        android.app.AlertDialog.Builder(this)
            .setTitle(R.string.reading_mode_title)
            .setSingleChoiceItems(options.map { it.second }.toTypedArray(), readingModeNow()) { d, which ->
                Prefs.quranLargeReading = options[which].first == 2
                Prefs.quranContinuous = options[which].first == 1
                d.dismiss()
                buildDrawer()
            }
            .show()
    }

    private fun levelName(level: com.gprayer.app.core.TextLevel): String = getString(
        when (level) {
            com.gprayer.app.core.TextLevel.SMALL -> R.string.text_size_small
            com.gprayer.app.core.TextLevel.LARGE -> R.string.text_size_large
            else -> R.string.text_size_normal
        }
    )

    private fun textSizeName(): String = levelName(com.gprayer.app.core.TextLevel.of(Prefs.fontScale))

    private fun chooseTextSize() {
        val levels = com.gprayer.app.core.TextLevel.values().toList()
        android.app.AlertDialog.Builder(this)
            .setTitle(R.string.settings_text_size)
            .setSingleChoiceItems(levels.map { levelName(it) }.toTypedArray(),
                levels.indexOf(com.gprayer.app.core.TextLevel.of(Prefs.fontScale))
            ) { d, which ->
                Prefs.fontScale = levels[which].scale
                d.dismiss()
                buildDrawer()
                recreate()
            }
            .show()
    }

    /** هل التلاوة شغالة دلوقتي — للسطر اللي في مجموعة الصوت. */
    private fun recitationPlaying(): Boolean = runCatching {
        val st = recitationController.state
        st.playing || st.loaded
    }.getOrDefault(false)

    /**
     * بند ١٩ (قرار محمد ٨:١٦): تظليل ذهبي خفيف للآية اللي في نص الشاشة أثناء القراءة بدون
     * صوت. أثناء التلاوة التظليل بتاعها هو اللي بيشتغل، فالدالة دي بتسكت لما الصوت شغال.
     */
    private fun highlightCenterAyah() {
        if (runCatching { recitationController.state.playing }.getOrDefault(false)) return
        val scroll = findViewById<android.widget.ScrollView>(R.id.pageScroll) ?: return
        if (scroll.height <= 0) return
        val loc = IntArray(2)
        scroll.getLocationOnScreen(loc)
        val x = loc[0] + scroll.width / 2f
        val y = loc[1] + scroll.height / 2f
        val verse = runCatching { image.verseAtScreenPoint(x, y) }.getOrNull() ?: return
        if (verse != image.highlight) {
            image.highlight = verse
            image.invalidate()
        }
    }

    /**
     * بند ٢٢ (قرار محمد): تحديد بالضغط المطوّل، وشريط نسخ/مشاركة بيظهر مع التحديد.
     * التحديد هنا على مستوى الآية — الصفحة صورة، فمفيش تحديد حرف بحرف.
     */
    private fun showSelectionBar(verse: String) {
        val parts = verse.split(":")
        val s = parts.getOrNull(0)?.toIntOrNull() ?: return
        val a = parts.getOrNull(1)?.toIntOrNull() ?: return
        val ayahText = runCatching {
            com.gprayer.app.core.QuranRepository.ayah(this, s, a)
        }.getOrNull().orEmpty()
        if (ayahText.isBlank()) return
        val reference = QuranMeta.name(s) + " · " + getString(R.string.mushaf_page) + " " + com.gprayer.app.core.Digits.of(a.toString())
        val quoted = "﴿" + ayahText + "﴾ (" + reference + ")"

        selectionBar?.let { (it.parent as? android.view.ViewGroup)?.removeView(it) }
        val root = findViewById<android.view.ViewGroup>(R.id.mushafRoot) ?: return
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(18f).toFloat()
                setColor(palette.card)
                setStroke(Math.max(1, dp(1f)), palette.stroke)
            }
            setPadding(dp(10f), dp(6f), dp(10f), dp(6f))
            elevation = dp(6f).toFloat()
        }
        fun action(labelRes: Int, onTap: () -> Unit): TextView = TextView(this).apply {
            text = getString(labelRes)
            textSize = 13.5f
            setTextColor(palette.gold)
            gravity = Gravity.CENTER
            setPadding(dp(14f), dp(10f), dp(14f), dp(10f))
            isClickable = true
            isFocusable = true
            Fonts.body(this, this@MushafReaderActivity, isBold = true)
            setOnClickListener { onTap() }
        }
        bar.addView(action(R.string.reader_action_copy) {
            val clip = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            clip.setPrimaryClip(android.content.ClipData.newPlainText(getString(R.string.app_name), quoted))
            android.widget.Toast.makeText(this, R.string.copied, android.widget.Toast.LENGTH_SHORT).show()
            hideSelectionBar()
        })
        bar.addView(action(R.string.reader_action_share) {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, quoted)
            }
            runCatching { startActivity(Intent.createChooser(send, getString(R.string.reader_action_share))) }
            hideSelectionBar()
        })
        val lp = android.widget.FrameLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(96f)
        }
        root.addView(bar, lp)
        selectionBar = bar
        // الشريط بيختفي لوحده بعد ٦ ثواني لو المستخدم ما اختارش
        bar.postDelayed({ hideSelectionBar() }, 6000)
    }

    private var selectionBar: View? = null

    private fun hideSelectionBar() {
        val bar = selectionBar ?: return
        (bar.parent as? android.view.ViewGroup)?.removeView(bar)
        selectionBar = null
    }

    /** بند ٢١: خط رفيع أعلى الشاشة بنسبة الورد/الختمة، ولمسة عليه تفتح ورد اليوم. */
    private fun paintWirdHairline() {
        val track = findViewById<View>(R.id.wirdHairline) ?: return
        val fill = findViewById<View>(R.id.wirdHairlineFill) ?: return
        val percent = runCatching {
            com.gprayer.app.core.KhatmaScheduler.progressPercent(this)
        }.getOrDefault(0).coerceIn(0, 100)
        track.post {
            val width = (track.width * percent / 100f).toInt()
            val lp = fill.layoutParams
            if (lp.width != width) {
                lp.width = width
                fill.layoutParams = lp
            }
            // مفيش خطة ختمة = الخط فاضي، واللمسة بتفتح شاشة الختمة
            track.alpha = if (percent > 0) 1f else 0.35f
        }
        track.setOnClickListener {
            if (!com.gprayer.app.core.KhatmaScheduler.hasPlan(this)) {
                startActivity(Intent(this, KhatmaActivity::class.java))
                return@setOnClickListener
            }
            val today = java.time.LocalDate.now().toEpochDay()
            val spot = com.gprayer.app.core.KhatmaScheduler.portionStart(this, today)
            val intent = Intent(this, MushafReaderActivity::class.java)
                .putExtra(MushafReaderActivity.EXTRA_SURAH, spot.first)
                .putExtra(MushafReaderActivity.EXTRA_AYAH, spot.second)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            startActivity(intent)
        }
    }

    /** عنوان مجموعة جوه الدرج — بيقول للمستخدم هو فين، بدل قايمة طويلة بلا تقسيم. */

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
        // بند ٤٤ (3.0.0): الخمسة المشهورين الأول، وبعدهم باقي القرّاء — مفيش قارئ اتشال.
        val famous = listOf(
            "abdulbasit-abdulsamad", "mahmoud-husary", "muhammad-minshawi",
            "maher-muaiqly", "abubakr-shatri"
        )
        val ordered = ArrayList<QuranAudio.Reciter>()
        famous.forEach { code -> reciters.firstOrNull { it.code == code }?.let { ordered.add(it) } }
        reciters.filter { it !in ordered }.forEach { ordered.add(it) }
        ordered.forEachIndexed { i, reciter ->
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
                if (reciter.code == Prefs.quranReciter) return@setOnClickListener
                // بند ٤٨ (من المراجعة): تغيير القارئ من درج الصور وسط التشغيل كان بيسيب
                // التوقيتات القديمة في الكاش والتشغيل يبدأ على القارئ الجديد — الصوت يمشي
                // على تايم لاين قارئ تاني. دلوقتي: نوقف الصوت، نثبّت الآية الشغالة، نصفّر
                // كاش التوقيتات، ونبدأ من نفس الآية على القارئ الجديد. ولو القارئ الجديد
                // مش متوقّت ولا سورته على الجهاز نبدأ من أول السورة ونقولها للمستخدم
                // بدل ما رقم الآية يكدب على اللي بيتسمع.
                val st = recitationController.state
                val keepSurah = if (st.surah in 1..QuranMeta.SURAH_COUNT) st.surah else surah
                val keepAyah = if (st.ayah > 0) st.ayah else ayah
                recitationController.stop()
                Prefs.quranReciter = reciter.code
                com.gprayer.app.core.AyahTimeline.forget()
                surah = keepSurah
                val timed = com.gprayer.app.core.AyahTimeline.isTimed(this, reciter.code, keepSurah)
                val downloaded =
                    com.gprayer.app.core.AudioLibrary.isReady(this, reciter.code, keepSurah)
                val startAyah = if (!timed && !downloaded && keepAyah > 1) {
                    Toast.makeText(
                        this,
                        R.string.rec_switch_no_timings,
                        Toast.LENGTH_LONG
                    ).show()
                    1
                } else {
                    keepAyah
                }
                ayah = startAyah
                listenSurah = keepSurah
                listenAyah = startAyah
                buildDrawer()
                startRecitation()
            }
            list.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        // بند ح (٣١ ديسمبر): مساحة سفلية للقايمة — آخر اسم قارئ كان بيتقص عند حد الكارت.
        card.addView(android.widget.ScrollView(this).apply {
            clipToPadding = false
            setPadding(0, 0, 0, dp(18f))
            addView(list)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(340f)))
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

    /** مدخل خطة الحفظ: بيفتح الشاشة اللي بتحفظ الخطة اللي تذكير الحفظ بيعتمد عليها. */
    private fun hifzPlanRow(): View = drawerRow(
        getString(R.string.mushaf_hifz_plan),
        "",
        R.drawable.ds_calendar
    ) {
        closeDrawer()
        startActivity(Intent(this, MemorizationActivity::class.java))
    }

    private fun reciterName(): String =
        QuranAudio.displayName(this, QuranAudio.reciter(this, Prefs.quranReciter))


    private fun drawerRow(
        label: String,
        value: String,
        iconRes: Int = 0,
        divider: Boolean = true,
        chevron: Boolean = false,
        chevronGlyph: String? = null,
        onClick: (() -> Unit)? = null
    ): View = ReaderMenu.row(
        this, palette,
        ReaderMenu.Item(
            label = label,
            value = value,
            iconRes = iconRes,
            chevron = chevron,
            chevronGlyph = chevronGlyph,
            divider = divider,
            onTap = onClick
        )
    )

    /** كارت بحواف مدوّرة — وحدة الشكل في الدرج كله */
    private fun roundedCard(): android.graphics.drawable.GradientDrawable =
        android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = dp(14f).toFloat()
            setColor(palette.card)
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

    /**
     * التكرار والوقوف بين الآيات ملك المشغّل المشترك (`RecitationController`): الشاشة بتنقل
     * اللي في الدرج له، ومفيش منطق تكرار تاني في الشاشة.
     */
    private fun applyRepeatToController() {
        // بند ٥٣ (من المراجعة): الوضع ٤ اسمه «السورة كاملة» وكان بيتبعت للـcontroller
        // كـ٣ لفّات — يعني الاسم بيوعد بحاجة والكود بيعمل حاجة تانية. الوحدة في الوضع ده
        // هي السورة نفسها (النطاق من أول السورة لآخرها)، مش عدد لفّات الآية، فبيتبعت ١.
        val rounds = when (Prefs.mushafRepeat) { 1 -> 2; 2 -> 3; 3 -> 5; 4 -> 1; else -> 1 }
        runCatching { recitationController.setRepeatRange(rounds) }
        runCatching { recitationController.setWaitForGap(Prefs.mushafStopAtAyah) }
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
