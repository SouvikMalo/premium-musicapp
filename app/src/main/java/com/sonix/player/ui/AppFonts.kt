package com.sonix.player.ui

import android.content.Context
import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight

/**
 * The app's English font.
 *
 * Put your font files (.ttf or .otf) in  app/src/main/assets/fonts/  and they are picked up
 * automatically. The weight is read from the file name: "Regular", "Medium", "SemiBold",
 * "Bold" and so on. Italic files are ignored. With no files there, the phone's normal font
 * is used, so the app always works.
 *
 * Bengali, Hindi and other scripts the font doesn't have are drawn with the phone's own font.
 */
object AppFonts {

    fun family(context: Context): FontFamily = try {
        val assets = context.assets
        val files = assets.list("fonts").orEmpty()
            .filter { it.endsWith(".ttf", ignoreCase = true) || it.endsWith(".otf", ignoreCase = true) }
            .filter { !it.contains("italic", ignoreCase = true) }
        if (files.isEmpty()) {
            FontFamily.Default
        } else {
            FontFamily(
                files.map { file ->
                    Font(
                        assetManager = assets,
                        path = "fonts/$file",
                        weight = weightOf(file),
                        style = FontStyle.Normal
                    )
                }
            )
        }
    } catch (e: Exception) {
        FontFamily.Default
    }

    private fun weightOf(fileName: String): FontWeight {
        val n = fileName.lowercase().replace("-", "").replace("_", "").replace(" ", "")
        return when {
            "thin" in n -> FontWeight.Thin
            "extralight" in n || "ultralight" in n -> FontWeight.ExtraLight
            "light" in n -> FontWeight.Light
            "semibold" in n || "demibold" in n -> FontWeight.SemiBold
            "extrabold" in n || "ultrabold" in n -> FontWeight.ExtraBold
            "black" in n || "heavy" in n -> FontWeight.Black
            "bold" in n -> FontWeight.Bold
            "medium" in n -> FontWeight.Medium
            else -> FontWeight.Normal
        }
    }

    /** Material's text styles, all switched to [family]. */
    fun typography(family: FontFamily): Typography {
        val base = Typography()
        return Typography(
            displayLarge = base.displayLarge.copy(fontFamily = family),
            displayMedium = base.displayMedium.copy(fontFamily = family),
            displaySmall = base.displaySmall.copy(fontFamily = family),
            headlineLarge = base.headlineLarge.copy(fontFamily = family),
            headlineMedium = base.headlineMedium.copy(fontFamily = family),
            headlineSmall = base.headlineSmall.copy(fontFamily = family),
            titleLarge = base.titleLarge.copy(fontFamily = family),
            titleMedium = base.titleMedium.copy(fontFamily = family),
            titleSmall = base.titleSmall.copy(fontFamily = family),
            bodyLarge = base.bodyLarge.copy(fontFamily = family),
            bodyMedium = base.bodyMedium.copy(fontFamily = family),
            bodySmall = base.bodySmall.copy(fontFamily = family),
            labelLarge = base.labelLarge.copy(fontFamily = family),
            labelMedium = base.labelMedium.copy(fontFamily = family),
            labelSmall = base.labelSmall.copy(fontFamily = family)
        )
    }
}
