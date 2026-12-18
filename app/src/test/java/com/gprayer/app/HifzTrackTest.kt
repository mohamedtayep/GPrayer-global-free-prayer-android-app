package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.ArabicText
import com.gprayer.app.core.Backup
import com.gprayer.app.core.HifzGrade
import com.gprayer.app.core.HifzItem
import com.gprayer.app.core.HifzDraw
import com.gprayer.app.core.HifzPrefs
import com.gprayer.app.core.HifzReminder
import com.gprayer.app.core.HifzScheduler
import com.gprayer.app.core.KhatmaScheduler
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.QuranRepository
import com.gprayer.app.core.ReadingPosition
import com.gprayer.app.core.RecitationController
import com.gprayer.app.core.RecitationSequence
import com.gprayer.app.core.WordHiding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * The track B work: the recitation order, the memorisation arithmetic, the self test,
 * the reading position, and the promise that progress survives a backup round trip.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class HifzTrackTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        Prefs.init(context)
        Prefs.cache().edit().clear().apply()
    }

    // ---- recitation order -------------------------------------------------

    @Test
    fun sequence_repeatsEachAyahThenTheRange() {
        val sequence = RecitationSequence()
        sequence.start(fromAyah = 2, toAyah = 3, rounds = 2, ayahPlays = 2)
        assertEquals(2 to 1, sequence.peek())
        assertTrue(sequence.next())   // 2:2
        assertEquals(2, sequence.ayah)
        assertEquals(2, sequence.play)
        assertTrue(sequence.next())   // 3:1
        assertEquals(3, sequence.ayah)
        assertEquals(1, sequence.round)
        assertTrue(sequence.next())   // 3:2
        assertTrue(sequence.next())   // round 2 starts at 2
        assertEquals(2, sequence.ayah)
        assertEquals(2, sequence.round)
        assertTrue(sequence.next())
        assertTrue(sequence.next())
        assertTrue(sequence.next())
        assertFalse(sequence.next())  // done after 2 rounds
    }

    @Test
    fun sequence_singleAyahSingleRound_finishesImmediately() {
        val sequence = RecitationSequence()
        sequence.start(5, 5, rounds = 1, ayahPlays = 1)
        assertFalse(sequence.next())
    }

    @Test
    fun controller_selectionIsPublishedBeforePlaying() {
        val controller = RecitationController.create(context)
        val seen = ArrayList<Int>()
        controller.addListener(object : RecitationController.Listener {
            override fun onState(state: com.gprayer.app.core.RecitationState) {
                seen.add(state.ayah)
            }
        })
        controller.select(2, 255, 257)
        assertEquals(255, controller.state.fromAyah)
        assertEquals(257, controller.state.toAyah)
        assertEquals(255, controller.state.ayah)
        assertFalse(controller.state.playing)
        assertTrue(seen.contains(255))
        controller.setRepeatAyah(3)
        assertEquals(3, controller.state.ayahPlays)
        controller.setRepeatRange(2)
        assertEquals(2, controller.state.rounds)
        controller.setSpeed(1.5f)
        assertEquals(1.5f, controller.state.speed, 0.001f)
        controller.stop()
    }

    // ---- spaced repetition ------------------------------------------------

    @Test
    fun scheduler_goodMovesUpTheLadder() {
        val item = HifzItem(2, 1, strength = 0, dueDay = 0, hidePercent = 40)
        val next = HifzScheduler.review(item, HifzGrade.GOOD, today = 100)
        assertEquals(1, next.strength)
        assertEquals(107, next.dueDay)     // good is a week out
        assertEquals(50, next.hidePercent)
        assertEquals(1, next.reps)
    }

    @Test
    fun scheduler_againBringsItBackTomorrowAndUncovers() {
        val item = HifzItem(2, 1, strength = 3, dueDay = 0, hidePercent = 80)
        val next = HifzScheduler.review(item, HifzGrade.AGAIN, today = 100)
        assertEquals(2, next.strength)
        assertEquals(101, next.dueDay)
        assertEquals(60, next.hidePercent)
        assertEquals(1, next.lapses)
    }

    @Test
    fun scheduler_easyJumpsTwoRungs() {
        val next = HifzScheduler.review(HifzItem(1, 1, strength = 0), HifzGrade.EASY, today = 10)
        assertEquals(2, next.strength)
        assertEquals(24, next.dueDay)      // easy is at least a fortnight
    }

    @Test
    fun scheduler_neverRunsOffTheLadder() {
        var item = HifzItem(1, 1, strength = HifzScheduler.LADDER.size - 1, hidePercent = 100)
        item = HifzScheduler.review(item, HifzGrade.EASY, today = 5)
        assertEquals(HifzScheduler.LADDER.size - 1, item.strength)
        assertEquals(100, item.hidePercent)
    }

    @Test
    fun due_isOldestFirstAndCapped() {
        val items = listOf(
            HifzItem(1, 1, dueDay = 12),
            HifzItem(1, 2, dueDay = 9),
            HifzItem(1, 3, dueDay = 30)
        )
        val due = HifzScheduler.due(items, today = 12, limit = 10)
        assertEquals(listOf(2, 1), due.map { it.ayah })
        assertEquals(1, HifzScheduler.due(items, today = 12, limit = 1).size)
    }

    @Test
    fun solidPercent_countsStrengthFourAndAbove() {
        val items = listOf(
            HifzItem(1, 1, strength = 5),
            HifzItem(1, 2, strength = 4),
            HifzItem(1, 3, strength = 1),
            HifzItem(1, 4, strength = 0)
        )
        assertEquals(50, HifzScheduler.solidPercent(items))
        assertEquals(0, HifzScheduler.solidPercent(emptyList()))
    }

    // ---- word hiding ------------------------------------------------------

    @Test
    fun hiding_neverCoversTheFirstWord() {
        for (percent in intArrayOf(20, 40, 60, 80, 100)) {
            val hidden = WordHiding.hiddenIndexes(9, percent)
            assertFalse("first word hidden at $percent%", hidden.contains(0))
        }
    }

    @Test
    fun hiding_coversRoughlyTheAskedShare() {
        val count = 10
        assertEquals(2, WordHiding.hiddenIndexes(count, 20).size)
        assertEquals(4, WordHiding.hiddenIndexes(count, 40).size)
        assertEquals(9, WordHiding.hiddenIndexes(count, 100).size)  // all but the first
        assertTrue(WordHiding.hiddenIndexes(1, 100).isEmpty())
        assertTrue(WordHiding.hiddenIndexes(5, 0).isEmpty())
    }

    @Test
    fun hiding_keepsTheLengthOfTheWord() {
        val word = "الرَّحْمَنِ"
        val mask = WordHiding.mask(word)
        assertEquals(ArabicText.stripMarks(word).length, mask.length)
        assertTrue(mask.all { it == '\u2022' })
    }

    @Test
    fun hiding_renderRevealsOnlyWhatWasAsked() {
        val words = listOf("بسم", "الله", "الرحمن", "الرحيم")
        val hidden = setOf(1, 2)
        val closed = WordHiding.render(words, hidden)
        assertTrue(closed.startsWith("بسم "))
        assertFalse(closed.contains("الله"))
        val revealed = WordHiding.render(words, hidden, revealed = setOf(1))
        assertTrue(revealed.contains("الله"))
        assertFalse(revealed.contains("الرحمن"))
    }

    @Test
    fun hiding_realAyahSplitsIntoWords() {
        val text = QuranRepository.ayah(context, 1, 1)
        val words = WordHiding.words(text)
        assertTrue("expected several words, got ${words.size}", words.size >= 3)
        assertFalse(words.any { it.contains('\u06DD') })
    }

    // ---- comparing answers ------------------------------------------------

    @Test
    fun arabic_ignoresDiacriticsAndAlefShapes() {
        assertTrue(ArabicText.matches("الرحمن الرحيم", "الرَّحْمَنِ الرَّحِيمِ"))
        assertTrue(ArabicText.matches("انزلنا", "أَنزَلْنَا"))
        assertFalse(ArabicText.matches("الرحيم", "الرحمن"))
        assertEquals(100, ArabicText.score("كتاب", "كِتَاب"))
        assertEquals(0, ArabicText.score("", "كتاب"))
    }

    // ---- self test --------------------------------------------------------

    // ---- reading position -------------------------------------------------

    @Test
    fun position_roundTripsAndCrossesSurahs() {
        ReadingPosition.set(context, 2, 255, page = 42)
        val spot = ReadingPosition.get(context)
        assertNotNull(spot)
        assertEquals(2, spot!!.surah)
        assertEquals(255, spot.ayah)
        assertEquals(42, spot.page)
        assertTrue(spot.at > 0L)

        assertEquals(2 to 256, ReadingPosition.next(2, 255))
        assertEquals(3 to 1, ReadingPosition.next(2, QuranMeta.ayahCounts[1]))
        assertEquals(1 to 7, ReadingPosition.previous(2, 1))
        assertEquals(114 to 6, ReadingPosition.next(114, 6))
    }

    @Test
    fun position_indexAndSpotAreInverses() {
        for (index in intArrayOf(1, 8, 100, 3000, 6236)) {
            val spot = ReadingPosition.at(index)
            assertEquals(index, ReadingPosition.indexOf(spot.first, spot.second))
        }
        assertEquals(ReadingPosition.TOTAL_AYAHS, ReadingPosition.indexOf(114, 6))
    }

    @Test
    fun position_countsAndListsARange() {
        val from = 2 to 1
        val to = 2 to 5
        assertEquals(5, ReadingPosition.countBetween(from, to))
        assertEquals(5, ReadingPosition.between(from, to).size)
        assertEquals(0, ReadingPosition.between(to, from).size)
        assertEquals(from, ReadingPosition.between(from, to).first())
    }


    // ---- the khatma -------------------------------------------------------

    @Test
    fun khatma_portionComesFromWhatIsLeft() {
        val today = LocalDate.of(2027, 1, 1).toEpochDay()
        KhatmaScheduler.setDuration(context, 30, today)
        assertEquals(30, KhatmaScheduler.daysLeft(context, today))
        assertEquals(208, KhatmaScheduler.dailyAyahs(context, today))   // ceil(6236/30)
        KhatmaScheduler.setDuration(context, 7, today)
        assertEquals(891, KhatmaScheduler.dailyAyahs(context, today))   // ceil(6236/7)
    }

    @Test
    fun khatma_missedDaySpreadsOverWhatIsLeft() {
        val today = LocalDate.of(2027, 1, 1).toEpochDay()
        KhatmaScheduler.setDuration(context, 10, today)
        val first = KhatmaScheduler.dailyAyahs(context, today)          // 624
        KhatmaScheduler.markRead(context, today)
        val tomorrow = today + 1
        val next = KhatmaScheduler.dailyAyahs(context, tomorrow)
        assertEquals(first, 624)
        assertEquals(6236 - 624, KhatmaScheduler.remaining(context))
        assertEquals(9, KhatmaScheduler.daysLeft(context, tomorrow))
        assertEquals(624, next)                                        // ceil(5612/9)
        // Two days missed: the same end date, a bigger daily portion.
        val afterGap = KhatmaScheduler.dailyAyahs(context, today + 3)
        assertEquals(7, KhatmaScheduler.daysLeft(context, today + 3))
        assertEquals(802, afterGap)                                    // ceil(5612/7)
    }

    @Test
    fun khatma_endDateSetsTheDays() {
        val today = LocalDate.of(2027, 1, 1).toEpochDay()
        KhatmaScheduler.setEndDate(context, LocalDate.of(2027, 1, 7), today)
        assertEquals(7, KhatmaScheduler.daysLeft(context, today))
        assertEquals(KhatmaScheduler.Mode.DATE, KhatmaScheduler.plan(context, today).mode)
    }

    @Test
    fun khatma_statusFollowsTheStraightLine() {
        val today = LocalDate.of(2027, 1, 1).toEpochDay()
        KhatmaScheduler.setDuration(context, 10, today)
        // Nothing read on day one: behind.
        val (status, amount) = KhatmaScheduler.status(context, today)
        assertEquals(KhatmaScheduler.Status.BEHIND, status)
        assertTrue(amount > 0)
        // Reading the portion every day closes the plan, and the portion shrinks as the
        // days run out instead of overshooting the mushaf.
        var day = today
        var guard = 0
        while (KhatmaScheduler.remaining(context) > 0 && guard < 40) {
            KhatmaScheduler.markRead(context, day)
            day++
            guard++
        }
        assertEquals(0, KhatmaScheduler.remaining(context))
        assertEquals(0, KhatmaScheduler.dailyAyahs(context, day))
        assertEquals(100, KhatmaScheduler.progressPercent(context))
        assertTrue(guard <= 11)
    }

    @Test
    fun khatma_pagesMigrateToAyahsOnce() {
        val today = LocalDate.of(2027, 1, 1).toEpochDay()
        Prefs.khatmaPagesDone = 302          // half the mushaf, in the old counting
        Prefs.khatmaStart = today - 5
        Prefs.khatmaDays = 30
        val plan = KhatmaScheduler.plan(context, today)
        assertEquals(3118, plan.done)        // 302 * 6236 / 604
        assertEquals(today - 5, plan.start)
    }

    // ---- plan and backup --------------------------------------------------


    @Test
    fun planDays_roundTripIncludesSunday() {
        HifzPrefs.setPlanDays(context, setOf(java.time.DayOfWeek.SUNDAY, java.time.DayOfWeek.MONDAY))
        assertEquals(
            setOf(java.time.DayOfWeek.SUNDAY, java.time.DayOfWeek.MONDAY),
            HifzPrefs.planDays(context)
        )
        HifzPrefs.setPlanDays(context, java.time.DayOfWeek.values().toSet())
        assertEquals(7, HifzPrefs.planDays(context).size)
    }

    @Test
    fun plan_seedsEveryAyahOnce() {
        HifzPrefs.setPlan(context, surah = 112, from = 1, to = 4)
        val plan = HifzPrefs.plan(context)
        assertEquals(112, plan.surah)
        assertEquals(4, plan.ayahCount)
        assertEquals(4, HifzPrefs.items(context).size)
        // Seeding again must not duplicate or reset.
        HifzPrefs.save(context, HifzItem(112, 2, strength = 3, dueDay = 999))
        HifzPrefs.setPlan(context, surah = 112, from = 1, to = 4)
        assertEquals(4, HifzPrefs.items(context).size)
        assertEquals(3, HifzPrefs.item(context, 112, 2)!!.strength)
    }

    @Test
    fun plan_progressSurvivesBackupRoundTrip() {
        HifzPrefs.setPlan(context, surah = 112, from = 1, to = 4)
        HifzPrefs.save(context, HifzItem(112, 1, strength = 4, dueDay = 555, reps = 6, hidePercent = 90))
        HifzPrefs.setDailyTarget(context, 5)
        HifzPrefs.touchDay(context, today = 20000)

        val exported = Backup.exportJson(context)
        assertTrue(exported.contains("hifz_items"))

        Prefs.cache().edit().clear().apply()
        assertTrue(HifzPrefs.items(context).isEmpty())

        val applied = Backup.importJson(context, exported)
        assertTrue("nothing imported", applied > 0)
        val restored = HifzPrefs.item(context, 112, 1)
        assertNotNull(restored)
        assertEquals(4, restored!!.strength)
        assertEquals(555L, restored.dueDay)
        assertEquals(90, restored.hidePercent)
        assertEquals(5, HifzPrefs.dailyTarget(context))
        assertEquals(1, HifzPrefs.streak(context))
    }

    @Test
    fun streak_countsConsecutiveDaysOnly() {
        val day = LocalDate.of(2026, 12, 20).toEpochDay()
        assertEquals(1, HifzPrefs.touchDay(context, day))
        assertEquals(1, HifzPrefs.touchDay(context, day))        // same day, no change
        assertEquals(2, HifzPrefs.touchDay(context, day + 1))
        assertEquals(1, HifzPrefs.touchDay(context, day + 5))    // gap restarts
    }

    // ---- random questions from the whole mushaf ---------------------------

    @Test
    fun draw_isDistinctAndInsideTheMushaf() {
        val drawn = HifzDraw.session(java.util.Random(11), 20)
        assertEquals(20, drawn.size)
        assertEquals(20, drawn.map { it.key }.toSet().size)
        for (spot in drawn) {
            assertTrue(spot.surah in 1..QuranMeta.SURAH_COUNT)
            assertTrue(spot.ayah in 1..QuranMeta.ayahCounts[spot.surah - 1])
        }
    }

    @Test
    fun draw_sameSeedGivesTheSameAyahs() {
        val a = HifzDraw.session(java.util.Random(5), 8).map { it.key }
        val b = HifzDraw.session(java.util.Random(5), 8).map { it.key }
        assertEquals(a, b)
    }

    @Test
    fun draw_skipsWhatWasAlreadyAnswered() {
        val first = HifzDraw.session(java.util.Random(3), 6)
        val avoid = first.map { it.key }.toSet()
        val second = HifzDraw.session(java.util.Random(3), 6, avoid)
        assertTrue(second.none { it.key in avoid })
    }

    @Test
    fun draw_spreadsOverSurahs() {
        val drawn = HifzDraw.spreadSession(java.util.Random(9), 10)
        assertEquals(10, drawn.size)
        assertEquals(10, drawn.map { it.key }.toSet().size)
        assertTrue("expected several surahs", drawn.map { it.surah }.toSet().size >= 5)
    }

    @Test
    fun draw_reachesEveryPartOfTheMushaf() {
        val random = java.util.Random(21)
        val seen = HashSet<Int>()
        repeat(60) { seen.addAll(HifzDraw.session(random, 20).map { it.surah }) }
        assertTrue("only " + seen.size + " surahs reached", seen.size > 40)
        assertTrue(seen.any { it <= 5 })
        assertTrue(seen.any { it >= 100 })
    }

    // ---- the reminders the plans are built on -----------------------------

    @Test
    fun reminder_nextFireLandsOnAPlanDayAtTheHour() {
        val monday = java.time.ZonedDateTime.of(2026, 12, 21, 9, 0, 0, 0, java.time.ZoneId.of("Africa/Cairo"))
        val next = HifzReminder.nextFire(monday, 20, setOf(java.time.DayOfWeek.MONDAY))
        assertEquals(java.time.DayOfWeek.MONDAY, next.dayOfWeek)
        assertEquals(20, next.hour)
        assertEquals(21, next.dayOfMonth)
        val wednesday = HifzReminder.nextFire(monday, 6, setOf(java.time.DayOfWeek.WEDNESDAY))
        assertEquals(java.time.DayOfWeek.WEDNESDAY, wednesday.dayOfWeek)
        assertEquals(23, wednesday.dayOfMonth)
    }

    @Test
    fun reminder_pastTheHourMovesToTomorrow() {
        val evening = java.time.ZonedDateTime.of(2026, 12, 21, 22, 30, 0, 0, java.time.ZoneId.of("Africa/Cairo"))
        val next = HifzReminder.nextFire(evening, 6, emptySet())
        assertEquals(22, next.dayOfMonth)
        assertEquals(6, next.hour)
    }

    @Test
    fun khatma_portionLabelNamesTheRunThatIsLeft() {
        val today = LocalDate.of(2027, 1, 1).toEpochDay()
        KhatmaScheduler.setDuration(context, 30, today)
        val start = KhatmaScheduler.portionStart(context, today)
        assertEquals(1 to 1, start)
        val end = KhatmaScheduler.portionEnd(context, today)
        assertEquals(208, ReadingPosition.countBetween(start, end))
        // 208 ayahs run from the Fatiha into the Cow, so the label names both ends.
        val label = KhatmaScheduler.portionLabel(context, today)
        assertTrue("label was " + label, label.startsWith(QuranMeta.names[0]))
        assertTrue("label was " + label, label.contains(QuranMeta.names[1]))
        assertTrue("label was " + label, label.contains("\u2190"))
    }

    // ---- what the notifications actually say ------------------------------

    @Test
    fun khatmaNotification_carriesThePortionAndBothActions() {
        Prefs.khatmaReminderHour = 20
        KhatmaScheduler.setDuration(context, 30)
        com.gprayer.app.notify.KhatmaReceiver().onReceive(context, android.content.Intent())

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        val posted = org.robolectric.Shadows.shadowOf(manager).allNotifications
        assertEquals(1, posted.size)
        val notification = posted.first()
        assertEquals(2, notification.actions.size)
        val title = notification.extras.getCharSequence(android.app.Notification.EXTRA_TITLE).toString()
        val text = notification.extras.getCharSequence(android.app.Notification.EXTRA_TEXT).toString()
        assertTrue("title was " + title, title.contains("\u0627\u0644\u062e\u062a\u0645\u0629"))
        assertTrue("text was " + text, text.contains("\u0662\u0660\u0668"))
        assertTrue("text was " + text, text.contains(QuranMeta.names[0]))
    }

    @Test
    fun hifzReminder_saysHowMuchIsDueAndOffersAWayIn() {
        HifzPrefs.setPlan(context, surah = 2, from = 25, to = 29)
        HifzPrefs.setReminderHour(context, 6)
        HifzReminder.notifyNow(context)

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        val posted = org.robolectric.Shadows.shadowOf(manager).allNotifications
        assertEquals(1, posted.size)
        val notification = posted.first()
        assertEquals(2, notification.actions.size)
        val text = notification.extras.getCharSequence(android.app.Notification.EXTRA_TEXT).toString()
        assertTrue("text was " + text, text.contains("\u0665"))
        assertTrue("text was " + text, text.contains(QuranMeta.names[1]))
    }

    @Test
    fun hifzReminder_staysQuietWhenNothingIsDue() {
        HifzPrefs.setPlan(context, surah = 2, from = 25, to = 29)
        HifzPrefs.setReminderHour(context, 6)
        val far = LocalDate.now().toEpochDay() + 7
        HifzPrefs.saveAll(context, HifzPrefs.items(context).map { it.copy(dueDay = far, strength = 5) })
        HifzReminder.notifyNow(context)

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        assertEquals(0, org.robolectric.Shadows.shadowOf(manager).allNotifications.size)
    }
}
