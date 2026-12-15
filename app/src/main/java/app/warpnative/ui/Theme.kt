package app.warpnative.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Bg = Color(0xFF0A0A0F)
val Surface1 = Color(0xFF14141C)
val Surface2 = Color(0xFF1D1D28)
val Gold = Color(0xFFD4AF37)
val GoldLight = Color(0xFFF5D76E)
val GoldDark = Color(0xFF9C7A1E)
val Muted = Color(0xFF8E8EA0)
val Green = Color(0xFF3DDC84)
val Red = Color(0xFFFF5C6C)
val Cyan = Color(0xFF4DD0E1)

private val Scheme = darkColorScheme(
    primary = Gold, onPrimary = Color.Black,
    secondary = Cyan, background = Bg, onBackground = Color(0xFFECECF4),
    surface = Surface1, onSurface = Color(0xFFECECF4),
    surfaceVariant = Surface2, onSurfaceVariant = Muted,
    outline = Color(0xFF34344A), error = Red
)

@Composable
fun WarpTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = Scheme, content = content)
