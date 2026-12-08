package com.tvsettings.app

import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/**
 * A box of limited height that scrolls by itself. It is one focus stop: Up and Down move its content until its ends,
 * then focus leaves it. So focus never scrolls the page.
 */
@Composable
fun ScrollBox(maxHeight: Dp, content: @Composable () -> Unit) {
    val scroll = rememberScrollState()
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val scope = rememberCoroutineScope()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .heightIn(max = maxHeight)
            .focusFrame(focused, RoundedCornerShape(8.dp), idle = Oled.row)
            .focusable(interactionSource = interaction)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val step = when (e.key) {
                    Key.DirectionDown -> 60f
                    Key.DirectionUp -> -60f
                    else -> return@onPreviewKeyEvent false
                }
                val canMove = if (step > 0) scroll.value < scroll.maxValue else scroll.value > 0
                if (canMove) scope.launch { scroll.scrollBy(step) }
                canMove
            }
            .verticalScroll(scroll)
            .padding(8.dp),
    ) {
        content()
    }
}

/** The log, newest first, in a scrolling box. */
@Composable
fun LogPanel(lines: List<String>, emptyText: String) {
    ScrollBox(maxHeight = 160.dp) {
        LogText(if (lines.isEmpty()) emptyText else lines.joinToString("\n"))
    }
}

/** Diagnostic rows in a scrolling box. */
@Composable
fun DiagBox(rows: List<Pair<String, String>>) {
    ScrollBox(maxHeight = 200.dp) {
        rows.forEach { (label, value) ->
            Text(label, color = Oled.textPrimary, fontSize = 11.sp, lineHeight = 13.sp)
            LogText(value)
            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}

@Composable
private fun LogText(text: String) {
    Text(text, color = Oled.textSecondary, fontFamily = FontFamily.Monospace, fontSize = 9.sp, lineHeight = 11.sp)
}
