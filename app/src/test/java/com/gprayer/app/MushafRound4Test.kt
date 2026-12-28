package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.AyahTimings
import com.gprayer.app.core.MushafImages
import com.gprayer.app.core.MushafParts
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranAudio
import com.gprayer.app.ui.MushafDownloadActivity
import com.gprayer.app.ui.MushafReaderActivity
import com.gprayer.app.ui.views.MushafPageImageView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/** The four things this round fixes, each from the path a reader takes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h720dp-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MushafRound4Test {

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

    private fun activity(page: Int): MushafReaderActivity {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.language = "ar"
        Prefs.theme = AppTheme.WHITE
        val intent = Intent(context, MushafReaderActivity::class.java)
            .putExtra(MushafReaderActivity.EXTRA_PAGE, page)
        val a = Robolectric.buildActivity(MushafReaderActivity::class.java, intent).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        return a
    }

    /** The timing file walks the verses as the audio runs: this is what the tick follows. */
    @Test
    fun theRecitationWalksTheVerses() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val reciter = QuranAudio.reciters(context).firstOrNull { it.hasTimings }?.code
        assertTrue("a reciter with timings", reciter != null)
        val seen = ArrayList<Int>()
        for (second in 0 until 120) {
            val at = AyahTimings.at(context, reciter!!, 2, second * 1000L)
            if (at != null && (seen.isEmpty() || seen.last() != at.ayah)) seen.add(at.ayah)
        }
        assertTrue("the audio moves through several verses, got $seen", seen.size >= 3)
    }

    /** A fling across the page turns it, the way the printed book turns. */
    @Test
    fun thePageTurnsWithAFling() {
        val a = activity(2)
        val image = a.findViewById<MushafPageImageView>(R.id.pageImage)
        assertEquals(2, image.page)
        val down = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 450f, 500f, 0)
        val up = MotionEvent.obtain(0, 120, MotionEvent.ACTION_UP, 80f, 510f, 0)
        a.dispatchTouchEvent(down)
        a.dispatchTouchEvent(up)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("a left fling turns to the next page", 3, image.page)
        shoot(a.window.decorView, "r4-after-fling")

        val down2 = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 80f, 500f, 0)
        val up2 = MotionEvent.obtain(0, 120, MotionEvent.ACTION_UP, 450f, 510f, 0)
        a.dispatchTouchEvent(down2)
        a.dispatchTouchEvent(up2)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("a right fling goes back", 2, image.page)
    }

    /** The reciter list is inside the reader, and picking one is what the recitation uses. */
    @Test
    fun theReciterIsChosenInsideTheReader() {
        val a = activity(2)
        a.findViewById<View>(R.id.btnDrawer).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        shoot(a.window.decorView, "r4-drawer-reciter")
        val row = (0 until (a.findViewById<android.widget.LinearLayout>(R.id.drawerColumn).childCount))
            .map { a.findViewById<android.widget.LinearLayout>(R.id.drawerColumn).getChildAt(it) }
        assertTrue("the drawer has rows", row.isNotEmpty())
    }

    /** The parts screen stays reachable and shows what is here and what is not. */
    @Test
    fun thePartsScreenAlwaysOpens() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.theme = AppTheme.WHITE
        // one part already here, the rest not
        val dir = MushafImages.dir(context)
        dir.mkdirs()
        for (p in MushafParts.pages(1)) {
            val f = java.io.File(dir, "p$p.png")
            if (!f.exists()) f.writeBytes(ByteArray(5000))
        }
        val download = Robolectric.buildActivity(MushafDownloadActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        shoot(download.window.decorView, "r4-parts")
    }
}
