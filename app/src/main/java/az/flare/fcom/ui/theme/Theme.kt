package az.flare.fcom.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Orange = Color(0xFFFF6A00)
val OrangeLight = Color(0xFFFF9248)
val Ink = Color(0xFF0A0A0A)
val Ember = Color(0xFF3A1A06)

@Composable
fun FComTheme(dark: Boolean = true, content: @Composable () -> Unit) {
    val scheme = if (dark) {
        darkColorScheme(
            primary = Orange,
            onPrimary = Color.White,
            background = Ink,
            onBackground = Color.White,
            surface = Color(0xFF161616),
            onSurface = Color.White
        )
    } else {
        lightColorScheme(
            primary = Orange,
            onPrimary = Color.White,
            background = Color.White,
            onBackground = Color(0xFF111111),
            surface = Color(0xFFF4F4F4),
            onSurface = Color(0xFF111111)
        )
    }
    MaterialTheme(colorScheme = scheme, content = content)
}