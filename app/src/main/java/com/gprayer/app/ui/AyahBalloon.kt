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
import com.gprayer.app.core.TranslationRepository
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
        if (iconViews.size > 10) iconViews[10].setColorFilter(if (active) palette.gold else palette.text)
    }
    // SPEC (127): كان {} — أيقونة المشاركة كانت بتدوّر ومفيش أي شوزر بيطلع لأن المستمع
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
    private val items = listOf(
        Item(R.drawable.ic_b_tafsir, R.string.balloon_tafsir),
        Item(R.drawable.ic_b_translate, R.string.balloon_translation),
        Item(R.drawable.ic_b_words, R.string.balloon_words),
        Item(R.drawable.ic_b_asbab, R.string.balloon_asbab),
        Item(R.drawable.ic_tool_book, R.string.balloon_irab),
        Item(R.drawable.ic_tool_book_leaf, R.string.balloon_balagha),
        Item(R.drawable.ic_m_palette, R.string.drawer_tajweed),
        Item(R.drawable.ic_b_copy, R.string.balloon_copy),
        Item(R.drawable.ds_share, R.string.balloon_share_image),
        Item(R.drawable.ds_play, R.string.balloon_listen),
        Item(R.drawable.ds_bookmark, R.string.balloon_mark)
    )

    private val iconViews = ArrayList<ImageView>()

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
        val measured = if (scroll.height > 0) scroll.height else scroll.measuredHeight
        if (measured <= 0) return
        val lp = scroll.layoutParams
        if (measured <= maxHeight) {
            // المحتوى قصير تاني: نرجّع الكارت لارتفاعه الطبيعي بدل ما يفضل طويل بسقف قديم
            if (lp.height != ViewGroup.LayoutParams.WRAP_CONTENT) {
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
                scroll.layoutParams = lp
                scroll.requestLayout()
            }
            return
        }
        if (lp.height == maxHeight) return
        lp.height = maxHeight
        scroll.layoutParams = lp
        scroll.requestLayout()
    }
    private val card = LinearLayout(activity)

    val container = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        visibility = View.GONE
        tag = "ayahBalloon"
    }

    init {
        buildBalloon()
        buildCard()
        container.addView(balloonRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { gravity = Gravity.CENTER_HORIZONTAL })
        container.addView(card, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6f) })
    }

    // ---------------------------------------------------------------- build

    private fun buildBalloon() {
        balloonRow.isClickable = true
        balloonRow.orientation = LinearLayout.VERTICAL
        balloonRow.background = goldEdge(inner = palette.card)
        balloonRow.setPadding(dp(8f), dp(8f), dp(8f), dp(6f))

        // صفان متساويان: ٦ أعمدة ثابتة، والأيقونات موزّعة بالتساوي مش مضغوطة
        val columns = 6
        items.chunked(columns).forEach { chunk ->
            val line = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            chunk.forEachIndexed { indexInRow, item ->
                val index = iconViews.size
                line.addView(cell(index, item), LinearLayout.LayoutParams(
                    0, activity.resources.getDimensionPixelSize(R.dimen.balloon_cell_height), 1f
                ))
            }
            // خلايا فاضية في الصف الأخير عشان الأعمدة تفضل على نفس المحاذاة
            repeat(columns - chunk.size) {
                line.addView(View(activity), LinearLayout.LayoutParams(
                    0, activity.resources.getDimensionPixelSize(R.dimen.balloon_cell_height), 1f
                ))
            }
            balloonRow.addView(line, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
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
        iconViews.add(icon)
        val iconSize = activity.resources.getDimensionPixelSize(R.dimen.balloon_icon)
        box.addView(icon, LinearLayout.LayoutParams(iconSize, iconSize).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })
        val label = TextView(activity).apply {
            text = activity.getString(item.label)
            textSize = activity.resources.getDimension(R.dimen.balloon_label) /
                activity.resources.displayMetrics.scaledDensity
            setTextColor(palette.muted)
            gravity = Gravity.CENTER
            maxLines = 2
            setLineSpacing(0f, 0.9f)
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
        head.addView(ImageView(activity).apply {
            setImageResource(R.drawable.ic_close)
            setColorFilter(palette.muted)
            contentDescription = activity.getString(R.string.close)
            setPadding(dp(2f), dp(2f), dp(2f), dp(2f))
            setOnClickListener { dismiss() }
        }, LinearLayout.LayoutParams(dp(18f), dp(18f)))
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
        surah = s
        ayah = a
        showing = true
        container.visibility = View.VISIBLE
        // SPEC (132): في وضع النص الكارت كان بيتقاس ويفضل مستخبي ورا القائمة.
        container.bringToFront()
        container.alpha = 1f
        container.translationY = 0f
        container.translationX = 0f
        openTab(tab)
        // بعد ما يتقاس، القارئ بيزحلق الصفحة لحد ما الآية تبان فوق الكارت
        container.post { onPlaced?.invoke() }
    }

    fun dismiss() {
        showing = false
        container.visibility = View.GONE
    }

    private fun onItem(index: Int) {
        when (index) {
            0 -> openTab(0)
            1 -> openTab(1)
            2 -> openTab(2)
            3 -> openTab(3)
            4 -> AyahSourceDialog.show(activity, palette, com.gprayer.app.core.QuranSources.IRAB, surah, ayah)
            5 -> AyahSourceDialog.show(activity, palette, com.gprayer.app.core.QuranSources.BALAGHA, surah, ayah)
            6 -> runCatching { onTajweed() }.onFailure { toast(R.string.tajweed_off_toast) }
            7 -> if (!runCatching { copyAyah() }.isSuccess) toast(R.string.copy_failed)
            8 -> if (!runCatching { onShareImage() }.isSuccess) toast(R.string.share_failed)
            9 -> onListen(surah, ayah)
            10 -> if (!runCatching { onMark(surah, ayah) }.isSuccess) toast(R.string.mark_failed)
        }
    }

    private fun openTab(index: Int) {
        tab = index.coerceIn(0, 3)
        // المختار بس بيتلوّن ذهبي — الشكل ما بيتغيّرش
        iconViews.forEachIndexed { i, view ->
            view.setColorFilter(if (i == tab) palette.gold else palette.text)
        }
        title.text = activity.getString(
            when (tab) {
                0 -> R.string.balloon_title_tafsir
                1 -> R.string.balloon_title_translation
                2 -> R.string.balloon_title_words
                else -> R.string.balloon_title_asbab
            },
            Digits.of(ayah.toString())
        )
        body.removeAllViews()
        when (tab) {
            2 -> paintWords()
            3 -> paintText(TafsirPack.asbab(activity, surah, ayah).orEmpty())
            else -> paintText(
                if (tab == 0) TafsirPack.tafsir(activity, surah, ayah).orEmpty()
                else TranslationRepository.ayah(activity, surah, ayah)
            )
        }
        hint.text = if (tab == 2) "" else activity.getString(R.string.balloon_hint)
    }

    private fun paintText(text: String) {
        body.addView(TextView(activity).apply {
            this.text = text.ifEmpty { activity.getString(R.string.sheet_empty) }
            textSize = 13f
            setTextColor(palette.text)
            setLineSpacing(dp(5f).toFloat(), 1f)
            textDirection = View.TEXT_DIRECTION_RTL
            maxLines = 5
            Fonts.body(this, activity)
        })
    }

    private fun paintWords() {
        val entries = WordMeanings.forAyah(activity, surah, ayah)
        if (entries.isEmpty()) {
            paintText("")
            return
        }
        entries.take(3).forEach { entry ->
            body.addView(TextView(activity).apply {
                text = entry.bookTitle + if (entry.author.isNotBlank()) " · " + entry.author else ""
                textSize = 11.5f
                setTextColor(palette.gold)
                Fonts.body(this, activity, true)
            })
            body.addView(TextView(activity).apply {
                this.text = entry.text
                textSize = 13f
                setTextColor(palette.text)
                textDirection = View.TEXT_DIRECTION_RTL
                maxLines = 3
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
        val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(QuranMeta.name(surah) + " " + ayah, text))
        Toast.makeText(activity, R.string.copy_text, Toast.LENGTH_SHORT).show()
    }

    fun shareAyah() {
        try {
            val text = QuranDisplay.ayah(activity, surah, ayah) + "\n" +
                TranslationRepository.ayah(activity, surah, ayah)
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
