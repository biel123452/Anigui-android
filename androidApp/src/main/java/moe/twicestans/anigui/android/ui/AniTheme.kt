package moe.twicestans.anigui.android.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

private val lightScheme = lightColorScheme(
    primary = Color(0xFF5B45D6),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE6DFFF),
    onPrimaryContainer = Color(0xFF241365),
    secondary = Color(0xFF41665D),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD9EAE2),
    onSecondaryContainer = Color(0xFF173E33),
    tertiary = Color(0xFFA03D27),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE0D5),
    onTertiaryContainer = Color(0xFF40160F),
    background = Color(0xFFF9F4F1),
    onBackground = Color(0xFF24202B),
    surface = Color(0xFFFFFBFF),
    onSurface = Color(0xFF24202B),
    surfaceVariant = Color(0xFFEEE6E3),
    onSurfaceVariant = Color(0xFF554D59),
    outline = Color(0xFF776D7A),
    outlineVariant = Color(0xFFE2D9D8),
    surfaceContainerLow = Color(0xFFFFF9F4),
    surfaceContainer = Color(0xFFF2EAF0),
    surfaceContainerHigh = Color(0xFFEBE1E9),
    error = Color(0xFFB3261E)
)

private val darkScheme = darkColorScheme(
    primary = Color(0xFFC5B7FF),
    onPrimary = Color(0xFF2C1A70),
    primaryContainer = Color(0xFF44318B),
    onPrimaryContainer = Color(0xFFE8DEFF),
    secondary = Color(0xFFA1D6BF),
    onSecondary = Color(0xFF14382D),
    secondaryContainer = Color(0xFF28493F),
    onSecondaryContainer = Color(0xFFC3EBDD),
    tertiary = Color(0xFFFFB49D),
    onTertiary = Color(0xFF552317),
    tertiaryContainer = Color(0xFF673429),
    onTertiaryContainer = Color(0xFFFFE0D5),
    background = Color(0xFF15121C),
    onBackground = Color(0xFFF7EFFF),
    surface = Color(0xFF1E1924),
    onSurface = Color(0xFFF7EFFF),
    surfaceVariant = Color(0xFF302835),
    onSurfaceVariant = Color(0xFFCFC3D2),
    outline = Color(0xFF9B899F),
    outlineVariant = Color(0xFF423646),
    surfaceContainerLow = Color(0xFF211A26),
    surfaceContainer = Color(0xFF292333),
    surfaceContainerHigh = Color(0xFF382F40),
    error = Color(0xFFFFB4AB)
)


internal val accents = mapOf(
    "coral" to ("Coral" to Color(0xFFE47B61)),
    "indigo" to ("Índigo" to Color(0xFF6366F1)),
    "cyan" to ("Ciano" to Color(0xFF06B6D4)),
    "emerald" to ("Esmeralda" to Color(0xFF10B981)),
    "crimson" to ("Carmesim" to Color(0xFFF43F5E)),
    "amber" to ("Âmbar" to Color(0xFFF59E0B))
)

internal val LocalAniDark = staticCompositionLocalOf { false }

internal fun aniIsDark(mode: String, systemDark: Boolean): Boolean = when (mode) {
    "dark", "amoled" -> true
    "light" -> false
    else -> systemDark
}

internal fun aniColorScheme(mode: String, accent: String, systemDark: Boolean): ColorScheme {
    val dark = aniIsDark(mode, systemDark)
    val swatch = (accents[accent] ?: accents.getValue("coral")).second
    val base = if (dark) darkScheme else lightScheme
    val tinted = if (dark) base.copy(
        primary = lerp(swatch, Color.White, .52f),
        onPrimary = lerp(swatch, Color.Black, .82f),
        primaryContainer = lerp(swatch, Color.Black, .62f),
        onPrimaryContainer = lerp(swatch, Color.White, .78f)
    ) else base.copy(
        primary = lerp(swatch, Color.Black, .40f),
        onPrimary = Color.White,
        primaryContainer = lerp(swatch, Color.White, .78f),
        onPrimaryContainer = lerp(swatch, Color.Black, .83f)
    )
    return if (mode == "amoled") tinted.copy(
        background = Color.Black, surface = Color.Black, surfaceDim = Color.Black,
        surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF08080A),
        surfaceContainer = Color(0xFF101014), surfaceContainerHigh = Color(0xFF17171B),
        surfaceContainerHighest = Color(0xFF202025), surfaceVariant = Color(0xFF17171B)
    ) else tinted
}

@Composable
internal fun AniTheme(mode: String, accent: String, content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val scheme = aniColorScheme(mode, accent, systemDark)
    CompositionLocalProvider(LocalAniDark provides aniIsDark(mode, systemDark)) {
        MaterialTheme(
            colorScheme = scheme,
            typography = Typography().let { base -> base.copy(
                headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.Black, letterSpacing = (-.7).sp),
                headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-.5).sp),
                headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Bold),
                titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-.3).sp),
                titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                labelLarge = base.labelLarge.copy(fontWeight = FontWeight.Bold)
            ) },
            shapes = Shapes(
                extraSmall = RoundedCornerShape(10.dp), small = RoundedCornerShape(16.dp),
                medium = RoundedCornerShape(22.dp), large = RoundedCornerShape(28.dp),
                extraLarge = RoundedCornerShape(36.dp)
            ),
            content = content
        )
    }
}
