package dev.ipv6info.netinfo.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp

private val Seed = Color(0xFF1B6EF3)

private val LightColors = lightColorScheme(
    primary = Seed,
    secondary = Color(0xFF3F5F90),
    tertiary = Color(0xFF00696E),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF9FC5FF),
    secondary = Color(0xFFA8C8FF),
    tertiary = Color(0xFF4FD8DF),
)

/** Semantic colours for the address badges; kept out of the M3 scheme so they stay stable. */
data class StatusColors(
    val good: Color,
    val warn: Color,
    val bad: Color,
    val neutral: Color,
    val accent: Color,
)

val LocalStatusColors = androidx.compose.runtime.staticCompositionLocalOf {
    StatusColors(
        good = Color(0xFF2E7D32),
        warn = Color(0xFFB26A00),
        bad = Color(0xFFB3261E),
        neutral = Color(0xFF5F6368),
        accent = Color(0xFF1B6EF3),
    )
}

private val LightStatus = StatusColors(
    good = Color(0xFF1B5E20),
    warn = Color(0xFF8A5000),
    bad = Color(0xFF9B1C13),
    neutral = Color(0xFF5F6368),
    accent = Color(0xFF0B57D0),
)

private val DarkStatus = StatusColors(
    good = Color(0xFF7BD98A),
    warn = Color(0xFFFFC46B),
    bad = Color(0xFFFF897D),
    neutral = Color(0xFFB4B8BE),
    accent = Color(0xFF9FC5FF),
)

private val AppTypography = Typography()

val MonoStyle: TextStyle
    @Composable get() = MaterialTheme.typography.bodyMedium.copy(
        fontFamily = FontFamily.Monospace,
        fontSize = 14.sp,
    )

@Composable
fun Ipv6InfoTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> DarkColors
        else -> LightColors
    }
    androidx.compose.runtime.CompositionLocalProvider(
        LocalStatusColors provides if (darkTheme) DarkStatus else LightStatus,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            content = content,
        )
    }
}
