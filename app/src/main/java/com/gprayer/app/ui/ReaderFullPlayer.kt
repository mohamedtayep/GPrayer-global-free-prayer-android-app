package com.gprayer.app.ui

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette

/**
 * المشغل الكبير — مكوّن واحد يستخدمه القارئان (الصور والنص) بالشكل المعتمد:
 * شيت ١٧٦dp على الأرض، عنوان «سورة … · آية …» + إغلاق، شريط تقدم بالأرقام،
 * تشغيل/إيقاف كبير، سابق/تالي، شيب التكرار، وكارت القارئ مع زرار التحميل.
 */
class ReaderFullPlayer(
    private val activity: Activity,
    private val palette: Palette,
    private val onPlayPause: () -> Unit,
    private val onPrev: () -> Unit,
    private val onNext: () -> Unit,
    private val onSeek: (Int) -> Unit,
    private val onReciter: () -> Unit,
    private val onDownload: () -> Unit,
    private val onRepeatToggle: ((Boolean) -> Unit)? = null,
    /** بند ٦: السرعة كانت في `RecitationBarView` اللي محدش بيعمله إنشاء، فمفيش مكان
     *  في التطبيق بيغيّر سرعة التلاوة. الشيب تحت بيوصّلها. */
    private val onSpeed: ((Float) -> Unit)? = null,
    /** التنقل بالسورة كاملة — قرار محمد (٢ يناير): المشغّل بيقود الآية والسورة. */
    private val onPrevSurah: (() -> Unit)? = null,
    private val onNextSurah: (() -> Unit)? = null
) {

    private var scrim: View? = null
    private var sheet: View? = null
    private var title: TextView? = null
    private var times: TextView? = null
    private var play: TextView? = null
    private var seek: SeekBar? = null
    private var repeatChip: TextView? = null
    private var repeatOn = false
    private var speedChip: TextView? = null
    private var speedShown = 1f

    private fun speedLabel(value: Float): String {
        // بند ١ (3.0.0): نفس شكل الأرقام — الرقم بيعدي من Digits مرة واحدة
        val text = if (value == value.toInt().toFloat()) value.toInt().toString() else value.toString()
        return Digits.of(text) + "×"
    }

    val isOpen: Boolean get() = scrim != null

    private fun dp(v: Float): Int = (v * activity.resources.displayMetrics.density).toInt()

    fun show(
        titleText: String,
        positionMs: Long,
        durationMs: Long,
        playing: Boolean,
        speed: Float = 1f
    ) {
        if (scrim != null) { update(titleText, positionMs, durationMs, playing, speed); return }
        val root = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val scrimView = View(activity).apply {
            setBackgroundColor(0x99000000.toInt())
            isClickable = true
            setOnClickListener { hide() }
        }
        root.addView(scrimView, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(palette.card)
                cornerRadii = floatArrayOf(
                    dp(20f).toFloat(), dp(20f).toFloat(), dp(20f).toFloat(), dp(20f).toFloat(),
                    0f, 0f, 0f, 0f
                )
            }
            setPadding(dp(14f), dp(6f), dp(14f), dp(8f))
        }

        // المقبض
        box.addView(View(activity).apply { setBackgroundColor(palette.stroke) },
            LinearLayout.LayoutParams(dp(32f), dp(4f)).apply {
                gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(2f)
            })

        // العنوان + إغلاق
        val head = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val t = TextView(activity).apply {
            text = titleText
            textSize = 15f
            setTextColor(palette.text)
            maxLines = 1
            Fonts.body(this, activity, true)
        }
        head.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val clock = TextView(activity).apply {
            textSize = 11.5f
            setTextColor(palette.muted)
            text = activity.getString(com.gprayer.app.R.string.player_time_zero)
            setPadding(dp(8f), 0, dp(8f), 0)
        }
        head.addView(clock)
        val close = TextView(activity).apply {
            text = activity.getString(com.gprayer.app.R.string.close)
            textSize = 11f
            setTextColor(palette.gold)
            setPadding(dp(10f), dp(6f), dp(10f), dp(6f))
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(12f).toFloat()
                setStroke(Math.max(1, dp(1f)), palette.stroke)
            }
            isClickable = true
            setOnClickListener { hide() }
        }
        head.addView(close)
        box.addView(head, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(34f)
        ))

        // التقدم + الأرقام
        val progress = SeekBar(activity).apply {
            max = 1000
            progress = 0
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {}
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) { onSeek(sb?.progress ?: 0) }
            })
        }
        box.addView(progress, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(18f)
        ))

        // الأزرار الستة: السورة السابقة · الآية السابقة · تشغيل/إيقاف · الآية التالية ·
        // السورة التالية، والقارئ فوقهم في صفّه. التصميم: الدائرة الذهبية للحمل الأساسي،
        // والباقي دوائر هادئة بنفس المقاس البصري، والفرق بين «آية» و«سورة» في شكل السهم.
        val controls = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        fun roundButton(label: String, size: Int, primary: Boolean, onTap: () -> Unit): TextView {
            val v = TextView(activity).apply {
                text = label
                textSize = if (primary) 20f else 15f
                gravity = Gravity.CENTER
                setTextColor(if (primary) 0xFF1A1A1A.toInt() else palette.text)
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    if (primary) {
                        setColor(palette.gold)
                    } else {
                        setColor(palette.card)
                        setStroke(Math.max(1, dp(1f)), palette.stroke)
                    }
                }
                isClickable = true
                setOnClickListener { onTap() }
            }
            controls.addView(v, LinearLayout.LayoutParams(dp(size.toFloat()), dp(size.toFloat())).apply {
                marginStart = dp(if (primary) 12f else 8f)
                marginEnd = dp(if (primary) 12f else 8f)
            })
            return v
        }
        onPrevSurah?.let { roundButton("⏪", 34, false) { it() } }
        roundButton("⏮", 36, false) { onPrev() }
        val playBtn = roundButton("⏸", 56, true) { onPlayPause() }
        roundButton("⏭", 36, false) { onNext() }
        onNextSurah?.let { roundButton("⏩", 34, false) { it() } }
        box.addView(controls, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(56f)
        ).apply { topMargin = dp(2f) })

        // شيب التكرار
        val chip = TextView(activity).apply {
            text = activity.getString(com.gprayer.app.R.string.player_repeat_once)
            textSize = 10.5f
            gravity = Gravity.CENTER
            setTextColor(palette.gold)
            setPadding(dp(10f), dp(4f), dp(10f), dp(4f))
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(12f).toFloat()
                setStroke(Math.max(1, dp(1f)), palette.stroke)
            }
            isClickable = true
            setOnClickListener {
                repeatOn = !repeatOn
                text = if (repeatOn) activity.getString(com.gprayer.app.R.string.player_repeat_continuous) else activity.getString(com.gprayer.app.R.string.player_repeat_once)
                onRepeatToggle?.invoke(repeatOn)
            }
        }
        val speedRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        speedRow.addView(chip, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, dp(20f)
        ))
        val sp = TextView(activity).apply {
            text = speedLabel(1f)
            textSize = 10.5f
            gravity = Gravity.CENTER
            setTextColor(palette.text)
            setPadding(dp(10f), dp(4f), dp(10f), dp(4f))
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(12f).toFloat()
                setStroke(Math.max(1, dp(1f)), palette.stroke)
            }
            isClickable = true
            setOnClickListener {
                val speeds = com.gprayer.app.core.RecitationController.SPEEDS
                val now = speedShown
                val next = speeds[(speeds.indexOfFirst { it == now }.coerceAtLeast(0) + 1) % speeds.size]
                speedShown = next
                text = speedLabel(next)
                onSpeed?.invoke(next)
            }
        }
        speedRow.addView(sp, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, dp(20f)
        ).apply { marginStart = dp(6f) })
        box.addView(speedRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, dp(20f)
        ).apply { gravity = Gravity.CENTER_HORIZONTAL })

        // كارت القارئ
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(12f).toFloat()
                setColor((palette.text and 0x00FFFFFF) or 0x14000000)
            }
            setPadding(dp(10f), 0, dp(10f), 0)
            isClickable = true
            setOnClickListener { hide(); onReciter() }
        }
        val reciterName = TextView(activity).apply {
            textSize = 13.5f
            setTextColor(palette.text)
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
        }
        card.addView(reciterName, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val dl = TextView(activity).apply {
            text = activity.getString(com.gprayer.app.R.string.player_download)
            textSize = 11f
            setTextColor(palette.gold)
            setPadding(dp(8f), dp(4f), dp(8f), dp(4f))
            isClickable = true
            setOnClickListener { onDownload() }
        }
        card.addView(dl)
        box.addView(card, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(36f)
        ).apply { topMargin = dp(4f) })

        root.addView(box, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(176f)
        ).apply { gravity = Gravity.BOTTOM })

        scrim = scrimView
        sheet = box
        title = t
        times = clock
        play = playBtn
        seek = progress
        repeatChip = chip
        speedChip = sp
        update(titleText, positionMs, durationMs, playing, speed)
    }

    fun update(
        titleText: String,
        positionMs: Long,
        durationMs: Long,
        playing: Boolean,
        speed: Float = 1f
    ) {
        if (speed != speedShown) {
            speedShown = speed
            speedChip?.text = speedLabel(speed)
        }
        title?.text = titleText
        play?.text = if (playing) "⏸" else "▶"
        times?.text = Digits.of(clockOf(positionMs) + " / " + clockOf(durationMs))
        if (durationMs > 0) seek?.progress = ((positionMs * 1000) / durationMs).toInt().coerceIn(0, 1000)
        val name = com.gprayer.app.core.QuranAudio.reciter(activity, com.gprayer.app.core.Prefs.quranReciter)?.arabic
            ?: com.gprayer.app.core.QuranAudio.DEFAULT
        (sheet as? LinearLayout)?.let { box ->
            val card = box.getChildAt(box.childCount - 1) as? LinearLayout
            (card?.getChildAt(0) as? TextView)?.text = name
        }
    }

    private fun clockOf(ms: Long): String {
        val total = (ms / 1000).coerceAtLeast(0)
        val m = total / 60
        val s = total % 60
        return com.gprayer.app.core.Digits.of(m.toString()) + ":" +
            com.gprayer.app.core.Digits.of(String.format(java.util.Locale.ROOT, "%02d", s))
    }

    fun hide() {
        (scrim?.parent as? ViewGroup)?.removeView(scrim)
        (sheet?.parent as? ViewGroup)?.removeView(sheet)
        scrim = null
        sheet = null
    }
}
