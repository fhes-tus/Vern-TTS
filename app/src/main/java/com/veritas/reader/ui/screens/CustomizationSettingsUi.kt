package com.veritas.reader.ui.screens

import com.veritas.reader.ui.kit.vernCard
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.veritas.reader.*
import com.veritas.reader.R
import com.veritas.reader.ReaderSettings
import com.veritas.reader.VernCustomization
import com.veritas.reader.VernIconPalette
import com.veritas.reader.VernStartupMotion
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.VernMaterial

@Composable
internal fun CustomizationSettingsDialog(settings: ReaderSettings, onSave: (ReaderSettings) -> Unit, onDismiss: () -> Unit) {
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val context = androidx.compose.ui.platform.LocalContext.current
    val deviceAnimationsOff = remember(context) {
        android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val motionOff = settings.reduceMotion || deviceAnimationsOff
    val palette = VernCustomization.palette(settings.launcherPalette, settings.themeId, systemDark)
    var previewRun by remember { mutableIntStateOf(0) }
    var allIcons by rememberSaveable { mutableStateOf(false) }
    FullScreenSettingsScaffold(menuString(R.string.ui_customization), onDismiss) {
        StartupMotionPreview(palette, settings.splashAnimation, motionOff, previewRun)
        SettingsSection(menuString(R.string.cz_icon), menuString(R.string.ui_choose_a_palette_for_your_launcher_icon_the_launcher_updates_when)) {
            val following = settings.launcherPalette == "theme"
            // The chosen icon always stays in the row, even when it comes from the full list.
            val short = VernCustomization.palettes.take(3).let { first ->
                if (following || first.any { it.id == settings.launcherPalette }) first else first.take(2) + palette
            }
            @Composable
            fun icon(choice: VernIconPalette, modifier: Modifier) = IconChoice(choice.label, settings.launcherPalette == choice.id,
                modifier.testTag("icon-palette-${choice.id}"), { onSave(settings.copy(launcherPalette = choice.id)) }) { VernIcon(choice, 52.dp) }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                IconChoice(menuString(R.string.cz_theme), following, Modifier.weight(1f).testTag("icon-follow-theme"), { onSave(settings.copy(launcherPalette = "theme")) }) {
                    VernIcon(VernCustomization.palette("theme", settings.themeId, systemDark), 52.dp)
                }
                if (!allIcons) short.forEach { icon(it, Modifier.weight(1f)) } else repeat(3) { Spacer(Modifier.weight(1f)) }
            }
            if (allIcons) LookGrid(VernCustomization.palettes, columns = 4) { choice, modifier -> icon(choice, modifier) }
            if (following) SettingsNote(
                "${VeritasThemeCatalog.displayName(VeritasThemeCatalog.resolveConcreteThemeId(settings.themeId, systemDark))} · ${palette.label}",
                Modifier.testTag("resolved-icon-theme"))
            TextButton({ allIcons = !allIcons }, Modifier.testTag("icon-show-all")) {
                Text(if (allIcons) menuString(R.string.ui_collapse) else menuString(R.string.cz_all_icons, VernCustomization.palettes.size))
            }
        }
        SettingsSection(menuString(R.string.cz_opening), menuString(when {
            settings.reduceMotion -> R.string.ui_reduce_motion_is_on_startup_stays_still
            deviceAnimationsOff -> R.string.ui_device_animations_are_off_startup_stays_still
            else -> R.string.cz_opening_note
        })) {
            val styles = listOf(Triple("bloom", R.string.settings_bloom, Icons.Filled.Spa), Triple("fade", R.string.settings_fade, Icons.Filled.BrightnessAuto),
                Triple("rise", R.string.settings_rise, Icons.Outlined.ArrowUpward), Triple("none", R.string.ui_none, Icons.Filled.Remove))
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                styles.forEach { (id, label, icon) ->
                    PictureChoice(menuString(label), settings.splashAnimation == id, Modifier.weight(1f).testTag("customization-$id"), {
                        previewRun++
                        onSave(settings.copy(splashAnimation = id))
                    }) { Icon(icon, null, Modifier.size(26.dp), tint = VernMaterial.ink()) }
                }
            }
            TextButton({ previewRun++ }, Modifier.testTag("preview-startup-motion"), enabled = !motionOff && settings.splashAnimation != "none") {
                Text(menuString(R.string.ui_preview_startup_motion))
            }
        }
        SettingsSection(menuString(R.string.cz_cards)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                listOf(false to R.string.cz_straight, true to R.string.cz_funky).forEach { (funky, label) ->
                    PictureChoice(menuString(label), settings.scatteredCards == funky, Modifier.weight(1f).testTag(if (funky) "scattered-cards-switch" else "straight-cards"),
                        { onSave(settings.copy(scatteredCards = funky)) }) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(-9f, 5f, 12f).forEachIndexed { index, tilt ->
                                Box(Modifier.size(28.dp, 42.dp).graphicsLayer { if (funky) { rotationZ = tilt; translationY = (index - 1) * 5.dp.toPx() } }
                                    .background(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.secondary)[index], RoundedCornerShape(3.dp, 7.dp, 7.dp, 3.dp)))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IconChoice(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit, icon: @Composable () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).selectable(selected, role = Role.RadioButton, onClick = onClick).padding(vertical = 4.dp),
        Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
        Box(Modifier.then(if (selected) Modifier.border(2.5.dp, VernMaterial.ink(), RoundedCornerShape(18.dp)) else Modifier).padding(5.dp)) { icon() }
        Text(label, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** An option shown as a small picture of itself. */
@Composable
private fun PictureChoice(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit, picture: @Composable () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(modifier.then(if (selected) Modifier.border(2.5.dp, VernMaterial.ink(), RoundedCornerShape(20.dp)) else Modifier).padding(4.dp)
        .vernCard(shape, lift = 3.dp).clip(shape).selectable(selected, role = Role.RadioButton, onClick = onClick).padding(vertical = 14.dp, horizontal = 4.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        Box(Modifier.heightIn(min = 30.dp), Alignment.Center) { picture() }
        Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun VernIcon(palette: VernIconPalette, size: Dp) {
    Box(Modifier.size(size).background(Color(palette.background), RoundedCornerShape(size * .28f)), Alignment.Center) {
        Image(painterResource(R.drawable.vern_v_cream), null, Modifier.size(size * .64f), colorFilter = ColorFilter.tint(Color(palette.foreground)))
    }
}

@Composable
private fun StartupMotionPreview(palette: VernIconPalette, style: String, reduce: Boolean, run: Int) {
    val progress = remember { Animatable(0f) }
    var playing by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    LaunchedEffect(run, style, reduce) {
        playing = false
        finished = false
        progress.snapTo(0f)
        if (run == 0 || reduce || style == "none") return@LaunchedEffect
        playing = true
        progress.animateTo(1f, tween(VernStartupMotion.duration(style), easing = androidx.compose.animation.core.FastOutSlowInEasing))
        playing = false
        finished = true
    }
    val pose = if (!playing) VernStartupMotion.Pose() else if (style == "bloom") VernStartupMotion.bloomPose(progress.value)
        else VernStartupMotion.exitPose(style, progress.value)
    val still = !playing
    val home = androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFF5F87BB), Color(0xFFB98AAD), Color(0xFFC99A78)))
    Box(Modifier.fillMaxWidth().height(184.dp).testTag("startup-motion-stage").clip(RoundedCornerShape(22.dp))
        .then(if (still) Modifier.background(home) else Modifier.background(Color(palette.background))), Alignment.Center) {
        if (still) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            VernIcon(palette, 76.dp)
            Text(menuString(R.string.ui_vern), Modifier.testTag(if (finished) "startup-preview-ready" else "startup-preview-rest"), color = Color.White, style = MaterialTheme.typography.labelLarge)
        } else Image(painterResource(R.drawable.vern_v_cream), localizedSettingsOption(menuString(R.string.settings_option_startup_preview)),
            Modifier.size(110.dp).testTag("startup-preview-logo").graphicsLayer {
                alpha = pose.alpha
                scaleX = pose.scale; scaleY = pose.scale
                translationY = pose.liftDp.dp.toPx()
            }, colorFilter = ColorFilter.tint(Color(palette.foreground)))
    }
}
