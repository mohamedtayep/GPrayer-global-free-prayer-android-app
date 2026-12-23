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
        val scroll = root.getChildAt(1) as android.widget.ScrollView
        scroll.measure(
            View.MeasureSpec.makeMeasureSpec(540, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
        )
        scroll.layout(0, 0, 540, 1080)
        shadowOf(Looper.getMainLooper()).idle()
        scroll.scrollTo(0, 1560)
        shadowOf(Looper.getMainLooper()).idle()
        shoot(activity.window.decorView, "hub-audio")

        val method = activity.javaClass.getDeclaredMethod("confirmPages", Int::class.java)
        method.isAccessible = true
        method.invoke(activity, 1)
        shadowOf(Looper.getMainLooper()).idle()
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        if (dialog != null && dialog.isShowing) shoot(dialog.window!!.decorView, "hub-confirm")
        dialog?.dismiss()
        shadowOf(Looper.getMainLooper()).idle()
        val audio = activity.javaClass.getDeclaredMethod("confirmAudio", Int::class.java)
        audio.isAccessible = true
        audio.invoke(activity, 0)
        shadowOf(Looper.getMainLooper()).idle()
        val dialog2 = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        if (dialog2 != null && dialog2.isShowing) shoot(dialog2.window!!.decorView, "hub-confirm-audio")
    }
}
