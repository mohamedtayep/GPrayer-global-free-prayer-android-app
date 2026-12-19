package com.gprayer.app

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.Prayer
import com.gprayer.app.notify.NotificationHelper
import com.gprayer.app.ui.BookActivity
import com.gprayer.app.ui.IqamaActivity
import com.gprayer.app.ui.LibraryActivity
import com.gprayer.app.ui.MainActivity
import com.gprayer.app.ui.QiblaActivity
import com.gprayer.app.ui.RuqyaActivity
import com.gprayer.app.ui.SettingsActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.FileOutputStream
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * The screens QA asked for as pictures, once in Arabic and once in English. Every frame here is
 * drawn by Robolectric from the real activity: this is a render, not a device screenshot.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h633dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QaShotsB40Test {

    private val width = 1080
    private val height = 1900

    private fun context(): Context = ApplicationProvider.getApplicationContext()

    private fun start(lang: String) {
        Prefs.init(context())
        Prefs.language = lang
    }

    private fun save(name: String, lang: String, root: View) {
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, width, height)
        shadowOf(Looper.getMainLooper()).idle()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        FileOutputStream("/tmp/qa-$name-$lang.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun findScroll(view: View): ScrollView? {
        if (view is ScrollView) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) {
            findScroll(view.getChildAt(i))?.let { return it }
        }
        return null
    }

    /** Where a label sits inside the scroll's content, so the shot can start at that section. */
    private fun offsetOf(parent: ViewGroup, needle: String, base: Int = 0): Int {
        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i)
            val top = base + child.top
            if (child is TextView && child.text?.toString()?.contains(needle) == true) return top
            if (child is ViewGroup) {
                val found = offsetOf(child, needle, top)
                if (found >= 0) return found
            }
        }
        return -1
    }

    private fun settingsSection(name: String, lang: String, needleRes: Int) {
        start(lang)
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val activity = controller.get()
        val root: View = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, width, height)
        val scroll = findScroll(root)
        if (scroll != null) {
            val inner = scroll.getChildAt(0) as? ViewGroup
            val y = if (inner != null) offsetOf(inner, activity.getString(needleRes)) else -1
            if (y >= 0) scroll.scrollTo(0, (y - 24).coerceAtLeast(0))
            shadowOf(Looper.getMainLooper()).idle()
        }
        save(name, lang, root)
    }

    private fun activityShot(name: String, lang: String, build: () -> View) {
        start(lang)
        save(name, lang, build())
    }

    private fun decor(clazz: Class<out android.app.Activity>, intent: Intent? = null): View {
        val controller = if (intent == null) {
            Robolectric.buildActivity(clazz).setup()
        } else {
            Robolectric.buildActivity(clazz, intent).setup()
        }
        shadowOf(Looper.getMainLooper()).idle()
        return controller.get().window.decorView
    }

    // ---- الأذان: شاشة الاختيار ----------------------------------------------------------
    @Test
    fun adhanPickerArabic() = settingsSection("adhan", "ar", R.string.adhan_sound)

    @Test
    fun adhanPickerEnglish() = settingsSection("adhan", "en", R.string.adhan_sound)

    // ---- الإقامة ------------------------------------------------------------------------
    @Test
    fun iqamaArabic() = activityShot("iqama", "ar") { decor(IqamaActivity::class.java) }

    @Test
    fun iqamaEnglish() = activityShot("iqama", "en") { decor(IqamaActivity::class.java) }

    // ---- المناسبات ----------------------------------------------------------------------
    @Test
    fun occasionsArabic() = settingsSection("occasions", "ar", R.string.notif_group_occasions)

    @Test
    fun occasionsEnglish() = settingsSection("occasions", "en", R.string.notif_group_occasions)

    // ---- المكتبة ------------------------------------------------------------------------
    @Test
    fun libraryArabic() = activityShot("library", "ar") { decor(LibraryActivity::class.java) }

    @Test
    fun libraryEnglish() = activityShot("library", "en") { decor(LibraryActivity::class.java) }

    // ---- الطب النبوي: صفحة + فهرس --------------------------------------------------------
    private fun bookIntent(): Intent =
        Intent(context(), BookActivity::class.java).putExtra(BookActivity.EXTRA_BOOK, BookActivity.TIBB)

    @Test
    fun bookPageArabic() = activityShot("book-page", "ar") { decor(BookActivity::class.java, bookIntent()) }

    @Test
    fun bookPageEnglish() = activityShot("book-page", "en") { decor(BookActivity::class.java, bookIntent()) }

    @Test
    fun bookIndexArabic() = activityShot("book-index", "ar") { bookIndex() }

    @Test
    fun bookIndexEnglish() = activityShot("book-index", "en") { bookIndex() }

    private fun bookIndex(): View {
        val controller = Robolectric.buildActivity(BookActivity::class.java, bookIntent()).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val activity = controller.get()
        val root: View = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, width, height)
        // The index lives behind the bar's list button: press the same button a finger would.
        val button = findButton(root as ViewGroup)
        requireNotNull(button) { "no index button on the book bar" }
        button.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val dialog = ShadowDialog.getLatestDialog()
        requireNotNull(dialog) { "the book index dialog never opened" }
        return dialog.window!!.decorView
    }

    private fun findButton(parent: ViewGroup): View? {
        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i)
            if (child is ViewGroup) findButton(child)?.let { return it }
            if (child.isClickable && child.contentDescription != null) return child
        }
        return null
    }

    // ---- زرار الهوم ----------------------------------------------------------------------
    @Test
    fun homeArabic() = activityShot("home", "ar") { decor(MainActivity::class.java) }

    @Test
    fun homeEnglish() = activityShot("home", "en") { decor(MainActivity::class.java) }

    // ---- القبلة --------------------------------------------------------------------------
    @Test
    fun qiblaArabic() = activityShot("qibla", "ar") { decor(QiblaActivity::class.java) }

    @Test
    fun qiblaEnglish() = activityShot("qibla", "en") { decor(QiblaActivity::class.java) }


    // ---- الرقية الشرعية -------------------------------------------------------------------
    @Test
    fun ruqyaArabic() = activityShot("ruqya", "ar") { decor(RuqyaActivity::class.java) }

    @Test
    fun ruqyaEnglish() = activityShot("ruqya", "en") { decor(RuqyaActivity::class.java) }

    // ---- إشعار التنبيه المسبق --------------------------------------------------------------
    @Test
    fun preAlertArabic() = preAlert("ar")

    @Test
    fun preAlertEnglish() = preAlert("en")

    /**
     * The notification as the phone would draw it: the same title, body and action the app posts,
     * laid out in the system's notification card shape. The card's chrome belongs to Android, so
     * this picture proves the words and their order, not the phone maker's skin.
     */
    private fun preAlert(lang: String) {
        start(lang)
        val ctx = context()
        val whenMillis = LocalDateTime.now().withHour(5).withMinute(13).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        NotificationHelper.showPreAlert(ctx, Prayer.FAJR, whenMillis, 15)
        val manager = ctx.getSystemService(NotificationManager::class.java)
        val posted: Notification? = shadowOf(manager).allNotifications.lastOrNull()

        val localized = com.gprayer.app.core.LocaleHelper.localized(ctx)
        val title = posted?.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            ?: localized.getString(R.string.pre_alert_title, localized.getString(Prayer.FAJR.labelRes))
        val body = posted?.extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()
            ?: localized.getString(
                R.string.pre_alert_text,
                com.gprayer.app.core.Formats.time(
                    java.time.Instant.ofEpochMilli(whenMillis).atZone(ZoneId.systemDefault()), localized
                )
            )
        // Nothing is playing at pre-alert time, so this notification carries no action button.
        val action = posted?.actions?.firstOrNull()?.title?.toString() ?: ""

        val density = ctx.resources.displayMetrics.density
        fun dp(v: Float) = (v * density).toInt()

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), dp(16f), dp(20f), dp(16f))
            background = GradientDrawable().apply {
                cornerRadius = dp(18f).toFloat()
                setColor(Color.WHITE)
                setStroke(dp(1f), Color.parseColor("#E3E3E8"))
            }
        }
        card.addView(TextView(ctx).apply {
            text = localized.getString(R.string.app_name)
            textSize = 13f
            setTextColor(Color.parseColor("#6B6B76"))
        })
        card.addView(TextView(ctx).apply {
            text = title
            textSize = 19f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(Color.parseColor("#1B1B1F"))
            setPadding(0, dp(4f), 0, 0)
        })
        card.addView(TextView(ctx).apply {
            text = body
            textSize = 16f
            setTextColor(Color.parseColor("#3A3A42"))
            setPadding(0, dp(2f), 0, dp(8f))
        })
        if (action.isNotBlank()) card.addView(TextView(ctx).apply {
            text = action
            textSize = 15f
            setTextColor(Color.parseColor("#0B6B4F"))
            gravity = Gravity.END
        })

        val frame = FrameLayout(ctx).apply {
            setBackgroundColor(Color.parseColor("#11151C"))
            setPadding(dp(14f), dp(24f), dp(14f), dp(24f))
        }
        frame.addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.TOP
        })
        save("pre-alert", lang, frame)
    }
}
