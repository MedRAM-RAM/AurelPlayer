package dev.jdtech.jellyfin.setup.presentation.addserver

sealed interface AddServerEvent {
    data object Success : AddServerEvent

    /** Signed in with an Aurel link; go straight to the app. */
    data object LoggedIn : AddServerEvent
}
