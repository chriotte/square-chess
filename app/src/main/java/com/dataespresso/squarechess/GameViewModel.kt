package com.dataespresso.squarechess

import android.app.Application
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.github.bhlangonijr.chesslib.Side
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

data class GameUi(
    val game: SavedGame? = null,
    val position: ChessPosition = ChessPosition(),
    val busy: Boolean = false,
    val message: String = "Your board. Your pace.",
    val highlightMove: String? = null,
    val engineError: String? = null,
    val clock: ClockState? = null,
    val resultEvent: ResultEvent? = null,
    val ready: Boolean = false,
    val hint: Hint? = null,
    val hintBusy: Boolean = false,
    val hintFailed: Boolean = false,
    /** Engine evaluations of this game's positions, by number of moves played. */
    val evals: Map<Int,Eval> = emptyMap(),
    /** A finished game is being analysed: every position is rated, one at a time. */
    val analysing: Boolean = false
)
/** Moves taken back and kept, the next one first (Timeline.kt). */
fun GameUi.undoneMoves(): List<String> = game?.let { movesOf(it.undone) } ?: emptyList()
/** The game's whole line: the moves played, then those taken back. */
fun GameUi.timelineMoves(): List<String> = position.moves+undoneMoves()
/** Why a typed move was not played; the screen shows it in the player's language. */
enum class EntryError { POSITION_CHANGED, ILLEGAL, CLOCK_PAUSED, TIME_EXPIRED }
data class ResultEvent(val result: String, val reason: String)
class GameViewModel private constructor(
    app: Application,
    private val engine: EngineController,
    private val db: ChessDatabase
): AndroidViewModel(app) {
    constructor(app: Application): this(app,StockfishController(app),appChessDatabase(app))
    internal constructor(app: Application, engine: EngineController): this(app,engine,appChessDatabase(app))
    val state = MutableStateFlow(GameUi())
    val history = db.games().observeGames()
    /** The game rating lives with the puzzle values; finished rated games update it once. */
    private val ratings = TrainingPrefs(app.getSharedPreferences(Players.prefsName(app, PuzzleViewModel.PREFS), android.content.Context.MODE_PRIVATE))
    private var revision = 0L
    private val commitLock = Mutex()
    private var foreground = true
    /** The app is in the background: analysis of a finished game waits. */
    private var backgrounded = false
    /** The game is paused for review: analysis of a finished game carries on (other screens stop it). */
    private var reviewing = false
    /** Settings → Computer takes its time ([thinkingDelayMs]); MainActivity keeps it in step. */
    var thinkingDelay = false
    private var engineJob: Job? = null
    private var hintJob: Job? = null
    private var evalJob: Job? = null
    private var clockCheckpointJob: Job? = null
    init {
        viewModelScope.launch { runCatching { Openings.load(app) }.onFailure { Log.e("SquareChess","Opening names not loaded",it) } }
        viewModelScope.launch {
            val saved = db.games().latest()
            runCatching { saved?.let { load(it) } }.onFailure { state.value=GameUi(message="Saved game could not be recovered: ${it.message}") }
            state.value = state.value.copy(ready=true)
        }
    }
    private fun invalidate() {
        revision++
        engine.stop()
        engineJob?.cancel()
        engineJob=null
        hintJob?.cancel()
        hintJob=null
        evalJob?.cancel()
        evalJob=null
        clockCheckpointJob?.cancel()
        clockCheckpointJob=null
        // A shown hint stays: visibleHint() hides it once the position is different.
        if(state.value.busy || state.value.hintBusy) state.value=state.value.copy(busy=false,hintBusy=false)
    }
    suspend fun load(game: SavedGame, recoverClock: Boolean = true) {
        invalidate()
        var loadedGame = game
        var clock = game.clockState()
        if (recoverClock && clock?.phase == ClockPhase.RUNNING) {
            clock = clock.copy(phase=ClockPhase.PAUSED,anchorMs=0,interrupted=true)
            loadedGame = game.withClock(clock, SystemClock.elapsedRealtime())
            db.games().save(loadedGame)
        } else if (!recoverClock && clock?.phase == ClockPhase.RUNNING) {
            clock = clock.copy(anchorMs=SystemClock.elapsedRealtime())
        }
        val p = ChessPosition(loadedGame.initialFen,loadedGame.moves.split(" ").filter(String::isNotBlank))
        val message = when {
            loadedGame.result != "*" -> "Game finished · ${loadedGame.result}"
            clock?.phase == ClockPhase.PAUSED -> clockPauseMessage(clock)
            else -> "${p.board.sideToMove.name.lowercase().replaceFirstChar(Char::titlecase)} to move"
        }
        val evals=decodeEvaluations(loadedGame.evaluations)
        state.value=GameUi(loadedGame,p,clock=clock,message=message,ready=true,evals=evals,
            analysing=analysisUnfinished(loadedGame,p.moves.size,evals))
    }
    fun resume(game: SavedGame) = viewModelScope.launch { foreground=true; backgrounded=false; commitLock.withLock { load(game) }; maybeEngine() }
    fun newGame(
        mode: GameMode,
        level: Int,
        humanWhite: Boolean,
        clockConfig: ClockConfig? = null,
        initialFen: String = START_FEN,
        hintsEnabled: Boolean = false,
        evaluationEnabled: Boolean = false
    ) = viewModelScope.launch {
        foreground=true
        commitLock.withLock {
            invalidate()
            val now = SystemClock.elapsedRealtime()
            val initialPosition=ChessPosition(initialFen)
            val clockSide=if(initialPosition.board.sideToMove==Side.WHITE) ClockSide.WHITE else ClockSide.BLACK
            val result=initialPosition.automaticResult() ?: "*"
            val clock = clockConfig?.let { ClockState(it,active=clockSide).start(now) }
                ?.let { if(result!="*") it.finish(now) else it }
            val game=SavedGame(UUID.randomUUID().toString(),mode.name,initialFen=initialFen,level=level,humanWhite=humanWhite,
                white=if(mode==GameMode.COMPUTER && !humanWhite) "Computer (${difficultyLabel(level)})" else "White",
                black=if(mode==GameMode.COMPUTER && humanWhite) "Computer (${difficultyLabel(level)})" else "Black",
                result=result,resultReason=if(result!="*") initialPosition.automaticResultReason().orEmpty() else "",
                hintsEnabled=hintsEnabled && mode==GameMode.COMPUTER,evaluationEnabled=evaluationEnabled)
                .withClock(clock, now)
            db.games().save(game)
            load(game, recoverClock=false)
            if (result != "*") {
                state.value = state.value.copy(
                    resultEvent = ResultEvent(result, initialPosition.automaticResultReason().orEmpty())
                )
            }
        }
        ensureClockCheckpointing()
        maybeEngine()
    }
    fun enter(text: String, expectedPosition: String = state.value.positionKey(), onResult: (EntryError?) -> Unit = {}) = viewModelScope.launch {
        commitLock.withLock {
            val s=state.value
            if(s.positionKey()!=expectedPosition || !s.canEnterMove()) { onResult(EntryError.POSITION_CHANGED); return@withLock }
            val move=s.position.resolve(text)
            if(move==null) { state.value=s.copy(message="Not a legal move: $text"); onResult(EntryError.ILLEGAL) }
            else {
                if (commit(move.toString())) onResult(null)
                else onResult(if (state.value.clock?.phase == ClockPhase.PAUSED) EntryError.CLOCK_PAUSED else EntryError.TIME_EXPIRED)
            }
        }
        maybeEngine()
    }
    private suspend fun commit(uci: String): Boolean {
        val s=state.value; val g=s.game ?: return false
        val move=s.position.resolve(uci) ?: error("Engine returned an illegal move: $uci")
        val now = SystemClock.elapsedRealtime()
        if (s.clock != null && s.clock.phase != ClockPhase.RUNNING) return false
        val mover = if (s.position.board.sideToMove == Side.WHITE) ClockSide.WHITE else ClockSide.BLACK
        var clock = s.clock?.let { current ->
            if (current.phase == ClockPhase.RUNNING) current.switch(mover, now) else current
        }
        if (clock?.phase == ClockPhase.FLAGGED) {
            finishOnTime(s, clock)
            return false
        }
        val p=s.position.append(move)
        val result=p.automaticResult() ?: "*"
        if (result != "*" && clock != null) clock = clock.finish(now)
        val played=g.copy(moves=p.moves.joinToString(" "),result=result,undone=undoneAfterMove(movesOf(g.undone),uci).joinToString(" "),
            resultReason=if(result!="*") p.automaticResultReason() ?: "Game finished" else "",updated=System.currentTimeMillis())
            .withClock(clock, now)
        val saved=if(result!="*") ratings.rateFinishedGame(played) else played
        db.games().save(saved)
        revision++
        if(s.hintBusy) { hintJob?.cancel(); hintJob=null; engine.stop() }
        val highlightRevision=revision
        state.value=s.copy(
            game=saved,
            position=p,
            busy=false,
            engineError=null,
            hint=null,
            hintBusy=false,
            hintFailed=false,
            clock=clock,
            highlightMove=uci,
            resultEvent=if(result!="*") ResultEvent(result,p.automaticResultReason() ?: "Game finished") else null,
            message=if(result!="*") "Game finished · $result" else "${p.board.sideToMove.name.lowercase().replaceFirstChar(Char::titlecase)} to move${if(p.board.isKingAttacked) " · Check" else ""}"
        )
        viewModelScope.launch {
            delay(1200)
            if(revision==highlightRevision) state.value=state.value.copy(highlightMove=null)
        }
        Log.i("SquareChess","Committed ${p.moves.size}: $uci; FEN=${p.board.fen}")
        return true
    }
    private fun humanTurn(s: GameUi) = (s.position.board.sideToMove==Side.WHITE)==s.game!!.humanWhite
    fun maybeEngine() {
        maybeEvaluate()
        val s=state.value; val g=s.game ?: return
        if(!foreground || s.busy || g.result!="*" || g.mode!=GameMode.COMPUTER.name || humanTurn(s) ||
            s.clock?.phase?.let { it != ClockPhase.RUNNING } == true) return
        val token=revision
        state.value=s.copy(busy=true,engineError=null,message="Computer is thinking…")
        val evaluation=evalJob
        engineJob=viewModelScope.launch {
            try {
                // The player's move is rated first, so its label shows while the computer thinks.
                evaluation?.join()
                val started=SystemClock.elapsedRealtime()
                val best=engine.search(g.initialFen,s.position.moves,g.level)
                if(thinkingDelay && s.clock==null) {
                    val wait=thinkingDelayMs(s.position.board.legalMoves().size,Math.random())
                    delay(wait-(SystemClock.elapsedRealtime()-started))
                }
                commitLock.withLock { if(token==revision && foreground) commit(best) }
                maybeEvaluate()
            } catch(e: CancellationException) { throw e }
            catch(e: Exception) {
                if(token==revision) state.value=state.value.copy(
                    busy=false,
                    engineError=e.message ?: "Unknown engine error",
                    message="Computer unavailable. Retry from the menu."
                )
                Log.e("SquareChess","Engine failed",e)
            }
        }
    }
    /**
     * Analyses a finished game: rates every position from the first, so each move gets its label
     * and the engine's choice. The game's rating is not touched: it counted (or not) when it ended.
     */
    fun analyse() {
        val s=state.value; val g=s.game ?: return
        if(g.result=="*" || s.analysing || s.position.moves.isEmpty()) return
        backgrounded=false
        state.value=s.copy(analysing=true)
        maybeEvaluate()
    }
    /**
     * Rates the latest positions when the game has evaluation on: the one before the last move
     * too, when it is missing, because a move's label needs both. A finished game that is being
     * analysed, or already has evaluations, gets every position rated, also while it is reviewed.
     * One position at a time; each result is kept only while the game still contains that position.
     */
    private fun maybeEvaluate() {
        val s=state.value; val g=s.game ?: return
        if(evalJob?.isActive==true) return
        val finished=g.result!="*"
        val analysis=finished && (s.analysing || s.evals.isNotEmpty())
        if(if(analysis) backgrounded || !(foreground || reviewing) else !g.evaluationEnabled || !foreground) return
        val moves=s.position.moves
        val ply=(if(finished) (0..moves.size).firstOrNull { it !in s.evals }
            else listOf(moves.size-1,moves.size).firstOrNull { it>=0 && it !in s.evals })
        if(ply==null) { if(s.analysing) state.value=s.copy(analysing=false); return }
        val prefix=moves.take(ply)
        val position=if(ply==moves.size) s.position else ChessPosition(g.initialFen,prefix)
        evalJob=viewModelScope.launch {
            val eval=terminalEval(position) ?: try { engine.evaluate(g.initialFen,prefix) }
                catch(e: CancellationException) { throw e }
                catch(e: Exception) { Log.e("SquareChess","Evaluation failed",e); null }
            if(eval==null) { if(state.value.analysing) state.value=state.value.copy(analysing=false); return@launch }
            commitLock.withLock {
                val now=state.value; val game=now.game ?: return@withLock
                if(game.id!=g.id || now.position.moves.size<ply || now.position.moves.take(ply)!=prefix) return@withLock
                val evals=now.evals+(ply to eval)
                val encoded=encodeEvaluations(evals)
                db.games().setEvaluations(game.id,encoded)
                state.value=now.copy(game=game.copy(evaluations=encoded),evals=evals)
            }
            evalJob=null
            maybeEvaluate()
        }
    }
    /**
     * Asks the engine for a suggested move on the player's turn. The move is only shown, never
     * played, and the clock keeps running. A result for a position that has since changed is dropped.
     */
    fun requestHint() {
        val s=state.value; val g=s.game ?: return
        if(!foreground || !s.hintsAvailable() || !s.canEnterMove() || s.hintBusy) return
        val key=s.positionKey()
        val token=revision
        // Using a hint makes the game unrated; allowing hints at the start does not.
        val marked=if(!g.unrated && g.mode==GameMode.COMPUTER.name) g.copy(unrated=true,updated=System.currentTimeMillis()) else g
        if(marked!==g) viewModelScope.launch { commitLock.withLock {
            val current=state.value.game
            if(current?.id==marked.id && !current.unrated) {
                val saved=current.copy(unrated=true,updated=System.currentTimeMillis()).withClock(state.value.clock,SystemClock.elapsedRealtime())
                db.games().save(saved)
                state.value=state.value.copy(game=saved)
            }
        } }
        state.value=s.copy(hint=null,hintBusy=true,hintFailed=false)
        hintJob=viewModelScope.launch {
            val best=try { engine.hint(g.initialFen,s.position.moves) }
                catch(e: CancellationException) { throw e }
                catch(e: Exception) { Log.e("SquareChess","Hint failed",e); null }
            commitLock.withLock {
                val now=state.value
                if(token!=revision || now.positionKey()!=key || !now.hintBusy) return@withLock
                val move=best?.let { now.position.resolve(it) }
                if(best!=null && move==null) Log.e("SquareChess","Engine hint is not legal here: $best")
                state.value=if(move!=null) now.copy(hint=Hint(move.toString(),key),hintBusy=false)
                    else now.copy(hintBusy=false,hintFailed=true)
            }
        }
    }
    fun clearHint() {
        if(state.value.hintBusy) { hintJob?.cancel(); engine.stop() }
        hintJob=null
        state.value=state.value.copy(hint=null,hintBusy=false,hintFailed=false)
    }
    /** Takes back the last move (against the computer, its reply too). The moves stay in the timeline. */
    fun undo() = viewModelScope.launch { commitLock.withLock {
        val s=state.value; val g=s.game ?: return@withLock
        val played=s.position.moves.size
        moveInTimeline(played-undoCount(played,g.mode==GameMode.COMPUTER.name,humanTurn(s)))
    }; maybeEngine() }
    /** Puts back the next move taken back (against the computer, its reply too). */
    fun redo() = viewModelScope.launch { commitLock.withLock {
        val s=state.value; s.game ?: return@withLock
        if(s.undoneMoves().isEmpty()) return@withLock
        moveInTimeline(s.position.moves.size+1)
    }; maybeEngine() }
    /** Carries on the game from move [ply] of its timeline; later moves are kept, as after Undo. */
    fun playFrom(ply: Int) = viewModelScope.launch { commitLock.withLock { moveInTimeline(ply) }; maybeEngine() }
    private suspend fun moveInTimeline(requested: Int) {
        val s=state.value; val g=s.game ?: return
        invalidate()
        val now = SystemClock.elapsedRealtime()
        val settledClock = s.clock?.settled(now)
        if (settledClock?.phase == ClockPhase.FLAGGED) {
            finishOnTime(s, settledClock)
            return
        }
        val line=s.position.moves+s.undoneMoves()
        val computer=g.mode==GameMode.COMPUTER.name
        val ply=timelineTarget(requested,line.size,computer,g.humanWhite,s.position.initialFen)
        if(ply==s.position.moves.size && g.result=="*") return
        val moves=line.take(ply)
        val position = ChessPosition(s.position.initialFen, moves)
        if(position.moves.size!=moves.size) return
        val clock = settledClock?.copy(
            active = if (position.board.sideToMove == Side.WHITE) ClockSide.WHITE else ClockSide.BLACK,
            phase = ClockPhase.PAUSED,
            anchorMs = 0,
            interrupted = false
        )
        // Back at the end of a finished line, the game is finished again; anywhere else it carries on.
        val result=position.automaticResult() ?: "*"
        // Taking a move back makes a game against the computer unrated (a rating already given stays).
        val back=ply<s.position.moves.size
        val saved=g.copy(moves=moves.joinToString(" "),undone=line.drop(ply).joinToString(" "),result=result,
            resultReason=if(result!="*") position.automaticResultReason() ?: "Game finished" else "",updated=System.currentTimeMillis(),
            evaluations=encodeEvaluations(s.evals.filterKeys { it<=moves.size }),unrated=g.unrated || (computer && back))
            .withClock(clock, now)
        db.games().save(saved)
        load(saved, recoverClock=false)
    }
    fun end(result: String, reason: String = "Result recorded") = viewModelScope.launch { commitLock.withLock {
        val s=state.value
        val g=s.game ?: return@withLock
        if(g.result!="*") return@withLock
        val now = SystemClock.elapsedRealtime()
        val currentClock = s.clock?.settled(now)
        if (currentClock?.phase == ClockPhase.FLAGGED) {
            finishOnTime(s, currentClock)
            return@withLock
        }
        invalidate()
        val clock = currentClock?.finish(now)
        val saved=ratings.rateFinishedGame(g.copy(result=result,resultReason=reason,updated=System.currentTimeMillis()).withClock(clock, now))
        db.games().save(saved)
        state.value=s.copy(game=saved,clock=clock,busy=false,engineError=null,resultEvent=ResultEvent(result,reason),message="Game finished · $result")
    } }
    fun setOrientation(flipped: Boolean) = viewModelScope.launch { commitLock.withLock {
        val g=state.value.game ?: return@withLock
        val saved=g.copy(orientationFlipped=flipped).withClock(state.value.clock,SystemClock.elapsedRealtime())
        db.games().save(saved)
        state.value=state.value.copy(game=saved)
    } }
    /**
     * Save for later: a copy of the game as it is now, or at [ply] while reviewing, listed on Home
     * under [name]. The copy never counts for the game rating, so it cannot be rated twice, and it
     * is dated just before the open game, which stays the one to continue.
     */
    fun saveForLater(name: String, ply: Int? = null) = viewModelScope.launch { commitLock.withLock {
        val g=state.value.game ?: return@withLock
        val now=SystemClock.elapsedRealtime()
        val current=g.withClock(state.value.clock,now)
        val moves=ply?.let { movesOf(current.moves+" "+current.undone).take(it).joinToString(" ") } ?: current.moves
        val atEnd=ply==null || moves==current.moves
        val copy=current.copy(id=UUID.randomUUID().toString(),moves=moves,undone="",
            result=if(atEnd) current.result else "*",resultReason=if(atEnd) current.resultReason else "",
            unrated=true,ratingBefore=null,ratingAfter=null,ratingChange=null,ratingOpponent=null,ratingProvisional=null,
            savedName=name.trim().take(SAVED_NAME_MAX).ifEmpty { null },updated=g.updated-1)
        db.games().save(if(atEnd) copy else copy.withClock(null,now))
    } }
    fun acknowledgeResult() { state.value=state.value.copy(resultEvent=null) }
    data class ImportSummary(val imported: Int, val duplicates: Int, val failures: List<String>)
    /** Adds the games in [pgn] to the history. The open game is not changed. */
    suspend fun importGames(pgn: String): ImportSummary = withContext(Dispatchers.Default) {
        val parsed = parsePgnLibrary(pgn)
        val fresh = withoutDuplicates(parsed.games, db.games().allOldestFirst())
        fresh.forEach { db.games().save(it) }
        ImportSummary(fresh.size, parsed.games.size - fresh.size, parsed.failures)
    }
    /** Adds a finished game made elsewhere (a scanned scoresheet) to the history. */
    suspend fun saveGame(game: SavedGame) = withContext(Dispatchers.IO) { db.games().save(game) }
    suspend fun gamesForExport(mode: ExportModeFilter, period: ExportPeriod) =
        selectForExport(db.games().allOldestFirst(), mode, period)
    fun delete(game: SavedGame) = viewModelScope.launch { commitLock.withLock {
        val open=state.value.game?.id==game.id
        if(open) invalidate()
        db.games().delete(game.id)
        SyncManager.get(getApplication()).gameDeleted(game.id)
        if(open) {
            // Show the next most recent game, as a fresh start would.
            val next=db.games().latest()
            if(next!=null) load(next) else state.value=GameUi(ready=true)
        }
    } }
    /**
     * A sync brought a newer copy of the open game from another device, or its deletion. The
     * screen shows the newer copy, so a stale one is never saved over it.
     */
    fun reloadAfterSync(gameIds: Set<String>) = viewModelScope.launch {
        commitLock.withLock {
            val open=state.value.game ?: return@withLock
            if(open.id !in gameIds) return@withLock
            val fresh=db.games().get(open.id)
            if(fresh!=null && fresh.updated<=open.updated) return@withLock
            if(fresh!=null) load(fresh)
            else db.games().latest()?.let { load(it) } ?: run { invalidate(); state.value=GameUi(ready=true) }
        }
    }
    fun pauseClock() = viewModelScope.launch { commitLock.withLock { pauseClockLocked(interrupted=false) } }
    fun resumeClock() = viewModelScope.launch {
        commitLock.withLock {
            val s = state.value
            val clock = s.clock ?: return@withLock
            if (s.game?.result != "*" || clock.phase != ClockPhase.PAUSED) return@withLock
            val now = SystemClock.elapsedRealtime()
            val resumed = clock.resume(now)
            val saved = requireNotNull(s.game).withClock(resumed, now)
            db.games().save(saved)
            val side = if (resumed.active == ClockSide.WHITE) "White" else "Black"
            state.value = s.copy(game=saved, clock=resumed, message="$side to move")
        }
        ensureClockCheckpointing()
        maybeEngine()
    }
    fun clockExpired() = viewModelScope.launch { commitLock.withLock {
        val s = state.value
        val game = s.game ?: return@withLock
        if (game.result != "*") return@withLock
        val clock = s.clock?.settled(SystemClock.elapsedRealtime()) ?: return@withLock
        if (clock.phase == ClockPhase.FLAGGED) finishOnTime(s, clock)
    } }
    fun background() {
        foreground=false
        backgrounded=true
        invalidate()
        viewModelScope.launch { commitLock.withLock { pauseClockLocked(interrupted=true) } }
    }
    /** Paused to review the game: like [pauseForNavigation], but analysis of a finished game goes on. */
    fun pauseForReview(): Job {
        val job=pauseForNavigation()
        reviewing=true
        maybeEvaluate()
        return job
    }
    /** Returns the save job, so the app can wait for it before it closes. */
    fun pauseForNavigation(): Job {
        foreground=false
        reviewing=false
        invalidate()
        return viewModelScope.launch { commitLock.withLock { pauseClockLocked(interrupted=false) } }
    }
    fun foreground() { foreground=true; backgrounded=false; ensureClockCheckpointing(); maybeEngine() }
    private fun ensureClockCheckpointing() {
        if (!foreground || state.value.clock?.phase != ClockPhase.RUNNING) {
            clockCheckpointJob?.cancel()
            clockCheckpointJob=null
            return
        }
        if (clockCheckpointJob?.isActive == true) return
        clockCheckpointJob=viewModelScope.launch {
            while (isActive) {
                delay(CLOCK_CHECKPOINT_INTERVAL_MS)
                val keepRunning=commitLock.withLock {
                    val s=state.value
                    val game=s.game ?: return@withLock false
                    val clock=s.clock ?: return@withLock false
                    if (!foreground || clock.phase != ClockPhase.RUNNING || game.result != "*") return@withLock false
                    val now=SystemClock.elapsedRealtime()
                    val settled=clock.settled(now)
                    if (settled.phase == ClockPhase.FLAGGED) finishOnTime(s,settled)
                    else {
                        val checkpoint=game.withClock(settled,now)
                        db.games().save(checkpoint)
                        // Persist recovery data without invalidating the board every second.
                        // Other saves settle the live clock instead of reusing this snapshot.
                    }
                    settled.phase == ClockPhase.RUNNING
                }
                if (!keepRunning) break
            }
        }
    }
    private suspend fun pauseClockLocked(interrupted: Boolean) {
        val s = state.value
        val game = s.game ?: return
        val current = s.clock ?: return
        if (current.phase != ClockPhase.RUNNING) return
        invalidate()
        val now = SystemClock.elapsedRealtime()
        val paused = current.pause(now, interrupted)
        if (paused.phase == ClockPhase.FLAGGED) {
            finishOnTime(s, paused)
            return
        }
        val saved = game.withClock(paused, now)
        db.games().save(saved)
        state.value = s.copy(game=saved, clock=paused, busy=false, message=clockPauseMessage(paused))
    }
    private suspend fun finishOnTime(s: GameUi, clock: ClockState) {
        val game = s.game ?: return
        if (game.result != "*") return
        clockCheckpointJob=null
        revision++
        engine.stop()
        engineJob = null
        hintJob?.cancel()
        hintJob = null
        val flagged = clock.active
        val opponent=if(flagged==ClockSide.WHITE) Side.BLACK else Side.WHITE
        val result = if (s.position.provenUnableToMate(opponent)) "1/2-1/2"
            else if (flagged == ClockSide.WHITE) "0-1" else "1-0"
        val reason = "${flagged.name.lowercase().replaceFirstChar(Char::titlecase)} ran out of time"
        val saved = ratings.rateFinishedGame(game.copy(result=result,resultReason=reason,updated=System.currentTimeMillis()).withClock(clock,SystemClock.elapsedRealtime()))
        db.games().save(saved)
        state.value=s.copy(game=saved,clock=clock,busy=false,engineError=null,hint=null,hintBusy=false,hintFailed=false,
            resultEvent=ResultEvent(result,reason),message="Time expired · $result")
    }
    override fun onCleared() { engine.stop(); super.onCleared() }
}

private const val CLOCK_CHECKPOINT_INTERVAL_MS = 1_000L

fun clockPauseMessage(clock: ClockState) =
    if (clock.interrupted) "Clock paused · App was interrupted" else "Clock paused · Resume when ready"
