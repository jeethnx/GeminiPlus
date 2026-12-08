package com.android.gemini

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.android.gemini.ui.theme.GeminiTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val BootGeminiBlue = Color(0xFF3186FF)
private val BootGeminiBlueCore = Color(0xFF4285F4)
private val BootGeminiRed = Color(0xFFEA4335)
private val BootGeminiYellow = Color(0xFFFBBC04)
private val BootGeminiGreen = Color(0xFF34A853)

@Composable
fun GeminiBootAnimation(
    onIntroFinished: () -> Unit,
    modifier: Modifier = Modifier,
    previewFinalState: Boolean = false,
) {
    // Stage 1: Official 4-color Gemini spark entrance
    val sparkScale = remember { Animatable(if (previewFinalState) 1f else 0.16f) }
    val sparkRotation = remember { Animatable(if (previewFinalState) 0f else -95f) }
    val sparkAlpha = remember { Animatable(if (previewFinalState) 1f else 0f) }
    val rippleProgress = remember { Animatable(if (previewFinalState) 1f else 0f) }

    // Stage 2: Morph from official colorful Gemini spark -> exact outlined pitch-black Gemini+ icon
    val morphProgress = remember { Animatable(if (previewFinalState) 1f else 0f) }

    // Stage 3: Chubby rounded white '+' pops into bottom-right
    val plusScale = remember { Animatable(if (previewFinalState) 1f else 0f) }
    val plusRotation = remember { Animatable(if (previewFinalState) 0f else -45f) }
    val plusFlashAlpha = remember { Animatable(0f) }

    // Stage 4: "Gemini+" wordmark & subtle shimmer ribbon
    val titleAlpha = remember { Animatable(if (previewFinalState) 1f else 0f) }
    val titleOffsetY = remember { Animatable(if (previewFinalState) 0f else 24f) }

    val infiniteTransition = rememberInfiniteTransition(label = "gemini_boot_idle")
    val auraAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "aura_rotation",
    )
    val breatheScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.035f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "spark_breathe",
    )
    val shimmerOffset by infiniteTransition.animateFloat(
        initialValue = -1f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ribbon_shimmer",
    )

    LaunchedEffect(previewFinalState) {
        if (previewFinalState) return@LaunchedEffect

        // Wait for the first rendered frame so cold-start WebView init never skips Phase 1
        withFrameNanos { }

        // Phase 1 (0..600ms): Official 4-color Gemini spark blooms into view
        launch {
            sparkAlpha.animateTo(1f, tween(durationMillis = 260, easing = FastOutSlowInEasing))
        }
        launch {
            sparkScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.64f,
                    stiffness = Spring.StiffnessLow,
                ),
            )
        }
        launch {
            sparkRotation.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 560, easing = FastOutSlowInEasing),
            )
        }
        launch {
            delay(140L)
            rippleProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 680, easing = FastOutSlowInEasing),
            )
        }

        // Phase 2 (580..1220ms): Official Gemini spark morphs into the white-outlined pitch-black Gemini+ icon
        launch {
            delay(580L)
            morphProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 640, easing = FastOutSlowInEasing),
            )
        }

        // Phase 3 (960..1400ms): Exact pill '+' snaps cleanly into the bottom-right corner
        launch {
            delay(960L)
            launch {
                plusScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 0.54f,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                )
            }
            launch {
                plusRotation.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = 0.62f,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                )
            }
            launch {
                plusFlashAlpha.animateTo(0.85f, tween(durationMillis = 140))
                plusFlashAlpha.animateTo(0f, tween(durationMillis = 320))
            }
        }

        // Phase 4 (1080..1500ms): "Gemini+" wordmark & monochrome shimmer ribbon appear
        launch {
            delay(1080L)
            launch {
                titleAlpha.animateTo(1f, tween(durationMillis = 400, easing = FastOutSlowInEasing))
            }
            launch {
                titleOffsetY.animateTo(0f, tween(durationMillis = 440, easing = FastOutSlowInEasing))
            }
        }

        delay(1750L)
        onIntroFinished()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            // 164dp emblem frame mapped directly to the 72dp visible area of the 108dp launcher icon
            Canvas(
                modifier = Modifier.size(164.dp),
            ) {
                val canvasCenter = Offset(size.width / 2f, size.height / 2f)
                val unit = size.minDimension / 72f
                val morph = morphProgress.value.coerceIn(0f, 1f)

                // 1. Official 4-color ambient aura fades out smoothly as the icon transitions to monochrome white/black
                val auraFade = 1f - morph
                if ((auraFade > 0.01f) && (sparkAlpha.value > 0.01f)) {
                    rotate(degrees = auraAngle, pivot = canvasCenter) {
                        val auraRadius = size.minDimension * 0.46f
                        val auraAlpha = 0.28f * sparkAlpha.value * auraFade
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(BootGeminiBlue.copy(alpha = auraAlpha), Color.Transparent),
                                center = canvasCenter + Offset(auraRadius * 0.35f, 0f),
                                radius = auraRadius,
                            ),
                            radius = auraRadius,
                            center = canvasCenter + Offset(auraRadius * 0.35f, 0f),
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(BootGeminiRed.copy(alpha = auraAlpha * 0.85f), Color.Transparent),
                                center = canvasCenter + Offset(0f, -auraRadius * 0.35f),
                                radius = auraRadius * 0.9f,
                            ),
                            radius = auraRadius * 0.9f,
                            center = canvasCenter + Offset(0f, -auraRadius * 0.35f),
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(BootGeminiYellow.copy(alpha = auraAlpha * 0.8f), Color.Transparent),
                                center = canvasCenter + Offset(-auraRadius * 0.35f, 0f),
                                radius = auraRadius * 0.85f,
                            ),
                            radius = auraRadius * 0.85f,
                            center = canvasCenter + Offset(-auraRadius * 0.35f, 0f),
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(BootGeminiGreen.copy(alpha = auraAlpha * 0.85f), Color.Transparent),
                                center = canvasCenter + Offset(0f, auraRadius * 0.35f),
                                radius = auraRadius * 0.9f,
                            ),
                            radius = auraRadius * 0.9f,
                            center = canvasCenter + Offset(0f, auraRadius * 0.35f),
                        )
                    }
                }

                // 2. Expanding luminous ripple ring during initial Gemini bloom
                val rProg = rippleProgress.value
                if (rProg in 0.01f..0.99f) {
                    val ringRadius = size.minDimension * (0.20f + 0.42f * rProg)
                    val ringAlpha = (1f - rProg) * 0.45f * (1f - morph * 0.5f)
                    drawCircle(
                        brush = Brush.sweepGradient(
                            colors = listOf(
                                BootGeminiBlue.copy(alpha = ringAlpha),
                                BootGeminiGreen.copy(alpha = ringAlpha),
                                BootGeminiYellow.copy(alpha = ringAlpha),
                                BootGeminiRed.copy(alpha = ringAlpha),
                                BootGeminiBlue.copy(alpha = ringAlpha),
                            ),
                            center = canvasCenter,
                        ),
                        radius = ringRadius,
                        center = canvasCenter,
                        style = Stroke(width = 2.5.dp.toPx() * (1f - 0.5f * rProg)),
                    )
                }

                // Morphing geometry:
                // Official centered Gemini spark (36.0, 36.0, r=24.8, k=0.19, c=0.39)
                //   -> Exact new icon base star (52.6-18=34.6, 53.3-18=35.3, R0=20.09, k=0.140, c=0.485)
                val starCenter = Offset(
                    x = lerp(36.0f, 34.6f, morph) * unit,
                    y = lerp(36.0f, 35.3f, morph) * unit,
                )
                val starRadius = lerp(24.8f, 20.09f, morph) * unit
                val k = lerp(0.19f, 0.140f, morph)
                val c = lerp(0.39f, 0.485f, morph)

                val combinedSparkScale = sparkScale.value * if (previewFinalState) 1f else breatheScale

                if (sparkAlpha.value > 0.01f) {
                    scale(scale = combinedSparkScale, pivot = starCenter) {
                        rotate(degrees = sparkRotation.value, pivot = starCenter) {
                            val starPath = buildStarPath(
                                center = starCenter,
                                radius = starRadius,
                                k = k,
                                c = c,
                            )

                            // White thick rounded outline blooms smoothly around the star (exact final stroke: 13.78 * unit => 5.78 * unit visible wall girth)
                            if (morph > 0.01f) {
                                val outlineWidth = 13.78f * unit * morph
                                val outlineColor = Color.White.copy(alpha = sparkAlpha.value * morph)
                                drawPath(
                                    path = starPath,
                                    color = outlineColor,
                                    style = Stroke(
                                        width = outlineWidth,
                                        cap = StrokeCap.Round,
                                        join = StrokeJoin.Round,
                                    ),
                                )
                                drawPath(path = starPath, color = outlineColor)
                            }

                            // Pitch-black inner core with subtly rounded tips cross-fades beneath the official 4-color fill
                            if (morph > 0.01f) {
                                val innerStrokeWidth = 2.23f * unit * morph
                                val innerColor = Color.Black.copy(alpha = sparkAlpha.value * morph)
                                drawPath(
                                    path = starPath,
                                    color = innerColor,
                                    style = Stroke(
                                        width = innerStrokeWidth,
                                        cap = StrokeCap.Round,
                                        join = StrokeJoin.Round,
                                    ),
                                )
                                drawPath(
                                    path = starPath,
                                    color = innerColor,
                                )
                            }

                            // Official 4-color Gemini spark fill fades out as pitch-black core & white outline take over
                            val officialColorAlpha = sparkAlpha.value * (1f - morph)
                            if (officialColorAlpha > 0.01f) {
                                drawGeminiFourColorFill(
                                    starPath = starPath,
                                    center = starCenter,
                                    radius = starRadius,
                                    alpha = officialColorAlpha,
                                )
                            }
                        }
                    }
                }

                // Exact '+' position mapped from 108dp icon (72.9, 72.7) -> 72dp frame (54.9, 54.7)
                val plusCenter = Offset(54.9f * unit, 54.7f * unit)

                if (plusFlashAlpha.value > 0.01f) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = plusFlashAlpha.value * 0.70f),
                                Color.White.copy(alpha = plusFlashAlpha.value * 0.25f),
                                Color.Transparent,
                            ),
                            center = plusCenter,
                            radius = 15f * unit,
                        ),
                        radius = 15f * unit,
                        center = plusCenter,
                    )
                }

                // Exact chubby pill-shaped white '+' (span = 14.2 * unit, girth = 5.8 * unit)
                if (plusScale.value > 0.01f) {
                    scale(scale = plusScale.value, pivot = plusCenter) {
                        rotate(degrees = plusRotation.value, pivot = plusCenter) {
                            drawPillPlus(
                                center = plusCenter,
                                armLength = 14.2f * unit,
                                thickness = 5.8f * unit,
                                color = Color.White,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Wordmark reveal: "Gemini+"
            Text(
                text = buildAnnotatedString {
                    withStyle(
                        SpanStyle(
                            color = Color(0xFFE8EAED),
                            fontWeight = FontWeight.Medium,
                        ),
                    ) {
                        append("Gemini")
                    }
                    withStyle(
                        SpanStyle(
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                        ),
                    ) {
                        append("+")
                    }
                },
                style = MaterialTheme.typography.headlineMedium.copy(
                    letterSpacing = (-0.5).sp,
                ),
                modifier = Modifier.graphicsLayer {
                    alpha = titleAlpha.value
                    translationY = titleOffsetY.value
                },
            )

            Spacer(modifier = Modifier.height(22.dp))

            // Sleek monochrome-to-spectrum shimmer ribbon on pitch black
            Box(
                modifier = Modifier
                    .width(96.dp)
                    .height(3.5.dp)
                    .clip(CircleShape)
                    .graphicsLayer { alpha = titleAlpha.value * 0.9f }
                    .background(Color.White.copy(alpha = 0.14f)),
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val bandWidth = size.width * 0.62f
                    val startX = (shimmerOffset * size.width) - (bandWidth * 0.3f)
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = 0.85f),
                                Color.White,
                                Color.White.copy(alpha = 0.85f),
                                Color.Transparent,
                            ),
                            startX = startX,
                            endX = startX + bandWidth,
                        ),
                        cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
                    )
                }
            }
        }
    }
}

private fun buildStarPath(
    center: Offset,
    radius: Float,
    k: Float,
    c: Float,
): Path {
    val cx = center.x
    val cy = center.y
    val kr = k * radius
    val cr = c * radius
    return Path().apply {
        moveTo(cx, cy - radius)
        cubicTo(
            cx + kr, cy - cr,
            cx + cr, cy - kr,
            cx + radius, cy,
        )
        cubicTo(
            cx + cr, cy + kr,
            cx + kr, cy + cr,
            cx, cy + radius,
        )
        cubicTo(
            cx - kr, cy + cr,
            cx - cr, cy + kr,
            cx - radius, cy,
        )
        cubicTo(
            cx - cr, cy - kr,
            cx - kr, cy - cr,
            cx, cy - radius,
        )
        close()
    }
}

private fun DrawScope.drawGeminiFourColorFill(
    starPath: Path,
    center: Offset,
    radius: Float,
    alpha: Float,
) {
    val s = radius / 25.0f
    val cx = center.x
    val cy = center.y
    val boxTopLeft = Offset(cx - 27f * s, cy - 27f * s)
    val boxSize = Size(54f * s, 54f * s)

    clipPath(starPath) {
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(BootGeminiBlueCore.copy(alpha = alpha), BootGeminiBlue.copy(alpha = alpha)),
                start = Offset(cx - 19.5f * s, cy),
                end = Offset(cx + 25.5f * s, cy),
            ),
            topLeft = boxTopLeft,
            size = boxSize,
        )
        drawRect(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to BootGeminiRed.copy(alpha = alpha),
                    0.48f to BootGeminiRed.copy(alpha = alpha),
                    1.0f to Color.Transparent,
                ),
                center = Offset(cx - 1.0f * s, cy - 22.5f * s),
                radius = 26.0f * s,
            ),
            topLeft = boxTopLeft,
            size = boxSize,
        )
        drawRect(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to BootGeminiGreen.copy(alpha = alpha),
                    0.48f to BootGeminiGreen.copy(alpha = alpha),
                    1.0f to Color.Transparent,
                ),
                center = Offset(cx - 1.0f * s, cy + 22.5f * s),
                radius = 26.0f * s,
            ),
            topLeft = boxTopLeft,
            size = boxSize,
        )
        drawRect(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to BootGeminiYellow.copy(alpha = alpha),
                    0.52f to BootGeminiYellow.copy(alpha = alpha),
                    1.0f to Color.Transparent,
                ),
                center = Offset(cx - 23.0f * s, cy),
                radius = 23.5f * s,
            ),
            topLeft = boxTopLeft,
            size = boxSize,
        )
    }
}

private fun DrawScope.drawPillPlus(
    center: Offset,
    armLength: Float,
    thickness: Float,
    color: Color,
) {
    val pillRadius = CornerRadius(thickness / 2f, thickness / 2f)
    drawRoundRect(
        color = color,
        topLeft = Offset(center.x - armLength / 2f, center.y - thickness / 2f),
        size = Size(armLength, thickness),
        cornerRadius = pillRadius,
    )
    drawRoundRect(
        color = color,
        topLeft = Offset(center.x - thickness / 2f, center.y - armLength / 2f),
        size = Size(thickness, armLength),
        cornerRadius = pillRadius,
    )
}

@Preview(name = "Phone", device = Devices.PHONE, showBackground = true)
@Preview(name = "Foldable", device = Devices.FOLDABLE, showBackground = true)
@Preview(name = "Tablet", device = Devices.TABLET, showBackground = true)
@Composable
private fun GeminiBootAnimationPreview() {
    GeminiTheme(darkTheme = true) {
        GeminiBootAnimation(
            onIntroFinished = {},
            previewFinalState = true,
        )
    }
}
