package com.medram.aurelplayer.core

import java.util.UUID

/** A signed-in account. [token] is [AurelLink.PLACEHOLDER_TOKEN] for an Aurel link. */
data class Session(
    val serverUrl: String,
    val serverName: String,
    val userId: UUID,
    val userName: String,
    val token: String,
) {
    val isAurelLink: Boolean get() = token == AurelLink.PLACEHOLDER_TOKEN

    /** Server address safe to show on screen. */
    val displayAddress: String get() = if (isAurelLink) AurelLink.masked(serverUrl) else serverUrl
}
