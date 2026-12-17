package com.gprayer.app.core

/** What the running download is doing right now, read by the screen and the notification. */
object MushafDownloadState {

    @Volatile var running = false
    @Volatile var done = 0
    @Volatile var total = MushafPages.PAGE_COUNT
    @Volatile var retrying = 0
    @Volatile var page = 0
    @Volatile var finished = false
    @Volatile var ok = false
    @Volatile var missing = 0
    @Volatile var lastError: String? = null

    fun reset() {
        running = false
        done = 0
        total = MushafPages.PAGE_COUNT
        retrying = 0
        page = 0
        finished = false
        ok = false
        missing = 0
        lastError = null
    }
}
