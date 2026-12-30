package com.gprayer.app

import android.content.Context
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.MushafReaderActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/** البند ٨: لمسة على الآية في قارئ الصور تفتح البالونة على نفس الآية وتظللها. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h780dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TapSelectTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun tapOpensBalloonOnTappedVerse() {
        com.gprayer.app.core.Fonts.renderOverride = true
        Prefs.init(context); Prefs.onboarded = true; Prefs.mushafTextMode = false; Prefs.nightTheme = true
        val a = Robolectric.buildActivity(MushafReaderActivity::class.java).setup().get()
        val root = a.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 2340)
        shadowOf(Looper.getMainLooper()).idle()

        val verse = "1:1"
        assertTrue("no rect for $verse", a.tapVerseForTest(verse))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))

        val (showing, shownVerse) = a.balloonStateForTest()
        println("TAPRESULT showing=$showing verse=$shownVerse")
        assertTrue("balloon did not open", showing)
        assertEquals(verse, shownVerse)
    }

    @Test
    fun tapOnAnotherVerseMovesBalloon() {
        com.gprayer.app.core.Fonts.renderOverride = true
        Prefs.init(context); Prefs.onboarded = true; Prefs.mushafTextMode = false; Prefs.nightTheme = true
        val a = Robolectric.buildActivity(MushafReaderActivity::class.java).setup().get()
        val root = a.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 2340)
        shadowOf(Looper.getMainLooper()).idle()

        a.tapVerseForTest("1:1")
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
        val verse2 = if (a.tapVerseForTest("1:3")) "1:3" else "1:2"
        a.tapVerseForTest(verse2)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
        val (showing, shownVerse) = a.balloonStateForTest()
        println("TAPRESULT2 showing=$showing verse=$shownVerse")
        assertTrue(showing)
        assertEquals(verse2, shownVerse)
    }

    @Test
    fun fullPlayerClosesDrawerAndUsesSharedPlayer() {
        com.gprayer.app.core.Fonts.renderOverride = true
        Prefs.init(context); Prefs.onboarded = true; Prefs.mushafTextMode = false; Prefs.nightTheme = true
        val a = Robolectric.buildActivity(MushafReaderActivity::class.java).setup().get()
        val root = a.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 2340)
        shadowOf(Looper.getMainLooper()).idle()
        a.openDrawerForTest()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("drawer did not open", a.drawerOpenForTest())
        a.fullPlayerForTest()
        shadowOf(Looper.getMainLooper()).idle()
        println("PLAYERSTATE open=" + a.fullPlayerOpenForTest() + " drawer=" + a.drawerOpenForTest())
        assertTrue("player did not open", a.fullPlayerOpenForTest())
        assertTrue("drawer stayed open behind the player", !a.drawerOpenForTest())
    }
}
