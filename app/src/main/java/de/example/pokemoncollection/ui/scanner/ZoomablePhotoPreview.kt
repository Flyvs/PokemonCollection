package de.example.pokemoncollection.ui.scanner

import de.example.pokemoncollection.localized

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import java.io.File
import de.example.pokemoncollection.ui.common.AppButton

private const val MIN_ZOOM = 1f
private const val MAX_ZOOM = 5f
private const val ZOOM_STEP = 1.3f

@Composable
fun ZoomablePhotoPreview(
    photoFile: File,
    modifier: Modifier = Modifier
) {
    var showZoomDialog by remember(photoFile.absolutePath) {
        mutableStateOf(false)
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable {
                showZoomDialog = true
            }
    ) {
        AsyncImage(
            model = photoFile,
            contentDescription = "Aufgenommene Pokémon-Karte. Antippen zum Vergrößern.".localized(),
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit
        )

        Surface(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(8.dp),
            color = Color.Black.copy(alpha = 0.7f),
            shape = RoundedCornerShape(8.dp)
        ) {
            Text(
                text = "Vergrößern".localized(),
                color = Color.White,
                modifier = Modifier.padding(
                    horizontal = 10.dp,
                    vertical = 6.dp
                )
            )
        }
    }

    if (showZoomDialog) {
        ZoomablePhotoDialog(
            photoFile = photoFile,
            onDismiss = {
                showZoomDialog = false
            }
        )
    }
}

@Composable
private fun ZoomablePhotoDialog(
    photoFile: File,
    onDismiss: () -> Unit
) {
    var scale by remember(photoFile.absolutePath) {
        mutableFloatStateOf(1f)
    }

    var offset by remember(photoFile.absolutePath) {
        mutableStateOf(Offset.Zero)
    }

    var viewportSize by remember(photoFile.absolutePath) {
        mutableStateOf(IntSize.Zero)
    }

    fun clampOffset(
        requestedOffset: Offset,
        currentScale: Float
    ): Offset {
        if (currentScale <= MIN_ZOOM || viewportSize == IntSize.Zero) {
            return Offset.Zero
        }

        val maxX = viewportSize.width *
                (currentScale - 1f) / 2f

        val maxY = viewportSize.height *
                (currentScale - 1f) / 2f

        return Offset(
            x = requestedOffset.x.coerceIn(-maxX, maxX),
            y = requestedOffset.y.coerceIn(-maxY, maxY)
        )
    }

    fun changeZoom(factor: Float) {
        val newScale = (scale * factor).coerceIn(
            MIN_ZOOM,
            MAX_ZOOM
        )

        val scaleRatio = newScale / scale

        scale = newScale

        offset = if (newScale <= MIN_ZOOM) {
            Offset.Zero
        } else {
            clampOffset(
                requestedOffset = offset * scaleRatio,
                currentScale = newScale
            )
        }
    }

    fun resetZoom() {
        scale = MIN_ZOOM
        offset = Offset.Zero
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clipToBounds()
                .onSizeChanged {
                    viewportSize = it
                }
                .pointerInput(photoFile.absolutePath) {
                    detectTransformGestures {
                            _,
                            pan,
                            zoomChange,
                            _ ->

                        val newScale = (scale * zoomChange).coerceIn(
                            MIN_ZOOM,
                            MAX_ZOOM
                        )

                        val scaleRatio = newScale / scale

                        val proposedOffset =
                            offset * scaleRatio + pan

                        scale = newScale

                        offset = if (newScale <= MIN_ZOOM) {
                            Offset.Zero
                        } else {
                            clampOffset(
                                requestedOffset = proposedOffset,
                                currentScale = newScale
                            )
                        }
                    }
                }
        ) {
            // Das Bild wird skaliert und innerhalb des Dialogs verschoben.
            AsyncImage(
                model = photoFile,
                contentDescription = "Vergrößerte Pokémon-Karte".localized(),
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
                contentScale = ContentScale.Fit
            )

            // Bedienungshinweis
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 28.dp),
                color = Color.Black.copy(alpha = 0.7f),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = "Mit zwei Fingern zoomen · Mit einem Finger verschieben".localized(),
                    color = Color.White,
                    modifier = Modifier.padding(12.dp)
                )
            }

            // Zoom-Steuerung
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(
                        horizontal = 16.dp,
                        vertical = 28.dp
                    ),
                color = Color.Black.copy(alpha = 0.8f),
                shape = RoundedCornerShape(18.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ZoomControlButton(
                        text = "−".localized(),
                        enabled = scale > MIN_ZOOM,
                        onClick = {
                            changeZoom(1f / ZOOM_STEP)
                        }
                    )

                    Text(
                        text = "${(scale * 100).toInt()} %",
                        color = Color.White
                    )

                    ZoomControlButton(
                        text = "+".localized(),
                        enabled = scale < MAX_ZOOM,
                        onClick = {
                            changeZoom(ZOOM_STEP)
                        }
                    )

                    ZoomControlButton(
                        text = "Zurücksetzen".localized(),
                        enabled = scale != MIN_ZOOM ||
                                offset != Offset.Zero,
                        onClick = ::resetZoom
                    )

                    ZoomControlButton(
                        text = "Schließen".localized(),
                        enabled = true,
                        onClick = onDismiss
                    )
                }
            }
        }
    }
}

@Composable
private fun ZoomControlButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(
                enabled = enabled,
                onClick = onClick
            ),
        color = if (enabled) {
            Color.White.copy(alpha = 0.15f)
        } else {
            Color.White.copy(alpha = 0.05f)
        },
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(
            text = text,
            color = if (enabled) Color.White else Color.Gray,
            modifier = Modifier.padding(
                horizontal = 10.dp,
                vertical = 9.dp
            )
        )
    }
}
