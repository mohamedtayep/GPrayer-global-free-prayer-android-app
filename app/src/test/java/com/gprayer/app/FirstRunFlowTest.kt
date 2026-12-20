package com.gprayer.app

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.FirstRunActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * SPEC: every step of the first run advances with its tick, and the last one opens the app.
 * This walks the whole flow the way a finger does, one click per step.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class FirstRunFlowTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun findNext(view: View?, label: String): TextView? {
        if (view is TextView && view.contentDescription?.toString() == label) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) findNext(view.getChildAt(i), label)?.let { return it }
        }
        return null
    }

    @Test
    fun everyStepAdvancesWithThePermissionAlreadyGranted() {
        org.robolectric.Shadows.shadowOf(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>())
            .grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        everyStepAdvances()
    }

    private fun texts(view: View?): String {
        val sb = StringBuilder()
        fun walk(v: View?) {
            if (v == null || v.visibility != View.VISIBLE) return
            if (v is TextView) sb.append(v.text).append('|')
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(view)
        return sb.toString()
    }

    @Test
    fun everyStepAdvances() {
        Prefs.init(context)
        Prefs.onboarded = false
        Prefs.firstRunDone = false
        Prefs.onboardingStep = 0
        val label = context.getString(R.string.first_run_next)
        val done = context.getString(R.string.first_run_done)

        val controller = Robolectric.buildActivity(FirstRunActivity::class.java).setup()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val activity = controller.get()

        for (step in 0 until 5) {
            val root = activity.window.decorView
            val next = findNext(root, label) ?: findNext(root, done)
                ?: throw AssertionError("step $step: no next button on screen")
            println("FLOW step $step -> clicking '${next.text}' (desc=${next.contentDescription})")
            try {
                next.performClick()
            } catch (t: Throwable) {
                throw AssertionError("step $step click threw ${t.javaClass.simpleName}: ${t.message}", t)
            }
            shadowOf(android.os.Looper.getMainLooper()).idle()
            println("FLOW after step $step: saved step = ${Prefs.onboardingStep}, finishing = ${activity.isFinishing}")
            // SPEC: the next step has to be ON SCREEN, not skipped: the adhan step is the one
            // that used to trap the tour, so its own title must appear after the method step.
            if (step == 2) {
                val shown = texts(activity.window.decorView)
                val adhanTitle = activity.getString(R.string.first_run_adhan_title)
                println("FLOW adhan step visible: ${shown.contains(adhanTitle)}")
                if (!shown.contains(adhanTitle)) {
                    throw AssertionError("the adhan step was skipped instead of shown; screen says: ${shown.take(160)}")
                }
            }
        }
        val started = shadowOf(activity).nextStartedActivity
        println("FLOW next activity: ${started?.component?.className}")
        if (started == null) throw AssertionError("the last step did not open the app")
    }
}
