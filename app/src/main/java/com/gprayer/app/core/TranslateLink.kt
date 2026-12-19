package com.gprayer.app.core

import android.app.Activity
import android.content.Intent
import android.net.Uri

/**
 * SPEC: translating a book's text is handed to Google Translate itself — no key, no server of
 * ours, no library. The app opens the reader's language, and the text travels with the request.
 */
object TranslateLink {

    /** The target language: the language the reader chose for the app. */
    fun target(): String {
        val tag = LocaleHelper.tag()
        return if (tag == "ar") "en" else tag
    }

    fun url(text: String): String {
        val encoded = Uri.encode(text.take(4000))
        return "https://translate.google.com/?sl=ar&tl=${target()}&text=$encoded&op=translate"
    }

    /** Opens Translate if it is on the phone, and the browser otherwise. */
    fun open(activity: Activity, text: String) {
        val link = url(text)
        val translateApp = Intent(Intent.ACTION_VIEW, Uri.parse(link)).apply {
            setPackage("com.google.android.apps.translate")
        }
        try {
            activity.startActivity(translateApp)
            return
        } catch (e: Exception) {
            // Translate is not installed: the browser opens the same request.
        }
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
        } catch (e: Exception) {
            // No browser either: nothing more this screen can do.
        }
    }
}
