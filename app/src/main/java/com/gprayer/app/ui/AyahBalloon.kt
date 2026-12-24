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
    private var showing = false

    private val icons = intArrayOf(
        R.drawable.ic_m_menu_book,
        R.drawable.ic_m_translate,
        R.drawable.ic_m_format_size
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
        balloonRow.orientation = LinearLayout.HORIZONTAL
        balloonRow.gravity = Gravity.CENTER_VERTICAL
        balloonRow.background = goldEdge(inner = palette.card)
        balloonRow.setPadding(dp(12f), dp(9f), dp(12f), dp(9f))
        icons.forEachIndexed { index, res ->
            val icon = ImageView(activity).apply {
                setImageResource(res)
                setColorFilter(if (index == 0) palette.gold else palette.text)
                contentDescription = activity.getString(
                    when (index) {
                        0 -> R.string.sheet_tab_tafsir
                        1 -> R.string.sheet_tab_translation
                        else -> R.string.panel_words
                    }
                )
                setPadding(dp(2f), dp(2f), dp(2f), dp(2f))
                setOnClickListener { openTab(index) }
            }
            iconViews.add(icon)
            balloonRow.addView(icon, LinearLayout.LayoutParams(dp(20f), dp(20f)).apply {
                if (index > 0) marginStart = dp(16f)
            })
        }
        // العلامة والاستماع: أفعال مش تابات، فمش بيتلوّنوا
        listOf<Pair<Int, () -> Unit>>(
            R.drawable.ds_bookmark to { onMark(surah, ayah) },
            R.drawable.ds_play to { onListen(surah, ayah) }
        )
            .forEach { (res, action) ->
                val icon = ImageView(activity).apply {
                    setImageResource(res)
                    setColorFilter(palette.text)
                    contentDescription = activity.getString(
                        if (res == R.drawable.ds_bookmark) R.string.mushaf_marks else R.string.panel_listen
                    )
                    setPadding(dp(2f), dp(2f), dp(2f), dp(2f))
                    setOnClickListener { action() }
                }
                balloonRow.addView(icon, LinearLayout.LayoutParams(dp(20f), dp(20f)).apply {
                    marginStart = dp(16f)
                })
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
        openTab(tab)
        // بعد ما يتقاس، القارئ بيزحلق الصفحة لحد ما الآية تبان فوق الكارت
        container.post { onPlaced?.invoke() }
    }

    fun dismiss() {
        showing = false
        container.visibility = View.GONE
    }

    private fun openTab(index: Int) {
        tab = index.coerceIn(0, 2)
        iconViews.forEachIndexed { i, view ->
            view.setColorFilter(if (i == tab) palette.gold else palette.text)
        }
        title.text = activity.getString(
            when (tab) {
                0 -> R.string.balloon_title_tafsir
                1 -> R.string.balloon_title_translation
                else -> R.string.balloon_title_words
            },
            Digits.of(ayah.toString())
        )
        body.removeAllViews()
        when (tab) {
            2 -> paintWords()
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

    fun copyAyah() {
        val text = QuranDisplay.ayah(activity, surah, ayah)
        val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(QuranMeta.name(surah) + " " + ayah, text))
        Toast.makeText(activity, R.string.copy_text, Toast.LENGTH_SHORT).show()
    }

    fun shareAyah() {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(
                Intent.EXTRA_TEXT,
                QuranDisplay.ayah(activity, surah, ayah) + "\n" + TranslationRepository.ayah(activity, surah, ayah)
            )
        }
        activity.startActivity(Intent.createChooser(send, activity.getString(R.string.share_via)))
    }

    private fun dp(value: Float): Int =
        (value * activity.resources.displayMetrics.density).toInt()
}
