package it.emicrania.diario.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Background = Color(0xFF121518)
val Surface = Color(0xFF1C2127)
val SurfaceHigh = Color(0xFF242B33)
val Border = Color(0xFF2E3741)
val Sage = Color(0xFF8AB0A8)
val Lavender = Color(0xFF9D96B8)
val TextPrimary = Color(0xFFE2E4E6)
val TextSecondary = Color(0xFF9CA3AF)
val Mild = Color(0xFF7FA69E)
val Moderate = Color(0xFFD4B475)
val Strong = Color(0xFFC98A70)
val VeryStrong = Color(0xFFB06A78)

private val colors = darkColorScheme(
    primary = Sage,
    onPrimary = Background,
    secondary = Lavender,
    onSecondary = Background,
    background = Background,
    onBackground = TextPrimary,
    surface = Surface,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceHigh,
    onSurfaceVariant = TextSecondary,
    outline = TextSecondary,
    outlineVariant = Border,
    error = Strong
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
