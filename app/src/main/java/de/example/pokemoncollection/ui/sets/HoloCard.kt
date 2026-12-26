package de.example.pokemoncollection.ui.sets

import de.example.pokemoncollection.localized

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

enum class HoloEffectStyle {
    NONE,
    HOLO,
    RARE,
    SPECIAL
}

private fun determineHoloStyle(
    rarity: String?,
    finish: String?
): HoloEffectStyle {
    val rarityText = rarity.orEmpty().lowercase()
    val finishText = finish.orEmpty().lowercase()

    val specialKeywords = listOf(
        "illustration rare",
        "special illustration",
        "hyper rare",
        "secret rare",
        "rainbow rare",
        "shiny rare",
        "amazing rare",
        "radiant",
        "ultra rare",
        "trainer gallery",
        "gallery rare",
        "alternate art",
        "alt art",
        "gold"
    )

    return when {
        specialKeywords.any { rarityText.contains(it) } ->
            HoloEffectStyle.SPECIAL

        rarityText.contains("rare") ->
            HoloEffectStyle.RARE

        finishText.contains("holo") ->
            HoloEffectStyle.HOLO

        else ->
            HoloEffectStyle.NONE
    }
}

@Composable
fun HoloCard(
    modifier: Modifier = Modifier,
    rarity: String? = null,
    finish: String? = null,
    enableTilt: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val style = remember(rarity, finish) {
        determineHoloStyle(rarity, finish)
    }

    var rotationX by remember { mutableFloatStateOf(0f) }
    var rotationY by remember { mutableFloatStateOf(0f) }

    var lightX by remember { mutableFloatStateOf(0.5f) }
    var lightY by remember { mutableFloatStateOf(0.5f) }

    val animatedRotationX by animateFloatAsState(
        targetValue = rotationX,
        animationSpec = spring(
            dampingRatio = 0.8f,
            stiffness = 700f
        ),
        label = "cardRotationX".localized()
    )

    val animatedRotationY by animateFloatAsState(
        targetValue = rotationY,
        animationSpec = spring(
            dampingRatio = 0.8f,
            stiffness = 700f
        ),
        label = "cardRotationY".localized()
    )

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .graphicsLayer {
                rotationX = animatedRotationX
                rotationY = animatedRotationY

                // Perspektive der 3D-Karte
                cameraDistance = 3f * density

                // Kein Zoom
                scaleX = 1f
                scaleY = 1f
            }
            .then(
                if (enableTilt) {
                    Modifier.pointerInput(Unit) {
                        var dragX = 0f
                        var dragY = 0f

                        detectDragGestures(
                            onDragStart = {
                                dragX = 0f
                                dragY = 0f
                            },
                            onDragEnd = {
                                rotationX = 0f
                                rotationY = 0f
                                lightX = 0.5f
                                lightY = 0.5f
                            },
                            onDragCancel = {
                                rotationX = 0f
                                rotationY = 0f
                                lightX = 0.5f
                                lightY = 0.5f
                            }
                        ) { change, dragAmount ->
                            change.consume()

                            dragX += dragAmount.x
                            dragY += dragAmount.y

                            // Horizontale Bewegung kippt um die Y-Achse
                            rotationY = (
                                dragX / size.width * 100f
                            ).coerceIn(-45f, 45f)

                            // Vertikale Bewegung kippt um die X-Achse
                            rotationX = (
                                -dragY / size.height * 100f
                            ).coerceIn(-45f, 45f)

                            // Licht folgt der Fingerposition
                            lightX = (
                                change.position.x / size.width
                            ).coerceIn(0f, 1f)

                            lightY = (
                                change.position.y / size.height
                            ).coerceIn(0f, 1f)
                        }
                    }
                } else {
                    Modifier
                }
            )
    ) {
        content()

        if (style != HoloEffectStyle.NONE) {

            Canvas(
                modifier = Modifier.fillMaxSize()
            ) {
                val center = Offset(
                    x = size.width * lightX,
                    y = size.height * lightY
                )

                val intensity = when (style) {
                    HoloEffectStyle.HOLO -> 0.07f
                    HoloEffectStyle.RARE -> 0.11f
                    HoloEffectStyle.SPECIAL -> 0.16f
                    HoloEffectStyle.NONE -> 0f
                }

                // Dezenter, lokaler Lichtreflex
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = intensity * 0.35f),
                            Color(0xFF80DEEA).copy(alpha = intensity * 0.45f),
                            Color(0xFFCE93D8).copy(alpha = intensity * 0.3f),
                            Color.Transparent
                        ),
                        center = center,
                        radius = size.maxDimension * 0.65f
                    ),
                    blendMode = BlendMode.Screen
                )

                // Dezenter Regenbogenschimmer
                val rainbowIntensity = when (style) {
                    HoloEffectStyle.HOLO -> 0.035f
                    HoloEffectStyle.RARE -> 0.06f
                    HoloEffectStyle.SPECIAL -> 0.09f
                    HoloEffectStyle.NONE -> 0f
                }

                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color(0xFF80DEEA).copy(alpha = rainbowIntensity),
                            Color(0xFFCE93D8).copy(alpha = rainbowIntensity),
                            Color(0xFFFF80AB).copy(alpha = rainbowIntensity),
                            Color(0xFFFFF59D).copy(alpha = rainbowIntensity),
                            Color.Transparent
                        ),
                        start = Offset(
                            center.x - size.width,
                            center.y - size.height
                        ),
                        end = Offset(
                            center.x + size.width,
                            center.y + size.height
                        )
                    ),
                    blendMode = BlendMode.Screen
                )
            }
        }
    }
}
