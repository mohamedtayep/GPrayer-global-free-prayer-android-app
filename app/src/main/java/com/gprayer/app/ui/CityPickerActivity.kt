package com.gprayer.app.ui

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.CalcMethod
import com.gprayer.app.core.CityLookup
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TimesRepository
import com.gprayer.app.notify.PrayerAlarmScheduler
import com.gprayer.app.widget.PrayerWidgetProvider
import java.util.Locale

/**
 * SPEC: the first-run screen for a reader who declined the location permission. One search
 * field for a city or a country, and a default that is already picked so the screen is never
 * empty: the place nearest the country's own centre. Whatever is picked here is a manual
 * choice and outranks any later automatic fix.
 */
class CityPickerActivity : BaseActivity() {

    /** SPEC: the user's decision (19 Dec) - the place picker is a full screen, no bottom bar. */
    override val showsBottomNav: Boolean get() = false

    private lateinit var palette: Palette
    private lateinit var results: LinearLayout
    private lateinit var hint: TextView
    private lateinit var typed: TextView
    private var countries: List<Pair<String, String>> = emptyList()
    private var save: android.widget.CheckBox? = null
    private var pending: Hit? = null

    private data class Hit(val name: String, val lat: Double, val lon: Double, val country: String)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.of(this)
        applyPaletteToStatusBar()

        val density = resources.displayMetrics.density
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.bg)
            setPadding((20 * density).toInt(), (28 * density).toInt(), (20 * density).toInt(), (16 * density).toInt())
        }

        val title = TextView(this).apply {
            text = getString(R.string.pick_city_title)
            textSize = 20f
            setTextColor(palette.text)
        }
        Fonts.headline(title, this)
        root.addView(title)

        val sub = TextView(this).apply {
            text = getString(R.string.pick_city_sub)
            textSize = 13.5f
            setTextColor(palette.muted)
            setPadding(0, (8 * density).toInt(), 0, (14 * density).toInt())
        }
        Fonts.body(sub, this)
        root.addView(sub)

        val input = EditText(this).apply {
            hint = getString(R.string.pick_city_hint)
            textSize = 15f
            setSingleLine(true)
            setTextColor(palette.text)
            setHintTextColor(palette.muted)
            inputType = android.text.InputType.TYPE_CLASS_TEXT
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
        }
        root.addView(input)

        // The typed query is echoed here as well: whatever the input field does with a long
        // Arabic name, the reader can always see what the search is looking for.
        typed = TextView(this).apply {
            textSize = 14f
            setTextColor(palette.gold)
            setPadding(0, (8 * density).toInt(), 0, 0)
            visibility = View.GONE
        }
        Fonts.body(typed, this)
        root.addView(typed)

        hint = TextView(this).apply {
            text = getString(R.string.pick_city_examples)
            textSize = 13f
            setTextColor(palette.muted)
            setPadding(0, (12 * density).toInt(), 0, 0)
        }
        Fonts.body(hint, this)
        root.addView(hint)

        results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply {
            addView(results)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        root.addView(scroll)

        // SPEC: the user's decision (19 Dec) - a tick at the bottom of the page saves the place.
        // Tapping a row only picks it, so a stray tap cannot move the prayer times by itself.
        save = android.widget.CheckBox(this).apply {
            text = getString(R.string.pick_city_save)
            textSize = 15f
            setTextColor(palette.text)
            buttonTintList = android.content.res.ColorStateList.valueOf(palette.gold)
            isEnabled = false
            setPadding(0, (12 * density).toInt(), 0, 0)
            Fonts.body(this, this@CityPickerActivity, isBold = true)
            setOnCheckedChangeListener { _, checked ->
                val hit = pending ?: return@setOnCheckedChangeListener
                if (checked) choose(hit.name, hit.lat, hit.lon, hit.country)
            }
        }
        root.addView(save)
        setContentView(root)

        countries = countryList()

        show("")
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = show(s?.toString().orEmpty())
        })
    }

    /** Every country in the place table, with its Arabic display name. */
    private fun countryList(): List<Pair<String, String>> =
        CityLookup.countries(this).map { it to countryName(it) }

    /** SPEC: the reader never sees a two-letter code — «الجزائر», not «DZ». */
    private fun countryName(cc: String): String = try {
        val tag = com.gprayer.app.core.LocaleHelper.tag()
        Locale(tag, cc).getDisplayCountry(Locale.forLanguageTag(tag)).ifBlank { cc }
    } catch (e: RuntimeException) {
        cc
    }

    private fun show(query: String) {
        results.removeAllViews()
        val q = query.trim()
        if (q.isEmpty()) {
            typed.visibility = View.GONE
        } else {
            typed.text = getString(R.string.pick_city_typed, q)
            typed.visibility = View.VISIBLE
        }
        if (q.length < 2) {
            hint.visibility = View.VISIBLE
            // Nothing typed yet: offer the country of the current default so there is always
            // one tap that settles the screen.
            addHeader(getString(R.string.pick_city_suggested))
            CityLookup.countryDefault(this, Prefs.countryCodeOrDefault())?.let { addRow(it.name, it.gov, it.lat, it.lon, it.country) }
            return
        }
        hint.visibility = View.GONE

        val countries = countries.filter { it.second.contains(q) || it.first.equals(q, true) }
        if (countries.isNotEmpty()) {
            addHeader(getString(R.string.pick_city_country_default))
            for ((cc, name) in countries.take(3)) {
                val hit = CityLookup.countryDefault(this, cc) ?: continue
                addRow(hit.name, name, hit.lat, hit.lon, hit.country)
            }
        }

        // SPEC: the reader's own country comes first, so «المنصورة» gives الدقهلية at the top
        // instead of a same-named town on another continent.
        val home = Prefs.countryCodeOrDefault()
        val hits = CityLookup.search(this, q, 60)
            .sortedByDescending { if (it.country == home) 1 else 0 }
            // SPEC: one row per place — the table can carry the same name twice.
            .distinctBy { it.name + "|" + it.country }
            .take(30)
        if (hits.isNotEmpty()) {
            addHeader(getString(R.string.pick_city_results))
            for (hit in hits) {
                addRow(hit.name, hit.gov.ifBlank { countryName(hit.country) }, hit.lat, hit.lon, hit.country)
            }
        }
        if (countries.isEmpty() && hits.isEmpty()) {
            // SPEC: no empty state — a query with no match still offers the country default.
            val hit = CityLookup.countryDefault(this, Prefs.countryCodeOrDefault())
            addHeader(getString(R.string.pick_city_fallback))
            if (hit != null) addRow(hit.name, hit.gov, hit.lat, hit.lon, hit.country)
        }
    }

    private fun addHeader(text: String) {
        val density = resources.displayMetrics.density
        val tv = TextView(this).apply {
            this.text = text
            textSize = 12.5f
            setTextColor(palette.gold)
            setPadding(0, (14 * density).toInt(), 0, (4 * density).toInt())
        }
        Fonts.body(tv, this, isBold = true)
        results.addView(tv)
    }

    private fun addRow(name: String, secondary: String, lat: Double, lon: Double, country: String) {
        val density = resources.displayMetrics.density
        // SPEC: the same word twice is noise - «القاهرة», never «القاهرة · القاهرة».
        val second = if (secondary == name) "" else secondary
        val row = TextView(this).apply {
            text = if (second.isBlank()) name else "$name · $second"
            textSize = 15f
            setTextColor(palette.text)
            setPadding(0, (12 * density).toInt(), 0, (12 * density).toInt())
        }
        Fonts.body(row, this)
        row.setOnClickListener {
            pending = Hit(name, lat, lon, country)
            save?.isEnabled = true
            save?.isChecked = false
            row.setTextColor(palette.gold)
        }
        results.addView(row)
    }

    private fun choose(name: String, lat: Double, lon: Double, country: String) {
        Prefs.lat = lat
        Prefs.lon = lon
        Prefs.city = name
        // SPEC: a hand-picked city wins and is never overwritten by a later fix.
        Prefs.cityManual = true
        Prefs.hasLocation = false
        CalcMethod.applyForPlace(this, lat, lon)
        TimesRepository.resetCache()
        PrayerAlarmScheduler.reschedule(this)
        PrayerWidgetProvider.refreshAll(this)
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
