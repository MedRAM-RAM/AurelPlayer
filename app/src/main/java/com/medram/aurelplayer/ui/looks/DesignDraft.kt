package com.medram.aurelplayer.ui.looks

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.*
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.BackStack
import com.medram.aurelplayer.ui.LocalFoot
import kotlinx.coroutines.launch

// Save only design fields. Searches and playback preferences can change while editing.
private fun UiSettings.design() = UiSettings(look, playerLook, face = face, player = player, app = app)
private val designSaver = listSaver<UiSettings, String>(
    save = { listOf(it.look.name, it.playerLook?.name.orEmpty(), it.face?.name.orEmpty(), it.player?.encode().orEmpty(), it.app.encode()) },
    restore = { fields ->
        UiSettings(
            Look.entries.find { it.name == fields[0] } ?: Look.WALL,
            Look.entries.find { it.name == fields[1] },
            face = Face.entries.find { it.name == fields[2] },
            player = fields[3].takeIf(String::isNotEmpty)?.let(PlayerParts::decode),
            app = AppParts.decode(fields[4]),
        )
    },
)

@Composable
internal fun DesignDraft(
    title: Int, onBack: (() -> Unit)?, stack: BackStack?,
    content: @Composable (UiSettings, ((UiSettings) -> UiSettings) -> Unit) -> Unit,
) {
    val ctx = LocalContext.current
    val saved by ctx.app.ui.collectAsState()
    var draft by rememberSaveable(stateSaver = designSaver) { mutableStateOf(saved.design()) }
    var leaving by remember { mutableStateOf<(() -> Unit)?>(null) }
    var writing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val dirty = saved.applyDesign(title, draft) != saved
    fun exit(action: () -> Unit) {
        stack?.beforeTab = null
        action()
    }
    fun apply() {
        if (writing || !dirty) return
        writing = true
        val next = draft
        val write = ctx.app.saveDesign { current -> current.applyDesign(title, next) }
        scope.launch {
            try {
                write.await()
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    Toast.makeText(ctx, R.string.design_applied, Toast.LENGTH_SHORT).show()
                }
                leaving?.let { leaving = null; exit(it) }
            } finally { writing = false }
        }
    }
    DisposableEffect(stack, dirty) {
        val guard: (() -> Unit) -> Unit = { leaving = it }
        if (dirty) stack?.beforeTab = guard
        onDispose { if (stack?.beforeTab === guard) stack.beforeTab = null }
    }
    val back = onBack?.let { action -> { if (dirty) leaving = action else action() } }
    BackHandler(dirty) { leaving = onBack ?: {} }
    Column(Modifier.fillMaxSize().padding(bottom = LocalFoot.current)) {
        PageHeading(stringResource(title), back)
        Box(Modifier.weight(1f)) { content(draft) { if (leaving == null) draft = it(draft) } }
        Button(
            onClick = ::apply, enabled = dirty && !writing,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp).widthIn(max = 480.dp)
                .fillMaxWidth().align(androidx.compose.ui.Alignment.CenterHorizontally).heightIn(min = 48.dp).tvFocus(),
        ) { Text(stringResource(R.string.design_apply)) }
    }
    leaving?.let { action ->
        PlateDialog({ leaving = null }) {
            Plate(stringResource(R.string.design_ask)) {
                Entry(stringResource(R.string.design_apply), initial = true, ready = !writing, onClick = ::apply)
                Entry(stringResource(R.string.design_discard), ready = !writing) {
                    draft = saved.design()
                    leaving = null
                    exit(action)
                }
                Entry(stringResource(R.string.design_keep), ready = !writing) { leaving = null }
            }
        }
    }
}

internal fun UiSettings.applyDesign(title: Int, next: UiSettings): UiSettings = when (title) {
    R.string.set_player_look -> copy(player = next.player, playerLook = next.playerLook)
    R.string.set_bar, R.string.set_places -> copy(app = app.withBar(next.app))
    R.string.set_title_design -> copy(app = app.copy(details = next.app.details))
    R.string.set_libraries -> copy(app = app.withLibraries(next.app))
    R.string.set_look -> copy(app = app.withPages(next.app), look = next.look, face = next.face)
    else -> error("Unknown design editor $title")
}
