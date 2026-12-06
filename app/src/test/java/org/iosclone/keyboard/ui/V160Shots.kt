package org.iosclone.keyboard.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import org.iosclone.keyboard.dictionary.DictionaryEngine
import org.iosclone.keyboard.layout.KeyboardMode
import org.iosclone.keyboard.layout.LanguageLayout
import org.iosclone.keyboard.settings.DownloadedPacks
import org.iosclone.keyboard.settings.Packs
import org.iosclone.keyboard.settings.ui.DownloadedLanguagesSheet
import org.iosclone.keyboard.settings.ui.GlassBackdrop
import org.iosclone.keyboard.settings.ui.IOSAlertDialog
import org.iosclone.keyboard.settings.ui.IOSAlertSpec
import org.iosclone.keyboard.settings.ui.IOSSettingsTheme
import org.iosclone.keyboard.writingtools.WritingToolsPanelView
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp

/**
 * 1.6.0 marketing screenshots, dark mode, high resolution (xxxhdpi): every new dialog and
 * screen. Writes to marketing/screenshots/v1.6.0 only when -Dshowcase.dir is given:
 *   ./gradlew testDebugUnitTest --tests '*V160Shots*' -Dshowcase.dir=$PWD/marketing/screenshots/v1.6.0
 * Without it the screens are still built and drawn (so they're checked on every run).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-night-xxxhdpi")
class V160Shots {
    private val ctx get() = org.robolectric.RuntimeEnvironment.getApplication()
    private val repoPacks = System.getProperty("packs.dir")!!

    @Before fun fresh() {
        ctx.getSharedPreferences("ios_keyboard_prefs", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        File(ctx.filesDir, "packs").deleteRecursively()
        org.iosclone.keyboard.i18n.I18n.load(ctx, "en")
    }
    @After fun restore() { System.setProperty("packs.dir", repoPacks); Packs.fetchForTest = null }

    private fun save(name: String, bmp: Bitmap) {
        assertTrue(bmp.width > 0 && bmp.height > 0)
        val dir = System.getProperty("showcase.dir")?.let { File(it).apply { mkdirs() } } ?: return
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun draw(v: View): Bitmap {
        repeat(3) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(300)) }
        return Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }
    }

    /** A Compose dialog over the settings' glass backdrop. */
    private fun composeShot(name: String, content: @Composable () -> Unit) {
        val a = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        a.setContent { IOSSettingsTheme { GlassBackdrop(true); content() } }
        // Let the sheet's fade-in finish (frame by frame), whatever ran before.
        repeat(20) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50)) }
        save(name, draw(a.window.decorView))
    }

    private fun downloadSome() {
        for (p in DictionaryEngine.packsFor(LanguageLayout.QWERTZ) + DictionaryEngine.packsFor(LanguageLayout.SPANISH) +
            DictionaryEngine.packsFor(LanguageLayout.JAPANESE) + Packs.EMOJI_FONT) {
            File(ctx.filesDir, "packs/$p").apply { parentFile!!.mkdirs(); writeBytes(File(repoPacks, p).readBytes()) }
        }
    }

    @Test fun downloadedLanguages() {
        System.clearProperty("packs.dir")
        downloadSome()
        val items = DownloadedPacks.list(ctx)
        composeShot("downloaded_languages_sheet") { DownloadedLanguagesSheet(items, {}, {}) }
        composeShot("downloaded_languages_delete_confirm") {
            DownloadedLanguagesSheet(items, {}, {})
            IOSAlertDialog(IOSAlertSpec(
                title = "Delete ${LanguageLayout.QWERTZ.shortName}?",
                message = "${LanguageLayout.QWERTZ.shortName} stays in your keyboards. Its autocorrect and predictions download again the next time you switch to it.",
                confirmText = "Delete", dismissText = "Cancel", destructive = true)) {}
        }
        composeShot("downloaded_languages_empty") { DownloadedLanguagesSheet(emptyList(), {}, {}) }
    }

    @Test fun languageDownloadCard() {
        System.clearProperty("packs.dir")
        val gate = java.util.concurrent.CountDownLatch(1)
        Packs.fetchForTest = { p -> gate.await(); null }
        val h = TypingHarness { enabledLanguages = listOf(LanguageLayout.QWERTY, LanguageLayout.QWERTZ); themeMode = org.iosclone.keyboard.theme.ThemeMode.DARK }
        h.service.onModeChange(KeyboardMode.LOWERCASE); h.settle()
        h.tapKey(h.keyboard.layout!!.barLeftKeyDefinition); h.settle()
        save("keyboard_language_downloading", draw(h.root))
        gate.countDown()
        val o = h.service.languageOverlayForTest()!!
        val end = System.currentTimeMillis() + 10_000
        while (!o.failed && System.currentTimeMillis() < end) { Thread.sleep(20); shadowOf(Looper.getMainLooper()).idle() }
        assertTrue("failure shown", o.failed)
        h.settle()   // measured like the keyboard (the window itself is full-screen and see-through above)
        save("keyboard_language_download_failed", Bitmap.createBitmap(h.root.width, h.root.height, Bitmap.Config.ARGB_8888).also { h.root.draw(Canvas(it)) })
    }

    @Test fun aiErrorFallback() {
        val h = TypingHarness { themeMode = org.iosclone.keyboard.theme.ThemeMode.DARK }
        h.service.onModeChange(KeyboardMode.LOWERCASE); h.settle()
        val theme = org.iosclone.keyboard.theme.ThemeEngine.apply(org.iosclone.keyboard.theme.ThemeColors.Dark, org.iosclone.keyboard.theme.AppearanceConfig())
        val panel = WritingToolsPanelView(ctx).apply { applyTheme(theme); open("i has went to the store") }
        panel.showErrorForTest(WritingToolsPanelView.Tool.PROOFREAD, Exception("The AI service answered 429: {\"error\":\"rate_limited\"}"))
        val root = android.widget.FrameLayout(ctx).apply {
            setBackgroundColor(theme.keyboardBackground or 0xFF000000.toInt())
            addView(panel, android.widget.FrameLayout.LayoutParams(-1, -1))
        }
        val w = h.root.width; val hh = h.root.height
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(hh, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, w, hh)
        shadowOf(Looper.getMainLooper()).idle()
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(hh, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, w, hh)
        val texts = panel.textsForTest()
        assertTrue(texts.toString(), texts.any { it.startsWith("The AI service is busy") } && texts.none { "rate_limited" in it })
        save("writing_tools_error_fallback", Bitmap.createBitmap(w, hh, Bitmap.Config.ARGB_8888).also { root.draw(Canvas(it)) })
    }

    /** The glass word bubble over app text (dark app), and the one in the prediction bar. */
    @Test fun glassWordBubble() {
        val d = ctx.resources.displayMetrics.density
        val w = (393 * d).toInt(); val h = (300 * d).toInt()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(0xFF000000.toInt())
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 17 * d; color = 0xFFF2F2F7.toInt() }
        val lines = listOf("Weekend plans", "Let's meet at the park around noon,", "then grab lunch at that new place", "near the station. Bring the frisbee", "and sunscreen, it's going to be", "really sunny all afternoon")
        lines.forEachIndexed { i, s -> c.drawText(s, 20 * d, (120 + i * 28) * d, p) }
        val lineTop = (120 + 3 * 28) * d - 17 * d
        val caretX = 20 * d + p.measureText("near the station. Bring the fris")
        val loupe = org.iosclone.keyboard.view.CursorLoupe(d)
        loupe.show(caretX, lineTop, 22 * d, "station. Bring the fris", "bee and sunscreen")
        val dark = org.iosclone.keyboard.theme.ThemeEngine.apply(org.iosclone.keyboard.theme.ThemeColors.Dark, org.iosclone.keyboard.theme.AppearanceConfig())
        loupe.draw(c, dark, w.toFloat())
        assertTrue("fully rounded capsule", loupe.bounds.height() > 0)
        save("glass_word_bubble", bmp)

        val hh = TypingHarness { themeMode = org.iosclone.keyboard.theme.ThemeMode.DARK }
        hh.service.onModeChange(KeyboardMode.LOWERCASE); hh.settle()
        hh.strip.showLoupe("the station. Bring the fris", "bee and sunscreen")
        hh.settle()
        save("glass_word_bubble_bar", Bitmap.createBitmap(hh.root.width, hh.root.height, Bitmap.Config.ARGB_8888).also { hh.root.draw(Canvas(it)) })
    }

    /** Settings, redesigned: glass jump bar, glass switches, iOS press highlight. */
    @Test fun settingsGlass() {
        // New install: the setup card (first run).
        val first = Robolectric.buildActivity(org.iosclone.keyboard.settings.SettingsActivity::class.java).setup().get()
        repeat(6) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400)) }
        save("setup_popup", draw(first.window.decorView))
        // Answered: the redesigned Settings page.
        org.iosclone.keyboard.settings.KeyboardPreferences(ctx).setupV160 = org.iosclone.keyboard.settings.FirstRun.FRESH_DONE
        val a = Robolectric.buildActivity(org.iosclone.keyboard.settings.SettingsActivity::class.java).setup().get()
        save("settings_glass", draw(a.window.decorView))
        composeShot("glass_switches") {
            androidx.compose.foundation.layout.Column(
                androidx.compose.ui.Modifier.fillMaxSize().padding(32.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(18.dp)
            ) {
                for ((label, on, held) in listOf(Triple("Off", false, false), Triple("On", true, false), Triple("Held (glass)", true, true), Triple("Held off", false, true))) {
                    androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        org.iosclone.keyboard.settings.ui.IOSGlassSwitch(checked = on, pressed = held)
                        androidx.compose.material3.Text("   $label", color = androidx.compose.ui.graphics.Color.White)
                    }
                }
            }
        }
    }

    @Test fun layoutEditorAndShare() {
        val prefs = org.iosclone.keyboard.settings.KeyboardPreferences(ctx)
        prefs.themeMode = org.iosclone.keyboard.theme.ThemeMode.DARK
        prefs.setCustomLetterRows(LanguageLayout.QWERTY, org.iosclone.keyboard.layout.LayoutPresets.forLanguage(LanguageLayout.QWERTY).first { it.name == "Colemak" }.rows)
        composeShot("layout_editor") { org.iosclone.keyboard.settings.ui.LayoutEditorSheet(prefs, org.iosclone.keyboard.theme.AppearanceConfig()) {} }

        // A letter being dragged onto another, on the real keyboard view.
        val theme = org.iosclone.keyboard.theme.ThemeEngine.apply(org.iosclone.keyboard.theme.ThemeColors.Dark, org.iosclone.keyboard.theme.AppearanceConfig())
        val kv = org.iosclone.keyboard.view.IOSKeyboardView(ctx).apply {
            previewMode = true; preferences = prefs; applyTheme(theme)
            layout = org.iosclone.keyboard.layout.KeyboardLayoutFactory.createLayout(LanguageLayout.QWERTY, KeyboardMode.LOWERCASE,
                customRows = prefs.customLetterRows(LanguageLayout.QWERTY)).apply { barLeftKey = org.iosclone.keyboard.layout.KeyType.EMOJI }
            onKeySwap = { _, _ -> }
        }
        val w = (393 * ctx.resources.displayMetrics.density).toInt()
        val frame = android.widget.FrameLayout(ctx).apply {
            background = org.iosclone.keyboard.service.LiquidGlassPanelDrawable(ctx.resources.displayMetrics.density).apply { fillColor = theme.keyboardBackground; highlightColor = theme.panelHighlight }
            addView(kv, android.widget.FrameLayout.LayoutParams(-1, -2))
        }
        frame.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        frame.layout(0, 0, w, frame.measuredHeight)
        val keys = kv.layout!!.rows.flatten()
        val from = keys.first { it.label == "f" }.bounds; val to = keys.first { it.label == "e" }.bounds
        kv.dispatchTouchEvent(android.view.MotionEvent.obtain(0, 0, android.view.MotionEvent.ACTION_DOWN, from.centerX(), from.centerY(), 0))
        kv.dispatchTouchEvent(android.view.MotionEvent.obtain(0, 60, android.view.MotionEvent.ACTION_MOVE, to.centerX() + 6, to.centerY() - 4, 0))
        val top = (70 * ctx.resources.displayMetrics.density).toInt()
        val bmp = Bitmap.createBitmap(w, frame.measuredHeight + top, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp); c.drawColor(0xFF000000.toInt()); c.translate(0f, top.toFloat()); frame.draw(c)
        save("layout_editor_dragging", bmp)

        composeShot("share_setup") {
            org.iosclone.keyboard.settings.ui.ShareSetupSheet(org.iosclone.keyboard.settings.ShareSetup.Summary(46, 3, 1, true), {}, {}, {})
        }
        composeShot("import_setup") {
            IOSAlertDialog(IOSAlertSpec(title = "Use This Setup?",
                message = "Settings: 46 · Key pictures: 3 · Custom layouts: 1\n\nYour keyboard's look and layout are replaced. Your words, AI keys and clipboard stay as they are.",
                confirmText = "Use Setup", dismissText = "Cancel")) {}
        }
    }

    @Test fun customKeyFonts() {
        org.iosclone.keyboard.view.Motion.fontDir = org.iosclone.keyboard.settings.CustomFonts.dir(ctx)
        val bytes = javaClass.classLoader!!.getResourceAsStream("testfonts/Gloock-Regular.ttf")!!.readBytes()
        val f = (org.iosclone.keyboard.settings.CustomFonts.importBytes(ctx, bytes, "Gloock-Regular.ttf") as org.iosclone.keyboard.settings.CustomFonts.Result.Ok).font
        val opts = org.iosclone.keyboard.view.Motion.FONTS.map { (id, n) -> org.iosclone.keyboard.settings.ui.FontOption(id, n, org.iosclone.keyboard.view.Motion.typefaceFor(id), false) } +
            org.iosclone.keyboard.settings.ui.FontOption(f.id, f.name, org.iosclone.keyboard.settings.CustomFonts.load(f.file)!!, true)
        composeShot("key_font_picker") { org.iosclone.keyboard.settings.ui.KeyFontSheet(opts.takeLast(5), f.id, {}, {}, {}, {}) }
        composeShot("key_font_bad_file") {
            IOSAlertDialog(IOSAlertSpec(title = "Couldn't Use This Font",
                message = "That font doesn't have the letters the keys need (it may be a symbol or icon font).", confirmText = "OK")) {}
        }
        // The keyboard drawn in the imported font.
        val h = TypingHarness { themeMode = org.iosclone.keyboard.theme.ThemeMode.DARK; keyFont = f.id }
        h.service.onModeChange(KeyboardMode.LOWERCASE); h.settle()
        save("keyboard_custom_font", Bitmap.createBitmap(h.root.width, h.root.height, Bitmap.Config.ARGB_8888).also { h.root.draw(Canvas(it)) })
    }

    /** Each keyboard shot starts from default settings. */
    private fun resetPrefs() = ctx.getSharedPreferences("ios_keyboard_prefs", android.content.Context.MODE_PRIVATE).edit().clear().commit()

    private fun shot(h: TypingHarness) = Bitmap.createBitmap(h.root.width, h.root.height, Bitmap.Config.ARGB_8888).also { h.root.draw(Canvas(it)) }

    /** Keyboard features: Gboard-style ?123, the globe quick menu, the Translate key, emoji search. */
    @Test fun keyboardFeatures() {
        val dark = org.iosclone.keyboard.theme.ThemeMode.DARK
        val g = TypingHarness { themeMode = dark; gboardSymbols = true }
        g.service.onModeChange(KeyboardMode.NUMERIC); g.settle()
        save("gboard_symbols_123", shot(g))
        g.tapKey(g.keyOf(org.iosclone.keyboard.layout.KeyType.SWITCH_SYMBOL)); g.settle()
        save("gboard_symbols_page2", shot(g))

        org.iosclone.keyboard.view.IOSContextMenu.dismissAll()
        resetPrefs()
        val m = TypingHarness { themeMode = dark; translationEnabled = true; keysBelowKeyboard = false
            enabledLanguages = listOf(LanguageLayout.QWERTY, LanguageLayout.SPANISH) }
        m.service.onModeChange(KeyboardMode.LOWERCASE); m.settle()
        val globe = m.keyOf(org.iosclone.keyboard.layout.KeyType.GLOBE)
        m.gesture(globe, emptyList(), holdMs = 700); m.settle()
        val menu = org.iosclone.keyboard.view.IOSContextMenu.lastForTest()!!.popupForTest()!!
        val bmp = shot(m)
        val content = menu.contentView
        val kLoc = IntArray(2); m.keyboard.getLocationInWindow(kLoc)
        val rLoc = IntArray(2); m.root.getLocationInWindow(rLoc)
        val d = ctx.resources.displayMetrics.density
        content.measure(View.MeasureSpec.makeMeasureSpec(menu.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(menu.height, View.MeasureSpec.EXACTLY))
        content.layout(0, 0, menu.width, menu.height)
        val x = (kLoc[0] - rLoc[0] + globe.bounds.left).coerceAtLeast(8 * d)
        val y = (kLoc[1] - rLoc[1] + globe.bounds.top - menu.height - 8 * d).coerceAtLeast(8 * d)
        // Room above the keyboard for the whole menu, like the app behind it.
        val top = (menu.height - (kLoc[1] - rLoc[1] + globe.bounds.top) + 16 * d).coerceAtLeast(0f)
        val out = Bitmap.createBitmap(bmp.width, bmp.height + top.toInt(), Bitmap.Config.ARGB_8888)
        Canvas(out).apply { drawColor(0xFF000000.toInt()); drawBitmap(bmp, 0f, top, null); save(); translate(x, kLoc[1] - rLoc[1] + globe.bounds.top - menu.height - 8 * d + top); content.draw(this); restore() }
        save("globe_quick_menu", out)
        menu.dismiss()

        resetPrefs()
        val t = TypingHarness { themeMode = dark; translationEnabled = true; translateKey = true; dictationEnabled = false; keysBelowKeyboard = false }
        t.service.onModeChange(KeyboardMode.LOWERCASE); t.settle()
        assertTrue(t.keyboard.layout!!.micIsTranslate)
        save("translate_key", shot(t))

        resetPrefs()
        val e = TypingHarness { themeMode = dark }
        e.service.onModeChange(KeyboardMode.LOWERCASE); e.settle()
        e.service.onEmojiPickerRequested(); e.settle()
        save("emoji_keyboard", shot(e))
        e.service.emojiPickerForTest()!!.onSearchRequested!!.invoke(); e.settle()
        for (c in "heart") e.service.onText(c.toString(), -1f, -1f); e.settle()
        save("emoji_search", shot(e))
    }


    /** The ⋮ Tools key and its glass bar; Translate with Paste and a long translation. */
    @Test fun toolsKeyAndLongTranslate() {
        val dark = org.iosclone.keyboard.theme.ThemeMode.DARK
        val h = TypingHarness { themeMode = dark; toolsKey = true; keysBelowKeyboard = false; translationEnabled = true; dictationEnabled = true
            enabledLanguages = listOf(LanguageLayout.QWERTY, LanguageLayout.SPANISH) }
        h.service.onModeChange(KeyboardMode.LOWERCASE); h.settle()
        save("tools_key", shot(h))
        val key = h.keyOf(org.iosclone.keyboard.layout.KeyType.SWITCH_NUMERIC)
        org.iosclone.keyboard.view.ToolsBar.savedFraction = null
        h.holdKey(key); h.settle()
        val popup = org.iosclone.keyboard.view.ToolsBar.lastForTest()!!.popupForTest()!!
        val content = popup.contentView
        content.measure(View.MeasureSpec.makeMeasureSpec(popup.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(popup.height, View.MeasureSpec.EXACTLY))
        content.layout(0, 0, popup.width, popup.height)
        content.scaleX = 1f; content.scaleY = 1f; content.alpha = 1f
        // The bar sits inside the keyboard (over the prediction bar): draw it where it is.
        val rLoc = IntArray(2); h.root.getLocationInWindow(rLoc)
        val (px, py) = org.iosclone.keyboard.view.ToolsBar.lastForTest()!!.positionForTest()
        val out = shot(h).copy(Bitmap.Config.ARGB_8888, true)
        Canvas(out).apply { save(); translate((px - rLoc[0]).toFloat(), (py - rLoc[1]).toFloat()); content.draw(this); restore() }
        save("tools_bar", out)
        org.iosclone.keyboard.view.ToolsBar.dismissAll()

        resetPrefs()
        val t = TypingHarness { themeMode = dark; translationEnabled = true; translationSourceLang = "es"; translationTargetLang = "en" }
        t.service.translator = object : org.iosclone.keyboard.translate.KeyboardTranslator {
            override suspend fun prepare(from: String, to: String) {}
            override suspend fun translate(text: String, from: String, to: String) =
                "Last summer we traveled through northern Spain for three weeks. We visited small villages in the mountains, we ate at family restaurants and met many friendly people. Every morning we walked on the beach before breakfast."
        }
        t.service.onModeChange(KeyboardMode.LOWERCASE); t.settle()
        val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("t", "El verano pasado viajamos por el norte de España durante tres semanas."))
        t.service.startTranslate(); t.settle()
        save("translate_paste", shot(t))
        t.service.translatePanelForTest()!!.onPaste!!.invoke(); t.settle(); t.settle()
        save("translate_long_text", shot(t))
    }

}

