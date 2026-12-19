package dev.jdtech.jellyfin.presentation.theme

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import dev.jdtech.jellyfin.core.presentation.theme.Spacings

@Composable
fun FindroidTheme(
    darkTheme: Boolean? = true,
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    // One Aurel look in every mode; no dynamic color so Material's default purple never leaks in.
    val colorScheme = aurelScheme

    MaterialTheme(colorScheme = colorScheme, shapes = shapes) {
        CompositionLocalProvider(
            LocalContentColor provides contentColorFor(MaterialTheme.colorScheme.background),
            LocalSpacings provides Spacings,
        ) {
            content()
        }
    }
}
