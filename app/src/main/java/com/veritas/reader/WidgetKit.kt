package com.veritas.reader

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.veritas.reader.ui.kit.inkOn
import com.veritas.reader.ui.kit.readableInk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

/*
 * What all six widgets share: their data, their colours and their few parts.
 *
 * Glance runs provideGlance once and then keeps that session for a while. Data read there stays as it was, so a tap on
 * play or a turned card showed nothing until the session ended. Everything a widget shows is therefore read again,
 * inside the session, each time [WidgetData.version] moves.
 */
internal object WidgetData {
    val version = MutableStateFlow(0L)
    fun changed() { version.value++ }
}

/** Shows [content] with what [load] reads, and reads it again whenever Vern's data changes. */
internal suspend fun <T : Any> GlanceAppWidget.showWidget(context: Context, load: () -> T, content: @Composable (T, WidgetColors) -> Unit) {
    val before = WidgetData.version.value
    fun read() = load() to WidgetColors.of(context)
    val first = withContext(Dispatchers.IO) { read() }
    provideContent {
        val version by WidgetData.version.collectAsState()
        val shown by produceState(first, version) {
            if (version != before) runCatching { withContext(Dispatchers.IO) { read() } }.onSuccess { value = it }
        }
        content(shown.first, shown.second)
    }
}

/** The theme chosen in Vern, for a light and a dark phone. A theme that does not follow the phone is the same in both. */
internal data class WidgetColors(
    val page: ColorProvider, val tile: ColorProvider, val ink: ColorProvider, val quiet: ColorProvider,
    val accent: ColorProvider, val onAccent: ColorProvider, val accentInk: ColorProvider, val soft: ColorProvider,
    /** The player's bar, which lets the wallpaper through in every style. */
    val bar: ColorProvider
) {
    companion object {
        fun of(context: Context): WidgetColors {
            val settings = DocumentRepository(context).loadReaderSettings()
            val day = tones(context, settings, night = false)
            val night = tones(context, settings, night = true)
            fun pair(at: Int) = ColorProvider(day = day[at], night = night[at])
            return WidgetColors(pair(0), pair(1), pair(2), pair(3), pair(4), pair(5), pair(6), pair(7), pair(8))
        }

        internal fun tones(context: Context, settings: ReaderSettings, night: Boolean): List<Color> {
            val configuration = Configuration(context.resources.configuration).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            }
            val scheme = veritasReaderColorScheme(settings, context.createConfigurationContext(configuration))
            val dark = scheme.background.luminance() < .3f
            val pack = VeritasThemePackCatalog.normalizePackId(settings.themePackId)
            val plain = settings.themeId.contains("high_contrast")
            val solid = when {
                plain -> scheme.background
                pack == VeritasThemePackCatalog.NEUMORPHIC -> if (scheme.background == Color.Black) scheme.surface else scheme.background
                dark -> blendColors(scheme.background, Color.White, .07f)
                else -> blendColors(scheme.background, Color.White, .6f)
            }
            // Liquid Glass lets some of the wallpaper through, as its panes do in the app.
            val clear = pack == "liquid_glass" && !plain && !settings.reduceTransparency
            val tile = if (pack == VeritasThemePackCatalog.NEUMORPHIC && !plain) blendColors(solid, Color.Black, if (dark) .22f else .055f)
                else blendColors(solid, scheme.onSurface, if (dark) .09f else .06f)
            val onAccent = if (com.veritas.reader.ui.kit.contrast(scheme.onPrimary, scheme.primary) >= 3f) scheme.onPrimary else inkOn(scheme.primary)
            return listOf(if (clear) solid.copy(alpha = if (dark) .80f else .84f) else solid, tile,
                readableInk(scheme.onSurface, tile), readableInk(scheme.onSurfaceVariant, tile),
                scheme.primary, onAccent, readableInk(scheme.primary, tile), blendColors(tile, scheme.primary, if (dark) .34f else .26f),
                if (plain || settings.reduceTransparency) solid else solid.copy(alpha = if (dark) .72f else .75f))
        }
    }
}

/** A coloured shape. Glance's own rounded corners need Android 12, so Android 11 gets a tinted drawable. */
internal fun GlanceModifier.face(color: ColorProvider, radius: Dp): GlanceModifier =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) background(color).cornerRadius(radius)
    else background(ImageProvider(if (radius >= 40.dp) R.drawable.widget_face_round else R.drawable.widget_face), ContentScale.FillBounds, ColorFilter.tint(color))

/** The widget itself: Vern's page colour in the corner shape the phone gives its widgets. */
@Composable
internal fun WidgetPage(colors: WidgetColors, open: Action, padding: Dp = 14.dp, content: @Composable ColumnScope.() -> Unit) {
    val shape = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
        GlanceModifier.background(colors.page).cornerRadius(android.R.dimen.system_app_widget_background_radius) else GlanceModifier.face(colors.page, 24.dp)
    Column(GlanceModifier.fillMaxSize().appWidgetBackground().then(shape).clickable(open).padding(padding), content = content)
}

@Composable
internal fun WidgetText(
    text: String, color: ColorProvider, size: TextUnit = 13.sp, modifier: GlanceModifier = GlanceModifier,
    strong: Boolean = false, book: Boolean = false, lines: Int = 1, align: TextAlign? = null
) = Text(text, modifier, TextStyle(color = color, fontSize = size, textAlign = align,
    fontWeight = if (strong || book) FontWeight.Bold else FontWeight.Normal,
    fontFamily = if (book) FontFamily.Serif else null), maxLines = lines)

/** A round key. The touch area is the key itself, so it is never smaller than 40 dp. */
@Composable
internal fun WidgetKey(colors: WidgetColors, @DrawableRes icon: Int, label: String, action: Action, main: Boolean = false, size: Dp = 44.dp) =
    Box(GlanceModifier.size(size).face(if (main) colors.accent else colors.tile, 60.dp).clickable(action), contentAlignment = Alignment.Center) {
        WidgetIcon(icon, label, if (main) colors.onAccent else colors.ink, if (size >= 44.dp) 24.dp else 20.dp)
    }

@Composable
internal fun WidgetIcon(@DrawableRes icon: Int, label: String?, color: ColorProvider, size: Dp) =
    Image(ImageProvider(icon), label, GlanceModifier.size(size), colorFilter = ColorFilter.tint(color))

@Composable
internal fun WidgetButton(colors: WidgetColors, label: String, action: Action, modifier: GlanceModifier = GlanceModifier, main: Boolean = true, @DrawableRes icon: Int? = null) =
    Row(modifier.height(40.dp).face(if (main) colors.accent else colors.tile, 60.dp).clickable(action).padding(horizontal = 16.dp),
        Alignment.CenterHorizontally, Alignment.CenterVertically) {
        val ink = if (main) colors.onAccent else colors.ink
        if (icon != null) { WidgetIcon(icon, null, ink, 20.dp); Spacer(GlanceModifier.width(8.dp)) }
        WidgetText(label, ink, 13.sp, strong = true)
    }

/** How far, as a filled line. Glance's own bar cannot be coloured for day and night on every phone. */
@Composable
internal fun WidgetProgress(colors: WidgetColors, part: Float, width: Dp, thick: Dp = 5.dp) =
    Box(GlanceModifier.width(width).height(thick).face(colors.soft, 60.dp), contentAlignment = Alignment.CenterStart) {
        if (part > 0f) Box(GlanceModifier.width((width * part.coerceIn(0f, 1f)).coerceAtLeast(thick)).height(thick).face(colors.accent, 60.dp)) {}
    }

/** A book cover in its own shape. */
@Composable
internal fun WidgetCover(cover: android.graphics.Bitmap?, title: String, colors: WidgetColors, height: Dp, open: Action) {
    val modifier = GlanceModifier.width(height * .67f).height(height).clickable(open)
    val label = widgetString(R.string.l10n_widget_dynamic_20, title)
    if (cover != null) Image(ImageProvider(cover), label, modifier.cornerRadius(6.dp), ContentScale.Crop)
    else Box(modifier.face(colors.soft, 6.dp).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        WidgetIcon(R.drawable.ic_widget_reading, null, colors.accentInk, 22.dp)
    }
}

@Composable
internal fun widgetPercent(part: Float): String =
    java.text.NumberFormat.getPercentInstance(AppText.context(androidx.glance.LocalContext.current).resources.configuration.locales[0]).format(part.toDouble())

@Composable
internal fun GapTall(height: Dp) = Spacer(GlanceModifier.height(height))
@Composable
internal fun GapWide(width: Dp) = Spacer(GlanceModifier.width(width))

@Composable
internal fun widgetSize() = LocalSize.current
