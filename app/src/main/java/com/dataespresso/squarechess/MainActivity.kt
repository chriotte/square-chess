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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.border
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.unit.IntOffset
import androidx.core.content.FileProvider
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import android.content.Context
import com.github.bhlangonijr.chesslib.Piece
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
            SquareChessTheme(eink=settings.eink,world=settings.world) { CompositionLocalProvider(LocalPieceSet provides settings.shownPieceSet) {
                val palette=LocalPalette.current
                val world=LocalWorld.current
                val s by vm.state.collectAsState()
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
                var resultDialog by remember { mutableStateOf<ResultEvent?>(null) }
                var selectedMode by rememberSaveable { mutableStateOf(GameMode.COMPUTER) }
                var level by rememberSaveable { mutableIntStateOf(DEFAULT_LEVEL) }
                var white by rememberSaveable { mutableStateOf(true) }
                var allowHints by rememberSaveable { mutableStateOf(false) }
                var showEvaluation by rememberSaveable { mutableStateOf(false) }
                var standaloneClock by rememberSaveable(stateSaver=clockStateSaver) {
                    mutableStateOf(ClockState(ClockConfig(300_000,0)))
                }
                var standaloneStartSide by rememberSaveable { mutableStateOf(ClockSide.WHITE) }
                var clockPreset by rememberSaveable { mutableStateOf("Untimed") }
                var clockPresetMenu by remember { mutableStateOf(false) }
                var importedFen by rememberSaveable { mutableStateOf<String?>(null) }
                val ratingPrefs=remember { TrainingPrefs(getSharedPreferences(Players.prefsName(this@MainActivity,PuzzleViewModel.PREFS),MODE_PRIVATE)) }
                // The position editor's board, and whether the new game starts from it.
                var editorFen by rememberSaveable { mutableStateOf(START_FEN) }
                var fromEditor by rememberSaveable { mutableStateOf(false) }
                var moreSetupOptions by rememberSaveable { mutableStateOf(false) }
                var fenImportError by remember { mutableStateOf<String?>(null) }
                var fenImporting by remember { mutableStateOf(false) }
                val coroutineScope=rememberCoroutineScope()
                val fenPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    if(uri!=null) {
                        importedFen=null
                        fenImportError=null
                        fenImporting=true
                        coroutineScope.launch {
                            try {
                                importedFen=loadFenDocument(uri)
                            } catch(e: IOException) {
                                fenImportError=getString(R.string.file_read_failed,e.message ?: getString(R.string.io_error))
                            } catch(e: SecurityException) {
                                fenImportError=getString(R.string.file_permission_denied)
                            } catch(e: IllegalArgumentException) {
                                fenImportError=e.message?.let { "${getString(R.string.fen_invalid)}\n$it" } ?: getString(R.string.fen_invalid)
                            } finally {
                                fenImporting=false
                            }
                        }
                    }
                }
                var reviewPly by rememberSaveable(s.game?.id) { mutableStateOf<Int?>(null) }
                var pendingDelete by remember { mutableStateOf<SavedGame?>(null) }
                var reviewBarBelow by remember { mutableStateOf(false) }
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
                fun openNewGame(mode: GameMode) {
                    selectedMode=mode
                    allowHints=false
                    showEvaluation=false
                    moreSetupOptions=false
                    importedFen=null
                    fromEditor=false
                    fenImportError=null
                    fenImporting=false
                    dialog="new"
                }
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
                            "home" -> if(!palette.eink) TileHome(s.game,settings,earned,recentGames,HomeActions(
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
                                onOpenGame={ g -> flip=defaultFlipFor(g); reviewPly=null; vm.resume(g); screen="game" },
                                saved=savedGames, onDeleteSaved={ pendingDelete=it },
                                online=ONLINE, onlineWaiting=if(accountUi.signedIn) onlineWaitingCount else 0,
                                onOnline={ onlineChallenge=null; onlineChallengeGroup=null; screen="online"; vm.pauseForNavigation() },
                                club=if(ONLINE) accountUi.club else null,
                                onClub={ clubsStart=null; screen="clubs"; vm.pauseForNavigation() },
                                update=websiteRelease
                            )) else Box(Modifier.fillMaxSize(),contentAlignment=Alignment.TopCenter) { Column(Modifier.fillMaxHeight().widthIn(max=720.dp).fillMaxWidth().padding(horizontal=24.dp)) {
                              // On a drawn world the header and footer sit on cards, so their text never lies on the picture.
                              val onCard=if(world!=World.CLASSIC) Modifier.clip(RoundedCornerShape(12.dp)).background(palette.card) else Modifier
                              Column(
                                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                                    .padding(top=24.dp,bottom=12.dp)
                              ) {
                              Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
                                Row(Modifier.padding(bottom=12.dp).then(onCard).then(if(world!=World.CLASSIC) Modifier.padding(6.dp) else Modifier),verticalAlignment=Alignment.CenterVertically) {
                                    Image(painterResource(R.drawable.ic_square_chess),contentDescription=null,
                                        modifier=Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)))
                                    Spacer(Modifier.width(12.dp))
                                    Text(stringResource(R.string.app_name_title),color=palette.text,fontSize=24.sp,fontWeight=FontWeight.Medium,
                                        modifier=Modifier.weight(1f))
                                    // For e-ink devices with the navigation bar hidden; a game is already saved on Home.
                                    PlayerButton({ id -> lifecycleScope.launch { vm.pauseForNavigation().join(); Players.switchTo(this@MainActivity,id) } }) { screen="players" }
                                    TextButton(onClick={finish()}) { Text(stringResource(R.string.close_app)) }
                                }
                                websiteRelease?.let { UpdateNotice(it) }
                                if(settings.showPlayroom) HomeBuddyCard(settings,earned) { screen="buddy" }
                                if(s.game!=null) Button(
                                    onClick={ flip=defaultFlipFor(s.game); reviewPly=null; screen="game"; vm.foreground() },
                                    modifier=Modifier.fillMaxWidth().heightIn(min=56.dp),
                                    shape=RoundedCornerShape(12.dp),
                                    colors=ButtonDefaults.buttonColors(containerColor=palette.accent,contentColor=palette.onAccent)
                                ) { Text(stringResource(if(s.game?.result=="*") R.string.continue_game else R.string.view_last_game),fontSize=17.sp) }
                                LandingOption(stringResource(R.string.play_against_computer)) { openNewGame(GameMode.COMPUTER) }
                                LandingOption(stringResource(R.string.puzzles),stringResource(R.string.puzzles_subtitle)) {
                                    vm.pauseForNavigation(); screen="puzzles"
                                }
                                if(ONLINE) accountUi.club?.let { club ->
                                    LandingOption(if(club.count>1) stringResource(R.string.club_tile_several) else club.name,club.club ?: stringResource(R.string.club_tile_sub)) {
                                        clubsStart=null; screen="clubs"; vm.pauseForNavigation()
                                    }
                                }
                                if(ONLINE) LandingOption(stringResource(R.string.web_on_play_friend),
                                    if(accountUi.signedIn && onlineWaitingCount>0) stringResource(R.string.online_needs_you,onlineWaitingCount) else stringResource(R.string.web_on_play_friend_sub)) {
                                    onlineChallenge=null; screen="online"; vm.pauseForNavigation()
                                }
                                LandingOption(stringResource(R.string.over_the_board)) { openNewGame(GameMode.LOCAL_TWO_PLAYER) }
                                LandingOption(stringResource(R.string.record_physical_game)) { openNewGame(GameMode.PHYSICAL_BOARD_RECORDING) }
                                LandingOption(stringResource(R.string.editor_title),stringResource(R.string.editor_subtitle)) { editorFen=START_FEN; editorReturn="home"; screen="editor" }
                                LandingOption(
                                    stringResource(R.string.chess_clock),
                                    stringResource(R.string.chess_clock_subtitle)
                                ) {
                                    screen="standaloneClock"
                                }
                              }
                              // Below the menu, so the first screen looks as before; scroll down to reach it.
                              Spacer(Modifier.height(24.dp))
                              RecentGamesList(savedGames,prefs,{ g -> flip=defaultFlipFor(g); reviewPly=null; vm.resume(g); screen="game" },
                                  null,R.string.saved_for_later) { pendingDelete=it }
                              Spacer(Modifier.height(12.dp))
                              RecentGamesList(recentGames,prefs,onOpen={ g -> flip=defaultFlipFor(g); reviewPly=null; vm.resume(g); screen="game" },
                                  onAll={screen="history"})
                              }
                                Row(Modifier.fillMaxWidth().padding(top=4.dp,bottom=16.dp).then(onCard),horizontalArrangement=Arrangement.SpaceBetween) {
                                    TextButton(onClick={screen="history"}) { Text(stringResource(R.string.game_history)) }
                                    TextButton(onClick={screen="settings"}) { Text(stringResource(R.string.settings_title)) }
                                    TextButton(onClick={screen="help";vm.pauseForNavigation()}) { Text(stringResource(R.string.help_title)) }
                                }
                            } }
                            "editor" -> {
                                BackHandler { screen=editorReturn }
                                // The new-game dialog opens over the editor; Cancel returns to it, Start opens the game.
                                PositionEditorScreen(editorFen,prefs,onBack={screen=editorReturn},onPlay={ fen,mode ->
                                    editorFen=fen; openNewGame(mode); importedFen=fen; fromEditor=true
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
                            "history" -> Column(Modifier.pageWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
                                BackHandler { screen="home" }
                                val history by vm.history.collectAsState(initial=emptyList())
                                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                                    TextButton(onClick={screen="home"}) { Text(stringResource(R.string.home_back)) }
                                    Spacer(Modifier.weight(1f))
                                    TextButton(enabled=!importing,onClick={importPicker.launch(arrayOf("*/*"))}) { Text(stringResource(if(importing) R.string.importing else R.string.import_action)) }
                                    if(history.isNotEmpty()) TextButton(onClick={dialog="export"}) { Text(stringResource(R.string.export_action)) }
                                }
                                Text(stringResource(R.string.your_games),fontFamily=FontFamily.Serif,fontSize=30.sp)
                                if(history.isEmpty()) Text(stringResource(R.string.first_game_hint))
                                else Text(stringResource(R.string.long_press_delete),fontSize=12.sp,color=LocalPalette.current.muted,modifier=Modifier.padding(bottom=8.dp))
                                Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                                    history.forEach { g -> HistoryRow(g,
                                        onOpen={ flip=defaultFlipFor(g); reviewPly=null; vm.resume(g); screen="game" },
                                        onDelete={ pendingDelete=g }) }
                                }
                            }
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
                                        is ClubStart.Computer -> { screen="home"; openNewGame(GameMode.COMPUTER); level=maxOf(level,start.level.coerceIn(1,10)) }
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
                            "puzzles" -> when {
                                puzzleUi.session!=null -> {
                                    // Back clears a typed move first (the BackHandler above), then leaves the puzzle.
                                    // A puzzle players made goes back to My puzzles.
                                    val leave={ val custom=puzzleUi.mode==PuzzleMode.CUSTOM; puzzles.exit(); if(custom && ONLINE && accountUi.signedIn) screen="mypuzzles" }
                                    BackHandler(draft.text.isEmpty()) { leave() }
                                    PuzzleBoardScreen(puzzleUi,prefs,draft,earned,
                                        onMove={ move -> draft=NotationDraft(); puzzles.move(move) },
                                        onHint={puzzles.showHint()},onHideHint={puzzles.hideHint()},onNext={puzzles.next()},
                                        onExit={ draft=NotationDraft(); leave() },
                                        onClearDraft={draft=NotationDraft()},onPlayDraft={submitDraft()},
                                        cancelDraft={ if(draft.text.isNotEmpty()) { draft=NotationDraft(); true } else false },
                                        onTogglePreview={puzzles.togglePreview()},
                                        onSolution={puzzles.showSolution()},onSolutionStep={puzzles.solutionStep()},
                                        onTryAgain={ draft=NotationDraft(); puzzles.tryAgain() },onKeep={ puzzles.keepForPractice(it) })
                                }
                                puzzleUi.quickFinished -> {
                                    BackHandler { puzzles.exit() }
                                    QuickSummary(puzzleUi,onAgain={puzzles.startQuick()},onDone={puzzles.exit()})
                                }
                                puzzleUi.customSummaryShown -> {
                                    BackHandler { puzzles.closeCustom() }
                                    CustomSummary(puzzleUi,onAgain={ puzzles.startCustom(it) },
                                        onMyPuzzles=if(ONLINE && accountUi.signedIn) { { puzzles.closeCustom(); screen="mypuzzles" } } else null,
                                        onBack={ puzzles.closeCustom() })
                                }
                                puzzleUi.summaryShown -> {
                                    BackHandler { puzzles.openView(PuzzleView.COURSE) }
                                    ChapterSummary(puzzleUi,onChapter={puzzles.startChapter(it)},onBack={puzzles.openView(PuzzleView.COURSE)})
                                }
                                puzzleUi.view==PuzzleView.COURSE && !puzzleUi.loading -> {
                                    BackHandler { puzzles.openView(PuzzleView.HOME) }
                                    CourseScreen(puzzleUi,onBack={puzzles.openView(PuzzleView.HOME)},onChapter={puzzles.startChapter(it)})
                                }
                                puzzleUi.view==PuzzleView.PROGRESS && !puzzleUi.loading -> {
                                    BackHandler { puzzles.openView(PuzzleView.HOME) }
                                    ProgressScreen(puzzleUi,onBack={puzzles.openView(PuzzleView.HOME)},onTrain={puzzles.startTag(it)},
                                        onOne={puzzles.startPractice(only=it)})
                                }
                                puzzleUi.view==PuzzleView.RATED && !puzzleUi.loading -> {
                                    BackHandler { puzzles.openView(PuzzleView.HOME) }
                                    RatedStartScreen(puzzleUi,onBack={puzzles.openView(PuzzleView.HOME)},onDifficulty={puzzles.setDifficulty(it)},
                                        onFive={puzzles.setFiveThenStop(it)},onStart={puzzles.startRated()})
                                }
                                puzzleUi.view==PuzzleView.PRACTICE && !puzzleUi.loading -> {
                                    BackHandler { puzzles.openView(PuzzleView.HOME) }
                                    PracticeScreen(puzzleUi,onBack={puzzles.openView(PuzzleView.HOME)},onPractise={ puzzles.startPractice(anyway=it) },
                                        onOne={ puzzles.startPractice(only=it) },onRemove={ puzzles.keepForPractice(false,it) })
                                }
                                puzzleUi.view==PuzzleView.REPEAT && !puzzleUi.loading -> {
                                    BackHandler { puzzles.openView(PuzzleView.HOME) }
                                    RepeatScreen(puzzleUi,onBack={puzzles.openView(PuzzleView.HOME)},onMake={ size,source -> puzzles.makeRepeatSet(size,source) },
                                        onStart={puzzles.startRepeat()},onNew={puzzles.clearRepeatSet()})
                                }
                                else -> {
                                    BackHandler { screen="home" }
                                    PuzzleLanding(puzzleUi,onHome={screen="home"},onTraining={puzzles.startTraining()},
                                        onQuick={puzzles.startQuick()},onReview={puzzles.startReview()},onTheme={puzzles.startTheme(it)},
                                        onTag={puzzles.startTag(it)},onView={puzzles.openView(it)},onGoal={puzzles.setGoal(it)},
                                        onDaily={puzzles.startDaily()},onShowRating={puzzles.setShowRating(it)},
                                        myPuzzlesWaiting=if(ONLINE && accountUi.signedIn) puzzlesWaiting else null,onMyPuzzles={screen="mypuzzles"})
                                }
                            }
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
                            else -> Column(Modifier.fillMaxSize()) {
                                // Back clears a typed move first (the BackHandler above), then leaves the review,
                                // then saves the game and goes home, as Menu → Save & home does.
                                BackHandler(draft.text.isEmpty()) {
                                    if(reviewPly!=null) { endReview(); reviewPly=null; vm.foreground() }
                                    else { screen="home"; dialog=""; vm.pauseForNavigation() }
                                }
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
                                        spokenMove(resources,s.position,last,prefs.spokenMovesInWords))
                                    Box(Modifier.size(1.dp).semantics { liveRegion=LiveRegionMode.Polite; contentDescription=announcement })
                                }
                                var moveStripShown by remember { mutableStateOf(false) }
                                val stepReview={ ply: Int -> reviewPly=ply.coerceIn(0,line.size) }
                                GameHeader {
                                    GameToolbar(s,reviewPly,
                                        clock=s.clock,
                                        onReview={ beginReview();draft=NotationDraft();reviewPly=s.position.moves.size;vm.pauseForReview() },
                                        onReturn={ endReview();reviewPly=null;vm.foreground() },
                                        onUndo={dialog="undo"},onMenu={dialog="menu"},onRedo={vm.redo()},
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
                                        errorText={ getString(entryErrorText(it)) },modifier=Modifier.weight(1f))
                                    if(reviewPly!=null) ReviewBar(reviewPly!!,line.size,
                                        onFirst={stepReview(0)},onPrevious={stepReview(reviewPly!!-1)},onMoves={dialog="history"},
                                        onNext={stepReview(reviewPly!!+1)},onLast={stepReview(line.size)},modifier=Modifier.fillMaxWidth().padding(horizontal=12.dp),
                                        onPlayFrom=if(reviewPly!=s.position.moves.size) {{ dialog="playfrom" }} else null)
                                } else BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.TopCenter) {
                                    // The board size is decided first and never depends on the optional
                                    // rows: they only use height or width the square board cannot use.
                                    val side=minOf(maxWidth-4.dp,maxHeight)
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
                                    if(panelBeside) MovePanel(san,firstMoveNumber,whiteFirst,reviewPly,undone=undoneSan,onOpen={dialog="history"},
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
                                        spokenLastMove=display.position.moves.lastOrNull(), cancelDraft={
                                        if(draft.text.isNotEmpty()) { draft=NotationDraft(); true } else false
                                    }) { move -> vm.enter(move) }
                                    // Drawn over the board but without pointer input, so moves still reach it.
                                    if(reviewPly==null) s.visibleHint()?.let { hint ->
                                        HintOverlay(hint.move,flip,Modifier.fillMaxSize())
                                    }
                                    if(draft.text.isNotEmpty()) MoveEntryCard(draft,onClear={draft=NotationDraft()},onPlay={submitDraft()},
                                        modifier=Modifier.align(Alignment.TopCenter))
                                    }
                                    if(capturesBelow) CapturedRow(takenBy(!topWhite),leadOf(!topWhite),stringResource(if(topWhite) R.string.black else R.string.white),Modifier.width(side))
                                    if(reviewPly!=null && barBelow) ReviewBar(reviewPly!!,line.size,
                                        onFirst={stepReview(0)},onPrevious={stepReview(reviewPly!!-1)},onMoves={dialog="history"},
                                        onNext={stepReview(reviewPly!!+1)},onLast={stepReview(line.size)},modifier=Modifier.width(side),
                                        onPlayFrom=if(reviewPly!=s.position.moves.size) {{ dialog="playfrom" }} else null)
                                    if(panelBelow) MovePanel(san,firstMoveNumber,whiteFirst,reviewPly,undone=undoneSan,onOpen={dialog="history"},
                                        modifier=Modifier.padding(top=8.dp).width(side).heightIn(max=panelRoom-8.dp))
                                    else if(stripBelow && !panelBeside) MoveStrip(san,firstMoveNumber,whiteFirst,reviewPly,undone=undoneSan,onOpen={dialog="history"},modifier=Modifier.width(side))
                                    if(buddyBelow) {
                                        val large=buddyLeft>=BUDDY_GAME_LARGE_BELOW
                                        GameBuddy(s,prefs,earned,Modifier.padding(top=8.dp).width(if(large) minOf(side,280.dp) else side),large,maxHeight=buddyLeft-8.dp)
                                    }
                                    }
                                    if(buddyBeside) GameBuddy(s,prefs,earned,Modifier.align(Alignment.TopEnd).padding(end=8.dp).width(gutter-16.dp),large=true)
                                }
                                Spacer(Modifier.height(8.dp))
                            }
                        }
                    }
                }
                if(dialog=="new") AppAlertDialog(onDismissRequest={dialog=""},title={Text(when(selectedMode){GameMode.COMPUTER->stringResource(R.string.play_against_computer); GameMode.LOCAL_TWO_PLAYER->stringResource(R.string.over_the_board); else->stringResource(R.string.record_physical_game)})},text={
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        if(selectedMode==GameMode.COMPUTER) {
                            val shownLevel=level.coerceIn(1,ENGINE_LEVELS.size)
                            val difficultyDescription=stringResource(R.string.difficulty)
                            Text("${levelLabel(shownLevel)} · ${stringResource(engineLevel(shownLevel).description)} · ${stringResource(R.string.rating_level,levelRating(shownLevel))}")
                            Slider(value=shownLevel.toFloat(),onValueChange={level=it.roundToInt()},valueRange=1f..10f,steps=8,
                                colors=SliderDefaults.colors(inactiveTrackColor=palette.inactiveTrack),
                                modifier=Modifier.semantics { contentDescription=difficultyDescription })
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                                Text(stringResource(R.string.easier),fontSize=12.sp,color=LocalPalette.current.muted)
                                Text(stringResource(R.string.stronger),fontSize=12.sp,color=LocalPalette.current.muted)
                            }
                            Text(stringResource(R.string.choose_side),fontWeight=FontWeight.SemiBold)
                            SideSelectionButtons(
                                selectedWhite=white,
                                whiteDescription=stringResource(R.string.play_as_white),
                                blackDescription=stringResource(R.string.play_as_black),
                                onWhiteSelected={white=true},
                                onBlackSelected={white=false}
                            )
                            OptionCheckbox(allowHints,{allowHints=it},stringResource(R.string.allow_hints),stringResource(R.string.allow_hints_help))
                        } else Text(stringResource(if(selectedMode==GameMode.PHYSICAL_BOARD_RECORDING) R.string.recording_help else R.string.over_board_help))
                        // Recording a real-board game has no engine help; see recording_help.
                        if(selectedMode!=GameMode.PHYSICAL_BOARD_RECORDING)
                            OptionCheckbox(showEvaluation,{showEvaluation=it},stringResource(R.string.show_evaluation),stringResource(R.string.show_evaluation_help))
                        // Whether this game will count for the game rating, and why not.
                        if(selectedMode==GameMode.COMPUTER) {
                            val rated=!showEvaluation && (importedFen==null || importedFen==START_FEN)
                            val current=remember(dialog) { ratingPrefs.gameRating }
                            Text(if(rated) stringResource(R.string.rating_setup_rated,ratingText(current.rating,current.games)) else stringResource(R.string.rating_setup_unrated),
                                fontSize=13.sp,color=LocalPalette.current.muted,modifier=Modifier.padding(top=4.dp))
                        }
                        Spacer(Modifier.height(8.dp))
                        if(selectedMode!=GameMode.PHYSICAL_BOARD_RECORDING) Box {
                            val presetName=presetText(clockPreset)
                            val presetDescription=stringResource(R.string.time_control_description,presetName)
                            TextButton(onClick={clockPresetMenu=true},modifier=Modifier.semantics { contentDescription=presetDescription }) {
                                Text(stringResource(R.string.time_control,presetName))
                            }
                            DropdownMenu(expanded=clockPresetMenu,onDismissRequest={clockPresetMenu=false},border=menuBorder()) {
                                CLOCK_PRESETS.forEach { preset ->
                                    DropdownMenuItem(
                                        text={Text(presetText(preset.label))},
                                        onClick={clockPreset=preset.label;clockPresetMenu=false}
                                    )
                                }
                            }
                        }
                        TextButton(onClick={moreSetupOptions=!moreSetupOptions}) {
                            Text(stringResource(if(moreSetupOptions) R.string.fewer_options else R.string.more_options))
                        }
                        if(moreSetupOptions) {
                            TextButton(onClick={fenPicker.launch(arrayOf("*/*"))},enabled=!fenImporting) {
                                Text(stringResource(if(importedFen==null) R.string.import_position else R.string.replace_position))
                            }
                            Text(stringResource(R.string.import_position_help),fontSize=13.sp)
                        }
                        if(fenImporting) Text(stringResource(R.string.importing_position))
                        if(importedFen!=null) Text(stringResource(if(fromEditor) R.string.starting_from_setup else R.string.starting_from_imported),fontSize=13.sp,fontWeight=FontWeight.Medium)
                        fenImportError?.let { Text(it,color=MaterialTheme.colorScheme.error,fontSize=12.sp) }
                        if(importedFen!=null || fenImportError!=null) {
                            TextButton(onClick={importedFen=null;fenImportError=null}) { Text(stringResource(R.string.use_standard_position)) }
                        }
                    }
                },confirmButton={TextButton(enabled=!fenImporting && fenImportError==null,onClick={
                    val selectedClockPreset=CLOCK_PRESETS.firstOrNull { it.label==clockPreset }
                        ?: error("Unknown time control: $clockPreset")
                    val clockConfig=if(selectedMode==GameMode.PHYSICAL_BOARD_RECORDING) null else selectedClockPreset.config
                    flip=selectedMode==GameMode.COMPUTER && !white
                    vm.newGame(selectedMode,level.coerceIn(1,ENGINE_LEVELS.size),white,clockConfig,importedFen ?: START_FEN,
                        hintsEnabled=selectedMode==GameMode.COMPUTER && allowHints,
                        evaluationEnabled=selectedMode!=GameMode.PHYSICAL_BOARD_RECORDING && showEvaluation)
                    importedFen=null;fenImportError=null
                    screen="game";draft=NotationDraft();dialog=""
                }) {Text(stringResource(R.string.start_game))}},dismissButton={TextButton(onClick={dialog=""}){Text(stringResource(R.string.cancel))}})
                if(dialog=="menu") AppAlertDialog(onDismissRequest={dialog=""},title={Text(stringResource(R.string.at_the_board))},text={Column(Modifier.verticalScroll(rememberScrollState())){
                    val computerGame=s.game?.mode==GameMode.COMPUTER.name
                    if(s.game?.result=="*" && reviewPly==null) {
                        MenuSection(stringResource(R.string.section_game))
                        if(s.hintsAvailable()) {
                            if(s.visibleHint()!=null) TextButton(onClick={vm.clearHint();dialog=""}){Text(stringResource(R.string.hide_hint))}
                            else TextButton(enabled=s.canEnterMove() && !s.hintBusy,onClick={vm.requestHint();dialog=""}){Text(stringResource(R.string.show_hint))}
                        }
                        if(s.position.moves.isNotEmpty()) TextButton(enabled=!s.busy,onClick={dialog="undo"}){Text(stringResource(R.string.undo_take_back))}
                        if(s.undoneMoves().isNotEmpty()) TextButton(enabled=!s.busy,onClick={vm.redo();dialog=""}){Text(stringResource(R.string.redo_move))}
                        if(s.position.canClaimDraw()) TextButton(onClick={vm.end("1/2-1/2","Draw claimed");dialog=""}){Text(stringResource(R.string.claim_draw))}
                        if(computerGame) TextButton(onClick={dialog="resign"}){Text(stringResource(R.string.resign))}
                        else TextButton(onClick={dialog="end"}){Text(stringResource(R.string.end_game))}
                        if(computerGame && s.engineError!=null) TextButton(onClick={vm.maybeEngine();dialog=""}){Text(stringResource(R.string.retry_engine))}
                    }
                    MenuSection(stringResource(R.string.section_view))
                    if(reviewPly==null) TextButton(enabled=!s.busy,onClick={beginReview();draft=NotationDraft();reviewPly=s.position.moves.size;vm.pauseForReview();dialog=""}) { Text(stringResource(R.string.review_game)) }
                    else {
                        TextButton(onClick={endReview();reviewPly=null;vm.foreground();dialog=""}) { Text(stringResource(R.string.return_to_game)) }
                        if(reviewPly!=s.position.moves.size) TextButton(onClick={dialog="playfrom"}) { Text(stringResource(R.string.play_from_here)) }
                    }
                    if(s.canAnalyse()) TextButton(onClick={vm.analyse();dialog=""}){Text(stringResource(R.string.analyse_game))}
                    TextButton(onClick={dialog="history"}){Text(stringResource(R.string.move_list))}
                    TextButton(onClick={saveSettings(settings.copy(textMode=!settings.textMode));dialog=""}){Text(stringResource(if(prefs.textMode) R.string.show_board else R.string.text_mode))}
                    if(!prefs.textMode) TextButton(onClick={flip=!flip;vm.setOrientation(flip);dialog=""}){Text(stringResource(R.string.flip_board))}
                    TextButton(onClick={
                        val shown=reviewPly?.let { ChessPosition(s.position.initialFen,s.timelineMoves().take(it)) } ?: s.position
                        editorFen=shown.board.fen; dialog=""; if(reviewPly!=null) { endReview(); reviewPly=null }; vm.pauseForNavigation(); editorReturn="home"; screen="editor"
                    }){Text(stringResource(R.string.editor_from_game))}
                    if(s.game!=null && s.position.moves.isNotEmpty()) TextButton(onClick={dialog="savelater"}){Text(stringResource(R.string.save_for_later))}
                    s.game?.let { game ->
                        MenuSection(stringResource(R.string.section_share))
                        TextButton(onClick={
                            val shown=reviewPly?.let { ChessPosition(s.position.initialFen,s.timelineMoves().take(it)) } ?: s.position
                            startActivity(Intent.createChooser(fenShareIntent(shown),getString(R.string.share_fen_chooser)))
                            dialog=""
                        }) { Text(stringResource(R.string.share_fen)) }
                        TextButton(onClick={
                            startActivity(Intent.createChooser(pgnShareIntent(game),getString(R.string.share_pgn_chooser)))
                            dialog=""
                        }) { Text(stringResource(R.string.share_pgn)) }
                    }
                    HorizontalDivider(Modifier.padding(vertical=4.dp))
                    TextButton(onClick={screen="home";dialog="";vm.pauseForNavigation()}){Text(stringResource(R.string.save_home))}
                    // For e-ink devices with the navigation bar hidden. The clock pause is saved before the app closes.
                    TextButton(onClick={dialog="";lifecycleScope.launch { vm.pauseForNavigation().join(); finish() }}){Text(stringResource(R.string.save_close))}
                }},confirmButton={TextButton(onClick={dialog=""}){Text(stringResource(R.string.back_to_board))}})
                if(dialog=="savelater") {
                    val defaultName=stringResource(R.string.save_for_later_default,historyDate(System.currentTimeMillis()))
                    var name by remember { mutableStateOf(defaultName) }
                    AppAlertDialog(onDismissRequest={dialog=""},title={Text(stringResource(R.string.save_for_later))},
                        text={Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
                            Text(stringResource(R.string.save_for_later_text))
                            OutlinedTextField(name,{ name=it.take(SAVED_NAME_MAX) },singleLine=true,
                                label={Text(stringResource(R.string.save_for_later_name))},modifier=Modifier.fillMaxWidth())
                        }},
                        confirmButton={TextButton(onClick={
                            vm.saveForLater(name.ifBlank { defaultName },reviewPly); dialog=""
                            android.widget.Toast.makeText(this@MainActivity,R.string.saved_for_later_done,android.widget.Toast.LENGTH_SHORT).show()
                        }){Text(stringResource(R.string.save_for_later_save))}},
                        dismissButton={TextButton(onClick={dialog=""}){Text(stringResource(R.string.cancel))}})
                }
                if(dialog=="resign") AppAlertDialog(onDismissRequest={dialog=""},title={Text(stringResource(R.string.resign_title))},
                    text={Text(stringResource(R.string.resign_text))},
                    confirmButton={TextButton(onClick={
                        vm.end(if(s.game?.humanWhite==true) "0-1" else "1-0","You resigned");dialog=""
                    }){Text(stringResource(R.string.resign))}},
                    dismissButton={TextButton(onClick={dialog=""}){Text(stringResource(R.string.keep_playing))}})
                pendingDelete?.let { game ->
                    AppAlertDialog(onDismissRequest={pendingDelete=null},title={Text(stringResource(R.string.delete_title))},
                        text={Text(stringResource(R.string.delete_text,displayName(resources,game.white),displayName(resources,game.black),historyDate(game.updated)))},
                        confirmButton={TextButton(onClick={vm.delete(game);pendingDelete=null}){Text(stringResource(R.string.delete))}},
                        dismissButton={TextButton(onClick={pendingDelete=null}){Text(stringResource(R.string.cancel))}})
                }
                if(dialog=="export") {
                    var count by remember { mutableStateOf<Int?>(null) }
                    LaunchedEffect(exportMode,exportPeriod) { count=vm.gamesForExport(exportMode,exportPeriod).size }
                    AppAlertDialog(onDismissRequest={dialog=""},title={Text(stringResource(R.string.export_title))},text={Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text(stringResource(R.string.export_text),fontSize=13.sp)
                        MenuSection(stringResource(R.string.section_games))
                        FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            ExportModeFilter.entries.filter { ONLINE || it.mode != GameMode.ONLINE }.forEach { option ->
                                FilterChip(selected=exportMode==option,onClick={exportMode=option},label={Text(stringResource(option.label))})
                            }
                        }
                        MenuSection(stringResource(R.string.section_period))
                        FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            ExportPeriod.entries.forEach { option ->
                                FilterChip(selected=exportPeriod==option,onClick={exportPeriod=option},label={Text(stringResource(option.label))})
                            }
                        }
                        Text(when(val n=count) { null -> stringResource(R.string.counting_games); 0 -> stringResource(R.string.no_games_match); else -> pluralStringResource(R.plurals.games_selected,n,n) },
                            fontWeight=FontWeight.Medium,modifier=Modifier.padding(top=8.dp))
                    }},confirmButton={TextButton(enabled=(count ?: 0)>0,onClick={dialog="";exportSaver.launch(exportFileName())}){Text(stringResource(R.string.save_file))}},
                    dismissButton={Row {
                        TextButton(enabled=(count ?: 0)>0,onClick={
                            dialog=""
                            coroutineScope.launch {
                                try { shareExport(exportMode,exportPeriod) }
                                catch(e: Exception) { exportMessage=getString(R.string.export_failed,e.message ?: getString(R.string.io_error)) }
                            }
                        }){Text(stringResource(R.string.share))}
                        TextButton(onClick={dialog=""}){Text(stringResource(R.string.cancel))}
                    }})
                }
                importMessage?.let { message ->
                    AppAlertDialog(onDismissRequest={importMessage=null},title={Text(stringResource(R.string.import_title))},
                        text={Text(message,modifier=Modifier.verticalScroll(rememberScrollState()))},
                        confirmButton={TextButton(onClick={importMessage=null}){Text(stringResource(R.string.ok))}})
                }
                exportMessage?.let { message ->
                    AppAlertDialog(onDismissRequest={exportMessage=null},title={Text(stringResource(R.string.export_action))},text={Text(message)},
                        confirmButton={TextButton(onClick={exportMessage=null}){Text(stringResource(R.string.ok))}})
                }
                if(dialog=="undo") AppAlertDialog(onDismissRequest={dialog=""},title={Text(stringResource(R.string.undo_title))},text={Text(stringResource(R.string.undo_text)+if(isRatedGame(s.game) && s.game?.result=="*") "\n\n"+stringResource(R.string.rating_undo_note) else "")},confirmButton={TextButton(onClick={vm.undo();dialog=""}){Text(stringResource(R.string.take_back))}},dismissButton={TextButton(onClick={dialog=""}){Text(stringResource(R.string.keep_playing))}})
                if(dialog=="end") AppAlertDialog(onDismissRequest={dialog=""},title={Text(stringResource(R.string.end_title))},text={Column{ Text(stringResource(R.string.end_text)); listOf(R.string.white_wins to "1-0",R.string.black_wins to "0-1",R.string.draw to "1/2-1/2").forEach{(name,result)->TextButton(onClick={vm.end(result,"Result recorded by the players");dialog=""}){Text(stringResource(name))}} }},confirmButton={TextButton(onClick={dialog=""}){Text(stringResource(R.string.cancel))}})
                if(dialog=="history") {
                    // The moves can be selected (press and hold) or copied in one go; moves taken back follow in grey.
                    val fields=s.position.initialFen.split(" ")
                    val whiteFirstHere=fields.getOrNull(1)!="b"; val firstNumber=fields.getOrNull(5)?.toIntOrNull() ?: 1
                    val playedSan=remember(s.position) { s.position.san }
                    val takenBack=remember(s.position,s.game?.undone) {
                        val all=s.timelineMoves(); if(all.size==s.position.moves.size) emptyList() else ChessPosition(s.position.initialFen,all).san.drop(s.position.moves.size)
                    }
                    AppAlertDialog(onDismissRequest={dialog=""},title={Text(stringResource(R.string.moves_title))},text={Column(Modifier.verticalScroll(rememberScrollState())){
                        MoveListSummary(s)
                        if(playedSan.isEmpty() && takenBack.isEmpty()) Text(stringResource(R.string.no_moves))
                        else SelectableMoveList(playedSan,takenBack,firstNumber,whiteFirstHere,current=reviewPly,modifier=Modifier.padding(vertical=4.dp))
                        if(takenBack.isNotEmpty()) Text(stringResource(R.string.moves_taken_back_note),fontSize=13.sp,color=palette.muted,modifier=Modifier.padding(top=8.dp))
                    }},confirmButton={TextButton(onClick={dialog=""}){Text(stringResource(R.string.close))}},
                    dismissButton=if(playedSan.isEmpty()) null else {{ TextButton(onClick={
                        val clipboard=getSystemService(android.content.ClipboardManager::class.java)
                        clipboard?.setPrimaryClip(android.content.ClipData.newPlainText(getString(R.string.moves_title),movesAsText(playedSan,firstNumber,whiteFirstHere)))
                        // Android 13 and later show their own notice for a copy.
                        if(android.os.Build.VERSION.SDK_INT<33) android.widget.Toast.makeText(this@MainActivity,R.string.moves_copied,android.widget.Toast.LENGTH_SHORT).show()
                    }){Text(stringResource(R.string.copy_moves))} }})
                }
                if(dialog=="playfrom") AppAlertDialog(onDismissRequest={dialog=""},title={Text(stringResource(R.string.play_from_here_title))},
                    text={Text(stringResource(R.string.play_from_here_text)+if(isRatedGame(s.game) && s.game?.result=="*" && (reviewPly ?: 0)<s.position.moves.size) "\n\n"+stringResource(R.string.rating_undo_note) else "")},
                    confirmButton={TextButton(onClick={
                        val ply=reviewPly ?: s.position.moves.size
                        endReview(); reviewPly=null; dialog=""
                        vm.playFrom(ply); vm.foreground()
                    }){Text(stringResource(R.string.play_from_here))}},
                    dismissButton={TextButton(onClick={dialog=""}){Text(stringResource(R.string.cancel))}})
                if(entryPromotions.isNotEmpty()) PromotionDialog(entryPromotions,
                    white=(if(puzzleVisible) puzzleUi.session?.position ?: s.position else s.position).board.sideToMove==Side.WHITE,
                    onPick={ move -> entryPromotions=emptyList();submitDraft(move) },onCancel={entryPromotions=emptyList()})
                if(resultDialog!=null) {
                    val event=resultDialog!!
                    AppAlertDialog(
                        onDismissRequest={resultDialog=null;vm.acknowledgeResult()},
                        title={Text(stringResource(resultHeadline(event.result,s.game)))},
                        text={Column(Modifier.verticalScroll(rememberScrollState())) {
                            Text(reasonText(resources,event.reason))
                            Text(resultScore(resources,event.result,s.game),modifier=Modifier.padding(top=8.dp),fontWeight=FontWeight.Medium)
                            // Against the computer: what the game did to the game rating, or that it did not count.
                            val ratedGame=s.game
                            if(ratedGame?.mode==GameMode.COMPUTER.name) {
                                val r=ratedGame.rating
                                val line=if(r!=null) stringResource(R.string.rating_game_after,ratingText(r.after,if(r.provisional) 0 else PROVISIONAL),changeText(r.change))
                                    else stringResource(R.string.rating_game_unrated)
                                Text(line,modifier=Modifier.padding(top=4.dp).semantics { contentDescription=line.replace('−','-') })
                            }
                            if(settings.showPlayroom) {
                                val game=s.game
                                val playerWon=event.result!="1/2-1/2" && (game?.mode!=GameMode.COMPUTER.name || ((event.result=="1-0")==game.humanWhite))
                                val fresh=(earned-settings.seenStickers).sortedBy { it.ordinal }.take(3)
                                val extra=if(fresh.isEmpty()) null else stringResource(R.string.sticker_new,fresh.joinToString(", ") { resources.getString(it.label) })
                                BuddyReaction(settings,earned,if(playerWon) BuddyMoment.WIN else BuddyMoment.GOOD_GAME,Modifier.padding(top=12.dp),extra,
                                    bubbleColor=MaterialTheme.colorScheme.surfaceContainerHighest)
                                // Told once: the stickers in this card are not new on Home afterwards.
                                val told by rememberUpdatedState(fresh)
                                DisposableEffect(Unit) { onDispose { if(told.isNotEmpty()) saveSettings(settings.copy(seenStickers=settings.seenStickers+told)) } }
                            }
                            TextButton(onClick={resultDialog=null;vm.acknowledgeResult()}) { Text(stringResource(R.string.review_board)) }
                            // Without evaluation during the game, the moves can still be rated now.
                            if(s.canAnalyse()) TextButton(onClick={resultDialog=null;vm.acknowledgeResult();vm.analyse()}) { Text(stringResource(R.string.analyse_game)) }
                        }},
                        confirmButton={TextButton(onClick={
                            val g=s.game
                            resultDialog=null;vm.acknowledgeResult()
                            if(g!=null) { selectedMode=runCatching { GameMode.valueOf(g.mode) }.getOrDefault(selectedMode); level=g.level; white=g.humanWhite; allowHints=g.hintsEnabled; showEvaluation=g.evaluationEnabled }
                            dialog="new"
                        }) { Text(stringResource(R.string.play_again)) }},
                        dismissButton={TextButton(onClick={resultDialog=null;vm.acknowledgeResult();screen="home";vm.pauseForNavigation()}) { Text(stringResource(R.string.save_home)) }}
                    )
                }
            } }
        }
    }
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

@Composable internal fun GameHeader(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val view = LocalView.current
    // Reading Compose's inset also triggers recomposition after inset/rotation changes.
    val topInset = WindowInsets.displayCutout.getTop(density)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val widthPx = with(density) { maxWidth.toPx() }
        val topCutouts = (if (Build.VERSION.SDK_INT >= 28) view.rootWindowInsets?.displayCutout?.boundingRects.orEmpty() else emptyList())
            .filter { it.top <= 0 && it.bottom > 0 }
        // A camera hole that reaches the middle band is central. Some phones report only part of
        // the hole: a CMF Phone 2 Pro reports Rect(454, 0 - 540, 126), ending exactly at the centre.
        val centreBand = widthPx * 0.1f
        val centralCutout = topCutouts.any { it.right >= widthPx / 2 - centreBand && it.left <= widthPx / 2 + centreBand }
        val unavailableBounds = topInset > 0 && topCutouts.isEmpty()
        val topPadding = if (centralCutout || unavailableBounds) with(density) { topInset.toDp() } else 0.dp
        val leftEdge = topCutouts.filter { it.right <= widthPx / 2 }.maxOfOrNull { it.right } ?: 0
        val rightEdge = topCutouts.filter { it.left >= widthPx / 2 }.minOfOrNull { it.left }
        val leftPadding = if (topPadding > 0.dp) 12.dp else with(density) { leftEdge.toDp() } + 12.dp
        val rightPadding = if (topPadding > 0.dp || rightEdge == null) 12.dp
            else with(density) { (widthPx - rightEdge).toDp() } + 12.dp
        val rowHeight = if (topPadding > 0.dp) 56.dp
            else maxOf(56.dp, with(density) { topInset.toDp() } + 4.dp)
        Row(
            Modifier.fillMaxWidth().padding(top = topPadding).heightIn(min=rowHeight)
                .padding(start = leftPadding, end = rightPadding),
            verticalAlignment = Alignment.CenterVertically
        ) {
            content()
        }
    }
}

@Composable internal fun LandingOption(title: String, subtitle: String? = null, onClick: () -> Unit) {
    val palette=LocalPalette.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).card(palette)
            .clickable(role=Role.Button,onClick=onClick)
            .heightIn(min=64.dp).padding(horizontal=20.dp,vertical=14.dp),
        verticalAlignment=Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title,fontSize=18.sp,fontWeight=FontWeight.Medium)
            subtitle?.let { Text(it,fontSize=13.sp,color=LocalPalette.current.muted) }
        }
        Spacer(Modifier.width(12.dp))
        Text("›",color=palette.accent,fontSize=24.sp)
    }
}

/** Pages of text and lists: full width on phones, at most 760 dp and centred on tablets, so lines stay readable. */
internal fun Modifier.pageWidth(): Modifier =
    fillMaxSize().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max=760.dp).fillMaxWidth()

/** A card: filled in the standard colours, outlined on e-ink where fills disappear. */
internal fun Modifier.card(palette: Palette): Modifier =
    background(palette.card).then(if(palette.eink) Modifier.border(1.5.dp,palette.text,RoundedCornerShape(12.dp)) else Modifier)

@Composable internal fun MenuSection(title: String) {
    Text(title.uppercase(),fontSize=11.sp,letterSpacing=1.sp,color=LocalPalette.current.muted,
        modifier=Modifier.padding(start=12.dp,top=10.dp,bottom=2.dp).semantics { heading() })
}

/** A check box with a title and a short explanation, as used in the new-game dialog. */
@Composable private fun OptionCheckbox(checked: Boolean, onChange: (Boolean)->Unit, title: String, help: String) {
    Row(Modifier.fillMaxWidth().padding(top=8.dp).clip(RoundedCornerShape(8.dp))
        .toggleable(value=checked,role=Role.Checkbox,onValueChange=onChange)
        .padding(vertical=4.dp),verticalAlignment=Alignment.CenterVertically) {
        Checkbox(checked=checked,onCheckedChange=null)
        Spacer(Modifier.width(8.dp))
        Column {
            Text(title)
            Text(help,fontSize=12.sp,color=LocalPalette.current.muted)
        }
    }
}

/** Above the move list: the opening, and each side's mistakes when the game was evaluated. */
@Composable private fun MoveListSummary(s: GameUi) {
    val table=Openings.table
    val opening=remember(table,s.position) { table?.let { openingAt(it,s.position.initialFen,s.position.moves) } }
    opening?.let { Text(stringResource(R.string.opening_line,it.eco,it.name),fontWeight=FontWeight.Medium,modifier=Modifier.padding(4.dp)) }
    if(s.evaluationOn() && s.position.moves.isNotEmpty()) {
        val (white,black)=remember(s.evals,s.position) { qualitySummary(s.evals,s.position.initialFen,s.position.moves) }
        Text(stringResource(R.string.mistakes_white,white.inaccuracies,white.mistakes,white.blunders),fontSize=13.sp,modifier=Modifier.padding(horizontal=4.dp))
        Text(stringResource(R.string.mistakes_black,black.inaccuracies,black.mistakes,black.blunders),fontSize=13.sp,modifier=Modifier.padding(horizontal=4.dp))
    }
    if(opening!=null || s.evaluationOn()) HorizontalDivider(Modifier.padding(vertical=4.dp))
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


@androidx.annotation.StringRes internal fun entryErrorText(error: EntryError): Int = when(error) {
    EntryError.POSITION_CHANGED -> R.string.entry_position_changed
    EntryError.ILLEGAL -> R.string.entry_illegal
    EntryError.CLOCK_PAUSED -> R.string.entry_clock_paused
    EntryError.TIME_EXPIRED -> R.string.entry_time_expired
}

/** Clock preset labels are data ("3+2"); only "Untimed" is a word. */
@Composable private fun presetText(label: String): String =
    if(label=="Untimed") stringResource(R.string.untimed) else label

/** The piece set the board and other game screens use, provided from the settings near the theme. */
val LocalPieceSet = androidx.compose.runtime.staticCompositionLocalOf { PieceSet.CHESSNUT }

/** A game piece in the chosen set (the e-ink version on e-ink). The buddies' own pets stay Chessnut. */
@Composable fun piecePainter(piece: Piece): androidx.compose.ui.graphics.painter.Painter =
    painterResource(pieceDrawable(piece, LocalPieceSet.current, LocalPalette.current.eink))

fun pieceDrawable(piece: Piece, set: PieceSet, eink: Boolean): Int = when (set) {
    PieceSet.CHESSNUT -> pieceDrawable(piece)
    PieceSet.BUDDY -> buddyDrawable(piece, eink)
}


/** The Chessnut picture of [piece]; also used inside the buddy art (pets, the thinking knight). */
internal fun pieceDrawable(piece: Piece): Int = when (piece) {
    Piece.WHITE_KING -> R.drawable.piece_wk
    Piece.WHITE_QUEEN -> R.drawable.piece_wq
    Piece.WHITE_ROOK -> R.drawable.piece_wr
    Piece.WHITE_BISHOP -> R.drawable.piece_wb
    Piece.WHITE_KNIGHT -> R.drawable.piece_wn
    Piece.WHITE_PAWN -> R.drawable.piece_wp
    Piece.BLACK_KING -> R.drawable.piece_bk
    Piece.BLACK_QUEEN -> R.drawable.piece_bq
    Piece.BLACK_ROOK -> R.drawable.piece_br
    Piece.BLACK_BISHOP -> R.drawable.piece_bb
    Piece.BLACK_KNIGHT -> R.drawable.piece_bn
    Piece.BLACK_PAWN -> R.drawable.piece_bp
    else -> R.drawable.piece_wp
}
