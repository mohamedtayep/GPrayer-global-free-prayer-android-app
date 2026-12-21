package com.gprayer.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.views.LampSwitchView
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * SPEC: one set of rules for every reader screen - one header with a close mark, a small section
 * title over every card, one icon weight on the left of every row, the same row height and the
 * same corners everywhere, values as clear choices, and the tajweed rules in their own colours.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SheetDesignTest {

    private lateinit var context: Context
    private lateinit var palette: Palette

    private fun dp(v: Float): Int = (v * context.resources.displayMetrics.density + 0.5f).toInt()

    /** The icon set: one weight, drawn the same way in every row. */
    private enum class Glyph { BOOK, PERSON, SPEED, REPEAT, DOWNLOAD, COLOUR, MARK, FONT, SIZE, MODE, SCROLL, LISTEN, TAFSIR, TRANSLATE, WORD, REASON, PLAN, TARGET, DAYS, OPEN }

    private inner class GlyphDrawable(private val glyph: Glyph, private val tint: Int) : android.graphics.drawable.Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tint
            style = Paint.Style.STROKE
            strokeWidth = dp(1.6f).toFloat()
            strokeCap = Paint.Cap.ROUND
        }
        override fun draw(canvas: Canvas) {
            val r = RectF(dp(3f).toFloat(), dp(3f).toFloat(), bounds.width() - dp(3f).toFloat(), bounds.height() - dp(3f).toFloat())
            when (glyph) {
                Glyph.PERSON -> {
                    canvas.drawCircle(r.centerX(), r.top + r.height() * 0.3f, r.width() * 0.2f, paint)
                    canvas.drawArc(RectF(r.left + r.width() * 0.15f, r.top + r.height() * 0.55f, r.right - r.width() * 0.15f, r.bottom + r.height() * 0.25f), 180f, 180f, false, paint)
                }
                Glyph.SPEED -> { canvas.drawLine(r.left, r.bottom, r.right, r.bottom, paint); canvas.drawLine(r.centerX(), r.bottom, r.right - r.width() * 0.2f, r.top + r.height() * 0.2f, paint) }
                Glyph.REPEAT -> { canvas.drawArc(r, 40f, 280f, false, paint); canvas.drawCircle(r.right - r.width() * 0.1f, r.centerY(), dp(1.8f).toFloat(), Paint(paint).apply { style = Paint.Style.FILL }) }
                Glyph.DOWNLOAD -> { canvas.drawLine(r.centerX(), r.top, r.centerX(), r.bottom - r.height() * 0.25f, paint); canvas.drawLine(r.centerX(), r.bottom - r.height() * 0.25f, r.centerX() - r.width() * 0.2f, r.bottom - r.height() * 0.45f, paint); canvas.drawLine(r.centerX(), r.bottom - r.height() * 0.25f, r.centerX() + r.width() * 0.2f, r.bottom - r.height() * 0.45f, paint); canvas.drawLine(r.left, r.bottom, r.right, r.bottom, paint) }
                Glyph.COLOUR -> { canvas.drawCircle(r.centerX(), r.centerY(), r.width() * 0.32f, Paint(paint).apply { style = Paint.Style.FILL }) }
                Glyph.MARK -> { canvas.drawLine(r.left + r.width() * 0.25f, r.top, r.left + r.width() * 0.25f, r.bottom, paint); canvas.drawLine(r.left + r.width() * 0.25f, r.top, r.right - r.width() * 0.2f, r.top, paint); canvas.drawLine(r.right - r.width() * 0.2f, r.top, r.right - r.width() * 0.2f, r.centerY(), paint); canvas.drawLine(r.left + r.width() * 0.25f, r.centerY(), r.right - r.width() * 0.2f, r.centerY(), paint) }
                Glyph.FONT, Glyph.SIZE -> { canvas.drawLine(r.left, r.top, r.left, r.bottom, paint); canvas.drawLine(r.left, r.top, r.right - r.width() * 0.15f, r.top, paint); canvas.drawLine(r.left, r.centerY(), r.right - r.width() * 0.3f, r.centerY(), paint) }
                Glyph.MODE -> { canvas.drawCircle(r.centerX(), r.centerY(), r.width() * 0.34f, paint); canvas.drawCircle(r.centerX() + r.width() * 0.12f, r.centerY() - r.height() * 0.12f, r.width() * 0.26f, Paint(paint).apply { style = Paint.Style.FILL; color = palette.card }) }
                Glyph.SCROLL -> { canvas.drawLine(r.centerX(), r.top, r.centerX(), r.bottom, paint); canvas.drawLine(r.centerX(), r.bottom, r.centerX() - r.width() * 0.2f, r.bottom - r.height() * 0.2f, paint); canvas.drawLine(r.centerX(), r.bottom, r.centerX() + r.width() * 0.2f, r.bottom - r.height() * 0.2f, paint) }
                Glyph.LISTEN -> { canvas.drawArc(RectF(r.left, r.top, r.left + r.width() * 0.6f, r.bottom), 90f, 180f, false, paint); canvas.drawArc(RectF(r.right - r.width() * 0.6f, r.top, r.right, r.bottom), 270f, 180f, false, paint) }
                Glyph.TAFSIR, Glyph.BOOK -> { canvas.drawRect(RectF(r.left, r.top, r.centerX(), r.bottom), paint); canvas.drawRect(RectF(r.centerX(), r.top, r.right, r.bottom), paint); canvas.drawLine(r.centerX(), r.top, r.centerX(), r.bottom, paint) }
                Glyph.TRANSLATE -> { canvas.drawCircle(r.centerX(), r.centerY(), r.width() * 0.34f, paint); canvas.drawLine(r.left + r.width() * 0.1f, r.centerY(), r.right - r.width() * 0.1f, r.centerY(), paint) }
                Glyph.WORD -> { canvas.drawLine(r.left + r.width() * 0.1f, r.top + r.height() * 0.25f, r.right - r.width() * 0.1f, r.top + r.height() * 0.25f, paint); canvas.drawLine(r.left + r.width() * 0.25f, r.top + r.height() * 0.55f, r.right - r.width() * 0.25f, r.top + r.height() * 0.55f, paint); canvas.drawLine(r.left + r.width() * 0.35f, r.top + r.height() * 0.85f, r.right - r.width() * 0.35f, r.top + r.height() * 0.85f, paint) }
                Glyph.REASON -> { canvas.drawCircle(r.centerX(), r.centerY(), r.width() * 0.34f, paint); canvas.drawLine(r.centerX(), r.top + r.height() * 0.35f, r.centerX(), r.centerY() + r.height() * 0.1f, paint) }
                Glyph.PLAN -> { for (i in 0..2) { val y = r.top + r.height() * (0.2f + i * 0.3f); canvas.drawCircle(r.left + r.width() * 0.15f, y, dp(1.6f).toFloat(), Paint(paint).apply { style = Paint.Style.FILL }); canvas.drawLine(r.left + r.width() * 0.35f, y, r.right - r.width() * 0.1f, y, paint) } }
                Glyph.TARGET -> { canvas.drawCircle(r.centerX(), r.centerY(), r.width() * 0.34f, paint); canvas.drawCircle(r.centerX(), r.centerY(), r.width() * 0.16f, paint) }
                Glyph.DAYS -> { canvas.drawRect(RectF(r.left, r.top + r.height() * 0.2f, r.right, r.bottom), paint); canvas.drawLine(r.left, r.top + r.height() * 0.42f, r.right, r.top + r.height() * 0.42f, paint) }
                Glyph.OPEN -> { canvas.drawLine(r.left + r.width() * 0.2f, r.centerY(), r.right - r.width() * 0.2f, r.centerY(), paint); canvas.drawLine(r.right - r.width() * 0.35f, r.centerY() - r.height() * 0.15f, r.right - r.width() * 0.2f, r.centerY(), paint); canvas.drawLine(r.right - r.width() * 0.35f, r.centerY() + r.height() * 0.15f, r.right - r.width() * 0.2f, r.centerY(), paint) }
            }
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {}
        override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
    }

    private fun icon(glyph: Glyph, tint: Int = palette.gold): View = View(context).apply {
        background = GlyphDrawable(glyph, tint)
        layoutParams = LinearLayout.LayoutParams(dp(22f), dp(22f)).apply { marginEnd = dp(12f) }
    }

    private fun header(title: String, subtitle: String): View = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(4f), dp(6f), dp(4f), dp(14f))
        val top = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(TextView(context).apply {
            text = "×"
            textSize = 22f
            setTextColor(palette.muted)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(40f), dp(40f))
        })
        top.addView(TextView(context).apply {
            text = title
            textSize = 20f
            setTextColor(palette.text)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        top.addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(dp(40f), dp(40f)) })
        addView(top)
        addView(TextView(context).apply {
            text = subtitle
            textSize = 12f
            setTextColor(palette.muted)
            gravity = Gravity.CENTER
            setPadding(0, dp(2f), 0, 0)
        })
    }

    private fun sectionTitle(text: String): View = TextView(context).apply {
        this.text = text
        textSize = 12f
        setTextColor(palette.muted)
        setPadding(dp(8f), dp(6f), dp(8f), dp(6f))
    }

    private fun card(rows: List<View>): View = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            cornerRadius = dp(26f).toFloat()
            setColor(palette.card)
            setStroke(dp(1f), palette.stroke)
        }
        setPadding(dp(14f), dp(4f), dp(14f), dp(4f))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(10f) }
        rows.forEachIndexed { index, row ->
            if (index > 0) addView(View(context).apply {
                setBackgroundColor(palette.stroke)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)
            })
            addView(row)
        }
    }

    private fun row(glyph: Glyph, label: String, sub: String = "", trailing: View? = null): View {
        val line = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(60f)
        }
        line.addView(icon(glyph))
        val texts = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(TextView(context).apply { text = label; textSize = 15f; setTextColor(palette.text) })
        if (sub.isNotEmpty()) texts.addView(TextView(context).apply {
            text = sub; textSize = 11.5f; setTextColor(palette.muted); setPadding(0, dp(2f), 0, 0)
        })
        line.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (trailing != null) line.addView(trailing)
        return line
    }

    private fun lamp(on: Boolean, tint: Int = palette.gold): View = LampSwitchView(context).apply {
        isChecked = on
        onColor = tint
        offColor = palette.muted
        ringColor = palette.stroke
    }

    private fun pill(text: String, selected: Boolean, tint: Int = palette.gold): View = TextView(context).apply {
        this.text = text
        textSize = 13f
        setTextColor(if (selected) tint else palette.muted)
        gravity = Gravity.CENTER
        background = GradientDrawable().apply {
            cornerRadius = dp(16f).toFloat()
            setColor(if (selected) (tint and 0x00FFFFFF) or (0x22 shl 24) else Color.TRANSPARENT)
            setStroke(dp(1f), if (selected) tint else palette.stroke)
        }
        setPadding(dp(12f), dp(7f), dp(12f), dp(7f))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginStart = dp(5f) }
    }

    private fun choices(vararg labels: String, selected: Int = 0, tint: Int = palette.gold): View {
        val line = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        labels.forEachIndexed { index, label -> line.addView(pill(label, index == selected, tint)) }
        return line
    }

    private fun screen(title: String, subtitle: String, body: (LinearLayout) -> Unit): View {
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.bg)
            setPadding(dp(16f), dp(10f), dp(16f), dp(20f))
        }
        column.addView(header(title, subtitle))
        body(column)
        val scroll = ScrollView(context).apply { setBackgroundColor(palette.bg) }
        scroll.addView(column)
        return scroll
    }

    private fun render(view: View, w: Int, h: Int): android.graphics.Bitmap {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, w, h)
        val bitmap = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(palette.bg)
        view.draw(canvas)
        return bitmap
    }

    @Test
    fun theScreensSideBySide() {
        context = ApplicationProvider.getApplicationContext()
        Prefs.init(context)
        palette = Palette.of(context)

        val screens = ArrayList<android.graphics.Bitmap>()

        screens.add(render(screen("الاستماع", "القارئ والسرعة والتكرار والتنزيل") { column ->
            column.addView(sectionTitle("التلاوة"))
            column.addView(card(listOf(
                row(Glyph.PERSON, "القارئ", "مشاري العفاسي", pill("تغيير", true)),
                row(Glyph.BOOK, "السورة", "الفاتحة · الآية ١"),
                row(Glyph.DOWNLOAD, "التنزيل", "منزّلة · ٤٫٢ ميجابايت", pill("حذف", false))
            )))
            column.addView(sectionTitle("الصوت"))
            column.addView(card(listOf(
                row(Glyph.SPEED, "السرعة", "", choices("١×", "١٫٢٥×", "١٫٥×", "١٫٧٥×")),
                row(Glyph.REPEAT, "التكرار", "", choices("آية", "السورة", "مقطع")),
                row(Glyph.SCROLL, "تشغيل متصل", "بدون توقف بين الآيات", lamp(true))
            )))
        }, 1080, 1900))

        screens.add(render(screen("التجويد", "كل قاعدة بلونها") { column ->
            column.addView(sectionTitle("القواعد"))
            column.addView(card(listOf(
                row(Glyph.COLOUR, "المد", "أحمر", lamp(true, 0xFFD94A4A.toInt())),
                row(Glyph.COLOUR, "الغنة", "أخضر", lamp(true, 0xFF4CAF6E.toInt())),
                row(Glyph.COLOUR, "القلقلة", "أزرق", lamp(true, 0xFF4A90D9.toInt())),
                row(Glyph.COLOUR, "الإخفاء", "بنفسجي", lamp(false, 0xFF9B6BD6.toInt())),
                row(Glyph.COLOUR, "الإدغام", "برتقالي", lamp(true, 0xFFE08A3C.toInt())),
                row(Glyph.COLOUR, "الإقلاب", "وردي", lamp(false, 0xFFE0609B.toInt()))
            )))
        }, 1080, 1900))

        screens.add(render(screen("العلامات", "علاماتك أنت") { column ->
            column.addView(sectionTitle("محفوظة"))
            column.addView(card(listOf(
                row(Glyph.MARK, "الفاتحة · ١", "آخر قراءة أمس"),
                row(Glyph.MARK, "البقرة · ٢٥٥", "آية الكرسي"),
                row(Glyph.MARK, "الكهف · ١٠", "ورد الجمعة")
            )))
        }, 1080, 1900))

        screens.add(render(screen("إعدادات القراءة", "الخط والحجم والوضع") { column ->
            column.addView(sectionTitle("الصفحة"))
            column.addView(card(listOf(
                row(Glyph.FONT, "الخط", "أميري قرآن", pill("تغيير", true)),
                row(Glyph.SIZE, "الحجم", "", choices("صغير", "متوسط", "كبير", selected = 1)),
                row(Glyph.MODE, "الوضع", "", choices("نهاري", "ليلي", selected = 1)),
                row(Glyph.SCROLL, "التمرير التلقائي", "السرعة ٤ من ١٠", lamp(false))
            )))
        }, 1080, 1900))

        screens.add(render(screen("التفسير والترجمة", "اختيار المصدر") { column ->
            column.addView(sectionTitle("المصادر"))
            column.addView(card(listOf(
                row(Glyph.TAFSIR, "المصدر", "الميسّر", pill("تغيير", true)),
                row(Glyph.TRANSLATE, "الترجمة", "الإنجليزية", pill("تغيير", true)),
                row(Glyph.WORD, "معاني الكلمات", "تظهر عند الضغط على الكلمة", lamp(true)),
                row(Glyph.REASON, "سبب النزول", "عند وجوده", lamp(true))
            )))
        }, 1080, 1900))

        screens.add(render(screen("السماع", "التلاوة كما تُسمع") { column ->
            column.addView(sectionTitle("الآن"))
            column.addView(card(listOf(
                row(Glyph.LISTEN, "السورة", "الفاتحة · الآية ٣"),
                row(Glyph.SPEED, "الحالة", "تُتلى الآن · ١×", pill("إيقاف", true))
            )))
            column.addView(sectionTitle("تشخيص"))
            column.addView(card(listOf(
                row(Glyph.REASON, "الملف والتوقيت", "متوقّتة (٧) · الملف ٥٢ث · آخر توقيت ٥١ث"),
                row(Glyph.TARGET, "الموضع", "١٨ث · الآية ٣")
            )))
        }, 1080, 1900))

        screens.add(render(screen("الحفظ", "خطتك واختبارك") { column ->
            column.addView(sectionTitle("الخطة"))
            column.addView(card(listOf(
                row(Glyph.PLAN, "آيات في الخطة", "٥ آيات"),
                row(Glyph.TARGET, "مستحق اليوم", "٢ آية"),
                row(Glyph.OPEN, "نسبة الإتقان", "٨٥٪")
            )))
            column.addView(sectionTitle("اختبار"))
            column.addView(card(listOf(
                row(Glyph.BOOK, "افتح شاشة الحفظ", "", pill("افتح", true)),
                row(Glyph.TARGET, "اختبار ذاتي", "من آخر ما حفظت", pill("ابدأ", true))
            )))
        }, 1080, 1900))

        screens.add(render(screen("الختمة", "وردك اليوم") { column ->
            column.addView(sectionTitle("التقدم"))
            column.addView(card(listOf(
                row(Glyph.BOOK, "المنجز", "٢٠٨ آية من ٦٢٣٦"),
                row(Glyph.TARGET, "وردك اليوم", "٨ آيات"),
                row(Glyph.DAYS, "باقي الأيام", "٣٠ يومًا")
            )))
            column.addView(sectionTitle("الورد"))
            column.addView(card(listOf(
                row(Glyph.OPEN, "افتح الختمة", "", pill("افتح", true))
            )))
        }, 1080, 1900))

        // one frame, the same size for every screen, so the consistency is what the eye judges
        val w = 300
        val h = (1900 * w) / 1080
        val gap = dp(10f)
        val sheet = android.graphics.Bitmap.createBitmap(
            screens.size * (w + gap) + gap, h + gap * 2, android.graphics.Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(sheet)
        canvas.drawColor(0xFF101010.toInt())
        screens.forEachIndexed { index, bitmap ->
            val scaled = android.graphics.Bitmap.createScaledBitmap(bitmap, w, h, true)
            canvas.drawBitmap(scaled, (gap + index * (w + gap)).toFloat(), gap.toFloat(), null)
            scaled.recycle()
            bitmap.recycle()
        }
        java.io.FileOutputStream("/tmp/design-screens.png").use {
            sheet.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        sheet.recycle()
    }
}
