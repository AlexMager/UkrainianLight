package com.example.ukrainianlight.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ukrainianlight.data.model.DensityMode
import com.example.ukrainianlight.data.model.SkinId

/**
 * Единая таблица визуальных и эргономических токенов скина (`Skins.md`).
 */
@Immutable
data class SkinSpec(
    val skinId: SkinId,
    val density: DensityMode,
    val minTouchTarget: Dp,
    val appCardRadius: Dp,
    val widgetRadius: Dp,
    val chipRadius: Dp,
    val supportsDynamicColor: Boolean,
    val widgetOpaqueDefault: Boolean,
    val isLightAppearance: Boolean,
    val appBg: Color,
    val appSurface: Color,
    val appSurfaceElevated: Color,
    val outline: Color,
    val accent: Color,
    val onAccent: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val statusOnBg: Color,
    val statusOnFg: Color,
    val statusOffBg: Color,
    val statusOffFg: Color,
    val staleBg: Color,
    val staleFg: Color,
    val widgetBgArgb: Int,
    val widgetOutlineArgb: Int
)

/**
 * Реестр всех 4 скинов приложения и виджета.
 */
object SkinRegistry {

    val ClassicSpec = SkinSpec(
        skinId = SkinId.CLASSIC,
        density = DensityMode.STANDARD,
        minTouchTarget = 48.dp,
        appCardRadius = 18.dp,
        widgetRadius = 22.dp,
        chipRadius = 12.dp,
        supportsDynamicColor = false,
        widgetOpaqueDefault = false,
        isLightAppearance = false,
        appBg = LampBackgroundDeep,
        appSurface = LampSurfaceCard,
        appSurfaceElevated = LampBezelBronze,
        outline = Color(0xFF4F4233),
        accent = IncandescentWarmYellow,
        onAccent = Color(0xFF1F1600),
        textPrimary = WarmCreamText,
        textSecondary = WarmMutedText,
        statusOnBg = Color(0xFF281F0C),
        statusOnFg = IncandescentCore,
        statusOffBg = LampSurfaceCard,
        statusOffFg = WarmCreamText,
        staleBg = Color(0xFF36270B),
        staleFg = IncandescentWarmYellow,
        widgetBgArgb = 0xE614110E.toInt(),
        widgetOutlineArgb = 0x55FFCA3A
    )

    val SeniorSpec = SkinSpec(
        skinId = SkinId.SENIOR_60_PLUS,
        density = DensityMode.SENIOR,
        minTouchTarget = 52.dp,
        appCardRadius = 16.dp,
        widgetRadius = 20.dp,
        chipRadius = 12.dp,
        supportsDynamicColor = false,
        widgetOpaqueDefault = true,
        isLightAppearance = true,
        appBg = Color(0xFFF7F4EC),
        appSurface = Color(0xFFFFFDF8),
        appSurfaceElevated = Color(0xFFEDE8DC),
        outline = Color(0xFF141413),
        accent = Color(0xFF0F5132),
        onAccent = Color(0xFFFFFDF8),
        textPrimary = Color(0xFF141413),
        textSecondary = Color(0xFF3D3C38),
        statusOnBg = Color(0xFFE6F4EA),
        statusOnFg = Color(0xFF0F5132),
        statusOffBg = Color(0xFFFCE8E6),
        statusOffFg = Color(0xFF842029),
        staleBg = Color(0xFFFEF3C7),
        staleFg = Color(0xFF78350F),
        widgetBgArgb = 0xFFFFFDF8.toInt(),
        widgetOutlineArgb = 0xFF141413.toInt()
    )

    val SignalProSpec = SkinSpec(
        skinId = SkinId.SIGNAL_PRO,
        density = DensityMode.DENSE,
        minTouchTarget = 48.dp,
        appCardRadius = 10.dp,
        widgetRadius = 16.dp,
        chipRadius = 8.dp,
        supportsDynamicColor = false,
        widgetOpaqueDefault = true,
        isLightAppearance = false,
        appBg = Color(0xFF101214),
        appSurface = Color(0xFF181C20),
        appSurfaceElevated = Color(0xFF21262D),
        outline = Color(0xFF2C333A),
        accent = Color(0xFF58A6FF),
        onAccent = Color(0xFF0A1017),
        textPrimary = Color(0xFFE6EDF3),
        textSecondary = Color(0xFF9BA6B2),
        statusOnBg = Color(0xFF122D21),
        statusOnFg = Color(0xFF3FB950),
        statusOffBg = Color(0xFF33181A),
        statusOffFg = Color(0xFFF85149),
        staleBg = Color(0xFF2F2612),
        staleFg = Color(0xFFD29922),
        widgetBgArgb = 0xFF181C20.toInt(),
        widgetOutlineArgb = 0xFF2C333A.toInt()
    )

    val DynamicM3FallbackDarkSpec = SkinSpec(
        skinId = SkinId.DYNAMIC_M3,
        density = DensityMode.ADAPTIVE,
        minTouchTarget = 48.dp,
        appCardRadius = 24.dp,
        widgetRadius = 24.dp,
        chipRadius = 999.dp,
        supportsDynamicColor = true,
        widgetOpaqueDefault = true,
        isLightAppearance = false,
        appBg = Color(0xFF111318),
        appSurface = Color(0xFF1D2026),
        appSurfaceElevated = Color(0xFF282A31),
        outline = Color(0xFF44474F),
        accent = Color(0xFFA8C7FA),
        onAccent = Color(0xFF062E6F),
        textPrimary = Color(0xFFE2E2E9),
        textSecondary = Color(0xFFC4C6D0),
        statusOnBg = Color(0xFF163729),
        statusOnFg = Color(0xFF8CE6B6),
        statusOffBg = Color(0xFF3F2329),
        statusOffFg = Color(0xFFFFB3BA),
        staleBg = Color(0xFF3B2F15),
        staleFg = Color(0xFFF5CA7B),
        widgetBgArgb = 0xFF1D2026.toInt(),
        widgetOutlineArgb = 0xFF44474F.toInt()
    )

    val DynamicM3FallbackLightSpec = SkinSpec(
        skinId = SkinId.DYNAMIC_M3,
        density = DensityMode.ADAPTIVE,
        minTouchTarget = 48.dp,
        appCardRadius = 24.dp,
        widgetRadius = 24.dp,
        chipRadius = 999.dp,
        supportsDynamicColor = true,
        widgetOpaqueDefault = true,
        isLightAppearance = true,
        appBg = Color(0xFFF8F9FF),
        appSurface = Color(0xFFECEEF5),
        appSurfaceElevated = Color(0xFFE1E3EC),
        outline = Color(0xFF74777F),
        accent = Color(0xFF2B5EA7),
        onAccent = Color(0xFFFFFFFF),
        textPrimary = Color(0xFF191C20),
        textSecondary = Color(0xFF44474F),
        statusOnBg = Color(0xFFD7F5E4),
        statusOnFg = Color(0xFF0B5232),
        statusOffBg = Color(0xFFFFDAD8),
        statusOffFg = Color(0xFF7D1D24),
        staleBg = Color(0xFFFFE8BE),
        staleFg = Color(0xFF6B4600),
        widgetBgArgb = 0xFFECEEF5.toInt(),
        widgetOutlineArgb = 0xFFC4C6D0.toInt()
    )

    fun specFor(skinId: SkinId, darkTheme: Boolean = true): SkinSpec = when (skinId) {
        SkinId.CLASSIC -> ClassicSpec
        SkinId.SENIOR_60_PLUS -> SeniorSpec
        SkinId.SIGNAL_PRO -> SignalProSpec
        SkinId.DYNAMIC_M3 -> if (darkTheme) DynamicM3FallbackDarkSpec else DynamicM3FallbackLightSpec
    }
}

val LocalSkinSpec = staticCompositionLocalOf { SkinRegistry.ClassicSpec }
