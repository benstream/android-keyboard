package org.futo.inputmethod.latin.uix.theme.presets

import androidx.compose.ui.graphics.Color
import org.futo.inputmethod.latin.R
import org.futo.inputmethod.latin.uix.extendedDarkColorScheme
import org.futo.inputmethod.latin.uix.theme.AdvancedThemeOptions
import org.futo.inputmethod.latin.uix.theme.ThemeOption

private val baseScheme = extendedDarkColorScheme(
    primary = Color(0xFFB2C8FF),
    onPrimary = Color(0xFF131D36),
    primaryContainer = Color(0xFF131D36),
    onPrimaryContainer = Color(0xFFE6E6EE),
    secondary = Color(0xFFA7B3D1),
    onSecondary = Color(0xFF393B40),
    secondaryContainer = Color(0xFF17181C),
    onSecondaryContainer = Color(0xFF949499),
    tertiary = Color(0xFFADC6FF),
    onTertiary = Color(0xFF394866),
    tertiaryContainer = Color(0xFF44567A),
    onTertiaryContainer = Color(0xFFD6E3FF),
    error = Color(0xFFFA6060),
    onError = Color(0xFF663939),
    errorContainer = Color(0xFF732323),
    onErrorContainer = Color(0xFFFFD6D6),
    outline = Color(0xFF3A3A3A),
    outlineVariant = Color(0xFF1D1E24),
    surface = Color(0xFF141414),
    onSurface = Color(0xFFFFFFFF),
    onSurfaceVariant = Color(0xFF949494),
    surfaceContainerHighest = Color(0xFF2C2F38),
    shadow = Color(0xFF000000).copy(alpha = 0.7f),
    keyboardSurface = Color(0xFF141414),
    keyboardSurfaceDim = Color(0xFF141414),
    keyboardContainer = Color(0xFF232323),
    keyboardContainerVariant = Color(0xFF232323),
    onKeyboardContainer = Color(0xFFFFFFFF),
    keyboardPress = Color(0xFF3A3A3A),
    keyboardFade0 = Color(0xFF141414),
    keyboardFade1 = Color(0xFF141414),
    primaryTransparent = Color(0xFFB2C8FF).copy(alpha = 0.3f),
    onSurfaceTransparent = Color(0xFFFFFFFF).copy(alpha = 0.1f),
    keyboardContainerPressed = Color(0xFF3A3A3A),
    onKeyboardContainerPressed = Color(0xFFFFFFFF),
    hintColor = Color(0xFF777777)
)

private val darkScheme = baseScheme.copy(
    extended = baseScheme.extended.copy(
        advancedThemeOptions = AdvancedThemeOptions(
            keyRoundness = 0.82f,
            keyBorders = true,
            textSizeMultiplier = 0.90f,
            hintSizeMultiplier = 1.07f,
            textWeight = 400f,
            hintWeight = 300f,
            spaceLabelWeight = 500f,
            keyIconSizeMultiplier = 1.945f,
            hintIconSizeMultiplier = 0.957f,
            suggestionBarHeightDp = 38.0f,
            showSuggestionIndicators = false,
            centerHints = true,
            enterKeyUsesKeyColor = true,
            capsLockUsesKeyColor = true,
            swiftKeyIcons = true
        )
    )
)

val SwiftKeyDark = ThemeOption(
    dynamic = false,
    key = "SwiftKeyDark",
    name = R.string.theme_swiftkey_dark,
    available = { true }
) {
    darkScheme
}
