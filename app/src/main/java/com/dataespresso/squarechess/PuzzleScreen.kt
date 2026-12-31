package com.dataespresso.squarechess

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The Puzzles landing screen: the daily goal, ways to train, progress and the training level. */
@Composable fun PuzzleLanding(
    ui: PuzzleUi, onHome: () -> Unit, onTraining: () -> Unit, onQuick: () -> Unit,
    onReview: () -> Unit, onTheme: (ThemeGroup) -> Unit, onTag: (String) -> Unit = {}, onView: (PuzzleView) -> Unit = {},
    onGoal: (Int) -> Unit = {}, onDaily: () -> Unit = {}, onShowRating: (Boolean) -> Unit = {},
    /** My puzzles (Play Store app): puzzles friends sent and not opened yet; null hides it. */
    myPuzzlesWaiting: Int? = null, onMyPuzzles: () -> Unit = {}
) {
    val palette=LocalPalette.current
    var themes by rememberSaveable { mutableStateOf(false) }
    var single by rememberSaveable { mutableStateOf(false) }
    val scroll=rememberScrollState()
    // A note ("No puzzles are due for review") is at the top: bring it into view.
    LaunchedEffect(ui.note) { if(ui.note!=PuzzleNote.NONE) scroll.scrollTo(0) }
    Column(Modifier.pageWidth().verticalScroll(scroll).padding(horizontal=24.dp,vertical=16.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        TextButton(onClick=onHome,contentPadding=PaddingValues(0.dp)) { Text(stringResource(R.string.home_back)) }
        Text(stringResource(R.string.puzzles),fontFamily=FontFamily.Serif,fontSize=30.sp)
        if(ui.loading) { Text(stringResource(R.string.puzzle_loading)); return@Column }
        Text(if(ui.showRating) stringResource(R.string.puzzles_count,ui.puzzleCount,ratingText(ui.level,ui.ratedCount)) else stringResource(R.string.pz_count,ui.puzzleCount),
            fontSize=13.sp,color=palette.muted)
        noteText(ui.note)?.let { Text(stringResource(it),fontWeight=FontWeight.Medium,modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite }) }
        if(ui.puzzleCount==0) return@Column
        GoalCard(ui,onGoal)
        if(ui.daily!=null) LandingOption(stringResource(R.string.pz_daily),stringResource(if(ui.dailyDone) R.string.pz_daily_done else R.string.pz_daily_new),onDaily)
        LandingOption(stringResource(R.string.pz_rated),stringResource(R.string.pz_rated_sub)) { onView(PuzzleView.RATED) }
        LandingOption(stringResource(R.string.pz_practice_title),
            if(ui.totals.onList>0) stringResource(R.string.pz_practice_sub,ui.totals.due,ui.totals.onList) else stringResource(R.string.pz_practice_empty)) { onView(PuzzleView.PRACTICE) }
        if(ui.course.isNotEmpty()) {
            val next=remember(ui.course,ui.progress) { nextChapter(ui.course,ui.progress) }
            val done=remember(ui.course,ui.progress) { ui.course.count { chapterStatus(it,ui.progress).done } }
            LandingOption(stringResource(R.string.course_title),
                (next?.let { stringResource(R.string.course_progress,done,ui.course.size)+" · "+stringResource(chapterName(it.id)) }
                    ?: stringResource(R.string.course_help))+" · "+stringResource(R.string.pz_practice_word)) { onView(PuzzleView.COURSE) }
        }
        LandingOption(stringResource(R.string.repeat_title),(ui.repeatSet?.let { set ->
            stringResource(R.string.repeat_progress,set.round.index,set.round.results.size,set.ids.size) } ?: stringResource(R.string.repeat_help))+" · "+stringResource(R.string.pz_practice_word)) {
            onView(PuzzleView.REPEAT)
        }
        myPuzzlesWaiting?.let { n ->
            LandingOption(stringResource(R.string.mp_title),
                if(n>0) pluralStringResource(R.plurals.mp_waiting,n,n) else stringResource(R.string.mp_sub),onMyPuzzles)
        }
        LandingOption(stringResource(R.string.puzzle_theme),stringResource(R.string.pz_themes_help)) { themes=!themes }
        if(themes) Column(Modifier.padding(start=12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            ThemeGroup.entries.forEach { group -> LandingOption(stringResource(groupName(group))) { onTheme(group) } }
            LandingOption(stringResource(R.string.puzzle_more_themes)) { single=!single }
            if(single) Column(Modifier.padding(start=12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                TRAINING_TAGS.forEach { tag -> LandingOption(tagName(tag)?.let { stringResource(it) } ?: tag) { onTag(tag) } }
            }
        }
        MenuSection(stringResource(R.string.puzzle_progress))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).card(palette).padding(16.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.puzzle_progress_attempted,ui.totals.attempted))
            Text(stringResource(R.string.puzzle_progress_first,ui.totals.solvedFirstTry))
            Text(stringResource(R.string.puzzle_progress_help,ui.totals.solvedWithHelp))
            Text(stringResource(R.string.pz_note),fontSize=12.sp,color=palette.muted,modifier=Modifier.padding(top=4.dp))
        }
        LandingOption(stringResource(R.string.progress_title)) { onView(PuzzleView.PROGRESS) }
        SettingSwitch(stringResource(R.string.pz_show_rating),stringResource(R.string.pz_show_rating_help),ui.showRating,onShowRating)
    }
}

/**
 * One puzzle: the status in the header, the board as large as the screen allows, and the typed
 * move over the board. Wrong moves are only reported; the board keeps the puzzle position.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun PuzzleBoardScreen(
    ui: PuzzleUi, prefs: AppSettings, draft: NotationDraft, earned: Set<Sticker>,
    onMove: (String) -> Unit, onHint: () -> Unit, onHideHint: () -> Unit, onNext: () -> Unit, onExit: () -> Unit,
    onClearDraft: () -> Unit, onPlayDraft: () -> Unit, cancelDraft: () -> Boolean, onTogglePreview: () -> Unit = {},
    onSolution: () -> Unit = {}, onSolutionStep: () -> Unit = {}, onTryAgain: () -> Unit = {}, onKeep: (Boolean) -> Unit = {}
) {
    val session=ui.session ?: return
    val res=appResources()
    val palette=LocalPalette.current
    val flip=!session.solverWhite
    val solved=session.state==PuzzleState.SOLVED
    val nextLabel=when {
        ui.mode==PuzzleMode.QUICK && ui.quick.size>=QUICK_SET_SIZE -> R.string.puzzle_results
        ui.mode==PuzzleMode.COURSE && ui.queue.isEmpty() -> R.string.course_finish
        ui.mode==PuzzleMode.CUSTOM && ui.queue.isEmpty() -> R.string.puzzle_results
        ui.mode==PuzzleMode.REPEAT && ui.repeatSet?.current==null -> R.string.repeat_finish
        else -> R.string.puzzle_next
    }
    val chapter=if(ui.mode==PuzzleMode.COURSE) ui.currentChapter else null
    val refute=ui.refute?.takeIf { session.state==PuzzleState.SOLVING && it.puzzleId==session.puzzle.id }
    val refuteLine=refute?.let { refuteText(res,it) }
    // The course tip shows until the player has moved, and again whenever no feedback is showing.
    val tip=chapter?.takeIf { ui.feedback==PuzzleFeedback.NONE && refute==null && !solved }?.let { stringResource(chapterTip(it.id)) }
    val preview=ui.preview && refute?.reply!=null
    // After a solve: the new puzzle rating and its change, or that it was practice, and where it stands on Practise again.
    val rated=ui.rated?.takeIf { it.puzzleId==session.puzzle.id }
    val ratedLine=when {
        rated?.change!=null -> if(ui.showRating) stringResource(R.string.rating_puzzle_after,ratingText(ui.level,ui.ratedCount),changeText(rated.change))
            else stringResource(R.string.pz_counted)
        rated?.practice==true -> stringResource(if(ui.retry==session.puzzle.id) R.string.pz_retry_note else R.string.pz_practice_line)
        else -> stringResource(R.string.pz_seen)
    }
    val note=ui.practiceNote?.takeIf { it.puzzleId==session.puzzle.id }
    val dayName=note?.due?.let { java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).dayOfWeek
        .getDisplayName(java.time.format.TextStyle.FULL,java.util.Locale.getDefault()) }
    val listLine=when {
        note==null || note.retry -> null
        note.saved -> stringResource(R.string.pz_saved)
        note.removed -> stringResource(R.string.pz_removed)
        note.cleared -> stringResource(R.string.pz_cleared)
        note.result!=AttemptResult.FIRST_TRY -> stringResource(if(note.wasOn) R.string.pz_stays else R.string.pz_added)
        note.counted && note.step!=null -> stringResource(R.string.pz_day_n,note.step)
        note.on && dayName!=null -> stringResource(R.string.pz_counts_from,dayName)
        else -> null
    }
    val record=ui.progress[session.puzzle.id]
    val canRetry=solved && (ui.solution || note?.let { it.result!=AttemptResult.FIRST_TRY } ?: !session.firstTry)
    val custom=session.puzzle.custom
    val canSave=solved && record!=null && !record.onList && custom==null
    val canRemove=solved && record!=null && record.onList && ui.mode==PuzzleMode.REVIEW
    // Room for a note beside or below the board; without it the explanation takes the header's line.
    var noteRoom by remember { mutableStateOf(true) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
    // Square screens: a slim header (as in a game), so the board is larger.
    val fontScale=LocalDensity.current.fontScale
    val slim=slimGameHeader(maxWidth,maxHeight,false,fontScale)
    val slimTwoLines=slimHeaderTwoLines(maxWidth,maxHeight,fontScale)
    val buttonHeight=if(slim) SLIM_GAME_HEADER_HEIGHT-4.dp else 48.dp
    Column(Modifier.fillMaxSize()) {
        GameHeader(slim) {
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides if(slim) buttonHeight else LocalMinimumInteractiveComponentSize.current) {
            Column(Modifier.weight(1f).padding(end=4.dp)) {
                val hint=if(ui.hintShown) session.expectedMove?.let { hintMove(session.position,it) }?.let { hintText(res,it) } else null
                val first=when {
                    ui.solution && session.state==PuzzleState.SOLVED -> stringResource(R.string.pz_solution_done)
                    ui.solution -> stringResource(R.string.pz_solution_line,session.ply-session.puzzle.start,session.puzzle.moves.size-session.puzzle.start)
                    hint!=null -> stringResource(R.string.hint_line,hint.san,hint.detail)
                    session.state==PuzzleState.SOLVED -> stringResource(R.string.puzzle_solved)
                    ui.feedback==PuzzleFeedback.WRONG -> stringResource(R.string.puzzle_wrong)
                    ui.feedback==PuzzleFeedback.CORRECT && session.state==PuzzleState.OPPONENT_TO_MOVE -> stringResource(R.string.puzzle_correct)
                    ui.feedback==PuzzleFeedback.CORRECT -> stringResource(R.string.puzzle_correct_continue)
                    ui.themeShown && custom?.hint!=null && session.state==PuzzleState.SOLVING -> stringResource(R.string.mp_hint_shown,themeText(custom.hint))
                    custom!=null -> myPuzzleTitle(session.puzzle.fen,session.puzzle.moves.size,custom.goal)
                    else -> stringResource(if(session.solverWhite) R.string.puzzle_white_to_move else R.string.puzzle_black_to_move)
                }
                // Themes only after the solve, so they do not give the idea away; a chosen theme is known.
                val second=when {
                    // Without room for the note, the explanation of a wrong move takes the second line.
                    refuteLine!=null && !noteRoom && hint==null -> refuteLine
                    session.state==PuzzleState.SOLVED && custom!=null -> listOfNotNull(custom.author?.let { stringResource(R.string.mp_by,it) },
                        stringResource(R.string.mp_not_rated)).joinToString(" · ")
                    custom!=null -> customLine(ui,session)
                    session.state==PuzzleState.SOLVED -> (listOfNotNull(ratedLine,listLine,if(ui.showRating) res.getString(R.string.rating_puzzle_this,session.puzzle.rating).trimEnd('.','。') else null)+
                        session.puzzle.group.map { res.getString(groupName(it)) }).joinToString(" · ")
                    ui.retry==session.puzzle.id -> stringResource(R.string.pz_retry_line)
                    ui.mode==PuzzleMode.QUICK -> stringResource(R.string.puzzle_mode_quick,ui.quick.size+1,QUICK_SET_SIZE)+" · "+stringResource(R.string.pz_rated_word)
                    ui.mode==PuzzleMode.REVIEW -> stringResource(R.string.pz_practice_line)+" · "+stringResource(R.string.pz_practice_title)
                    ui.mode==PuzzleMode.DAILY -> stringResource(R.string.pz_practice_line)+" · "+stringResource(R.string.pz_daily)
                    chapter!=null -> listOf(stringResource(R.string.course_chapter_n,chapter.number),stringResource(chapterName(chapter.id)),
                        stringResource(R.string.course_round,chapter.ids.indexOf(session.puzzle.id)+1,chapter.ids.size)).joinToString(" · ")
                    ui.mode==PuzzleMode.REPEAT && ui.repeatSet!=null -> ui.repeatSet.round.let { round ->
                        stringResource(R.string.repeat_mode,round.index,minOf(round.results.size+1,ui.repeatSet.ids.size),ui.repeatSet.ids.size) }
                    ui.mode==PuzzleMode.THEME && ui.tag!=null -> tagName(ui.tag)?.let { stringResource(it) } ?: ui.tag
                    ui.mode==PuzzleMode.THEME && ui.group!=null -> stringResource(groupName(ui.group))
                    else -> if(ui.showRating) stringResource(R.string.pz_rated_line,ratingText(ui.level,ui.ratedCount)) else stringResource(R.string.pz_rated_plain)
                }
                // Two 14 sp lines fit the 56 dp header below font scale 1.25 (measured on the Titan); from
                // that only the first line shows, so a larger font never makes the board smaller.
                val oneLine=if(slim) !slimTwoLines else LocalDensity.current.fontScale>=1.25f
                // The outcome of a move is the line to notice: solved and wrong stand out from the plain status.
                val outcome=hint==null && (session.state==PuzzleState.SOLVED || ui.feedback==PuzzleFeedback.WRONG)
                val shown=buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight=if(outcome) FontWeight.Bold else null,color=if(outcome) palette.accent else Color.Unspecified)) { append(first) }
                    if(!oneLine && second!=null) append("\n$second")
                }
                // "−9" is read as "minus 9": the real minus sign becomes a plain one for speech.
                val spokenHeader=shown.text.replace('−','-')
                HeaderStatusText(shown,lines=if(oneLine) 1 else 2,
                    fontSize=if(slim) SLIM_HEADER_TEXT else 14.sp,lineHeight=if(slim) SLIM_HEADER_LINE else HEADER_LINE,
                    modifier=Modifier.semantics {
                        liveRegion=LiveRegionMode.Polite
                        contentDescription=if(hint!=null) hint.spoken else spokenHeader
                    })
            }
            if(solved) {
                Button(onClick=onNext,modifier=Modifier.heightIn(min=buttonHeight),contentPadding=PaddingValues(horizontal=12.dp)) {
                    Text(stringResource(nextLabel),maxLines=1)
                }
            } else if(ui.solution) {
                Button(onClick=onSolutionStep,modifier=Modifier.heightIn(min=buttonHeight),contentPadding=PaddingValues(horizontal=12.dp)) {
                    Text(stringResource(R.string.pz_next_move),maxLines=1)
                }
            } else {
                // Help in two steps: Hint shows the move; then the same button shows the whole solution.
                val shown=ui.hintShown
                var confirm by remember { mutableStateOf(false) }
                FilledTonalButton(onClick={ if(!shown) onHint() else if(ui.mode?.rated==true && ui.retry!=session.puzzle.id && record==null) confirm=true else onSolution() },
                    enabled=session.state==PuzzleState.SOLVING || shown,
                    modifier=Modifier.heightIn(min=buttonHeight),contentPadding=PaddingValues(horizontal=10.dp)) {
                    Text(stringResource(if(shown) R.string.pz_show_solution else R.string.hint),maxLines=1,overflow=TextOverflow.Ellipsis)
                }
                if(confirm) AppAlertDialog(onDismissRequest={ confirm=false },
                    title={ Text(stringResource(R.string.pz_show_solution)) },
                    text={ Text(stringResource(R.string.pz_show_solution_rated)) },
                    confirmButton={ TextButton(onClick={ confirm=false; onSolution() }) { Text(stringResource(R.string.pz_show_solution)) } },
                    dismissButton={ TextButton(onClick={ confirm=false }) { Text(stringResource(R.string.cancel)) } })
            }
            Spacer(Modifier.width(4.dp))
            FilledTonalButton(onClick=onExit,modifier=Modifier.heightIn(min=buttonHeight),contentPadding=PaddingValues(horizontal=10.dp)) {
                Text(stringResource(R.string.puzzle_exit),maxLines=1)
            }
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.TopCenter) {
            val side=minOf(maxWidth,maxHeight)
            Box(Modifier.size(side)) {
                if(preview && refute!=null) {
                    // "Show me": the wrong move and the engine's answer, with no moves allowed.
                    val shownPosition=remember(refute) { ChessPosition(refute.base.initialFen,refute.base.moves+refute.wrong+refute.reply!!) }
                    ChessBoard(shownPosition,flip,false,refute.reply,Modifier.fillMaxSize(),prefs,cancelDraft=cancelDraft,onMove={})
                } else ChessBoard(session.position,flip,session.state==PuzzleState.SOLVING,session.lastMove,Modifier.fillMaxSize(),prefs,
                    cancelDraft=cancelDraft,onMove=onMove)
                if(ui.hintShown && !preview) session.expectedMove?.let { HintOverlay(it,flip,Modifier.fillMaxSize()) }
                if(draft.text.isNotEmpty()) MoveEntryCard(draft,onClearDraft,onPlayDraft,Modifier.align(Alignment.TopCenter))
            }
            // The buddy only uses space the square board cannot: beside it on wide screens, below it on
            // tall ones, and nowhere when neither is free (the header still says how the move went).
            val gutter=(maxWidth-side)/2
            val spareBelow=maxHeight-side
            val notePlace=when {
                gutter>=BUDDY_GUTTER_MIN -> Modifier.align(Alignment.TopEnd).padding(end=8.dp).width(gutter-16.dp)
                spareBelow>=NOTE_MIN -> Modifier.align(Alignment.TopCenter).padding(top=side+12.dp).width(minOf(side-16.dp,420.dp))
                else -> null
            }
            SideEffect { noteRoom=notePlace!=null }
            val refuteButtons: @Composable () -> Unit = {
                if(refute?.reply!=null) OutlinedButton(onClick=onTogglePreview,modifier=Modifier.heightIn(min=48.dp)) {
                    Text(stringResource(if(preview) R.string.refute_hide else R.string.refute_show))
                }
                if(!preview && ui.mode?.rated!=true) OutlinedButton(onClick=onSolution,modifier=Modifier.heightIn(min=48.dp)) {
                    Text(stringResource(R.string.pz_show_solution))
                }
            }
            // With the buddy on, the buddy teaches: it gives the chapter's tip and explains a wrong move.
            val lesson=refuteLine ?: tip
            val roomHeight=maxHeight
            if(prefs.showPlayroom && lesson!=null && (gutter>=BUDDY_GUTTER_MIN || spareBelow>=BUDDY_ROW_MIN)) {
                val moment=if(refuteLine!=null) BuddyMoment.WRONG else BuddyMoment.THINK
                val spoken=Modifier.semantics { liveRegion=LiveRegionMode.Polite }
                if(gutter>=BUDDY_GUTTER_MIN) Column(Modifier.align(Alignment.TopEnd).padding(end=8.dp).width(gutter-16.dp)
                    .heightIn(max=roomHeight).verticalScroll(rememberScrollState()),
                    horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    BuddyReaction(prefs,earned,moment,spoken.fillMaxWidth(),large=true,text=lesson,
                        maxHeight=if(refuteLine!=null) roomHeight-120.dp else roomHeight)
                    refuteButtons()
                } else if(spareBelow>=BUDDY_LARGE_BELOW+(if(refuteLine!=null) REFUTE_BUTTONS else 0.dp)) Column(
                    Modifier.align(Alignment.TopCenter).padding(top=side+8.dp).width(minOf(side-16.dp,320.dp)),
                    horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    BuddyReaction(prefs,earned,moment,spoken.fillMaxWidth(),large=true,text=lesson,
                        maxHeight=spareBelow-8.dp-(if(refuteLine!=null) REFUTE_BUTTONS else 0.dp))
                    if(refuteLine!=null) FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp,Alignment.CenterHorizontally)) { refuteButtons() }
                }
                else Column(Modifier.align(Alignment.TopCenter).padding(top=side+8.dp).width(side-16.dp).heightIn(max=spareBelow-8.dp)
                    .verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    BuddyReaction(prefs,earned,moment,spoken.fillMaxWidth(),text=lesson)
                    if(refuteLine!=null) FlowRow(Modifier.padding(horizontal=8.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) { refuteButtons() }
                }
            } else if(notePlace!=null && lesson!=null) {
                // Without the buddy: the explanation of a wrong move, or the chapter's tip, in a card.
                Column(notePlace.clip(RoundedCornerShape(12.dp)).card(palette).padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    if(refuteLine!=null) {
                        Text(refuteLine,modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
                        refuteButtons()
                    } else if(tip!=null) Text(buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight=FontWeight.Bold)) { append(stringResource(R.string.course_tip)) }
                        append(" $tip")
                    },fontSize=14.sp)
                }
            } else if(prefs.showPlayroom && !solved) {
                val moment=when {
                    ui.hintShown -> BuddyMoment.HINT
                    ui.feedback==PuzzleFeedback.WRONG -> BuddyMoment.WRONG
                    ui.feedback==PuzzleFeedback.CORRECT || session.state==PuzzleState.SOLVED -> BuddyMoment.RIGHT
                    else -> BuddyMoment.THINK
                }
                // The buddy's own line is cheerful but general; the bubble also says the puzzle is done.
                val extra=if(solved) stringResource(R.string.puzzle_solved) else null
                if(gutter>=BUDDY_GUTTER_MIN) BuddyReaction(prefs,earned,moment,Modifier.align(Alignment.TopEnd).padding(end=8.dp).width(gutter-16.dp),extra,large=true)
                else if(spareBelow>=BUDDY_LARGE_BELOW) BuddyReaction(prefs,earned,moment,Modifier.align(Alignment.TopCenter).padding(top=side+8.dp).width(minOf(side,280.dp)),extra,large=true,maxHeight=spareBelow-8.dp)
                else if(spareBelow>=BUDDY_ROW_MIN) BuddyReaction(prefs,earned,moment,Modifier.align(Alignment.TopCenter).padding(top=side+8.dp).width(side),extra)
            } else if(solved) {
                // Without the buddy, the free space says it plainly, with a Next that is easy to reach.
                val place=when {
                    gutter>=BUDDY_GUTTER_MIN -> Modifier.align(Alignment.TopEnd).padding(end=8.dp).width(gutter-16.dp)
                    spareBelow>=SOLVED_CARD_MIN -> Modifier.align(Alignment.TopCenter).padding(top=side+12.dp).width(minOf(side-16.dp,360.dp))
                    else -> null
                }
                if(place!=null) Column(place.clip(RoundedCornerShape(12.dp)).card(palette).padding(16.dp),
                    horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(if(ui.solution) R.string.pz_solution_done else R.string.puzzle_solved),fontFamily=FontFamily.Serif,fontSize=24.sp,color=palette.text,textAlign=TextAlign.Center)
                    Text(ratedLine,fontWeight=FontWeight.Medium,textAlign=TextAlign.Center,
                        modifier=Modifier.semantics { contentDescription=ratedLine.replace('−','-') })
                    if(listLine!=null) Text(listLine,textAlign=TextAlign.Center)
                    if(ui.showRating) Text(stringResource(R.string.rating_puzzle_this,session.puzzle.rating),fontSize=13.sp,color=palette.muted,textAlign=TextAlign.Center)
                    Button(onClick=onNext,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) {
                        Text(stringResource(nextLabel))
                    }
                    if(canRetry) OutlinedButton(onClick=onTryAgain,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) { Text(stringResource(R.string.pz_try_again)) }
                    if(canSave) TextButton(onClick={ onKeep(true) },modifier=Modifier.heightIn(min=48.dp)) { Text(stringResource(R.string.pz_save)) }
                    if(canRemove) TextButton(onClick={ onKeep(false) },modifier=Modifier.heightIn(min=48.dp)) { Text(stringResource(R.string.pz_remove)) }
                }
            }
        }
        Spacer(Modifier.height(if(slim) 0.dp else 8.dp))
    }
    }
}

private val BUDDY_GUTTER_MIN=180.dp
private val BUDDY_ROW_MIN=112.dp
private val BUDDY_LARGE_BELOW=290.dp
private val SOLVED_CARD_MIN=140.dp
private val NOTE_MIN=100.dp
/** Room for the Show me and Show the solution buttons under the buddy. */
private val REFUTE_BUTTONS=64.dp

/** The end of a Quick 5 set: counts only, no score. */
@Composable fun QuickSummary(ui: PuzzleUi, onAgain: () -> Unit, onDone: () -> Unit) {
    val firstTry=ui.quick.count { it.result==AttemptResult.FIRST_TRY }
    val afterMistake=ui.quick.count { it.result==AttemptResult.WITH_HELP && !it.hint }
    val hints=ui.quick.count { it.hint }
    Column(Modifier.pageWidth().verticalScroll(rememberScrollState()).padding(24.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.quick_done_title),fontFamily=FontFamily.Serif,fontSize=28.sp)
        Text(pluralStringResource(R.plurals.quick_puzzles,ui.quick.size,ui.quick.size),fontWeight=FontWeight.Medium)
        Text(stringResource(R.string.quick_first_try,firstTry))
        Text(stringResource(R.string.quick_after_mistake,afterMistake))
        Text(stringResource(R.string.quick_hints,hints))
        Row(horizontalArrangement=Arrangement.spacedBy(12.dp),modifier=Modifier.padding(top=8.dp)) {
            Button(onClick=onAgain) { Text(stringResource(R.string.quick_another)) }
            OutlinedButton(onClick=onDone) { Text(stringResource(R.string.quick_done)) }
        }
    }
}

@androidx.annotation.StringRes fun groupName(group: ThemeGroup): Int = when(group) {
    ThemeGroup.CHECKMATE -> R.string.theme_checkmate
    ThemeGroup.FORKS -> R.string.theme_forks
    ThemeGroup.PINS -> R.string.theme_pins
    ThemeGroup.MOTIFS -> R.string.theme_motifs
    ThemeGroup.ENDGAMES -> R.string.theme_endgames
}

@androidx.annotation.StringRes private fun noteText(note: PuzzleNote): Int? = when(note) {
    PuzzleNote.NONE -> null
    PuzzleNote.NO_REVIEW_DUE -> R.string.note_no_review_due
    PuzzleNote.REVIEW_DONE -> R.string.note_review_done
    PuzzleNote.NO_PUZZLE -> R.string.note_no_puzzle
    PuzzleNote.PACK_MISSING -> R.string.note_pack_missing
}

/** "Puzzles 1 · 2 of 5 · By ann", or "Puzzle · By ann": where a puzzle players made sits in its set. */
@Composable private fun customLine(ui: PuzzleUi, session: PuzzleSession): String {
    val run=ui.custom
    val by=run?.author?.let { " · "+stringResource(R.string.mp_by,it) } ?: ""
    if(run==null || !run.isSet) return stringResource(R.string.mp_puzzle_word)+by
    val at=run.puzzles.indexOfFirst { CUSTOM_PUZZLE_PREFIX+it.code==session.puzzle.id }+1
    return puzzleSetName(run.name,run.number)+" · "+stringResource(R.string.mp_progress,at,run.puzzles.size)+by
}
