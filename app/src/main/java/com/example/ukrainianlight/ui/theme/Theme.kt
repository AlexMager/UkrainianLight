package com.example.ukrainianlight.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.example.ukrainianlight.data.model.SkinId

private val LampDarkColorScheme = darkColorScheme(
    primary = IncandescentWarmYellow,
    onPrimary = Color(0xFF1F1600),
    primaryContainer = Color(0xFF3D2E0A),
    onPrimaryContainer = IncandescentCore,
    secondary = IncandescentAmberGlow,
    onSecondary = Color(0xFF211300),
    secondaryContainer = LampBezelBronze,
    onSecondaryContainer = WarmCreamText,
    tertiary = IncandescentCore,
    background = LampBackgroundDeep,
    onBackground = WarmCreamText,
    surface = LampSurfaceDark,
    onSurface = WarmCreamText,
    surfaceVariant = LampSurfaceCard,
    onSurfaceVariant = WarmMutedText,
    outline = Color(0xFF4F4233)
)

private val SeniorLightColorScheme = lightColorScheme(
    primary = Color(0xFF0F5132),
    onPrimary = Color(0xFFFFFDF8),
    primaryContainer = Color(0xFFE6F4EA),
    onPrimaryContainer = Color(0xFF0F5132),
    secondary = Color(0xFF141413),
    onSecondary = Color(0xFFFFFDF8),
    secondaryContainer = Color(0xFFEDE8DC),
    onSecondaryContainer = Color(0xFF141413),
    tertiary = Color(0xFF78350F),
    background = Color(0xFFF7F4EC),
    onBackground = Color(0xFF141413),
    surface = Color(0xFFFFFDF8),
    onSurface = Color(0xFF141413),
    surfaceVariant = Color(0xFFEDE8DC),
    onSurfaceVariant = Color(0xFF3D3C38),
    outline = Color(0xFF141413),
    error = Color(0xFF842029),
    errorContainer = Color(0xFFFCE8E6),
    onErrorContainer = Color(0xFF842029)
)

private val SignalProDarkColorScheme = darkColorScheme(
    primary = Color(0xFF58A6FF),
    onPrimary = Color(0xFF0A1017),
    primaryContainer = Color(0xFF16304E),
    onPrimaryContainer = Color(0xFFD2E6FF),
    secondary = Color(0xFF3FB950),
    onSecondary = Color(0xFF061B0B),
    secondaryContainer = Color(0xFF122D21),
    onSecondaryContainer = Color(0xFF3FB950),
    tertiary = Color(0xFFD29922),
    background = Color(0xFF101214),
    onBackground = Color(0xFFE6EDF3),
    surface = Color(0xFF181C20),
    onSurface = Color(0xFFE6EDF3),
    surfaceVariant = Color(0xFF21262D),
    onSurfaceVariant = Color(0xFF9BA6B2),
    outline = Color(0xFF2C333A),
    error = Color(0xFFF85149),
    errorContainer = Color(0xFF33181A),
    onErrorContainer = Color(0xFFF85149)
)

private val DynamicFallbackDarkColorScheme = darkColorScheme(
    primary = Color(0xFFA8C7FA),
    onPrimary = Color(0xFF062E6F),
    primaryContainer = Color(0xFF1E448F),
    onPrimaryContainer = Color(0xFFD6E3FF),
    secondary = Color(0xFF8CE6B6),
    onSecondary = Color(0xFF003822),
    secondaryContainer = Color(0xFF163729),
    onSecondaryContainer = Color(0xFFA8F2C8),
    tertiary = Color(0xFFF5CA7B),
    background = Color(0xFF111318),
    onBackground = Color(0xFFE2E2E9),
    surface = Color(0xFF111318),
    onSurface = Color(0xFFE2E2E9),
    surfaceContainer = Color(0xFF1D2026),
    surfaceContainerHigh = Color(0xFF282A31),
    surfaceVariant = Color(0xFF282A31),
    onSurfaceVariant = Color(0xFFC4C6D0),
    outline = Color(0xFF44474F)
)

private val DynamicFallbackLightColorScheme = lightColorScheme(
    primary = Color(0xFF2B5EA7),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD6E3FF),
    onPrimaryContainer = Color(0xFF001B3E),
    secondary = Color(0xFF0B5232),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD7F5E4),
    onSecondaryContainer = Color(0xFF002111),
    tertiary = Color(0xFF6B4600),
    background = Color(0xFFF8F9FF),
    onBackground = Color(0xFF191C20),
    surface = Color(0xFFF8F9FF),
    onSurface = Color(0xFF191C20),
    surfaceContainer = Color(0xFFECEEF5),
    surfaceContainerHigh = Color(0xFFE1E3EC),
    surfaceVariant = Color(0xFFE1E3EC),
    onSurfaceVariant = Color(0xFF44474F),
    outline = Color(0xFF74777F)
)

@Composable
fun UkrainianLightTheme(
    skinId: SkinId = SkinId.CLASSIC,
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val baseSpec = SkinRegistry.specFor(skinId = skinId, darkTheme = darkTheme)

    val colorScheme: ColorScheme
    val resolvedSpec: SkinSpec

    when (skinId) {
        SkinId.CLASSIC -> {
            colorScheme = LampDarkColorScheme
            resolvedSpec = baseSpec
        }

        SkinId.SENIOR_60_PLUS -> {
            colorScheme = SeniorLightColorScheme
            resolvedSpec = baseSpec
        }

        SkinId.SIGNAL_PRO -> {
            colorScheme = SignalProDarkColorScheme
            resolvedSpec = baseSpec
        }

        SkinId.DYNAMIC_M3 -> {
            val dynamicScheme = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                if (darkTheme) DynamicFallbackDarkColorScheme else DynamicFallbackLightColorScheme
            }
            colorScheme = dynamicScheme
            resolvedSpec = baseSpec.copy(
                isLightAppearance = !darkTheme,
                appBg = dynamicScheme.background,
                appSurface = dynamicScheme.surfaceContainer,
                appSurfaceElevated = dynamicScheme.surfaceContainerHigh,
                outline = dynamicScheme.outlineVariant,
                accent = dynamicScheme.primary,
                onAccent = dynamicScheme.onPrimary,
                textPrimary = dynamicScheme.onSurface,
                textSecondary = dynamicScheme.onSurfaceVariant,
                statusOnBg = dynamicScheme.primaryContainer,
                statusOnFg = dynamicScheme.onPrimaryContainer,
                statusOffBg = dynamicScheme.errorContainer,
                statusOffFg = dynamicScheme.onErrorContainer,
                staleBg = dynamicScheme.tertiaryContainer,
                staleFg = dynamicScheme.onTertiaryContainer
            )
        }
    }

    CompositionLocalProvider(LocalSkinSpec provides resolvedSpec) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
