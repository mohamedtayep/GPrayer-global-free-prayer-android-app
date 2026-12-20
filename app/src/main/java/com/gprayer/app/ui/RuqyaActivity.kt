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
    override val showsBackArrow: Boolean = false

    private lateinit var palette: Palette
    private var items: List<Item> = emptyList()
    private var note: String = ""

    /**
     * SPEC: the ruqya is a list of parts, not a block of text. An ayah part is a reference into
     * the Quran the app already ships, so a Quranic passage can never be mistyped; a text part
     * carries its own words and its own source.
     */
    private sealed class Part {
        class Ayah(val surah: Int, val ayah: Int) : Part()
        class Words(val text: String, val reference: String, val repeat: String?) : Part()
    }

    private data class Item(val title: String?, val guidance: String?, val parts: List<Part>)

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
            val parts = ArrayList<Part>()
            val partArray = o.optJSONArray("parts")
            if (partArray != null) {
                for (j in 0 until partArray.length()) {
                    val part = partArray.optJSONObject(j) ?: continue
                    when (part.optString("kind")) {
                        "ayah" -> parts.add(
                            Part.Ayah(
                                surah = part.optInt("surah"),
                                ayah = part.optInt("ayah")
                            )
                        )
                        else -> parts.add(
                            Part.Words(
                                text = part.optString("text"),
                                reference = referenceOf(part.optJSONObject("source")),
                                repeat = part.optString("repeat").takeIf { it.isNotBlank() }
                            )
                        )
                    }
                }
            }
            if (parts.isEmpty()) continue
            list.add(
                Item(
                    title = o.optString("title").takeIf { it.isNotBlank() },
                    guidance = o.optString("guidance").takeIf { it.isNotBlank() },
                    parts = parts
                )
            )
        }
        items = list
    }

    /** The source object as one line: collection, book, and the number in the reader's digits. */
    private fun referenceOf(source: JSONObject?): String {
        if (source == null) return ""
        val collection = source.optString("collection").trim()
        val book = source.optString("book").trim()
        val number = source.optInt("number", 0)
        val out = StringBuilder()
        if (collection.isNotEmpty()) out.append(collection)
        if (book.isNotEmpty()) {
            if (out.isNotEmpty()) out.append(" — ")
            out.append(book)
        }
        if (number > 0) {
            if (out.isNotEmpty()) out.append("، ")
            out.append(com.gprayer.app.core.Digits.of(number))
        }
        return out.toString()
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
        Fonts.title(title, this)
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

        // SPEC: the guidance is the Prophet's own instruction about how to say it, so it sits
        // above the item in a quieter voice — never inside the dua's own words.
        if (item.guidance != null) {
            val guidance = TextView(this)
            guidance.text = item.guidance
            guidance.setTextColor(palette.muted)
            guidance.textSize = 13f
            guidance.textDirection = View.TEXT_DIRECTION_RTL
            guidance.setLineSpacing(0f, 1.5f)
            Fonts.body(guidance, this)
            guidance.setPadding(0, 0, 0, dp(8f))
            card.addView(guidance)
        }

        if (item.title != null) {
            val heading = TextView(this)
            heading.text = item.title
            heading.setTextColor(palette.gold)
            heading.textSize = 15f
            // SPEC: the user's decision (19 Dec) - one face for headings everywhere: the bold
            // text face. The display face is for screen titles, not for a 15sp card heading.
            Fonts.body(heading, this, true)
            card.addView(heading)
        }

        // The parts, in the order the reference sheet gives them: an ayah is read out of the
        // app's own Quran text, a dua is its own words.
        var first = true
        val references = ArrayList<String>()
        val ayahRefs = LinkedHashMap<Int, MutableList<Int>>()
        val repeats = ArrayList<String>()
        for (part in item.parts) {
            val text = TextView(this)
            text.textDirection = View.TEXT_DIRECTION_RTL
            text.gravity = Gravity.START
            Fonts.body(text, this)
            text.setLineSpacing(0f, 1.95f)
            when (part) {
                is Part.Ayah -> {
                    text.setTextColor(palette.text)
                    text.textSize = 19f
                    text.text = com.gprayer.app.core.QuranRepository.ayah(this, part.surah, part.ayah)
                    // An ayah part carries no source object, but the reader still needs to know
                    // where it is from: the surah's name and the verses it covers.
                    ayahRefs.getOrPut(part.surah) { ArrayList() }.add(part.ayah)
                }
                is Part.Words -> {
                    text.setTextColor(palette.text)
                    text.textSize = 19f
                    text.text = part.text
                    if (part.reference.isNotEmpty()) references.add(part.reference)
                    if (part.repeat != null) repeats.add(part.repeat)
                }
            }
            if (!first) text.setPadding(0, dp(8f), 0, 0)
            card.addView(text)
            first = false
        }

        val foot = LinearLayout(this)
        foot.orientation = LinearLayout.HORIZONTAL
        foot.gravity = Gravity.CENTER_VERTICAL
        foot.setPadding(0, dp(10f), 0, 0)

        for ((surah, ayahs) in ayahRefs) {
            val from = ayahs.min()
            val to = ayahs.max()
            val range = if (from == to) {
                com.gprayer.app.core.Digits.of(from)
            } else {
                com.gprayer.app.core.Digits.of(from) + "-" + com.gprayer.app.core.Digits.of(to)
            }
            references.add(0, com.gprayer.app.core.QuranMeta.name(surah) + " " + range)
        }
        val ref = TextView(this)
        ref.text = references.distinct().joinToString("\n")
        ref.setTextColor(palette.muted)
        ref.textSize = 12f
        Fonts.body(ref, this)
        foot.addView(ref, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        if (repeats.isNotEmpty()) {
            // SPEC: the repeat is a hint about how many times, never part of the words.
            val times = TextView(this)
            times.text = repeats.joinToString(" · ")
            times.setTextColor(palette.gold)
            times.textSize = 12.5f
            Fonts.body(times, this, true)
            foot.addView(times)
        }
        card.addView(foot)
        return card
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
        Fonts.body(heading, this, true)
        card.addView(heading)

        val body = TextView(this)
        body.text = note
        body.setTextColor(palette.text)
        // SPEC: the note is the reader's own words beside the verses, so it sits one clear step
        // under them: 15sp, the same step the settings rows use, with a readable line rhythm.
        body.textSize = 15f
        body.textDirection = View.TEXT_DIRECTION_RTL
        Fonts.body(body, this)
        body.setLineSpacing(0f, 1.6f)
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
