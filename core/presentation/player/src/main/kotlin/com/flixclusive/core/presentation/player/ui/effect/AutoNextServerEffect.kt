package com.flixclusive.core.presentation.player.ui.effect

import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.media3.common.Player
import androidx.media3.common.listen
import androidx.media3.common.util.UnstableApi
import com.flixclusive.core.presentation.player.AppPlayer
import com.flixclusive.core.presentation.player.R
import com.flixclusive.core.presentation.player.extensions.getDisplayMessage
import com.flixclusive.core.presentation.player.extensions.isLiveError
import com.flixclusive.core.presentation.player.extensions.isNetworkException
import com.flixclusive.core.presentation.player.model.track.PlayerServer
import com.flixclusive.core.presentation.player.ui.state.PlayerSnackbarState

@OptIn(UnstableApi::class)
@Composable
fun AutoNextServerEffect(
    key: () -> String,
    currentServer: () -> String?,
    availableServers: () -> List<PlayerServer>,
    isOnline: () -> Boolean,
    onServerChange: (String) -> Unit,
    onServerFail: (String) -> Unit,
    player: AppPlayer,
    snackbarState: PlayerSnackbarState
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val latestCurrentServer by rememberUpdatedState(currentServer)
    val latestAvailableServers by rememberUpdatedState(availableServers)
    val latestIsOnline by rememberUpdatedState(isOnline)
    val latestOnServerChange by rememberUpdatedState(onServerChange)
    val latestOnServerFail by rememberUpdatedState(onServerFail)

    LaunchedEffect(player, key()) {
        val failedServers = mutableSetOf<String>()

        player.listen { events ->
            if (!events.contains(Player.EVENT_PLAYER_ERROR)) return@listen

            val error = player.playerError ?: return@listen
            if (error.isLiveError()) return@listen // Will be handled by [AppPlayer] itself

            val message = error.getDisplayMessage().asString(context)
            snackbarState.showError("ERR [${error.errorCode}]: $message")

            if (error.isNetworkException() && !latestIsOnline()) return@listen

            val failedServer = latestCurrentServer() ?: return@listen
            failedServers += failedServer
            latestOnServerFail(failedServer)

            val servers = latestAvailableServers()
            val nextIndex = servers.getNextAvailableServerIndex(
                currentServer = failedServer,
                failedServers = failedServers
            )

            if (nextIndex == null) {
                pause()
                snackbarState.showMessage(resources.getString(R.string.all_servers_failed))
                return@listen
            }

            snackbarState.showMessage(resources.getString(R.string.switched_to_server, nextIndex))
            latestOnServerChange(servers[nextIndex].url)
        }
    }
}

private fun List<PlayerServer>.getNextAvailableServerIndex(
    currentServer: String,
    failedServers: Set<String>,
): Int? {
    val currentIndex = indexOfFirst { it.url == currentServer }

    return (1..size)
        .map { offset -> (currentIndex + offset).mod(size) }
        .firstOrNull { index -> this[index].url !in failedServers && !this[index].isDead }
}
