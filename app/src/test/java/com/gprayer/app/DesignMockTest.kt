package com.gprayer.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.views.WrittenPageView
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/**
 * The new reader, drawn before it is built: one page, one panel, and the screens inside it.
 * These are renders of real views with the app's own fonts and colours - a design to look at,
 * not the finished wiring.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DesignMockTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val density get() = context.resources.displayMetrics.density
    private fun dp(v: Float) = (v * density).toInt()

    private val bg = 0xFF14110E.toInt()
    private val cardColor = 0xFF1E1A15.toInt()
    private val stroke = 0xFF2C2620.toInt()
    private val gold = 0xFFE0BC77.toInt()
    private val ink = 0xFFF1E6CE.toInt()
    private val muted = 0xFF9C8F7A.toInt()

    private fun card(children: List<View>): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            cornerRadius = dp(22f).toFloat()
            setColor(cardColor)
            setStroke(dp(1f), stroke)
        }
        children.forEach { addView(it) }
    }

    private fun row(icon: Int, title: String, sub: String?, trailing: String? = null): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16f), dp(14f), dp(16f), dp(14f))
        }
        val mark = ImageView(context).apply {
            setImageResource(icon)
            setColorFilter(gold)
        }
        row.addView(mark, LinearLayout.LayoutParams(dp(20f), dp(20f)).apply { marginEnd = dp(14f) })
        val labels = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        labels.addView(TextView(context).apply {
            text = title
            textSize = 16f
            setTextColor(ink)
            Fonts.body(this, context)
        })
        if (sub != null) labels.addView(TextView(context).apply {
            text = sub
            textSize = 12f
            setTextColor(muted)
            gravity = Gravity.START
            setPadding(0, dp(3f), 0, 0)
            Fonts.body(this, context)
        })
        row.addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            gravity = Gravity.CENTER_VERTICAL
        })
        if (trailing != null) row.addView(TextView(context).apply {
            text = trailing
            textSize = 13f
            setTextColor(gold)
            gravity = Gravity.END
            Fonts.body(this, context)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(14f)
        })
        return row
    }

    private fun heading(text: String): TextView = TextView(context).apply {
        this.text = text
        textSize = 13f
        letterSpacing = 0.08f
        setTextColor(gold)
        Fonts.body(this, context, true)
        setPadding(dp(6f), dp(18f), dp(6f), dp(8f))
    }

    private fun column(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16f), dp(8f), dp(16f), dp(24f))
    }

    private fun shoot(view: View, name: String) {
        val root = FrameLayout(context).apply {
            setBackgroundColor(bg)
            addView(view)
        }
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
        shadowOf(Looper.getMainLooper()).idle()
        val bitmap = Bitmap.createBitmap(1080, 1900, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        FileOutputStream("/tmp/design-$name.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    /** A page and nothing else: the mushaf is the screen. */
    @Test
    fun readingScreen() {
        Prefs.init(context)
        Prefs.quranTextScale = 1.35f
        val page = WrittenPageView(context)
        page.setPage(context, 2, com.gprayer.app.core.Palette.of(context, true))
        val frame = FrameLayout(context)
        frame.addView(page, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        // The one handle: a small translucent pill at the foot of the page.
        frame.addView(View(context).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(14f).toFloat()
                setColor(0x66E0BC77)
            }
        }, FrameLayout.LayoutParams(dp(46f), dp(5f), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = dp(16f)
        })
        shoot(frame, "1-reading")
    }

    /** The panel open over the page: every tool in one place. */
    @Test
    fun panelOverPage() {
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadii = floatArrayOf(dp(26f).toFloat(), dp(26f).toFloat(), dp(26f).toFloat(), dp(26f).toFloat(), 0f, 0f, 0f, 0f)
                setColor(cardColor)
            }
            setPadding(dp(18f), dp(14f), dp(18f), dp(20f))
        }
        panel.addView(View(context).apply {
            background = GradientDrawable().apply { cornerRadius = dp(3f).toFloat(); setColor(0x55FFFFFF) }
        }, LinearLayout.LayoutParams(dp(44f), dp(4f)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(14f)
        })
        panel.addView(TextView(context).apply {
            text = "المصحف"
            textSize = 18f
            setTextColor(ink)
            typeface = Fonts.bold(context)
            setPadding(0, 0, 0, dp(10f))
        })
        val grid = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val items = listOf(
            Triple(R.drawable.ic_m_menu_book, "التفسير", "الميسّر"),
            Triple(R.drawable.ic_m_translate, "الترجمة", "الإنجليزية"),
            Triple(R.drawable.ic_m_g_translate, "معاني الكلمات", "كلمة بكلمة"),
            Triple(R.drawable.ic_m_info, "سبب النزول", "عند وجوده")
        )
        items.forEach { (icon, title, sub) ->
            val cell = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(8f), dp(12f), dp(8f), dp(12f))
                background = GradientDrawable().apply { cornerRadius = dp(18f).toFloat(); setColor(0xFF262019.toInt()) }
            }
            cell.addView(ImageView(context).apply { setImageResource(icon); setColorFilter(gold) },
                LinearLayout.LayoutParams(dp(22f), dp(22f)))
            cell.addView(TextView(context).apply {
                text = title; textSize = 11.5f; setTextColor(ink); gravity = Gravity.CENTER
                maxLines = 1
                setPadding(0, dp(6f), 0, 0); Fonts.body(this, context)
            })
            cell.addView(TextView(context).apply {
                text = sub; textSize = 9.5f; setTextColor(muted); gravity = Gravity.CENTER
                maxLines = 1
                Fonts.body(this, context)
            })
            grid.addView(cell, LinearLayout.LayoutParams(0, dp(104f), 1f).apply {
                marginEnd = dp(8f)
            })
        }
        panel.addView(grid)
        val rest = listOf(
            Triple(R.drawable.ic_m_palette, "التجويد", "قواعد ملوّنة"),
            Triple(R.drawable.ic_m_record_voice_over, "السماع", "قارئ وسرعة"),
            Triple(R.drawable.ic_m_bookmark, "العلامات", "٤ علامات"),
            Triple(R.drawable.ic_m_settings, "إعدادات القراءة", "الخط والحجم")
        )
        val grid2 = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        rest.forEach { (icon, title, sub) ->
            val cell = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(8f), dp(12f), dp(8f), dp(12f))
                background = GradientDrawable().apply { cornerRadius = dp(18f).toFloat(); setColor(0xFF262019.toInt()) }
            }
            cell.addView(ImageView(context).apply { setImageResource(icon); setColorFilter(gold) },
                LinearLayout.LayoutParams(dp(22f), dp(22f)))
            cell.addView(TextView(context).apply {
                text = title; textSize = 11.5f; setTextColor(ink); gravity = Gravity.CENTER
                maxLines = 1
                setPadding(0, dp(6f), 0, 0); Fonts.body(this, context)
            })
            cell.addView(TextView(context).apply {
                text = sub; textSize = 9.5f; setTextColor(muted); gravity = Gravity.CENTER
                maxLines = 1
                Fonts.body(this, context)
            })
            grid2.addView(cell, LinearLayout.LayoutParams(0, dp(104f), 1f).apply {
                marginEnd = dp(8f)
            })
        }
        panel.addView(grid2, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(10f)
        })
        val frame = FrameLayout(context)
        val page = WrittenPageView(context)
        Prefs.init(context)
        page.setPage(context, 2, com.gprayer.app.core.Palette.of(context, true))
        frame.addView(page, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        frame.addView(panel, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        ))
        shoot(frame, "2-panel")
    }

    /** The reading settings, as a list of cards. */
    @Test
    fun readingSettings() {
        val col = column()
        col.addView(heading("القراءة"))
        col.addView(card(listOf(
            row(R.drawable.ic_m_dark_mode, "الوضع", null, "ليلي"),
            row(R.drawable.ic_m_font_download, "الخط", null, "شهرزاد"),
            row(R.drawable.ic_m_format_size, "حجم النص", "يُحفظ كما تختاره", "متوسط"),
            row(R.drawable.ic_m_screen_rotation, "اتجاه القراءة", null, "أفقي")
        )))
        col.addView(heading("التمرير"))
        col.addView(card(listOf(
            row(R.drawable.ic_m_swap_vert, "التمرير المستمر", "ينزل بالمصحف بدل تقليب الصفحات", "مفتوح"),
            row(R.drawable.ic_m_play_circle, "التمرير التلقائي", "مع التلاوة، الآية تفضل في نص الشاشة", "مفتوح")
        )))
        shoot(ScrollView(context).apply { addView(col) }, "3-settings")
    }

    /** Listening. */
    @Test
    fun listening() {
        val col = column()
        col.addView(heading("القارئ"))
        col.addView(card(listOf(
            row(R.drawable.ic_m_record_voice_over, "مشاري راشد العفاسي", "مرتل · ١١٤ سورة", "تغيير"),
            row(R.drawable.ic_m_speed, "السرعة", null, "١.٠×"),
            row(R.drawable.ic_m_repeat, "التكرار", "الآية الحالية", "٣ مرات")
        )))
        col.addView(heading("التنزيل"))
        col.addView(card(listOf(
            row(R.drawable.ic_m_download, "سورة البقرة", "٢٨٦ آية · ٣٤ ميجا", "منزّلة"),
            row(R.drawable.ic_m_download, "سورة آل عمران", "٢٠٠ آية · ٢٦ ميجا", "تنزيل")
        )))
        shoot(ScrollView(context).apply { addView(col) }, "4-listening")
    }

    /** Tajweed. */
    @Test
    fun tajweed() {
        val col = column()
        col.addView(heading("التلوين"))
        col.addView(card(listOf(
            row(R.drawable.ic_m_palette, "تلوين التجويد", "يُطبَّق على الصفحة فورًا", "مفتوح"),
            row(R.drawable.ic_m_format_size, "شدة الألوان", "هادية", "متوسط")
        )))
        col.addView(heading("القواعد"))
        val rules = listOf("مدّ لازم" to 0xFFD96A6A.toInt(), "غنة" to 0xFF6AC5D9.toInt(),
            "إخفاء" to 0xFF9ED96A.toInt(), "قلقلة" to 0xFFD9B96A.toInt())
        rules.forEach { (name, color) ->
            val line = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16f), dp(12f), dp(16f), dp(12f))
            }
            line.addView(View(context).apply {
                background = GradientDrawable().apply { cornerRadius = dp(6f).toFloat(); setColor(color) }
            }, LinearLayout.LayoutParams(dp(12f), dp(12f)).apply { marginEnd = dp(12f) })
            line.addView(TextView(context).apply {
                text = name; textSize = 15f; setTextColor(ink); Fonts.body(this, context)
            })
            col.addView(card(listOf(line)))
        }
        shoot(ScrollView(context).apply { addView(col) }, "5-tajweed")
    }

    /** The content panel's sections, listed. */
    @Test
    fun panelSections() {
        val col = column()
        col.addView(heading("المحتوى"))
        col.addView(card(listOf(
            row(R.drawable.ic_m_menu_book, "التفسير", "الميسّر والسعدي وابن كثير", "الميسّر"),
            row(R.drawable.ic_m_translate, "الترجمة", "الإنجليزية والإندونيسية", "الإنجليزية"),
            row(R.drawable.ic_m_info, "سبب النزول", "يظهر عند وجوده", null),
            row(R.drawable.ic_m_g_translate, "معاني الكلمات", "كلمة بكلمة", null)
        )))
        col.addView(heading("الحفظ والختمة"))
        col.addView(card(listOf(
            row(R.drawable.ic_m_bookmark, "الحفظ", "المدى والتكرار والإخفاء", null),
            row(R.drawable.ic_nav_prayer, "الختمة", "الخطة والورد اليومي", null)
        )))
        shoot(ScrollView(context).apply { addView(col) }, "6-sections")
    }
}
