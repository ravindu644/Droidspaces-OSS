package com.droidspaces.app.util

import androidx.compose.animation.core.InfiniteRepeatableSpec
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween

/** The one timing Material's motion scheme lacks. Everything else takes its spec from `MaterialTheme.motionScheme`. */
object AnimationUtils {
    /** The log button's slow blink while its container changes. */
    fun blinkSpec(): InfiniteRepeatableSpec<Float> = infiniteRepeatable(tween(700), RepeatMode.Reverse)
}
