package com.gprayer.app.core

/**
 * One place for the two addresses the update button uses. When the store page is
 * live, fill STORE_URL and the button switches to it; until then it opens releases.
 */
object UpdateLinks {

    /** The app's page on the store. Empty until the page exists. */
    const val STORE_URL = ""

    /** Where the button goes while there is no store page yet. */
    const val RELEASES_URL = "https://github.com/mohamedtayep/GPrayer-global-free-prayer-android-app/releases"

    fun target(): String = if (STORE_URL.isNotBlank()) STORE_URL else RELEASES_URL
}
