package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val SageDarkColorScheme = darkColorScheme(
    primary = SagePrimary,
    onPrimary = SageOnPrimary,
    primaryContainer = SagePrimaryStart,
    onPrimaryContainer = SagePrimaryLight,
    secondary = SageAccent,
    onSecondary = SageOnPrimary,
    secondaryContainer = SageAccentDark,
    onSecondaryContainer = SageTextPrimary,
    tertiary = SageGold,
    onTertiary = SageBackground,
    background = SageBackground,
    onBackground = SageTextPrimary,
    surface = SageSurface,
    onSurface = SageTextPrimary,
    surfaceVariant = SageRaisedSurface,
    onSurfaceVariant = SageTextSecondary,
    outline = SageCardBorder,
    outlineVariant = SageGlassBorderSubtle,
    error = SageError,
    onError = SageOnPrimary
)

private val SageShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@Composable
fun SageTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = SageDarkColorScheme,
        typography = Typography,
        shapes = SageShapes,
        content = content
    )
}
