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

    /** The app's page on Uptodown, which is the store it ships through today. */
    /**
     * SPEC: the app is not on Google Play, so the rating button opens its own Uptodown page —
     * the one place a review can actually be left. Verified live: العائد 1.0.25, 0 reviews.
     */
    const val UPTODOWN_URL = "https://com-gprayer-app.ar.uptodown.com/android"

    fun target(): String = if (STORE_URL.isNotBlank()) STORE_URL else RELEASES_URL

    /** SPEC: rating happens on the store page, never in an in-app form. */
    fun ratingTarget(): String = if (STORE_URL.isNotBlank()) STORE_URL else UPTODOWN_URL
}
