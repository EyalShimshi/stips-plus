package io.github.eyalshimshi.betterstips.ui.search

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import io.github.eyalshimshi.betterstips.ui.theme.LocalAppSettings

/** The layout the app's screens share (v0.26), where Home's search bar and the search screen's field meet. */
val LocalSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

/** The open screen's own coming and going, as the app's navigation runs it (Home's and the search screen's). */
val LocalScreenVisibilityScope = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }

/** How long the search screen takes to unfold from Home's bar (#51, v0.26), and to fold back into it. Quick. */
const val SEARCH_MORPH_MS = 200

/** Material's emphasized decelerate curve, as the app's screen slides: most of the move happens at once. */
val SearchMorphEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

private val morphBounds = BoundsTransform { _, _ -> tween(SEARCH_MORPH_MS, easing = SearchMorphEasing) }

/**
 * Home's search bar and the search screen's field as one (#51, v0.26): opening search, the bar becomes the field while
 * the screen unfolds down from it, and closing it folds back. Only with Settings → Animations → "Opening search" on,
 * which "Less" keeps; elsewhere (no bar to meet) it does nothing.
 */
@Composable
fun Modifier.searchBarMorph(): Modifier {
    val shared = LocalSharedTransitionScope.current
    val screen = LocalScreenVisibilityScope.current
    if (shared == null || screen == null || !LocalAppSettings.current.motion.search) return this
    return with(shared) {
        this@searchBarMorph.sharedBounds(
            rememberSharedContentState(SEARCH_BAR_KEY),
            animatedVisibilityScope = screen,
            // The one coming is whole before the one going fades, so the bar is never see-through on the way.
            enter = fadeIn(tween(SEARCH_MORPH_MS / 2)),
            exit = fadeOut(tween(SEARCH_MORPH_MS / 2, delayMillis = SEARCH_MORPH_MS / 2)),
            boundsTransform = morphBounds,
            // The words are laid out again at each size on the way, not stretched.
            resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
        )
    }
}

private const val SEARCH_BAR_KEY = "search-bar"
