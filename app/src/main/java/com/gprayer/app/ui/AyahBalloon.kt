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
        markActive = active
        iconByIndex[10]?.setColorFilter(if (active) palette.gold else palette.text)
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

    /** كل أيقونة بمفتاح فهرسها في [items] — البالونة بتبني أربعة بس، والباقي في «المزيد». */
    private val iconByIndex = HashMap<Int, ImageView>()
    private var markActive = false

    /**
     * الظاهر في البالونة: تجويد · تفسير · سماع · نسخ — بنفس ترتيب الدرج بالظبط (SPEC 2.0.5).
     * الباقي (ترجمة · معاني · سبب النزول · إعراب · بلاغة · مشاركة · علامة) تحت «المزيد».
     */
    private val primary = listOf(6, 0, 9, 7)
    private val secondary = listOf(1, 2, 3, 4, 5, 8, 10)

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
        balloonRow.orientation = LinearLayout.HORIZONTAL
        balloonRow.background = goldEdge(inner = palette.card)
        balloonRow.setPadding(dp(8f), dp(6f), dp(8f), dp(6f))

        // صف واحد بأربع أدوات أساسية + «المزيد» — بدل ١١ أيقونة على صفين
        val h = activity.resources.getDimensionPixelSize(R.dimen.balloon_cell_height)
        primary.forEach { index ->
            balloonRow.addView(cell(index, items[index]), LinearLayout.LayoutParams(0, h, 1f))
        }
        balloonRow.addView(moreCell(), LinearLayout.LayoutParams(0, h, 1f))
    }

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
        val iconSize = activity.resources.getDimensionPixelSize(R.dimen.balloon_icon)
        box.addView(icon, LinearLayout.LayoutParams(iconSize, iconSize).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })
        val label = TextView(activity).apply {
            text = activity.getString(R.string.balloon_more)
            textSize = activity.resources.getDimension(R.dimen.balloon_label) /
                activity.resources.displayMetrics.scaledDensity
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

    /**
     * الهيدر ثابت: «آية ٢٥٥ · البقرة». المحتوى أقسام مطوية — تفسير ومعاني ظاهرين،
     * والباقي (ترجمة · سبب النزول) بيتفتح بالدوس على «المزيد من الأقسام».
     */
    private fun openTab(index: Int) {
        tab = index.coerceIn(0, 3)
        title.text = activity.getString(
            R.string.balloon_header,
            Digits.of(ayah.toString()),
            QuranMeta.name(surah)
        )
        buildSections()
        expand(tab)
        hint.text = activity.getString(R.string.balloon_hint)
    }

    private val sectionBody = HashMap<Int, LinearLayout>()
    private val sectionChevron = HashMap<Int, ImageView>()

    private fun buildSections() {
        body.removeAllViews()
        sectionBody.clear()
        sectionChevron.clear()
        addSection(0)
        addSection(2)
        val more = TextView(activity).apply {
            text = activity.getString(R.string.balloon_more_sections)
            textSize = 12.5f
            setTextColor(palette.gold)
            setPadding(0, dp(8f), 0, dp(2f))
            isClickable = true
            Fonts.body(this, activity, true)
            setOnClickListener {
                visibility = View.GONE
                addSection(1)
                addSection(3)
            }
        }
        body.addView(more)
    }

    private fun labelFor(index: Int): Int = when (index) {
        0 -> R.string.balloon_tafsir
        1 -> R.string.balloon_translation
        2 -> R.string.balloon_words
        else -> R.string.balloon_asbab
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
            2 -> paintWords(host)
            1 -> paintText(host, TranslationRepository.ayah(activity, surah, ayah))
            3 -> paintText(host, TafsirPack.asbab(activity, surah, ayah).orEmpty())
            else -> paintText(host, TafsirPack.tafsir(activity, surah, ayah).orEmpty())
        }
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
