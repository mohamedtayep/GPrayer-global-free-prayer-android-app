package com.gprayer.app.core

/**
 * SPEC: update notice — the two decisions that surround the version manifest, kept out of
 * the Android code so they can be tested on their own.
 *
 * The manifest is one small file with a fixed address: versionCode, versionName, a download
 * link and a checksum. It is read at most once a day, the notice is a dismissible bar that
 * never blocks the screen, and a failure anywhere leaves the app opening exactly as usual.
 */
object UpdateNotice {

    /** A release is offered only when it is newer than the installed one and not already hidden. */
    fun shouldOffer(installedCode: Int, remoteCode: Int, dismissedCode: Int): Boolean =
        remoteCode > installedCode && remoteCode > dismissedCode

    /** Only an https link is used; anything else falls back to the releases page. */
    fun safeDownloadUrl(raw: String): String =
        if (raw.startsWith("https://") && raw.length > "https://".length) raw else ""
}
