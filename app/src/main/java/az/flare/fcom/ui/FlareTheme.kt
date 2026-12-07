package az.flare.fcom.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

internal val Orange = Color(0xFFFF8A00)
internal val DeepOrange = Color(0xFFFF3D00)
internal val AccentBrush = Brush.linearGradient(listOf(Orange, DeepOrange))

private val DarkScheme = darkColorScheme(
    primary = Orange,
    onPrimary = Color.Black,
    secondary = DeepOrange,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF4A2A00),
    onSecondaryContainer = Color(0xFFFFDDBB),
    background = Color(0xFF0E0E0E),
    onBackground = Color(0xFFEDEDED),
    surface = Color(0xFF0E0E0E),
    onSurface = Color(0xFFEDEDED),
    surfaceVariant = Color(0xFF262626),
    onSurfaceVariant = Color(0xFFB5B5B5),
    surfaceContainer = Color(0xFF181818),
    surfaceContainerHigh = Color(0xFF202020),
    outline = Color(0xFF5A5A5A)
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFFE56F00),
    onPrimary = Color.White,
    secondary = DeepOrange,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFDDBB),
    onSecondaryContainer = Color(0xFF3A1A00),
    background = Color(0xFFFFFBF7),
    onBackground = Color(0xFF1B1B1B),
    surface = Color(0xFFFFFBF7),
    onSurface = Color(0xFF1B1B1B),
    surfaceVariant = Color(0xFFF1E6DC),
    onSurfaceVariant = Color(0xFF5A5148),
    surfaceContainer = Color(0xFFF7EFE7),
    surfaceContainerHigh = Color(0xFFF1E6DC),
    outline = Color(0xFFB8A99A)
)

@Composable
fun FlareTheme(content: @Composable () -> Unit) {
    val dark = when (AppSettings.themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    MaterialTheme(colorScheme = if (dark) DarkScheme else LightScheme, content = content)
}
