package com.medram.aurelplayer

import com.medram.aurelplayer.core.Addresses
import com.medram.aurelplayer.core.JellyfinClient.Welcome
import com.medram.aurelplayer.core.Refusal
import com.medram.aurelplayer.core.Refused
import com.medram.aurelplayer.core.Session
import com.medram.aurelplayer.core.Yts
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

    /** The sign-in page goes straight to the library of this server on this device. */
    val joiningHere = MutableStateFlow<ServerHere.Server?>(null)

    /** A server app on this device ([pkg], Aurel Server when it does not say) sent its owner here. Whoever is signed in there already just goes on. */
    fun joinHere(pkg: String? = null) {
        val server = ServerHere.Server.entries.firstOrNull { it.pkg == pkg } ?: ServerHere.Server.AUREL
        val now = app.client.session
        if (now != null && now.isAurelLink && Addresses.isLoopback(Addresses.host(now.serverUrl)) && Yts.isLink(now.serverUrl) == (server == ServerHere.Server.YTSTOR)) return
        joiningHere.value = server
        choosing.value = true
    }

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

    /**
     * Whoever came in with somebody else's account goes on as [name], a person of their own on that server. The other
     * account is forgotten here, so neither sees what the other watches.
     */
    suspend fun goOnAs(name: String): Session {
        val shared = app.client.session ?: throw Refused(Refusal.SIGNED_OUT)
        val link = app.aurel.person(name)
        PlayerActivity.live?.get()?.finish()
        app.casting.end()
        app.elsewhere.leave()
        val own = try {
            app.client.linkLogin(link, shared.serverId)
        } catch (e: Exception) {
            app.client.use(shared)
            throw e
        }
        ScreenCache.clear()
        welcome(own)
        settings.forget(shared)
        app.client.end(shared)
        return own
    }

    /** Ends what goes on here for the account in use, which stays on this device. */
    suspend fun leave() {
        PlayerActivity.live?.get()?.finish()
        if (app.together.party.value != null) attempt { app.together.leave() }
        app.casting.end()
        app.elsewhere.leave()
        ScreenCache.clear()
        settings.leaveSession()
        app.client.use(null)
    }

    suspend fun signOut() {
        PlayerActivity.live?.get()?.finish()
        app.casting.end()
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
