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
        const val REQ_TONE = 43
    }

    private lateinit var palette: Palette
    private lateinit var body: LinearLayout
    private lateinit var title: TextView
    private lateinit var sub: TextView
    private lateinit var next: TextView

    private var step = STEP_LANGUAGE
    private var sample: android.media.MediaPlayer? = null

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
            gravity = Gravity.CENTER
            setTextColor(palette.text)
            Fonts.headline(this, this@FirstRunActivity)
        }
        sub = TextView(this).apply {
            textSize = 14f
            gravity = Gravity.CENTER_HORIZONTAL
            setTextColor(palette.muted)
            setPadding(0, dp(6f), 0, dp(18f))
            Fonts.body(this, this@FirstRunActivity)
        }
        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // SPEC: a short step sits in the middle of the screen instead of hugging the top.
            gravity = Gravity.CENTER_VERTICAL
        }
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
        // SPEC: the user's decision (19 Dec) - the step's words sit in the middle of the page.
        // The title and the line under it travel with the body, so a short step centres as one
        // block instead of leaving the heading at the top and the choice in the middle.
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10f), 0, dp(10f))
        }
        column.addView(title)
        column.addView(sub)
        column.addView(body)
        root.addView(ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            isVerticalFadingEdgeEnabled = true
            setFadingEdgeLength(dp(28f).toInt())
            addView(column, android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        },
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
                STEP_LANGUAGE -> R.string.first_run_welcome_title
                STEP_PLACE -> R.string.first_run_place_title
                STEP_METHOD -> R.string.first_run_method_title
                STEP_PERMISSIONS -> R.string.first_run_permissions_title
                STEP_ADHAN -> R.string.first_run_adhan_title
                else -> R.string.first_run_look_title
            }
        )
        sub.text = getString(
            when (step) {
                STEP_LANGUAGE -> R.string.first_run_welcome_sub
                STEP_PLACE -> R.string.first_run_place_sub
                STEP_METHOD -> R.string.first_run_method_sub
                STEP_PERMISSIONS -> R.string.first_run_permissions_sub
                STEP_ADHAN -> R.string.first_run_adhan_sub
                else -> R.string.first_run_look_sub
            }
        )
        // SPEC: a step confirms with a tick, never with a word - the reader has just chosen a
        // language and must not meet a button in a language they may not read. The very last
        // step says "تم" and opens the app.
        if (step == STEP_COUNT - 1) {
            next.text = getString(R.string.first_run_done)
            next.textSize = 16f
        } else {
            next.text = "\u2713"
            next.textSize = 22f
        }
        next.contentDescription = if (step == STEP_COUNT - 1) {
            getString(R.string.first_run_done)
        } else {
            getString(R.string.first_run_next)
        }
    }

    /**
     * SPEC: the first screen greets, and the language sits behind one globe button - the reader
     * chooses a language without being handed a list of words they may not read.
     */
    private fun languageStep() {
        val globe = android.widget.ImageButton(this).apply {
            setImageResource(R.drawable.ic_reader_globe)
            setColorFilter(palette.gold)
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(28f).toFloat()
                setColor(palette.card)
                setStroke(dp(1f), palette.stroke)
            }
            contentDescription = getString(R.string.first_run_language_title)
            layoutParams = LinearLayout.LayoutParams(dp(56f), dp(56f)).apply {
                topMargin = dp(8f)
                bottomMargin = dp(10f)
                gravity = Gravity.CENTER_HORIZONTAL
            }
            setOnClickListener { pickLanguage() }
        }
        body.addView(globe)
        // SPEC: the user's decision (19 Dec) - the word under the icon is «اللغة» alone.
        val shown = TextView(this).apply {
            text = getString(R.string.first_run_language_title)
            textSize = 15f
            gravity = Gravity.CENTER
            setTextColor(palette.text)
            Fonts.body(this, this@FirstRunActivity)
        }
        body.addView(shown)
    }

    /** The list behind the globe: the languages whose interface ships inside the app. */
    private fun pickLanguage() {
        val tags = LANGUAGES.map { it.first }.toTypedArray()
        val labels = LANGUAGES.map { it.second }.toTypedArray()
        val dialog = android.app.AlertDialog.Builder(this)
            .setTitle(R.string.first_run_language_title)
            .setItems(labels) { _, which ->
                Prefs.language = tags[which]
                com.gprayer.app.core.TranslationRepository.followLanguage(this)
                NotificationHelper.ensureChannels(this)
                recreate()
            }
            .create()
        dialog.show()
        dialog.window?.setLayout(dp(240f), ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun placeStep() {
        // SPEC: the user's decision (19 Dec) - a place pin on the place page, not a globe.
        body.addView(android.widget.ImageButton(this).apply {
            setImageResource(R.drawable.ic_place_pin)
            setColorFilter(palette.gold)
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(28f).toFloat()
                setColor(palette.card)
                setStroke(dp(1f), palette.stroke)
            }
            contentDescription = getString(R.string.first_run_place_title)
            layoutParams = LinearLayout.LayoutParams(dp(56f), dp(56f)).apply {
                topMargin = dp(4f)
                bottomMargin = dp(10f)
                gravity = Gravity.CENTER_HORIZONTAL
            }
        })
        body.addView(note(getString(R.string.first_run_place_current, com.gprayer.app.core.CityLookup.displayName(this, Prefs.city).ifBlank { getString(R.string.city_unknown) })))
        body.addView(choice(getString(R.string.first_run_place_gps), false) { askLocation() })
        body.addView(choice(getString(R.string.first_run_place_search), false) {
            startActivity(android.content.Intent(this, com.gprayer.app.ui.CityPickerActivity::class.java))
        })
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
        // SPEC: the user's decision (19 Dec) - a tap on a permission row changes it: asked for
        // while it is off, and sent to the system's own page while it is on, because only the
        // system may take a permission away.
        body.addView(choice(
            getString(R.string.first_run_perm_location) + " · " + getString(if (location) R.string.on else R.string.off),
            location
        ) { if (location) openAppSettings() else askLocation() })
        val notifications = NotificationHelper.canNotify(this)
        body.addView(choice(
            getString(R.string.first_run_perm_notifications) + " · " + getString(if (notifications) R.string.on else R.string.off),
            notifications
        ) { if (notifications) openAppSettings() else askNotifications() })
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
        body.addView(choice(getString(R.string.first_run_adhan_preview), false) { playSample() })
        body.addView(choice(getString(R.string.adhan_sound_device), current is com.gprayer.app.core.AdhanSound.DeviceFile) {
            pickDeviceTone()
        })
        // SPEC: the row must always show what is set - a number of minutes, or that it is off.
        val preMinutes = Prefs.preAlertMinutes
        val preLabel = if (preMinutes <= 0) {
            getString(R.string.pre_alert_off)
        } else {
            getString(R.string.pre_alert_minutes, preMinutes)
        }
        body.addView(choice(getString(R.string.pre_alert_row) + ": " + preLabel, false) { pickPreAlert() })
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

    /** SPEC: hear the tone before choosing it - a preview, never a surprise at prayer time. */
    private fun playSample() {
        val sound = Prefs.adhanSound
        val resId = when (sound) {
            is com.gprayer.app.core.AdhanSound.Bundled -> com.gprayer.app.core.AdhanSound.resId(sound.id)
            is com.gprayer.app.core.AdhanSound.DeviceFile -> {
                playUri(android.net.Uri.parse(sound.uri))
                return
            }
            else -> return
        }
        try {
            sample?.release()
            sample = android.media.MediaPlayer.create(this, resId)?.apply {
                setOnCompletionListener { it.release(); sample = null }
                start()
            }
        } catch (e: Exception) {
            // A missing sample never blocks the first run.
        }
    }

    private fun playUri(uri: android.net.Uri) {
        try {
            sample?.release()
            sample = android.media.MediaPlayer().apply {
                setDataSource(this@FirstRunActivity, uri)
                setOnPreparedListener { it.start() }
                setOnCompletionListener { it.release(); sample = null }
                prepareAsync()
            }
        } catch (e: Exception) {
            // An unreadable file is reported by the settings row, not here.
        }
    }

    /** SPEC: a tone already on the phone, kept across restarts, falling back if it disappears. */
    private fun pickDeviceTone() {
        val current = (Prefs.adhanSound as? com.gprayer.app.core.AdhanSound.DeviceFile)
            ?.uri?.let { android.net.Uri.parse(it) }
        val intent = android.content.Intent(android.media.RingtoneManager.ACTION_RINGTONE_PICKER).apply {
            putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TYPE, android.media.RingtoneManager.TYPE_ALARM)
            putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TITLE, getString(R.string.adhan_sound_device))
            putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, current)
        }
        try {
            startActivityForResult(intent, REQ_TONE)
        } catch (e: Exception) {
            android.widget.Toast.makeText(this, R.string.error_generic, android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_TONE || resultCode != RESULT_OK) return
        val picked = data?.getParcelableExtra<android.net.Uri>(android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
        val uri = picked ?: return
        try {
            contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (e: Exception) {
            // Some providers grant nothing persistable; the readability check below decides.
        }
        val readable = try {
            contentResolver.openInputStream(uri)?.use { true } ?: false
        } catch (e: Exception) {
            false
        }
        Prefs.adhanSound = if (readable) {
            com.gprayer.app.core.AdhanSound.DeviceFile(uri.toString())
        } else {
            com.gprayer.app.core.AdhanSound.Bundled(1)
        }
        render()
    }

    override fun onDestroy() {
        sample?.release()
        sample = null
        super.onDestroy()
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

    /** Only the system may take a permission back, so an "on" row opens the system's own page. */
    private fun openAppSettings() {
        try {
            startActivity(
                android.content.Intent(
                    android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.parse("package:$packageName")
                )
            )
        } catch (e: Exception) {
            android.widget.Toast.makeText(this, R.string.error_generic, android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    private fun pickPreAlert() {
        // SPEC: the user's decision (19 Dec) - the minutes he asked for, and the way to switch
        // the reminder off again.
        val values = intArrayOf(0, 5, 10, 15)
        // SPEC: a compact list that is only as wide as it needs to be, one row per value, each
        // row a comfortable touch target. The title is a plain label - the chosen minutes are
        // shown on the row, never inside a format string that was never formatted.
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
        }
        val dialog = android.app.AlertDialog.Builder(this)
            .setTitle(getString(R.string.pre_alert_row))
            .setView(column)
            .create()
        for (value in values) {
            val label = if (value == 0) getString(R.string.pre_alert_off)
            else getString(R.string.pre_alert_minutes, com.gprayer.app.core.Digits.of(value))
            column.addView(TextView(this).apply {
                text = label
                textSize = 16f
                setTextColor(palette.text)
                setPadding(dp(14f), dp(14f), dp(14f), dp(14f))
                isClickable = true
                setOnClickListener {
                    com.gprayer.app.notify.PrayerAlarmScheduler.setPreAlertMinutes(this@FirstRunActivity, value)
                    dialog.dismiss()
                    render()
                }
                Fonts.body(this, this@FirstRunActivity)
            })
        }
        dialog.show()
        dialog.window?.setLayout(dp(240f), ViewGroup.LayoutParams.WRAP_CONTENT)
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

    /** The languages the app actually carries. Nothing is offered that is not there. */
    private val LANGUAGES = listOf(
        "ar" to "العربية",
        "en" to "English"
    )
}
