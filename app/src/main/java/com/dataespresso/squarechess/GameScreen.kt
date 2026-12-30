package com.dataespresso.squarechess

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource

/**
 * The game: header and toolbar, then the board (or the text mode panel) with the captured pieces,
 * the move list or strip, the review bar and the buddy, each where the screen has room for it.
 * [reviewPly] is the position shown while reviewing (null: the game itself). [onDialog] opens one
 * of the game's dialogs by name. [cancelDraft] clears a typed move and says whether there was
 * one; it reads the activity's current draft.
 */
@Composable fun GameScreen(s: GameUi, vm: GameViewModel, prefs: AppSettings, earned: Set<Sticker>, flip: Boolean, draft: NotationDraft,
                           reviewPly: Int?, onReviewPly: (Int) -> Unit, onStartReview: () -> Unit, onEndReview: () -> Unit,
                           onDialog: (String) -> Unit, onLeave: () -> Unit, onClearDraft: () -> Unit, onPlayDraft: () -> Unit,
                           cancelDraft: () -> Boolean) {
    val palette=LocalPalette.current
    val res=appResources()
    // Whether the review bar fits below the board; otherwise its buttons are in the header.
    var reviewBarBelow by remember { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
    // Square and short landscape screens: the header's height comes off the board's size, so the
    // header is one slim line and there is no gap below the board.
    val slim=slimGameHeader(maxWidth,maxHeight,prefs.textMode)
    Column(Modifier.fillMaxSize()) {
        // Back clears a typed move first (the BackHandler above), then leaves the review,
        // then saves the game and goes home, as Menu → Save & home does.
        BackHandler(draft.text.isEmpty()) { if(reviewPly!=null) onEndReview() else onLeave() }
        val san=remember(s.position) { s.position.san }
        // The whole timeline: the moves played, then those taken back (in grey).
        val line=s.timelineMoves()
        val undoneSan=remember(s.position,s.game?.undone) {
            if(line.size==s.position.moves.size) emptyList() else ChessPosition(s.position.initialFen,line).san.drop(s.position.moves.size)
        }
        val fenFields=s.position.initialFen.split(" ")
        val whiteFirst=fenFields.getOrNull(1)!="b"
        val firstMoveNumber=fenFields.getOrNull(5)?.toIntOrNull() ?: 1
        // Screen readers announce each new move, also the computer's reply.
        san.lastOrNull()?.let { last ->
            val whiteMoved=((san.size-1)%2==0)==whiteFirst
            val announcement=stringResource(R.string.move_announcement,
                stringResource(if(whiteMoved) R.string.white else R.string.black),
                spokenMove(res,s.position,last,prefs.spokenMovesInWords))
            Box(Modifier.size(1.dp).semantics { liveRegion=LiveRegionMode.Polite; contentDescription=announcement })
        }
        var moveStripShown by remember { mutableStateOf(false) }
        val stepReview={ ply: Int -> onReviewPly(ply.coerceIn(0,line.size)) }
        GameHeader(slim) {
            GameToolbar(s,reviewPly,slim=slim,
                clock=s.clock,
                onReview=onStartReview,
                onReturn=onEndReview,
                onUndo={onDialog("undo")},onMenu={onDialog("menu")},onRedo={vm.redo()},
                onPauseClock={vm.pauseClock()},onResumeClock={vm.resumeClock()},
                onClockExpired={vm.clockExpired()},
                reviewNav=if(reviewBarBelow) null else HeaderReviewNav(
                    onFirst={stepReview(0)},onPrevious={stepReview((reviewPly ?: 0)-1)},
                    onNext={stepReview((reviewPly ?: 0)+1)},onLast={stepReview(line.size)}),
                lastMove=if(moveStripShown) null else lastMoveText(san,firstMoveNumber,whiteFirst),
                onHint={vm.requestHint()},onHideHint={vm.clearHint()})
        }
        if(prefs.textMode) Column(Modifier.weight(1f).fillMaxWidth().imePadding()) {
            val shown=reviewPly?.let { s.copy(position=ChessPosition(s.position.initialFen,line.take(it))) } ?: s
            val lineSan=remember(s.position,s.game?.undone) { san+undoneSan }
            TextModePanel(shown,lineSan.take(reviewPly ?: san.size),lineSan.drop(reviewPly ?: san.size),firstMoveNumber,whiteFirst,
                reviewPly,canPlay=reviewPly==null && s.canEnterMove(),
                onPlay={ move,done -> vm.enter(move,s.positionKey()) { done(it) } },
                errorText={ res.getString(entryErrorText(it)) },modifier=Modifier.weight(1f))
            if(reviewPly!=null) ReviewBar(reviewPly!!,line.size,
                onFirst={stepReview(0)},onPrevious={stepReview(reviewPly!!-1)},onMoves={onDialog("history")},
                onNext={stepReview(reviewPly!!+1)},onLast={stepReview(line.size)},modifier=Modifier.fillMaxWidth().padding(horizontal=12.dp),
                onPlayFrom=if(reviewPly!=s.position.moves.size) {{ onDialog("playfrom") }} else null)
        } else BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.TopCenter) {
            // The board size is decided first and never depends on the optional
            // rows: they only use height or width the square board cannot use.
            val fullSide=minOf(maxWidth-4.dp,maxHeight)
            // A slim header can leave the gutters just too narrow for the captured pieces: the
            // board then gives up a few dp so they stay in view.
            val side=if(slim && (maxWidth-fullSide)/2<CAPTURED_GUTTER_MIN && fullSide-(maxWidth-CAPTURED_GUTTER_MIN*2)<=8.dp)
                maxWidth-CAPTURED_GUTTER_MIN*2 else fullSide
            val spareBelow=maxHeight-side
            val gutter=(maxWidth-side)/2
            val barBelow=spareBelow>=REVIEW_BAR_HEIGHT
            val stripBelow=spareBelow-(if(reviewPly!=null && barBelow) REVIEW_BAR_HEIGHT else 0.dp)>=MOVE_STRIP_HEIGHT
            val capturesInGutters=gutter>=CAPTURED_GUTTER_MIN
            val capturesBelow=!capturesInGutters && spareBelow-(if(reviewPly!=null && barBelow) REVIEW_BAR_HEIGHT else 0.dp)-
                (if(stripBelow) MOVE_STRIP_HEIGHT else 0.dp)>=CAPTURED_ROW_HEIGHT*2
            // Large screens: a move list beside the board (wide) or in the room below it (tall).
            val panelBeside=gutter>=MOVE_PANEL_GUTTER_MIN && !(prefs.showPlayroom && s.game?.mode==GameMode.COMPUTER.name &&
                reviewPly==null && gutter>=BUDDY_GAME_GUTTER_MIN && side>=BUDDY_GAME_SIDE_MIN)
            // The buddy (computer games, Playful extras) only takes what is left after the
            // rows above: beside the board on wide screens, below it on tall ones, else nowhere.
            val buddyOn=prefs.showPlayroom && s.game?.mode==GameMode.COMPUTER.name && reviewPly==null
            val buddyLeft=spareBelow-(if(reviewPly!=null && barBelow) REVIEW_BAR_HEIGHT else 0.dp)-
                (if(stripBelow) MOVE_STRIP_HEIGHT else 0.dp)-(if(capturesBelow) CAPTURED_ROW_HEIGHT*2 else 0.dp)
            val buddyBeside=buddyOn && gutter>=BUDDY_GAME_GUTTER_MIN && side>=BUDDY_GAME_SIDE_MIN
            val buddyBelow=buddyOn && !buddyBeside && buddyLeft>=BUDDY_GAME_ROW_MIN
            // The strip's height plus what is left, when the buddy is not using it.
            val panelRoom=buddyLeft+(if(stripBelow) MOVE_STRIP_HEIGHT else 0.dp)
            val panelBelow=!panelBeside && !buddyBelow && panelRoom>=MOVE_PANEL_MIN
            SideEffect { reviewBarBelow=barBelow; moveStripShown=stripBelow || panelBeside || panelBelow }
            val display=remember(s,reviewPly) {
                reviewPly?.let { s.copy(position=ChessPosition(s.position.initialFen,line.take(it)),busy=true,highlightMove=null) } ?: s
            }
            val taken=remember(display.position) { captures(display.position) }
            val topWhite=flip
            fun takenBy(white: Boolean)=if(white) taken.byWhite else taken.byBlack
            fun leadOf(white: Boolean)=if(white) taken.whiteLead else -taken.whiteLead
            if(capturesInGutters) {
                // With the move panel on the right, both sides' captures share the left gutter.
                CapturedColumn(takenBy(topWhite),leadOf(topWhite),stringResource(if(topWhite) R.string.white else R.string.black),gutter,fromBottom=false,
                    modifier=Modifier.align(Alignment.TopStart).height(if(panelBeside) side/2 else side))
                CapturedColumn(takenBy(!topWhite),leadOf(!topWhite),stringResource(if(topWhite) R.string.black else R.string.white),gutter,fromBottom=true,
                    modifier=(if(panelBeside) Modifier.align(Alignment.TopStart).padding(top=side/2) else Modifier.align(Alignment.TopEnd)).height(if(panelBeside) side/2 else side))
            }
            if(panelBeside) MovePanel(san,firstMoveNumber,whiteFirst,reviewPly,undone=undoneSan,onOpen={onDialog("history")},
                modifier=Modifier.align(Alignment.TopEnd).padding(end=12.dp).width(gutter-24.dp).heightIn(max=side))
            Column(horizontalAlignment=Alignment.CenterHorizontally) {
            if(capturesBelow) CapturedRow(takenBy(topWhite),leadOf(topWhite),stringResource(if(topWhite) R.string.white else R.string.black),Modifier.width(side))
            Box(Modifier.size(side).then(if(reviewPly!=null) Modifier.pointerInput(line.size) {
                // Swipe the board to step through the game while reviewing.
                var travelled=0f
                detectHorizontalDragGestures(onDragStart={travelled=0f},onDragEnd={
                    val threshold=size.width/8f
                    if(travelled<=-threshold) stepReview((reviewPly ?: 0)+1)
                    else if(travelled>=threshold) stepReview((reviewPly ?: 0)-1)
                }) { change,amount -> change.consume(); travelled+=amount }
            } else Modifier)) {
            // E-ink keeps the last-move marks until the next move: a timed fade would cost a screen refresh.
            ChessBoard(display.position,flip,display.boardInteractive(),
                if(palette.eink) display.position.moves.lastOrNull() else display.highlightMove,
                Modifier.fillMaxSize(),prefs,
                faceToFace=prefs.faceToFace && s.game?.mode==GameMode.LOCAL_TWO_PLAYER.name,
                // A screen reader keeps saying "last move" after the mark on the board has faded.
                spokenLastMove=display.position.moves.lastOrNull(), cancelDraft=cancelDraft) { move -> vm.enter(move) }
            // Drawn over the board but without pointer input, so moves still reach it.
            if(reviewPly==null) s.visibleHint()?.let { hint ->
                HintOverlay(hint.move,flip,Modifier.fillMaxSize())
            }
            if(draft.text.isNotEmpty()) MoveEntryCard(draft,onClear=onClearDraft,onPlay=onPlayDraft,
                modifier=Modifier.align(Alignment.TopCenter))
            }
            if(capturesBelow) CapturedRow(takenBy(!topWhite),leadOf(!topWhite),stringResource(if(topWhite) R.string.black else R.string.white),Modifier.width(side))
            if(reviewPly!=null && barBelow) ReviewBar(reviewPly!!,line.size,
                onFirst={stepReview(0)},onPrevious={stepReview(reviewPly!!-1)},onMoves={onDialog("history")},
                onNext={stepReview(reviewPly!!+1)},onLast={stepReview(line.size)},modifier=Modifier.width(side),
                onPlayFrom=if(reviewPly!=s.position.moves.size) {{ onDialog("playfrom") }} else null)
            if(panelBelow) MovePanel(san,firstMoveNumber,whiteFirst,reviewPly,undone=undoneSan,onOpen={onDialog("history")},
                modifier=Modifier.padding(top=8.dp).width(side).heightIn(max=panelRoom-8.dp))
            else if(stripBelow && !panelBeside) MoveStrip(san,firstMoveNumber,whiteFirst,reviewPly,undone=undoneSan,onOpen={onDialog("history")},modifier=Modifier.width(side))
            if(buddyBelow) {
                val large=buddyLeft>=BUDDY_GAME_LARGE_BELOW
                GameBuddy(s,prefs,earned,Modifier.padding(top=8.dp).width(if(large) minOf(side,280.dp) else side),large,maxHeight=buddyLeft-8.dp)
            }
            }
            if(buddyBeside) GameBuddy(s,prefs,earned,Modifier.align(Alignment.TopEnd).padding(end=8.dp).width(gutter-16.dp),large=true)
        }
        Spacer(Modifier.height(if(slim) 2.dp else 8.dp))
    }
    }
}

/** The header's usual minimum height, and the slim one on screens where height is short. */
val GAME_HEADER_HEIGHT=56.dp
val SLIM_GAME_HEADER_HEIGHT=40.dp

/**
 * A slim game header: the board is limited by the screen's height (a square or landscape
 * screen) and that height is short, so every dp of header is a dp off the board's width.
 * Tall phones, where the width limits the board, and large tablets keep the usual header.
 */
fun slimGameHeader(width: androidx.compose.ui.unit.Dp, height: androidx.compose.ui.unit.Dp, textMode: Boolean): Boolean =
    !textMode && height<600.dp && width-4.dp>height-GAME_HEADER_HEIGHT-8.dp
