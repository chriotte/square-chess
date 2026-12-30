package com.dataespresso.squarechess

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource

/** All saved games, newest first: open one, long-press to delete, import and export PGN. */
@Composable fun HistoryScreen(history: List<SavedGame>, importing: Boolean, onHome: () -> Unit, onImport: () -> Unit, onExport: () -> Unit,
                              onOpen: (SavedGame) -> Unit, onDelete: (SavedGame) -> Unit, onScan: (() -> Unit)? = null) {
    BackHandler { onHome() }
    Column(Modifier.pageWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            TextButton(onClick=onHome) { Text(stringResource(R.string.home_back)) }
            Spacer(Modifier.weight(1f))
            if(onScan!=null) TextButton(onClick=onScan) { Text(stringResource(R.string.scan_action)) }
            TextButton(enabled=!importing,onClick=onImport) { Text(stringResource(if(importing) R.string.importing else R.string.import_action)) }
            if(history.isNotEmpty()) TextButton(onClick=onExport) { Text(stringResource(R.string.export_action)) }
        }
        Text(stringResource(R.string.your_games),fontFamily=FontFamily.Serif,fontSize=30.sp)
        if(history.isEmpty()) Text(stringResource(R.string.first_game_hint))
        else Text(stringResource(R.string.long_press_delete),fontSize=12.sp,color=LocalPalette.current.muted,modifier=Modifier.padding(bottom=8.dp))
        Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            history.forEach { g -> HistoryRow(g,onOpen={ onOpen(g) },onDelete={ onDelete(g) }) }
        }
    }
}

internal fun historyDate(millis: Long): String =
    java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(millis))

@OptIn(ExperimentalFoundationApi::class)
@Composable private fun HistoryRow(game: SavedGame, onOpen: ()->Unit, onDelete: ()->Unit) {
    val moveCount=game.moves.split(" ").count { it.isNotBlank() }
    val fullMoves=(moveCount+1)/2
    val res=appResources()
    val result=(if(game.result=="*") stringResource(R.string.game_in_progress) else game.result.replace("1/2","½"))+
        (game.rating?.let { " · ${changeText(it.change)}" } ?: "")
    val mode=when(game.mode) {
        GameMode.COMPUTER.name -> stringResource(R.string.mode_computer)
        GameMode.LOCAL_TWO_PLAYER.name -> stringResource(R.string.mode_over_board)
        GameMode.PHYSICAL_BOARD_RECORDING.name -> stringResource(R.string.mode_recorded)
        GameMode.ONLINE.name -> stringResource(R.string.web_mode_online)
        else -> game.mode.lowercase().replace('_',' ')
    }
    val deleteLabel=stringResource(R.string.delete_game_action)
    val palette=LocalPalette.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).card(palette)
        .combinedClickable(onClick=onOpen,onLongClick=onDelete,onLongClickLabel=deleteLabel)
        .padding(14.dp),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            game.savedName?.let { Text(it,fontSize=17.sp,fontWeight=FontWeight.Medium) }
            Text("${displayName(res,game.white)} · ${displayName(res,game.black)}",fontSize=17.sp,fontWeight=FontWeight.Medium)
            Text("$mode · ${historyDate(game.updated)} · ${pluralStringResource(R.plurals.history_moves,fullMoves,fullMoves)}",fontSize=12.sp,color=LocalPalette.current.muted)
        }
        Text(result,color=palette.accent,fontSize=13.sp,modifier=Modifier.padding(horizontal=8.dp))
        Text("›",color=palette.accent,fontSize=24.sp)
    }
}


