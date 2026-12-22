package com.medram.aurelplayer

import android.widget.Toast
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.PartyNews
import com.medram.aurelplayer.core.Together
import com.medram.aurelplayer.core.Turn
import com.medram.aurelplayer.ui.looks.attempt
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** How many episodes a group finds ready after the one it starts with. */
private const val AHEAD = 60

/** Joins the group to this device's screen: what the group watches opens here, and what is started here is started for the group. */
class Gathering(private val app: AurelApp, private val together: Together, private val scope: CoroutineScope) {
    fun start() {
        scope.launch {
            combine(app.receiver.shown, together.party, together.programme, together.aside) { shown, party, programme, aside ->
                programme?.now.takeIf { shown && party != null && !aside }
            }.distinctUntilChanged().collectLatest { if (it != null) open(it) }
        }
        scope.launch { together.news.collect(::tell) }
    }

    private suspend fun open(turn: Turn) {
        // A player that is open hears the group by itself.
        if (PlayerActivity.live?.get()?.isFinishing == false) return
        val from = app.receiver.screen ?: return
        if (attempt { from.startActivity(PlayerActivity.intent(from, app.client.item(turn.item))) }) return
        say(app.getString(R.string.menu_failed))
        together.stepAside()
    }

    /** Starts [item] for everyone in the group. False without a group: then the title is this device's own business. */
    fun play(item: Item, positionMs: Long = item.positionMs, queue: List<UUID> = emptyList()): Boolean {
        if (together.party.value == null) return false
        scope.launch {
            var taken = true
            val sent = attempt { taken = begin(item, positionMs, queue) }
            if (!sent) say(app.getString(R.string.menu_failed)) else if (!taken) say(app.getString(R.string.together_refused))
        }
        return true
    }

    /** Opens a group that goes on with [item] from [positionMs]. */
    suspend fun open(name: String, item: Item?, positionMs: Long, queue: List<UUID>) {
        together.open(name)
        if (item != null) play(item, positionMs, queue)
    }

    private suspend fun begin(item: Item, positionMs: Long, queue: List<UUID>): Boolean {
        val ids = queue.takeIf { item.id in it } ?: (listOf(item.id) + app.client.following(item, AHEAD).map { it.id })
        return together.play(ids, ids.indexOf(item.id), positionMs)
    }

    private fun tell(news: PartyNews) = when (news) {
        is PartyNews.Came -> say(app.getString(R.string.together_came, isolated(news.name)))
        is PartyNews.Went -> say(app.getString(R.string.together_went, isolated(news.name)))
        PartyNews.Over -> say(app.getString(R.string.together_over))
        PartyNews.Refused -> say(app.getString(R.string.together_unseen))
        PartyNews.Unheard -> say(app.getString(R.string.together_unheard))
        PartyNews.Back -> Unit
    }

    private fun isolated(name: String) = "\u2068$name\u2069"

    private fun say(text: String) = Toast.makeText(app, text, Toast.LENGTH_SHORT).show()
}
