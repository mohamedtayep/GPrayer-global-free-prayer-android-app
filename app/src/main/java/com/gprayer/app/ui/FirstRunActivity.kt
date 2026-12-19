package com.gprayer.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.app.ActivityCompat
import com.gprayer.app.R
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.LocationHelper
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.notify.NotificationHelper

/**
 * SPEC: the first run is six short steps, one idea each, and it remembers where it stopped.
 *
 * Language, then place, then how the times are worked out, then the permissions the app really
 * needs, then the adhan itself, then the look. Every step is drawn instantly: nothing here reads
 * a pack, a table or the network.
 */
class FirstRunActivity : BaseActivity() {

    private companion object {
        const val STEP_LANGUAGE = 0
        const val STEP_PLACE = 1
        const val STEP_METHOD = 2
        const val STEP_PERMISSIONS = 3
        const val STEP_ADHAN = 4
        const val STEP_LOOK = 5
        const val STEP_COUNT = 6
        const val REQ_LOCATION = 41
        const val REQ_NOTIFICATIONS = 42
    }

    private lateinit var palette: Palette
    private lateinit var body: LinearLayout
    private lateinit var title: TextView
    private lateinit var sub: TextView
    private lateinit var next: TextView

    private var step = STEP_LANGUAGE

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        step = Prefs.onboardingStep.coerceIn(0, STEP_COUNT - 1)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.bg)
            setPadding(dp(22f), dp(28f), dp(22f), dp(16f))
        }
        title = TextView(this).apply {
            textSize = 24f
            setTextColor(palette.text)
            Fonts.headline(this, this@FirstRunActivity)
        }
        sub = TextView(this).apply {
            textSize = 14f
            setTextColor(palette.muted)
            setPadding(0, dp(6f), 0, dp(18f))
            Fonts.body(this, this@FirstRunActivity)
        }
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        next = TextView(this).apply {
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(palette.card)
            setPadding(0, dp(15f), 0, dp(15f))
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(16f).toFloat()
                setColor(palette.gold)
            }
            isClickable = true
            Fonts.body(this, this@FirstRunActivity, isBold = true)
            setOnClickListener { advance() }
        }
        root.addView(title)
        root.addView(sub)
        root.addView(ScrollView(this).apply { addView(body) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(next, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12f) })
        setContentView(root)
        render()
    }

    // ---------------------------------------------------------------- steps

    private fun render() {
        body.removeAllViews()
        when (step) {
            STEP_LANGUAGE -> languageStep()
            STEP_PLACE -> placeStep()
            STEP_METHOD -> methodStep()
            STEP_PERMISSIONS -> permissionsStep()
            STEP_ADHAN -> adhanStep()
            else -> lookStep()
        }
        title.text = getString(
            when (step) {
                STEP_LANGUAGE -> R.string.first_run_language_title
                STEP_PLACE -> R.string.first_run_place_title
                STEP_METHOD -> R.string.first_run_method_title
                STEP_PERMISSIONS -> R.string.first_run_permissions_title
                STEP_ADHAN -> R.string.first_run_adhan_title
                else -> R.string.first_run_look_title
            }
        )
        sub.text = getString(
            when (step) {
                STEP_LANGUAGE -> R.string.first_run_language_sub
                STEP_PLACE -> R.string.first_run_place_sub
                STEP_METHOD -> R.string.first_run_method_sub
                STEP_PERMISSIONS -> R.string.first_run_permissions_sub
                STEP_ADHAN -> R.string.first_run_adhan_sub
                else -> R.string.first_run_look_sub
            }
        )
        // SPEC: the last step confirms with a tick, not a word - the reader has just chosen a
        // language and the button must not be in a language they may not read yet.
        if (step == STEP_COUNT - 1) {
            next.text = "\u2713"
            next.textSize = 22f
            next.contentDescription = getString(R.string.first_run_done)
        } else {
            next.text = getString(R.string.first_run_next)
            next.textSize = 16f
            next.contentDescription = getString(R.string.first_run_next)
        }
    }

    private fun languageStep() {
        for ((tag, label) in LANGUAGES) {
            body.addView(choice(label, Prefs.language == tag) {
                Prefs.language = tag
                NotificationHelper.ensureChannels(this)
                recreate()
            })
        }
    }

    private fun placeStep() {
        body.addView(note(getString(R.string.first_run_place_current, Prefs.city.ifBlank { getString(R.string.city_unknown) })))
        body.addView(choice(getString(R.string.first_run_place_gps), false) { askLocation() })
        body.addView(choice(getString(R.string.first_run_place_keep), false) {
            step = STEP_METHOD
            saveStep()
        })
    }

    private fun methodStep() {
        for (method in com.gprayer.app.core.CalcMethod.values()) {
            body.addView(choice(getString(method.labelRes), Prefs.method == method) {
                Prefs.method = method
                Prefs.methodPickedByHand = true
                render()
            })
        }
        body.addView(note(getString(R.string.first_run_method_note)))
    }

    private fun permissionsStep() {
        val location = LocationHelper.hasPermission(this)
        body.addView(choice(
            getString(R.string.first_run_perm_location) + " · " + getString(if (location) R.string.on else R.string.off),
            false
        ) { askLocation() })
        val notifications = NotificationHelper.canNotify(this)
        body.addView(choice(
            getString(R.string.first_run_perm_notifications) + " · " + getString(if (notifications) R.string.on else R.string.off),
            false
        ) { askNotifications() })
        body.addView(note(getString(R.string.first_run_perm_note)))
    }

    /**
     * SPEC: an adhan app asks how the adhan sounds, not whether to have one. The adhan is on
     * here; switching it off is a settings decision for later, not a first-run question.
     */
    private fun adhanStep() {
        Prefs.adhanEnabled = true
        val current = Prefs.adhanSound
        for (sound in listOf(
            com.gprayer.app.core.AdhanSound.Bundled(1) to R.string.adhan_sound_1,
            com.gprayer.app.core.AdhanSound.Bundled(2) to R.string.adhan_sound_mecca
        )) {
            body.addView(choice(getString(sound.second), current == sound.first) {
                Prefs.adhanSound = sound.first
                render()
            })
        }
        body.addView(choice(getString(R.string.iqama_title), false) {
            startActivity(android.content.Intent(this, com.gprayer.app.ui.IqamaActivity::class.java))
        })
        body.addView(choice(
            getString(R.string.first_run_adhan_pre, com.gprayer.app.core.Digits.of(Prefs.preAlertMinutes)),
            false
        ) { pickPreAlert() })
    }

    private fun lookStep() {
        for ((value, label) in listOf(
            "system" to R.string.first_run_look_system,
            "day" to R.string.first_run_look_day,
            "night" to R.string.first_run_look_night
        )) {
            body.addView(choice(getString(label), Prefs.themeMode == value) {
                Prefs.themeMode = value
                Prefs.nightTheme = when (value) {
                    "night" -> true
                    "day" -> false
                    else -> resources.configuration.uiMode and
                        android.content.res.Configuration.UI_MODE_NIGHT_MASK ==
                        android.content.res.Configuration.UI_MODE_NIGHT_YES
                }
                recreate()
            })
        }
    }

    // ---------------------------------------------------------------- actions

    private fun advance() {
        if (step < STEP_COUNT - 1) {
            step++
            saveStep()
            render()
            return
        }
        Prefs.onboardingStep = STEP_COUNT
        Prefs.onboarded = true
        Prefs.firstRunDone = true
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    private fun saveStep() {
        Prefs.onboardingStep = step
    }

    private fun askLocation() {
        if (!LocationHelper.hasPermission(this)) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                REQ_LOCATION
            )
            return
        }
        LocationHelper.requestOnce(this, 12000) { location ->
            if (location == null) {
                render()
                return@requestOnce
            }
            Thread {
                val name = com.gprayer.app.core.CityLookup.nearest(this, location.latitude, location.longitude)
                if (!name.isNullOrBlank()) {
                    Prefs.city = name
                    Prefs.lat = location.latitude
                    Prefs.lon = location.longitude
                    Prefs.hasLocation = true
                    com.gprayer.app.core.CalcMethod.applyForPlace(this, location.latitude, location.longitude)
                    com.gprayer.app.core.TimesRepository.resetCache()
                }
                runOnUiThread { if (!isFinishing) render() }
            }.apply { isDaemon = true }.start()
        }
    }

    private fun askNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFICATIONS)
            return
        }
        NotificationHelper.ensureChannels(this)
        render()
    }

    private fun pickPreAlert() {
        val values = intArrayOf(0, 5, 10, 15, 20, 30)
        val labels = values.map { com.gprayer.app.core.Digits.of(it) }.toTypedArray()
        android.app.AlertDialog.Builder(this)
            .setTitle(R.string.first_run_adhan_pre)
            .setItems(labels) { _, which ->
                Prefs.preAlertMinutes = values[which]
                render()
            }
            .show()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        render()
    }

    // ---------------------------------------------------------------- pieces

    private fun choice(label: String, selected: Boolean, onTap: () -> Unit): View {
        val view = TextView(this).apply {
            text = label
            textSize = 15.5f
            setPadding(dp(16f), dp(14f), dp(16f), dp(14f))
            setTextColor(if (selected) palette.card else palette.text)
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(14f).toFloat()
                setColor(if (selected) palette.gold else palette.card)
                setStroke(dp(1f), palette.stroke)
                // SPEC: the gap between two cards lives on the card itself, so its caller adds
                // it once. The card must never add itself as well - a view cannot have two
                // parents, and that is what closed the app on a fresh install.
            }
            isClickable = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8f) }
            Fonts.body(this, this@FirstRunActivity, isBold = selected)
            setOnClickListener { onTap() }
        }
        return view
    }

    private fun note(text: String): View = TextView(this).apply {
        this.text = text
        textSize = 12.5f
        setTextColor(palette.muted)
        setPadding(0, dp(4f), 0, dp(12f))
        Fonts.body(this, this@FirstRunActivity)
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    private val LANGUAGES = listOf(
        "ar" to "العربية",
        "en" to "English",
        "fr" to "Français",
        "tr" to "Türkçe",
        "id" to "Bahasa Indonesia",
        "ur" to "اردو",
        "es" to "Español",
        "ru" to "Русский"
    )
}
