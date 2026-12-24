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
        if (iconViews.size > 7) iconViews[7].setColorFilter(if (active) palette.gold else palette.text)
    }
    // SPEC (127): كان {} — أيقونة المشاركة كانت بتدوّر ومفيش أي شوزر بيطلع لأن المستمع
    // الافتراضي فاضي. الافتراضي بقى المشاركة النصية الحقيقية.
    var onShareImage: () -> Unit = { shareAyah() }
    private var showing = false

    /** عنصر واحد في البالونة: أيقونة ٢٤dp واسم ٩sp تحتها */
    class Item(val icon: Int, val label: Int)

    /** التقسيم النهائي (محمد): ٧ أيقونات صف واحد */
    private val items = listOf(
        Item(R.drawable.ic_b_tafsir, R.string.balloon_tafsir),
        Item(R.drawable.ic_b_translate, R.string.balloon_translation),
        Item(R.drawable.ic_b_words, R.string.balloon_words),
        Item(R.drawable.ic_b_asbab, R.string.balloon_asbab),
        Item(R.drawable.ic_b_copy, R.string.balloon_copy),
        Item(R.drawable.ds_share, R.string.balloon_share_image),
        Item(R.drawable.ds_play, R.string.balloon_listen),
        Item(R.drawable.ds_bookmark, R.string.balloon_mark),
        Item(R.drawable.ic_b_tafsir, R.string.balloon_irab),
        Item(R.drawable.ic_b_asbab, R.string.balloon_balagha)
    )
    private val iconViews = ArrayList<ImageView>()

    private val title = TextView(activity)
    private val body = LinearLayout(activity)
    private val hint = TextView(activity)
    private val balloonRow = LinearLayout(activity)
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
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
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
        balloonRow.setPadding(dp(10f), dp(8f), dp(10f), dp(6f))

        val flow = com.gprayer.app.ui.views.IconFlowLayout(activity).apply {
            gapX = dp(10f)
            gapY = dp(6f)
        }
        balloonRow.addView(flow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        items.forEachIndexed { index, item ->
            val cell = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(2f), dp(2f), dp(2f), dp(2f))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    // SPEC (125): لمسة الأيقونة لازم توصل للخلية نفسها، مايتفسّرش إنها
                    // لمسة برّه الكارت (اللي بتقفل البالونة). اللوج بيقول أي أيقونة اشتغلت.
                    android.util.Log.d("GpBalloon", "tap item $index")
                    onItem(index)
                }
            }
            val icon = ImageView(activity).apply {
                setImageResource(item.icon)
                setColorFilter(if (index == 0) palette.gold else palette.text)
                contentDescription = activity.getString(item.label)
                setPadding(dp(1f), dp(1f), dp(1f), dp(1f))
            }
            iconViews.add(icon)
            cell.addView(icon, LinearLayout.LayoutParams(dp(24f), dp(24f)).apply { gravity = Gravity.CENTER_HORIZONTAL })
            val label = TextView(activity).apply {
                text = activity.getString(item.label)
                textSize = 9f
                setTextColor(palette.muted)
                gravity = Gravity.CENTER
                maxLines = 1
                Fonts.body(this, activity)
            }
            cell.addView(label, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(3f); gravity = Gravity.CENTER_HORIZONTAL })
            flow.addView(cell, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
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
        // SPEC (126): صف من ٨ أيقونات — التجويد اتشال لحد ما مجموعة صور التلوين تتنزّل.
        // 0 تفسير · 1 ترجمة · 2 معاني · 3 سبب النزول · 4 نسخ · 5 مشاركة · 6 سماع · 7 علامة
        when (index) {
            0 -> openTab(0)
            1 -> openTab(1)
            2 -> openTab(2)
            3 -> openTab(3)
            4 -> if (!runCatching { copyAyah() }.isSuccess) toast(R.string.copy_failed)
            5 -> if (!runCatching { onShareImage() }.isSuccess) toast(R.string.share_failed)
            6 -> onListen(surah, ayah)
            7 -> if (!runCatching { onMark(surah, ayah) }.isSuccess) toast(R.string.mark_failed)
            8 -> showSource(com.gprayer.app.core.QuranSources.IRAB, R.string.balloon_irab)
            else -> showSource(com.gprayer.app.core.QuranSources.BALAGHA, R.string.balloon_balagha)
        }
    }

    /** SPEC (134): الإعراب والبلاغة من quranpedia — نص الآية كما هو، في نافذة بتمرير. */
    private fun showSource(kind: String, titleRes: Int) {
        val text = com.gprayer.app.core.QuranSources.text(activity, kind, surah, ayah)
        val body = TextView(activity).apply {
            this.text = if (text.isNullOrBlank()) activity.getString(R.string.source_missing) else text
            textSize = 14f
            setTextColor(palette.text)
            setPadding(dp(18f), dp(10f), dp(18f), dp(6f))
            setLineSpacing(dp(3f).toFloat(), 1.2f)
            textDirection = View.TEXT_DIRECTION_RTL
        }
        Fonts.body(body, activity)
        val scroll = android.widget.ScrollView(activity).apply { addView(body) }
        val credit = TextView(activity).apply {
            this.text = com.gprayer.app.core.QuranSources.CREDIT
            textSize = 10.5f
            setTextColor(palette.muted)
            setPadding(dp(18f), dp(4f), dp(18f), dp(10f))
            gravity = Gravity.CENTER
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            addView(scroll)
            addView(credit)
        }
        androidx.appcompat.app.AlertDialog.Builder(activity)
            .setTitle(activity.getString(titleRes) + " · " + surah + ":" + ayah)
            .setView(box)
            .setPositiveButton(R.string.close, null)
            .show()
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
