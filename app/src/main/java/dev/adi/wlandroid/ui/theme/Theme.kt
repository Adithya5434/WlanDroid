package dev.adi.wlandroid.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import dev.adi.wlandroid.core.model.AppThemeMode

data class NetPalette(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val border: Color,
    val cyan: Color,
    val cyanDim: Color,
    val onAccent: Color,
    val emerald: Color,
    val emeraldDim: Color,
    val amber: Color,
    val amberDim: Color,
    val rose: Color,
    val roseDim: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color
)

private val LightPalette = NetPalette(
    isDark = false,
    background = Color(0xFFF1F5F9),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFE2E8F0),
    border = Color(0xFFCBD5E1),
    cyan = Color(0xFF0891B2),
    cyanDim = Color(0xFFCFFAFE),
    onAccent = Color(0xFFFFFFFF),
    emerald = Color(0xFF059669),
    emeraldDim = Color(0xFFD1FAE5),
    amber = Color(0xFFB45309),
    amberDim = Color(0xFFFEF3C7),
    rose = Color(0xFFE11D48),
    roseDim = Color(0xFFFFE4E6),
    textPrimary = Color(0xFF0F172A),
    textSecondary = Color(0xFF475569),
    textMuted = Color(0xFF64748B)
)

private val WarmPaperPalette = NetPalette(
    isDark = false,
    background = Color(0xFFFAF6F0),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFF2EAE0),
    border = Color(0xFFE2D6C8),
    cyan = Color(0xFFC2410C),
    cyanDim = Color(0xFFFFEDD5),
    onAccent = Color(0xFFFFFFFF),
    emerald = Color(0xFF0F766E),
    emeraldDim = Color(0xFFCCFBF1),
    amber = Color(0xFFB45309),
    amberDim = Color(0xFFFEF3C7),
    rose = Color(0xFFBE123C),
    roseDim = Color(0xFFFFE4E6),
    textPrimary = Color(0xFF1C1917),
    textSecondary = Color(0xFF57534E),
    textMuted = Color(0xFF78716C)
)

private val MintLightPalette = NetPalette(
    isDark = false,
    background = Color(0xFFEEF7F5),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFDDF0EC),
    border = Color(0xFFC1E0DA),
    cyan = Color(0xFF0D9488),
    cyanDim = Color(0xFFCCFBF1),
    onAccent = Color(0xFFFFFFFF),
    emerald = Color(0xFF047857),
    emeraldDim = Color(0xFFD1FAE5),
    amber = Color(0xFFB45309),
    amberDim = Color(0xFFFEF3C7),
    rose = Color(0xFFE11D48),
    roseDim = Color(0xFFFFE4E6),
    textPrimary = Color(0xFF0F2928),
    textSecondary = Color(0xFF3F615E),
    textMuted = Color(0xFF5E807D)
)

private val CyberDarkPalette = NetPalette(
    isDark = true,
    background = Color(0xFF0B1017),
    surface = Color(0xFF131B26),
    surfaceElevated = Color(0xFF1A2433),
    border = Color(0xFF243244),
    cyan = Color(0xFF22D3EE),
    cyanDim = Color(0xFF0E4958),
    onAccent = Color(0xFF04151D),
    emerald = Color(0xFF10B981),
    emeraldDim = Color(0xFF0A3E2D),
    amber = Color(0xFFF59E0B),
    amberDim = Color(0xFF3A2A0E),
    rose = Color(0xFFF43F5E),
    roseDim = Color(0xFF3D131D),
    textPrimary = Color(0xFFF1F5F9),
    textSecondary = Color(0xFF94A3B8),
    textMuted = Color(0xFF64748B)
)

private val AmoledBlackPalette = NetPalette(
    isDark = true,
    background = Color(0xFF000000),
    surface = Color(0xFF0A0E14),
    surfaceElevated = Color(0xFF121821),
    border = Color(0xFF1F2A38),
    cyan = Color(0xFF22D3EE),
    cyanDim = Color(0xFF0A3B47),
    onAccent = Color(0xFF04151D),
    emerald = Color(0xFF10B981),
    emeraldDim = Color(0xFF083325),
    amber = Color(0xFFF59E0B),
    amberDim = Color(0xFF36250B),
    rose = Color(0xFFF43F5E),
    roseDim = Color(0xFF38101A),
    textPrimary = Color(0xFFF8FAFC),
    textSecondary = Color(0xFF94A3B8),
    textMuted = Color(0xFF64748B)
)

private val MidnightIndigoPalette = NetPalette(
    isDark = true,
    background = Color(0xFF0D1021),
    surface = Color(0xFF151A33),
    surfaceElevated = Color(0xFF1E2547),
    border = Color(0xFF2E3866),
    cyan = Color(0xFF818CF8),
    cyanDim = Color(0xFF282D63),
    onAccent = Color(0xFF090C1C),
    emerald = Color(0xFF34D399),
    emeraldDim = Color(0xFF0D4032),
    amber = Color(0xFFFBBF24),
    amberDim = Color(0xFF3D2E0C),
    rose = Color(0xFFFB7185),
    roseDim = Color(0xFF3E1424),
    textPrimary = Color(0xFFEEF2FF),
    textSecondary = Color(0xFFA5B4FC),
    textMuted = Color(0xFF6366F1)
)

private val NordSlatePalette = NetPalette(
    isDark = true,
    background = Color(0xFF2E3440),
    surface = Color(0xFF3B4252),
    surfaceElevated = Color(0xFF434C5E),
    border = Color(0xFF4C566A),
    cyan = Color(0xFF88C0D0),
    cyanDim = Color(0xFF2C4856),
    onAccent = Color(0xFF1B232B),
    emerald = Color(0xFFA3BE8C),
    emeraldDim = Color(0xFF2D3B2A),
    amber = Color(0xFFEBCB8B),
    amberDim = Color(0xFF443B27),
    rose = Color(0xFFBF616A),
    roseDim = Color(0xFF42252A),
    textPrimary = Color(0xFFECEFF4),
    textSecondary = Color(0xFFD8DEE9),
    textMuted = Color(0xFF9AA7BC)
)

private val ForestEmeraldPalette = NetPalette(
    isDark = true,
    background = Color(0xFF071410),
    surface = Color(0xFF0E211A),
    surfaceElevated = Color(0xFF163026),
    border = Color(0xFF224638),
    cyan = Color(0xFF34D399),
    cyanDim = Color(0xFF0D4432),
    onAccent = Color(0xFF041C14),
    emerald = Color(0xFF2DD4BF),
    emeraldDim = Color(0xFF0C3F3C),
    amber = Color(0xFFFBBF24),
    amberDim = Color(0xFF3B2D0B),
    rose = Color(0xFFFB7185),
    roseDim = Color(0xFF3D131D),
    textPrimary = Color(0xFFECFDF5),
    textSecondary = Color(0xFFA7F3D0),
    textMuted = Color(0xFF6EE7B7)
)

private val CrimsonObsidianPalette = NetPalette(
    isDark = true,
    background = Color(0xFF110A0E),
    surface = Color(0xFF1C1217),
    surfaceElevated = Color(0xFF281921),
    border = Color(0xFF3D2632),
    cyan = Color(0xFFFB7185),
    cyanDim = Color(0xFF521828),
    onAccent = Color(0xFF24060E),
    emerald = Color(0xFF34D399),
    emeraldDim = Color(0xFF0D3D2C),
    amber = Color(0xFFFBBF24),
    amberDim = Color(0xFF3D2B0B),
    rose = Color(0xFFF43F5E),
    roseDim = Color(0xFF45101F),
    textPrimary = Color(0xFFFDF2F4),
    textSecondary = Color(0xFFE2BAC3),
    textMuted = Color(0xFF9D727D)
)

fun paletteForTheme(mode: AppThemeMode): NetPalette = when (mode) {
    AppThemeMode.LIGHT -> LightPalette
    AppThemeMode.WARM_PAPER -> WarmPaperPalette
    AppThemeMode.MINT_BREEZE -> MintLightPalette
    AppThemeMode.CYBER_DARK -> CyberDarkPalette
    AppThemeMode.AMOLED_BLACK -> AmoledBlackPalette
    AppThemeMode.MIDNIGHT_INDIGO -> MidnightIndigoPalette
    AppThemeMode.NORD_SLATE -> NordSlatePalette
    AppThemeMode.FOREST_EMERALD -> ForestEmeraldPalette
    AppThemeMode.CRIMSON_OBSIDIAN -> CrimsonObsidianPalette
}

object NetColors {
    var palette by mutableStateOf(LightPalette)
    var compactDensity by mutableStateOf(false)
    var showCopyToast by mutableStateOf(true)

    val Background: Color get() = palette.background
    val Surface: Color get() = palette.surface
    val SurfaceElevated: Color get() = palette.surfaceElevated
    val Border: Color get() = palette.border
    val Cyan: Color get() = palette.cyan
    val CyanDim: Color get() = palette.cyanDim
    val OnAccent: Color get() = palette.onAccent
    val Emerald: Color get() = palette.emerald
    val EmeraldDim: Color get() = palette.emeraldDim
    val Amber: Color get() = palette.amber
    val AmberDim: Color get() = palette.amberDim
    val Rose: Color get() = palette.rose
    val RoseDim: Color get() = palette.roseDim
    val TextPrimary: Color get() = palette.textPrimary
    val TextSecondary: Color get() = palette.textSecondary
    val TextMuted: Color get() = palette.textMuted
}

@Composable
fun WlanDroidTheme(
    themeMode: AppThemeMode = AppThemeMode.LIGHT,
    compactDensity: Boolean = false,
    showCopyToast: Boolean = true,
    content: @Composable () -> Unit
) {
    val activePalette = paletteForTheme(themeMode)
    NetColors.palette = activePalette
    NetColors.compactDensity = compactDensity
    NetColors.showCopyToast = showCopyToast

    val colorScheme = if (activePalette.isDark) {
        darkColorScheme(
            primary = activePalette.cyan,
            onPrimary = activePalette.onAccent,
            primaryContainer = activePalette.cyanDim,
            onPrimaryContainer = activePalette.cyan,
            secondary = activePalette.emerald,
            onSecondary = Color(0xFF042218),
            secondaryContainer = activePalette.cyanDim,
            onSecondaryContainer = activePalette.cyan,
            tertiary = activePalette.emerald,
            tertiaryContainer = activePalette.emeraldDim,
            onTertiaryContainer = activePalette.emerald,
            background = activePalette.background,
            onBackground = activePalette.textPrimary,
            surface = activePalette.surface,
            onSurface = activePalette.textPrimary,
            surfaceVariant = activePalette.surfaceElevated,
            onSurfaceVariant = activePalette.textSecondary,
            outline = activePalette.border,
            error = activePalette.rose
        )
    } else {
        lightColorScheme(
            primary = activePalette.cyan,
            onPrimary = activePalette.onAccent,
            primaryContainer = activePalette.cyanDim,
            onPrimaryContainer = activePalette.cyan,
            secondary = activePalette.emerald,
            onSecondary = Color.White,
            secondaryContainer = activePalette.cyanDim,
            onSecondaryContainer = activePalette.cyan,
            tertiary = activePalette.emerald,
            tertiaryContainer = activePalette.emeraldDim,
            onTertiaryContainer = activePalette.emerald,
            background = activePalette.background,
            onBackground = activePalette.textPrimary,
            surface = activePalette.surface,
            onSurface = activePalette.textPrimary,
            surfaceVariant = activePalette.surfaceElevated,
            onSurfaceVariant = activePalette.textSecondary,
            outline = activePalette.border,
            error = activePalette.rose
        )
    }

    val typography = Typography(
        headlineMedium = TextStyle(
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.3).sp,
            color = activePalette.textPrimary
        ),
        titleMedium = TextStyle(
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = activePalette.textPrimary
        ),
        bodyMedium = TextStyle(
            fontSize = 14.sp,
            color = activePalette.textPrimary
        ),
        bodySmall = TextStyle(
            fontSize = 12.sp,
            color = activePalette.textSecondary
        ),
        labelSmall = TextStyle(
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace
        )
    )

    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography,
        content = content
    )
}
