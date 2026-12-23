package com.gprayer.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.DownloadsActivity
import android.widget.TextView
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/** The one downloads screen: its four sections, and the confirmation before a page part. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h720dp-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DownloadsHubTest {

    private fun shoot(view: View, name: String) {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(540, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, 540, 1080)
        shadowOf(Looper.getMainLooper()).idle()
        val bitmap = Bitmap.createBitmap(540, 1080, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        FileOutputStream("/downloads/$name.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    @Test
    fun theHubAndItsConfirmation() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.language = "ar"
        Prefs.theme = AppTheme.WHITE
        val activity = Robolectric.buildActivity(DownloadsActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        shoot(activity.window.decorView, "hub-top")

        val content = activity.window.decorView.findViewById<View>(android.R.id.content) as android.view.ViewGroup
        val root = content.getChildAt(0) as android.view.ViewGroup
        shoot(activity.window.decorView, "hub-top-2")

        val method = activity.javaClass.getDeclaredMethod("confirmPages", Int::class.java)
        method.isAccessible = true
        method.invoke(activity, 1)
        shadowOf(Looper.getMainLooper()).idle()
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        if (dialog != null && dialog.isShowing) shoot(dialog.window!!.decorView, "hub-confirm")

    }

    @Test
    fun everyAudioDownloadAsksWithTheExplicitLine() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.language = "ar"
        Prefs.theme = AppTheme.WHITE
        val activity = Robolectric.buildActivity(DownloadsActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()

        // ١) زرار «ابدأ التنزيل» فوق: بيسأل بنفس السطر الصريح، مش برسالة عامة
        val start = TextView(activity).apply { text = activity.getString(R.string.downloads_start) }
        fun clickStart() {
            val root = activity.window.decorView.findViewById<android.view.ViewGroup>(android.R.id.content)
            val target = findText(root, activity.getString(R.string.downloads_start))
            assertNotNull("the start button is on the screen", target)
            target!!.performClick()
            shadowOf(Looper.getMainLooper()).idle()
        }
        clickStart()
        val fromButton = (org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog())!!
        assertTrue(
            "the start button asks with the explicit line: " + fromButton.javaClass,
            messageOf(fromButton).contains("هتنزّل: تلاوة")
        )
        shoot(fromButton.window!!.decorView, "audio-confirm-start")
        fromButton.dismiss()

        // ٢) اختيار جزء من القائمة: نفس السطر، بالنطاق الصحيح
        val method = activity.javaClass.getDeclaredMethod("confirmAudio", Int::class.java)
        method.isAccessible = true
        method.invoke(activity, 3)
        shadowOf(Looper.getMainLooper()).idle()
        val juz = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog()!!
        val juzText = messageOf(juz)
        assertTrue("the juz line names the juz: " + juzText, juzText.contains("الجزء") && juzText.contains("هتنزّل"))
        shoot(juz.window!!.decorView, "audio-confirm-juz")
    }

    private fun messageOf(dialog: android.app.AlertDialog): String =
        (dialog.findViewById<android.widget.TextView>(android.R.id.message)?.text ?: "").toString()

    private fun findText(v: View, text: String): View? {
        if (v is android.widget.TextView && v.text.toString() == text) return v
        if (v is android.view.ViewGroup) {
            for (i in 0 until v.childCount) findText(v.getChildAt(i), text)?.let { return it }
        }
        return null
    }
}
