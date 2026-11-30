package it.emicrania.diario.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Background = Color(0xFFF8F1FA)
val Surface = Color(0xFFFFFDFE)
val SurfaceHigh = Color(0xFFEAD8F7)
val Border = Color(0xFFC6A0E8)
val Violet = Color(0xFF4B267B)
val Lavender = Color(0xFF9465C9)
val Lilac = Color(0xFFC6A0E8)
val Coral = Color(0xFFF58C9F)
val TextPrimary = Violet
val TextSecondary = Violet.copy(alpha = 0.72f)
val Mild = Lavender
val Moderate = Lilac
val Strong = Coral

private val colors = lightColorScheme(
    primary = Lavender,
    onPrimary = Violet,
    secondary = Violet,
    onSecondary = Surface,
    tertiary = Coral,
    onTertiary = Violet,
    background = Background,
    onBackground = TextPrimary,
    surface = Surface,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceHigh,
    onSurfaceVariant = TextSecondary,
    outline = Lavender,
    outlineVariant = Border,
    error = Coral,
    onError = Violet
)

private val type = Typography(
    headlineSmall = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
)

@Composable
fun DiaryTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = type, content = content)
}
