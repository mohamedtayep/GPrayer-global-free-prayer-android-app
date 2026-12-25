package com.gprayer.app

import android.app.AlertDialog
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.ListView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.BookIndex
import com.gprayer.app.core.BookStore
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.BookActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog

/**
 * سلوك شاشة الكتاب: بتفتح، الفهرس بيتبني بالأرقام الحقيقية، الكاش بيمنع إعادة الفكّ،
 * والقفل في نص الطريق مش بيكسر حاجة.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class BookActivityTest {

    private fun intentFor(key: String): Intent =
        Intent(ApplicationProvider.getApplicationContext(), BookActivity::class.java)
            .putExtra(BookActivity.EXTRA_BOOK, key)

    /** يفتح الشاشة ويخلّي الـlooper يخلص أي شغل معلّق. */
    private fun open(key: String): BookActivity {
        val controller = Robolectric.buildActivity(BookActivity::class.java, intentFor(key)).setup()
        shadowOf(Looper.getMainLooper()).idle()
        return controller.get()
    }

    private fun rowsOf(key: String): Int {
        val book = BookStore.cached(key) ?: error("الكتاب $key مش في الكاش")
        return BookIndex.rows(book.roots, emptySet()).size
    }

    // ١) السيرة بتفتح، وفهرسها ٢١٦٣ صف.
    @Test
    fun seerahOpensWithFullIndex() {
        val activity = open(BookActivity.SEERAH)
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse("الشاشة ما اتقفلتش", activity.isFinishing)
        val book = BookStore.cached(BookActivity.SEERAH)
        assertNotNull("السيرة اتحمّلت", book)
        val rows = rowsOf(BookActivity.SEERAH)
        println("SEERAH index rows = $rows")
        assertEquals("عدد صفوف فهرس السيرة", 2163, rows)
        assertTrue("فيه صفحات", book!!.pages.size > 100)
    }

    // ٢) فتح تاني مش بيعيد الفكّ: نفس الـinstance بالظبط، وزمن أقل.
    @Test
    fun secondOpenComesFromCache() {
        open(BookActivity.SEERAH)
        shadowOf(Looper.getMainLooper()).idle()
        val first = BookStore.cached(BookActivity.SEERAH) ?: error("مش في الكاش بعد أول فتح")

        val startedAt = System.nanoTime()
        open(BookActivity.SEERAH)
        shadowOf(Looper.getMainLooper()).idle()
        val cachedMillis = (System.nanoTime() - startedAt) / 1_000_000

        val second = BookStore.cached(BookActivity.SEERAH)
        println("second open took ${cachedMillis}ms")
        assertSame("نفس الـinstance — يعني مفيش بارس تاني", first, second)
    }

    // ٣) قفل الشاشة والتحميل لسه في الطريق: مفيش كراش.
    @Test
    fun destroyWhileLoadingDoesNotCrash() {
        val controller = Robolectric.buildActivity(BookActivity::class.java, intentFor(BookActivity.SEERAH)).create()
        // نقفل قبل ما نخلّص الـsetup، وبعدين نخلّي الـlooper يفضى.
        controller.destroy()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("الشاشة اتقفلت", controller.get().isDestroyed)
    }

    // ٤) كتاب تاني (الطب النبوي): فهرسه ١٥٣ صف، والاتنين في الكاش من غير تداخل.
    @Test
    fun tibbOpensNextToSeerahWithoutInterference() {
        open(BookActivity.SEERAH)
        shadowOf(Looper.getMainLooper()).idle()
        val seerahRows = rowsOf(BookActivity.SEERAH)

        open(BookActivity.TIBB)
        shadowOf(Looper.getMainLooper()).idle()
        val tibbRows = rowsOf(BookActivity.TIBB)
        println("TIBB index rows = $tibbRows")
        assertEquals("عدد صفوف فهرس الطب النبوي", 153, tibbRows)

        assertNotSame(
            "الكتابين مش نفس الأوبجكت",
            BookStore.cached(BookActivity.SEERAH),
            BookStore.cached(BookActivity.TIBB)
        )
        assertEquals("السيرة ما اتغيّرتش بعد فتح الطب", seerahRows, rowsOf(BookActivity.SEERAH))
    }

    // ٥) الفشل: الـasset مش موجود → الشاشة بتفتح من غير كراش.
    @Test
    fun missingAssetOpensWithoutCrash() {
        // كل مفتاح معروف ليه asset، فبنختبر المسار اللي الشاشة بتعمله لما التحميل يرجّع null:
        // بتفتح بـBook فاضي وبتحطّ «الكتاب غير متاح» بدل ما ترمي.
        val activity = open("no_such_book_key")
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse("الشاشة ما اتقفلتش", activity.isFinishing)
    }

    // ٦) بعد show() الفهرس بيقف على الفصل الحالي، مش على الأول.
    @Test
    fun indexOpensAtCurrentChapter() {
        Prefs.setBookPage(BookActivity.SEERAH, 300)
        val activity = open(BookActivity.SEERAH)
        shadowOf(Looper.getMainLooper()).idle()

        val method = BookActivity::class.java.getDeclaredMethod("showIndex")
        method.isAccessible = true
        method.invoke(activity)
        shadowOf(Looper.getMainLooper()).idle()

        val dialog: AlertDialog = ShadowAlertDialog.getLatestAlertDialog()
            ?: error("الفهرس ما اتفتحش")
        val list = findListView(dialog.window!!.decorView) ?: error("مفيش ListView في الفهرس")
        shadowOf(Looper.getMainLooper()).idle()

        val book = BookStore.cached(BookActivity.SEERAH)!!
        val rows = BookIndex.rows(book.roots, emptySet())
        val current = BookIndex.currentAt(book.roots, 300)
        val here = rows.indexOfFirst { current != null && it.node.id == current.id }
        println("index: current row = $here, firstVisible = ${list.firstVisiblePosition}, selected = ${list.selectedItemPosition}")
        assertEquals("الفهرس وقف على الفصل الحالي", here, list.firstVisiblePosition)
    }

    private fun findListView(view: View): ListView? {
        if (view is ListView) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findListView(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }
}
