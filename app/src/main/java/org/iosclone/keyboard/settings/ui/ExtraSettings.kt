package org.iosclone.keyboard.settings.ui

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.iosclone.keyboard.dictionary.ImportedDictionaries
import org.iosclone.keyboard.i18n.tr
import org.iosclone.keyboard.layout.CustomLayouts
import org.iosclone.keyboard.layout.LanguageLayout
import org.iosclone.keyboard.settings.KeyboardPreferences
import org.iosclone.keyboard.theme.AppearanceConfig
import org.iosclone.keyboard.theme.ColorMath
import org.iosclone.keyboard.theme.KeyboardBackgrounds
import org.iosclone.keyboard.theme.ThemeElements
import org.iosclone.keyboard.theme.ThemeEngine
import org.iosclone.keyboard.theme.ThemeFile
import org.iosclone.keyboard.theme.ThemeMode
import org.iosclone.keyboard.view.ToolCatalog
import kotlinx.coroutines.launch

/**
 * 1.6.3 settings: incognito, link & email keys, the toolbar's editing keys, clipboard
 * clean-up, space bar text, Material You, the colour editor, theme files, background
 * pictures, landscape size, popups, custom layouts and word lists. Every one starts off
 * (or as before), so nothing changes until it's used.
 */
class SettingsDialogs(
    val sheet: (IOSActionSheetSpec) -> Unit,
    val alert: (IOSAlertSpec) -> Unit,
    /** A full-screen sheet over the whole Settings screen (null closes it). */
    val overlay: ((@Composable () -> Unit)?) -> Unit = {}
) {
    fun close() = overlay(null)
}

private fun toast(context: android.content.Context, text: String) =
    Toast.makeText(context, tr(text), Toast.LENGTH_SHORT).show()

// ------------------------------------------------------------------ Keyboard tab

/** Colours & Background: Colour Editor, theme files and background pictures. */
@Composable
fun LookExtrasSection(prefs: KeyboardPreferences, config: AppearanceConfig, dialogs: SettingsDialogs, onChange: (AppearanceConfig) -> Unit) {
    val context = LocalContext.current
    var hasPortrait by remember { mutableStateOf(KeyboardBackgrounds.has(context, false)) }
    var hasLandscape by remember { mutableStateOf(KeyboardBackgrounds.has(context, true)) }
    var dim by remember { mutableIntStateOf(prefs.backgroundDim) }
    var pickLandscape by remember { mutableStateOf(false) }
    val imageLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (KeyboardBackgrounds.save(context, uri, pickLandscape)) {
            if (pickLandscape) hasLandscape = true else hasPortrait = true
            prefs.backgroundStamp = System.currentTimeMillis(); PreviewTick.bump()
        } else dialogs.alert(IOSAlertSpec(title = "Couldn't Use This Picture", message = "Pick a JPG, PNG or WebP picture.", confirmText = "OK"))
    }
    val saveLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            context.contentResolver.openOutputStream(uri)?.use { it.write(ThemeFile.export(config, prefs.themeMode.name, prefs.blueAccents).toByteArray()) }
            toast(context, "Theme saved")
        } catch (_: Exception) { toast(context, "Couldn't save the theme") }
    }
    val loadLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = try { context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } } catch (_: Exception) { null }
        val loaded = text?.let { ThemeFile.import(it, config) }
        if (loaded == null) dialogs.alert(IOSAlertSpec(title = "Not a Theme File", message = "Pick a theme saved with Save Theme to File.", confirmText = "OK"))
        else {
            loaded.themeMode?.let { m -> runCatching { ThemeMode.valueOf(m) }.getOrNull()?.let { prefs.themeMode = it } }
            loaded.blueAccents?.let { prefs.blueAccents = it }
            onChange(loaded.config)
            toast(context, "Theme loaded")
        }
    }

    IOSSectionHeader(title = "Colours & Background")
    IOSGroupedCard {
        val count = config.colorsLight.size + config.colorsDark.size
        IOSSettingsActionRow(
            title = "Colour Editor",
            subtitle = "Pick any colour, with transparency, for each part of the keyboard, separately for light and dark",
            trailingText = if (count > 0) "$count" else null,
            onClick = { dialogs.overlay { ColorEditorSheet(prefs, config, onChange) { dialogs.close() } } }
        )
        IOSSettingsActionRow(
            title = "Background Picture",
            subtitle = "Your own picture behind the keys",
            trailingText = if (hasPortrait) "On" else "None",
            onClick = {
                pickLandscape = false
                if (!hasPortrait) imageLauncher.launch(arrayOf("image/*"))
                else dialogs.sheet(IOSActionSheetSpec("Background Picture", listOf("Choose Another Picture", "Remove Picture")) { which ->
                    if (which == 0) imageLauncher.launch(arrayOf("image/*"))
                    else { KeyboardBackgrounds.remove(context, false); hasPortrait = false; prefs.backgroundStamp = System.currentTimeMillis(); PreviewTick.bump() }
                })
            }
        )
        IOSSettingsActionRow(
            title = "Landscape Picture",
            subtitle = "Used when the phone is sideways. None: the background picture is used",
            trailingText = if (hasLandscape) "On" else "None",
            onClick = {
                pickLandscape = true
                if (!hasLandscape) imageLauncher.launch(arrayOf("image/*"))
                else dialogs.sheet(IOSActionSheetSpec("Landscape Picture", listOf("Choose Another Picture", "Remove Picture")) { which ->
                    if (which == 0) imageLauncher.launch(arrayOf("image/*"))
                    else { KeyboardBackgrounds.remove(context, true); hasLandscape = false; prefs.backgroundStamp = System.currentTimeMillis(); PreviewTick.bump() }
                })
            }
        )
        if (hasPortrait || hasLandscape) IOSSettingsSliderRow(
            title = "Picture Dimming",
            value = dim.toFloat(),
            valueRange = 0f..80f,
            onValueChange = { dim = it.toInt(); prefs.backgroundDim = dim; PreviewTick.bump() },
            valueDisplay = "$dim%"
        )
        IOSSettingsActionRow(title = "Save Theme to File", subtitle = "Colours, glass and key styles as a .json file", onClick = { saveLauncher.launch("keyboard-theme.json") })
        IOSSettingsActionRow(title = "Load Theme from File", onClick = { loadLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*")) })
        IOSSettingsActionRow(
            title = "Share Theme",
            onClick = {
                try {
                    val dir = java.io.File(context.cacheDir, "share").apply { mkdirs() }
                    val f = java.io.File(dir, "keyboard-theme.json")
                    f.writeText(ThemeFile.export(config, prefs.themeMode.name, prefs.blueAccents))
                    val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".fileprovider", f)
                    val send = Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    context.startActivity(Intent.createChooser(send, tr("Share Theme")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: Exception) {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, ThemeFile.export(config, prefs.themeMode.name, prefs.blueAccents))
                    try { context.startActivity(Intent.createChooser(send, tr("Share Theme")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
                }
            },
            showDivider = false
        )
    }
}

/** Landscape size and side padding (Size & Position). */
@Composable
fun SizeExtrasSection(prefs: KeyboardPreferences) {
    var landHeight by remember { mutableFloatStateOf(prefs.landscapeHeightFactor) }
    var side by remember { mutableIntStateOf(prefs.sidePaddingDp) }
    var landSide by remember { mutableIntStateOf(prefs.landscapeSidePaddingDp) }
    IOSGroupedCard {
        IOSSettingsSliderRow(
            title = "Landscape Height",
            value = if (landHeight <= 0f) 45f else landHeight * 100f,
            valueRange = 45f..140f,
            onValueChange = { v -> landHeight = if (v < 50f) 0f else v / 100f; prefs.landscapeHeightFactor = landHeight },
            valueDisplay = if (landHeight <= 0f) "Same as Portrait" else "${(landHeight * 100).toInt()}%"
        )
        IOSSettingsSliderRow(
            title = "Side Padding",
            value = side.toFloat(),
            valueRange = 0f..60f,
            onValueChange = { side = it.toInt(); prefs.sidePaddingDp = side; PreviewTick.bump() },
            valueDisplay = "${side}dp"
        )
        IOSSettingsSliderRow(
            title = "Landscape Side Padding",
            value = if (landSide < 0) -10f else landSide.toFloat(),
            valueRange = -10f..160f,
            onValueChange = { v -> landSide = if (v < 0f) -1 else v.toInt(); prefs.landscapeSidePaddingDp = landSide },
            valueDisplay = if (landSide < 0) "Same as Portrait" else "${landSide}dp",
            showDivider = false
        )
    }
}

// ------------------------------------------------------------------ Colour editor

/** Every part of the keyboard with its colour; tap one to change it. Light and dark are separate. */
@Composable
fun ColorEditorSheet(prefs: KeyboardPreferences, config: AppearanceConfig, onChange: (AppearanceConfig) -> Unit, onDone: () -> Unit) = CompactDialogText {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    var editDark by remember { mutableStateOf(dark) }
    var cfg by remember { mutableStateOf(config) }
    var editing by remember { mutableStateOf<ThemeElements.Element?>(null) }
    val base = remember(cfg, editDark) {
        val b = if (editDark) org.iosclone.keyboard.theme.ThemeColors.Dark else org.iosclone.keyboard.theme.ThemeColors.Light
        ThemeEngine.finish(ThemeEngine.apply(b, cfg.copy(colorsLight = emptyMap(), colorsDark = emptyMap())), cfg.copy(colorsLight = emptyMap(), colorsDark = emptyMap()), prefs.blueAccents)
    }
    val map = if (editDark) cfg.colorsDark else cfg.colorsLight
    fun update(m: Map<String, Int>) {
        // Colours only show with Custom Look on (an untouched iOS look otherwise).
        cfg = if (editDark) cfg.copy(colorsDark = m, customEnabled = true) else cfg.copy(colorsLight = m, customEnabled = true)
        onChange(cfg)
    }
    val text = if (dark) IOSDarkText else IOSLightText
    val sub = if (dark) IOSDarkTextSecondary else IOSLightTextSecondary
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).tapOutsideToClose(onDone),
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            Modifier.systemBarsPadding().padding(8.dp).widthIn(max = 460.dp).fillMaxWidth()
                .clip(RoundedCornerShape(14.dp)).background(if (dark) IOSDarkCardBackground else IOSLightCardBackground)
                .keepTapsInside().testTag("color_editor")
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Colour Editor", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = text, modifier = Modifier.weight(1f))
                Text("Done", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = glassAccent(dark), modifier = Modifier.clickable { onDone() })
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((label, d) in listOf("Light" to false, "Dark" to true)) {
                    val on = editDark == d
                    Box(
                        Modifier.weight(1f).clip(RoundedCornerShape(9.dp))
                            .background(if (on) glassAccent(dark) else if (dark) Color(0xFF2C2C2E) else Color(0xFFE9E9EE))
                            .clickable { editDark = d }.padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) { Text(label, fontSize = 15.sp, color = if (on) Color.White else text) }
                }
            }
            Text(
                "Turns on Custom Look. Light colours show with a light keyboard, dark ones with a dark keyboard.",
                fontSize = 12.sp, color = sub, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            Column(Modifier.heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.55f).dp).verticalScroll(rememberScrollState())) {
                for (el in ThemeElements.ALL) {
                    val mine = map[el.id]
                    val c = mine ?: ThemeElements.get(base, el.id)
                    Row(
                        Modifier.fillMaxWidth().clickable { editing = el }.padding(horizontal = 16.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Swatch(c, 28.dp)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(el.label, fontSize = 16.sp, color = text)
                            Text(if (mine != null) hex(c) else tr("Theme colour"), fontSize = 12.sp, color = sub)
                        }
                        if (mine != null) Text("Reset", fontSize = 14.sp, color = glassAccent(dark), modifier = Modifier.clickable { update(map - el.id) }.padding(6.dp))
                    }
                }
                if (map.isNotEmpty()) Text(
                    "Reset All", fontSize = 16.sp, color = Color(0xFFFF3B30),
                    modifier = Modifier.fillMaxWidth().clickable { update(emptyMap()) }.padding(horizontal = 16.dp, vertical = 14.dp)
                )
            }
        }
    }
    editing?.let { el ->
        ColorPickerDialog(
            title = el.label,
            initial = map[el.id] ?: ThemeElements.get(base, el.id),
            onCancel = { editing = null },
            onPick = { picked -> update(map + (el.id to picked)); editing = null }
        )
    }
}

@Composable
private fun Swatch(c: Int, size: androidx.compose.ui.unit.Dp) {
    // A checkerboard under the colour shows its transparency.
    Box(
        Modifier.size(size).clip(CircleShape)
            .background(Brush.linearGradient(listOf(Color(0xFFCCCCCC), Color.White, Color(0xFFCCCCCC))))
            .border(1.dp, Color(0x33000000), CircleShape)
    ) { Box(Modifier.fillMaxSize().background(Color(c))) }
}

private fun hex(c: Int) = "#" + String.format("%08X", c)

/** "#RRGGBB" or "#AARRGGBB" (with or without #), or null. */
fun parseHexColor(s: String): Int? {
    val h = s.trim().removePrefix("#")
    if (!h.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
    return when (h.length) {
        6 -> (0xFF000000 or h.toLong(16)).toInt()
        8 -> h.toLong(16).toInt()
        3 -> (0xFF000000 or h.map { "$it$it" }.joinToString("").toLong(16)).toInt()
        else -> null
    }
}

/** Hue, saturation, brightness and transparency sliders plus a hex field. */
@Composable
fun ColorPickerDialog(title: String, initial: Int, onCancel: () -> Unit, onPick: (Int) -> Unit) = CompactDialogText {
    val dark = isSystemInDarkTheme()
    val hsv = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(initial, it) } }
    var h by remember { mutableFloatStateOf(hsv[0]) }
    var s by remember { mutableFloatStateOf(hsv[1]) }
    var v by remember { mutableFloatStateOf(hsv[2]) }
    var a by remember { mutableFloatStateOf(ColorMath.alpha(initial) / 255f) }
    val color = ColorMath.withAlpha(android.graphics.Color.HSVToColor(floatArrayOf(h, s, v)), (a * 255).toInt())
    var hexText by remember { mutableStateOf(hex(initial)) }
    var hexFocusedEdit by remember { mutableStateOf(false) }
    if (!hexFocusedEdit) hexText = hex(color)
    val text = if (dark) IOSDarkText else IOSLightText
    val sub = if (dark) IOSDarkTextSecondary else IOSLightTextSecondary
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).tapOutsideToClose(onCancel),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.systemBarsPadding().imePadding().padding(20.dp).widthIn(max = 380.dp).fillMaxWidth()
                .clip(RoundedCornerShape(16.dp)).background(if (dark) IOSDarkCardBackground else IOSLightCardBackground)
                .keepTapsInside().padding(16.dp).testTag("color_picker")
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Swatch(color, 44.dp)
                Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = text, modifier = Modifier.padding(start = 12.dp).weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            @Composable
            fun slider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, shown: String, onV: (Float) -> Unit) {
                Row { Text(label, fontSize = 13.sp, color = sub, modifier = Modifier.weight(1f)); Text(shown, fontSize = 13.sp, color = sub) }
                IOSSlider(value = value, valueRange = range, onValueChange = { hexFocusedEdit = false; onV(it) }, dark = dark)
            }
            slider("Hue", h, 0f..360f, "${h.toInt()}°") { h = it }
            slider("Saturation", s * 100f, 0f..100f, "${(s * 100).toInt()}%") { s = it / 100f }
            slider("Brightness", v * 100f, 0f..100f, "${(v * 100).toInt()}%") { v = it / 100f }
            slider("Opacity", a * 100f, 0f..100f, "${(a * 100).toInt()}%") { a = it / 100f }
            Spacer(Modifier.height(8.dp))
            BasicTextField(
                value = hexText,
                onValueChange = { t ->
                    hexFocusedEdit = true
                    hexText = t.take(9)
                    parseHexColor(t)?.let { c ->
                        val x = FloatArray(3); android.graphics.Color.colorToHSV(c, x)
                        h = x[0]; s = x[1]; v = x[2]; a = ColorMath.alpha(c) / 255f
                    }
                },
                singleLine = true,
                textStyle = TextStyle(color = text, fontSize = 15.sp, fontFamily = FontFamily.Monospace),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                    .background(if (dark) Color(0xFF2C2C2E) else Color(0xFFEFEFF4)).padding(10.dp).testTag("hex_field")
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (dark) Color(0xFF2C2C2E) else Color(0xFFE9E9EE))
                    .clickable { onCancel() }.padding(vertical = 11.dp), contentAlignment = Alignment.Center) { Text("Cancel", fontSize = 16.sp, color = text) }
                Box(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(glassAccent(dark))
                    .clickable { onPick(color) }.padding(vertical = 11.dp), contentAlignment = Alignment.Center) {
                    Text("Use Colour", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Typing tab

/** Privacy: Incognito and private fields. */
@Composable
fun PrivacySection(prefs: KeyboardPreferences) {
    var incognito by remember { mutableStateOf(prefs.incognitoMode) }
    var auto by remember { mutableStateOf(prefs.autoIncognito) }
    IOSSectionHeader(title = "Incognito")
    IOSGroupedCard {
        IOSSettingsToggleRow(
            title = "Incognito Mode",
            subtitle = "Learns nothing you type: no new words, no word history, no recent emoji. Also in the ⋮ toolbar",
            checked = incognito,
            onCheckedChange = { incognito = it; prefs.incognitoMode = it }
        )
        IOSSettingsToggleRow(
            title = "Private Fields Go Incognito",
            subtitle = "Turns Incognito on by itself in apps that ask for it, like private browser tabs",
            checked = auto,
            onCheckedChange = { auto = it; prefs.autoIncognito = it },
            showDivider = false
        )
    }
}

// ------------------------------------------------------------------ Tools tab

/** Toolbar: which tools the ⋮ bar shows (editing keys too), and a ⋮ in the prediction bar. */
@Composable
fun ToolbarSection(prefs: KeyboardPreferences, dialogs: SettingsDialogs) {
    var tools by remember { mutableStateOf(prefs.toolbarTools) }
    var inBar by remember { mutableStateOf(prefs.toolsButtonInBar) }
    IOSSectionHeader(title = "Toolbar")
    IOSGroupedCard {
        IOSSettingsActionRow(
            title = "Toolbar Tools",
            subtitle = "Pick and order the ⋮ bar's tools: cut, copy, paste, select, arrows, word and page jumps, undo, autocorrect and more",
            trailingText = "${tools.size}",
            onClick = { dialogs.overlay { ToolbarToolsSheet(tools, onDone = { picked -> tools = picked; prefs.toolbarTools = picked; dialogs.close() }) } }
        )
        IOSSettingsToggleRow(
            title = "⋮ in the Prediction Bar",
            subtitle = "A ⋮ button next to the clipboard opens the toolbar, with or without the Tools key",
            checked = inBar,
            onCheckedChange = { inBar = it; prefs.toolsButtonInBar = it },
            showDivider = false
        )
    }
}

/** Every tool with a check mark; the picked ones can be moved up and down. */
@Composable
fun ToolbarToolsSheet(current: List<String>, onDone: (List<String>) -> Unit) = CompactDialogText {
    val dark = isSystemInDarkTheme()
    var picked by remember { mutableStateOf(current.filter { ToolCatalog.byId(it) != null }) }
    val text = if (dark) IOSDarkText else IOSLightText
    val sub = if (dark) IOSDarkTextSecondary else IOSLightTextSecondary
    val context = LocalContext.current
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).tapOutsideToClose { onDone(picked) },
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            Modifier.systemBarsPadding().padding(8.dp).widthIn(max = 460.dp).fillMaxWidth()
                .clip(RoundedCornerShape(14.dp)).background(if (dark) IOSDarkCardBackground else IOSLightCardBackground)
                .keepTapsInside().testTag("toolbar_sheet")
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Toolbar Tools", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = text, modifier = Modifier.weight(1f))
                Text("Reset", fontSize = 15.sp, color = glassAccent(dark), modifier = Modifier.clickable { picked = KeyboardPreferences.DEFAULT_TOOLS }.padding(end = 16.dp))
                Text("Done", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = glassAccent(dark), modifier = Modifier.clickable { onDone(picked) })
            }
            Text("Tap to add or remove. ↑ ↓ change the order. Editing tools keep the bar open.", fontSize = 12.sp, color = sub,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            Column(Modifier.heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.6f).dp).verticalScroll(rememberScrollState())) {
                val ordered = picked.mapNotNull { ToolCatalog.byId(it) } + ToolCatalog.ALL.filter { it.id !in picked }
                for (item in ordered) {
                    val on = item.id in picked
                    val idx = picked.indexOf(item.id)
                    Row(
                        Modifier.fillMaxWidth().clickable { picked = if (on) picked - item.id else picked + item.id }
                            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val res = context.resources.getIdentifier(item.icon, "drawable", context.packageName)
                        if (res != 0) androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(res), null,
                            tint = if (on) text else sub, modifier = Modifier.size(22.dp))
                        Text(item.label, fontSize = 16.sp, color = if (on) text else sub, modifier = Modifier.padding(start = 12.dp).weight(1f))
                        if (on) {
                            Text("↑", fontSize = 19.sp, color = if (idx > 0) glassAccent(dark) else sub.copy(alpha = 0.3f),
                                modifier = Modifier.clickable(enabled = idx > 0) {
                                    picked = picked.toMutableList().also { java.util.Collections.swap(it, idx, idx - 1) }
                                }.padding(horizontal = 10.dp, vertical = 4.dp))
                            Text("↓", fontSize = 19.sp, color = if (idx < picked.lastIndex) glassAccent(dark) else sub.copy(alpha = 0.3f),
                                modifier = Modifier.clickable(enabled = idx < picked.lastIndex) {
                                    picked = picked.toMutableList().also { java.util.Collections.swap(it, idx, idx + 1) }
                                }.padding(horizontal = 10.dp, vertical = 4.dp))
                            Text("✓", fontSize = 18.sp, color = glassAccent(dark), modifier = Modifier.padding(start = 4.dp, end = 8.dp))
                        }
                    }
                }
            }
        }
    }
}

/** Clipboard › Delete Old Items. */
@Composable
fun ClipboardExpiryRow(prefs: KeyboardPreferences, dialogs: SettingsDialogs) {
    var minutes by remember { mutableIntStateOf(prefs.clipboardExpiryMinutes) }
    val choices = listOf(0 to "Never", 5 to "After 5 Minutes", 15 to "After 15 Minutes", 60 to "After 1 Hour", 1440 to "After 1 Day", 10080 to "After 1 Week")
    IOSSettingsActionRow(
        title = "Delete Old Clipboard Items",
        subtitle = "Pinned items always stay",
        trailingText = choices.firstOrNull { it.first == minutes }?.second ?: "${minutes} min",
        onClick = {
            dialogs.sheet(IOSActionSheetSpec("Delete Old Clipboard Items", choices.map { it.second }, choices.indexOfFirst { it.first == minutes }) { which ->
                minutes = choices[which].first; prefs.clipboardExpiryMinutes = minutes
            })
        }
    )
}

// ------------------------------------------------------------------ Languages tab

/** Keys & Popups: space bar text, link & email keys, symbol hints, popup order, custom layouts. */
@Composable
fun KeysPopupsSection(
    prefs: KeyboardPreferences, dialogs: SettingsDialogs,
    popupDelay: Int = prefs.longPressDelayMs, onPopupDelay: (Int) -> Unit = { prefs.longPressDelayMs = it },
    onQuickSymbols: () -> Unit = {}
) {
    var spaceText by remember { mutableStateOf(prefs.spaceBarText) }
    var webKeys by remember { mutableStateOf(prefs.webKeys) }
    var hints by remember { mutableStateOf(prefs.symbolHints) }
    var hintSize by remember { mutableStateOf(prefs.hintSizePercent) }
    var order by remember { mutableStateOf(prefs.popupOrder) }
    var layoutsTick by remember { mutableIntStateOf(0) }
    val orders = listOf("hint" to "Hint First", "accents" to "Accents First", "mine" to "Yours First")
    val context = LocalContext.current
    IOSSectionHeader(title = "Keys & Popups")
    IOSGroupedCard {
        // Fewer taps (Reddit): numbers and symbols one hold away on the letters, with quick popups.
        IOSSettingsActionRow(
            title = "Numbers & Symbols on Letters",
            subtitle = "One tap: hold q–p for 1–0 and the other letters for symbols like @ # & ( ) ! ?, with popups after 200 ms",
            showChevron = false,
            onClick = {
                prefs.longPressNumbers = true
                prefs.symbolHints = true
                prefs.longPressDelayMs = 200
                hints = true
                onPopupDelay(200)
                onQuickSymbols()
                toast(context, "Numbers and symbols are now on the letter keys")
            }
        )
        IOSSettingsSliderRow(
            title = "Popup Delay",
            value = popupDelay.toFloat(),
            valueRange = 100f..900f,
            onValueChange = { onPopupDelay((it / 25f).toInt() * 25) },
            valueDisplay = "$popupDelay ms"
        )
        IOSSettingsActionRow(
            title = "Space Bar Text",
            subtitle = spaceText.ifBlank { "Your own word on the space bar (empty like iOS)" },
            onClick = {
                dialogs.alert(IOSAlertSpec(title = "Space Bar Text", message = "Up to 24 characters. Leave empty for a plain space bar.",
                    inputInitial = spaceText, inputHint = "space", confirmText = "Save", dismissText = "Cancel") { v ->
                    prefs.spaceBarText = v.trim(); spaceText = prefs.spaceBarText; PreviewTick.bump()
                })
            }
        )
        IOSSettingsToggleRow(
            title = "Link & Email Keys",
            subtitle = "Address fields get / and . next to the space bar, email fields @ and . (like iOS). Hold . for .com, .org, .net…",
            checked = webKeys,
            onCheckedChange = { webKeys = it; prefs.webKeys = it }
        )
        IOSSettingsToggleRow(
            title = "Symbol Hints",
            subtitle = "Small symbols on the letter keys; hold a key for its symbol (Gboard style)",
            checked = hints,
            onCheckedChange = { hints = it; prefs.symbolHints = it }
        )
        IOSSettingsSliderRow(
            title = "Hint Size",
            value = hintSize.toFloat(),
            valueRange = 70f..160f,
            onValueChange = { hintSize = ((it / 5f).toInt() * 5).coerceIn(70, 160); prefs.hintSizePercent = hintSize; PreviewTick.bump() },
            valueDisplay = "$hintSize%"
        )
        IOSSettingsActionRow(
            title = "Popup Order",
            subtitle = "What comes first when you hold a key. Set a key's own hint in Customize Keys",
            trailingText = orders.firstOrNull { it.first == order }?.second,
            onClick = {
                dialogs.sheet(IOSActionSheetSpec("Popup Order", orders.map { it.second }, orders.indexOfFirst { it.first == order }) { which ->
                    order = orders[which].first; prefs.popupOrder = order
                })
            }
        )
        IOSSettingsActionRow(
            title = "Custom Layouts",
            subtitle = "Your own letters, 123 and #+= pages from text or a JSON file",
            trailingText = if (layoutsTick >= 0 && customPages(prefs).isNotEmpty()) "Custom" else "Standard",
            onClick = { dialogs.overlay { CustomLayoutsSheet(prefs, dialogs) { dialogs.close(); layoutsTick++ } } },
            showDivider = false
        )
    }
}

private fun customPages(prefs: KeyboardPreferences): List<String> =
    (listOf("numbers", "symbols") + LanguageLayout.entries.map { "letters_" + it.name }).filter { prefs.customPage(it) != null }

/** The three pages of the current keyboard, each editable, importable, exportable and resettable. */
@Composable
fun CustomLayoutsSheet(prefs: KeyboardPreferences, dialogs: SettingsDialogs, onDone: () -> Unit) = CompactDialogText {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val lang = prefs.activeLanguage
    var tick by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<String?>(null) }
    var target by remember { mutableStateOf("numbers") }
    val text = if (dark) IOSDarkText else IOSLightText
    val sub = if (dark) IOSDarkTextSecondary else IOSLightTextSecondary
    val importLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val t = try { context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } } catch (_: Exception) { null }
        val problem = t?.let { CustomLayouts.problem(it) } ?: "Couldn't open that file."
        if (t != null && CustomLayouts.problem(t) == null) { prefs.setCustomPage(target, t); tick++; toast(context, "Layout imported") }
        else dialogs.alert(IOSAlertSpec(title = "Couldn't Use This Layout", message = problem, confirmText = "OK"))
    }
    val exportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val body = prefs.customPage(target) ?: CustomLayouts.defaultText(target.substringBefore('_'), lang)
        try { context.contentResolver.openOutputStream(uri)?.use { it.write(body.toByteArray()) }; toast(context, "Layout saved") } catch (_: Exception) {}
    }
    val pages = listOf("letters_" + lang.name to tr("Letters ({0})").replace("{0}", lang.shortName), "numbers" to tr("123 Page"), "symbols" to tr("#+= Page"))
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).tapOutsideToClose(onDone),
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            Modifier.systemBarsPadding().padding(8.dp).widthIn(max = 460.dp).fillMaxWidth()
                .clip(RoundedCornerShape(14.dp)).background(if (dark) IOSDarkCardBackground else IOSLightCardBackground)
                .keepTapsInside().testTag("custom_layouts")
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Custom Layouts", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = text, modifier = Modifier.weight(1f))
                Text("Done", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = glassAccent(dark), modifier = Modifier.clickable { onDone() })
            }
            Text(
                "One row per line, keys split by spaces. Add a key's hold popup after a bar: e|é,è,ê. Shift, delete and the bottom row are added for you. JSON works too.",
                fontSize = 12.sp, color = sub, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
            tick.hashCode()
            for ((page, name) in pages) {
                val custom = prefs.customPage(page) != null
                Row(
                    Modifier.fillMaxWidth().clickable {
                        target = page
                        val opts = listOf("Edit", "Import from File", "Save to File") + if (custom) listOf("Use Standard Layout") else emptyList()
                        dialogs.sheet(IOSActionSheetSpec(name, opts) { which ->
                            when (which) {
                                0 -> editing = page
                                1 -> importLauncher.launch(arrayOf("text/plain", "application/json", "application/octet-stream", "*/*"))
                                2 -> exportLauncher.launch("$page.txt")
                                3 -> { prefs.setCustomPage(page, null); tick++ }
                            }
                        })
                    }.padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(name, fontSize = 16.sp, color = text, modifier = Modifier.weight(1f))
                    Text(if (custom) "Custom" else "Standard", fontSize = 15.sp, color = sub)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
    editing?.let { page ->
        LayoutTextEditor(
            title = pages.firstOrNull { it.first == page }?.second ?: page,
            initial = prefs.customPage(page) ?: CustomLayouts.defaultText(page.substringBefore('_'), lang),
            onCancel = { editing = null },
            onSave = { t -> prefs.setCustomPage(page, t); editing = null; tick++ }
        )
    }
}

/** A text box for a layout, checked as you type. */
@Composable
fun LayoutTextEditor(title: String, initial: String, onCancel: () -> Unit, onSave: (String) -> Unit) = CompactDialogText {
    val dark = isSystemInDarkTheme()
    var value by remember { mutableStateOf(initial) }
    val problem = CustomLayouts.problem(value)
    val text = if (dark) IOSDarkText else IOSLightText
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).tapOutsideToClose(onCancel),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.systemBarsPadding().imePadding().padding(16.dp).widthIn(max = 460.dp).fillMaxWidth()
                .clip(RoundedCornerShape(16.dp)).background(if (dark) IOSDarkCardBackground else IOSLightCardBackground)
                .keepTapsInside().padding(16.dp).testTag("layout_editor_text")
        ) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = text)
            Spacer(Modifier.height(10.dp))
            BasicTextField(
                value = value,
                onValueChange = { value = it },
                textStyle = TextStyle(color = text, fontSize = 15.sp, fontFamily = FontFamily.Monospace, lineHeight = 22.sp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 260.dp).clip(RoundedCornerShape(8.dp))
                    .background(if (dark) Color(0xFF2C2C2E) else Color(0xFFEFEFF4)).padding(10.dp).testTag("layout_text")
            )
            Text(problem ?: tr("Looks good."), fontSize = 12.sp, color = if (problem != null) Color(0xFFFF3B30) else Color(0xFF34C759),
                modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (dark) Color(0xFF2C2C2E) else Color(0xFFE9E9EE))
                    .clickable { onCancel() }.padding(vertical = 11.dp), contentAlignment = Alignment.Center) { Text("Cancel", fontSize = 16.sp, color = text) }
                Box(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (problem == null) glassAccent(dark) else Color(0xFF8E8E93))
                    .clickable(enabled = problem == null) { onSave(value) }.padding(vertical = 11.dp), contentAlignment = Alignment.Center) {
                    Text("Save", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                }
            }
        }
    }
}

/** Word Lists: import a list of words for a keyboard language, see and delete them. */
@Composable
fun WordListsSection(prefs: KeyboardPreferences, dialogs: SettingsDialogs) {
    val context = LocalContext.current
    var lists by remember { mutableStateOf(ImportedDictionaries.list(context)) }
    var target by remember { mutableStateOf(prefs.activeLanguage) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val lang = target
        scope.launch {
            val n = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.useLines { ImportedDictionaries.import(context, lang, it) } ?: 0
                } catch (_: Exception) { -1 }
            }
            if (n > 0) {
                lists = ImportedDictionaries.list(context)
                org.iosclone.keyboard.dictionary.DictionaryEngine.shared(context).reloadLanguage(lang)
                dialogs.alert(IOSAlertSpec(title = "Word List Added", message = tr("{0} words for {1}.").replace("{0}", "%,d".format(n)).replace("{1}", lang.shortName), confirmText = "OK"))
            } else dialogs.alert(IOSAlertSpec(title = "No Words Found", message = "Use a text file with one word per line (a number after each word is fine), or an Android dictionary .txt file.", confirmText = "OK"))
        }
    }
    IOSSectionHeader(title = "Word Lists")
    IOSGroupedCard {
        IOSSettingsActionRow(
            title = "Import Word List",
            subtitle = "Add your own words to a keyboard: a text file, one word per line. Hindi and Thai use it for autocorrect too",
            onClick = {
                val langs = prefs.enabledLanguages.filter { ImportedDictionaries.canImport(it) }.ifEmpty { LanguageLayout.entries.filter { ImportedDictionaries.canImport(it) } }
                dialogs.sheet(IOSActionSheetSpec("Import Word List", langs.map { it.localName }) { which ->
                    target = langs[which]
                    launcher.launch(arrayOf("text/plain", "text/*", "application/octet-stream", "*/*"))
                })
            },
            showDivider = lists.isNotEmpty()
        )
        lists.forEachIndexed { i, (lang, n) ->
            IOSSettingsActionRow(
                title = lang.localName,
                subtitle = tr("{0} words").replace("{0}", "%,d".format(n)),
                trailingText = "Delete",
                showChevron = false,
                onClick = {
                    dialogs.alert(IOSAlertSpec(title = tr("Delete {0}?").replace("{0}", lang.shortName), confirmText = "Delete", dismissText = "Cancel", destructive = true) {
                        ImportedDictionaries.delete(context, lang)
                        lists = ImportedDictionaries.list(context)
                        org.iosclone.keyboard.dictionary.DictionaryEngine.shared(context).reloadLanguage(lang)
                    })
                },
                showDivider = i < lists.lastIndex
            )
        }
    }
}
