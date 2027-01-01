package com.gprayer.app.ui

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import org.json.JSONObject

/**
 * الرقية الشرعية: the verses and the duas, in the order the reference sheet gives them, each
 * with its own reference. The words are the Quran's and the Sunnah's and stay Arabic; the
 * screen's own labels follow the app's language.
 */
class RuqyaActivity : BaseActivity() {

    /** This screen draws its own arrow in the header. */
    // بند ٧ (3.0.0): الشاشة بترسم سهمها بنفسها (ic_arrow_back) — العلم ده للشاشات اللي
    // مابترسمش سهم، وإلا الشاشة تطلع بسهمين. الشاشات دي مش محتاجاه.
    override val showsBackArrow: Boolean = false

    private lateinit var palette: Palette
    private var items: List<Item> = emptyList()
    private var note: String = ""

    private data class Item(val title: String?, val text: String, val reference: String, val repeats: String?)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        load()
        setContentView(build())
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    private fun load() {
        val raw = assets.open("content/ruqya.json").use { it.readBytes() }
        val doc = JSONObject(String(raw, Charsets.UTF_8))
        note = doc.optString("note")
        val list = ArrayList<Item>()
        val array = doc.optJSONArray("items") ?: return
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            list.add(
                Item(
                    title = o.optString("title").takeIf { it.isNotBlank() },
                    text = o.optString("text"),
                    reference = o.optString("reference"),
                    repeats = o.optString("repeats").takeIf { it.isNotBlank() }
                )
            )
        }
        items = list
    }

    private fun build(): View {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(palette.bg)

        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.setPadding(dp(8f), dp(14f), dp(20f), dp(6f))

        val back = ImageButton(this)
        back.setImageResource(R.drawable.ic_arrow_back)
        back.contentDescription = getString(R.string.back)
        back.background = null
        back.setColorFilter(palette.text)
        back.setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
        back.setOnClickListener { finish() }
        header.addView(back, LinearLayout.LayoutParams(dp(44f), dp(44f)))

        val title = TextView(this)
        title.text = getString(R.string.ruqya_title)
        title.setTextColor(palette.gold)
        title.textSize = 24f
        Fonts.headline(title, this)
        header.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(header)

        val hint = TextView(this)
        hint.text = getString(R.string.ruqya_hint)
        hint.setTextColor(palette.muted)
        hint.textSize = 12f
        Fonts.body(hint, this)
        hint.setPadding(dp(20f), 0, dp(20f), dp(10f))
        root.addView(hint)

        val list = ListView(this)
        list.divider = null
        list.dividerHeight = dp(6f).toInt()
        list.setPadding(dp(16f), 0, dp(16f), dp(24f))
        list.clipToPadding = false
        list.adapter = Adapter()
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        return root
    }

    private fun card(item: Item): View {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(dp(16f), dp(14f), dp(16f), dp(14f))
        val bg = android.graphics.drawable.GradientDrawable()
        bg.cornerRadius = dp(16f).toFloat()
        bg.setColor(palette.card)
        card.background = bg

        if (item.title != null) {
            val heading = TextView(this)
            heading.text = item.title
            heading.setTextColor(palette.gold)
            heading.textSize = 15f
            Fonts.headline(heading, this)
            card.addView(heading)
        }

        val body = TextView(this)
        body.text = marked(item.text)
        body.setTextColor(palette.text)
        body.textSize = 19f
        body.textDirection = View.TEXT_DIRECTION_RTL
        body.gravity = Gravity.START
        Fonts.body(body, this)
        body.setLineSpacing(dp(6f).toFloat(), 1f)
        if (item.title != null) body.setPadding(0, dp(8f), 0, 0)
        card.addView(body)

        val foot = LinearLayout(this)
        foot.orientation = LinearLayout.HORIZONTAL
        foot.gravity = Gravity.CENTER_VERTICAL
        foot.setPadding(0, dp(10f), 0, 0)

        val ref = TextView(this)
        ref.text = item.reference
        ref.setTextColor(palette.muted)
        ref.textSize = 12f
        Fonts.body(ref, this)
        foot.addView(ref, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        if (item.repeats != null) {
            val times = TextView(this)
            times.text = item.repeats
            times.setTextColor(palette.gold)
            times.textSize = 13f
            Fonts.headline(times, this)
            foot.addView(times)
        }
        card.addView(foot)
        return card
    }

    /**
     * بلاغ محمد (٢ يناير): الآيات في الرقية بتتعرض بعلامة آخر آية ورقمها، مش نص متصل.
     * العلامة U+06DD حرفها موجود في خط المصحف اللي التطبيق بيشيله (Amiri Quran)، مش في خط
     * المتن — فبنلبس العلامة ورقمها وش الخط ده بلون ذهبي، زي ما شاشة القارئ بتعمل بالظبط،
     * وإلا الحرف يطلع مربع فاضي على الجهاز.
     */
    private fun marked(text: String): CharSequence {
        if (!text.contains('\u06DD')) return text
        val face = Fonts.ayahMark(this)
        val sb = android.text.SpannableStringBuilder(text)
        var i = 0
        while (i < sb.length) {
            if (sb[i] == '\u06DD') {
                var j = i + 1
                while (j < sb.length && sb[j] in '\u0660'..'\u0669') j++
                sb.setSpan(FaceSpan(face), i, j, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(
                    android.text.style.ForegroundColorSpan(palette.gold),
                    i, j, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                i = j
            } else {
                i++
            }
        }
        return sb
    }

    /** Sets the face on just the spanned range, so the ornament comes from the mushaf font. */
    private class FaceSpan(private val face: android.graphics.Typeface) :
        android.text.style.MetricAffectingSpan() {
        override fun updateDrawState(tp: android.text.TextPaint) {
            tp.typeface = face
        }

        override fun updateMeasureState(tp: android.text.TextPaint) {
            tp.typeface = face
        }
    }

    private fun noteCard(): View {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(dp(16f), dp(14f), dp(16f), dp(14f))
        val bg = android.graphics.drawable.GradientDrawable()
        bg.cornerRadius = dp(16f).toFloat()
        bg.setColor(palette.card)
        bg.setStroke(dp(1f), palette.gold)
        card.background = bg

        val heading = TextView(this)
        heading.text = getString(R.string.ruqya_note_title)
        heading.setTextColor(palette.gold)
        heading.textSize = 15f
        Fonts.headline(heading, this)
        card.addView(heading)

        val body = TextView(this)
        body.text = note
        body.setTextColor(palette.text)
        body.textSize = 16f
        body.textDirection = View.TEXT_DIRECTION_RTL
        Fonts.body(body, this)
        body.setPadding(0, dp(8f), 0, 0)
        card.addView(body)
        return card
    }

    private inner class Adapter : BaseAdapter() {
        private val count = items.size + 1

        override fun getCount(): Int = count

        override fun getItem(position: Int): Any = position

        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            return if (position == items.size) noteCard() else card(items[position])
        }
    }
}
