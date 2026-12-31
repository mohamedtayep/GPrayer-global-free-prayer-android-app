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
import com.gprayer.app.core.LocaleHelper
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
        // SPEC: the permissions page is gone - it told the reader nothing the two prompts that
        // ask for location and notifications do not say at the moment they ask.
        const val STEP_LANGUAGE = 0
        const val STEP_PLACE = 1
        const val STEP_METHOD = 2
        const val STEP_ADHAN = 3
        const val STEP_LOOK = 4
        const val STEP_COUNT = 5
        const val REQ_LOCATION = 41
        const val REQ_NOTIFICATIONS = 42
        const val REQ_TONE = 43
    }

    private lateinit var palette: Palette
    private lateinit var body: LinearLayout
    private lateinit var title: TextView
    private lateinit var sub: TextView
    private lateinit var next: TextView
    private lateinit var nextHint: TextView
    private var isRendering = false

    private var step = STEP_LANGUAGE
    private var sample: android.media.MediaPlayer? = null

    /**
     * قرار محمد (١٠:٤٤): مفيش خروج مفاجئ من شاشة أول تشغيل — الرجوع بيسأل الأول.
     */
    private fun wireExitConfirm() {
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                androidx.appcompat.app.AlertDialog.Builder(this@FirstRunActivity)
                    .setMessage(R.string.first_run_exit_confirm)
                    .setPositiveButton(R.string.close) { _, _ -> finish() }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            }
        })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        wireExitConfirm()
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
            gravity = Gravity.CENTER_HORIZONTAL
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
        // SPEC: the content of every step sits in the middle of the screen, not against one edge.
        // بند ز (٣١ ديسمبر): المحتوى بيتوسّط رأسيًا كمان، مش بس أفقيًا — الفراغ الكبير
        // اللي كان تحت كل خطوة (fillViewport + gravity) اختفى.
        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL or Gravity.CENTER_VERTICAL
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
        root.addView(title)
        root.addView(sub)
        root.addView(ScrollView(this).apply {
            // بند و (٣١ ديسمبر): ١٢٠dp مساحة سفلية — شريحة «اختيار ملف صوت من الجهاز» في
            // خطوة الأذان كانت بتعدّي على زر التأكيد. وقبل كده آخر صف في القايمة
            // (طريقة الحساب: «وزارة الأوقاف — الكويت») كان بيتقص تحت الزر الذهبي.
            clipToPadding = false
            isFillViewport = true
            setPadding(0, 0, 0, dp(120f))
            addView(body, android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(next, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12f) })
        // قرار محمد (٣٠ ديسمبر): زر ✓ يفضل زي ما هو، وتحتيه كلمة صغيرة «التالي»
        // (و«تم» في آخر خطوة). الكلمة إشارة، والزر هو اللي بيتداس.
        nextHint = TextView(this).apply {
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(palette.muted)
            setPadding(0, dp(6f), 0, 0)
            Fonts.body(this, this@FirstRunActivity)
            setOnClickListener { advance() }
        }
        root.addView(nextHint, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        setContentView(root)
        // زر ✓ لازم يبقى فوق شريط التنقل بالنظام (إيماءة أو أزرار) — على أجهزة كتير
        // آخر ٤٨dp بتاعة النظام، والدوس فيها مابيوصلش للزرار.
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bottom = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars()).bottom
            v.setPadding(dp(22f), dp(28f), dp(22f), dp(16f) + bottom)
            insets
        }
        render()
    }

    // ---------------------------------------------------------------- steps

    private fun render() {
        if (isRendering) {
            // SPEC: a step that asks for a permission must never re-enter the builder.
            return
        }
        isRendering = true
        try {
            renderStep()
        } finally {
            isRendering = false
        }
    }

    private fun renderStep() {
        body.removeAllViews()
        when (step) {
            STEP_LANGUAGE -> languageStep()
            STEP_PLACE -> placeStep()
            STEP_METHOD -> methodStep()
            STEP_ADHAN -> adhanStep()
            else -> lookStep()
        }
        title.text = getString(
            when (step) {
                STEP_LANGUAGE -> R.string.first_run_welcome_title
                STEP_PLACE -> R.string.first_run_place_title
                STEP_METHOD -> R.string.first_run_method_title
                STEP_ADHAN -> R.string.first_run_adhan_title
                else -> R.string.first_run_look_title
            }
        )
        sub.text = getString(
            when (step) {
                STEP_LANGUAGE -> R.string.first_run_welcome_sub
                STEP_PLACE -> R.string.first_run_place_sub
                STEP_METHOD -> R.string.first_run_method_sub
                STEP_ADHAN -> R.string.first_run_adhan_sub
                else -> R.string.first_run_look_sub
            }
        )
        // SPEC: a step confirms with a tick, never with a word - the reader has just chosen a
        // language and must not meet a button in a language they may not read. The very last
        // step says "تم" and opens the app.
        // خطوة واحدة الشكل في كل الخطوات: ✓ مش كلمة — والقارئ لسه بيختار لغته
        // بند و (٣١ ديسمبر): الزر عليه تسمية واضحة (✓ التالي / ✓ تم) بدل علامة ✓ لوحدها —
        // العلامة لوحدها مكانتش بتقرا كزر. التسمية بتتغير مع اللغة المختارة زي باقي الشاشة.
        val lastStep = step == STEP_COUNT - 1
        val label = getString(if (lastStep) R.string.first_run_done else R.string.first_run_next)
        next.text = "\u2713  " + label
        next.textSize = 17f
        next.contentDescription = label
        nextHint.text = getString(if (lastStep) R.string.first_run_done else R.string.first_run_next)
    }

    /**
     * SPEC: the first screen greets, and the language sits behind one globe button - the reader
     * chooses a language without being handed a list of words they may not read.
     */
    private fun languageStep() {
        val globe = android.widget.ImageButton(this).apply {
            // SPEC: a translation mark, not a globe - it reads as "languages" in any language.
            setImageResource(R.drawable.ic_translate)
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
        val current = LANGUAGES.firstOrNull { it.first == Prefs.language }?.second ?: LANGUAGES[0].second
        val shown = TextView(this).apply {
            text = getString(R.string.first_run_language_current, current)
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
                // قرار محمد (٢٩ ديسمبر): اللغة تتطبّق على التطبيق كله قبل إعادة البناء،
                // وإلا الشاشة بتتعاد بنفس الـlocale القديم (عربي) والاختيار يبان مش شغال.
                LocaleHelper.applyToApp()
                NotificationHelper.ensureChannels(this)
                // الإشعار الدايم يتعاد بناؤه بلغة التطبيق المختارة.
                runCatching { com.gprayer.app.core.CountdownNotification.refresh(this) }
                recreate()
            }
            .create()
        dialog.show()
        dialog.window?.setLayout(dp(240f), ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun placeStep() {
        // SPEC: a globe on the place page, and two clear ways to set it - find me, or search.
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
        body.addView(note(getString(R.string.first_run_place_current, Prefs.city.ifBlank { getString(R.string.city_unknown) })))
        // قرار محمد (٢٧ ديسمبر): الزرار الخمري هو اللي بيقول «روح» — ولما المدينة لسه مجهولة
        // مينفعش يبقى «أكمل بالمدينة الحالية» وإحنا مش عارفينها. في الحالة دي «حدّد مكاني
        // تلقائيًا» هو الزرار الأساسي، و«أكمل» يبقى اختيار عادي بنص صريح.
        val cityKnown = Prefs.city.isNotBlank()
        body.addView(choice(getString(R.string.first_run_place_gps), false, primary = !cityKnown) { askLocation() })
        body.addView(choice(getString(R.string.first_run_place_search), false) {
            startActivity(android.content.Intent(this, com.gprayer.app.ui.CityPickerActivity::class.java))
        })
        // الزرار الأساسي في الخطوة دي: خلفية خمرية كاملة، مش نص شكله اختيار
        body.addView(choice(
            getString(if (cityKnown) R.string.first_run_place_keep else R.string.first_run_place_keep_unknown),
            false,
            primary = cityKnown
        ) {
            // المستخدم لازم يشوف إن حاجة حصلت: توست باسم المدينة المختارة
            android.widget.Toast.makeText(
                this,
                getString(R.string.first_run_place_saved, Prefs.city.ifBlank { getString(R.string.city_unknown) }),
                android.widget.Toast.LENGTH_SHORT
            ).show()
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
        body.addView(choice(
            getString(R.string.first_run_adhan_pre, com.gprayer.app.core.Digits.of(Prefs.preAlertMinutes)),
            false
        ) { pickPreAlert() })
        // عيب محمد على Pixel 7: نافذة إذن الإشعارات كانت بتتطلب **وأنا ببني الخطوة**،
        // فبتاخد التركيز وتسد زر ✓ قبل ما الخطوة تظهر. دلوقتي الخطوة تترسم الأول،
        // والإذن يتطلب بعدها.
        next.post {
            try {
                askNotifications()
            } catch (t: Throwable) {
                // الخطوة ظاهرة زي ما هي؛ الإذن ممكن يتاخد من شاشة التنبيهات بعدين
            }
        }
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
            val created = android.media.MediaPlayer.create(this, resId)
            if (created == null) {
                // «لا يوجد صوت ولا رسالة» — دلوقتي فيه رسالة
                android.util.Log.w("GPrayerAudio", "adhan sample resource is missing: " + resId)
                android.widget.Toast.makeText(this, R.string.adhan_sample_missing, android.widget.Toast.LENGTH_SHORT).show()
                return
            }
            sample = created.apply {
                setOnCompletionListener { it.release(); sample = null }
                start()
            }
            // SPEC (121): «استمع للعينة» كان بيشتغل من غير أي رد فعل ظاهر
            android.widget.Toast.makeText(this, R.string.adhan_preview_playing, android.widget.Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            android.util.Log.w("GPrayerAudio", "adhan sample failed: " + e.message)
            android.widget.Toast.makeText(this, R.string.adhan_sample_missing, android.widget.Toast.LENGTH_SHORT).show()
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

    internal fun stepForTest(): Int = step

    internal fun tickForTest() = advance()

    internal fun nextViewForTest(): View = next

    private fun advance() {
        android.util.Log.i("GPrayerFirstRun", "tick pressed at step $step")
        if (step < STEP_COUNT - 1) {
            step++
            saveStep()
            // SPEC: the tick always moves the tour on. A step that cannot build its own screen
            // (a permission dialog that fails, a device with no adhan sound) is skipped rather
            // than trapping the reader on a screen whose button appears to do nothing.
            android.util.Log.i("GPrayerFirstRun", "moving to step $step")
            var guard = 0
            var built = false
            while (true) {
                built = try {
                    render()
                    true
                } catch (t: Throwable) {
                    android.util.Log.e("GPrayerFirstRun", "step $step failed to build", t)
                    false
                }
                if (built || step >= STEP_COUNT - 1 || guard++ > STEP_COUNT) break
                step++
                saveStep()
            }
            // شبكة أمان: لو كل الخطوات اللي بعد كده فشلت في البناء، منسيبش المستخدم عالق
            // على شاشة زرها مابيعملش حاجة — التطبيق يفتح على طول.
            if (!built) {
                android.util.Log.w("GPrayerFirstRun", "no later step could build; finishing the tour")
                Prefs.onboardingStep = STEP_COUNT
                Prefs.onboarded = true
                Prefs.firstRunDone = true
                startActivity(Intent(this, MainActivity::class.java))
                finish()
            }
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
        android.util.Log.d("GpLocation", "firstRun askLocation: permission=${LocationHelper.hasPermission(this)} enabled=${LocationHelper.locationEnabled(this)}")
        if (!LocationHelper.hasPermission(this)) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                REQ_LOCATION
            )
            return
        }
        if (!LocationHelper.locationEnabled(this)) {
            // turn the GPS on and the lookup runs again by itself
            LocationPrompt.off(this) { askLocation() }
            return
        }
        LocationHelper.requestOnce(this, 12000) { location, state ->
            when (state) {
                LocationHelper.FixState.PERMISSION_DENIED -> {
                    LocationPrompt.denied(this)
                    return@requestOnce
                }
                LocationHelper.FixState.LOCATION_OFF -> {
                    LocationPrompt.off(this) { askLocation() }
                    return@requestOnce
                }
                LocationHelper.FixState.TIMEOUT -> {
                    // no fix: the step says the city is unknown and offers the list
                    render()
                    return@requestOnce
                }
                LocationHelper.FixState.OK -> Unit
            }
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
                    com.gprayer.app.widget.Widgets.placeChanged(this)
                    // توقيت المدينة من بلد الإحداثيات، مش توقيت الجهاز
                    com.gprayer.app.core.CityLookup.nearestHit(this, location.latitude, location.longitude)?.let {
                        Prefs.country = it.country
                        Prefs.storeCountry(it.country)
                        // المنطقة بتتحسب من البلد + خط الطول عند القراءة
                    }
                    com.gprayer.app.core.CalcMethod.applyForPlace(this, location.latitude, location.longitude)
                    com.gprayer.app.core.TimesRepository.resetCache()
                }
                runOnUiThread { if (!isFinishing) render() }
            }.apply { isDaemon = true }.start()
        }
    }

    private fun askNotifications() {
        android.util.Log.i("GPrayerFirstRun", "askNotifications: sdk=" + Build.VERSION.SDK_INT +
            " granted=" + (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFICATIONS)
            return
        }
        // SPEC: this function is called while a step is being built. Re-rendering from here
        // re-entered the builder forever on Android 12 and below (StackOverflow, the tick then
        // looked dead), so the channels are all it does - the caller's own build shows the step.
        NotificationHelper.ensureChannels(this)
    }

    private fun pickPreAlert() {
        val values = com.gprayer.app.core.Prefs.PRE_ALERT_OPTIONS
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
                    Prefs.preAlertMinutes = value
                    // SPEC: choosing the early reminder here is choosing it for real - the alarm
                    // table is rebuilt now, not left waiting for a later screen to notice.
                    if (value > 0) Prefs.notificationsEnabled = true
                    com.gprayer.app.notify.PrayerAlarmScheduler.reschedule(this@FirstRunActivity)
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
        if (requestCode == REQ_LOCATION) {
            // SPEC: the answer to the permission dialog is the lookup's real start. The step used
            // to re-render and stop there, so a granted permission still found no city - the button
            // looked dead. Granted -> look the place up now; refused -> the prompt that opens the
            // app's own page, never a silent nothing.
            val granted = grantResults.isNotEmpty() &&
                grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED
            android.util.Log.d("GpLocation", "firstRun permission granted=$granted")
            if (granted) askLocation() else LocationPrompt.denied(this)
            return
        }
        render()
    }

    // ---------------------------------------------------------------- pieces

    private fun choice(
        label: String,
        selected: Boolean,
        primary: Boolean = false,
        onTap: () -> Unit
    ): View {
        val view = TextView(this).apply {
            text = label
            textSize = 15.5f
            setPadding(dp(16f), dp(14f), dp(16f), dp(14f))
            setTextColor(if (selected || primary) palette.card else palette.text)
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(14f).toFloat()
                // الزر الأساسي دهبي زي باقي أزرار التطبيق: كان خمري، فكان الزر الأحمر الوحيد
                // في التطبيق وبيبان فعل خطر مش «كمّل» (ملاحظة محمد على شاشة المكان).
                val primaryColor = palette.gold
                setColor(when { primary -> primaryColor; selected -> palette.gold; else -> palette.card })
                setStroke(dp(1f), if (primary) primaryColor else palette.stroke)
                // SPEC: the gap between two cards lives on the card itself, so its caller adds
                // it once. The card must never add itself as well - a view cannot have two
                // parents, and that is what closed the app on a fresh install.
            }
            isClickable = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8f) }
            Fonts.body(this, this@FirstRunActivity, isBold = selected || primary)
            // أي ضغطة على اختيار لازم ترد: لو الاختيار نفسه اتعطل، التوست يبان والاختيار يفضل
            setOnClickListener {
                android.widget.Toast.makeText(
                    this@FirstRunActivity, text, android.widget.Toast.LENGTH_SHORT
                ).show()
                onTap()
            }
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
    private val LANGUAGES = LocaleHelper.OFFERED
}
