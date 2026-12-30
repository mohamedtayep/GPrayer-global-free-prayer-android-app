package com.gprayer.app.ui

import android.app.Activity
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette

/**
 * قائمة أدوات القارئ — **مكوّن واحد** بيستخدمه وضع النص ووضع الصور.
 *
 * قبل كده كل وضع كان عنده نسخة: وضع الصور درج صفوف، ووضع النص بانل شبكة خلايا. نفس السبع
 * أدوات بنفس الوظائف، بشكلين وكودين — فأي تعديل كان بيتم مرتين وواحد منهم ينسى.
 *
 * الشكل المعتمد (قرار محمد): صفوف في الوضعين — أيقونة في دايرة · الاسم · القيمة الحالية ·
 * سهم. و«تنزيل المصحف كامل» بقى صف موجود في الوضعين.
 *
 * كل تعديل مستقبلي في الشكل أو في قائمة الأدوات يتم هنا مرة واحدة.
 */
internal object ReaderMenu {

    /** أداة واحدة في القائمة: الشكل اللي المستخدم شايفه واللي بيحصل لما يدوس. */
    data class Item(
        val label: String,
        val value: String = "",
        val iconRes: Int = 0,
        val chevron: Boolean = false,
        val chevronGlyph: String? = null,
        val divider: Boolean = true,
        val onTap: (() -> Unit)? = null
    )

    private fun dp(activity: Activity, value: Float): Int =
        (value * activity.resources.displayMetrics.density + 0.5f).toInt()

    /** صف واحد بالشكل المعتمد. */
    fun row(activity: Activity, palette: Palette, item: Item): View {
        val wrap = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(activity, 15f), dp(activity, 16f), dp(activity, 15f), dp(activity, 16f))
            isClickable = true
            item.onTap?.let { action -> setOnClickListener { action() } }
        }
        if (item.iconRes != 0) {
            val badge = FrameLayout(activity).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor((palette.gold and 0x00FFFFFF) or 0x1F000000)
                }
            }
            badge.addView(ImageView(activity).apply {
                setImageResource(item.iconRes)
                setColorFilter(if (item.onTap == null) palette.muted else palette.gold)
            }, FrameLayout.LayoutParams(dp(activity, 12f), dp(activity, 12f), Gravity.CENTER))
            row.addView(badge, LinearLayout.LayoutParams(
                dp(activity, 20f), dp(activity, 20f)
            ).apply { marginEnd = dp(activity, 10f) })
        }
        row.addView(TextView(activity).apply {
            text = item.label
            textSize = 15f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(palette.text)
            Fonts.body(this, activity)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (item.value.isNotEmpty()) {
            row.addView(TextView(activity).apply {
                text = item.value
                textSize = 12.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(palette.muted)
                Fonts.body(this, activity)
            })
        }
        if (item.chevronGlyph != null) {
            row.addView(TextView(activity).apply {
                text = item.chevronGlyph
                textSize = 12f
                setTextColor(palette.muted)
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(activity, 6f) })
        } else if (item.chevron) {
            row.addView(ImageView(activity).apply {
                setImageResource(R.drawable.ic_chevron_left)
                setColorFilter(palette.muted)
            }, LinearLayout.LayoutParams(
                dp(activity, 12f), dp(activity, 12f)
            ).apply { marginStart = dp(activity, 6f) })
        }
        wrap.addView(row, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 52f)
        ))
        if (item.divider) {
            wrap.addView(View(activity).apply { setBackgroundColor(palette.stroke) },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(activity, 1f))
                ).apply {
                    marginStart = dp(activity, 15f)
                    marginEnd = dp(activity, 15f)
                })
        }
        return wrap
    }

    /** كل الأدوات مرة واحدة في كارت واحد — نفس الترتيب في الوضعين. */
    fun rows(activity: Activity, palette: Palette, items: List<Item>): LinearLayout {
        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(activity, 14f).toFloat()
                setColor(palette.card)
            }
        }
        items.forEach { column.addView(row(activity, palette, it)) }
        return column
    }
}
