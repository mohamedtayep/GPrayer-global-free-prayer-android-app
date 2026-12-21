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

    /** One approved set: Material Symbols outlined, weight 400, 22dp. */
    private val symbols: android.graphics.Typeface by lazy {
        android.graphics.Typeface.createFromAsset(context.assets, "fonts/MaterialSymbolsIcons.ttf")
    }

    private val codepoints = mapOf(
        "headphones" to 0xF01F, "menu_book" to 0xEA19, "download" to 0xF090, "speed" to 0xE9E4,
        "repeat" to 0xE040, "autorenew" to 0xE863, "tune" to 0xE429, "bookmark" to 0xE8E7,
        "font_download" to 0xE167, "format_size" to 0xE245, "dark_mode" to 0xE51C,
        "swap_vert" to 0xE8D5, "translate" to 0xE8E2, "abc" to 0xEB94, "info" to 0xE88E,
        "school" to 0xE80C, "calendar_month" to 0xEBCC, "close" to 0xE5CD,
        "check_circle" to 0xF0BE, "psychology" to 0xEA4A, "palette" to 0xE40A, "play_circle" to 0xE1C4
    )

    private fun icon(name: String, tint: Int = palette.gold): View = TextView(context).apply {
        text = String(Character.toChars(codepoints[name] ?: 0xE88E))
        typeface = symbols
        textSize = 22f
        setTextColor(tint)
        gravity = Gravity.CENTER
        layoutParams = LinearLayout.LayoutParams(dp(24f), dp(24f)).apply { marginEnd = dp(12f) }
    }

    private fun header(title: String, subtitle: String): View = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(4f), dp(6f), dp(4f), dp(14f))
        val top = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(TextView(context).apply {
            text = String(Character.toChars(0xE5CD))
            typeface = symbols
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

    private fun row(glyph: String, label: String, sub: String = "", trailing: View? = null): View {
        val line = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(60f)
        }
        line.addView(icon(glyph, if (glyph == "palette") tintFor(label) else palette.gold))
        val texts = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(TextView(context).apply { text = label; textSize = 15f; setTextColor(palette.text) })
        if (sub.isNotEmpty()) texts.addView(TextView(context).apply {
            text = sub; textSize = 11.5f; setTextColor(palette.muted); setPadding(0, dp(2f), 0, 0)
        })
        line.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (trailing != null) line.addView(trailing)
        return line
    }

    /** The tajweed rules keep their own colour on the icon as well as the switch. */
    private fun tintFor(rule: String): Int = when (rule) {
        "المد" -> 0xFFD94A4A.toInt()
        "الغنة" -> 0xFF4CAF6E.toInt()
        "القلقلة" -> 0xFF4A90D9.toInt()
        "الإخفاء" -> 0xFF9B6BD6.toInt()
        "الإدغام" -> 0xFFE08A3C.toInt()
        else -> 0xFFE0609B.toInt()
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
                row("headphones", "القارئ", "مشاري العفاسي", pill("تغيير", true)),
                row("menu_book", "السورة", "الفاتحة · الآية ١"),
                row("download", "التنزيل", "منزّلة · ٤٫٢ ميجابايت", pill("حذف", false))
            )))
            column.addView(sectionTitle("الصوت"))
            column.addView(card(listOf(
                row("speed", "السرعة", "", choices("١×", "١٫٢٥×", "١٫٥×", "١٫٧٥×")),
                row("repeat", "التكرار", "", choices("آية", "السورة", "مقطع")),
                row("autorenew", "تشغيل متصل", "بدون توقف بين الآيات", lamp(true))
            )))
        }, 1080, 1900))

        screens.add(render(screen("التجويد", "كل قاعدة بلونها") { column ->
            column.addView(sectionTitle("القواعد"))
            column.addView(card(listOf(
                row("palette", "المد", "أحمر", lamp(true, 0xFFD94A4A.toInt())),
                row("palette", "الغنة", "أخضر", lamp(true, 0xFF4CAF6E.toInt())),
                row("palette", "القلقلة", "أزرق", lamp(true, 0xFF4A90D9.toInt())),
                row("palette", "الإخفاء", "بنفسجي", lamp(false, 0xFF9B6BD6.toInt())),
                row("palette", "الإدغام", "برتقالي", lamp(true, 0xFFE08A3C.toInt())),
                row("palette", "الإقلاب", "وردي", lamp(false, 0xFFE0609B.toInt()))
            )))
        }, 1080, 1900))

        screens.add(render(screen("العلامات", "علاماتك أنت") { column ->
            column.addView(sectionTitle("محفوظة"))
            column.addView(card(listOf(
                row("bookmark", "الفاتحة · ١", "آخر قراءة أمس"),
                row("bookmark", "البقرة · ٢٥٥", "آية الكرسي"),
                row("bookmark", "الكهف · ١٠", "ورد الجمعة")
            )))
        }, 1080, 1900))

        screens.add(render(screen("إعدادات القراءة", "الخط والحجم والوضع") { column ->
            column.addView(sectionTitle("الصفحة"))
            column.addView(card(listOf(
                row("font_download", "الخط", "أميري قرآن", pill("تغيير", true)),
                row("format_size", "الحجم", "", choices("صغير", "متوسط", "كبير", selected = 1)),
                row("dark_mode", "الوضع", "", choices("نهاري", "ليلي", selected = 1)),
                row("swap_vert", "التمرير التلقائي", "السرعة ٤ من ١٠", lamp(false))
            )))
        }, 1080, 1900))

        screens.add(render(screen("التفسير والترجمة", "اختيار المصدر") { column ->
            column.addView(sectionTitle("المصادر"))
            column.addView(card(listOf(
                row("menu_book", "المصدر", "الميسّر", pill("تغيير", true)),
                row("translate", "الترجمة", "الإنجليزية", pill("تغيير", true)),
                row("abc", "معاني الكلمات", "تظهر عند الضغط على الكلمة", lamp(true)),
                row("info", "سبب النزول", "عند وجوده", lamp(true))
            )))
        }, 1080, 1900))

        screens.add(render(screen("السماع", "التلاوة كما تُسمع") { column ->
            column.addView(sectionTitle("الآن"))
            column.addView(card(listOf(
                row("headphones", "السورة", "الفاتحة · الآية ٣"),
                row("speed", "الحالة", "تُتلى الآن · ١×", pill("إيقاف", true))
            )))
            column.addView(sectionTitle("تشخيص"))
            column.addView(card(listOf(
                row("info", "التوقيت", "متوقّت · ٧ آيات"),
                row("download", "الملف", "٥٢ث · آخر توقيت ٥١ث"),
                row("check_circle", "الموضع", "١٨ث · الآية ٣")
            )))
        }, 1080, 1900))

        screens.add(render(screen("الحفظ", "خطتك واختبارك") { column ->
            column.addView(sectionTitle("الخطة"))
            column.addView(card(listOf(
                row("check_circle", "مستحق اليوم", "٢ آية"),
                row("psychology", "نسبة الإتقان", "٨٥٪"),
                row("school", "آيات في الخطة", "٥ آيات")
            )))
            column.addView(sectionTitle("اختبار"))
            column.addView(card(listOf(
                row("menu_book", "افتح شاشة الحفظ", "", pill("افتح", true)),
                row("check_circle", "اختبار ذاتي", "من آخر ما حفظت", pill("ابدأ", true))
            )))
        }, 1080, 1900))

        screens.add(render(screen("الختمة", "وردك اليوم") { column ->
            column.addView(sectionTitle("التقدم"))
            column.addView(card(listOf(
                row("check_circle", "وردك اليوم", "٨ آيات"),
                row("menu_book", "المنجز", "٢٠٨ من ٦٢٣٦"),
                row("calendar_month", "باقي الأيام", "٣٠ يومًا")
            )))
            column.addView(sectionTitle("الورد"))
            column.addView(card(listOf(
                row("check_circle", "افتح الختمة", "", pill("افتح", true))
            )))
        }, 1080, 1900))

        // one frame, the same size for every screen, so the consistency is what the eye judges
        val w = 460
        val h = (1900 * w) / 1080
        val gap = dp(12f)
        val columns = 4
        val rows = (screens.size + columns - 1) / columns
        val sheet = android.graphics.Bitmap.createBitmap(
            columns * (w + gap) + gap, rows * (h + gap) + gap, android.graphics.Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(sheet)
        canvas.drawColor(0xFF101010.toInt())
        screens.forEachIndexed { index, bitmap ->
            val scaled = android.graphics.Bitmap.createScaledBitmap(bitmap, w, h, true)
            val column = index % columns
            val row = index / columns
            canvas.drawBitmap(
                scaled,
                (gap + column * (w + gap)).toFloat(),
                (gap + row * (h + gap)).toFloat(),
                null
            )
            scaled.recycle()
            bitmap.recycle()
        }
        java.io.FileOutputStream("/tmp/design-screens.png").use {
            sheet.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        sheet.recycle()
    }
}
