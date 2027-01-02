package com.gprayer.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import com.gprayer.app.R
import com.gprayer.app.core.Digits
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

    /** The need the reader picked: "all" shows everything. */
    private var group: String = ALL

    /** The search box's text; empty means the whole list. */
    private var query: String = ""

    private lateinit var favourites: android.content.SharedPreferences

    private lateinit var list: ListView
    private lateinit var chips: LinearLayout
    private lateinit var chipsScroll: HorizontalScrollView
    private lateinit var selfButton: TextView
    private lateinit var walkPanel: LinearLayout
    private lateinit var walkCount: TextView
    private lateinit var walkTitle: TextView
    private lateinit var walkBody: TextView
    private lateinit var walkRef: TextView

    private var walkIndex = 0
    private var walkDone = 0

    private data class Item(
        val id: String,
        val title: String?,
        val text: String,
        val reference: String,
        val repeats: String?,
        val groups: List<String>,
        val count: Int
    )

    /** What the list shows: the picked need, narrowed by the search box. */
    private val shown: List<Item>
        get() {
            val needle = query.trim()
            val favs = favourites.getStringSet(KEY_FAVOURITES, emptySet()) ?: emptySet()
            return items.filter { item ->
                (when (group) {
                    ALL -> true
                    FAVOURITES -> favs.contains(item.id)
                    else -> item.groups.contains(group)
                }) && (
                    needle.isEmpty() ||
                        item.text.contains(needle, true) ||
                        item.reference.contains(needle, true) ||
                        (item.title?.contains(needle, true) == true)
                    )
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.of(this)
        favourites = getSharedPreferences("ruqya_favourites", Context.MODE_PRIVATE)
        applyPaletteToStatusBar()
        // بند ٦ (مراجعة 3.0.66): الملف كان بيتقري في onCreate من غير حماية — ملف تالف أو
        // ناقص معناه كراش عند فتح الشاشة. الكتب ليها شاشة «مش متاح»، والرقية بقى ليها كمان.
        val loaded = runCatching { load() }.isSuccess
        setContentView(if (loaded && items.isNotEmpty()) build() else unavailable())
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    /** A plain screen for the case the asset is missing or unreadable. */
    private fun unavailable(): View {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(palette.bg)
        val text = TextView(this)
        text.text = getString(R.string.ruqya_unavailable)
        text.setTextColor(palette.text)
        text.textSize = 16f
        text.gravity = Gravity.CENTER
        text.setPadding(dp(24f), dp(48f), dp(24f), 0)
        Fonts.body(text, this)
        root.addView(text)
        return root
    }

    private fun load() {
        val raw = assets.open("content/ruqya.json").use { it.readBytes() }
        val doc = JSONObject(String(raw, Charsets.UTF_8))
        note = doc.optString("note")
        val list = ArrayList<Item>()
        val array = doc.optJSONArray("items") ?: return
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val groups = ArrayList<String>()
            val g = o.optJSONArray("groups")
            if (g != null) for (k in 0 until g.length()) groups.add(g.optString(k))
            list.add(
                Item(
                    id = o.optString("id", i.toString()),
                    title = o.optString("title").takeIf { it.isNotBlank() },
                    text = o.optString("text"),
                    reference = o.optString("reference"),
                    repeats = o.optString("repeats").takeIf { it.isNotBlank() },
                    groups = groups,
                    count = o.optInt("count", 0)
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

        // بلاغ محمد (٢ يناير): الشروط التلاتة اللي أهل العلم اتفقوا عليها، وحديث «لا بأس بالرقى
        // ما لم يكن فيه شرك» — سطر ثابت فوق القائمة، مش جوه بند.
        val rules = LinearLayout(this)
        rules.orientation = LinearLayout.VERTICAL
        rules.setPadding(dp(16f), dp(10f), dp(16f), dp(10f))
        val rulesBg = android.graphics.drawable.GradientDrawable()
        rulesBg.cornerRadius = dp(14f).toFloat()
        rulesBg.setColor(palette.card)
        rulesBg.setStroke(dp(1f), palette.gold)
        rules.background = rulesBg

        val rulesText = TextView(this)
        rulesText.text = getString(R.string.ruqya_conditions)
        rulesText.setTextColor(palette.text)
        rulesText.textSize = 12f
        rulesText.textDirection = View.TEXT_DIRECTION_RTL
        Fonts.body(rulesText, this)
        rules.addView(rulesText)

        val rulesHadith = TextView(this)
        rulesHadith.text = getString(R.string.ruqya_conditions_hadith)
        rulesHadith.setTextColor(palette.gold)
        rulesHadith.textSize = 12f
        rulesHadith.textDirection = View.TEXT_DIRECTION_RTL
        rulesHadith.setPadding(0, dp(6f), 0, 0)
        Fonts.headline(rulesHadith, this)
        rules.addView(rulesHadith)

        val rulesParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        rulesParams.setMargins(dp(16f), 0, dp(16f), dp(10f))
        root.addView(rules, rulesParams)

        // البحث داخل الرقية: بالكلام أو باسم المصدر.
        val search = android.widget.EditText(this)
        search.hint = getString(R.string.ruqya_search_hint)
        search.setTextColor(palette.text)
        search.setHintTextColor(palette.muted)
        search.textSize = 14f
        search.textDirection = View.TEXT_DIRECTION_RTL
        search.setSingleLine(true)
        search.setPadding(dp(14f), dp(8f), dp(14f), dp(8f))
        val searchBg = android.graphics.drawable.GradientDrawable()
        searchBg.cornerRadius = dp(14f).toFloat()
        searchBg.setColor(palette.card)
        searchBg.setStroke(dp(1f), palette.muted)
        search.background = searchBg
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) {
                query = s?.toString().orEmpty()
                (list.adapter as? Adapter)?.refresh()
            }

            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        val searchParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        searchParams.setMargins(dp(16f), 0, dp(16f), dp(8f))
        root.addView(search, searchParams)

        // بلاغ محمد (٢ يناير): البنود متقسّمة على الحاجة — العين، السحر، المرض، الألم، الخوف،
        // وعام لكل بند الحديث نفسه ما حددش له حاجة.
        chips = LinearLayout(this)
        chips.orientation = LinearLayout.HORIZONTAL
        chips.setPadding(dp(14f), 0, dp(14f), dp(8f))
        chipsScroll = HorizontalScrollView(this)
        chipsScroll.isHorizontalScrollBarEnabled = false
        chipsScroll.addView(chips)
        root.addView(chipsScroll)
        buildChips()

        list = ListView(this)
        list.divider = null
        list.dividerHeight = dp(6f).toInt()
        list.setPadding(dp(16f), 0, dp(16f), dp(12f))
        list.clipToPadding = false
        list.adapter = Adapter()
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        selfButton = TextView(this)
        selfButton.text = getString(R.string.ruqya_self)
        selfButton.gravity = Gravity.CENTER
        selfButton.setTextColor(palette.bg)
        selfButton.textSize = 16f
        selfButton.setPadding(0, dp(14f), 0, dp(14f))
        val bg = android.graphics.drawable.GradientDrawable()
        bg.cornerRadius = dp(16f).toFloat()
        bg.setColor(palette.gold)
        selfButton.background = bg
        Fonts.headline(selfButton, this)
        selfButton.setOnClickListener { startWalk() }
        val selfParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        selfParams.setMargins(dp(16f), 0, dp(16f), dp(16f))
        root.addView(selfButton, selfParams)

        walkPanel = buildWalk()
        walkPanel.visibility = View.GONE
        root.addView(walkPanel, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        return root
    }

    private fun groupLabel(key: String): String = when (key) {
        ALL -> getString(R.string.ruqya_group_all)
        FAVOURITES -> getString(R.string.ruqya_group_favourites)
        "general" -> getString(R.string.ruqya_group_general)
        "eye" -> getString(R.string.ruqya_group_eye)
        "sihr" -> getString(R.string.ruqya_group_sihr)
        "illness" -> getString(R.string.ruqya_group_illness)
        "pain" -> getString(R.string.ruqya_group_pain)
        "fear" -> getString(R.string.ruqya_group_fear)
        else -> key
    }

    private fun buildChips() {
        chips.removeAllViews()
        for (key in GROUPS) {
            val chip = TextView(this)
            chip.text = groupLabel(key)
            chip.textSize = 13f
            chip.setPadding(dp(14f), dp(8f), dp(14f), dp(8f))
            val bg = android.graphics.drawable.GradientDrawable()
            bg.cornerRadius = dp(14f).toFloat()
            bg.setStroke(dp(1f), palette.gold)
            bg.setColor(if (key == group) palette.gold else palette.card)
            chip.background = bg
            chip.setTextColor(if (key == group) palette.bg else palette.text)
            Fonts.headline(chip, this)
            chip.setOnClickListener {
                if (group != key) {
                    group = key
                    buildChips()
                    (list.adapter as Adapter).refresh()
                }
            }
            val params = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.setMargins(0, 0, dp(8f), 0)
            chips.addView(chip, params)
        }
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

        // نجمة المفضلة: بتتخزن بالمعرّف الثابت للبند، فتفضل بعد ما تقفل التطبيق.
        val star = action(if (isFavourite(item)) "★" else "☆") {
            toggleFavourite(item)
            (list.adapter as? Adapter)?.refresh()
        }
        star.contentDescription = getString(R.string.ruqya_fav)
        foot.addView(star)

        // بند «شارك أو انسخ البند» — كل بند لوحده، بنصه ومصدره.
        val copy = action(getString(R.string.ruqya_copy)) {
            val clip = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clip.setPrimaryClip(ClipData.newPlainText(item.reference, shareText(item)))
            Toast.makeText(this, R.string.ruqya_copied, Toast.LENGTH_SHORT).show()
        }
        foot.addView(copy)

        val share = action(getString(R.string.ruqya_share)) {
            val send = Intent(Intent.ACTION_SEND)
            send.type = "text/plain"
            send.putExtra(Intent.EXTRA_TEXT, shareText(item))
            runCatching { startActivity(Intent.createChooser(send, getString(R.string.ruqya_share))) }
        }
        foot.addView(share)

        card.addView(foot)
        return card
    }

    private fun action(label: String, onClick: () -> Unit): TextView {
        val view = TextView(this)
        view.text = label
        view.setTextColor(palette.gold)
        view.textSize = 12f
        view.setPadding(dp(10f), dp(2f), dp(10f), dp(2f))
        Fonts.headline(view, this)
        view.setOnClickListener { onClick() }
        return view
    }

    private fun isFavourite(item: Item): Boolean =
        favourites.getStringSet(KEY_FAVOURITES, emptySet())?.contains(item.id) == true

    private fun toggleFavourite(item: Item) {
        val current = favourites.getStringSet(KEY_FAVOURITES, emptySet())?.toMutableSet()
            ?: mutableSetOf()
        if (!current.add(item.id)) current.remove(item.id)
        favourites.edit().putStringSet(KEY_FAVOURITES, current).apply()
    }

    private fun shareText(item: Item): String {
        val builder = StringBuilder()
        if (item.title != null) builder.append(item.title).append("\n\n")
        builder.append(item.text).append("\n\n").append(item.reference)
        return builder.toString()
    }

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

    /** «ارقِ نفسك»: the items one by one, with the count the source gives. */
    private fun buildWalk(): LinearLayout {
        val panel = LinearLayout(this)
        panel.orientation = LinearLayout.VERTICAL
        panel.setPadding(dp(16f), 0, dp(16f), dp(16f))

        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(dp(16f), dp(14f), dp(16f), dp(14f))
        val bg = android.graphics.drawable.GradientDrawable()
        bg.cornerRadius = dp(16f).toFloat()
        bg.setColor(palette.card)
        card.background = bg
        card.setOnClickListener { tick() }

        walkTitle = TextView(this)
        walkTitle.setTextColor(palette.gold)
        walkTitle.textSize = 15f
        Fonts.headline(walkTitle, this)
        card.addView(walkTitle)

        walkBody = TextView(this)
        walkBody.setTextColor(palette.text)
        walkBody.textSize = 19f
        walkBody.textDirection = View.TEXT_DIRECTION_RTL
        Fonts.body(walkBody, this)
        walkBody.setLineSpacing(dp(6f).toFloat(), 1f)
        walkBody.setPadding(0, dp(8f), 0, 0)
        card.addView(walkBody)

        val foot = LinearLayout(this)
        foot.orientation = LinearLayout.HORIZONTAL
        foot.gravity = Gravity.CENTER_VERTICAL
        foot.setPadding(0, dp(10f), 0, 0)

        walkRef = TextView(this)
        walkRef.setTextColor(palette.muted)
        walkRef.textSize = 12f
        Fonts.body(walkRef, this)
        foot.addView(walkRef, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        walkCount = TextView(this)
        walkCount.setTextColor(palette.gold)
        walkCount.textSize = 15f
        Fonts.headline(walkCount, this)
        foot.addView(walkCount)
        card.addView(foot)

        panel.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.setPadding(0, dp(12f), 0, 0)

        val prev = action(getString(R.string.ruqya_prev)) { step(-1) }
        val next = action(getString(R.string.ruqya_next)) { step(1) }
        val stop = action(getString(R.string.ruqya_stop)) { stopWalk() }
        prev.textSize = 15f
        next.textSize = 15f
        stop.textSize = 15f
        prev.setPadding(dp(18f), dp(10f), dp(18f), dp(10f))
        next.setPadding(dp(18f), dp(10f), dp(18f), dp(10f))
        stop.setPadding(dp(18f), dp(10f), dp(18f), dp(10f))
        row.addView(prev)
        row.addView(next)
        row.addView(stop, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        (stop.layoutParams as LinearLayout.LayoutParams).gravity = Gravity.END
        panel.addView(row)
        return panel
    }

    private fun startWalk() {
        if (shown.isEmpty()) return
        walkIndex = 0
        walkDone = 0
        list.visibility = View.GONE
        chipsScroll.visibility = View.GONE
        selfButton.visibility = View.GONE
        walkPanel.visibility = View.VISIBLE
        showWalk()
    }

    private fun stopWalk() {
        walkPanel.visibility = View.GONE
        list.visibility = View.VISIBLE
        chipsScroll.visibility = View.VISIBLE
        selfButton.visibility = View.VISIBLE
    }

    private fun step(delta: Int) {
        val size = shown.size
        if (size == 0) return
        walkIndex = (walkIndex + delta).coerceIn(0, size - 1)
        walkDone = 0
        showWalk()
    }

    private fun tick() {
        val item = shown.getOrNull(walkIndex) ?: return
        if (item.count <= 1) return
        walkDone = if (walkDone >= item.count) 0 else walkDone + 1
        showWalk()
    }

    private fun showWalk() {
        val item = shown.getOrNull(walkIndex) ?: return
        walkTitle.text = item.title ?: getString(R.string.ruqya_title)
        walkTitle.visibility = if (item.title != null) View.VISIBLE else View.GONE
        walkBody.text = marked(item.text)
        walkRef.text = item.reference
        walkCount.text = if (item.count > 1) {
            getString(R.string.ruqya_walk_count, Digits.of(walkDone), Digits.of(item.count))
        } else {
            item.repeats.orEmpty()
        }
    }

    private inner class Adapter : BaseAdapter() {
        override fun getCount(): Int = shown.size + 1

        override fun getItem(position: Int): Any = position

        override fun getItemId(position: Int): Long = position.toLong()

        fun refresh() {
            notifyDataSetChanged()
        }

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val current = shown
            return if (position >= current.size) noteCard() else card(current[position])
        }
    }

    private companion object {
        const val ALL = "all"
        const val KEY_FAVOURITES = "ids"
        // بند ٤ (مراجعة 3.0.66): النجمة كانت بتتخزن ومفيش مكان يعرضها. «المفضلة» بقت شريحة
        // في نفس الصف، بتقرا الـids المحفوظة في ruqya_favourites.
        const val FAVOURITES = "favourites"
        val GROUPS = listOf(ALL, FAVOURITES, "general", "eye", "sihr", "illness", "pain", "fear")
    }
}
