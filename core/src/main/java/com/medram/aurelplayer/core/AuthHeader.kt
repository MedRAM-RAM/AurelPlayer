package com.medram.aurelplayer.core

import org.jellyfin.sdk.api.client.util.AuthorizationHeaderBuilder

/** `Authorization` header for requests the SDK does not make itself (video, images). */
object AuthHeader {
    const val NAME = "Authorization"

    fun build(clientName: String, clientVersion: String, deviceId: String, deviceName: String, token: String?): String =
        AuthorizationHeaderBuilder.buildHeader(clientName, clientVersion, deviceId, deviceName, token)
}
