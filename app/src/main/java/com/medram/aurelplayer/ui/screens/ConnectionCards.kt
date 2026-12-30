package com.medram.aurelplayer.ui.screens

import com.medram.aurelplayer.player.tvFocus
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.medram.aurelplayer.R
import com.medram.aurelplayer.core.ServerLocator
import com.medram.aurelplayer.player.AurelIcons
import com.medram.aurelplayer.ui.theme.Aurel

@Composable
internal fun ConnectionCard(
    title: String,
    detail: String,
    icon: ImageVector,
    online: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(Aurel.card).border(1.dp, Aurel.line, shape)
            .tvFocus().clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(46.dp).background(Aurel.accent.copy(alpha = .12f), RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Aurel.accent)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content), color = Aurel.muted)
        }
        if (online) Box(Modifier.size(9.dp).background(Aurel.ok, CircleShape))
    }
}

@Composable
internal fun ProfileRow(profiles: List<ServerLocator.Profile>, selected: String, onPick: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        profiles.forEach { profile ->
            val chosen = selected == profile.name
            Column(
                Modifier.width(92.dp).clip(RoundedCornerShape(16.dp))
                    .tvFocus().clickable(role = Role.Button) { onPick(profile.name) }.padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    Modifier.size(64.dp).clip(CircleShape).background(Aurel.card2)
                        .border(2.dp, if (chosen) Aurel.accent else Aurel.line2, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(profile.name.take(1).uppercase(), color = Aurel.accent, fontSize = 22.sp)
                    profile.image?.let {
                        AsyncImage(it, null, contentScale = ContentScale.Crop, modifier = Modifier.size(58.dp).clip(CircleShape))
                    }
                }
                Text(profile.name, style = MaterialTheme.typography.bodySmall, maxLines = 1,
                    color = if (chosen) Aurel.accent else Aurel.text, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** The polling secret stays on this player. The scanner only needs the public code and server ID. */
internal fun pairingBitmap(code: String, serverId: String): Bitmap {
    val payload = "aurel://pair/$code?server=$serverId"
    val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 600, 600)
    val pixels = IntArray(600 * 600) { i -> if (matrix[i % 600, i / 600]) Color.BLACK else Color.WHITE }
    return Bitmap.createBitmap(pixels, 600, 600, Bitmap.Config.ARGB_8888)
}

@Composable
internal fun PairingPanel(code: String, serverId: String, shown: Boolean = false, app: String? = null) {
    // [app] shows the request by itself and reads no picture.
    if (app == null) {
        val image = remember(code, serverId) { pairingBitmap(code, serverId).asImageBitmap() }
        Image(image, stringResource(R.string.login_qr), Modifier.size(226.dp).clip(RoundedCornerShape(16.dp)))
    }
    Text(code.chunked(3).joinToString("  "), style = MaterialTheme.typography.headlineLarge.copy(
        textDirection = TextDirection.Ltr, letterSpacing = 3.sp), color = Aurel.accent)
    Text(if (app != null) stringResource(R.string.pair_shown_app, app) else stringResource(if (shown) R.string.pair_shown else R.string.scan_pair), color = Aurel.muted, textAlign = TextAlign.Center)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(AurelIcons.Speed, null, tint = Aurel.accent, modifier = Modifier.size(18.dp))
        Text(stringResource(R.string.login_quick_waiting), style = MaterialTheme.typography.bodySmall)
    }
}
