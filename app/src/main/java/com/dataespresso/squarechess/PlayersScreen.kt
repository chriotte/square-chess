package com.dataespresso.squarechess

import androidx.compose.foundation.layout.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.background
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

/**
 * Who is playing, at the top of Home when more than one person plays on the device: their buddy's
 * face (or their initial) and name, filled so it is easy to find. Tapping it lists the other
 * players to switch to straight away, and the page to manage them.
 */
@Composable fun PlayerButton(onSwitch: (String) -> Unit, onManage: () -> Unit) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val players = remember { Players.all(context) }
    if (players.size < 2) return
    val active = remember { Players.active(context) }
    var open by remember { mutableStateOf(false) }
    val name = playerName(active)
    val description = stringResource(R.string.player_button_description, name)
    val shape = RoundedCornerShape(24.dp)
    Box {
        Row(Modifier.heightIn(min = 48.dp).clip(shape)
            .background(if (palette.eink) palette.card else palette.accent)
            .then(if (palette.eink) Modifier.border(2.dp, palette.text, shape) else Modifier)
            .clickable(role = Role.Button) { open = true }
            .padding(start = 6.dp, end = 14.dp, top = 4.dp, bottom = 4.dp)
            .semantics(mergeDescendants = true) { contentDescription = description },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlayerAvatar(active, Modifier.size(38.dp))
            Text(name, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 160.dp), color = if (palette.eink) palette.text else palette.onAccent)
            Text("▾", fontSize = 16.sp, color = if (palette.eink) palette.text else palette.onAccent)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            players.filter { it.id != active.id }.forEach { player ->
                DropdownMenuItem(text = { Text(playerName(player), fontSize = 17.sp) },
                    leadingIcon = { PlayerAvatar(player, Modifier.size(36.dp)) },
                    onClick = { open = false; onSwitch(player.id) }, modifier = Modifier.heightIn(min = 56.dp))
            }
            HorizontalDivider()
            DropdownMenuItem(text = { Text(stringResource(R.string.player_manage)) }, onClick = { open = false; onManage() })
        }
    }
}

/** A player's buddy's face when they use the buddy, else their initial, in a circle. */
@Composable fun PlayerAvatar(player: Player, modifier: Modifier) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val settings = remember(player.id) { Players.settingsOf(context, player.id) }
    val name = playerName(player)
    Box(modifier.clip(CircleShape).background(if (palette.eink) Color.White else palette.card)
        .border(1.5.dp, palette.text.copy(alpha = 0.5f), CircleShape).clipToBounds(), contentAlignment = Alignment.Center) {
        if (settings.showPlayroom) BuddyFigure(settings.buddy, settings.outfit.copy(ride = false), BuddyPose.STAND,
            Modifier.align(Alignment.TopCenter).wrapContentSize(unbounded = true, align = Alignment.TopCenter).requiredSize(76.dp, 99.dp).offset(y = (-17).dp),
            mono = palette.eink, animate = false)
        else Text(name.take(1).uppercase(), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = palette.text)
    }
}
