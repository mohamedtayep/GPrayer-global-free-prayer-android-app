package com.gprayer.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.QuranSources

/**
 * SPEC (135): نافذة الإعراب والبلاغة.
 *
 * واحدة للبالونة وللدرج: نفس النص ونفس الشكل ونفس سطر النسبة. سطر النسبة بيذكر
 * مصدر النافذة اللي اتفتحت بس — مش المصدرين مع بعض.
 */
object AyahSourceDialog {

    fun show(activity: Activity, palette: Palette, kind: String, surah: Int, ayah: Int) {
        val density = activity.resources.displayMetrics.density
        fun dp(value: Float) = (value * density).toInt()

        val text = QuranSources.text(activity, kind, surah, ayah)
        val body = TextView(activity).apply {
            this.text = if (text.isNullOrBlank()) activity.getString(R.string.source_missing) else text
            textSize = 14f
            setTextColor(palette.text)
            setPadding(dp(18f), dp(10f), dp(18f), dp(6f))
            setLineSpacing(dp(3f).toFloat(), 1.2f)
            textDirection = View.TEXT_DIRECTION_RTL
        }
        Fonts.body(body, activity)
        val scroll = ScrollView(activity).apply { addView(body) }

        val credit = TextView(activity).apply {
            this.text = QuranSources.credit(kind)
            textSize = 10.5f
            setTextColor(palette.muted)
            setPadding(dp(18f), dp(4f), dp(18f), dp(10f))
            gravity = Gravity.CENTER
            textDirection = View.TEXT_DIRECTION_RTL
        }
        Fonts.body(credit, activity)

        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            addView(scroll)
            addView(View(activity).apply { setBackgroundColor(palette.divider) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1))
            addView(credit)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(10f).toFloat()
                setColor(palette.card)
            }
            setPadding(dp(4f), dp(6f), dp(4f), dp(2f))
        }

        val title = activity.getString(
            if (kind == QuranSources.IRAB) R.string.balloon_irab else R.string.balloon_balagha
        )
        val dialog = AlertDialog.Builder(activity)
            .setTitle(title + " · " + Digits.of(surah.toString()) + ":" + Digits.of(ayah.toString()))
            .setView(box)
            .setPositiveButton(R.string.close, null)
            .create()
        // SPEC (136): من غير سقف للارتفاع، النافذة كانت بتطول أكتر من الشاشة فالنص بيتقص
        // في نص الجملة وسطر النسبة بيتشال. بنقيس النص وبنسقّف المساحة على نص الشاشة،
        // والباقي بيتزحلق جوه الكارت — وسطر النسبة بيفضل ظاهر تحته على طول.
        dialog.setOnShowListener {
            box.post {
                val inner = box.width - dp(36f)
                if (inner > 0) {
                    body.measure(
                        View.MeasureSpec.makeMeasureSpec(inner, View.MeasureSpec.AT_MOST),
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                    )
                    val cap = (activity.resources.displayMetrics.heightPixels * 0.5f).toInt()
                    val lp = scroll.layoutParams
                    lp.height = body.measuredHeight.coerceAtMost(cap)
                    scroll.layoutParams = lp
                }
            }
        }
        dialog.show()
    }
}
