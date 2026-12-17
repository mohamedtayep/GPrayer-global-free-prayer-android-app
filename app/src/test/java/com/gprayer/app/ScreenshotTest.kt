package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.os.Looper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.AdhkarChapterActivity
import com.gprayer.app.ui.HadithChapterActivity
import com.gprayer.app.ui.IndexActivity
import com.gprayer.app.ui.LibraryActivity
import com.gprayer.app.ui.MainActivity
import com.gprayer.app.ui.MonthActivity
import com.gprayer.app.ui.QiblaActivity
import com.gprayer.app.ui.SettingsActivity
import com.gprayer.app.widget.WidgetRenderer
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.Shadows
import org.robolectric.shadows.ShadowDialog
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenshotTest {

    private val outDir: File by lazy {
        val dir = File("build/screenshots")
        dir.mkdirs()
        dir
    }

    private fun context(): Context {
        val c = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(c)
        Prefs.lat = 30.0444
        Prefs.lon = 31.2357
        Prefs.city = "القاهرة"
        Prefs.hasLocation = true
        Prefs.firstRunDone = true
        Prefs.method = com.gprayer.app.core.CalcMethod.EGYPTIAN
        return c
    }

    private fun save(bitmap: Bitmap, name: String) {
        val file = File(outDir, name)
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("saved ${file.absolutePath} ${bitmap.width}x${bitmap.height}")
    }

    private fun renderActivity(activity: android.app.Activity, name: String) {
        val decor: View = activity.window.decorView
        val width = 1080
        val height = 2280
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, width, height)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        decor.draw(canvas)
        save(bitmap, name)
    }

    @Test
    fun widgetSizes() {
        val c = context()
        save(WidgetRenderer.render(c, 110, 110, true), "widget_2x2_dark.png")
        save(WidgetRenderer.render(c, 250, 110, true), "widget_4x2_dark.png")
        save(WidgetRenderer.render(c, 250, 250, true), "widget_4x4_dark.png")
        save(WidgetRenderer.render(c, 110, 250, true), "widget_2x4_dark.png")
        save(WidgetRenderer.render(c, 250, 250, false), "widget_4x4_light.png")
        save(WidgetRenderer.render(c, 250, 110, false), "widget_4x2_light.png")
    }

    @Test
    fun widgetStyles() {
        val c = context()
        save(WidgetRenderer.render(c, 250, 250, true, "geometric"), "widget_geo_4x4_dark.png")
        save(WidgetRenderer.render(c, 250, 110, true, "geometric"), "widget_geo_4x2_dark.png")
        save(WidgetRenderer.render(c, 110, 110, true, "geometric"), "widget_geo_2x2_dark.png")
        save(WidgetRenderer.render(c, 250, 250, true, "ornament"), "widget_orn_4x4_dark.png")
        save(WidgetRenderer.render(c, 250, 110, true, "ornament"), "widget_orn_4x2_dark.png")
        save(WidgetRenderer.render(c, 110, 110, true, "ornament"), "widget_orn_2x2_dark.png")
        save(WidgetRenderer.render(c, 250, 250, false, "geometric"), "widget_geo_4x4_light.png")
        save(WidgetRenderer.render(c, 250, 250, false, "ornament"), "widget_orn_4x4_light.png")
    }

    @Test
    fun quranList() {
        context()
        val controller = Robolectric.buildActivity(com.gprayer.app.ui.QuranActivity::class.java).setup()
        renderActivity(controller.get(), "app_quran_list.png")
    }

    @Test
    fun quranReader() {
        context()
        val intent = android.content.Intent(
            ApplicationProvider.getApplicationContext(),
            com.gprayer.app.ui.QuranReaderActivity::class.java
        ).putExtra("surah", 18).putExtra("ayah", 1)
        val controller = Robolectric.buildActivity(com.gprayer.app.ui.QuranReaderActivity::class.java, intent).setup()
        renderActivity(controller.get(), "app_quran_reader.png")
    }

    @Test
    fun mushafArtworkPages() {
        context()
        Prefs.theme = AppTheme.LIGHT
        Prefs.mushafImages = true
        for (page in intArrayOf(1, 500, 604)) {
            val intent = android.content.Intent(
                ApplicationProvider.getApplicationContext(),
                com.gprayer.app.ui.QuranReaderActivity::class.java
            ).putExtra("page", page)
            val controller = Robolectric.buildActivity(com.gprayer.app.ui.QuranReaderActivity::class.java, intent).setup()
            val rootView = controller.get().findViewById<android.view.ViewGroup>(android.R.id.content)
            fun dump(v: android.view.View, depth: Int) {
                val loc = IntArray(2); v.getLocationInWindow(loc)
                println("TREE " + " ".repeat(depth) + v.javaClass.simpleName + " id=" + v.id +
                    " vis=" + v.visibility + " x=" + loc[0] + " y=" + loc[1] + " w=" + v.width + " h=" + v.height)
                if (v is android.view.ViewGroup) for (i in 0 until v.childCount) dump(v.getChildAt(i), depth + 1)
            }
            dump(rootView, 0)
            renderActivity(controller.get(), "app_mushaf_page_" + page + ".png")
            controller.pause().stop().destroy()
        }
        Prefs.theme = AppTheme.DARK
    }

    @Test
    fun quranReaderLightFullPage() {
        context()
        Prefs.theme = AppTheme.LIGHT
        Prefs.quranPageMode = true
        Prefs.quranLastPage = 3
        val intent = android.content.Intent(
            ApplicationProvider.getApplicationContext(),
            com.gprayer.app.ui.QuranReaderActivity::class.java
        ).putExtra("page", 3)
        val controller = Robolectric.buildActivity(com.gprayer.app.ui.QuranReaderActivity::class.java, intent).setup()
        renderActivity(controller.get(), "app_quran_reader_light.png")
        Prefs.theme = AppTheme.DARK
    }

    @Test
    fun sunnahScreen() {
        context()
        val controller = Robolectric.buildActivity(com.gprayer.app.ui.SunnahActivity::class.java).setup()
        renderActivity(controller.get(), "app_sunnah.png")
    }

    @Test
    fun quranExtras() {
        context()
        val idx = Robolectric.buildActivity(com.gprayer.app.ui.QuranIndexActivity::class.java).setup()
        renderActivity(idx.get(), "app_quran_index.png")
        com.gprayer.app.core.ReadingHistory.record(
            ApplicationProvider.getApplicationContext(), 18, 10
        )
        com.gprayer.app.core.ReadingHistory.record(
            ApplicationProvider.getApplicationContext(), 2, 255
        )
        com.gprayer.app.core.ReadingHistory.addMark(
            ApplicationProvider.getApplicationContext(), 36, 58
        )
        val log = Robolectric.buildActivity(com.gprayer.app.ui.ReadingLogActivity::class.java).setup()
        renderActivity(log.get(), "app_reading_log.png")
    }

    @Test
    fun readingMarks() {
        context()
        Prefs.language = "ar"
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        com.gprayer.app.core.ReadingHistory.addMark(ctx, 2, 45)
        com.gprayer.app.core.ReadingHistory.addMark(ctx, 18, 10)
        com.gprayer.app.core.ReadingHistory.addMark(ctx, 36, 58)
        val controller = Robolectric.buildActivity(
            com.gprayer.app.ui.ReadingLogActivity::class.java
        ).setup()
        val activity = controller.get()
        val marks = activity.javaClass.getDeclaredField("showingMarks")
        marks.isAccessible = true
        marks.setBoolean(activity, true)
        val reload = activity.javaClass.getDeclaredMethod("reload")
        reload.isAccessible = true
        reload.invoke(activity)
        idle()
        renderActivity(activity, "app_reading_marks.png")
    }

    @Test
    fun onboardingScreen() {
        context()
        val controller = Robolectric.buildActivity(com.gprayer.app.ui.OnboardingActivity::class.java).setup()
        renderActivity(controller.get(), "app_onboarding.png")
    }

    @Test
    fun readerFontSizes() {
        val c = context()
        for (size in floatArrayOf(16f, 40f)) {
            com.gprayer.app.core.Prefs.quranFontSize = size
            val intent = android.content.Intent(
                ApplicationProvider.getApplicationContext(),
                com.gprayer.app.ui.QuranReaderActivity::class.java
            ).putExtra("surah", 18).putExtra("ayah", 1)
            val controller = Robolectric.buildActivity(
                com.gprayer.app.ui.QuranReaderActivity::class.java, intent
            ).setup()
            renderActivity(controller.get(), "app_reader_" + size.toInt() + "sp.png")
        }
        com.gprayer.app.core.Prefs.quranFontSize = 22f
    }

    @Test
    fun launcherIcon() {
        val c = context()
        val drawable = androidx.core.content.res.ResourcesCompat.getDrawable(c.resources, R.drawable.ic_launcher_seal, null)!!
        val bitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xFF14110E.toInt())
        drawable.setBounds(0, 0, 512, 512)
        drawable.draw(canvas)
        save(bitmap, "icon_512.png")
        val small = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888)
        val smallCanvas = Canvas(small)
        smallCanvas.drawColor(0xFF14110E.toInt())
        drawable.setBounds(0, 0, 144, 144)
        drawable.draw(smallCanvas)
        save(small, "icon_48dp.png")
    }

    @Test
    fun mainScreen() {
        context()
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        renderActivity(controller.get(), "app_main.png")
    }

    @Test
    fun settingsScreen() {
        context()
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        renderActivity(controller.get(), "app_settings.png")
    }

    private fun findScroll(view: View): android.widget.ScrollView? {
        if (view is android.widget.ScrollView) return view
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) {
                val found = findScroll(view.getChildAt(i))
                if (found != null) return found
            }
        }
        return null
    }

    @Test
    fun settingsBottom() {
        context()
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        val decor: View = activity.window.decorView
        val width = 1080
        val height = 2280
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, width, height)
        val scroll = findScroll(decor)
        if (scroll != null) {
            val inner = scroll.getChildAt(0)
            scroll.scrollTo(0, maxOf(0, inner.height - scroll.height))
            decor.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
            )
            decor.layout(0, 0, width, height)
        }
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        decor.draw(Canvas(bitmap))
        save(bitmap, "app_settings_contact.png")
    }

    @Test
    fun monthScreen() {
        context()
        val controller = Robolectric.buildActivity(MonthActivity::class.java).setup()
        renderActivity(controller.get(), "app_month.png")
    }

    @Test
    fun qiblaScreen() {
        context()
        val controller = Robolectric.buildActivity(QiblaActivity::class.java).setup()
        renderActivity(controller.get(), "app_qibla.png")
    }

    // ------------------------------------------------------- library and index

    private fun idle() {
        Thread.sleep(2500)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun libraryScreen() {
        context()
        Prefs.theme = AppTheme.DARK
        val controller = Robolectric.buildActivity(LibraryActivity::class.java).setup()
        idle()
        renderActivity(controller.get(), "app_library.png")
    }

    @Test
    fun librarySunan() {
        context()
        Prefs.theme = AppTheme.DARK
        val controller = Robolectric.buildActivity(LibraryActivity::class.java).setup()
        val activity = controller.get()
        val chips = activity.findViewById<android.widget.LinearLayout>(R.id.chipRow)
        var clicked = false
        for (rowIndex in 0 until chips.childCount) {
            val row = chips.getChildAt(rowIndex) as? android.view.ViewGroup ?: continue
            for (chipIndex in 0 until row.childCount) {
                val chip = row.getChildAt(chipIndex) as? android.widget.TextView ?: continue
                if (chip.text.toString().contains(activity.getString(R.string.lib_tab_sunan))) {
                    chip.performClick()
                    clicked = true
                    break
                }
            }
            if (clicked) break
        }
        idle()
        renderActivity(activity, "app_library_sunan.png")
    }

    @Test
    fun hadithChapter() {
        context()
        Prefs.theme = AppTheme.DARK
        val intent = Intent(ApplicationProvider.getApplicationContext<Context>(), HadithChapterActivity::class.java)
            .putExtra(HadithChapterActivity.EXTRA_KEY, "bukhari")
            .putExtra(HadithChapterActivity.EXTRA_CHAPTER, 1)
            .putExtra(HadithChapterActivity.EXTRA_TITLE, "كتاب بدء الوحي")
        val controller = Robolectric.buildActivity(HadithChapterActivity::class.java, intent).setup()
        idle()
        renderActivity(controller.get(), "app_hadith_chapter.png")
    }

    @Test
    fun adhkarChapter() {
        context()
        Prefs.theme = AppTheme.DARK
        val intent = Intent(ApplicationProvider.getApplicationContext<Context>(), AdhkarChapterActivity::class.java)
            .putExtra(AdhkarChapterActivity.EXTRA_ID, 27)
            .putExtra(AdhkarChapterActivity.EXTRA_TITLE, "أذكار الصباح والمساء")
        val controller = Robolectric.buildActivity(AdhkarChapterActivity::class.java, intent).setup()
        idle()
        renderActivity(controller.get(), "app_adhkar_chapter.png")
    }

    @Test
    fun indexScreen() {
        context()
        Prefs.theme = AppTheme.DARK
        val controller = Robolectric.buildActivity(IndexActivity::class.java).setup()
        val activity = controller.get()
        val input = activity.findViewById<android.widget.EditText>(R.id.searchInput)
        input.setText("الكهف")
        idle()
        renderActivity(activity, "app_index_search.png")
    }

    @Test
    fun indexIdle() {
        context()
        Prefs.theme = AppTheme.DARK
        val controller = Robolectric.buildActivity(IndexActivity::class.java).setup()
        idle()
        renderActivity(controller.get(), "app_index_idle.png")
    }

    @Test
    fun settingsThemes() {
        context()
        for (theme in AppTheme.values()) {
            Prefs.theme = theme
            val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
            renderActivity(controller.get(), "app_settings_" + theme.key + ".png")
            controller.close()
        }
        Prefs.theme = AppTheme.DARK
    }

    @Test
    fun newThemes() {
        context()
        for (theme in listOf(AppTheme.GREEN, AppTheme.AQSA, AppTheme.GLASS)) {
            Prefs.theme = theme
            val controller = Robolectric.buildActivity(
                com.gprayer.app.ui.MainActivity::class.java
            ).setup()
            renderActivity(controller.get(), "app_main_" + theme.key + ".png")
            controller.close()
        }
        Prefs.theme = AppTheme.DARK
    }

    @Test
    fun widgetDesigns() {
        val c = context()
        save(WidgetRenderer.render(c, 250, 250, true, "ornament"), "widget_design_ornament.png")
        save(WidgetRenderer.render(c, 250, 110, true, "geometric"), "widget_design_geometric.png")
        save(WidgetRenderer.render(c, 110, 110, true, "minimal"), "widget_design_minimal.png")
        save(WidgetRenderer.render(c, 250, 40, true, "bar"), "widget_design_bar.png")
        save(WidgetRenderer.render(c, 250, 250, false, "ornament"), "widget_design_ornament_light.png")
        save(WidgetRenderer.render(c, 250, 110, false, "minimal"), "widget_design_minimal_wide.png")
    }

    @Test
    fun launcherIconSmall() {
        val c = context()
        val drawable = androidx.core.content.res.ResourcesCompat.getDrawable(c.resources, R.drawable.ic_launcher_seal, null)!!
        for (size in intArrayOf(512, 144, 96)) {
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(0xFF14110E.toInt())
            drawable.setBounds(0, 0, size, size)
            drawable.draw(canvas)
            save(bitmap, "icon_map_" + size + ".png")
        }
    }

    // ------------------------------------------------- settings (block 1)

    private fun findText(view: View, text: String): View? {
        if (view is android.widget.TextView && view.text?.toString() == text) return view
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) {
                val found = findText(view.getChildAt(i), text)
                if (found != null) return found
            }
        }
        return null
    }

    private fun clickRow(activity: android.app.Activity, title: String) {
        val label = findText(activity.window.decorView, title) ?: return
        val row = label.parent as? View
        row?.performClick()
    }

    private fun renderDialog(name: String) {
        val dialog = ShadowDialog.getLatestDialog()
        println("dialog=$dialog shown=${dialog?.isShowing} window=${dialog?.window}")
        if (dialog == null) return
        val decor = dialog.window?.decorView ?: return
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(1500, View.MeasureSpec.AT_MOST)
        )
        val width = maxOf(decor.measuredWidth, 300)
        val height = maxOf(decor.measuredHeight, 200)
        decor.layout(0, 0, width, height)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xFF071A20.toInt())
        decor.draw(canvas)
        save(bitmap, name)
    }

    @Test
    fun settingsTop() {
        context()
        Prefs.theme = AppTheme.DARK
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        renderActivity(controller.get(), "app_settings_top.png")
    }

    @Test
    fun settingsAdvancedOpen() {
        context()
        Prefs.theme = AppTheme.DARK
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        clickRow(activity, "متقدم")
        renderActivity(activity, "app_settings_advanced.png")
    }

    @Test
    fun settingsOffsetsDialog() {
        context()
        Prefs.theme = AppTheme.DARK
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        clickRow(activity, "تعديل المواقيت (± دقائق)")
        renderDialog("app_settings_offsets.png")
    }

    @Test
    fun settingsModesDialog() {
        context()
        Prefs.theme = AppTheme.DARK
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        clickRow(activity, "تحكم كل صلاة")
        renderDialog("app_settings_modes.png")
    }

    // ------------------------------------------------- block 2

    @Test
    fun qiblaAccuracy() {
        context()
        Prefs.theme = AppTheme.DARK
        val controller = Robolectric.buildActivity(QiblaActivity::class.java).setup()
        val activity = controller.get()
        val compass = activity.findViewById<com.gprayer.app.ui.views.QiblaCompassView>(R.id.compass)
        compass.accuracy = 1
        compass.onAccuracy?.invoke(1)
        renderActivity(activity, "app_qibla_accuracy.png")
    }

    @Test
    fun placesDialog() {
        context()
        Prefs.theme = AppTheme.DARK
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        com.gprayer.app.core.Places.save(ctx, com.gprayer.app.core.SavedPlace("البيت", 26.3369, 31.8916))
        com.gprayer.app.core.Places.save(ctx, com.gprayer.app.core.SavedPlace("الشغل", 26.5591, 31.6948))
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        clickRow(activity, "الأماكن المحفوظة")
        renderDialog("app_places_dialog.png")
    }

    @Test
    fun monthWithShare() {
        context()
        Prefs.theme = AppTheme.DARK
        val controller = Robolectric.buildActivity(MonthActivity::class.java).setup()
        renderActivity(controller.get(), "app_month.png")
    }

    @Test
    fun tasbihScreen() {
        context()
        Prefs.theme = AppTheme.DARK
        Prefs.tasbihCount = 33
        Prefs.tasbihTarget = 33
        Prefs.tasbihTotal = 412
        val controller = Robolectric.buildActivity(com.gprayer.app.ui.TasbihActivity::class.java).setup()
        idle()
        renderActivity(controller.get(), "app_tasbih.png")
    }

    @Test
    fun khatmaScreen() {
        context()
        Prefs.theme = AppTheme.DARK
        Prefs.khatmaStart = java.time.LocalDate.now().toEpochDay() - 9
        Prefs.khatmaDays = 30
        Prefs.khatmaPagesDone = 160
        Prefs.khatmaReminderHour = 21
        val controller = Robolectric.buildActivity(com.gprayer.app.ui.KhatmaActivity::class.java).setup()
        idle()
        renderActivity(controller.get(), "app_khatma.png")
    }

    @Test
    fun hadithSearchResults() {
        context()
        Prefs.theme = AppTheme.DARK
        val controller = Robolectric.buildActivity(com.gprayer.app.ui.HadithSearchActivity::class.java).setup()
        idle()
        val activity = controller.get()
        val input = activity.findViewById<android.widget.EditText>(R.id.searchInput)
        input.setText("النية")
        val list = activity.findViewById<android.widget.ListView>(R.id.searchList)
        var waited = 0
        while (list.adapter.count == 0 && waited < 120) {
            Thread.sleep(500)
            idle()
            waited += 1
        }
        println("search hits: ${list.adapter.count} after ${waited * 500}ms")
        idle()
        renderActivity(activity, "app_hadith_search.png")
    }

    @Test
    fun hadithSheetDialog() {
        context()
        Prefs.theme = AppTheme.DARK
        val intent = Intent(ApplicationProvider.getApplicationContext<Context>(), HadithChapterActivity::class.java)
            .putExtra(HadithChapterActivity.EXTRA_KEY, "bukhari")
            .putExtra(HadithChapterActivity.EXTRA_CHAPTER, 1)
            .putExtra(HadithChapterActivity.EXTRA_TITLE, "كتاب بدء الوحي")
        val controller = Robolectric.buildActivity(HadithChapterActivity::class.java, intent).setup()
        idle()
        val activity = controller.get()
        val list = activity.findViewById<android.widget.ListView>(R.id.readerList)
        list.performItemClick(list.getChildAt(0), 0, list.adapter.getItemId(0))
        idle()
        renderDialog("app_hadith_sheet.png")
    }

    @Test
    fun updateBar() {
        context()
        Prefs.theme = AppTheme.DARK
        Prefs.updateCheckedAt = System.currentTimeMillis()
        Prefs.updateVersionCode = 2
        Prefs.updateVersionName = "1.1.0"
        Prefs.updateUrl = "https://example.com/app"
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        idle()
        renderActivity(controller.get(), "app_update_bar.png")
    }

    @Test
    fun updateCheckDialog() {
        context()
        Prefs.theme = AppTheme.DARK
        Prefs.updateCheckedAt = 0L
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        val method = SettingsActivity::class.java.getDeclaredMethod(
            "showUpdateResult",
            com.gprayer.app.core.UpdateChecker.Remote::class.java
        )
        method.isAccessible = true
        method.invoke(
            activity,
            com.gprayer.app.core.UpdateChecker.Remote(2, "1.1.0", "https://example.com/app", "")
        )
        idle()
        renderDialog("app_update_dialog.png")
    }

    @Test
    fun namesScreen() {
        context()
        Prefs.theme = AppTheme.DARK
        val controller = Robolectric.buildActivity(com.gprayer.app.ui.NamesActivity::class.java).setup()
        idle()
        renderActivity(controller.get(), "app_names.png")
    }

    @Test
    fun duasScreen() {
        context()
        Prefs.theme = AppTheme.DARK
        val controller = Robolectric.buildActivity(com.gprayer.app.ui.DuasActivity::class.java).setup()
        idle()
        renderActivity(controller.get(), "app_duas.png")
    }


    @Test
    fun translatedReader() {
        context()
        Prefs.theme = AppTheme.DARK
        Prefs.translationOn = true
        val intent = Intent(ApplicationProvider.getApplicationContext<Context>(),
            com.gprayer.app.ui.QuranReaderActivity::class.java)
            .putExtra("surah", 1).putExtra("ayah", 1)
        val controller = Robolectric.buildActivity(com.gprayer.app.ui.QuranReaderActivity::class.java, intent).setup()
        idle()
        renderActivity(controller.get(), "app_reader_translation.png")
    }

    @Test
    fun tafsirDialog() {
        context()
        Prefs.theme = AppTheme.DARK
        val intent = Intent(ApplicationProvider.getApplicationContext<Context>(),
            com.gprayer.app.ui.QuranReaderActivity::class.java)
            .putExtra("surah", 1).putExtra("ayah", 1)
        val controller = Robolectric.buildActivity(com.gprayer.app.ui.QuranReaderActivity::class.java, intent).setup()
        idle()
        val activity = controller.get()
        val method = com.gprayer.app.ui.QuranReaderActivity::class.java.getDeclaredMethod(
            "showAyah", Int::class.javaPrimitiveType, String::class.java
        )
        method.isAccessible = true
        method.invoke(activity, 1, "بِسْمِ اللَّهِ الرَّحْمَٰنِ الرَّحِيمِ")
        idle()
        renderDialog("app_tafsir_dialog.png")
    }

    @Test
    fun namesArabicOnEnglishPhone() {
        context()
        Prefs.theme = AppTheme.DARK
        Prefs.language = ""
        val controller = Robolectric.buildActivity(com.gprayer.app.ui.NamesActivity::class.java).setup()
        idle()
        renderActivity(controller.get(), "app_names_ar_default.png")
    }

    @Test
    fun mainArabic() {
        context()
        Prefs.theme = AppTheme.DARK
        Prefs.language = "ar"
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        idle()
        renderActivity(controller.get(), "app_main_ar.png")
    }

    @Test
    fun mainEnglish() {
        context()
        Prefs.theme = AppTheme.DARK
        Prefs.language = "en"
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        idle()
        renderActivity(controller.get(), "app_main_en.png")
        Prefs.language = ""
    }

    @Test
    fun settingsArabic() {
        context()
        Prefs.theme = AppTheme.DARK
        Prefs.language = "ar"
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        idle()
        renderActivity(controller.get(), "app_settings_ar.png")
    }

    @Test
    fun settingsEnglish() {
        context()
        Prefs.theme = AppTheme.DARK
        Prefs.language = "en"
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        idle()
        renderActivity(controller.get(), "app_settings_en.png")
        Prefs.language = ""
    }

    @Test
    fun namesEnglish() {
        context()
        Prefs.theme = AppTheme.DARK
        Prefs.language = "en"
        val controller = Robolectric.buildActivity(com.gprayer.app.ui.NamesActivity::class.java).setup()
        idle()
        renderActivity(controller.get(), "app_names_en.png")
        Prefs.language = ""
    }

    @Test
    fun readerPageMode() {
        context()
        Prefs.theme = AppTheme.DARK
        Prefs.language = "ar"
        val intent = Intent(
            ApplicationProvider.getApplicationContext<Context>(),
            com.gprayer.app.ui.QuranReaderActivity::class.java
        ).putExtra("surah", 2).putExtra("ayah", 1)
        val controller = Robolectric.buildActivity(
            com.gprayer.app.ui.QuranReaderActivity::class.java, intent
        ).setup()
        idle()
        val activity = controller.get()
        val modeField = activity.javaClass.getDeclaredField("pageMode")
        modeField.isAccessible = true
        modeField.setBoolean(activity, true)
        val method = activity.javaClass.getDeclaredMethod("showPage", Int::class.javaPrimitiveType)
        method.isAccessible = true
        method.invoke(activity, 3)
        idle()
        renderActivity(activity, "app_reader_page.png")
    }



    @Test
    fun readerPageDark() {
        context()
        Prefs.theme = AppTheme.DARK
        Prefs.language = "ar"
        Prefs.mushafDarkPage = true
        val intent = Intent(
            ApplicationProvider.getApplicationContext<Context>(),
            com.gprayer.app.ui.QuranReaderActivity::class.java
        ).putExtra("surah", 2).putExtra("ayah", 1)
        val controller = Robolectric.buildActivity(
            com.gprayer.app.ui.QuranReaderActivity::class.java, intent
        ).setup()
        idle()
        val activity = controller.get()
        val modeField = activity.javaClass.getDeclaredField("pageMode")
        modeField.isAccessible = true
        modeField.setBoolean(activity, true)
        val method = activity.javaClass.getDeclaredMethod("showPage", Int::class.javaPrimitiveType)
        method.isAccessible = true
        method.invoke(activity, 3)
        idle()
        renderActivity(activity, "app_reader_page_dark.png")
        Prefs.mushafDarkPage = false
    }

    @Test
    fun radioScreen() {
        val activity = org.robolectric.Robolectric.buildActivity(
            com.gprayer.app.ui.RadioActivity::class.java
        ).setup().get()
        renderActivity(activity, "app_radio.png")
    }

    @Test
    fun alarmsScreen() {
        val activity = org.robolectric.Robolectric.buildActivity(
            com.gprayer.app.ui.AlarmsActivity::class.java
        ).setup().get()
        renderActivity(activity, "app_alarms.png")
    }

    @Test
    fun indexCardsArabic() {
        context()
        Prefs.theme = AppTheme.DARK
        Prefs.language = "ar"
        val controller = Robolectric.buildActivity(IndexActivity::class.java).setup()
        idle()
        renderActivity(controller.get(), "app_index_cards_ar.png")
    }

    @Test
    fun indexCardsEnglish() {
        context()
        Prefs.theme = AppTheme.DARK
        Prefs.language = "en"
        val controller = Robolectric.buildActivity(IndexActivity::class.java).setup()
        idle()
        renderActivity(controller.get(), "app_index_cards_en.png")
        Prefs.language = ""
    }

    @Test
    fun hadithSearchRealResults() {
        context()
        Prefs.theme = AppTheme.DARK
        Prefs.language = "ar"
        val controller = Robolectric.buildActivity(com.gprayer.app.ui.HadithSearchActivity::class.java).setup()
        idle()
        val activity = controller.get()
        activity.findViewById<android.widget.EditText>(R.id.searchInput).setText("وضوء")
        val list = activity.findViewById<android.widget.ListView>(R.id.searchList)
        var waited = 0
        while (list.adapter.count == 0 && waited < 60) {
            Thread.sleep(500)
            idle()
            waited += 1
        }
        println("UI search hits: " + list.adapter.count + " after " + (waited * 500) + "ms")
        idle()
        renderActivity(activity, "app_hadith_search_results.png")
    }

    @Test
    fun readerContinuousBaqara() {
        context()
        Prefs.theme = AppTheme.DARK
        Prefs.language = "ar"
        val intent = Intent(ApplicationProvider.getApplicationContext<Context>(),
            com.gprayer.app.ui.QuranReaderActivity::class.java)
            .putExtra("surah", 2).putExtra("ayah", 1)
        val controller = Robolectric.buildActivity(com.gprayer.app.ui.QuranReaderActivity::class.java, intent).setup()
        idle()
        renderActivity(controller.get(), "app_reader_continuous.png")
    }
}
