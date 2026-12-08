package com.tvsettings.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlinx.coroutines.delay
import kotlin.random.Random
import androidx.activity.compose.setContent

/** The wake effect: a short picture of a TV static, or a degauss ring, then it closes. Sits over the black screen. */
class SplashActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val effect = intent.getStringExtra("effect") ?: "static"
        setContent { Splash(effect) { finish() } }
    }
}

@Composable
fun Splash(effect: String, done: () -> Unit) {
    var frame by remember { mutableStateOf(0) }
    val ring = remember { Animatable(0f) }
    LaunchedEffect(effect) {
        if (effect == "degauss") {
            ring.animateTo(1f, tween(durationMillis = 1400))
        } else {
            repeat(30) {
                frame++
                delay(40)
            }
        }
        done()
    }
    Canvas(Modifier.fillMaxSize()) {
        if (effect == "degauss") {
            val radius = ring.value * size.maxDimension
            drawCircle(Color.Gray.copy(alpha = 1f - ring.value), radius = radius, center = center, style = Stroke(width = 6f))
        } else {
            val random = Random(frame)
            val cell = 8f
            var x = 0f
            while (x < size.width) {
                var y = 0f
                while (y < size.height) {
                    val g = random.nextInt(256)
                    drawRect(Color(g, g, g, 200), topLeft = Offset(x, y), size = Size(cell, cell))
                    y += cell
                }
                x += cell
            }
        }
    }
}
