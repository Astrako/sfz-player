package com.astrako.sfzplayer.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.astrako.sfzplayer.settings.CustomThemeColors
import com.astrako.sfzplayer.settings.ThemeMode
import com.astrako.sfzplayer.settings.ThemeVariant

private val DarkScheme = darkColorScheme(
    primary = MintDark,
    onPrimary = Color(0xFF00201C),
    primaryContainer = Color(0xFF10473F),
    onPrimaryContainer = Color(0xFFB6F4E8),
    inversePrimary = Color(0xFF1B6F62),
    secondary = BrassDark,
    onSecondary = Color(0xFF2B1700),
    secondaryContainer = Color(0xFF4B3117),
    onSecondaryContainer = Color(0xFFFFE0BE),
    tertiary = PeriwinkleDark,
    onTertiary = Color(0xFF101E4D),
    tertiaryContainer = Color(0xFF273569),
    onTertiaryContainer = Color(0xFFDDE1FF),
    background = Ink,
    onBackground = Color(0xFFE7EBF2),
    surface = InkSurface,
    onSurface = Color(0xFFE7EBF2),
    surfaceVariant = Color(0xFF1A2130),
    onSurfaceVariant = Color(0xFFAAB5C7),
    surfaceTint = MintDark,
    inverseSurface = Color(0xFFE2E8F0),
    inverseOnSurface = Color(0xFF1E2530),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF586478),
    outlineVariant = InkOutline,
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF252E3F),
    surfaceDim = Ink,
    surfaceContainerLowest = Color(0xFF06080C),
    surfaceContainerLow = InkSurfaceLow,
    surfaceContainer = Color(0xFF121825),
    surfaceContainerHigh = InkSurfaceHigh,
    surfaceContainerHighest = Color(0xFF1F293B)
)

private val LightScheme = lightColorScheme(
    primary = MintLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFA8F2E3),
    onPrimaryContainer = Color(0xFF00201C),
    inversePrimary = MintDark,
    secondary = BrassLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE0BE),
    onSecondaryContainer = Color(0xFF2B1700),
    tertiary = PeriwinkleLight,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDDE1FF),
    onTertiaryContainer = Color(0xFF101E4D),
    background = Paper,
    onBackground = Color(0xFF1A1D22),
    surface = PaperSurface,
    onSurface = Color(0xFF1A1D22),
    surfaceVariant = Color(0xFFE7E6DE),
    onSurfaceVariant = Color(0xFF4C544F),
    surfaceTint = MintLight,
    inverseSurface = Color(0xFF2E3138),
    inverseOnSurface = Color(0xFFF0F1F4),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    outline = Color(0xFF77817B),
    outlineVariant = PaperOutline,
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFDCDBD4),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = PaperSurfaceLow,
    surfaceContainer = Color(0xFFEDECE5),
    surfaceContainerHigh = Color(0xFFE8E7E0),
    surfaceContainerHighest = Color(0xFFE2E1DA)
)

private val MidnightScheme = darkColorScheme(
    primary = Color(0xFF8FCBFF),
    onPrimary = Color(0xFF00344D),
    primaryContainer = Color(0xFF164E6B),
    onPrimaryContainer = Color(0xFFD1E9FF),
    inversePrimary = Color(0xFF00658F),
    secondary = Color(0xFFFFC857),
    onSecondary = Color(0xFF3D2E00),
    secondaryContainer = Color(0xFF5A4300),
    onSecondaryContainer = Color(0xFFFFE7A8),
    tertiary = Color(0xFFD0BCFF),
    onTertiary = Color(0xFF2E1A52),
    tertiaryContainer = Color(0xFF46336B),
    onTertiaryContainer = Color(0xFFEADDFF),
    background = Color(0xFF070B18),
    onBackground = Color(0xFFE3E9F7),
    surface = Color(0xFF0C1322),
    onSurface = Color(0xFFE3E9F7),
    surfaceVariant = Color(0xFF1B263B),
    onSurfaceVariant = Color(0xFFAAB8D4),
    surfaceTint = Color(0xFF8FCBFF),
    inverseSurface = Color(0xFFE3E9F7),
    inverseOnSurface = Color(0xFF1B263B),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF526581),
    outlineVariant = Color(0xFF2A3A52),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF24324A),
    surfaceDim = Color(0xFF070B18),
    surfaceContainerLowest = Color(0xFF040711),
    surfaceContainerLow = Color(0xFF0A101D),
    surfaceContainer = Color(0xFF101827),
    surfaceContainerHigh = Color(0xFF172235),
    surfaceContainerHighest = Color(0xFF1F2D44)
)

private val NordScheme = lightColorScheme(
    primary = Color(0xFF3B6E8F),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD3E8F5),
    onPrimaryContainer = Color(0xFF082B3E),
    inversePrimary = Color(0xFF8FCBFF),
    secondary = Color(0xFF5E7A63),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD4E8D6),
    onSecondaryContainer = Color(0xFF152B1A),
    tertiary = Color(0xFF75658F),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE7DDF5),
    onTertiaryContainer = Color(0xFF2A1C3D),
    background = Color(0xFFF1F4F6),
    onBackground = Color(0xFF1A232B),
    surface = Color(0xFFFAFCFD),
    onSurface = Color(0xFF1A232B),
    surfaceVariant = Color(0xFFE2E9ED),
    onSurfaceVariant = Color(0xFF4B5A64),
    surfaceTint = Color(0xFF3B6E8F),
    inverseSurface = Color(0xFF2E3640),
    inverseOnSurface = Color(0xFFF0F4F7),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    outline = Color(0xFF7C8C96),
    outlineVariant = Color(0xFFD0DADF),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFD9E1E5),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF6F9FA),
    surfaceContainer = Color(0xFFEAF0F2),
    surfaceContainerHigh = Color(0xFFE4EBEE),
    surfaceContainerHighest = Color(0xFFDDE6EA)
)

private val SunsetScheme = darkColorScheme(
    primary = Color(0xFFFFB877),
    onPrimary = Color(0xFF4A2800),
    primaryContainer = Color(0xFF6A3C0B),
    onPrimaryContainer = Color(0xFFFFDCC0),
    inversePrimary = Color(0xFF8B5000),
    secondary = Color(0xFFE88B8B),
    onSecondary = Color(0xFF4B1414),
    secondaryContainer = Color(0xFF6E2A2A),
    onSecondaryContainer = Color(0xFFFFDADA),
    tertiary = Color(0xFFC7B8FF),
    onTertiary = Color(0xFF2E1A52),
    tertiaryContainer = Color(0xFF46336B),
    onTertiaryContainer = Color(0xFFEADDFF),
    background = Color(0xFF140D0B),
    onBackground = Color(0xFFF5E5DE),
    surface = Color(0xFF1D1310),
    onSurface = Color(0xFFF5E5DE),
    surfaceVariant = Color(0xFF2D201B),
    onSurfaceVariant = Color(0xFFCDB5AA),
    surfaceTint = Color(0xFFFFB877),
    inverseSurface = Color(0xFFF5E5DE),
    inverseOnSurface = Color(0xFF2D201B),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF6E564C),
    outlineVariant = Color(0xFF3D2E27),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF3A2922),
    surfaceDim = Color(0xFF140D0B),
    surfaceContainerLowest = Color(0xFF0C0705),
    surfaceContainerLow = Color(0xFF170F0C),
    surfaceContainer = Color(0xFF211611),
    surfaceContainerHigh = Color(0xFF2B1D17),
    surfaceContainerHighest = Color(0xFF36251E)
)

private val OceanScheme = darkColorScheme(
    primary = Color(0xFF6FE7E0),
    onPrimary = Color(0xFF00201F),
    primaryContainer = Color(0xFF0E4B4A),
    onPrimaryContainer = Color(0xFFB2FFF9),
    inversePrimary = Color(0xFF0F6E68),
    secondary = Color(0xFFFFCF8A),
    onSecondary = Color(0xFF3A2600),
    secondaryContainer = Color(0xFF5C3B0C),
    onSecondaryContainer = Color(0xFFFFE4BE),
    tertiary = Color(0xFFFF9FB2),
    onTertiary = Color(0xFF4A1020),
    tertiaryContainer = Color(0xFF6B2433),
    onTertiaryContainer = Color(0xFFFFDCE2),
    background = Color(0xFF04121A),
    onBackground = Color(0xFFDCE8F2),
    surface = Color(0xFF0A1C28),
    onSurface = Color(0xFFDCE8F2),
    surfaceVariant = Color(0xFF163040),
    onSurfaceVariant = Color(0xFFA9C1D2),
    surfaceTint = Color(0xFF6FE7E0),
    inverseSurface = Color(0xFFDCE8F2),
    inverseOnSurface = Color(0xFF163040),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF4D6A7C),
    outlineVariant = Color(0xFF223D4D),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF203B4C),
    surfaceDim = Color(0xFF04121A),
    surfaceContainerLowest = Color(0xFF020B12),
    surfaceContainerLow = Color(0xFF071823),
    surfaceContainer = Color(0xFF0D2432),
    surfaceContainerHigh = Color(0xFF132E3E),
    surfaceContainerHighest = Color(0xFF1A3A4C)
)

private val NeonScheme = darkColorScheme(
    primary = Color(0xFFFF6EC7),
    onPrimary = Color(0xFF3D0029),
    primaryContainer = Color(0xFF651147),
    onPrimaryContainer = Color(0xFFFFD8F0),
    inversePrimary = Color(0xFF9A3A78),
    secondary = Color(0xFFD8FF6E),
    onSecondary = Color(0xFF283300),
    secondaryContainer = Color(0xFF415200),
    onSecondaryContainer = Color(0xFFEAFFB5),
    tertiary = Color(0xFF9A8CFF),
    onTertiary = Color(0xFF1D0B6B),
    tertiaryContainer = Color(0xFF322A7C),
    onTertiaryContainer = Color(0xFFE7E2FF),
    background = Color(0xFF080612),
    onBackground = Color(0xFFEDE7F6),
    surface = Color(0xFF100B1E),
    onSurface = Color(0xFFEDE7F6),
    surfaceVariant = Color(0xFF1D1630),
    onSurfaceVariant = Color(0xFFBFB4D6),
    surfaceTint = Color(0xFFFF6EC7),
    inverseSurface = Color(0xFFEDE7F6),
    inverseOnSurface = Color(0xFF1D1630),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF645A78),
    outlineVariant = Color(0xFF322946),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF2A2140),
    surfaceDim = Color(0xFF080612),
    surfaceContainerLowest = Color(0xFF05030B),
    surfaceContainerLow = Color(0xFF0C0817),
    surfaceContainer = Color(0xFF151025),
    surfaceContainerHigh = Color(0xFF1E1731),
    surfaceContainerHighest = Color(0xFF281F3E)
)

private val ForestScheme = lightColorScheme(
    primary = Color(0xFF2E6B4F),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB5F0D0),
    onPrimaryContainer = Color(0xFF002114),
    inversePrimary = Color(0xFF7DDBA9),
    secondary = Color(0xFF7A5A24),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF5DEB0),
    onSecondaryContainer = Color(0xFF291A00),
    tertiary = Color(0xFF2F6F6A),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFB4ECE7),
    onTertiaryContainer = Color(0xFF00201E),
    background = Color(0xFFF2F6EF),
    onBackground = Color(0xFF182019),
    surface = Color(0xFFFBFDF8),
    onSurface = Color(0xFF182019),
    surfaceVariant = Color(0xFFDEE9DF),
    onSurfaceVariant = Color(0xFF3F4A42),
    surfaceTint = Color(0xFF2E6B4F),
    inverseSurface = Color(0xFF2C342D),
    inverseOnSurface = Color(0xFFEDF3EA),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    outline = Color(0xFF6F7C72),
    outlineVariant = Color(0xFFC7D5C9),
    scrim = Color(0xFF000000),
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFD9E4D9),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF6FAF3),
    surfaceContainer = Color(0xFFEDF3EA),
    surfaceContainerHigh = Color(0xFFE7EEE4),
    surfaceContainerHighest = Color(0xFFE0E8DD)
)

private val SepiaScheme = lightColorScheme(
    primary = Color(0xFF7A5230),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFF0D5B6),
    onPrimaryContainer = Color(0xFF2B1704),
    inversePrimary = Color(0xFFE7B98D),
    secondary = Color(0xFF6A6B3C),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE8E8B9),
    onSecondaryContainer = Color(0xFF1E1F00),
    tertiary = Color(0xFF52657A),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD4E3F5),
    onTertiaryContainer = Color(0xFF0B1D2E),
    background = Color(0xFFF5EDDF),
    onBackground = Color(0xFF231A10),
    surface = Color(0xFFFCF7EC),
    onSurface = Color(0xFF231A10),
    surfaceVariant = Color(0xFFE8DFD0),
    onSurfaceVariant = Color(0xFF51473B),
    surfaceTint = Color(0xFF7A5230),
    inverseSurface = Color(0xFF392E23),
    inverseOnSurface = Color(0xFFF4E7D9),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    outline = Color(0xFF84786A),
    outlineVariant = Color(0xFFD5C9B8),
    scrim = Color(0xFF000000),
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFE2D7C5),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFAF3E7),
    surfaceContainer = Color(0xFFF2E8D8),
    surfaceContainerHigh = Color(0xFFECE1D0),
    surfaceContainerHighest = Color(0xFFE6DAC7)
)

private val EmberScheme = darkColorScheme(
    primary = Color(0xFFFF9E6D),
    onPrimary = Color(0xFF351000),
    primaryContainer = Color(0xFF5C2A10),
    onPrimaryContainer = Color(0xFFFFDCC8),
    inversePrimary = Color(0xFF9A4A1E),
    secondary = Color(0xFFFFD166),
    onSecondary = Color(0xFF3A2A00),
    secondaryContainer = Color(0xFF574200),
    onSecondaryContainer = Color(0xFFFFE9A8),
    tertiary = Color(0xFFFF8FA3),
    onTertiary = Color(0xFF4A1020),
    tertiaryContainer = Color(0xFF6B2433),
    onTertiaryContainer = Color(0xFFFFDCE2),
    background = Color(0xFF140B08),
    onBackground = Color(0xFFF4E4DC),
    surface = Color(0xFF1D100C),
    onSurface = Color(0xFFF4E4DC),
    surfaceVariant = Color(0xFF2D1C16),
    onSurfaceVariant = Color(0xFFCDB3A7),
    surfaceTint = Color(0xFFFF9E6D),
    inverseSurface = Color(0xFFF4E4DC),
    inverseOnSurface = Color(0xFF2D1C16),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF6E564C),
    outlineVariant = Color(0xFF3D2E27),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF3A2922),
    surfaceDim = Color(0xFF140B08),
    surfaceContainerLowest = Color(0xFF0C0705),
    surfaceContainerLow = Color(0xFF170F0C),
    surfaceContainer = Color(0xFF211611),
    surfaceContainerHigh = Color(0xFF2B1D17),
    surfaceContainerHighest = Color(0xFF36251E)
)

private val TwilightScheme = darkColorScheme(
    primary = Color(0xFFB7A6FF),
    onPrimary = Color(0xFF20105C),
    primaryContainer = Color(0xFF392A75),
    onPrimaryContainer = Color(0xFFE8E0FF),
    inversePrimary = Color(0xFF5A48A8),
    secondary = Color(0xFF7FD1FF),
    onSecondary = Color(0xFF00344D),
    secondaryContainer = Color(0xFF164E6B),
    onSecondaryContainer = Color(0xFFD1E9FF),
    tertiary = Color(0xFFFF9EDB),
    onTertiary = Color(0xFF4A103C),
    tertiaryContainer = Color(0xFF6B2458),
    onTertiaryContainer = Color(0xFFFFD8F2),
    background = Color(0xFF0B0918),
    onBackground = Color(0xFFE8E3F5),
    surface = Color(0xFF121026),
    onSurface = Color(0xFFE8E3F5),
    surfaceVariant = Color(0xFF201C39),
    onSurfaceVariant = Color(0xFFBEB4D6),
    surfaceTint = Color(0xFFB7A6FF),
    inverseSurface = Color(0xFFE8E3F5),
    inverseOnSurface = Color(0xFF201C39),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF645A78),
    outlineVariant = Color(0xFF322946),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF2A2140),
    surfaceDim = Color(0xFF0B0918),
    surfaceContainerLowest = Color(0xFF060410),
    surfaceContainerLow = Color(0xFF0E0B1D),
    surfaceContainer = Color(0xFF171329),
    surfaceContainerHigh = Color(0xFF211A36),
    surfaceContainerHighest = Color(0xFF2B2245)
)

private val BlossomScheme = lightColorScheme(
    primary = Color(0xFFB2456E),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFD9E3),
    onPrimaryContainer = Color(0xFF3E0019),
    inversePrimary = Color(0xFFFFB1C8),
    secondary = Color(0xFF8A5A3C),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF6DCC8),
    onSecondaryContainer = Color(0xFF2F1506),
    tertiary = Color(0xFF4F6D9A),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD6E3FF),
    onTertiaryContainer = Color(0xFF001B3C),
    background = Color(0xFFFBF0F3),
    onBackground = Color(0xFF23181C),
    surface = Color(0xFFFFF9FB),
    onSurface = Color(0xFF23181C),
    surfaceVariant = Color(0xFFEFDFE4),
    onSurfaceVariant = Color(0xFF514348),
    surfaceTint = Color(0xFFB2456E),
    inverseSurface = Color(0xFF392D31),
    inverseOnSurface = Color(0xFFFEEDF2),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    outline = Color(0xFF837378),
    outlineVariant = Color(0xFFD5C2C7),
    scrim = Color(0xFF000000),
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFE4D6DA),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFEF3F7),
    surfaceContainer = Color(0xFFF8E9EE),
    surfaceContainerHigh = Color(0xFFF2E3E8),
    surfaceContainerHighest = Color(0xFFECDDE2)
)

private val SageScheme = lightColorScheme(
    primary = Color(0xFF4C6B52),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCDEBCF),
    onPrimaryContainer = Color(0xFF082012),
    inversePrimary = Color(0xFF9ED4A4),
    secondary = Color(0xFF7A6A3A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF1E2B0),
    onSecondaryContainer = Color(0xFF251A00),
    tertiary = Color(0xFF4A6B7A),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFCDE7F2),
    onTertiaryContainer = Color(0xFF001F29),
    background = Color(0xFFF0F4EF),
    onBackground = Color(0xFF191D19),
    surface = Color(0xFFFAFCF8),
    onSurface = Color(0xFF191D19),
    surfaceVariant = Color(0xFFDDE6DD),
    onSurfaceVariant = Color(0xFF414941),
    surfaceTint = Color(0xFF4C6B52),
    inverseSurface = Color(0xFF2D322D),
    inverseOnSurface = Color(0xFFEFF2ED),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    outline = Color(0xFF717970),
    outlineVariant = Color(0xFFC4CEC4),
    scrim = Color(0xFF000000),
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFDCE3DC),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF5F8F3),
    surfaceContainer = Color(0xFFEEF2ED),
    surfaceContainerHigh = Color(0xFFE8EDE7),
    surfaceContainerHighest = Color(0xFFE2E8E1)
)

private fun paletteScheme(
    dark: Boolean,
    primary: Color,
    secondary: Color,
    tertiary: Color,
    background: Color,
    surface: Color
): ColorScheme {
    val onBackground = contentOn(background)
    val onSurface = contentOn(surface)
    val surfaceVariant = if (dark) {
        blendColors(surface, Color.White, 0.10f)
    } else {
        blendColors(surface, Color.Black, 0.08f)
    }
    val onSurfaceVariant = blendColors(onSurface, surfaceVariant, 0.42f)
    val outline = blendColors(onSurface, surface, 0.55f)
    val outlineVariant = blendColors(surface, onSurface, 0.20f)
    val lowest = if (dark) blendColors(surface, Color.Black, 0.35f) else Color.White
    val low = if (dark) blendColors(surface, Color.Black, 0.16f) else blendColors(surface, Color.White, 0.55f)
    val high = if (dark) blendColors(surface, Color.White, 0.06f) else blendColors(surface, Color.Black, 0.04f)
    val highest = if (dark) blendColors(surface, Color.White, 0.12f) else blendColors(surface, Color.Black, 0.08f)
    val brightness = if (dark) blendColors(surface, Color.White, 0.18f) else Color.White
    val dim = if (dark) blendColors(surface, Color.Black, 0.25f) else blendColors(surface, Color.Black, 0.12f)
    return if (dark) {
        darkColorScheme(
            primary = primary,
            onPrimary = contentOn(primary),
            primaryContainer = blendColors(primary, background, 0.58f),
            onPrimaryContainer = contentOn(blendColors(primary, background, 0.58f)),
            inversePrimary = blendColors(primary, Color.White, 0.35f),
            secondary = secondary,
            onSecondary = contentOn(secondary),
            secondaryContainer = blendColors(secondary, background, 0.58f),
            onSecondaryContainer = contentOn(blendColors(secondary, background, 0.58f)),
            tertiary = tertiary,
            onTertiary = contentOn(tertiary),
            tertiaryContainer = blendColors(tertiary, background, 0.58f),
            onTertiaryContainer = contentOn(blendColors(tertiary, background, 0.58f)),
            background = background,
            onBackground = onBackground,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = onSurfaceVariant,
            surfaceTint = primary,
            inverseSurface = onBackground,
            inverseOnSurface = background,
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF690005),
            errorContainer = Color(0xFF93000A),
            onErrorContainer = Color(0xFFFFDAD6),
            outline = outline,
            outlineVariant = outlineVariant,
            scrim = Color.Black,
            surfaceBright = brightness,
            surfaceDim = dim,
            surfaceContainerLowest = lowest,
            surfaceContainerLow = low,
            surfaceContainer = surface,
            surfaceContainerHigh = high,
            surfaceContainerHighest = highest
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = contentOn(primary),
            primaryContainer = blendColors(primary, Color.White, 0.72f),
            onPrimaryContainer = contentOn(blendColors(primary, Color.White, 0.72f)),
            inversePrimary = blendColors(primary, Color.Black, 0.20f),
            secondary = secondary,
            onSecondary = contentOn(secondary),
            secondaryContainer = blendColors(secondary, Color.White, 0.72f),
            onSecondaryContainer = contentOn(blendColors(secondary, Color.White, 0.72f)),
            tertiary = tertiary,
            onTertiary = contentOn(tertiary),
            tertiaryContainer = blendColors(tertiary, Color.White, 0.72f),
            onTertiaryContainer = contentOn(blendColors(tertiary, Color.White, 0.72f)),
            background = background,
            onBackground = onBackground,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = onSurfaceVariant,
            surfaceTint = primary,
            inverseSurface = onBackground,
            inverseOnSurface = background,
            error = Color(0xFFBA1A1A),
            onError = Color.White,
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF410002),
            outline = outline,
            outlineVariant = outlineVariant,
            scrim = Color.Black,
            surfaceBright = brightness,
            surfaceDim = dim,
            surfaceContainerLowest = lowest,
            surfaceContainerLow = low,
            surfaceContainer = surface,
            surfaceContainerHigh = high,
            surfaceContainerHighest = highest
        )
    }
}

private val VintageAmpScheme = paletteScheme(
    dark = false,
    primary = Color(0xFF8B5A2B),
    secondary = Color(0xFFC97B32),
    tertiary = Color(0xFF5D7052),
    background = Color(0xFFF1E7D4),
    surface = Color(0xFFFBF4E6)
)

private val StudioConsoleScheme = paletteScheme(
    dark = true,
    primary = Color(0xFFFF5A5F),
    secondary = Color(0xFFFFC857),
    tertiary = Color(0xFF8DD3FF),
    background = Color(0xFF090B0E),
    surface = Color(0xFF14181D)
)

private val SynthwaveScheme = paletteScheme(
    dark = true,
    primary = Color(0xFFFF5FD2),
    secondary = Color(0xFF5CE1FF),
    tertiary = Color(0xFFFFD166),
    background = Color(0xFF120A22),
    surface = Color(0xFF1C1035)
)

private val PaperScoreScheme = paletteScheme(
    dark = false,
    primary = Color(0xFF7A2E3A),
    secondary = Color(0xFFB08A3E),
    tertiary = Color(0xFF3E5C6B),
    background = Color(0xFFF6F1E6),
    surface = Color(0xFFFFFCF5)
)

private val OledBlackScheme = paletteScheme(
    dark = true,
    primary = Color(0xFF7DF9FF),
    secondary = Color(0xFFB6FFB0),
    tertiary = Color(0xFFFFD6A5),
    background = Color(0xFF000000),
    surface = Color(0xFF050505)
)

private val HighContrastScheme = paletteScheme(
    dark = true,
    primary = Color(0xFFFFEB3B),
    secondary = Color(0xFF00E5FF),
    tertiary = Color(0xFFFF80AB),
    background = Color(0xFF000000),
    surface = Color(0xFF0A0A0A)
)

private fun adaptScheme(base: ColorScheme, dark: Boolean): ColorScheme {
    val background = if (dark) {
        blendColors(base.background, Color.Black, 0.78f)
    } else {
        blendColors(base.background, Color.White, 0.82f)
    }
    val surface = if (dark) {
        blendColors(base.surface, Color.Black, 0.62f)
    } else {
        blendColors(base.surface, Color.White, 0.72f)
    }
    return paletteScheme(
        dark = dark,
        primary = base.primary,
        secondary = base.secondary,
        tertiary = base.tertiary,
        background = background,
        surface = surface
    )
}

private fun blendColors(a: Color, b: Color, amount: Float): Color {
    val t = amount.coerceIn(0f, 1f)
    return Color(
        red = a.red + (b.red - a.red) * t,
        green = a.green + (b.green - a.green) * t,
        blue = a.blue + (b.blue - a.blue) * t,
        alpha = 1f
    )
}

private fun contentOn(color: Color): Color =
    if (color.luminance() > 0.52f) Color(0xFF171A1F) else Color(0xFFF2F5FA)

private fun customScheme(colors: CustomThemeColors): ColorScheme {
    val primary = Color(colors.primary)
    val secondary = Color(colors.secondary)
    val background = Color(colors.background)
    val surface = Color(colors.surface)
    val tertiary = blendColors(primary, secondary, 0.45f)
    val onBackground = contentOn(background)
    val onSurface = contentOn(surface)
    val surfaceVariant = if (colors.dark) {
        blendColors(surface, Color.White, 0.09f)
    } else {
        blendColors(surface, Color.Black, 0.08f)
    }
    val onSurfaceVariant = blendColors(onSurface, surfaceVariant, 0.42f)
    val outline = blendColors(onSurface, surface, 0.55f)
    val outlineVariant = blendColors(surface, onSurface, 0.18f)
    val lowest = if (colors.dark) blendColors(surface, Color.Black, 0.35f) else Color.White
    val low = if (colors.dark) blendColors(surface, Color.Black, 0.16f) else blendColors(surface, Color.White, 0.55f)
    val high = if (colors.dark) blendColors(surface, Color.White, 0.06f) else blendColors(surface, Color.Black, 0.04f)
    val highest = if (colors.dark) blendColors(surface, Color.White, 0.11f) else blendColors(surface, Color.Black, 0.08f)
    val surfaceBright = if (colors.dark) blendColors(surface, Color.White, 0.18f) else Color.White
    val surfaceDim = if (colors.dark) blendColors(surface, Color.Black, 0.25f) else blendColors(surface, Color.Black, 0.12f)
    val error = if (colors.dark) Color(0xFFFFB4AB) else Color(0xFFBA1A1A)
    val onError = if (colors.dark) Color(0xFF690005) else Color.White
    return if (colors.dark) {
        darkColorScheme(
            primary = primary,
            onPrimary = contentOn(primary),
            primaryContainer = blendColors(primary, background, 0.58f),
            onPrimaryContainer = contentOn(blendColors(primary, background, 0.58f)),
            inversePrimary = blendColors(primary, Color.White, 0.35f),
            secondary = secondary,
            onSecondary = contentOn(secondary),
            secondaryContainer = blendColors(secondary, background, 0.58f),
            onSecondaryContainer = contentOn(blendColors(secondary, background, 0.58f)),
            tertiary = tertiary,
            onTertiary = contentOn(tertiary),
            tertiaryContainer = blendColors(tertiary, background, 0.58f),
            onTertiaryContainer = contentOn(blendColors(tertiary, background, 0.58f)),
            background = background,
            onBackground = onBackground,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = onSurfaceVariant,
            surfaceTint = primary,
            inverseSurface = onBackground,
            inverseOnSurface = background,
            error = error,
            onError = onError,
            errorContainer = Color(0xFF93000A),
            onErrorContainer = Color(0xFFFFDAD6),
            outline = outline,
            outlineVariant = outlineVariant,
            scrim = Color(0xFF000000),
            surfaceBright = surfaceBright,
            surfaceDim = surfaceDim,
            surfaceContainerLowest = lowest,
            surfaceContainerLow = low,
            surfaceContainer = surface,
            surfaceContainerHigh = high,
            surfaceContainerHighest = highest
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = contentOn(primary),
            primaryContainer = blendColors(primary, Color.White, 0.72f),
            onPrimaryContainer = contentOn(blendColors(primary, Color.White, 0.72f)),
            inversePrimary = blendColors(primary, Color.Black, 0.2f),
            secondary = secondary,
            onSecondary = contentOn(secondary),
            secondaryContainer = blendColors(secondary, Color.White, 0.72f),
            onSecondaryContainer = contentOn(blendColors(secondary, Color.White, 0.72f)),
            tertiary = tertiary,
            onTertiary = contentOn(tertiary),
            tertiaryContainer = blendColors(tertiary, Color.White, 0.72f),
            onTertiaryContainer = contentOn(blendColors(tertiary, Color.White, 0.72f)),
            background = background,
            onBackground = onBackground,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = onSurfaceVariant,
            surfaceTint = primary,
            inverseSurface = onBackground,
            inverseOnSurface = background,
            error = error,
            onError = onError,
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF410002),
            outline = outline,
            outlineVariant = outlineVariant,
            scrim = Color(0xFF000000),
            surfaceBright = surfaceBright,
            surfaceDim = surfaceDim,
            surfaceContainerLowest = lowest,
            surfaceContainerLow = low,
            surfaceContainer = surface,
            surfaceContainerHigh = high,
            surfaceContainerHighest = highest
        )
    }
}

private val SfzShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun SfzTheme(
    themeMode: ThemeMode = ThemeMode.System,
    customColors: CustomThemeColors = CustomThemeColors(),
    themeVariant: ThemeVariant = ThemeVariant.Auto,
    dynamicColor: Boolean = false,
    fontScale: Float = 1.0f,
    densityScale: Float = 1.0f,
    fontFamily: FontFamily = FontFamily.Default,
    content: @Composable () -> Unit
) {
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val baseDark = when (themeMode) {
        ThemeMode.System, ThemeMode.MaterialYou -> systemDark
        ThemeMode.Dark, ThemeMode.Midnight, ThemeMode.Sunset, ThemeMode.Ocean,
        ThemeMode.Neon, ThemeMode.Ember, ThemeMode.Twilight, ThemeMode.StudioConsole,
        ThemeMode.Synthwave, ThemeMode.OledBlack, ThemeMode.HighContrast -> true
        ThemeMode.Light, ThemeMode.Nord, ThemeMode.Forest, ThemeMode.Sepia,
        ThemeMode.Blossom, ThemeMode.Sage, ThemeMode.VintageAmp,
        ThemeMode.PaperScore -> false
        ThemeMode.Custom -> customColors.dark
    }
    val variantDark = when (themeVariant) {
        ThemeVariant.Auto -> baseDark
        ThemeVariant.Light -> false
        ThemeVariant.Dark -> true
    }
    val context = LocalContext.current
    val dynamicSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val useDynamic = dynamicColor && dynamicSupported
    val baseScheme = when (themeMode) {
        ThemeMode.System, ThemeMode.MaterialYou ->
            if (systemDark) DarkScheme else LightScheme
        ThemeMode.Dark -> DarkScheme
        ThemeMode.Light -> LightScheme
        ThemeMode.Midnight -> MidnightScheme
        ThemeMode.Nord -> NordScheme
        ThemeMode.Sunset -> SunsetScheme
        ThemeMode.Ocean -> OceanScheme
        ThemeMode.Forest -> ForestScheme
        ThemeMode.Neon -> NeonScheme
        ThemeMode.Sepia -> SepiaScheme
        ThemeMode.Ember -> EmberScheme
        ThemeMode.Twilight -> TwilightScheme
        ThemeMode.Blossom -> BlossomScheme
        ThemeMode.Sage -> SageScheme
        ThemeMode.VintageAmp -> VintageAmpScheme
        ThemeMode.StudioConsole -> StudioConsoleScheme
        ThemeMode.Synthwave -> SynthwaveScheme
        ThemeMode.PaperScore -> PaperScoreScheme
        ThemeMode.OledBlack -> OledBlackScheme
        ThemeMode.HighContrast -> HighContrastScheme
        ThemeMode.Custom -> customScheme(customColors)
    }
    val colorScheme = when {
        useDynamic && variantDark -> dynamicDarkColorScheme(context)
        useDynamic -> dynamicLightColorScheme(context)
        themeVariant == ThemeVariant.Auto || variantDark == baseDark -> baseScheme
        else -> adaptScheme(baseScheme, variantDark)
    }
    val darkTheme = variantDark
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }
    val currentDensity = LocalDensity.current
    val adjustedDensity = Density(
        density = currentDensity.density * densityScale,
        fontScale = currentDensity.fontScale * fontScale
    )
    val typography = if (fontFamily == FontFamily.Default) {
        SfzTypography
    } else {
        SfzTypography.copy(
            displayLarge = SfzTypography.displayLarge.copy(fontFamily = fontFamily),
            displayMedium = SfzTypography.displayMedium.copy(fontFamily = fontFamily),
            displaySmall = SfzTypography.displaySmall.copy(fontFamily = fontFamily),
            headlineLarge = SfzTypography.headlineLarge.copy(fontFamily = fontFamily),
            headlineMedium = SfzTypography.headlineMedium.copy(fontFamily = fontFamily),
            headlineSmall = SfzTypography.headlineSmall.copy(fontFamily = fontFamily),
            titleLarge = SfzTypography.titleLarge.copy(fontFamily = fontFamily),
            titleMedium = SfzTypography.titleMedium.copy(fontFamily = fontFamily),
            titleSmall = SfzTypography.titleSmall.copy(fontFamily = fontFamily),
            bodyLarge = SfzTypography.bodyLarge.copy(fontFamily = fontFamily),
            bodyMedium = SfzTypography.bodyMedium.copy(fontFamily = fontFamily),
            bodySmall = SfzTypography.bodySmall.copy(fontFamily = fontFamily),
            labelLarge = SfzTypography.labelLarge.copy(fontFamily = fontFamily),
            labelMedium = SfzTypography.labelMedium.copy(fontFamily = fontFamily),
            labelSmall = SfzTypography.labelSmall.copy(fontFamily = fontFamily)
        )
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography,
        shapes = SfzShapes
    ) {
        CompositionLocalProvider(
            LocalContentColor provides colorScheme.onBackground,
            LocalDensity provides adjustedDensity
        ) {
            content()
        }
    }
}
