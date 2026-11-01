package app.aerie.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.aerie.ui.common.AerieColors
import app.aerie.app.AerieServices
import app.aerie.sync.application.SyncException
import app.aerie.ui.common.primaryModifierLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The save shortcut (⌘S on macOS, Ctrl+S elsewhere; in a terminal on Windows Ctrl+Shift+S, as Ctrl+S belongs to the
 * program): pushes the state to the sync repository off the UI thread, with a short message for every window to show.
 */
class SyncPusher(private val services: AerieServices) {
    private val state = MutableStateFlow<Message?>(null)
    val message: StateFlow<Message?> = state.asStateFlow()
    private var clear: Job? = null

    /** What to show: [text], and whether it is still [working] on it or it went [wrong]. */
    data class Message(val text: String, val working: Boolean = false, val wrong: Boolean = false)

    fun push() {
        val settings = services.syncStore.settings.value
        if (!settings.connected) {
            show(Message("Set up sync first: Settings › Sync (${primaryModifierLabel},)", wrong = true))
            return
        }
        if (services.pushState.pushing.value) return
        clear?.cancel()
        state.value = Message("Pushing to the sync repository…", working = true)
        services.scope.launch(Dispatchers.IO) {
            val done = try {
                val pushed = services.pushState()
                Message("Pushed: ${pushed.files} files, ${pushed.bytes / 1024 + 1} KB, encrypted")
            } catch (e: SyncException) {
                Message(e.message ?: "Sync failed", wrong = true)
            } catch (e: Exception) {
                Message("Sync failed: ${e.message ?: e.javaClass.simpleName}", wrong = true)
            }
            show(done)
        }
    }

    private fun show(message: Message) {
        clear?.cancel()
        state.value = message
        clear = services.scope.launch {
            delay(if (message.wrong) 8_000 else 4_000)
            if (state.value == message) state.value = null
        }
    }
}

/** The push's progress or outcome, at the bottom of the window. */
@Composable
fun SyncToast(message: SyncPusher.Message) {
    Box(Modifier.fillMaxSize().padding(bottom = 28.dp), contentAlignment = Alignment.BottomCenter) {
        val color = when {
            message.wrong -> AerieColors.error
            message.working -> AerieColors.accent
            else -> AerieColors.working
        }
        Row(
            Modifier.clip(RoundedCornerShape(8.dp)).background(AerieColors.boardHeader)
                .border(1.dp, color.copy(alpha = 0.7f), RoundedCornerShape(8.dp)).padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BasicText(if (message.wrong) "⚠" else if (message.working) "⟳" else "✓", style = TextStyle(color = color, fontSize = 13.sp))
            BasicText(message.text, style = TextStyle(color = AerieColors.text, fontSize = 13.sp))
        }
    }
}

/** The save shortcut's action in this window (null where sync is not offered). */
val LocalSyncPush = staticCompositionLocalOf<(() -> Unit)?> { null }
