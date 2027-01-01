package com.dshrelay.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Design tokens extracted from the v1 HTML prototype stylesheet and the v1.2 UI spec.
 * Colours are intentionally not derived from Material 3 defaults.
 */
@Immutable
data class DshColors(
    val isDark: Boolean,
    val canvas: Color,
    val card: Color,
    val ink: Color,
    val ink2: Color,
    val ink3: Color,
    val placeholder: Color,
    val hairline: Color,
    val line: Color,
    val subtle: Color,
    val faint: Color,
    val onInk: Color,
    val scrim: Color,
    val selectorScrim: Color,
    val handle: Color,
    val switchOff: Color,
    val knobOff: Color,
    val knobOn: Color,
    val online: Color,
    val sendOff: Color,
    val sendOffGlyph: Color,
    val controlDisabled: Color,
    val disabledFill: Color,
    val disabledGlyph: Color,
    val selectorBg: Color,
    val selectorLabel: Color,
    val selectorValue: Color,
    val selectorChev: Color,
    val selectorLine: Color,
    val danger: Color,
    val dangerSoft: Color,
)

val LightDshColors = DshColors(
    isDark = false,
    canvas = Color(0xFFF6F6F3),
    card = Color(0xFFFFFFFF),
    ink = Color(0xFF111110),
    ink2 = Color(0xFF6E6E69),
    ink3 = Color(0xFFA3A39E),
    placeholder = Color(0xFF8C8C86),
    hairline = Color(0xFFEFEFEB),
    line = Color(0xFFE6E6E1),
    subtle = Color(0xFFF4F4F0),
    faint = Color(0xFFF7F7F4),
    onInk = Color(0xFFFFFFFF),
    scrim = Color(0x61111110),
    selectorScrim = Color(0x5C111110),
    handle = Color(0xFFD9D9D3),
    switchOff = Color(0xFFE2E2DC),
    knobOff = Color(0xFFFFFFFF),
    knobOn = Color(0xFFFFFFFF),
    online = Color(0xFF3DBE6B),
    sendOff = Color(0xFFE4E4DF),
    sendOffGlyph = Color(0xFFFFFFFF),
    controlDisabled = Color(0xFFE4E4DF),
    disabledFill = Color(0xFFF1F1ED),
    disabledGlyph = Color(0xFFC4C4BF),
    selectorBg = Color(0xFFFFFFFF),
    selectorLabel = Color(0xFF111110),
    selectorValue = Color(0xFF6E6E69),
    selectorChev = Color(0xFFA3A39E),
    selectorLine = Color(0xFFEFEFEB),
    danger = Color(0xFFB42318),
    dangerSoft = Color(0xFFFDECEA),
)

val DarkDshColors = DshColors(
    isDark = true,
    canvas = Color(0xFF121211),
    card = Color(0xFF1D1D1B),
    ink = Color(0xFFF5F5F1),
    ink2 = Color(0xFFA9A9A2),
    ink3 = Color(0xFF777771),
    placeholder = Color(0xFF7C7C76),
    hairline = Color(0xFF2A2A27),
    line = Color(0xFF34342F),
    subtle = Color(0xFF262623),
    faint = Color(0xFF232320),
    onInk = Color(0xFF141413),
    scrim = Color(0x99000000),
    selectorScrim = Color(0x99000000),
    handle = Color(0xFF3A3A35),
    switchOff = Color(0xFF34342F),
    knobOff = Color(0xFF8A8A84),
    knobOn = Color(0xFF121211),
    online = Color(0xFF3DBE6B),
    sendOff = Color(0xFF2E2E2B),
    sendOffGlyph = Color(0xFF7C7C76),
    controlDisabled = Color(0xFF34342F),
    disabledFill = Color(0xFF242421),
    disabledGlyph = Color(0xFF5C5C56),
    selectorBg = Color(0xFF1C1C1A),
    selectorLabel = Color(0xFFFFFFFF),
    selectorValue = Color(0xFFB9B9B3),
    selectorChev = Color(0xFF8C8C86),
    selectorLine = Color(0x1AFFFFFF),
    danger = Color(0xFFF97066),
    dangerSoft = Color(0xFF3A1F1C),
)

@Immutable
data class DshTypography(
    val page: TextStyle,
    val brand: TextStyle,
    val nav: TextStyle,
    val item: TextStyle,
    val body: TextStyle,
    val bodyStrong: TextStyle,
    val placeholder: TextStyle,
    val bubble: TextStyle,
    val exec: TextStyle,
    val meta: TextStyle,
    val caption: TextStyle,
    val captionMedium: TextStyle,
    val button: TextStyle,
    val tab: TextStyle,
    val tabSelected: TextStyle,
    val sheetTitle: TextStyle,
    val selectorLabel: TextStyle,
    val selectorValue: TextStyle,
    val option: TextStyle,
    val optionSelected: TextStyle,
    val optionSelectedBold: TextStyle,
    val sheetDescription: TextStyle,
    val sheetOptionTitle: TextStyle,
    val sheetOptionHint: TextStyle,
    val infoCardText: TextStyle,
)

private val Sans = FontFamily.SansSerif

val DefaultDshTypography = DshTypography(
    page = TextStyle(fontFamily = Sans, fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold),
    brand = TextStyle(fontFamily = Sans, fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    nav = TextStyle(fontFamily = Sans, fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold),
    item = TextStyle(fontFamily = Sans, fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium),
    body = TextStyle(fontFamily = Sans, fontSize = 15.sp, lineHeight = 24.sp, fontWeight = FontWeight.Normal),
    bodyStrong = TextStyle(fontFamily = Sans, fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
    placeholder = TextStyle(fontFamily = Sans, fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal),
    bubble = TextStyle(fontFamily = Sans, fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal),
    exec = TextStyle(fontFamily = Sans, fontSize = 13.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
    meta = TextStyle(fontFamily = Sans, fontSize = 13.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
    caption = TextStyle(fontFamily = Sans, fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal),
    captionMedium = TextStyle(fontFamily = Sans, fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    button = TextStyle(fontFamily = Sans, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold),
    tab = TextStyle(fontFamily = Sans, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.2.sp),
    tabSelected = TextStyle(fontFamily = Sans, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.2.sp),
    sheetTitle = TextStyle(fontFamily = Sans, fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold),
    selectorLabel = TextStyle(fontFamily = Sans, fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
    selectorValue = TextStyle(fontFamily = Sans, fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal),
    option = TextStyle(fontFamily = Sans, fontSize = 16.5.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium),
    optionSelected = TextStyle(fontFamily = Sans, fontSize = 16.5.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    optionSelectedBold = TextStyle(fontFamily = Sans, fontSize = 16.5.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold),
    sheetDescription = TextStyle(fontFamily = Sans, fontSize = 14.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal),
    sheetOptionTitle = TextStyle(fontFamily = Sans, fontSize = 16.5.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium),
    sheetOptionHint = TextStyle(fontFamily = Sans, fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal),
    infoCardText = TextStyle(fontFamily = Sans, fontSize = 13.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
)

object DshSpacing {
    val page = 24.dp
    val cardPadding = 24.dp
}

object DshRadius {
    val card = 28.dp
    val sheet = 28.dp
    val inner = 14.dp
    val bubble = 22.dp
}

object DshElevation {
    val soft = 6.dp
    val float = 12.dp
    val panel = 18.dp
    val sheet = 20.dp
}

val LocalDshColors = staticCompositionLocalOf { LightDshColors }
val LocalDshTypography = staticCompositionLocalOf { DefaultDshTypography }

object DshTheme {
    val colors: DshColors
        @Composable
        @ReadOnlyComposable
        get() = LocalDshColors.current

    val typography: DshTypography
        @Composable
        @ReadOnlyComposable
        get() = LocalDshTypography.current
}

@Composable
fun DSHRelayTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkDshColors else LightDshColors
    val materialColors = if (darkTheme) {
        darkColorScheme(
            primary = colors.ink,
            onPrimary = colors.onInk,
            secondary = colors.ink,
            onSecondary = colors.onInk,
            background = colors.canvas,
            onBackground = colors.ink,
            surface = colors.card,
            onSurface = colors.ink,
            surfaceVariant = colors.subtle,
            onSurfaceVariant = colors.ink2,
            outline = colors.hairline,
            error = colors.danger,
            onError = Color.White,
        )
    } else {
        lightColorScheme(
            primary = colors.ink,
            onPrimary = colors.onInk,
            secondary = colors.ink,
            onSecondary = colors.onInk,
            background = colors.canvas,
            onBackground = colors.ink,
            surface = colors.card,
            onSurface = colors.ink,
            surfaceVariant = colors.subtle,
            onSurfaceVariant = colors.ink2,
            outline = colors.hairline,
            error = colors.danger,
            onError = Color.White,
        )
    }
    CompositionLocalProvider(
        LocalDshColors provides colors,
        LocalDshTypography provides DefaultDshTypography,
    ) {
        MaterialTheme(colorScheme = materialColors, content = content)
    }
}
