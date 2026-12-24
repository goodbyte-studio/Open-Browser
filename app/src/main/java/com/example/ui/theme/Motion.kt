package com.example.ui.theme

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset

/**
 * Shared Chrome-inspired motion tokens: crisp, responsive springs with natural damping
 * so every overlay, toolbar state change, and tab interaction feels calm and fluid.
 */
object OpenBrowserMotion {
    const val QuickDurationMs = 160
    const val StandardDurationMs = 220

    fun <T> standardSpring() = spring<T>(
        dampingRatio = 0.86f,
        stiffness = 440f,
    )

    fun <T> snappySpring() = spring<T>(
        dampingRatio = 0.80f,
        stiffness = 560f,
    )

    fun <T> bouncyIconSpring() = spring<T>(
        dampingRatio = 0.58f,
        stiffness = 520f,
    )

    fun floatSpring() = spring<Float>(
        dampingRatio = 0.86f,
        stiffness = 440f,
    )

    fun dpSpring() = spring<Dp>(
        dampingRatio = 0.86f,
        stiffness = 460f,
    )

    fun colorSpring() = spring<Color>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 420f,
    )

    fun intOffsetSpring() = spring<IntOffset>(
        dampingRatio = 0.88f,
        stiffness = 440f,
    )

    // Tab Switcher: subtle scale-fade pop reminiscent of Chrome's tab grid
    val tabSwitcherEnter: EnterTransition =
        fadeIn(tween(190)) + scaleIn(
            initialScale = 0.94f,
            animationSpec = floatSpring(),
        )

    val tabSwitcherExit: ExitTransition =
        fadeOut(tween(150)) + scaleOut(
            targetScale = 0.95f,
            animationSpec = tween(150),
        )

    // Library & Settings screens: crisp horizontal glide with fade
    val subScreenEnter: EnterTransition =
        slideInHorizontally(
            initialOffsetX = { fullWidth -> fullWidth / 5 },
            animationSpec = intOffsetSpring(),
        ) + fadeIn(tween(180))

    val subScreenExit: ExitTransition =
        slideOutHorizontally(
            targetOffsetX = { fullWidth -> fullWidth / 6 },
            animationSpec = tween(160),
        ) + fadeOut(tween(140))

    // Chrome/Find bar vertical spring reveal
    val barEnter: EnterTransition =
        expandVertically(
            expandFrom = Alignment.Top,
            animationSpec = spring(dampingRatio = 0.86f, stiffness = 460f),
        ) + fadeIn(tween(150))

    val barExit: ExitTransition =
        shrinkVertically(
            shrinkTowards = Alignment.Top,
            animationSpec = tween(160),
        ) + fadeOut(tween(120))
}

/**
 * Applies a subtle tactile spring scale-down while [interactionSource] is pressed,
 * keeping ripples and touch targets untouched.
 */
@Composable
fun Modifier.pressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.95f,
): Modifier {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = OpenBrowserMotion.snappySpring(),
        label = "press_scale",
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
