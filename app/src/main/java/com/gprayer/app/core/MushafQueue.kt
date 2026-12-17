package com.gprayer.app.core

import java.util.Collections
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger

/**
 * The scheduling behind the 604-page download: a few requests in flight at once, every
 * page retried on its own with a growing pause, and the pages that still fail left out
 * so the rest of the set finishes. Whatever is left comes back as the list to retry.
 */
class MushafQueue(
    private val concurrency: Int = 5,
    private val attempts: Int = 3,
    private val passes: Int = 2,
    private val backoffMs: Long = 600L,
    private val fetch: (Int) -> Boolean,
    private val sleep: (Long) -> Unit = { Thread.sleep(it) },
    private val cancelled: () -> Boolean = { false }
) {

    /** Fetches [pages], retrying each one, and returns the pages still missing. */
    fun run(
        pages: List<Int>,
        onProgress: (done: Int, total: Int, retrying: Int, page: Int) -> Unit = { _, _, _, _ -> }
    ): List<Int> {
        val total = pages.size
        if (total == 0) return emptyList()
        val done = AtomicInteger(0)
        var pending = pages.distinct()
        var round = 0
        while (pending.isNotEmpty() && round <= passes && !cancelled()) {
            val queue = ConcurrentLinkedQueue(pending)
            val failed = Collections.synchronizedList(ArrayList<Int>())
            val workers = ArrayList<Thread>(concurrency.coerceAtLeast(1))
            for (w in 0 until concurrency.coerceAtLeast(1)) {
                val worker = Thread {
                    while (!cancelled()) {
                        val page = queue.poll() ?: break
                        var ok = false
                        var attempt = 0
                        while (!ok && attempt < attempts && !cancelled()) {
                            attempt++
                            ok = try {
                                fetch(page)
                            } catch (e: Exception) {
                                false
                            }
                            if (!ok && attempt < attempts) {
                                onProgress(done.get(), total, attempt, page)
                                sleep(backoffMs * attempt)
                            }
                        }
                        if (ok) {
                            done.incrementAndGet()
                            onProgress(done.get(), total, 0, page)
                        } else {
                            failed.add(page)
                        }
                    }
                }
                worker.isDaemon = true
                workers.add(worker)
                worker.start()
            }
            workers.forEach { worker ->
                try {
                    worker.join()
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
            }
            // Whatever the workers never reached (cancel, or an empty queue) is still missing.
            while (true) {
                val left = queue.poll() ?: break
                failed.add(left)
            }
            pending = synchronized(failed) { ArrayList(failed) }
            round++
        }
        return pending
    }
}
