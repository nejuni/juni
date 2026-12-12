package com.nejuni.juni.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp

/**
 * Shared Pure Liquid Glass configuration synchronized from [com.nejuni.juni.data.settings.AppSettings].
 * Allows both `app` and `sharedUi` components (AudioOutputSheet, PlayerDrawer, Settings, etc.)
 * to share exact Pure Liquid Glass tokens, pill opacity curves, and animation preferences.
 */
@Immutable
data class JuniGlassConfig(
    val dark: Boolean = true,
    val glassLevel: Float = GLASS_DEFAULT,
    val pillColorStrength: Float = PILL_STRENGTH_DEFAULT,
    val disableAllAnimations: Boolean = false,
    val disableDockAnimation: Boolean = false,
    val disableSwitchAnimation: Boolean = false,
    val disableTouchBounce: Boolean = false,
    val disableGlassBlur: Boolean = false,
    val lowRamMode: Boolean = false,
) {
    val allowAnimations: Boolean get() = !disableAllAnimations
    val allowDockAnimation: Boolean get() = !disableAllAnimations && !disableDockAnimation
    val allowSwitchAnimation: Boolean get() = !disableAllAnimations && !disableSwitchAnimation
    val allowTouchBounce: Boolean get() = !disableAllAnimations && !disableTouchBounce

    companion object {
        const val GLASS_DEFAULT = 1.0f
        const val PILL_STRENGTH_DEFAULT = 1.0f
    }
}

val LocalJuniGlassConfig = staticCompositionLocalOf { JuniGlassConfig() }

/**
 * Pure Liquid Glass tokens (Dark & Light) shared across Juni.
 */
object PureLiquidTokens {
    val cardShape = RoundedCornerShape(22.dp)
    val smallShape = RoundedCornerShape(14.dp)
    val barShape = RoundedCornerShape(28.dp)
    val pillShape = RoundedCornerShape(50)

    fun bg0(dark: Boolean): Color = JuniThemeState.palette?.bg0 ?: if (dark) Color(0xFF000000) else Color(0xFFF2F2F7)
    fun bg1(dark: Boolean): Color = JuniThemeState.palette?.bg1 ?: if (dark) Color(0xFF1C1C1E) else Color(0xFFFFFFFF)
    fun bg2(dark: Boolean): Color = JuniThemeState.palette?.bg2 ?: if (dark) Color(0xFF2C2C2E) else Color(0xFFE5E5EA)
    fun fg(dark: Boolean): Color = JuniThemeState.palette?.fg ?: if (dark) Color(0xFFFFFFFF) else Color(0xFF000000)
    fun fg4(dark: Boolean): Color = JuniThemeState.palette?.fg4 ?: if (dark) Color(0xFF8E8E93) else Color(0xFF6E6E73)
    fun sheen(dark: Boolean): Color = Color.White

    // Semantic Pure Liquid accents
    fun accent(dark: Boolean): Color = JuniThemeState.palette?.accent ?: if (dark) Color(0xFF0A84FF) else Color(0xFF007AFF)
    fun green(dark: Boolean): Color = JuniThemeState.palette?.green ?: if (dark) Color(0xFF30D158) else Color(0xFF34C759)
    fun red(dark: Boolean): Color = JuniThemeState.palette?.red ?: if (dark) Color(0xFFFF453A) else Color(0xFFFF3B30)
    fun aqua(dark: Boolean): Color = JuniThemeState.palette?.aqua ?: if (dark) Color(0xFF64D2FF) else Color(0xFF32ADE6)
    fun purple(dark: Boolean): Color = JuniThemeState.palette?.purple ?: if (dark) Color(0xFFBF5AF2) else Color(0xFFAF52DE)
    fun orange(dark: Boolean): Color = JuniThemeState.palette?.orange ?: if (dark) Color(0xFFFF9F0A) else Color(0xFFFF9500)
    fun indigo(dark: Boolean): Color = JuniThemeState.palette?.indigo ?: if (dark) Color(0xFF5E5CE6) else Color(0xFF5856D6)

    fun switchOnTrack(dark: Boolean): Color = green(dark)

    fun edgeBrush(dark: Boolean, strength: Float = 1.0f): Brush = if (!dark) {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = (0.85f * strength).coerceIn(0.10f, 0.95f)),
                Color.Black.copy(alpha = (0.08f * strength).coerceIn(0.02f, 0.25f)),
            ),
        )
    } else {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = (0.34f * strength).coerceIn(0.06f, 0.55f)),
                Color.White.copy(alpha = (0.06f * strength).coerceIn(0.02f, 0.16f)),
                Color.White.copy(alpha = (0.14f * strength).coerceIn(0.04f, 0.30f)),
            ),
        )
    }

    fun edgeBorder(dark: Boolean, strength: Float = 1.0f): BorderStroke =
        BorderStroke(0.85.dp, edgeBrush(dark, strength))

    fun pillBg(
        color: Color,
        active: Boolean = true,
        enabled: Boolean = true,
        config: JuniGlassConfig = JuniGlassConfig(),
    ): Color {
        val s = config.pillColorStrength
        val base = when {
            !enabled -> if (config.dark) 0.10f else 0.08f
            active -> if (config.dark) 0.24f else 0.16f
            else -> if (config.dark) 0.12f else 0.09f
        }
        return color.copy(alpha = (base * s).coerceIn(0.05f, 0.44f))
    }

    fun pillBorder(
        color: Color,
        active: Boolean = true,
        enabled: Boolean = true,
        config: JuniGlassConfig = JuniGlassConfig(),
    ): Color {
        val s = config.pillColorStrength
        val base = when {
            !enabled -> 0.18f
            active -> if (config.dark) 0.56f else 0.46f
            else -> 0.24f
        }
        return color.copy(alpha = (base * s).coerceIn(0.12f, 0.85f))
    }

    fun pillText(
        color: Color,
        active: Boolean = true,
        enabled: Boolean = true,
        config: JuniGlassConfig = JuniGlassConfig(),
    ): Color {
        val fgColor = fg(config.dark)
        val fg4Color = fg4(config.dark)
        if (!enabled) return fg4Color.copy(alpha = 0.55f)
        if (!active) return fgColor.copy(alpha = 0.88f)
        val s = config.pillColorStrength
        return if (config.dark) {
            lerp(fgColor, color, (0.58f + (s - 1f) * 0.35f).coerceIn(0.30f, 0.92f))
        } else {
            lerp(color, Color(0xFF101012), 0.20f)
        }
    }

    fun badgeBg(
        color: Color,
        config: JuniGlassConfig = JuniGlassConfig(),
    ): Color = color.copy(
        alpha = ((if (config.dark) 0.18f else 0.14f) * config.pillColorStrength).coerceIn(0.06f, 0.36f),
    )
}

/**
 * Pure Liquid Glass panel modifier: translucent glass base + vertical sheen + specular top rim.
 */
fun Modifier.pureLiquidGlass(
    shape: Shape = PureLiquidTokens.cardShape,
    config: JuniGlassConfig = JuniGlassConfig(),
    tint: Color? = null,
    strength: Float = 1f,
): Modifier {
    val s = (strength * config.glassLevel).coerceIn(0f, 2f)
    val dark = config.dark
    val fillAlpha = if (!dark) {
        (0.76f * s).coerceIn(0.22f, 0.94f)
    } else {
        (0.58f * s).coerceIn(0.14f, 0.92f)
    }
    val topSheenAlpha = if (!dark) {
        (0.38f * s).coerceIn(0f, 0.60f)
    } else {
        (0.10f * s).coerceIn(0f, 0.25f)
    }
    val resolvedTint = tint ?: PureLiquidTokens.bg1(dark)
    val sheen = PureLiquidTokens.sheen(dark)

    return this
        .clip(shape)
        .background(resolvedTint.copy(alpha = fillAlpha))
        .background(
            Brush.verticalGradient(
                listOf(
                    sheen.copy(alpha = topSheenAlpha),
                    Color.Transparent,
                ),
            ),
        )
        .border(0.85.dp, PureLiquidTokens.edgeBrush(dark, s), shape)
}
