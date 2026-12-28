package com.gprayer.app.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.gprayer.app.R
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.QuranDisplay
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.TafsirPack
import com.gprayer.app.core.WordMeanings

/**
 * بالونة الآية — النسخة (ب) المعتمدة من محمد (٢٤ ديسمبر ٢٠٢٦).
 *
 * A tap on a verse raises a five-icon balloon; the balloon opens a card UNDER the page frame and
 * the page scrolls so the verse stays visible above the card. Nothing of the mushaf is covered:
 * the card is not an overlay, and the page keeps the full screen width and its own type size.
 *
 * The balloon sits just above the card and points at the verse; the card closes on an outside tap
 * or a second tap on the same verse.
 */
class AyahBalloon(
    private val activity: Activity,
    private val palette: Palette,
    private val onMark: (Int, Int) -> Unit,
    private val onListen: (Int, Int) -> Unit
) {

    private var surah = 1
    private var ayah = 1
    private var tab = 0
    var onTajweed: () -> Unit = {}

    /** علامة الآية: الأيقونة بتمتلي لما تكون محفوظة، مش ساكتة زي الأول. */
    fun setMarkActive(active: Boolean) {
        markActive = active
        iconByIndex[10]?.setColorFilter(if (active) palette.gold else palette.text)
    }
    // SPEC (127): كان {} — أيقونة المشاركة كانت بتدوّر ولا يوجد أي شوزر بيطلع لأن المستمع
    // الافتراضي فاضي. الافتراضي بقى المشاركة النصية الحقيقية.
    var onShareImage: () -> Unit = { shareAyah() }
    private var showing = false

    /** عنصر واحد في البالونة: أيقونة ٢٤dp واسم ٩sp تحتها */
    class Item(val icon: Int, val label: Int)

    /**
     * SPEC (136) — قرار محمد النهائي: ١١ أيقونة على صفين.
     * تفسير · ترجمة · معاني · سبب النزول · إعراب · بلاغة / تجويد · نسخ · مشاركة · سماع · علامة
     * الإعراب والبلاغة والتجويد من هنا بس (اتشالوا من الدرج).
     */
    // SPEC (محمد): ترتيب الفقاعة بالحرف — تفسير · سماع · نسخ · تجويد · معاني الكلمات ·
    // سبب النزول · إعراب · بلاغة · مشاركة الصفحة كصورة · علامة
    // ترتيب محمد الحرفي (٢٧ ديسمبر): الصف الأول معاني الكلمات · تجويد · نسخ · سماع · تفسير،
    // والصف الثاني علامة · مشاركة الصفحة كصورة · بلاغة · إعراب · سبب النزول. عشرة في ٥×٥.
    private val items = listOf(
        Item(R.drawable.ic_b_words, R.string.balloon_words),
        Item(R.drawable.ic_m_palette, R.string.drawer_tajweed),
        Item(R.drawable.ic_b_copy, R.string.balloon_copy),
        Item(R.drawable.ds_play, R.string.balloon_listen),
        Item(R.drawable.ic_b_tafsir, R.string.balloon_tafsir),
        Item(R.drawable.ds_bookmark, R.string.balloon_mark),
        Item(R.drawable.ds_share, R.string.balloon_share_image),
        Item(R.drawable.ic_tool_book_leaf, R.string.balloon_balagha),
        Item(R.drawable.ic_tool_book, R.string.balloon_irab),
        Item(R.drawable.ic_b_asbab, R.string.balloon_asbab)
    )

    /** كل أيقونة بمفتاح فهرسها في [items] — البالونة بتبني أربعة بس، والباقي في «المزيد». */
    private val iconByIndex = HashMap<Int, ImageView>()
    private var markActive = false

    /**
     * الظاهر في البالونة: تجويد · تفسير · سماع · نسخ — بنفس ترتيب الدرج بالظبط (SPEC 2.0.5).
     * الباقي (ترجمة · معاني · سبب النزول · إعراب · بلاغة · مشاركة · علامة) تحت «المزيد».
     */
    private val primary = listOf(0, 1, 2, 3)
    private val secondary = listOf(4, 5, 6, 7, 8, 9)

    private val title = TextView(activity)
    private val body = LinearLayout(activity)
    private val hint = TextView(activity)
    private val balloonRow = LinearLayout(activity)
    private var cardScroll: ScrollView? = null

    /** ارتفاع صفوف البالونة نفسها — الأيقونات لازم تفضل كلها ظاهرة. */
    fun balloonRowsHeight(): Int = if (balloonRow.height > 0) balloonRow.height else 0

    /**
     * سقف لارتفاع كارت الشرح. البالونة مثبّتة بـgravity BOTTOM، فالكارت الطويل بيمدّ
     * الحاوية لفوق لحد ما **الصف الأول من الأيقونات** يطلع بره الشاشة — وده اللي كان
     * بيخلي الإعراب والبلاغة (أول صف) يختفوا. السقف ده بيسيب مساحة الصفوف دائمًا،
     * والكارت نفسه بيتسحب جوّاه.
     */
    fun clampCard(maxHeight: Int) {
        val scroll = cardScroll ?: return
        if (maxHeight <= 0) return
        // المقارنة بارتفاع **المحتوى** جوه السكرول، مش بارتفاع الـView: بعد الـclamp
        // بيبقى height == maxHeight، فالمقارنة بالـView كانت بترجّعه WRAP_CONTENT
        // في النداء اللي بعده والكارت يطول تاني.
        val content = scroll.getChildAt(0)?.height ?: return
        if (content <= 0) return
        val wanted = if (content > maxHeight) maxHeight else ViewGroup.LayoutParams.WRAP_CONTENT
        val lp = scroll.layoutParams
        if (lp.height != wanted) {
            lp.height = wanted
            scroll.layoutParams = lp
            scroll.requestLayout()
        }
    }
    private val card = LinearLayout(activity)
    private var scrim: View? = null

    /**
     * ارتفاع الشريط السفلي في القارئ اللي بيستضيف البالونة. الدرج بيقف فوقه بالظبط،
     * والمقبض (حد الدرج العلوي) بيبقى ملزوق فيه بمسافة صفر.
     */
    private var bottomInsetPx = 0

    fun setBottomInset(px: Int) {
        bottomInsetPx = px
        container.setPadding(0, 0, 0, px)
        setBalloonBottomMargin(collapsed)
    }

    /** مطوية = الدرج مخفي والشريط الطرفي ظاهر. */
    private var collapsed = false

    /**
     * قرار محمد (٢٨ ديسمبر): البالونة درج أفقي بيختفي، وبيرجع من **شريط صغير على طرفه**
     * (مش من شريط جوه البالونة). الشريط ده بيفضل ظاهر على طرف الشاشة بعد الإخفاء.
     */
    private val edgeHandle = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        isClickable = true
        setPadding(0, 0, 0, 0)
        background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = dp(6f).toFloat()
            setColor(palette.card)
            setStroke(dp(1f), palette.stroke)
        }
    }

    val container = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        visibility = View.GONE
        tag = "ayahBalloon"
    }

    init {
        buildBalloon()
        buildCard()
        container.gravity = Gravity.BOTTOM
        // الدوسة برة اللوحة بتخفيها: مساحة شفافة فوق اللوحة بتاخد باقي الشاشة
        scrim = View(activity).apply {
            setBackgroundColor(0x00000000)
            isClickable = true
            setOnClickListener { dismiss() }
        }
        container.addView(scrim, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        // البالونة بتقف فوق شريط الصفحة (56dp) — من غير كده آخر صف بيتقص تحته
        // الموك: اللوحة ملزوقة على الأرض وآخرها آخر الشاشة — مفيش فراغ تحت
        container.setPadding(0, 0, 0, 0)
        // عيب محمد (٢٧ ديسمبر): «البالونة محتوياتها مش شغالة كلها» — الكارت اللي فيه
        // التفسير والمعاني وسبب النزول كان **مبني بس مش متضاف لأي حاوية**، فالدوس على
        // الأيقونة كان بيخلي الكارت «ظاهر» وهو مش في الشجرة أصلاً. هنا بيتضاف فوق صف
        // الأيقونات، ويظهر لما القسم يتفتح.
        card.visibility = View.GONE
        container.addView(card, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { gravity = Gravity.CENTER_HORIZONTAL })
        container.addView(balloonRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(190f)
        ).apply { gravity = Gravity.CENTER_HORIZONTAL })
        // قرار محمد (Signal 1798434827991): **مفيش مقبض عايم على الشاشة**. الدرج بيتفتح
        // من زرار البار السفلي، وبيتقفل من المقبض اللي جواه فوق الأيقونات أو بالدوسة برة
        // اللوحة. لما الدرج مطوي مفيش أي حاجة فوق نص المصحف.
        edgeHandle.visibility = View.GONE
    }

    // ---------------------------------------------------------------- build

    private fun buildBalloon() {
        balloonRow.isClickable = true
        balloonRow.orientation = LinearLayout.VERTICAL
        balloonRow.background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadii = floatArrayOf(dp(20f).toFloat(), dp(20f).toFloat(), dp(20f).toFloat(), dp(20f).toFloat(), 0f, 0f, 0f, 0f)
            setColor(palette.card)
        }
        balloonRow.setPadding(0, 0, 0, dp(6f))

        // شريط إخفاء ظاهر فوق الصفين — البالونة ما تختفيش لوحدها من غير علامة
        // قرار محمد (٢٨ ديسمبر): المقبض هو **حد الدرج العلوي** نفسه — شريط ذهبي ٩٦×٦dp
        // بحواف مدورة، ملزوق في أول الدرج (مش عايم في النص)، والدوس عليه يطوي/يفتح.
        val hide = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(8f), 0, dp(8f))
            isClickable = true
            setOnClickListener { if (collapsed) expandFromHandle() else dismiss() }
        }
        hide.addView(View(activity).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(3f).toFloat()
                setColor(palette.gold)
            }
        }, LinearLayout.LayoutParams(dp(96f), dp(6f)).apply { gravity = Gravity.CENTER })
        // سحب لتحت = إخفاء
        hide.setOnTouchListener(object : android.view.View.OnTouchListener {
            private var startY = 0f
            override fun onTouch(v: android.view.View, e: android.view.MotionEvent): Boolean {
                when (e.action) {
                    android.view.MotionEvent.ACTION_DOWN -> startY = e.rawY
                    android.view.MotionEvent.ACTION_UP -> if (e.rawY - startY > dp(24f)) dismiss()
                }
                return true
            }
        })
        balloonRow.addView(hide, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        // قرار محمد: العشرة كلهم ظاهرين في البالونة، صفين × خمسة، ولا يوجد «المزيد»
        iconsBox = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val h = dp(51f)
        listOf(items.indices.take(5), items.indices.drop(5)).forEach { row ->
            val line = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            row.forEach { index ->
                line.addView(cell(index, items[index]), LinearLayout.LayoutParams(0, h, 1f))
            }
            iconsBox.addView(line, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            ))
        }
        balloonRow.addView(iconsBox, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
    }

    /** صفوف الأيقونات، تتخفي لما الدرج يطوي ويفضل المقبض بس. */
    private lateinit var iconsBox: LinearLayout

    /** «المزيد»: نفس الشكل، وبتفتح الباقي في قايمة بعناوين وأيقونات. */
    private fun moreCell(): View {
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(1f), dp(2f), dp(1f), dp(2f))
            isClickable = true
            isFocusable = true
            setOnClickListener { showMore() }
        }
        val icon = ImageView(activity).apply {
            setImageResource(R.drawable.ic_b_more)
            setColorFilter(palette.text)
            contentDescription = activity.getString(R.string.balloon_more)
        }
        val iconSize = dp(27f)
        box.addView(icon, LinearLayout.LayoutParams(iconSize, iconSize).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })
        val label = TextView(activity).apply {
            text = activity.getString(R.string.balloon_more)
            textSize = 10f
            setTextColor(palette.muted)
            gravity = Gravity.CENTER
            maxLines = 2
            Fonts.body(this, activity)
        }
        box.addView(label, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(3f) })
        return box
    }

    /** قايمة «المزيد»: نفس بنود الدرج الثانوية، بنفس الترتيب. */
    private fun showMore() {
        val column = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val dialog = android.app.AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.balloon_more))
            .setView(column)
            .create()
        for (index in secondary) {
            val item = items[index]
            val line = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16f), dp(12f), dp(16f), dp(12f))
                isClickable = true
                setOnClickListener {
                    dialog.dismiss()
                    onItem(index)
                }
            }
            line.addView(ImageView(activity).apply {
                setImageResource(item.icon)
                setColorFilter(palette.gold)
                contentDescription = activity.getString(item.label)
            }, LinearLayout.LayoutParams(dp(22f), dp(22f)))
            line.addView(TextView(activity).apply {
                text = activity.getString(item.label)
                textSize = 15f
                setTextColor(palette.text)
                setPadding(dp(12f), 0, 0, 0)
                Fonts.body(this, activity)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            column.addView(line)
        }
        dialog.show()
    }

    /** خلية واحدة: أيقونة ٢٤dp واسم ١١sp تحتها — من غير قطع */
    private fun cell(index: Int, item: Item): View {
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(1f), dp(2f), dp(1f), dp(2f))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                android.util.Log.d("GpBalloon", "tap item " + index)
                onItem(index)
            }
        }
        val icon = ImageView(activity).apply {
            setImageResource(item.icon)
            setColorFilter(palette.text)
            contentDescription = activity.getString(item.label)
            setPadding(dp(1f), dp(1f), dp(1f), dp(1f))
        }
        iconByIndex[index] = icon
        val iconSize = dp(27f)
        // الموك: الأيقونة جوه دايرة ممتلئة
        val circle = android.widget.FrameLayout(activity).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor((palette.text and 0x00FFFFFF) or 0x1A000000)
            }
        }
        circle.addView(icon, android.widget.FrameLayout.LayoutParams(
            dp(14f), dp(14f), Gravity.CENTER
        ))
        box.addView(circle, LinearLayout.LayoutParams(iconSize, iconSize).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })
        val label = TextView(activity).apply {
            text = activity.getString(item.label)
            // عيب محمد (٢٨ ديسمبر): «Share the page as image» و«Occasion of revelation» كانوا
            // بيتقصّوا. سطرين بخط أصغر بدل سطر واحد مقصوص.
            textSize = 9f
            setTextColor(palette.muted)
            gravity = Gravity.CENTER
            maxLines = 2
            Fonts.body(this, activity)
        }
        box.addView(label, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(3f) })
        return box
    }

    private fun buildCard() {
        card.orientation = LinearLayout.VERTICAL
        card.background = goldEdge(inner = palette.card)
        // عيب محمد (٢٨ ديسمبر): النص كان بيترسم **بره** حدود الكارت ويركب على صف الأيقونات.
        // الكارت لازم يقص أولاده على حدوده، والخلفية outline بتخلي القص بحدود الحواف المدورة.
        card.clipChildren = true
        card.clipToOutline = true
        card.setPadding(dp(14f), dp(10f), dp(14f), dp(10f))

        val head = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        title.textSize = 12f
        title.setTextColor(palette.gold)
        title.gravity = Gravity.START or Gravity.CENTER_VERTICAL
        Fonts.body(title, activity, true)
        head.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        // قرار محمد (٢٨ ديسمبر): زر إغلاق ظاهر (X) على **كل** كارت — معاني · سبب النزول ·
        // إعراب · بلاغة · تفسير — بنفس شكل كارت التفسير اللي في الصورة. قبل كده الـX كان
        // ١٨dp ومطلي بلون باهت، ولأن الكارت كان بيطلع بره الشاشة من فوق مكانش بيبان خالص.
        // الإغلاق بيرجّع لصف الأيقونات، مش بيقفل الدرج كله.
        head.addView(ImageView(activity).apply {
            setImageResource(R.drawable.ic_close)
            setColorFilter(palette.gold)
            contentDescription = activity.getString(R.string.close)
            setPadding(dp(7f), dp(7f), dp(7f), dp(7f))
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor((palette.text and 0x00FFFFFF) or 0x14000000)
            }
            setOnClickListener { closeCard() }
        }, LinearLayout.LayoutParams(dp(32f), dp(32f)))
        card.addView(head, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        body.orientation = LinearLayout.VERTICAL
        val scroll = ScrollView(activity).apply {
            addView(body)
            isFillViewport = false
        }
        cardScroll = scroll
        card.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8f) })

        hint.textSize = 9f
        hint.setTextColor(palette.muted)
        hint.gravity = Gravity.CENTER
        Fonts.body(hint, activity)
        card.addView(hint, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(4f) })
    }

    /** حد ذهبي رفيع حوالين الكارت — نفس إطار صفحة المصحف */
    private fun goldEdge(inner: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(10f).toFloat()
        setColor(inner)
        setStroke(dp(1.5f).toInt().coerceAtLeast(1), palette.gold)
    }

    // ---------------------------------------------------------------- show

    fun isShowing(): Boolean = showing

    fun verse(): String = "$surah:$ayah"

    fun show(s: Int, a: Int, tab: Int = 0, onPlaced: (() -> Unit)? = null) {
        // لازم الكونتير ياخد الشاشة كلها عشان الدوسة برة اللوحة تتلقط
        // الحاوية لازم تاخد الشاشة كلها: الـscrim بيلقط الدوسة برة اللوحة، والدرج بيتحط
        // في الآخر. قبل كده كانت بتتضاف بارتفاع WRAP_CONTENT، فالمقبض كان بيطلع عايم في
        // نص الشاشة فوق نص المصحف (عيب محمد ٢٨ ديسمبر).
        when (val lp = container.layoutParams) {
            is LinearLayout.LayoutParams -> {
                if (lp.height != LinearLayout.LayoutParams.MATCH_PARENT) {
                    lp.height = LinearLayout.LayoutParams.MATCH_PARENT
                    container.layoutParams = lp
                }
            }
            is android.widget.FrameLayout.LayoutParams -> {
                if (lp.height != android.widget.FrameLayout.LayoutParams.MATCH_PARENT) {
                    lp.height = android.widget.FrameLayout.LayoutParams.MATCH_PARENT
                    container.layoutParams = lp
                }
            }
            else -> Unit
        }
        surah = s
        ayah = a
        showing = true
        collapsed = false
        edgeHandle.visibility = View.GONE
        balloonRow.visibility = View.VISIBLE
        card.visibility = View.GONE
        container.visibility = View.VISIBLE
        // SPEC (132): في وضع النص الكارت كان بيتقاس ويفضل مستخبي ورا القائمة.
        container.bringToFront()
        container.alpha = 1f
        container.translationY = 0f
        container.translationX = 0f
        // الموك: البالونة بتفتح نضيفة — الشيت فيه صفين الدواير بس، والكارت بيظهر
        // لما المستخدم يدوس على وظيفة. openTab هنا كان بيفتح «تفسير» أوتوماتيك.
        card.visibility = View.GONE
        // بعد ما يتقاس، القارئ بيزحلق الصفحة لحد ما الآية تبان فوق الكارت
        container.post { onPlaced?.invoke() }
    }

    fun dismiss() {
        showing = false
        collapse()
    }

    /**
     * الطي: الدرج (الكارت + صف الأيقونات) يختفي، والحاوية تفضل شفافة فوق الصفحة عشان
     * الشريط الطرفي يبان ويستقبل الدوس، والـscrim يتقفل عشان باقي الشاشة تشتغل عادي.
     */
    private fun collapse() {
        collapsed = true
        card.visibility = View.GONE
        if (::iconsBox.isInitialized) iconsBox.visibility = View.VISIBLE
        edgeHandle.visibility = View.GONE
        container.visibility = View.GONE
        showing = false
    }

    /** الدوس على الشريط الطرفي: الدرج يرجع بصف الأيقونات (الكارت يفضل مقفول). */
    fun expandFromHandle() {
        collapsed = false
        showing = true
        edgeHandle.visibility = View.GONE
        balloonRow.visibility = View.VISIBLE
        if (::iconsBox.isInitialized) iconsBox.visibility = View.VISIBLE
        setBalloonBottomMargin(collapsed = false)
        scrim?.let { s ->
            s.isClickable = true
            (s.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                lp.height = 0
                lp.weight = 1f
                s.layoutParams = lp
            }
        }
        container.visibility = View.VISIBLE
        container.bringToFront()
    }

    /**
     * الدرج مطوي: المقبض بيقف على **حد منطقة الدرج** فوق الشريط السفلي بالظبط (مسافة صفر)،
     * ومفتوح: الدرج ملزوق على الأرض زي الأصل.
     */
    private fun setBalloonBottomMargin(collapsed: Boolean) {
        (balloonRow.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
            val wantedMargin = 0
            // مطوي: الدرج يقصر على المقبض بس (wrap_content) — قبل كده كان بيفضل بارتفاعه
            // الكامل (١٩٠dp) فبيبان كارت أبيض فاضي في نص الشاشة.
            val wantedHeight = if (collapsed) ViewGroup.LayoutParams.WRAP_CONTENT else dp(190f)
            if (lp.bottomMargin != wantedMargin || lp.height != wantedHeight) {
                lp.bottomMargin = wantedMargin
                lp.height = wantedHeight
                balloonRow.layoutParams = lp
            }
        }
    }

    /** للاختبارات: الدرج مطوي ولا مفتوح، والشريط الطرفي ظاهر ولا لأ. */
    internal fun isCollapsedForTest(): Boolean = collapsed

    internal fun edgeHandleVisibleForTest(): Boolean = edgeHandle.visibility == View.VISIBLE

    private fun onItem(index: Int) {
        // الفهرس هنا لازم يمشي مع ترتيب items بالحرف — قبل كده كان متأخر عن القايمة
        // فكانت أيقونة بتفتح شغل أيقونة تانية.
        when (index) {
            0 -> openTab(1)   // معاني الكلمات
            1 -> runCatching { onTajweed() }.onFailure { toast(R.string.tajweed_off_toast) }
            2 -> if (!runCatching { copyAyah() }.isSuccess) toast(R.string.copy_failed)
            3 -> onListen(surah, ayah)
            4 -> openTab(0)   // تفسير
            5 -> if (!runCatching { onMark(surah, ayah) }.isSuccess) toast(R.string.mark_failed)
            6 -> if (!runCatching { onShareImage() }.isSuccess) toast(R.string.share_failed)
            7 -> openTab(4)   // بلاغة
            8 -> openTab(3)   // إعراب
            9 -> openTab(2)   // سبب النزول
        }
    }

    /**
     * الهيدر ثابت: «آية ٢٥٥ · البقرة». المحتوى أقسام مطوية — تفسير ومعاني ظاهرين،
     * والباقي (ترجمة · سبب النزول) بيتفتح بالدوس على «المزيد من الأقسام».
     */
    /** للاختبارات: آخر تاب اتفتح من أيقونة، وضغطة على أي أيقونة بالترتيب. */
    internal var lastTabForTest: Int? = null

    internal fun tapForTest(index: Int) = onItem(index)

    private fun openTab(index: Int) {
        card.visibility = View.VISIBLE
        tab = index.coerceIn(0, 4)
        lastTabForTest = tab
        title.text = activity.getString(
            R.string.balloon_header,
            Digits.of(ayah.toString()),
            QuranMeta.name(surah)
        )
        buildSections()
        hint.text = activity.getString(R.string.balloon_hint)
        fitCardHeight()
    }

    /**
     * قرار محمد (٢٨ ديسمبر) — «مش كارت متمدد لمليون الشاشة ومقطوع من فوق»:
     * الكارت بيقف عند ٧٠٪ من الشاشة كحد أقصى، والنص بيتمرر جوّاه، والعنوان وأول النص
     * بيبانوا من فوق. قبل كده كان الـScrollView بيتقاس WRAP_CONTENT فالكونتينر كان بيتمدّ
     * لفوق والشاشة تقص أول الكارت (العنوان والـX).
     */
    private fun fitCardHeight() {
        val screen = activity.resources.displayMetrics.heightPixels
        // كارت جديد: نرجع لـWRAP_CONTENT الأول عشان قسم قصير ما يورّثش ارتفاع قسم طويل
        (card.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
            if (lp.height != ViewGroup.LayoutParams.WRAP_CONTENT) {
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
                card.layoutParams = lp
                card.requestLayout()
            }
        }
        card.post {
            if (card.visibility != View.VISIBLE) return@post
            val scroll = cardScroll ?: return@post
            val contentH = scroll.getChildAt(0)?.height ?: 0
            if (contentH <= 0) return@post
            val rootH = if (container.height > 0) container.height else screen
            val rowsH = if (balloonRow.height > 0) balloonRow.height else dp(190f)
            val cap = minOf((screen * 0.70f).toInt(), rootH - rowsH - bottomInsetPx - dp(12f))
                .coerceAtLeast(dp(180f))
            // ارتفاع الرأس + التلميح + الحشو: الباقي هو اللي بيتاح للنص، وبعد كده النص
            // بيتمرر جوه الـScrollView بدل ما يترسم بره الكارت.
            val headH = (card.getChildAt(0) as? View)?.height ?: 0
            val hintH = if (hint.height > 0) hint.height else 0
            val chrome = headH + hintH + dp(8f) + dp(4f) + card.paddingTop + card.paddingBottom
            val maxScroll = (cap - chrome).coerceAtLeast(dp(80f))
            val wanted = minOf(contentH, maxScroll)
            val lp = scroll.layoutParams
            if (lp.height != wanted) {
                lp.height = wanted
                scroll.layoutParams = lp
                scroll.requestLayout()
            }
            val cardWanted = minOf(cap, chrome + wanted)
            val clp = card.layoutParams
            if (clp.height != cardWanted) {
                clp.height = cardWanted
                card.layoutParams = clp
                card.requestLayout()
            }
        }
    }

    /** إغلاق الكارت لوحده: النص يختفي وصف الأيقونات يفضل مكانه (طلب محمد ٢٨ ديسمبر). */
    fun closeCard() {
        card.visibility = View.GONE
        if (::iconsBox.isInitialized) iconsBox.visibility = View.VISIBLE
        balloonRow.visibility = View.VISIBLE
        container.visibility = View.VISIBLE
        showing = true
    }

    /** للاختبارات ومفتاح الرجوع: الكارت مفتوح ولا لأ. */
    fun isCardOpen(): Boolean = card.visibility == View.VISIBLE

    private val sectionBody = HashMap<Int, LinearLayout>()
    private val sectionChevron = HashMap<Int, ImageView>()

    private fun buildSections() {
        body.removeAllViews()
        sectionBody.clear()
        sectionChevron.clear()
        // عيب محمد (٢٧ ديسمبر): «المزيد من الأقسام» كان بيضيف قسم رابع عنوانه «سبب النزول»
        // ونصه تفسير — قسم مكرر بعنوان غلط. الأقسام تلاتة بس، كلها ظاهرة من الأول:
        // تفسير · معاني الكلمات · سبب النزول.
        // إعراب · بلاغة: نفس كارت التفسير بالظبط (قرار محمد ٢٧ ديسمبر: مفيش شكل تاني)،
        // بدل ما كانوا يفتحوا AlertDialog بره البالونة.
        // قرار محمد (٢٨ ديسمبر): كل أيقونة تفتح **كارت لوحده** فيه نصها هي بس.
        // مفيش قايمة أقسام جوه أي كارت. القسم اللي اتختار هو الوحيد اللي بيتضاف.
        addOnly(tab)
    }

    /** كارت قسم واحد: عنوانه الصغير بالذهبي، وتحته نصه هو، بنفس شكل كارت التفسير. */
    private fun addOnly(index: Int) {
        val title = TextView(activity).apply {
            text = activity.getString(labelFor(index))
            textSize = 12.5f
            setTextColor(palette.gold)
            setPadding(0, dp(6f), 0, dp(4f))
            Fonts.body(this, activity, true)
        }
        body.addView(title, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        val content = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        body.addView(content, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        sectionBody[index] = content
        fill(index, content)
    }

    private fun labelFor(index: Int): Int = when (index) {
        0 -> R.string.balloon_tafsir
        1 -> R.string.balloon_words
        2 -> R.string.balloon_asbab
        3 -> R.string.balloon_irab
        else -> R.string.balloon_balagha
    }

    private fun addSection(index: Int) {
        val head = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(7f), 0, dp(5f))
            isClickable = true
        }
        val chevron = ImageView(activity).apply {
            setImageResource(R.drawable.ic_chevron_left)
            setColorFilter(palette.gold)
        }
        head.addView(chevron, LinearLayout.LayoutParams(dp(14f), dp(14f)))
        head.addView(TextView(activity).apply {
            text = activity.getString(labelFor(index))
            textSize = 12.5f
            setTextColor(palette.gold)
            setPadding(dp(6f), 0, 0, 0)
            Fonts.body(this, activity, true)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        head.setOnClickListener { toggleSection(index) }
        body.addView(head, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        body.addView(content, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        sectionBody[index] = content
        sectionChevron[index] = chevron
        fill(index, content)
    }

    private fun toggleSection(index: Int) {
        val content = sectionBody[index] ?: return
        val open = content.visibility == View.VISIBLE
        content.visibility = if (open) View.GONE else View.VISIBLE
        sectionChevron[index]?.setImageResource(
            if (open) R.drawable.ic_chevron_left else R.drawable.ic_chevron_up
        )
    }

    private fun expand(index: Int) {
        val content = sectionBody[index] ?: return
        content.visibility = View.VISIBLE
        sectionChevron[index]?.setImageResource(R.drawable.ic_chevron_up)
    }

    private fun fill(index: Int, host: LinearLayout) {
        when (index) {
            1 -> paintWords(host)
            2 -> paintText(host, TafsirPack.asbab(activity, surah, ayah).orEmpty())
            3 -> paintSource(host, com.gprayer.app.core.QuranSources.IRAB)
            4 -> paintSource(host, com.gprayer.app.core.QuranSources.BALAGHA)
            else -> paintText(host, TafsirPack.tafsir(activity, surah, ayah).orEmpty())
        }
    }

    /** قسم الإعراب/البلاغة: سطر النسبة بالذهبي، وبعده النص، بنفس تنسيق باقي الأقسام. */
    private fun paintSource(host: LinearLayout, kind: String) {
        val text = runCatching {
            com.gprayer.app.core.QuranSources.text(activity, kind, surah, ayah)
        }.getOrNull()
        if (text.isNullOrBlank()) {
            paintText(host, "")
            return
        }
        host.addView(TextView(activity).apply {
            this.text = com.gprayer.app.core.QuranSources.credit(kind)
            textSize = 11.5f
            setTextColor(palette.gold)
            textDirection = View.TEXT_DIRECTION_RTL
            Fonts.body(this, activity, true)
        })
        paintText(host, text)
    }

    private fun paintText(host: LinearLayout, text: String) {
        host.addView(TextView(activity).apply {
            this.text = text.ifEmpty { activity.getString(R.string.sheet_empty) }
            textSize = 13f
            setTextColor(palette.text)
            setLineSpacing(dp(5f).toFloat(), 1f)
            textDirection = View.TEXT_DIRECTION_RTL
            Fonts.body(this, activity)
        })
    }

    private fun paintWords(host: LinearLayout) {
        val entries = WordMeanings.forAyah(activity, surah, ayah)
        if (entries.isEmpty()) {
            paintText(host, "")
            return
        }
        entries.take(3).forEach { entry ->
            host.addView(TextView(activity).apply {
                text = entry.bookTitle + if (entry.author.isNotBlank()) " · " + entry.author else ""
                textSize = 11.5f
                setTextColor(palette.gold)
                Fonts.body(this, activity, true)
            })
            host.addView(TextView(activity).apply {
                this.text = entry.text
                textSize = 13f
                setTextColor(palette.text)
                textDirection = View.TEXT_DIRECTION_RTL
                Fonts.body(this, activity)
            })
        }
    }

    // ---------------------------------------------------------------- actions

    private fun toast(res: Int) {
        android.widget.Toast.makeText(activity, res, android.widget.Toast.LENGTH_SHORT).show()
    }

    fun copyAyah() {
        val text = QuranDisplay.ayah(activity, surah, ayah)
        // المدير بيتجاب من النشاط، ولو ما رجعش بنجيبه من التطبيق نفسه
        val clipboard = (activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)
            ?: (activity.applicationContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)
        clipboard?.setPrimaryClip(ClipData.newPlainText(QuranMeta.name(surah) + " " + ayah, text))
        Toast.makeText(activity, R.string.copy_text, Toast.LENGTH_SHORT).show()
    }

    fun shareAyah() {
        try {
            val text = QuranDisplay.ayah(activity, surah, ayah)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            android.util.Log.d("GpShare", "shareAyah: launching chooser for $surah:$ayah")
            val chooser = Intent.createChooser(send, activity.getString(R.string.share_via))
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            activity.startActivity(chooser)
            android.util.Log.d("GpShare", "shareAyah: chooser started")
        } catch (t: Throwable) {
            android.util.Log.e("GpShare", "shareAyah failed", t)
            toast(R.string.share_failed)
        }
    }

    private fun dp(value: Float): Int =
        (value * activity.resources.displayMetrics.density).toInt()
}
