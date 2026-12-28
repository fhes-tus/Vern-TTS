package com.veritas.reader.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.veritas.reader.LocalVeritasPackId
import com.veritas.reader.PaperToneMode
import com.veritas.reader.R
import com.veritas.reader.ReaderSettings
import com.veritas.reader.VeritasPackStyle
import com.veritas.reader.VeritasThemeCatalog
import com.veritas.reader.VeritasThemePackCatalog
import com.veritas.reader.VeritasThemeState
import com.veritas.reader.normalizeCustomAccent
import com.veritas.reader.themePreviewColors
import com.veritas.reader.ui.VeritasUiFont
import com.veritas.reader.ui.fontFamily
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.LinearProgressIndicator
import com.veritas.reader.ui.kit.LocalVernCardBase
import com.veritas.reader.ui.kit.LocalVernOuterRadius
import com.veritas.reader.ui.kit.OutlinedTextField
import com.veritas.reader.ui.kit.RadioButton
import com.veritas.reader.ui.kit.VernMaterial
import com.veritas.reader.ui.kit.VernSegments
import com.veritas.reader.ui.kit.inkOn
import com.veritas.reader.ui.kit.vernCard
import com.veritas.reader.ui.veritasTypography
import com.veritas.reader.veritasAppearanceColorScheme
import com.veritas.reader.veritasColorScheme
import com.veritas.reader.veritasHeroColors
import com.veritas.reader.veritasPackShapes
import com.veritas.reader.veritasPackTypography

/** Every row is set in the typeface it offers, so the list itself is the comparison. */
@Composable
fun VeritasFontPicker(
    selectedFontId: String,
    onUiFontChange: (String) -> Unit
) {
    val current = VeritasUiFont.fromId(selectedFontId)
    SheetGroup {
        VeritasUiFont.entries.forEach { font ->
            // A null family would inherit the current typeface instead of showing the phone's own.
            val family = font.fontFamily() ?: FontFamily.Default
            Row(
                Modifier.fillMaxWidth().sheetRow()
                    .selectable(font == current, role = Role.RadioButton) { onUiFontChange(font.id) }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(localizedSettingsOption(font.label), fontFamily = family, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                    Text(menuString(R.string.ui_the_quick_brown_fox_jumps_over), fontFamily = family, style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (font == current) Icon(Icons.Default.Check, null, Modifier.size(22.dp), tint = VernMaterial.ink())
            }
        }
    }
}

@Composable
fun VeritasThemePackPicker(
    selectedPackId: String,
    onThemePackChange: (String) -> Unit
) {
    val current = VeritasThemePackCatalog.normalizePackId(selectedPackId)
    LookGrid(VeritasThemePackCatalog.packOptions, columns = 2) { (id, label), modifier ->
        LookChoice(label, id == current, { onThemePackChange(id) }, modifier) { PackPalettePreview(id) }
    }
}

@Composable
internal fun <T> LookGrid(looks: List<T>, columns: Int, tile: @Composable (T, Modifier) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        looks.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { tile(it, Modifier.weight(1f)) }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

private val LookShape = RoundedCornerShape(14.dp)

/** A look shown as a small picture of itself. The current one has the accent ring and a check. */
@Composable
private fun LookChoice(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier, picture: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier.clip(LookShape).selectable(selected, role = Role.RadioButton, onClick = onClick).padding(bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(Modifier.fillMaxWidth().height(76.dp).clip(LookShape)
            .border(if (selected) 2.5.dp else .5.dp, if (selected) VernMaterial.ink() else scheme.onSurface.copy(alpha = .16f), LookShape)) { picture() }
        Row(Modifier.heightIn(min = 22.dp).padding(horizontal = 2.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (selected) Icon(Icons.Default.Check, null, Modifier.size(18.dp), tint = VernMaterial.ink())
        }
    }
}

@Composable
fun PackPalettePreview(packId: String) {
    val normalized = VeritasThemePackCatalog.normalizePackId(packId)
    val resolved = VeritasThemeCatalog.resolveConcreteThemeId(VeritasThemeState.themeId, isSystemInDarkTheme())
    val scheme = com.veritas.reader.wallpaperScheme(LocalContext.current, normalized, resolved, VeritasThemeCatalog.isDark(resolved), VeritasThemeState.wallpaperColors)
        ?: veritasAppearanceColorScheme(veritasColorScheme(resolved, LocalContext.current), normalized, resolved,
        VeritasThemeState.amoledMode, VeritasThemeState.customAccentColor)
    InPack(normalized, scheme) {
        Box(Modifier.fillMaxSize().background(scheme.background).background(VeritasPackStyle.backgroundBrush(scheme)).padding(12.dp)) {
            Row(Modifier.fillMaxSize().vernCard(VeritasPackStyle.compactShape(), VernMaterial.card(scheme.background), lift = 4.dp).padding(horizontal = 12.dp),
                Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(menuString(R.string.ui_aa_2c419ec), color = scheme.onSurface, style = MaterialTheme.typography.titleLarge)
                Box(Modifier.width(44.dp).height(24.dp).vernCard(VeritasPackStyle.chipShape(), scheme.primary, lift = 2.dp))
            }
        }
    }
}

/** Draws [content] as another theme pack would. */
@Composable
private fun InPack(packId: String, scheme: ColorScheme, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalVeritasPackId provides packId, LocalVernCardBase provides scheme.background, LocalVernOuterRadius provides null) {
        MaterialTheme(scheme, veritasPackShapes(packId),
            veritasPackTypography(veritasTypography(VeritasUiFont.fromId(VeritasThemeState.uiFontId)), packId), content)
    }
}

/** A small Home page drawn with the chosen colours, pack and accent. */
@Composable
fun ThemePreviewCard(themePackId: String, themeId: String, vibrantHero: Boolean = false, customAccentColor: String = "") {
    val packId = VeritasThemePackCatalog.normalizePackId(themePackId)
    val resolved = VeritasThemeCatalog.resolveConcreteThemeId(themeId, isSystemInDarkTheme())
    val scheme = com.veritas.reader.wallpaperScheme(LocalContext.current, packId, resolved, VeritasThemeCatalog.isDark(resolved), VeritasThemeState.wallpaperColors)
        ?: veritasAppearanceColorScheme(veritasColorScheme(resolved, LocalContext.current), packId, resolved,
        VeritasThemeState.amoledMode, customAccentColor)
    val hero = veritasHeroColors(scheme, vibrantHero,
        preserveAccent = normalizeCustomAccent(customAccentColor).isNotEmpty() && !resolved.contains("high_contrast"))
    val edge = MaterialTheme.colorScheme.onSurface.copy(alpha = .16f)
    SettingsSection(menuString(R.string.ui_live_preview), "${VeritasThemePackCatalog.displayName(packId)} · ${VeritasThemeCatalog.displayName(themeId)}") {
        InPack(packId, scheme) {
            Column(
                Modifier.fillMaxWidth().clip(LookShape).background(scheme.background).background(VeritasPackStyle.backgroundBrush(scheme))
                    .border(.5.dp, edge, LookShape).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(Modifier.fillMaxWidth().clip(VeritasPackStyle.compactShape()).background(hero.brush).testTag("theme-preview-hero").padding(16.dp),
                    Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                    Box(Modifier.width(44.dp).aspectRatio(2f / 3f).bookObject(elevation = 4.dp).background(scheme.tertiary))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(menuString(R.string.ui_continue_reading), color = hero.secondaryContent, style = MaterialTheme.typography.labelMedium)
                        Text("Pride and Prejudice", color = hero.content, style = MaterialTheme.typography.titleMedium.asBookTitle(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        LinearProgressIndicator({ .4f }, Modifier.fillMaxWidth().height(4.dp), hero.progress, hero.progress.copy(alpha = .2f))
                    }
                    Box(Modifier.size(40.dp).background(hero.actionContainer, CircleShape), Alignment.Center) {
                        Icon(Icons.Default.PlayArrow, null, Modifier.size(20.dp), tint = hero.actionContent)
                    }
                }
                Row(Modifier.fillMaxWidth().height(44.dp).vernCard(RoundedCornerShape(VeritasPackStyle.navigationCornerRadius()), lift = 4.dp),
                    Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                    listOf(Icons.Default.Home, Icons.Default.Book, Icons.Default.Layers, Icons.Default.EditNote).forEachIndexed { index, icon ->
                        Icon(icon, null, Modifier.size(20.dp), tint = if (index == 0) VernMaterial.ink() else scheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
fun VeritasThemePicker(
    selectedThemeId: String,
    onThemeChange: (String) -> Unit
) {
    val currentFamily = VeritasThemeCatalog.familyForThemeId(selectedThemeId)
    val currentMode = VeritasThemeCatalog.modeForThemeId(selectedThemeId)
    val dark = currentMode == "dark" || currentMode == "system" && isSystemInDarkTheme()
    val families = VeritasThemeCatalog.families
    // Neon has one look only, so it belongs to no mode; picking a mode leaves it for Sage.
    val neon = families.first { it.id == currentFamily }.isAccent
    val shown = families.first { it.id == if (neon) "sage" else currentFamily }

    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        // Light or dark is a switch, not a colour, so it does not look like one of the palettes below it.
        val modes = listOf(Triple("system", R.string.ui_system, Icons.Filled.BrightnessAuto),
            Triple("light", R.string.ui_light, Icons.Filled.LightMode), Triple("dark", R.string.ui_dark, Icons.Filled.DarkMode))
        VernSegments(modes, modes.firstOrNull { !neon && it.first == currentMode },
            { mode -> mode?.let { onThemeChange(VeritasThemeCatalog.resolveThemeIdForStorage(shown.id, it.first)) } },
            itemModifier = { Modifier.testTag("theme-mode-${it?.first}") }) { mode ->
            if (mode != null) Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(mode.third, null, Modifier.size(18.dp))
                Text(menuString(mode.second), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        LookGrid(families, columns = 3) { family, modifier ->
            LookChoice(
                if (family.isAccent) menuString(R.string.l10n_neon) else family.displayName, family.id == currentFamily,
                { onThemeChange(VeritasThemeCatalog.resolveThemeIdForStorage(family.id, currentMode)) }, modifier
            ) { PalettePicture(themePreviewColors(if (dark) family.darkThemeId else family.lightThemeId)) }
        }
    }
}

/** A corner of a page in these colours: paper, ink, the accent and the second colour. */
@Composable
private fun PalettePicture(colors: List<Color>, modifier: Modifier = Modifier) {
    val (paper, accent, second) = colors
    Column(modifier.fillMaxSize().background(paper).padding(10.dp), Arrangement.SpaceBetween) {
        Text(menuString(R.string.ui_aa_2c419ec), color = inkOn(paper), style = MaterialTheme.typography.titleLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.weight(1f).height(12.dp).background(accent, CircleShape))
            Box(Modifier.size(12.dp).background(second, CircleShape))
        }
    }
}

@Composable
fun ReaderSettingsDialog(
    settings: ReaderSettings,
    onDismiss: () -> Unit,
    onFontSizeChange: (Int) -> Unit,
    onSpacingChange: (Int) -> Unit,
    onThemeChange: (String) -> Unit,
    onThemePackChange: (String) -> Unit,
    onToggleVibrantHero: () -> Unit,
    onToggleAutoPlayQueue: () -> Unit,
    onUiFontChange: (String) -> Unit = {},
    onPaperToneModeChange: (PaperToneMode) -> Unit = {},
    onToggleAmoledMode: () -> Unit = {},
    onToggleGlassFloatingControls: () -> Unit = {},
    currentPage: Int = 1,
    totalPages: Int = 1,
    onJumpToPage: ((Int) -> Unit)? = null,
    onReadingSettingsChange: (ReaderSettings) -> Unit = {},
    userName: String = "",
    onUserNameChange: (String) -> Unit = {}
) {
    FullScreenSettingsScaffold(title = menuString(R.string.settings_display_theme), onBack = onDismiss) {
        SettingsSection(menuString(R.string.ui_theme_packs)) {
            VeritasThemePackPicker(settings.themePackId, onThemePackChange)
            if (com.veritas.reader.supportsWallpaperColors && VeritasThemePackCatalog.normalizePackId(settings.themePackId) == "material_you") SheetGroup {
                SheetSwitchItem(menuString(R.string.wp_title), menuString(R.string.wp_detail), settings.wallpaperColors, Modifier.testTag("wallpaper-colours")) {
                    onReadingSettingsChange(settings.copy(wallpaperColors = it))
                }
            }
        }
        SettingsSection(menuString(R.string.ui_colour_themes)) {
            VeritasThemePicker(settings.themeId, onThemeChange)
            CustomAccentControl(settings.customAccentColor, settings.themeId) { onReadingSettingsChange(settings.copy(customAccentColor = it)) }
        }
        ThemePreviewCard(
            themePackId = settings.themePackId,
            themeId = settings.themeId,
            vibrantHero = settings.vibrantHero,
            customAccentColor = settings.customAccentColor
        )
        ReaderNavigationSettings(settings, onReadingSettingsChange)
        SettingsSection(menuString(R.string.ui_typeface)) { VeritasFontPicker(settings.uiFontId, onUiFontChange) }
        if (totalPages > 1 && onJumpToPage != null) JumpToPage(currentPage, totalPages) {
            onJumpToPage(it)
            onDismiss()
        }
        SettingsSection(menuString(R.string.ui_display_preferences)) {
            // "Reader" is what Vern calls someone who gave no name.
            var name by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(userName.takeIf { it != "Reader" }.orEmpty()) }
            OutlinedTextField(name, { name = it.replace('\n', ' ').take(48); onUserNameChange(name) }, Modifier.fillMaxWidth().testTag("settings-your-name"),
                label = { Text(menuString(R.string.settings_your_name)) }, singleLine = true)
            SheetGroup {
                SheetSwitchItem(menuString(R.string.look_home_card), menuString(R.string.look_home_card_detail), settings.vibrantHero) { onToggleVibrantHero() }
                SheetSwitchItem(menuString(R.string.look_pure_black), menuString(R.string.look_pure_black_detail), settings.amoledMode) { onToggleAmoledMode() }
                SheetSwitchItem(
                    menuString(R.string.look_glass),
                    menuString(if (settings.reduceTransparency) R.string.ui_reduce_transparency_currently_keeps_controls_opaque else R.string.look_glass_detail),
                    settings.glassFloatingControls
                ) { onToggleGlassFloatingControls() }
                SheetSwitchItem(menuString(R.string.ui_auto_play_queue), menuString(R.string.ui_automatically_play_next_queued_book), settings.autoPlayQueue) { onToggleAutoPlayQueue() }
            }
        }
        RestorePageDefaults {
            val defaults = ReaderSettings()
            onReadingSettingsChange(settings.copy(
                themeId = defaults.themeId, previousThemeId = null, themePackId = defaults.themePackId,
                uiFontId = defaults.uiFontId, paperToneMode = defaults.paperToneMode, amoledMode = defaults.amoledMode,
                fontSizeSp = defaults.fontSizeSp, sectionSpacingDp = defaults.sectionSpacingDp,
                glassFloatingControls = defaults.glassFloatingControls, vibrantHero = defaults.vibrantHero,
                autoPlayQueue = defaults.autoPlayQueue,
                readingLayout = defaults.readingLayout, pageTurnStyle = defaults.pageTurnStyle,
                pdfNavigationMode = defaults.pdfNavigationMode
            ))
        }
    }
}

@Composable
internal fun ReaderNavigationSettings(settings: ReaderSettings, onSave: (ReaderSettings) -> Unit) {
    SettingsSection(menuString(R.string.ui_page_navigation), menuString(R.string.ui_effects_apply_to_text_pages_in_page_swipe_mode_reduce_motion_turn)) {
        SheetGroup {
            ReaderNavigationChoice("layout", menuString(R.string.ui_reading_layout), settings.readingLayout,
                listOf("pages" to menuString(R.string.settings_page_swipe), "scroll" to menuString(R.string.settings_vertical_scroll))) {
                onSave(settings.copy(readingLayout = it))
            }
            ReaderNavigationChoice("turn", menuString(R.string.ui_swipe_effect), settings.pageTurnStyle,
                listOf("slide" to menuString(R.string.settings_slide), "flip" to menuString(R.string.settings_page_curl),
                    "hinge" to menuString(R.string.settings_light_flip), "none" to menuString(R.string.ui_none))) {
                onSave(settings.copy(pageTurnStyle = it))
            }
            ReaderNavigationChoice("pdf", menuString(R.string.ui_original_pdf_navigation), settings.pdfNavigationMode,
                listOf("swipe" to menuString(R.string.settings_swipe), "scroll" to menuString(R.string.settings_scroll))) {
                onSave(settings.copy(pdfNavigationMode = it))
            }
        }
    }
}

/** One row of a group: what is being chosen, and every choice in sight. */
@Composable
private fun ReaderNavigationChoice(group: String, title: String, selected: String, choices: List<Pair<String, String>>, onSelect: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().sheetRow().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 14.dp), Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        VernSegments(choices.map { it.first }, selected, onSelect, itemModifier = { Modifier.testTag("reader-$group-$it") }) { id ->
            Text(choices.first { it.first == id }.second, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun JumpToPage(currentPage: Int, totalPages: Int, onJump: (Int) -> Unit) {
    var page by remember(currentPage) { mutableStateOf(currentPage.toString()) }
    val target = page.toIntOrNull()?.takeIf { it in 1..totalPages }
    SettingsSection(menuString(R.string.ui_jump_to_page_8a8ded9), menuString(R.string.settings_page_position, currentPage, totalPages)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                page, { page = it.filter(Char::isDigit) }, Modifier.weight(1f), singleLine = true, isError = page.isNotEmpty() && target == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), placeholder = { Text("1 - $totalPages") }
            )
            Button(onClick = { target?.let(onJump) }, enabled = target != null) { Text(menuString(R.string.ui_go)) }
        }
    }
}
