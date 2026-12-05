package com.dataespresso.squarechess

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Who is playing: everyone who plays on this device, each with their own games, puzzles, buddy and
 * settings, offline or signed in to their own account. Switching starts the app again for them.
 */
@Composable fun PlayersScreen(onSwitch: (String) -> Unit, onExit: () -> Unit, onAccount: () -> Unit) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    var players by remember { mutableStateOf(Players.all(context)) }
    val activeId = remember { Players.activeId(context) }
    var adding by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Player?>(null) }
    var removing by remember { mutableStateOf<Player?>(null) }
    Column(Modifier.pageWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TextButton(onClick = onExit, contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.home_back)) }
        Text(stringResource(R.string.players_title), fontFamily = FontFamily.Serif, fontSize = 30.sp, modifier = Modifier.semantics { heading() })
        Text(stringResource(R.string.players_help), fontSize = 14.sp, color = palette.muted)
        players.forEach { player ->
            val active = player.id == activeId
            val online = if (ONLINE) Players.username(context, player.id) else null
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).card(palette).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(playerName(player), fontSize = 18.sp, fontWeight = FontWeight.Medium)
                        Text(when {
                            online != null -> stringResource(R.string.player_online, online)
                            else -> stringResource(R.string.player_offline)
                        }, fontSize = 13.sp, color = palette.muted)
                    }
                    if (active) Text(stringResource(R.string.player_playing_now), fontSize = 13.sp, color = palette.accent, fontWeight = FontWeight.Medium)
                    else Button(onClick = { onSwitch(player.id) }) { Text(stringResource(R.string.player_switch)) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { renaming = player }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text(stringResource(R.string.player_rename)) }
                    if (active && ONLINE) TextButton(onClick = onAccount, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text(stringResource(if (online != null) R.string.player_account else R.string.player_sign_in))
                    }
                    if (!active && player.id.isNotEmpty()) TextButton(onClick = { removing = player }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text(stringResource(R.string.player_remove))
                    }
                }
            }
        }
        OutlinedButton(onClick = { adding = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.player_add)) }
    }
    if (adding) NameDialog(stringResource(R.string.player_add), "", onDismiss = { adding = false }) { name ->
        Players.add(context, name); players = Players.all(context); adding = false
    }
    renaming?.let { player ->
        NameDialog(stringResource(R.string.player_rename), player.name, onDismiss = { renaming = null }) { name ->
            Players.rename(context, player.id, name); players = Players.all(context); renaming = null
        }
    }
    removing?.let { player ->
        AppAlertDialog(onDismissRequest = { removing = null }, title = { Text(stringResource(R.string.player_remove_title, playerName(player))) },
            text = { Text(stringResource(R.string.player_remove_text)) },
            confirmButton = { TextButton(onClick = { Players.remove(context, player.id); players = Players.all(context); removing = null }) { Text(stringResource(R.string.player_remove)) } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(stringResource(R.string.cancel)) } })
    }
}

@Composable private fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AppAlertDialog(onDismissRequest = onDismiss, title = { Text(title) },
        text = {
            OutlinedTextField(name, { name = it.take(Players.NAME_MAX) }, singleLine = true,
                label = { Text(stringResource(R.string.player_name)) }, modifier = Modifier.fillMaxWidth())
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onSave(name) }) { Text(stringResource(R.string.save_for_later_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } })
}

/** On Home when more than one player uses the device: who is playing, and a tap to switch. */
@Composable fun PlayerChip(onClick: () -> Unit) {
    val context = LocalContext.current
    val players = remember { Players.all(context) }
    if (players.size < 2) return
    val player = remember { Players.active(context) }
    AssistChip(onClick = onClick, label = { Text(stringResource(R.string.player_chip, playerName(player))) })
}
