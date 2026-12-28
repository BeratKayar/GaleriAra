package com.ktu.galeriara.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// HyperOS / yerel OLED Galeri renk paleti — saf siyah arka plan, nötr koyu gri kartlar
val GalleryBlack = Color(0xFF000000)
val GalleryCard = Color(0xFF1C1C1E)
val GalleryCardElevated = Color(0xFF262628)
val GalleryPill = Color(0xFF242426)
val GalleryHairline = Color(0xFF2C2C2E)
val GalleryTextPrimary = Color(0xFFFFFFFF)
val GalleryTextSecondary = Color(0xFF8E8E93)
val GalleryAccentBlue = Color(0xFF0A84FF)
val GalleryStatusRed = Color(0xFFFF453A)
val GalleryStatusGreen = Color(0xFF30D158)

private val NativeGalleryDarkColors = darkColorScheme(
    primary = GalleryTextPrimary,
    onPrimary = GalleryBlack,
    primaryContainer = GalleryCardElevated,
    onPrimaryContainer = GalleryTextPrimary,
    secondary = GalleryAccentBlue,
    onSecondary = GalleryTextPrimary,
    secondaryContainer = GalleryCardElevated,
    onSecondaryContainer = GalleryTextPrimary,
    background = GalleryBlack,
    onBackground = GalleryTextPrimary,
    surface = GalleryBlack,
    onSurface = GalleryTextPrimary,
    surfaceVariant = GalleryCard,
    onSurfaceVariant = GalleryTextSecondary,
    surfaceContainerLowest = GalleryBlack,
    surfaceContainerLow = Color(0xFF121214),
    surfaceContainer = GalleryCard,
    surfaceContainerHigh = GalleryCardElevated,
    surfaceContainerHighest = Color(0xFF323236),
    outline = GalleryHairline,
    outlineVariant = Color(0xFF1F1F22),
    error = GalleryStatusRed,
    onError = GalleryTextPrimary,
    errorContainer = Color(0xFF3A1616),
    onErrorContainer = Color(0xFFFFB4AB)
)

@Composable
fun GaleriAraTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = NativeGalleryDarkColors,
        content = content
    )
}
