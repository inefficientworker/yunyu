package cn.edu.szpu.istudy.pan.android

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private val LightColors = lightColorScheme(
    primary = Color(0xFF2856B6),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE5FF),
    onPrimaryContainer = Color(0xFF123675),
    secondary = Color(0xFF526078),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCE4F6),
    onSecondaryContainer = Color(0xFF26344A),
    tertiary = Color(0xFF326B5A),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFB5EFDA),
    onTertiaryContainer = Color(0xFF0C3B2D),
    background = Color(0xFFF8F9FF),
    onBackground = Color(0xFF191C24),
    surface = Color(0xFFF8F9FF),
    onSurface = Color(0xFF191C24),
    surfaceVariant = Color(0xFFE1E5F0),
    onSurfaceVariant = Color(0xFF434754),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF0F3FC),
    surfaceContainer = Color(0xFFEAEEF8),
    surfaceContainerHigh = Color(0xFFE4E8F2),
    surfaceContainerHighest = Color(0xFFDEE2EC),
    outline = Color(0xFF747986),
    outlineVariant = Color(0xFFC4C8D5),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFB0C6FF),
    onPrimary = Color(0xFF002B72),
    primaryContainer = Color(0xFF23448A),
    onPrimaryContainer = Color(0xFFDCE5FF),
    secondary = Color(0xFFBFC9DF),
    onSecondary = Color(0xFF293348),
    secondaryContainer = Color(0xFF3F4A60),
    onSecondaryContainer = Color(0xFFDCE4F6),
    tertiary = Color(0xFF9BD3BF),
    onTertiary = Color(0xFF00382A),
    tertiaryContainer = Color(0xFF17513F),
    onTertiaryContainer = Color(0xFFB5EFDA),
    background = Color(0xFF11141B),
    onBackground = Color(0xFFE2E5EF),
    surface = Color(0xFF11141B),
    onSurface = Color(0xFFE2E5EF),
    surfaceVariant = Color(0xFF434754),
    onSurfaceVariant = Color(0xFFC4C8D5),
    surfaceContainerLowest = Color(0xFF0C0F16),
    surfaceContainerLow = Color(0xFF191C24),
    surfaceContainer = Color(0xFF1D2029),
    surfaceContainerHigh = Color(0xFF282B34),
    surfaceContainerHighest = Color(0xFF33363F),
    outline = Color(0xFF8E93A0),
    outlineVariant = Color(0xFF434754),
)

/** One theme for screens, sheets and previews, including Expressive component motion. */
@Composable
fun PanTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val typography = Typography()
    MaterialExpressiveTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        motionScheme = MotionScheme.expressive(),
        shapes = Shapes(
            extraSmall = RoundedCornerShape(8.dp),
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(20.dp),
            large = RoundedCornerShape(28.dp),
            extraLarge = RoundedCornerShape(36.dp),
        ),
        typography = Typography(
            displaySmall = typography.displaySmall.copy(fontWeight = FontWeight.Bold),
            headlineLarge = typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
            headlineMedium = typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
            titleLarge = typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
            titleMedium = typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            labelLarge = typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        ),
        content = content,
    )
}
