package com.medram.aurelplayer

import com.medram.aurelplayer.core.JellyfinClient.Welcome
import com.medram.aurelplayer.core.Session
import com.medram.aurelplayer.player.isTelevision
import com.medram.aurelplayer.ui.looks.attempt
import com.medram.aurelplayer.ui.screens.ScreenCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.runBlocking

/** The people who share this device, and the way from one to another. */
class Accounts(private val app: AurelApp, scope: CoroutineScope) {
    private val settings = app.settings

    // Known before the first screen draws, like the look.
    val all: StateFlow<List<Session>> = settings.accounts.stateIn(scope, SharingStarted.Eagerly, runBlocking { settings.accounts.first() })
    val asksWho: StateFlow<Boolean?> = settings.asksWho.stateIn(scope, SharingStarted.Eagerly, runBlocking { settings.asksWho.first() })

    /** The page that asks who is watching stands before everything else. A television is shared more often than a phone. */
    val choosing = MutableStateFlow(all.value.size > 1 && (asksWho.value ?: app.isTelevision()))

    /** Goes on as [account]. When the server turns it away, nobody is signed in afterwards. */
    suspend fun enter(account: Session): Welcome {
        if (app.client.session?.isSameAccount(account) == true) {
            choosing.value = false
            return Welcome.WELCOME
        }
        leave()
        app.client.use(account)
        val answer = app.client.welcome()
        if (answer == Welcome.REFUSED) app.client.use(null) else welcome(app.client.session ?: account)
        return answer
    }

    /** Goes on as someone who has just signed in. */
    suspend fun welcome(session: Session) {
        app.client.use(session)
        settings.saveSession(session)
        choosing.value = false
    }

    /** Ends what goes on here for the account in use, which stays on this device. */
    suspend fun leave() {
        PlayerActivity.live?.get()?.finish()
        if (app.together.party.value != null) attempt { app.together.leave() }
        app.elsewhere.leave()
        ScreenCache.clear()
        settings.leaveSession()
        app.client.use(null)
    }

    suspend fun signOut() {
        PlayerActivity.live?.get()?.finish()
        app.elsewhere.leave()
        app.client.logout()
        ScreenCache.clear()
        settings.clearSession()
        choosing.value = false
    }

    /** Signs [account] out here and on its server. */
    suspend fun remove(account: Session) {
        if (app.client.session?.isSameAccount(account) == true) return signOut()
        app.client.end(account)
        settings.forget(account)
    }
}
