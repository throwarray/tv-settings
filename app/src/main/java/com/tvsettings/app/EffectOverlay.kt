package com.tvsettings.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import kotlin.random.Random

/**
 * The static, drawn as a window from the accessibility service over whatever is on screen. It is transparent
 * throughout, fades out through transparency, and has scanlines built in. No activity and no focus.
 */
class EffectOverlay(private val context: Context) {
    private val manager = context.getSystemService(WindowManager::class.java)
    private var view: View? = null

    fun show() {
        if (view != null) return
        val started = SystemClock.uptimeMillis()
        val v = object : View(context) {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

            override fun onDraw(canvas: Canvas) {
                val t = ((SystemClock.uptimeMillis() - started).toFloat() / DURATION_MS).coerceIn(0f, 1f)
                val fade = 1f - t
                val random = Random(SystemClock.uptimeMillis() xor started)
                val cell = 10f
                paint.style = Paint.Style.FILL
                var x = 0f
                while (x < width) {
                    var y = 0f
                    while (y < height) {
                        val g = random.nextInt(256)
                        paint.color = Color.argb((190 * fade).toInt().coerceIn(0, 255), g, g, g)
                        canvas.drawRect(x, y, x + cell, y + cell, paint)
                        y += cell
                    }
                    x += cell
                }
                // scanlines, always
                paint.color = Color.argb((110 * fade).toInt().coerceIn(0, 255), 0, 0, 0)
                var line = 0f
                while (line < height) {
                    canvas.drawRect(0f, line, width.toFloat(), line + 2f, paint)
                    line += 4f
                }
                if (t < 1f) postInvalidateDelayed(FRAME_MS) else close()
            }

            private fun close() {
                runCatching { manager.removeView(this) }
                view = null
            }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_FULLSCREEN,
            PixelFormat.TRANSLUCENT,
        )
        runCatching { manager.addView(v, params) }
            .onSuccess { view = v }
            .onFailure { AppLog.d("wake", "static window refused: " + it.javaClass.simpleName) }
    }

    private companion object {
        const val DURATION_MS = 2600L
        const val FRAME_MS = 33L
    }
}
