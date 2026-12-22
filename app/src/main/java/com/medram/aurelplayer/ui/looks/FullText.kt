package com.medram.aurelplayer.ui.looks

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.theme.Aurel
import kotlinx.coroutines.launch

/** The whole story on a plain sheet. Up and Down scroll it, OK or Back closes it. */
@Composable
internal fun FullText(text: String, onDismiss: () -> Unit) {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.padding(24.dp).widthIn(max = 640.dp).heightIn(max = 440.dp).background(Aurel.card2, RoundedCornerShape(18.dp))
                .tvFocus(initial = true, ring = false)
                .remote(
                    onMove = { move ->
                        when (move) {
                            Move.DOWN -> scope.launch { scroll.animateScrollBy(160f) }
                            Move.UP -> scope.launch { scroll.animateScrollBy(-160f) }
                            else -> Unit
                        }
                        true
                    },
                    onOk = onDismiss,
                ).focusable().verticalScroll(scroll).padding(28.dp),
        ) { Text(text, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, lineHeight = 32.sp, textDirection = TextDirection.Content), color = Aurel.text) }
    }
}
