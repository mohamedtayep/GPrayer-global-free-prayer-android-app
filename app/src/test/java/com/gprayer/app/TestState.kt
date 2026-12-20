package com.gprayer.app

import android.content.Context
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TranslationRepository
import com.gprayer.app.ui.views.WrittenPageView

/**
 * Every setting the reader reads, back to the state a fresh install has.
 *
 * The settings live in one SharedPreferences file, so clearing it clears all of them at once -
 * not only the three a test happened to know about. The built pages and the loaded translation
 * packs outlive a setting, so they go too. A suite that reads state another test left behind
 * turns red and green on its own, and a number that moves on its own is not a number.
 */
object TestState {

    fun reset(context: Context) {
        context.applicationContext
            .getSharedPreferences("mawaqiti_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        Prefs.init(context)
        WrittenPageView.clearBuiltPages()
        TranslationRepository.clearLoadedPacks()
    }
}
