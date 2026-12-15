package com.novelvision.app.ui.common

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import java.io.File

/** A picture with a slow zoom and drift (the "Ken Burns" move), so a still feels alive. */
@Composable
fun KenBurnsImage(file: File, seed: Int, modifier: Modifier = Modifier, animate: Boolean = true) {
    val transition = rememberInfiniteTransition(label = "kenburns")
    val t by transition.animateFloat(
        initialValue = 0f,
        targetValue = if (animate) 1f else 0f,
        animationSpec = infiniteRepeatable(tween(18_000, easing = LinearEasing), RepeatMode.Reverse),
        label = "t"
    )
    val dirX = if (seed % 2 == 0) 1f else -1f
    val dirY = if ((seed / 2) % 2 == 0) 1f else -1f
    Box(modifier.clipToBounds()) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current).data(file).crossfade(true).build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val scale = 1.05f + 0.12f * t
                    scaleX = scale; scaleY = scale
                    translationX = dirX * 24f * t * density
                    translationY = dirY * 14f * t * density
                }
        )
    }
}

/** Colour placeholder while a picture is on its way, tinted by the scene's mood. */
@Composable
fun MoodBackdrop(mood: String?, modifier: Modifier = Modifier) {
    val (a, b) = when {
        mood == null -> Color(0xFF231F35) to Color(0xFF0E1726)
        "tense" in mood -> Color(0xFF3A1420) to Color(0xFF0C0C14)
        "cheerful" in mood -> Color(0xFF4A3A12) to Color(0xFF1A2E3A)
        "sad" in mood -> Color(0xFF1C2A44) to Color(0xFF0C1018)
        "angry" in mood -> Color(0xFF4A1A12) to Color(0xFF140B0B)
        "calm" in mood -> Color(0xFF173A34) to Color(0xFF0B1620)
        else -> Color(0xFF2E1F4A) to Color(0xFF0E1726)
    }
    val transition = rememberInfiniteTransition(label = "mood")
    val shift by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(6_000), RepeatMode.Reverse), label = "shift")
    Box(
        modifier
            .fillMaxSize()
            .background(Brush.linearGradient(listOf(a, b), start = androidx.compose.ui.geometry.Offset(0f, shift * 400f)))
    )
}
