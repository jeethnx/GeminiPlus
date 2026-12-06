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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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
import com.android.gemini.ui.theme.GeminiTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val BootGeminiBlue = Color(0xFF3186FF)
private val BootGeminiBlueCore = Color(0xFF4285F4)
private val BootGeminiRed = Color(0xFFEA4335)
private val BootGeminiYellow = Color(0xFFFBBC04)
private val BootGeminiGreen = Color(0xFF34A853)
private val BootSurfaceDark = Color(0xFF131314)
private val BootSurfaceGlow = Color(0xFF1E222D)

@Composable
fun GeminiBootAnimation(
    onIntroFinished: () -> Unit,
    modifier: Modifier = Modifier,
    previewFinalState: Boolean = false,
) {
    val sparkScale = remember { Animatable(if (previewFinalState) 1f else 0.14f) }
    val sparkRotation = remember { Animatable(if (previewFinalState) 0f else -105f) }
    val sparkAlpha = remember { Animatable(if (previewFinalState) 1f else 0f) }

    val rippleProgress = remember { Animatable(if (previewFinalState) 1f else 0f) }

    val plusScale = remember { Animatable(if (previewFinalState) 1f else 0f) }
    val plusRotation = remember { Animatable(if (previewFinalState) 0f else -55f) }
    val plusFlashAlpha = remember { Animatable(0f) }

    val titleAlpha = remember { Animatable(if (previewFinalState) 1f else 0f) }
    val titleOffsetY = remember { Animatable(if (previewFinalState) 0f else 28f) }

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
        targetValue = 1.045f,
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

        // Phase 1: Gemini spark blooms & rotates smoothly into place
        launch {
            sparkAlpha.animateTo(1f, tween(durationMillis = 280, easing = FastOutSlowInEasing))
        }
        launch {
            sparkScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.62f,
                    stiffness = Spring.StiffnessLow,
                ),
            )
        }
        launch {
            sparkRotation.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 680, easing = FastOutSlowInEasing),
            )
        }

        // Luminous ripple ring expands shortly after spark bloom starts
        launch {
            delay(180)
            rippleProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 720, easing = FastOutSlowInEasing),
            )
        }

        // Phase 2: Pill-shaped bold white '+' pops cleanly beneath the blue tip
        launch {
            delay(430)
            launch {
                plusScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 0.50f,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                )
            }
            launch {
                plusRotation.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = 0.60f,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                )
            }
            launch {
                plusFlashAlpha.animateTo(0.85f, tween(durationMillis = 140))
                plusFlashAlpha.animateTo(0f, tween(durationMillis = 360))
            }
        }

        // Phase 3: "Gemini+" wordmark rises smoothly into view
        launch {
            delay(640)
            launch {
                titleAlpha.animateTo(1f, tween(durationMillis = 420, easing = FastOutSlowInEasing))
            }
            launch {
                titleOffsetY.animateTo(0f, tween(durationMillis = 460, easing = FastOutSlowInEasing))
            }
        }

        // Signal intro choreography complete so screen can reveal Gemini once ready
        delay(1200)
        onIntroFinished()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(BootSurfaceGlow, BootSurfaceDark),
                    radius = 900f,
                )
            ),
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
            // Choreographed Gemini+ animated emblem
            Canvas(
                modifier = Modifier.size(164.dp),
            ) {
                val canvasCenter = Offset(size.width / 2f, size.height / 2f)
                val unit = size.minDimension / 72f // Maps directly to our 72x72 icon frame

                // 1. Rotating 4-color ambient aura behind the spark
                rotate(degrees = auraAngle, pivot = canvasCenter) {
                    val auraRadius = size.minDimension * 0.46f
                    val auraAlpha = 0.24f * sparkAlpha.value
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

                // 2. Expanding luminous boot ring
                val rProg = rippleProgress.value
                if (rProg in 0.01f..0.99f) {
                    val ringRadius = size.minDimension * (0.20f + 0.42f * rProg)
                    val ringAlpha = (1f - rProg) * 0.45f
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

                // Exact spark center mapped from 108dp icon (49.5, 50.5) -> 72dp frame (31.5, 32.5)
                val sparkCenter = Offset(31.5f * unit, 32.5f * unit)
                val combinedSparkScale = sparkScale.value * if (previewFinalState) 1f else breatheScale

                // 3. Official 4-color Gemini spark
                if (sparkAlpha.value > 0.01f) {
                    scale(scale = combinedSparkScale, pivot = sparkCenter) {
                        rotate(degrees = sparkRotation.value, pivot = sparkCenter) {
                            drawGeminiFourColorSpark(
                                center = sparkCenter,
                                radius = 25.0f * unit,
                                alpha = sparkAlpha.value,
                            )
                        }
                    }
                }

                // Exact pill '+' center mapped from 108dp icon (69.5, 68.5) -> 72dp frame (51.5, 50.5)
                val plusCenter = Offset(51.5f * unit, 50.5f * unit)

                // Subtle glow burst when the '+' snaps into place
                if (plusFlashAlpha.value > 0.01f) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = plusFlashAlpha.value * 0.65f),
                                BootGeminiBlue.copy(alpha = plusFlashAlpha.value * 0.35f),
                                Color.Transparent,
                            ),
                            center = plusCenter,
                            radius = 16f * unit,
                        ),
                        radius = 16f * unit,
                        center = plusCenter,
                    )
                }

                // 4. Thick, bold, pill-shaped white '+' tucked underneath the blue tip
                if (plusScale.value > 0.01f) {
                    scale(scale = plusScale.value, pivot = plusCenter) {
                        rotate(degrees = plusRotation.value, pivot = plusCenter) {
                            drawPillPlus(
                                center = plusCenter,
                                armLength = 18.6f * unit,
                                thickness = 6.4f * unit,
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
                        )
                    ) {
                        append("Gemini")
                    }
                    withStyle(
                        SpanStyle(
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                        )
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

            // Sleek animated 4-color energy ribbon (no boring text!)
            Box(
                modifier = Modifier
                    .width(96.dp)
                    .height(3.5.dp)
                    .clip(CircleShape)
                    .graphicsLayer { alpha = titleAlpha.value * 0.9f }
                    .background(Color.White.copy(alpha = 0.12f)),
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val bandWidth = size.width * 0.62f
                    val startX = (shimmerOffset * size.width) - (bandWidth * 0.3f)
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                BootGeminiRed,
                                BootGeminiYellow,
                                BootGeminiGreen,
                                BootGeminiBlue,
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

private fun DrawScope.drawGeminiFourColorSpark(
    center: Offset,
    radius: Float,
    alpha: Float,
) {
    // Matches the exact softened 4-pointed star geometry of ic_launcher_foreground.xml
    val s = radius / 25.0f
    val cx = center.x
    val cy = center.y

    val sparkPath = Path().apply {
        moveTo(cx - 0.82f * s, cy - 23.60f * s)
        quadraticTo(cx, cy - 26.40f * s, cx + 0.82f * s, cy - 23.60f * s)
        cubicTo(
            cx + 4.92f * s, cy - 9.72f * s,
            cx + 9.72f * s, cy - 4.92f * s,
            cx + 23.60f * s, cy - 0.82f * s,
        )
        quadraticTo(cx + 26.40f * s, cy, cx + 23.60f * s, cy + 0.82f * s)
        cubicTo(
            cx + 9.72f * s, cy + 4.92f * s,
            cx + 4.92f * s, cy + 9.72f * s,
            cx + 0.82f * s, cy + 23.60f * s,
        )
        quadraticTo(cx, cy + 26.40f * s, cx - 0.82f * s, cy + 23.60f * s)
        cubicTo(
            cx - 4.92f * s, cy + 9.72f * s,
            cx - 9.72f * s, cy + 4.92f * s,
            cx - 23.60f * s, cy + 0.82f * s,
        )
        quadraticTo(cx - 26.40f * s, cy, cx - 23.60f * s, cy - 0.82f * s)
        cubicTo(
            cx - 9.72f * s, cy - 4.92f * s,
            cx - 4.92f * s, cy - 9.72f * s,
            cx - 0.82f * s, cy - 23.60f * s,
        )
        close()
    }

    val boxTopLeft = Offset(cx - 27f * s, cy - 27f * s)
    val boxSize = Size(54f * s, 54f * s)

    clipPath(sparkPath) {
        // Dominant Google Blue base spanning right tip and center
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(BootGeminiBlueCore.copy(alpha = alpha), BootGeminiBlue.copy(alpha = alpha)),
                start = Offset(cx - 19.5f * s, cy),
                end = Offset(cx + 25.5f * s, cy),
            ),
            topLeft = boxTopLeft,
            size = boxSize,
        )
        // Google Red top tip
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
        // Google Green bottom tip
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
        // Google Yellow left tip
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
    // Horizontal pill bar
    drawRoundRect(
        color = color,
        topLeft = Offset(center.x - armLength / 2f, center.y - thickness / 2f),
        size = Size(armLength, thickness),
        cornerRadius = pillRadius,
    )
    // Vertical pill bar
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
