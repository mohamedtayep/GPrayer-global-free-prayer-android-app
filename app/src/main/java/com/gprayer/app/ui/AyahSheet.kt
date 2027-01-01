package com.gprayer.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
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
 * شيت الآية: a small sheet from the foot of the page, on tabs.
 *
 * SPEC (محمد): «شاشة صغيرة تطلع من تحت على شكل تابات — ترجمة · تفسير · معاني الكلمات · سبب النزول
 * (+ نسخ · مشاركة). الصفحة تفضل ظاهرة وراها زي ما هي.» The page stays behind it; the sheet is
 * dragged down to close.
 */
class AyahSheet(
    private val context: Context,
    private val palette: Palette,
    private val surah: Int,
    private val ayah: Int,
    startTab: Int = 0
) {

    private val dialog = android.app.Dialog(context)
    private lateinit var body: LinearLayout
    // الترجمة اتشالت: تبقى تسبيحة/تفسير/معاني/أسباب النزول.
    // startTab الجاي من البالون كان بيفرق بواحد (١=تفسير، ٢=معاني، ٣=أسباب) فبننزّل الفهرس.
    private var tab = (if (startTab > 0) startTab - 1 else 0).coerceIn(0, 2)

    private val tabs = intArrayOf(
        R.string.sheet_tab_tafsir,
        R.string.sheet_tab_words,
        R.string.sheet_tab_asbab
    )

    fun show() {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.card)
            setPadding(0, dp(10f), 0, dp(12f))
        }
        val handle = View(context).apply { setBackgroundColor(palette.stroke) }
        root.addView(handle, LinearLayout.LayoutParams(dp(44f), dp(4f)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })
        val head = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(android.widget.ImageButton(context).apply {
            setImageResource(R.drawable.ic_close)
            setColorFilter(palette.muted)
            background = null
            setOnClickListener { dialog.dismiss() }
        }, LinearLayout.LayoutParams(dp(40f), dp(40f)))
        root.addView(head)
        root.addView(TextView(context).apply {
            text = context.getString(
                R.string.mushaf_surah_ayah,
                QuranMeta.name(surah),
                Digits.of(ayah.toString())
            )
            textSize = 14f
            setTextColor(palette.muted)
            gravity = Gravity.CENTER
            setPadding(0, dp(8f), 0, dp(8f))
            Fonts.body(this, context)
        })

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(8f), 0, dp(8f), dp(6f))
        }
        root.addView(row)
        tabViews = tabs.mapIndexed { index, res ->
            TextView(context).apply {
                text = context.getString(res)
                textSize = 12.5f
                gravity = Gravity.CENTER
                setPadding(0, dp(10f), 0, dp(10f))
                isClickable = true
                setOnClickListener { tab = index; paint() }
                Fonts.body(this, context)
            }.also { row.addView(it, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)) }
        }

        // قرار محمد (٣٠ ديسمبر): قسم «معاني الكلمات» بيتخفي لما الآية مالهاش معاني
        // (٤٢٩ آية في المصدر مالهاش معاني) — مفيش قسم فاضي ولا رسالة فراغ.
        val hasWords = WordMeanings.hasAyah(context, surah, ayah)
        if (!hasWords) {
            tabViews[1].visibility = View.GONE
            (tabViews[1].layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                lp.weight = 0f
                lp.width = 0
                tabViews[1].layoutParams = lp
            }
            if (tab == 1) tab = 0
        }

        body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(context).apply { addView(body) }
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(300f)))

        val actions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(10f), dp(6f), dp(10f), 0)
        }
        actions.addView(action(R.string.copy_text) {
            android.util.Log.d("GpShare", "AyahSheet: copy tapped")
            copy()
        })
        actions.addView(action(R.string.share_via) {
            android.util.Log.d("GpShare", "AyahSheet: share tapped")
            share()
        })
        root.addView(actions)

        root.addView(TextView(context).apply {
            text = TafsirPack.CREDIT
            textSize = 10.5f
            setTextColor(palette.muted)
            gravity = Gravity.CENTER
            setPadding(dp(14f), dp(8f), dp(14f), 0)
        })

        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.BOTTOM)
            attributes = attributes.apply { windowAnimations = android.R.style.Animation_Dialog }
        }
        paint()
        dialog.show()
    }

    private var tabViews: List<TextView> = emptyList()

    private fun paint() {
        tabViews.forEachIndexed { index, view ->
            val on = index == tab
            view.setTextColor(if (on) palette.gold else palette.muted)
            view.background = if (on) androidx.core.content.ContextCompat.getDrawable(
                context, R.drawable.chip_bg
            ) else null
        }
        body.removeAllViews()
        if (tab == 1) {
            paintWords()
            return
        }
        val text = when (tab) {
            0 -> TafsirPack.tafsir(context, surah, ayah).orEmpty()
            else -> TafsirPack.asbab(context, surah, ayah).orEmpty()
        }
        val line = TextView(context).apply {
            this.text = text.ifEmpty { context.getString(R.string.sheet_empty) }
            textSize = if (tab == 2) 20f else 15f
            setTextColor(palette.text)
            setLineSpacing(dp(6f).toFloat(), 1f)
            setPadding(dp(16f), dp(10f), dp(16f), dp(10f))
            textDirection = View.TEXT_DIRECTION_RTL
            if (tab == 2) typeface = Fonts.mushaf(context) else Fonts.body(this, context)
        }
        body.addView(line)
    }

    /**
     * معاني الكلمات من الكتب: كل كتاب بعنوانه ومؤلفه، ثم النص، ثم تنبيه الملف نفسه.
     * SPEC (محمد): «معاني الكلمات مش مربوطة بالمصدر ومش ظاهرة — اربطها بمصدر فعلي».
     */
    private fun paintWords() {
        val entries = WordMeanings.forAyah(context, surah, ayah)
        if (entries.isEmpty()) {
            body.addView(TextView(context).apply {
                text = context.getString(R.string.sheet_empty)
                textSize = 15f
                setTextColor(palette.muted)
                setPadding(dp(16f), dp(14f), dp(16f), dp(10f))
                Fonts.body(this, context)
            })
            return
        }
        entries.forEach { entry ->
            val head = TextView(context).apply {
                text = entry.bookTitle + if (entry.author.isNotBlank()) " · " + entry.author else ""
                textSize = 13.5f
                setTextColor(palette.gold)
                setPadding(dp(16f), dp(12f), dp(16f), dp(4f))
                Fonts.body(this, context, true)
            }
            val text = TextView(context).apply {
                this.text = entry.text
                textSize = 15f
                setTextColor(palette.text)
                setLineSpacing(dp(6f).toFloat(), 1f)
                setPadding(dp(16f), dp(2f), dp(16f), dp(6f))
                textDirection = View.TEXT_DIRECTION_RTL
                Fonts.body(this, context)
            }
            body.addView(head)
            body.addView(text)
        }
        val notice = WordMeanings.notice(context)
        if (notice.isNotBlank()) {
            body.addView(TextView(context).apply {
                text = notice
                textSize = 11.5f
                setTextColor(palette.muted)
                setPadding(dp(16f), dp(8f), dp(16f), dp(6f))
                Fonts.body(this, context)
            })
        }
        val credit = WordMeanings.credit(context)
        if (credit.isNotBlank()) {
            body.addView(TextView(context).apply {
                text = credit
                textSize = 10.5f
                setTextColor(palette.muted)
                setPadding(dp(16f), dp(2f), dp(16f), dp(6f))
                Fonts.body(this, context)
            })
        }
    }

    private fun action(labelRes: Int, onClick: () -> Unit): View = TextView(context).apply {
        text = context.getString(labelRes)
        textSize = 13f
        gravity = Gravity.CENTER
        setTextColor(palette.gold)
        isClickable = true
        setOnClickListener { onClick() }
        Fonts.body(this, context)
    }.also { it.layoutParams = LinearLayout.LayoutParams(0, dp(44f), 1f) }

    private fun copy() {
        val text = QuranDisplay.ayah(context, surah, ayah)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(
            ClipData.newPlainText(QuranMeta.name(surah) + " " + ayah, text)
        )
        Toast.makeText(context, R.string.copy_text, Toast.LENGTH_SHORT).show()
    }

    private fun share() {
        try {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(
                    Intent.EXTRA_TEXT,
                    QuranDisplay.ayah(context, surah, ayah) + "\n" +
                        TranslationRepository.ayah(context, surah, ayah)
                )
            }
            android.util.Log.d("GpShare", "AyahSheet.share: launching chooser")
            val chooser = Intent.createChooser(send, context.getString(R.string.share_via))
            // الشيت ممكن يتعرض من سياق مش Activity — من غير العلامة دي startActivity بيفشل بصمت
            if (context !is android.app.Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
            android.util.Log.d("GpShare", "AyahSheet.share: chooser started")
        } catch (t: Throwable) {
            android.util.Log.e("GpShare", "AyahSheet.share failed", t)
            Toast.makeText(context, R.string.share_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun dp(value: Float): Int = (value * context.resources.displayMetrics.density).toInt()
}
