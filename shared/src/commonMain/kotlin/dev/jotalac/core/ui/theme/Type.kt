package dev.jotalac.core.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import dev.jotalac.core.domain.AppFontFamily
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import git_writer.shared.generated.resources.*
import org.jetbrains.compose.resources.Font

val JetBrainsMonoFont: FontFamily
    @Composable
    get() = FontFamily(
        Font(Res.font.jetbrains_mono_regular, FontWeight.Normal),
        Font(Res.font.jetbrains_mono_italic, FontWeight.Normal, FontStyle.Italic),
        Font(Res.font.jetbrains_mono_light, FontWeight.Light),
        Font(Res.font.jetbrains_mono_medium, FontWeight.Medium),
        Font(Res.font.jetbrains_mono_bold, FontWeight.Bold),
    )

val SourceSerifFont: FontFamily
    @Composable
    get() = FontFamily(
        Font(Res.font.source_serif_4_regular, FontWeight.Normal),
        Font(Res.font.source_serif_4_italic, FontWeight.Normal, FontStyle.Italic),
        Font(Res.font.source_serif_4_light, FontWeight.Light),
        Font(Res.font.source_serif_4_medium, FontWeight.Medium),
        Font(Res.font.source_serif_4_bold, FontWeight.Bold),
    )

/** The font of the setting. */
val AppFontFamily.fontFamily: FontFamily
    @Composable
    get() = when (this) {
        AppFontFamily.DEFAULT -> FontFamily.Default
        AppFontFamily.MONOSPACE -> JetBrainsMonoFont
        AppFontFamily.SERIF -> SourceSerifFont
    }

fun Typography.withFontFamily(font: FontFamily) = Typography(
    displayLarge = displayLarge.copy(fontFamily = font),
    displayMedium = displayMedium.copy(fontFamily = font),
    displaySmall = displaySmall.copy(fontFamily = font),
    headlineLarge = headlineLarge.copy(fontFamily = font),
    headlineMedium = headlineMedium.copy(fontFamily = font),
    headlineSmall = headlineSmall.copy(fontFamily = font),
    titleLarge = titleLarge.copy(fontFamily = font),
    titleMedium = titleMedium.copy(fontFamily = font),
    titleSmall = titleSmall.copy(fontFamily = font),
    bodyLarge = bodyLarge.copy(fontFamily = font),
    bodyMedium = bodyMedium.copy(fontFamily = font),
    bodySmall = bodySmall.copy(fontFamily = font),
    labelLarge = labelLarge.copy(fontFamily = font),
    labelMedium = labelMedium.copy(fontFamily = font),
    labelSmall = labelSmall.copy(fontFamily = font),
)
