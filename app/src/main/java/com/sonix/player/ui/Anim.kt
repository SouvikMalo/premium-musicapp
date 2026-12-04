package com.sonix.player.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp

/**
 * A click that squeezes the element a little while your finger is down and springs back
 * when you let go. Put it FIRST in the modifier chain so the whole element shrinks.
 */
fun Modifier.pressClickable(
    enabled: Boolean = true,
    pressedScale: Float = 0.95f,
    onClick: () -> Unit
): Modifier = composed {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "pressScale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactions,
            indication = null,
            enabled = enabled,
            onClick = onClick
        )
}

/** Play and pause icons that shrink away and pop back instead of swapping instantly. */
@Composable
fun PlayPauseIcon(isPlaying: Boolean, tint: Color, size: Dp) {
    AnimatedContent(
        targetState = isPlaying,
        transitionSpec = {
            (fadeIn(tween(180, delayMillis = 60)) +
                scaleIn(animationSpec = tween(180, delayMillis = 60), initialScale = 0.6f))
                .togetherWith(
                    fadeOut(tween(100)) +
                        scaleOut(animationSpec = tween(100), targetScale = 0.6f)
                )
        },
        label = "playPause"
    ) { playing ->
        Icon(
            imageVector = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            contentDescription = if (playing) "Pause" else "Play",
            tint = tint,
            modifier = Modifier.size(size)
        )
    }
}

/**
 * Shared "slide" progress for the Home filter chips (All, Music, Albums ...).
 * progress goes 0 -> 1 when the filter changes; direction is +1 (new content comes from the
 * right) or -1 (from the left).
 */
@Stable
class SectionSlide {
    val progress = Animatable(1f)
    var direction: Int = 1
}

val LocalSectionSlide = compositionLocalOf<SectionSlide?> { null }

/** Slides the item in from the side while a filter change is running. No fading. */
private fun Modifier.sectionSlide(slide: SectionSlide?): Modifier =
    if (slide == null) this else graphicsLayer {
        val p = slide.progress.value
        if (p < 1f) translationX = slide.direction * (1f - p) * size.width * 0.5f
    }

/**
 * List items. When the list changes, items slide sideways (filter switch) or move smoothly
 * to their new place (a song moving in Recent). They no longer fade.
 */
fun LazyListScope.animatedItem(
    key: Any,
    slide: Boolean = true,
    content: @Composable LazyItemScope.() -> Unit
) {
    item(key = key) {
        val s = if (slide) LocalSectionSlide.current else null
        Box(Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null).sectionSlide(s)) { content() }
    }
}

fun <T> LazyListScope.animatedItems(
    list: List<T>,
    key: (T) -> Any,
    slide: Boolean = true,
    content: @Composable LazyItemScope.(T) -> Unit
) {
    items(list, key = key) { value ->
        val s = if (slide) LocalSectionSlide.current else null
        Box(Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null).sectionSlide(s)) { content(value) }
    }
}
