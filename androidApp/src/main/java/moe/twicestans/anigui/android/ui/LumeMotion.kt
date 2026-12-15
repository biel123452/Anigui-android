package moe.twicestans.anigui.android.ui

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

// Compose applies the system animation duration scale to these animations.
internal val LocalLumeMotion = staticCompositionLocalOf { true }
// Material 3 Expressive fast spatial and fast effects spring values.
internal fun <T> lumeSpatial(enabled: Boolean): FiniteAnimationSpec<T> =
    if (enabled) spring(dampingRatio = .6f, stiffness = 800f) else snap()
internal fun <T> lumeEffects(enabled: Boolean): FiniteAnimationSpec<T> =
    if (enabled) spring(dampingRatio = 1f, stiffness = 3800f) else snap()

@Composable
internal fun Modifier.lumePress(interaction: InteractionSource): Modifier {
    val enabled = LocalLumeMotion.current
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (enabled && pressed) .97f else 1f,
        animationSpec = lumeSpatial(enabled),
        label = "lume-press"
    )
    return graphicsLayer { scaleX = scale; scaleY = scale }
}
