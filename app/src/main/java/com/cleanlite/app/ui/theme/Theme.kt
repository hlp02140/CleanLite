package com.cleanlite.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.cleanlite.app.model.FileCategory
import com.cleanlite.app.model.RiskLevel

private val LightColors = lightColorScheme(
    primary = Color(0xFF0D9488),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCCFBF1),
    onPrimaryContainer = Color(0xFF115E59),
    secondary = Color(0xFF334155),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE2E8F0),
    onSecondaryContainer = Color(0xFF1E293B),
    background = Color(0xFFF5F7F9),
    onBackground = Color(0xFF0F172A),
    surface = Color.White,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFEEF2F6),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFCBD5E1),
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF991B1B)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF2DD4BF),
    onPrimary = Color(0xFF042F2E),
    primaryContainer = Color(0xFF115E59),
    onPrimaryContainer = Color(0xFFCCFBF1),
    secondary = Color(0xFF94A3B8),
    onSecondary = Color(0xFF0F172A),
    secondaryContainer = Color(0xFF1E293B),
    onSecondaryContainer = Color(0xFFE2E8F0),
    background = Color(0xFF0B1117),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF131B24),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1E293B),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF334155),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2)
)

data class CategoryVisual(
    val icon: ImageVector,
    val color: Color
)

fun categoryVisual(category: FileCategory): CategoryVisual = when (category) {
    FileCategory.IMAGE -> CategoryVisual(Icons.Rounded.Image, Color(0xFF2563EB))
    FileCategory.VIDEO -> CategoryVisual(Icons.Rounded.PlayCircle, Color(0xFFEA580C))
    FileCategory.AUDIO -> CategoryVisual(Icons.Rounded.MusicNote, Color(0xFF9333EA))
    FileCategory.DOCUMENT -> CategoryVisual(Icons.Rounded.Description, Color(0xFF4F46E5))
    FileCategory.ARCHIVE -> CategoryVisual(Icons.Rounded.FolderZip, Color(0xFFD97706))
    FileCategory.APK -> CategoryVisual(Icons.Rounded.Android, Color(0xFF059669))
    FileCategory.OTHER -> CategoryVisual(Icons.Rounded.Widgets, Color(0xFF64748B))
}

data class RiskVisual(
    val fg: Color,
    val bg: Color
)

fun riskVisual(level: RiskLevel): RiskVisual = when (level) {
    RiskLevel.SAFE_CLEAN -> RiskVisual(fg = Color(0xFF047857), bg = Color(0xFFD1FAE5))
    RiskLevel.REVIEW -> RiskVisual(fg = Color(0xFFB45309), bg = Color(0xFFFEF3C7))
    RiskLevel.HIGH_RISK -> RiskVisual(fg = Color(0xFFB91C1C), bg = Color(0xFFFEE2E2))
}

@Composable
fun CleanLiteTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
