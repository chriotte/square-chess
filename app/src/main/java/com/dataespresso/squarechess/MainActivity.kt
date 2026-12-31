package com.dataespresso.squarechess

import android.annotation.SuppressLint
import android.os.Bundle
import android.os.Build
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.activity.viewModels
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.core.content.FileProvider
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import android.content.Context
import com.github.bhlangonijr.chesslib.Side
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.github.bhlangonijr.chesslib.Square
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException

@OptIn(ExperimentalLayoutApi::class)
class MainActivity: ComponentActivity() {
    private val vm: GameViewModel by viewModels()
    internal val puzzles: PuzzleViewModel by viewModels()
    private var gameVisible=false
    /** A puzzle is on screen: typed moves go to it instead of the game. */
    private var puzzleVisible=false
    private var modalVisible=false
    private var reviewing=false
    /** Text mode is on: the game has a text field of its own, so keys are not taken as a typed move. */
    private var textModeShown=false
    private var blockedNotation=false
    private val consumedKeys=mutableSetOf<Int>()
    private var draft by mutableStateOf(NotationDraft())
    private var entryPromotions by mutableStateOf<List<String>>(emptyList())
    private var flip by mutableStateOf(false)
    /** Gamepad play (Gamepad.kt): the cursor on the board, and what the other buttons do on the screen shown. */
    private val boardCursor=BoardCursor()
    private var gamepadActions=GamepadActions()
    private val settingsStore by lazy { SettingsStore(this) }
    /** Optional sign-in and sync; it does nothing on the network until the player signs in. */
    private val sync by lazy { SyncManager.get(this) }
    private var settings by mutableStateOf(AppSettings())
    /** A puzzle link (squarechess.org/p/CODE) that opened the app, waiting to be opened. */
    private var linkedPuzzle by mutableStateOf<String?>(null)
    private fun readLink(intent: Intent?) {
        val uri=intent?.data ?: return
        if(ONLINE) puzzleCodeFromLink(uri.scheme,uri.host,uri.path)?.let { linkedPuzzle=it }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); readLink(intent) }
    private val sounds by lazy { MoveSounds() }
    /** Replayed game facts by game and save time, so each finished game is replayed once per process. */
    private val factsCache=java.util.concurrent.ConcurrentHashMap<Pair<String,Long>,Any>()
    private val stickerFacts: (SavedGame) -> GameFacts? = { game ->
        val key=game.id to game.updated
        val hit=factsCache[key]
        if(hit!=null) hit as? GameFacts else gameFacts(game).also { factsCache[key]=it ?: Unit }
    }
    // Android 8–12: apply the language chosen in Settings (Android 13+ does this itself).
    override fun attachBaseContext(newBase: Context) { super.attachBaseContext(LanguageSetting.wrap(newBase)) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings=settingsStore.load()
        if(savedInstanceState==null) readLink(intent)
        // The dark window background would flash on e-paper before the first frame.
        if(settings.eink) window.decorView.setBackgroundColor(android.graphics.Color.WHITE)
        enableEdgeToEdge()
        // Android 8 has no display cut-out API (and no cut-outs).
        if (Build.VERSION.SDK_INT >= 28) window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30)
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        hideSystemBars()
        setContent {
            SquareChessTheme(eink=settings.eink,world=settings.world) { CompositionLocalProvider(LocalPieceSet provides settings.shownPieceSet,LocalBoardCursor provides boardCursor) {
                val palette=LocalPalette.current
                val world=LocalWorld.current
                val s by vm.state.collectAsState()
                SideEffect { vm.thinkingDelay=settings.thinkingDelay }
                val puzzleUi by puzzles.state.collectAsState()
                val prefs=settings
                val allGames by vm.history.collectAsState(initial=emptyList())
                val recentGames=remember(allGames) { recentGames(allGames) }
                val savedGames=remember(allGames) { savedForLater(allGames) }
                // Stickers are worked out from saved games and puzzle progress, only with Playful extras on.
                // A game counts when it ends, so the games are not replayed after every move.
                var earned by remember { mutableStateOf<Set<Sticker>>(emptySet()) }
                val finishedKey=remember(allGames) { allGames.filter { it.result!="*" }.map { it.id to it.updated } }
                LaunchedEffect(finishedKey,puzzleUi.totals,settings.showPlayroom) {
                    if(!settings.showPlayroom) return@LaunchedEffect
                    earned=withContext(Dispatchers.Default) {
                        val progress=appChessDatabase(this@MainActivity).puzzleProgress().all()
                        // The pack is read only once Puzzles has been opened; until then the two theme stickers wait.
                        val themes=PuzzleCatalog.cached()?.associate { it.id to it.themes }
                        earnedStickers(allGames,progress,themes,stickerFacts)
                    }
                }
                fun saveSettings(value: AppSettings) { settings=value; settingsStore.save(value) }
                val accountUi by sync.state.collectAsState()
                // Data from the account's other devices: open screens show it, so a stale copy is never saved over it.
                LaunchedEffect(Unit) {
                    sync.changes.collect { changes ->
                        if(changes.playroom) settings=settingsStore.load()
                        if(changes.puzzles || changes.trainingLevel || changes.training) puzzles.reloadAfterSync()
                        if(changes.games.isNotEmpty()) vm.reloadAfterSync(changes.games)
                    }
                }
                val haptics=LocalHapticFeedback.current
                // Sound and vibration only for a move just added to the same game, never on load or undo.
                var soundKey by remember { mutableStateOf<Pair<String?,Int>?>(null) }
                LaunchedEffect(s.game?.id,s.position.moves.size) {
                    val key=s.game?.id to s.position.moves.size
                    val previous=soundKey; soundKey=key
                    if(previous!=null && previous.first==key.first && key.second==previous.second+1) {
                        val kind=lastMoveSound(s.position)
                        if(kind!=null && prefs.sound) sounds.play(kind)
                        if(prefs.haptics) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                }
                var screen by rememberSaveable { mutableStateOf("home") }
                // Online games (Play Store app): the open game, a friend to challenge, and how many games wait for you.
                var onlineGameId by rememberSaveable { mutableLongStateOf(0L) }
                var onlineChallenge by rememberSaveable { mutableStateOf<String?>(null) }
                var onlineChallengeGroup by rememberSaveable { mutableStateOf<Long?>(null) }
                // Clubs (Play Store app): where to open them, from a link or a tile.
                var clubsStart by rememberSaveable { mutableStateOf<String?>(null) }
                var onlineWaitingCount by remember { mutableIntStateOf(0) }
                // An install from squarechess.org (not from Google Play) hears about a newer version, once a day, while signed in.
                var websiteRelease by remember { mutableStateOf<WebsiteRelease?>(null) }
                if(ONLINE) LaunchedEffect(accountUi.signedIn) {
                    if(!accountUi.signedIn || !checksWebsiteUpdates(this@MainActivity)) return@LaunchedEffect
                    val day=System.currentTimeMillis()/86_400_000
                    val p=getSharedPreferences("website_update",MODE_PRIVATE)
                    if(p.getLong("checked",-1)==day) { websiteRelease=p.getString("version",null)?.let { v -> WebsiteRelease(v,p.getInt("code",0)) }?.takeIf { it.versionCode>BuildConfig.VERSION_CODE }; return@LaunchedEffect }
                    val found=latestWebsiteRelease() ?: return@LaunchedEffect
                    p.edit().putLong("checked",day).putString("version",found.version).putInt("code",found.versionCode).apply()
                    websiteRelease=found.takeIf { it.versionCode>BuildConfig.VERSION_CODE }
                }
                if(ONLINE) LaunchedEffect(screen=="home",accountUi.signedIn) {
                    if(screen=="home" && accountUi.signedIn) onlineWaitingCount=onlineWaiting(sync) ?: onlineWaitingCount
                }
                // My puzzles (Play Store app): received puzzles not opened yet, and the puzzle being made or changed.
                var puzzlesWaiting by remember { mutableIntStateOf(0) }
                if(ONLINE) LaunchedEffect(screen=="puzzles",accountUi.signedIn) {
                    if(screen=="puzzles" && accountUi.signedIn) runCatching { withContext(Dispatchers.IO) { myPuzzlesApi(sync).inbox().count { !it.seen } } }
                        .onSuccess { puzzlesWaiting=it }
                }
                var makerFen by rememberSaveable { mutableStateOf(START_FEN) }
                var makerEdit by remember { mutableStateOf<MyPuzzle?>(null) }
                // Which puzzle the maker changes, kept when the screen turns (makerEdit itself is not saved).
                var makerEditCode by rememberSaveable { mutableStateOf<String?>(null) }
                // Where Back from the position editor goes: Home, or the puzzle screens it was opened from.
                var editorReturn by rememberSaveable { mutableStateOf("home") }
                val playCustom={ run: CustomRun -> puzzles.open(); puzzles.startCustom(run); screen="puzzles" }
                // A puzzle link: open the puzzle or set (anyone can, signed in or not).
                if(ONLINE) LaunchedEffect(linkedPuzzle) {
                    val code=linkedPuzzle ?: return@LaunchedEffect
                    linkedPuzzle=null
                    runCatching { withContext(Dispatchers.IO) { myPuzzlesApi(sync).open(code) } }
                        .onSuccess { if(it.puzzles.isNotEmpty()) playCustom(it) }
                        .onFailure { e -> android.widget.Toast.makeText(this@MainActivity,
                            getString(if(e is SyncError.Offline) R.string.mp_offline else R.string.mp_no_puzzle),android.widget.Toast.LENGTH_LONG).show() }
                }
                var dialog by rememberSaveable { mutableStateOf("") }
                // The new-game dialog's choices (GameDialogs.kt).
                val setup=rememberSaveable(saver=NewGameSetup.Saver) { NewGameSetup() }
                var resultDialog by remember { mutableStateOf<ResultEvent?>(null) }
                var standaloneClock by rememberSaveable(stateSaver=clockStateSaver) {
                    mutableStateOf(ClockState(ClockConfig(300_000,0)))
                }
                var standaloneStartSide by rememberSaveable { mutableStateOf(ClockSide.WHITE) }
                val ratingPrefs=remember { TrainingPrefs(getSharedPreferences(Players.prefsName(this@MainActivity,PuzzleViewModel.PREFS),MODE_PRIVATE)) }
                // The position editor's board, and whether the new game starts from it.
                var editorFen by rememberSaveable { mutableStateOf(START_FEN) }
                val coroutineScope=rememberCoroutineScope()
                val fenPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    if(uri!=null) {
                        setup.fen=null
                        setup.fenError=null
                        setup.fenReading=true
                        coroutineScope.launch {
                            try {
                                setup.fen=loadFenDocument(uri)
                            } catch(e: IOException) {
                                setup.fenError=getString(R.string.file_read_failed,e.message ?: getString(R.string.io_error))
                            } catch(e: SecurityException) {
                                setup.fenError=getString(R.string.file_permission_denied)
                            } catch(e: IllegalArgumentException) {
                                setup.fenError=e.message?.let { "${getString(R.string.fen_invalid)}\n$it" } ?: getString(R.string.fen_invalid)
                            } finally {
                                setup.fenReading=false
                            }
                        }
                    }
                }
                var reviewPly by rememberSaveable(s.game?.id) { mutableStateOf<Int?>(null) }
                // Board only stays on (a setting); Back or a tap on its line shows the buttons until the next move.
                var boardOnlyPeek by remember(s.game?.id) { mutableStateOf(false) }
                LaunchedEffect(s.position.moves.size) { boardOnlyPeek=false }
                var pendingDelete by remember { mutableStateOf<SavedGame?>(null) }
                var exportMode by rememberSaveable { mutableStateOf(ExportModeFilter.ALL) }
                var exportPeriod by rememberSaveable { mutableStateOf(ExportPeriod.ALL_TIME) }
                var exportMessage by remember { mutableStateOf<String?>(null) }
                val exportSaver=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/x-chess-pgn")) { uri ->
                    if(uri!=null) coroutineScope.launch {
                        exportMessage=try {
                            val count=writeExport(uri,exportMode,exportPeriod)
                            resources.getQuantityString(R.plurals.export_saved,count,count)
                        } catch(e: Exception) { getString(R.string.export_failed,e.message ?: getString(R.string.io_error)) }
                    }
                }
                var importMessage by remember { mutableStateOf<String?>(null) }
                var importing by remember { mutableStateOf(false) }
                val importPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    if(uri!=null) coroutineScope.launch {
                        importing=true
                        importMessage=try {
                            vm.importGames(readTextDocument(uri,MAX_PGN_IMPORT_BYTES)).let { importSummaryText(resources,it.imported,it.duplicates,it.failures) }
                        } catch(e: Exception) { getString(R.string.import_failed,e.message ?: getString(R.string.io_error)) }
                        finally { importing=false }
                    }
                }
                val openGame={ g: SavedGame -> flip=defaultFlipFor(g); reviewPly=null; vm.resume(g); screen="game" }
                fun openNewGame(mode: GameMode) { setup.reset(mode); dialog="new" }
                // Review: the board steps through the game while the game itself waits.
                val startReview={ beginReview(); draft=NotationDraft(); reviewPly=s.position.moves.size; vm.pauseForReview(); Unit }
                val endReviewHere={ endReview(); reviewPly=null; vm.foreground() }
                SideEffect {
                    gamepadActions=GamepadActions(
                        menu={ if(screen=="game") dialog="menu" },
                        boardOnly={
                            // Select: the buttons and Board only, by turns (the setting is switched on the first time).
                            if(boardOnlyShown(s,prefs,reviewPly)) boardOnlyPeek=!boardOnlyPeek
                            else if(!prefs.textMode && reviewPly==null && s.game?.result=="*" && s.clock==null) { saveSettings(settings.copy(boardOnly=true)); boardOnlyPeek=false }
                        },
                        hint={ if(s.hintsAvailable() && s.canEnterMove()) { if(s.visibleHint()!=null) vm.clearHint() else vm.requestHint() } },
                        flip={ flip=!flip; vm.setOrientation(flip) },
                        // L1 from the live game starts a review one move back; the d-pad's up and down
                        // (±1000) go to the start and the end.
                        step={ delta ->
                            val moves=s.timelineMoves().size
                            val ply=reviewPly
                            if(ply==null) { if(delta<0 && s.position.moves.isNotEmpty() && !s.busy) { startReview(); reviewPly=(s.position.moves.size-1).coerceAtLeast(0) } }
                            else reviewPly=(ply+delta).coerceIn(0,moves)
                        })
                }
                // Home on colour screens (tiles) and on e-ink (a plain list) does the same things.
                val homeActions=HomeActions(
                    onContinue={ flip=defaultFlipFor(s.game); reviewPly=null; screen="game"; vm.foreground() },
                    onComputer={ openNewGame(GameMode.COMPUTER) },
                    onPuzzles={ vm.pauseForNavigation(); screen="puzzles" },
                    onTwoPlayers={ openNewGame(GameMode.LOCAL_TWO_PLAYER) },
                    onRecord={ openNewGame(GameMode.PHYSICAL_BOARD_RECORDING) },
                    onSetUp={ editorFen=START_FEN; editorReturn="home"; screen="editor" },
                    onClock={ screen="standaloneClock" },
                    onHistory={ screen="history" }, onSettings={ screen="settings" },
                    onHelp={ screen="help"; vm.pauseForNavigation() }, onClose={ finish() },
                    onBuddy={ screen="buddy" }, onPlayers={ screen="players" },
                    onSwitchPlayer={ id -> lifecycleScope.launch { vm.pauseForNavigation().join(); Players.switchTo(this@MainActivity,id) } },
                    onOpenGame=openGame,
                    saved=savedGames, onDeleteSaved={ pendingDelete=it },
                    online=ONLINE, onlineWaiting=if(accountUi.signedIn) onlineWaitingCount else 0,
                    onOnline={ onlineChallenge=null; onlineChallengeGroup=null; screen="online"; vm.pauseForNavigation() },
                    club=if(ONLINE) accountUi.club else null,
                    onClub={ clubsStart=null; screen="clubs"; vm.pauseForNavigation() },
                    update=websiteRelease
                )
                LaunchedEffect(screen,s.game?.id) { if(screen=="game") flip=defaultFlipFor(s.game) }
                LaunchedEffect(s.resultEvent) { s.resultEvent?.let { resultDialog=it } }
                LaunchedEffect(screen, s.positionKey(), s.busy, dialog, resultDialog) {
                    // The puzzle screen has its own draft rule below.
                    if(screen=="puzzles") return@LaunchedEffect
                    if(screen!="game" || !s.canEnterMove() || dialog.isNotEmpty() || resultDialog!=null ||
                        (draft.positionKey!=null && draft.positionKey!=s.positionKey())) {
                        draft=NotationDraft(); entryPromotions=emptyList()
                    }
                }
                // Also after the process was ended: the restored Puzzles screen loads the pack and the saved puzzle.
                LaunchedEffect(screen) { if(screen=="puzzles") puzzles.open() }
                // A typed move belongs to one puzzle position: a new position (or no puzzle) clears it.
                LaunchedEffect(screen, puzzleUi.entryKey(), puzzleUi.session?.state) {
                    if(screen=="puzzles" && (puzzleUi.session?.state!=PuzzleState.SOLVING ||
                        (draft.positionKey!=null && draft.positionKey!=puzzleUi.entryKey()))) {
                        draft=NotationDraft(); entryPromotions=emptyList()
                    }
                }
                gameVisible=screen=="game"; reviewing=reviewPly!=null; textModeShown=prefs.textMode
                puzzleVisible=screen=="puzzles" && puzzleUi.session!=null
                modalVisible=dialog.isNotEmpty() || resultDialog!=null || entryPromotions.isNotEmpty()
                BackHandler(draft.text.isNotEmpty()) { draft=NotationDraft() }
                Surface(Modifier.fillMaxSize(),color=palette.background) {
                    // The world is drawn behind Home and the menus, never behind a board. Screens with
                    // text straight on the page get a veil, so the text stays easy to read.
                    val boardScreen=screen=="game" || screen=="standaloneClock" || screen=="editor" || screen=="maker" || (screen=="puzzles" && puzzleUi.session!=null)
                    if(world!=World.CLASSIC && !boardScreen)
                        WorldBackground(world,Modifier.fillMaxSize(),veil=if(screen=="home") 0f else 0.82f)
                    // Home/history keep a conventional cutout inset. The game header
                    // handles the actual camera rectangle, using the space beside it.
                    Box(
                        Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.displayCutout.only(
                                if (screen == "game" || puzzleVisible) WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
                                else WindowInsetsSides.Horizontal + WindowInsetsSides.Vertical
                            ))
                            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                            .imePadding()
                    ) {
                        when(screen) {
                            // Colour screens get tiles; e-ink keeps the plain list below, which suits e-paper.
                            "home" -> if(!palette.eink) TileHome(s.game,settings,earned,recentGames,homeActions)
                                else EinkHome(s.game,settings,earned,recentGames,homeActions)
                            "editor" -> {
                                BackHandler { screen=editorReturn }
                                // The new-game dialog opens over the editor; Cancel returns to it, Start opens the game.
                                PositionEditorScreen(editorFen,prefs,onBack={screen=editorReturn},onPlay={ fen,mode ->
                                    editorFen=fen; openNewGame(mode); setup.fen=fen; setup.fromEditor=true
                                },onMakePuzzle=if(ONLINE && accountUi.signedIn) { fen -> editorFen=fen; makerFen=fen; makerEdit=null; makerEditCode=null; screen="maker" } else null)
                            }
                            "mypuzzles" -> if(ONLINE) {
                                BackHandler { screen="puzzles" }
                                MyPuzzlesScreen(sync,accountUi.signedIn,onExit={screen="puzzles"},onSignIn={screen="account"},
                                    onMake={ editorFen=START_FEN; editorReturn="mypuzzles"; screen="editor" },
                                    onEdit={ p -> makerFen=p.fen; makerEdit=p; makerEditCode=p.code; screen="maker" },onSolve=playCustom)
                            } else LaunchedEffect(Unit) { screen="home" }
                            "maker" -> if(ONLINE) {
                                BackHandler { screen="mypuzzles" }
                                PuzzleMakerScreen(sync,accountUi.signedIn,makerFen,makerEdit,makerEditCode,prefs,onBack={screen="mypuzzles"},onSignIn={screen="account"},
                                    onChangePosition={ fen -> editorFen=fen; editorReturn="maker"; screen="editor" },onSolve=playCustom,
                                    onMakeAnother={ fen -> editorFen=fen; editorReturn="mypuzzles"; screen="editor" })
                            } else LaunchedEffect(Unit) { screen="home" }
                            "buddy" -> {
                                BackHandler { screen="home" }
                                // Opening the buddy screen shows every sticker, so none is new any more.
                                LaunchedEffect(earned) { if(!settings.seenStickers.containsAll(earned)) saveSettings(settings.copy(seenStickers=settings.seenStickers+earned)) }
                                BuddyScreen(settings,earned,onChange={ saveSettings(it) },onExit={screen="home"},
                                    clubUnlockOff=remember(settings) { SyncManager.get(this@MainActivity).clubUnlockOff })
                            }
                            "players" -> {
                                BackHandler { screen="home" }
                                PlayersScreen(onSwitch={ id -> lifecycleScope.launch { vm.pauseForNavigation().join(); Players.switchTo(this@MainActivity,id) } },
                                    onExit={screen="home"},onAccount={screen="account"})
                            }
                            "history" -> HistoryScreen(allGames,importing,onHome={screen="home"},onImport={importPicker.launch(arrayOf("*/*"))},
                                onExport={dialog="export"},onOpen=openGame,onDelete={ pendingDelete=it },
                                // Scan a scoresheet is tried out in the dev app first.
                                onScan=if(BuildConfig.DEV_BUILD) { { screen="scan" } } else null)
                            "scan" -> if(BuildConfig.DEV_BUILD) ScoresheetScreen(prefs,
                                onExit={screen="history"},
                                onSave={ g -> lifecycleScope.launch { vm.saveGame(g); openGame(g) } })
                                else LaunchedEffect(Unit) { screen="history" }
                            "settings" -> {
                              BackHandler { screen="home" }
                              SettingsScreen(settings,onChange={ saveSettings(it) },onExit={screen="home"},
                                language=remember { LanguageSetting.chosen(this@MainActivity) },
                                onLanguage={ LanguageSetting.set(this@MainActivity,it) },
                                account=accountUi,onAccount={screen="account"},onPlayers={screen="players"})
                            }
                            "online" -> {
                                BackHandler { screen="home" }
                                OnlineScreen(sync,accountUi.signedIn,onExit={screen="home"},onSignIn={screen="account"},
                                    onOpenGame={ id -> onlineGameId=id; screen="onlinegame" },challengeFirst=onlineChallenge,challengeGroup=onlineChallengeGroup)
                            }
                            "clubs" -> if(ONLINE) {
                                ClubsScreen(sync,accountUi.signedIn,accountUi.managed,clubsStart,onExit={screen="home"},onSignIn={screen="account"},
                                    onStart={ start -> when(start) {
                                        is ClubStart.Chapter -> { puzzles.startChapter(start.id); screen="puzzles" }
                                        is ClubStart.Theme -> { puzzles.startTag(start.tag); screen="puzzles" }
                                        is ClubStart.Computer -> { screen="home"; openNewGame(GameMode.COMPUTER); setup.level=maxOf(setup.level,start.level.coerceIn(1,10)) }
                                        ClubStart.Puzzles -> { puzzles.openView(PuzzleView.HOME); screen="puzzles" }
                                        is ClubStart.PuzzleSet -> lifecycleScope.launch {
                                            runCatching { withContext(Dispatchers.IO) { myPuzzlesApi(sync).open(start.code) } }.onSuccess(playCustom)
                                                .onFailure { e -> android.widget.Toast.makeText(this@MainActivity,
                                                    getString(if(e is SyncError.Offline) R.string.mp_offline else R.string.mp_no_puzzle),android.widget.Toast.LENGTH_LONG).show() }
                                        }
                                    } },
                                    onChallenge={ name, group -> onlineChallenge=name; onlineChallengeGroup=group; screen="online" })
                            } else LaunchedEffect(Unit) { screen="home" }
                            "onlinegame" -> {
                                BackHandler { screen="online" }
                                OnlineGameScreen(sync,onlineGameId,prefs,onExit={screen="online"},
                                    onPlayAgain={ name -> onlineChallenge=name; screen="online" })
                            }
                            "account" -> {
                              BackHandler { screen="settings" }
                              AccountScreen(accountUi,sync,backupFiles,onExit={screen="settings"},onClubs={ clubsStart=null; screen="clubs" })
                            }
                            "puzzles" -> PuzzleScreens(puzzleUi,puzzles,prefs,draft,earned,
                                myPuzzles=ONLINE && accountUi.signedIn,myPuzzlesWaiting=puzzlesWaiting,
                                onClearDraft={draft=NotationDraft()},onPlayDraft={submitDraft()},cancelDraft=::cancelDraft,onScreen={screen=it})
                            "help" -> HelpAboutScreen(s.game?.mode,onExit={screen="home"})
                            "standaloneClock" -> StandaloneClockScreen(
                                clock=standaloneClock,
                                startSide=standaloneStartSide,
                                onClockChange={standaloneClock=it},
                                onStartSideChange={standaloneStartSide=it},
                                onConfigure={config,side->
                                    standaloneStartSide=side
                                    standaloneClock=ClockState(config,active=side)
                                },
                                onBack={screen="home"},
                                latestClock={standaloneClock}
                            )
                            else -> GameScreen(s,vm,prefs,earned,flip,draft,reviewPly,onReviewPly={reviewPly=it},
                                onStartReview=startReview,onEndReview=endReviewHere,onDialog={dialog=it},
                                onLeave={ screen="home"; dialog=""; vm.pauseForNavigation() },
                                onClearDraft={draft=NotationDraft()},onPlayDraft={submitDraft()},cancelDraft=::cancelDraft,
                                boardOnlyPeek=boardOnlyPeek,onExitBoardOnly={ boardOnlyPeek=true })
                        }
                    }
                }
                val closeDialog={ dialog="" }
                when(dialog) {
                    "new" -> NewGameDialog(setup,ratingPrefs,onPickFen={fenPicker.launch(arrayOf("*/*"))},onDismiss=closeDialog,onStart={
                        val selectedClockPreset=CLOCK_PRESETS.firstOrNull { it.label==setup.clockPreset }
                            ?: error("Unknown time control: ${setup.clockPreset}")
                        val clockConfig=if(setup.mode==GameMode.PHYSICAL_BOARD_RECORDING) null else selectedClockPreset.config
                        flip=setup.mode==GameMode.COMPUTER && !setup.white
                        vm.newGame(setup.mode,setup.level.coerceIn(1,ENGINE_LEVELS.size),setup.white,clockConfig,setup.fen ?: START_FEN,
                            hintsEnabled=setup.mode==GameMode.COMPUTER && setup.hints,
                            evaluationEnabled=setup.mode!=GameMode.PHYSICAL_BOARD_RECORDING && setup.evaluation)
                        setup.fen=null; setup.fenError=null
                        screen="game"; draft=NotationDraft(); dialog=""
                    })
                    "menu" -> GameMenuDialog(s,vm,reviewPly,prefs.textMode,onDialog={dialog=it},onStartReview=startReview,onEndReview=endReviewHere,
                        onTextMode={ saveSettings(settings.copy(textMode=!settings.textMode)) },
                        faceToFace=settings.faceToFace,onFaceToFace={ saveSettings(settings.copy(faceToFace=it)) },
                        boardOnly=settings.boardOnly,
                        onBoardOnly={ on ->
                            saveSettings(settings.copy(boardOnly=on)); boardOnlyPeek=false
                            if(on) android.widget.Toast.makeText(this,R.string.board_only_back,android.widget.Toast.LENGTH_LONG).show()
                        },
                        onFlip={ flip=!flip; vm.setOrientation(flip) },
                        onEditor={ fen -> editorFen=fen; if(reviewPly!=null) { endReview(); reviewPly=null }; vm.pauseForNavigation(); editorReturn="home"; screen="editor" },
                        onHome={ screen="home"; dialog=""; vm.pauseForNavigation() },
                        onSaveClose={ lifecycleScope.launch { vm.pauseForNavigation().join(); finish() } })
                    "savelater" -> SaveForLaterDialog(onSave={ name -> vm.saveForLater(name,reviewPly); dialog="" },onDismiss=closeDialog)
                    "resign" -> ConfirmDialog(stringResource(R.string.resign_title),stringResource(R.string.resign_text),
                        stringResource(R.string.resign),stringResource(R.string.keep_playing),
                        onConfirm={ vm.end(if(s.game?.humanWhite==true) "0-1" else "1-0","You resigned"); dialog="" },onDismiss=closeDialog)
                    "export" -> ExportDialog(exportMode,exportPeriod,onMode={exportMode=it},onPeriod={exportPeriod=it},
                        count={ mode,period -> vm.gamesForExport(mode,period).size },
                        onSave={ dialog=""; exportSaver.launch(exportFileName()) },
                        onShare={
                            dialog=""
                            coroutineScope.launch {
                                try { shareExport(exportMode,exportPeriod) }
                                catch(e: Exception) { exportMessage=getString(R.string.export_failed,e.message ?: getString(R.string.io_error)) }
                            }
                        },onDismiss=closeDialog)
                    "undo" -> ConfirmDialog(stringResource(R.string.undo_title),
                        stringResource(R.string.undo_text)+if(isRatedGame(s.game) && s.game?.result=="*") "\n\n"+stringResource(R.string.rating_undo_note) else "",
                        stringResource(R.string.take_back),stringResource(R.string.keep_playing),onConfirm={ vm.undo(); dialog="" },onDismiss=closeDialog)
                    "end" -> EndGameDialog(onEnd={ result -> vm.end(result,"Result recorded by the players"); dialog="" },onDismiss=closeDialog)
                    "history" -> MoveListDialog(s,reviewPly,onDismiss=closeDialog)
                    "playfrom" -> ConfirmDialog(stringResource(R.string.play_from_here_title),
                        stringResource(R.string.play_from_here_text)+if(isRatedGame(s.game) && s.game?.result=="*" && (reviewPly ?: 0)<s.position.moves.size) "\n\n"+stringResource(R.string.rating_undo_note) else "",
                        stringResource(R.string.play_from_here),stringResource(R.string.cancel),onConfirm={
                            val ply=reviewPly ?: s.position.moves.size
                            endReview(); reviewPly=null; dialog=""
                            vm.playFrom(ply); vm.foreground()
                        },onDismiss=closeDialog)
                }
                pendingDelete?.let { game ->
                    ConfirmDialog(stringResource(R.string.delete_title),
                        stringResource(R.string.delete_text,displayName(resources,game.white),displayName(resources,game.black),historyDate(game.updated)),
                        stringResource(R.string.delete),stringResource(R.string.cancel),onConfirm={ vm.delete(game); pendingDelete=null },onDismiss={ pendingDelete=null })
                }
                importMessage?.let { MessageDialog(stringResource(R.string.import_title),it) { importMessage=null } }
                exportMessage?.let { MessageDialog(stringResource(R.string.export_action),it) { exportMessage=null } }
                if(entryPromotions.isNotEmpty()) PromotionDialog(entryPromotions,
                    white=(if(puzzleVisible) puzzleUi.session?.position ?: s.position else s.position).board.sideToMove==Side.WHITE,
                    onPick={ move -> entryPromotions=emptyList();submitDraft(move) },onCancel={entryPromotions=emptyList()})
                resultDialog?.let { event ->
                    val acknowledge={ resultDialog=null; vm.acknowledgeResult() }
                    GameResultDialog(event,s,settings,earned,onStickersSeen={ told -> saveSettings(settings.copy(seenStickers=settings.seenStickers+told)) },
                        onReview=acknowledge,onAnalyse={ acknowledge(); vm.analyse() },
                        onPlayAgain={ acknowledge(); s.game?.let { setup.repeat(it) }; dialog="new" },
                        onHome={ acknowledge(); screen="home"; vm.pauseForNavigation() })
                }
            } }
        }
    }
    /** Clears a typed move; false when there was none (the tap or key then does its usual thing). */
    private fun cancelDraft(): Boolean = if(draft.text.isNotEmpty()) { draft=NotationDraft(); true } else false
    /** A board screen is shown: the game or a puzzle. */
    private fun boardVisible()=gameVisible || puzzleVisible
    /**
     * Whether typed moves are taken now. The move-entry target is the puzzle while one is shown,
     * otherwise the game; both use the same NotationDraft handling below.
     */
    private fun entryOpen(): Boolean =
        if(puzzleVisible) puzzles.state.value.canEnterMove() else gameVisible && !reviewing && !textModeShown && vm.state.value.canEnterMove()
    /** The position a typed move belongs to, for the current move-entry target. */
    private fun entryKey(): String =
        (if(puzzleVisible) puzzles.state.value.entryKey() else null) ?: vm.state.value.positionKey()
    // Lint reports super.dispatchKeyEvent as restricted because androidx.core's
    // ComponentActivity marks its override @RestrictTo; calling the platform
    // Activity method through it is the documented way to intercept keys.
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // A captured key's UP must not reach a focused button and activate it.
        if(event.action==KeyEvent.ACTION_UP && consumedKeys.remove(event.keyCode)) return true
        // A gamepad on a board screen (Gamepad.kt). Held d-pad keys repeat; the buttons do not.
        if(boardVisible() && !modalVisible && !textModeShown && isGamepadKey(event) && event.action==KeyEvent.ACTION_DOWN) {
            val dpad=event.keyCode in listOf(KeyEvent.KEYCODE_DPAD_UP,KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.KEYCODE_DPAD_LEFT,KeyEvent.KEYCODE_DPAD_RIGHT)
            if(event.repeatCount>0 && !dpad) { if(event.keyCode in consumedKeys) return true }
            else if(gamepadKey(event.keyCode,boardCursor,gamepadActions,onGame=gameVisible,reviewing=gameVisible && reviewing)) return consumeGameKey(event)
        }
        // Holding a key replaces the letter it typed with the key's Alt character, as phone
        // keyboards do for numbers (hold E for 2 on a Titan). Keyboard apps such as PhysiBoard
        // write that character into a text field, and a game has none; the key map decides it here.
        if(!modalVisible && entryOpen() && !event.isCtrlPressed && !event.isMetaPressed) {
            heldKeyCharacter(event)?.let { held ->
                val changed=draft.hold(event.keyCharacterMap.get(event.keyCode,0).toChar(),held,entryKey())
                if(changed!=draft) { draft=changed; return true }
            }
        }
        if(event.action==KeyEvent.ACTION_DOWN && event.repeatCount>0 && event.keyCode in consumedKeys) return true
        if(!boardVisible() || modalVisible) blockedNotation=false
        if(boardVisible() && !modalVisible && !event.isCtrlPressed && !event.isMetaPressed) {
            if(event.action==KeyEvent.ACTION_DOWN && event.keyCode in listOf(KeyEvent.KEYCODE_TAB,
                    KeyEvent.KEYCODE_DPAD_UP,KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.KEYCODE_DPAD_LEFT,
                    KeyEvent.KEYCODE_DPAD_RIGHT,KeyEvent.KEYCODE_ESCAPE)) blockedNotation=false
            if(!entryOpen()) {
                val characters=if(event.action==KeyEvent.ACTION_MULTIPLE) event.characters.orEmpty()
                    else if(event.action==KeyEvent.ACTION_DOWN) event.unicodeChar.toChar().toString() else ""
                if(characters.any { it.isLetterOrDigit() || it in "-+#=" }) {
                    blockedNotation=true
                    return consumeGameKey(event)
                }
            }
            // Ignore an attempted notation submission while entry is unavailable;
            // ordinary Tab/arrow navigation followed by Enter still activates controls.
            if(blockedNotation && event.action==KeyEvent.ACTION_DOWN &&
                event.keyCode in listOf(KeyEvent.KEYCODE_ENTER,KeyEvent.KEYCODE_NUMPAD_ENTER)) {
                blockedNotation=false
                return consumeGameKey(event)
            }
        }
        if(!modalVisible && entryOpen() && !event.isCtrlPressed && !event.isMetaPressed) {
            blockedNotation=false
            if(event.action==KeyEvent.ACTION_MULTIPLE && !event.characters.isNullOrEmpty()) {
                draft=draft.type(event.characters,entryKey()); return consumeGameKey(event)
            }
            if(event.action!=KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(event)
            if(event.repeatCount>0) return super.dispatchKeyEvent(event)
            when(event.keyCode) {
                KeyEvent.KEYCODE_ENTER,KeyEvent.KEYCODE_NUMPAD_ENTER -> { if(draft.text.isNotBlank()) {submitDraft();return consumeGameKey(event)} }
                KeyEvent.KEYCODE_DEL -> if(draft.text.isNotEmpty()) { draft=draft.backspace(); return consumeGameKey(event) }
                // Back is handled by BackHandler: with predictive back (target SDK 36) the
                // system no longer delivers KEYCODE_BACK here.
                KeyEvent.KEYCODE_ESCAPE -> if(draft.text.isNotEmpty()) {draft=NotationDraft();return consumeGameKey(event)}
                else -> { val c=event.unicodeChar.toChar(); if(c.isLetterOrDigit() || c in "-+#=") {
                    draft=draft.type(c.toString(),entryKey())
                    return consumeGameKey(event)
                } }
            }
        }
        return super.dispatchKeyEvent(event)
    }
    private fun consumeGameKey(event: KeyEvent): Boolean {
        if(event.action==KeyEvent.ACTION_DOWN) consumedKeys.add(event.keyCode)
        return true
    }
    /**
     * The move character for a held key: the first repeat that Android marks as a long press,
     * mapped through the keyboard's own key map with Alt. Null for other events and for Alt
     * characters that cannot be part of a move.
     */
    private fun heldKeyCharacter(event: KeyEvent): Char? {
        if(event.action!=KeyEvent.ACTION_DOWN || event.repeatCount!=1 || event.flags and KeyEvent.FLAG_LONG_PRESS==0 || event.isAltPressed) return null
        return heldMoveCharacter(listOf(KeyEvent.META_ALT_ON or KeyEvent.META_ALT_RIGHT_ON,KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON)
            .map { event.keyCharacterMap.get(event.keyCode,it) })
    }
    private fun beginReview() {
        blockedNotation=false
        reviewing=true
    }
    private fun endReview() {
        blockedNotation=false
        reviewing=false
    }
    private suspend fun loadFenDocument(uri: Uri): String = withContext(Dispatchers.IO) {
        val displayName=contentResolver.query(
            uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null
        )?.use { cursor ->
            if(cursor.moveToFirst()) cursor.getString(0) else null
        } ?: throw IOException("The selected document has no file name.")
        require(displayName.endsWith(".fen",ignoreCase=true)) {
            getString(R.string.fen_wrong_file)
        }
        val input=contentResolver.openInputStream(uri)
            ?: throw IOException("The selected document could not be opened.")
        val contents=ByteArrayOutputStream()
        input.use { stream ->
            val buffer=ByteArray(512)
            while(true) {
                val count=stream.read(buffer)
                if(count<0) break
                if(count==0) continue
                require(contents.size()+count<=MAX_FEN_FILE_SIZE_BYTES) {
                    "The FEN file is larger than 4 KB."
                }
                contents.write(buffer,0,count)
            }
        }
        normalizeFenContent(String(contents.toByteArray(),Charsets.UTF_8))
    }
    private fun submitDraft(overrideMove: String? = null) {
        if(puzzleVisible) { submitPuzzleDraft(overrideMove); return }
        val s=vm.state.value
        if(!gameVisible || reviewing || !s.canEnterMove() || draft.submitting || draft.text.isBlank()) return
        if(draft.positionKey!=s.positionKey()) { draft=NotationDraft(); return }
        if(overrideMove==null && draft.text.matches(Regex("[a-hA-H][1-8][a-hA-H][1-8]"))) {
            val choices=s.position.legal.map { it.toString() }.filter { it.length==5 && it.startsWith(draft.text.lowercase()) }
            if(choices.isNotEmpty()) {entryPromotions=choices;return}
        }
        val pending=draft.submit(s.positionKey()); draft=pending
        vm.enter(overrideMove ?: pending.text,pending.positionKey!!) { error ->
            if(draft.positionKey==pending.positionKey) draft=if(error==null) NotationDraft() else pending.rejected(getString(entryErrorText(error)))
        }
    }
    /**
     * A typed puzzle move. A legal move is judged by the puzzle (a wrong one is reported on the
     * screen and clears the draft); text that is not a legal move stays with an error.
     */
    private fun submitPuzzleDraft(overrideMove: String?) {
        val ui=puzzles.state.value
        val session=ui.session ?: return
        if(!ui.canEnterMove() || draft.submitting || draft.text.isBlank()) return
        val key=ui.entryKey()
        if(draft.positionKey!=key) { draft=NotationDraft(); return }
        if(overrideMove==null && draft.text.matches(Regex("[a-hA-H][1-8][a-hA-H][1-8]"))) {
            val choices=session.position.legal.map { it.toString() }.filter { it.length==5 && it.startsWith(draft.text.lowercase()) }
            if(choices.isNotEmpty()) { entryPromotions=choices; return }
        }
        draft=if(puzzles.move(overrideMove ?: draft.text,key)) NotationDraft() else draft.rejected(getString(R.string.entry_illegal))
    }
    /** Reads a user-chosen text document; UTF-8 first, then Latin-1 (the PGN standard's encoding). */
    private suspend fun readTextDocument(uri: Uri, maxBytes: Int): String = withContext(Dispatchers.IO) {
        val bytes=ByteArrayOutputStream()
        (contentResolver.openInputStream(uri) ?: throw IOException("The file could not be opened.")).use { input ->
            val buffer=ByteArray(64*1024)
            while(true) {
                val count=input.read(buffer)
                if(count<0) break
                if(bytes.size()+count>maxBytes) throw IOException("The file is larger than ${maxBytes/(1024*1024)} MB.")
                bytes.write(buffer,0,count)
            }
        }
        val raw=bytes.toByteArray()
        runCatching {
            Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(raw)).toString()
        }.getOrElse { String(raw,Charsets.ISO_8859_1) }
    }
    /** Writes the selected games as one PGN file to a document the user chose. */
    private suspend fun writeExport(uri: Uri, mode: ExportModeFilter, period: ExportPeriod): Int {
        val games=vm.gamesForExport(mode,period)
        withContext(Dispatchers.IO) {
            // Some document providers reject "wt"; the picker's new file is empty either way.
            val output=runCatching { contentResolver.openOutputStream(uri,"wt") }.getOrNull()
                ?: contentResolver.openOutputStream(uri,"w") ?: throw IOException("The file could not be opened.")
            output.use { it.write(libraryPgn(games).toByteArray(Charsets.UTF_8)) }
        }
        return games.size
    }
    /** Shares the same PGN file through the Android share menu (email, Drive, other apps). */
    private suspend fun shareExport(mode: ExportModeFilter, period: ExportPeriod) {
        val games=vm.gamesForExport(mode,period)
        val file=withContext(Dispatchers.IO) {
            val folder=java.io.File(cacheDir,"exports").apply { mkdirs() }
            folder.listFiles()?.forEach { it.delete() }
            java.io.File(folder,exportFileName()).apply { writeText(libraryPgn(games),Charsets.UTF_8) }
        }
        val uri=FileProvider.getUriForFile(this,"$packageName.files",file)
        val send=Intent(Intent.ACTION_SEND).apply {
            type="application/x-chess-pgn"
            putExtra(Intent.EXTRA_STREAM,uri)
            putExtra(Intent.EXTRA_SUBJECT,"Square Chess (${games.size})")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(send,getString(R.string.share_games_chooser)))
    }
    override fun onDestroy() { sounds.release(); super.onDestroy() }
    /** Full backups for the account screen: one JSON file through the document picker, no permission needed. */
    private val backupFiles=object: BackupFiles {
        override suspend fun save(uri: Uri) {
            val json=withContext(Dispatchers.IO) { Backup.build(sync.store,settings,System.currentTimeMillis()).toString(1) }
            withContext(Dispatchers.IO) {
                val output=runCatching { contentResolver.openOutputStream(uri,"wt") }.getOrNull()
                    ?: contentResolver.openOutputStream(uri,"w") ?: throw IOException("The file could not be opened.")
                output.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            }
        }
        override suspend fun restore(uri: Uri): Backup.Restored {
            val text=readTextDocument(uri,MAX_BACKUP_BYTES)
            val restored=withContext(Dispatchers.IO) {
                val json=try { org.json.JSONObject(text) } catch(e: org.json.JSONException) { throw IllegalArgumentException(getString(R.string.backup_not_backup)) }
                try { Backup.restore(sync.store,json,settings) } catch(e: IllegalArgumentException) { throw IllegalArgumentException(getString(R.string.backup_not_backup)) }
            }
            val fresh=settingsStore.load()
            settings=restored.settings?.withPlayroom(fresh.playroom) ?: fresh
            settingsStore.save(settings)
            sync.notifyChanges(restored.changes)
            return restored
        }
    }
    override fun onStart() { super.onStart(); if(gameVisible && !reviewing) vm.foreground(); sync.onAppStart() }
    override fun onStop() { vm.background(); super.onStop() }
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }
    private fun hideSystemBars() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }
}
