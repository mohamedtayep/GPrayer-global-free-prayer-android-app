package com.gprayer.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** The download queue: retries, bounded parallelism, skipping and resuming. */
class MushafQueueTest {

    @Test
    fun retriesFlakyPagesAndFinishesTheWholeSet() {
        val attempts = ConcurrentHashMap<Int, Int>()
        val queue = MushafQueue(
            concurrency = 5,
            attempts = 3,
            fetch = { page ->
                val n = attempts.merge(page, 1, Int::plus) ?: 1
                // Every 7th page fails twice before it loads.
                n >= 3 || page % 7 != 0
            },
            sleep = {}
        )
        val missing = queue.run((1..604).toList())
        assertTrue("nothing should be left: $missing", missing.isEmpty())
        assertEquals(604, attempts.size)
        assertTrue(attempts.values.all { it <= 3 })
        assertEquals(3, attempts[7])
    }

    @Test
    fun skipsAPageThatNeverLoadsAndStillFinishesTheRest() {
        val queue = MushafQueue(
            concurrency = 4,
            attempts = 3,
            fetch = { page -> page != 42 },
            sleep = {}
        )
        val missing = queue.run((1..604).toList())
        assertEquals(listOf(42), missing)
    }

    @Test
    fun neverKeepsMoreRequestsInFlightThanTheLimit() {
        val inFlight = AtomicInteger(0)
        val peak = AtomicInteger(0)
        val queue = MushafQueue(
            concurrency = 5,
            attempts = 1,
            fetch = {
                val now = inFlight.incrementAndGet()
                peak.updateAndGet { max -> maxOf(max, now) }
                Thread.sleep(2)
                inFlight.decrementAndGet()
                true
            },
            sleep = {}
        )
        queue.run((1..120).toList())
        assertTrue("peak was ${peak.get()}", peak.get() <= 5)
    }

    @Test
    fun resumesOnlyThePagesThatAreStillMissing() {
        val asked = Collections.synchronizedList(ArrayList<Int>())
        val queue = MushafQueue(concurrency = 3, attempts = 1, fetch = { page -> asked.add(page); true }, sleep = {})
        val missing = queue.run(listOf(73, 74, 601, 604))
        assertTrue(missing.isEmpty())
        assertEquals(listOf(73, 74, 601, 604), asked.sorted())
    }

    @Test
    fun stopsWhenCancelled() {
        val counter = AtomicInteger(0)
        val queue = MushafQueue(
            concurrency = 2,
            attempts = 1,
            fetch = { counter.incrementAndGet(); true },
            sleep = {},
            cancelled = { counter.get() >= 10 }
        )
        val missing = queue.run((1..604).toList())
        assertTrue("should not have fetched the whole set", counter.get() < 604)
        assertTrue(missing.isNotEmpty())
    }
}
