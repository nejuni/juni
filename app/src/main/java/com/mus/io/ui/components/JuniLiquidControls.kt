package com.nejuni.juni.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import android.os.SystemClock
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nejuni.juni.ui.theme.LocalJuniGlassConfig
import com.nejuni.juni.ui.theme.PureLiquidTokens
import com.nejuni.juni.ui.theme.pureLiquidGlass
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.tanh

/* ========================================================================== *
 * Pure Liquid Glass Backdrop Orbs (Disabled automatically when blur is off)
 * ========================================================================== */

@Composable
fun JuniGlassBackdrop(modifier: Modifier = Modifier) {
    val cfg = LocalJuniGlassConfig.current
    val dark = cfg.dark
    val bg0 = PureLiquidTokens.bg0(dark)
    Box(modifier.background(bg0)) {
        if (!cfg.disableGlassBlur && cfg.glassLevel > 0.05f) {
            val orb1 = if (dark) Color(0xFF102242) else Color(0xFFD6E7FF)
            val orb2 = if (dark) Color(0xFF0E1B36) else Color(0xFFE7F0FF)
            val alpha1 = ((if (dark) 0.55f else 0.72f) * cfg.glassLevel).coerceIn(0f, 0.85f)
            val alpha2 = ((if (dark) 0.45f else 0.65f) * cfg.glassLevel).coerceIn(0f, 0.75f)
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(orb1.copy(alpha = alpha1), Color.Transparent),
                        center = Offset(size.width * 0.2f, size.height * 0.14f),
                        radius = size.maxDimension * 0.58f,
                    ),
                    radius = size.maxDimension * 0.58f,
                    center = Offset(size.width * 0.2f, size.height * 0.14f),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(orb2.copy(alpha = alpha2), Color.Transparent),
                        center = Offset(size.width * 0.85f, size.height * 0.72f),
                        radius = size.maxDimension * 0.62f,
                    ),
                    radius = size.maxDimension * 0.62f,
                    center = Offset(size.width * 0.85f, size.height * 0.72f),
                )
            }
        }
    }
}

/* ========================================================================== *
 * Press-Scale Interaction
 * ========================================================================== */

@Composable
fun Modifier.liquidPressScale(
    enabled: Boolean = true,
    target: Float = 0.94f,
): Modifier {
    val cfg = LocalJuniGlassConfig.current
    if (!enabled || !cfg.allowTouchBounce) return this
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) target else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "liquidPressScale",
    )
    return this
        .pointerInput(Unit) {
            try {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                        pressed = when (event.type) {
                            PointerEventType.Release,
                            PointerEventType.Exit -> false
                            else -> event.changes.any { it.pressed && !it.isConsumed }
                        }
                    }
                }
            } finally {
                pressed = false
            }
        }
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
}

/* ========================================================================== *
 * Physical Pure Liquid Switch (AGSL Optical Droplet + Canvas)
 * ========================================================================== */

private val SWITCH_TRACK_WIDTH = 60.dp
private val SWITCH_TRACK_HEIGHT = 28.dp
private val SWITCH_THUMB_INSET = 2.5.dp
private val SWITCH_THUMB_REST_W = 35.dp
private val SWITCH_THUMB_REST_H = 23.dp
private val SWITCH_REST_TRAVEL_HALF = 10.dp
private val SWITCH_LIQUID_TRAVEL_HALF = 11.dp
private val SWITCH_LIQUID_EXPANDED_W = 50.dp
private val SWITCH_LIQUID_EXPANDED_H = 40.dp
private val SWITCH_CANVAS_PAD = 20.dp

private const val LIQUID_SWITCH_AGSL = """
    uniform float2 trackCenter;
    uniform float2 trackHalfSize;
    uniform float2 lensCenter;
    uniform float2 lensHalfSize;
    uniform float4 trackColor;
    uniform float4 glassVoidColor;
    uniform float lensProgress;
    uniform float isDark;

    float sdCapsule(float2 p, float2 halfSize) {
        float r = min(halfSize.x, halfSize.y);
        float2 b = max(halfSize - float2(r), float2(0.0));
        float2 q = abs(p) - b;
        return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
    }

    float2 capsuleNormal(float2 p, float2 halfSize) {
        float e = 0.75;
        float dx = sdCapsule(p + float2(e, 0.0), halfSize) - sdCapsule(p - float2(e, 0.0), halfSize);
        float dy = sdCapsule(p + float2(0.0, e), halfSize) - sdCapsule(p - float2(0.0, e), halfSize);
        float2 g = float2(dx, dy);
        float len = length(g);
        return len > 0.0001 ? (g / len) : float2(0.0, -1.0);
    }

    float3 sampleTrackScene(float2 pos, float edgeSoftness) {
        float s = max(edgeSoftness, 0.001);
        float dTrack = sdCapsule(pos - trackCenter, trackHalfSize);
        float outside = smoothstep(-s, s, dTrack);
        return mix(trackColor.rgb, glassVoidColor.rgb, outside);
    }

    half4 main(float2 fragCoord) {
        float aa = 1.15;
        float R = max(lensHalfSize.y, 1.0);

        float dTrackBase = sdCapsule(fragCoord - trackCenter, trackHalfSize);
        float trackAlpha = 1.0 - smoothstep(-aa, aa, dTrackBase);

        float2 lp = fragCoord - lensCenter;
        float dLens = sdCapsule(lp, lensHalfSize);
        float lensAlpha = 1.0 - smoothstep(-aa, aa, dLens);

        float shadowAlpha = (1.0 - smoothstep(0.0, R * 0.26, max(dLens, 0.0)))
            * (isDark > 0.5 ? 0.30 : 0.16) * lensProgress;

        float baseAlpha = clamp(trackAlpha + shadowAlpha * (1.0 - trackAlpha), 0.0, 1.0);
        float3 basePremul = trackColor.rgb * trackAlpha * (1.0 - shadowAlpha);

        if (lensAlpha <= 0.001) {
            return half4(basePremul, baseAlpha);
        }

        float t = clamp(-dLens / R, 0.0, 1.0);
        float2 n = capsuleNormal(lp, lensHalfSize);

        float rimCurve = pow(max(1.0 - t / 0.23, 0.0), 2.05);
        float bodyPhase = clamp((t - 0.10) / 0.68, 0.0, 1.0);
        float bodyPush = sin(bodyPhase * 3.14159265) * 0.165;

        float dispR = (bodyPush - rimCurve * 0.68) * R * lensProgress;
        float dispG = (bodyPush - rimCurve * 0.55) * R * lensProgress;
        float dispB = (bodyPush - rimCurve * 0.42) * R * lensProgress;

        float softness = R * mix(0.028, 0.085, 1.0 - smoothstep(0.0, 0.58, t));

        float rCh = sampleTrackScene(fragCoord + n * dispR, softness).r;
        float gCh = sampleTrackScene(fragCoord + n * dispG, softness).g;
        float bCh = sampleTrackScene(fragCoord + n * dispB, softness).b;
        float3 glassRgb = float3(rCh, gCh, bCh);

        float luma = dot(glassRgb, float3(0.299, 0.587, 0.114));
        float3 boosted = mix(float3(luma), glassRgb, 1.0 + 0.55 * rimCurve * lensProgress);
        glassRgb = clamp(boosted, 0.0, 1.0);

        float edgeSheen = (1.0 - smoothstep(0.0, 0.11, t)) * (0.06 + 0.10 * abs(n.y)) * lensProgress;
        float3 sheenTint = isDark > 0.5 ? float3(0.75, 0.88, 1.0) : float3(1.0, 1.0, 1.0);
        glassRgb = clamp(glassRgb + sheenTint * edgeSheen, 0.0, 1.0);

        float meniscusDepth = (1.0 - smoothstep(0.0, 0.18, t)) * (1.0 - smoothstep(0.0, 0.05, t)) * 0.06 * lensProgress;
        glassRgb *= (1.0 - meniscusDepth);

        float whiteAlpha = clamp(1.0 - (lensProgress - 0.05) / 0.67, 0.0, 1.0);
        float3 thumbRgb = mix(glassRgb, float3(1.0, 1.0, 1.0), whiteAlpha);

        float3 outRgb = mix(basePremul, thumbRgb, lensAlpha);
        float outAlpha = max(baseAlpha, lensAlpha);
        return half4(outRgb, outAlpha);
    }
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class LiquidSwitchShaderHandle {
    val shader = RuntimeShader(LIQUID_SWITCH_AGSL)
    val brush = ShaderBrush(shader)
}

@Composable
fun LiquidSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val cfg = LocalJuniGlassConfig.current
    val dark = cfg.dark
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    val currentChecked by rememberUpdatedState(checked)
    val currentOnCheckedChange by rememberUpdatedState(onCheckedChange)
    val currentEnabled by rememberUpdatedState(enabled)

    val canAnimate = cfg.allowSwitchAnimation
    val position = remember { Animatable(if (checked) 1f else 0f) }
    val droplet = remember { Animatable(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var releaseJob by remember { mutableStateOf<Job?>(null) }

    val pressScale by animateFloatAsState(
        targetValue = 1f,
        animationSpec = if (canAnimate) {
            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
        } else snap(),
        label = "switchPressScale",
    )

    LaunchedEffect(checked, canAnimate) {
        if (!isDragging) {
            if (!canAnimate) {
                position.snapTo(if (checked) 1f else 0f)
                droplet.snapTo(0f)
            } else {
                position.animateTo(
                    targetValue = if (checked) 1f else 0f,
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
                )
            }
        }
    }

    val offTrackColor = if (dark) Color(0xFF39393D) else Color(0xFFD9D9DF)
    val onTrackColor = PureLiquidTokens.switchOnTrack(dark)
    val voidColor = PureLiquidTokens.bg1(dark)
    val trackColor by animateColorAsState(
        targetValue = if (checked) onTrackColor else offTrackColor,
        animationSpec = if (canAnimate) {
            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
        } else snap(),
        label = "switchTrack",
    )

    val shaderHandle = remember(canAnimate) {
        if (canAnimate && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { LiquidSwitchShaderHandle() }.getOrNull()
        } else {
            null
        }
    }

    val padPx = with(density) { SWITCH_CANVAS_PAD.toPx() }
    val trackWidthPx = with(density) { SWITCH_TRACK_WIDTH.toPx() }
    val trackHeightPx = with(density) { SWITCH_TRACK_HEIGHT.toPx() }
    val thumbRestWPx = with(density) { SWITCH_THUMB_REST_W.toPx() }
    val thumbRestHPx = with(density) { SWITCH_THUMB_REST_H.toPx() }
    val restTravelHalfPx = with(density) { SWITCH_REST_TRAVEL_HALF.toPx() }
    val liquidTravelHalfPx = with(density) { SWITCH_LIQUID_TRAVEL_HALF.toPx() }
    val expandedWPx = with(density) { SWITCH_LIQUID_EXPANDED_W.toPx() }
    val expandedHPx = with(density) { SWITCH_LIQUID_EXPANDED_H.toPx() }
    val dirSign = if (isRtl) -1f else 1f

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = SWITCH_TRACK_WIDTH, minHeight = 36.dp)
            .semantics(mergeDescendants = true) {
                role = Role.Switch
                toggleableState = ToggleableState(currentChecked)
                if (currentEnabled) {
                    onClick {
                        currentOnCheckedChange(!currentChecked)
                        true
                    }
                }
            }
            .pointerInput(currentEnabled, dirSign, canAnimate) {
                if (!currentEnabled) return@pointerInput
                val slop = viewConfiguration.touchSlop
                val totalSpan = (restTravelHalfPx * 2f).coerceAtLeast(1f)
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    releaseJob?.cancel()
                    val startValue = currentChecked
                    var dragged = false
                    var dragDelta = 0f
                    var downPos = position.value

                    if (canAnimate) {
                        scope.launch(start = CoroutineStart.UNDISPATCHED) {
                            droplet.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 560f))
                        }
                    }

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            isDragging = false
                            val next = if (dragged) position.value >= 0.5f else !startValue
                            if (next != startValue) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            currentOnCheckedChange(next)
                            releaseJob = scope.launch {
                                if (canAnimate) {
                                    launch {
                                        position.animateTo(
                                            if (next) 1f else 0f,
                                            spring(dampingRatio = 0.72f, stiffness = 420f),
                                        )
                                    }
                                    droplet.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = 360f))
                                } else {
                                    position.snapTo(if (next) 1f else 0f)
                                    droplet.snapTo(0f)
                                }
                            }
                            break
                        }
                        val dx = (change.position.x - change.previousPosition.x) * dirSign
                        val totalDist = hypot(
                            change.position.x - down.position.x,
                            change.position.y - down.position.y,
                        )
                        if (!dragged && totalDist > slop) {
                            dragged = true
                            isDragging = true
                            downPos = position.value
                        }
                        if (dragged) {
                            dragDelta += dx
                            val newPos = (downPos + dragDelta / totalSpan).coerceIn(0f, 1f)
                            scope.launch { position.snapTo(newPos) }
                            change.consume()
                        }
                    }
                }
            }
            .graphicsLayer {
                alpha = if (enabled) pressScale else 0.42f
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .size(SWITCH_TRACK_WIDTH, SWITCH_TRACK_HEIGHT)
                .graphicsLayer { clip = false },
        ) {
            val w = size.width
            val h = size.height
            val lp = droplet.value.coerceIn(0f, 1f)
            val pos = position.value.coerceIn(0f, 1f)
            val cx = w / 2f
            val cy = h / 2f

            val travelHalf = restTravelHalfPx + (liquidTravelHalfPx - restTravelHalfPx) * lp
            val thumbCenterX = cx + dirSign * (pos - 0.5f) * 2f * travelHalf
            val lensHalfW = (thumbRestWPx + (expandedWPx - thumbRestWPx) * lp) / 2f
            val lensHalfH = (thumbRestHPx + (expandedHPx - thumbRestHPx) * lp) / 2f

            if (shaderHandle != null && lp > 0.01f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val s = shaderHandle.shader
                s.setFloatUniform("trackCenter", cx, cy)
                s.setFloatUniform("trackHalfSize", trackWidthPx / 2f, trackHeightPx / 2f)
                s.setFloatUniform("lensCenter", thumbCenterX, cy)
                s.setFloatUniform("lensHalfSize", lensHalfW, lensHalfH)
                s.setFloatUniform("trackColor", trackColor.red, trackColor.green, trackColor.blue, 1f)
                s.setFloatUniform("glassVoidColor", voidColor.red, voidColor.green, voidColor.blue, 1f)
                s.setFloatUniform("lensProgress", lp)
                s.setFloatUniform("isDark", if (dark) 1f else 0f)
                drawRect(
                    brush = shaderHandle.brush,
                    topLeft = Offset(-padPx, -padPx),
                    size = Size(w + padPx * 2f, h + padPx * 2f),
                )
            } else {
                val r = h / 2f
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset.Zero,
                    size = Size(w, h),
                    cornerRadius = CornerRadius(r, r),
                )
                val pillW = thumbRestWPx + (expandedWPx - thumbRestWPx) * lp
                val pillH = thumbRestHPx + (expandedHPx - thumbRestHPx) * lp
                val thumbTop = cy - pillH / 2f
                val thumbLeft = (thumbCenterX - pillW / 2f).coerceIn(
                    -padPx,
                    w + padPx - pillW,
                )
                val tr = pillH / 2f
                drawRoundRect(
                    color = Color.Black.copy(alpha = if (dark) 0.25f else 0.14f),
                    topLeft = Offset(thumbLeft, thumbTop + 1.dp.toPx()),
                    size = Size(pillW, pillH),
                    cornerRadius = CornerRadius(tr, tr),
                )
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(thumbLeft, thumbTop),
                    size = Size(pillW, pillH),
                    cornerRadius = CornerRadius(tr, tr),
                )
            }
        }
    }
}

/* ========================================================================== *
 * Pure Liquid Slider
 * ========================================================================== */

@Composable
fun LiquidSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    onValueChangeFinished: (() -> Unit)? = null,
    accentColor: Color? = null,
) {
    val cfg = LocalJuniGlassConfig.current
    val dark = cfg.dark
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val accent = accentColor ?: PureLiquidTokens.accent(dark)

    val currentRange by rememberUpdatedState(valueRange)
    val currentValue by rememberUpdatedState(value)
    val currentOnChange by rememberUpdatedState(onValueChange)
    val currentOnFinish by rememberUpdatedState(onValueChangeFinished)

    var widthPx by remember { mutableFloatStateOf(0f) }
    val thumbW = 24.dp
    val thumbH = 16.dp
    val trackH = 6.dp
    val thumbWPx = with(density) { thumbW.toPx() }
    val thumbHPx = with(density) { thumbH.toPx() }
    val trackHPx = with(density) { trackH.toPx() }

    val span = (valueRange.endInclusive - valueRange.start).takeIf { it > 0f } ?: 1f
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(34.dp)
            .onSizeChanged { widthPx = it.width.toFloat() }
            .pointerInput(valueRange) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    fun updateAt(x: Float) {
                        val usable = (widthPx - thumbWPx).coerceAtLeast(1f)
                        val f = ((x - thumbWPx / 2f) / usable).coerceIn(0f, 1f)
                        val s = currentRange.endInclusive - currentRange.start
                        currentOnChange(currentRange.start + f * s)
                    }
                    updateAt(down.position.x)
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            currentOnFinish?.invoke()
                            break
                        }
                        updateAt(change.position.x)
                        change.consume()
                    }
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val usable = (w - thumbWPx).coerceAtLeast(1f)
            val cy = h / 2f
            val trackTop = cy - trackHPx / 2f
            val trackR = trackHPx / 2f

            drawRoundRect(
                color = PureLiquidTokens.fg(dark).copy(alpha = if (dark) 0.16f else 0.14f),
                topLeft = Offset(thumbWPx / 2f, trackTop),
                size = Size(w - thumbWPx, trackHPx),
                cornerRadius = CornerRadius(trackR, trackR),
            )
            val fillW = (usable * fraction).coerceAtLeast(0f)
            drawRoundRect(
                color = accent,
                topLeft = Offset(thumbWPx / 2f, trackTop),
                size = Size(fillW, trackHPx),
                cornerRadius = CornerRadius(trackR, trackR),
            )

            val thumbLeft = (usable * fraction)
            val thumbTop = cy - thumbHPx / 2f
            val thumbR = thumbHPx / 2f
            drawRoundRect(
                color = Color.Black.copy(alpha = if (dark) 0.35f else 0.18f),
                topLeft = Offset(thumbLeft, thumbTop + 1.5.dp.toPx()),
                size = Size(thumbWPx, thumbHPx),
                cornerRadius = CornerRadius(thumbR, thumbR),
            )
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(thumbLeft, thumbTop),
                size = Size(thumbWPx, thumbHPx),
                cornerRadius = CornerRadius(thumbR, thumbR),
            )
            drawRoundRect(
                color = accent.copy(alpha = 0.28f),
                topLeft = Offset(thumbLeft, thumbTop),
                size = Size(thumbWPx, thumbHPx),
                cornerRadius = CornerRadius(thumbR, thumbR),
                style = Stroke(width = 1.dp.toPx()),
            )
        }
    }
}

/* ========================================================================== *
 * Pure Liquid Settings Containers, Buttons, Pills & Segmented Controls
 * ========================================================================== */

@Composable
fun LiquidCircleButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
    tint: Color? = null,
) {
    val cfg = LocalJuniGlassConfig.current
    val resolvedTint = tint ?: PureLiquidTokens.fg(cfg.dark)
    Box(
        modifier = modifier
            .liquidPressScale(target = 0.90f)
            .size(size)
            .pureLiquidGlass(shape = CircleShape, config = cfg)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = resolvedTint,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
fun LiquidPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color? = null,
    active: Boolean = true,
    enabled: Boolean = true,
) {
    val cfg = LocalJuniGlassConfig.current
    val accent = color ?: PureLiquidTokens.accent(cfg.dark)
    Box(
        modifier = modifier
            .liquidPressScale(enabled = enabled, target = 0.95f)
            .clip(PureLiquidTokens.pillShape)
            .background(PureLiquidTokens.pillBg(accent, active = active, enabled = enabled, config = cfg))
            .border(0.85.dp, PureLiquidTokens.pillBorder(accent, active = active, enabled = enabled, config = cfg), PureLiquidTokens.pillShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = PureLiquidTokens.pillText(accent, active = active, enabled = enabled, config = cfg),
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun LiquidSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cfg = LocalJuniGlassConfig.current
    val dark = cfg.dark
    val accent = PureLiquidTokens.accent(dark)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(PureLiquidTokens.pillShape)
            .background(PureLiquidTokens.fg(dark).copy(alpha = if (dark) 0.08f else 0.06f))
            .border(0.7.dp, PureLiquidTokens.fg(dark).copy(alpha = if (dark) 0.14f else 0.10f), PureLiquidTokens.pillShape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEachIndexed { idx, label ->
            val active = idx == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .liquidPressScale(target = 0.96f)
                    .clip(PureLiquidTokens.pillShape)
                    .background(
                        if (active) PureLiquidTokens.pillBg(accent, active = true, config = cfg)
                        else Color.Transparent,
                    )
                    .then(
                        if (active) {
                            Modifier.border(
                                0.85.dp,
                                PureLiquidTokens.pillBorder(accent, active = true, config = cfg),
                                PureLiquidTokens.pillShape,
                            )
                        } else {
                            Modifier
                        },
                    )
                    .clickable { onSelect(idx) }
                    .padding(vertical = 7.dp, horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = if (active) PureLiquidTokens.pillText(accent, active = true, config = cfg)
                    else PureLiquidTokens.fg(dark).copy(alpha = 0.72f),
                    fontSize = 13.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun LiquidSectionTitle(
    title: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    trailingColor: Color? = null,
) {
    val cfg = LocalJuniGlassConfig.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(top = 22.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title.uppercase(),
            color = PureLiquidTokens.fg4(cfg.dark),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.7.sp,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Text(
                text = trailing,
                color = trailingColor ?: PureLiquidTokens.fg4(cfg.dark),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
fun LiquidSettingsCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val cfg = LocalJuniGlassConfig.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .pureLiquidGlass(shape = PureLiquidTokens.cardShape, config = cfg),
        content = content,
    )
}

@Composable
fun LiquidSettingsDivider(indented: Boolean = false) {
    val cfg = LocalJuniGlassConfig.current
    HorizontalDivider(
        modifier = Modifier.padding(start = if (indented) 54.dp else 0.dp),
        thickness = 0.55.dp,
        color = PureLiquidTokens.fg(cfg.dark).copy(alpha = if (cfg.dark) 0.11f else 0.08f),
    )
}
