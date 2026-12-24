package com.example.ui.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.R

/**
 * Pure visual vector mouse cursor overlaid on the browser viewport.
 * Does NOT consume or block any touch/scroll/pinch-to-zoom events.
 */
@Composable
fun VirtualCursorOverlay(
    xFraction: Float,
    yFraction: Float,
    clickPulse: Long,
    modifier: Modifier = Modifier,
) {
    val pulseProgress = remember { Animatable(1f) }
    val ringColor = MaterialTheme.colorScheme.primary

    LaunchedEffect(clickPulse) {
        if (clickPulse > 0L) {
            pulseProgress.snapTo(0f)
            pulseProgress.animateTo(1f, animationSpec = tween(durationMillis = 280))
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .testTag("virtual_cursor_overlay"),
    ) {
        val cx = (xFraction.coerceIn(0f, 1f)) * size.width
        val cy = (yFraction.coerceIn(0f, 1f)) * size.height

        val p = pulseProgress.value
        if (p < 1f) {
            drawCircle(
                color = ringColor.copy(alpha = (1f - p) * 0.65f),
                radius = (8.dp.toPx() + 20.dp.toPx() * p),
                center = Offset(cx, cy),
                style = Stroke(width = 2.dp.toPx()),
            )
        }

        val s = 1.dp.toPx()
        val arrowPath = Path().apply {
            moveTo(cx, cy)
            lineTo(cx, cy + 19f * s)
            lineTo(cx + 5.2f * s, cy + 14.5f * s)
            lineTo(cx + 9.2f * s, cy + 21.5f * s)
            lineTo(cx + 12.2f * s, cy + 19.9f * s)
            lineTo(cx + 8.3f * s, cy + 13.0f * s)
            lineTo(cx + 14.5f * s, cy + 13.0f * s)
            close()
        }
        // Subtle drop halo for contrast over both dark and light web pages
        drawPath(
            path = arrowPath,
            color = Color.Black.copy(alpha = 0.28f),
            style = Stroke(width = 3.2.dp.toPx()),
        )
        drawPath(
            path = arrowPath,
            color = Color.White,
        )
        drawPath(
            path = arrowPath,
            color = Color(0xFF1F2429),
            style = Stroke(width = 1.25.dp.toPx()),
        )
    }
}

@Composable
fun VirtualTrackpadPanel(
    dockOnLeft: Boolean,
    onMoveCursor: (dxFraction: Float, dyFraction: Float) -> Unit,
    onLeftClick: () -> Unit,
    onRightClick: () -> Unit,
    onScroll: (deltaY: Float) -> Unit,
    onSwapSide: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollCd = stringResource(R.string.desktop_trackpad_scroll_cd)
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
        tonalElevation = 6.dp,
        shadowElevation = 10.dp,
        modifier = modifier
            .width(236.dp)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f),
                shape = RoundedCornerShape(20.dp),
            )
            .testTag("virtual_trackpad_panel"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Compact header bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Mouse,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .size(16.dp),
                )
                Text(
                    text = stringResource(R.string.desktop_trackpad_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 6.dp),
                )
                IconButton(
                    onClick = onSwapSide,
                    modifier = Modifier.testTag("virtual_trackpad_swap_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SwapHoriz,
                        contentDescription = stringResource(R.string.desktop_trackpad_swap_cd),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("virtual_trackpad_close_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.desktop_trackpad_close_cd),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            // Touchpad surface + thin vertical scroll strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val scrollStrip: @Composable () -> Unit = {
                    Box(
                        modifier = Modifier
                            .width(48.dp)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.8f))
                            .semantics { contentDescription = scrollCd }
                            .pointerInput(Unit) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    onScroll(-dragAmount.y * 1.4f)
                                }
                            }
                            .testTag("virtual_trackpad_scroll_strip"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.UnfoldMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                val touchArea: @Composable () -> Unit = {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.88f))
                            .border(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(14.dp),
                            )
                            .pointerInput(Unit) {
                                detectTapGestures(onTap = { onLeftClick() })
                            }
                            .pointerInput(Unit) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    val sensitivity = 1.35f
                                    onMoveCursor(
                                        (dragAmount.x / size.width.coerceAtLeast(1)) * sensitivity,
                                        (dragAmount.y / size.height.coerceAtLeast(1)) * sensitivity,
                                    )
                                }
                            }
                            .testTag("virtual_trackpad_surface"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.desktop_trackpad_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.68f),
                        )
                    }
                }

                if (dockOnLeft) {
                    touchArea()
                    scrollStrip()
                } else {
                    scrollStrip()
                    touchArea()
                }
            }

            // Left / Right mouse buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Surface(
                    onClick = onLeftClick,
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("virtual_trackpad_left_click"),
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.desktop_trackpad_left_click),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
                Surface(
                    onClick = onRightClick,
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("virtual_trackpad_right_click"),
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.desktop_trackpad_right_click),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        }
    }
}
