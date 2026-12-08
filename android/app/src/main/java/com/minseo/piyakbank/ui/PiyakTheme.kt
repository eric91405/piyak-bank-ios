package com.minseo.piyakbank.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.minseo.piyakbank.R

// The B-3 "sticker" look: cream paper, dark outlines, hard shadows, bright fills.
// The bright fills are the same in light and dark mode and always carry ink.
internal val Sunflower = Color(0xFFFFD43B)
internal val WarmInk = Color(0xFF2B2A3F)
internal val Lavender = Color(0xFFCDBDFF)
internal val Mint = Color(0xFF9EE6CC)
internal val Peach = Color(0xFFFFB59A)
/** Hard shadow under the dark "finish" button, where an ink shadow would vanish. */
internal val DarkButtonShade = Color(0xFF8C7A2E)

internal val LightColors = lightColorScheme(
    primary = Color(0xFF6653BE), onPrimary = Color.White,
    primaryContainer = Sunflower, onPrimaryContainer = WarmInk,
    secondary = Color(0xFF5B5970), onSecondary = Color.White,
    secondaryContainer = Lavender, onSecondaryContainer = WarmInk,
    tertiary = Color(0xFF17775A), onTertiary = Color.White,
    tertiaryContainer = Mint, onTertiaryContainer = WarmInk,
    background = Color(0xFFFFF4D6), onBackground = WarmInk,
    surface = Color.White, onSurface = WarmInk,
    surfaceVariant = Color(0xFFF7EBC6), onSurfaceVariant = Color(0xFF5B5970),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White, surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White, surfaceContainerHighest = Color(0xFFF7EBC6),
    outline = WarmInk, outlineVariant = Color(0xFFE0D5B2),
    error = Color(0xFFAA3535), onError = Color.White,
    inverseSurface = WarmInk, inverseOnSurface = Color(0xFFFFF4D6), inversePrimary = Sunflower,
)
private val DarkColors = darkColorScheme(
    primary = Color(0xFFB9A8FF), onPrimary = WarmInk,
    primaryContainer = Sunflower, onPrimaryContainer = WarmInk,
    secondary = Color(0xFFBAB6CC), onSecondary = WarmInk,
    secondaryContainer = Lavender, onSecondaryContainer = WarmInk,
    tertiary = Mint, onTertiary = WarmInk,
    tertiaryContainer = Mint, onTertiaryContainer = WarmInk,
    background = Color(0xFF20212D), onBackground = Color(0xFFF4F0E6),
    surface = Color(0xFF303140), onSurface = Color(0xFFF4F0E6),
    surfaceVariant = Color(0xFF24253A), onSurfaceVariant = Color(0xFFBAB6CC),
    surfaceContainerLowest = Color(0xFF303140), surfaceContainerLow = Color(0xFF303140), surfaceContainer = Color(0xFF303140),
    surfaceContainerHigh = Color(0xFF303140), surfaceContainerHighest = Color(0xFF24253A),
    // Field borders need to be seen on the dark card; the sticker outline itself is `LocalSticker.line`.
    outline = Color(0xFFBAB6CC), outlineVariant = Color(0xFF4A4B5E),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
    inverseSurface = Color(0xFFF4F0E6), inverseOnSurface = WarmInk, inversePrimary = Color(0xFF6653BE),
)

/** Jua, the rounded display face of the sticker look (SIL OFL 1.1; the licence is bundled in assets/licenses). */
internal val Jua = FontFamily(Font(R.font.jua_regular, FontWeight.Normal))

// Jua has one weight, so headings ask for it as it is instead of a synthetic bold.
private fun display(size: Int, line: Int) = TextStyle(fontFamily = Jua, fontWeight = FontWeight.Normal, fontSize = size.sp, lineHeight = line.sp)
private val StickerType = Typography(
    displaySmall = display(38, 46),
    headlineLarge = display(31, 40),
    headlineMedium = display(27, 35),
    // Dialog titles.
    headlineSmall = display(23, 31),
    titleLarge = display(23, 31),
    titleMedium = display(18, 26),
    titleSmall = display(15, 22),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 25.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 19.sp),
    labelLarge = display(15, 21),
    labelMedium = display(13, 18),
    labelSmall = display(12, 17),
)

@Composable
internal fun PiyakTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val sticker = if (dark) StickerColors(line = Color(0xFF0B0A14), track = Color(0xFF24253A)) else StickerColors(line = WarmInk, track = Color.White)
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, typography = StickerType) {
        CompositionLocalProvider(LocalSticker provides sticker, content = content)
    }
}
