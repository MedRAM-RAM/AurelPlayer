package com.medram.aurelplayer.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.PlayerFeatures
import com.medram.aurelplayer.core.Source
import com.medram.aurelplayer.core.source
import com.medram.aurelplayer.player.television

/** Account-wide choices outside the player, before a stream has been opened. */
@Composable
internal fun accountFeatures() =
    PlayerFeatures(television(), LocalContext.current.app.client.session?.source ?: Source.JELLYFIN, local = false)
