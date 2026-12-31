# Changelog

## 1.13.0 — December 2026
- Computer takes its time (Settings, off by default): the computer waits a second or few before each move, like a person thinking, instead of answering the moment you let go of a piece. A move it is forced to play comes quickly, and timed games get no delay.
- A slightly smaller download: unused resources are now removed more thoroughly.

## 1.12.0 — December 2026
- Chess960: choose Chess960 as the start position in New game. The back row is shown as pieces with its number (0–959), and Another position draws a new one. To castle, move the king onto its own rook. The computer, hints and evaluation play by Chess960 rules; such games are unrated. PGN files say Chess960 and are read back as Chess960, also when another site writes the castling rights as KQkq.
- Board only (game menu or Settings): only the board, as large as the screen allows, with whose move it is above it where there is room. It stays on until you switch it off; Back or a tap on that line shows the buttons until your next move. Timed games, reviews and finished games keep the usual screen.
- Gamepads and handhelds: the d-pad moves a cursor over the board, A picks a piece up and puts it down, B puts it back, Start opens the menu, Select switches Board only, X asks for a hint, Y flips the board, and L1/R1 step through the game.
- Square and near-square screens (RG Rotate, Titan 2): a slim header, and the board reaches the screen edges, also with a large font. The board no longer moves when the header gets a second line or after the first move.
- New game is tidier: level and side, start position (Standard, Chess960, From a file), time control, then switches for hints and evaluation. More options is gone.
- The game menu in four groups: the game (Resign or End game last, in red), review, the board (switches for Board only, face-to-face pieces and text mode) and keep and share.
- Home: the four tiles share one height at any font size.
- A new icon: the board fills the whole tile, so it looks right on launchers that show square icons.
- Play Store app: Sloth calls himself a grandmonkey and sings while he thinks, a tongue-out face for your first game, and, with Playful extras on, the Buddy and bananas-vs-pancakes piece sets.

## 1.11.0 — December 2026
- In the course, the buddy teaches: it gives the chapter's tip and explains a wrong move, with Show me under it (before, the tip card took the buddy's place).
- Text mode on short screens: the move field stays above the on-screen keyboard.
- Developers: the dev build signs in at its own return address, so it no longer takes the store app's sign-in (which looped back to the website), and its icon has a DEV band.
- The score next to a move rounds halves up exactly, the same as on the website (+0.35 shows +0.4 on both).
- An analysis cut short by closing the app shows its progress again when the game is opened.
- Moving on from a wrong puzzle move stops the engine working out why it was wrong.
- Behind the scenes: the main screen code is split by screen (game, dialogs, puzzles, history, e-ink Home), and the app and the website share test cases (parity.json).

## 1.10.0 — December 2026
- Analyse a finished game: a game played without the evaluation can be rated afterwards (Analyse game at the end of a game, or in the menu), every move with its label and who is ahead, also while you review it. The game's rating does not change.
- After an inaccuracy, mistake or blunder, the header shows the move the engine would have played ("Mistake · best Nf3").
- A new logo: the rook in cream on a board of green and honey squares, with a one-colour themed icon.
- Play Store app: My puzzles. Make a puzzle from the position editor (play the solution, pick the goal and a theme as the hint), keep puzzles and sets in your account, share a link or send them to friends, and solve the puzzles other players made. Puzzle links (squarechess.org/p/…) open in the app. A club task can be a coach's puzzle set. Puzzles players made are never rated.
- Play Store app: new buddy Josh, Magnus's best friend, with his go-kart; the Little Banana and Tiny Robot pets; a Santa hat, the Magnus the Magnificent and Pancake T-shirts, a striped top and a Christmas jumper. Hats sit on Josh's afro, and choosing Nothing takes off the Evil Miner's hard hat, beard and pickaxe. The buddy and stickers are on for new installs.
- Play Store app installed from squarechess.org: Home says when a newer version is on the website (checked while you are signed in), and Help & About → App information can check for one.

## 1.9.0 — December 2026
- Home: the game you are carrying on is no longer repeated under Recent games. Record a game and the chess clock are smaller buttons in one row.
- Play Store app: online games with friends. Add a friend by code, link or username, then play daily games (one move a day, or every 3 or 7 days) or live games, with Little Robot's signals. Finished online games go to the game history. Play a friend on Home asks whether you play on this device or online.
- Play Store app: Clubs in the app. Players see their club, groups and tasks, and a task opens the chapter, theme or computer game it asks for. Play someone in your group challenges a group mate. Coaches and club admins run groups, join codes, sign-in cards, tasks, players and club settings from the app.
- Play Store app: Home has four main tiles: Play against computer, Puzzles, Play a friend and Clubs.

## 1.8.0 — December 2026
- Players: everyone who plays on a device has their own games, puzzles, ratings, buddy and settings, offline or signed in to their own squarechess.org account. The player's name and buddy are at the top of Home; tap it to switch.
- Save for later: keep a copy of a game (or of the position at any move) on Home, with a name, without stopping the game you are playing.
- The game timeline: moves you take back stay in the move list, greyed out, until you play a different move, with Redo and "Play from here". The move list can be selected and copied.
- Text mode: play without the board by typing your moves.
- Puzzles: only Rated puzzles change your puzzle rating. Practise again (a wrong puzzle comes back in 3 days), Try again, Show the solution, and a puzzle of the day.
- Screen readers keep saying "last move" on the last move's squares until the next move.
- Play Store app: every buddy has a ride (Banana Rocket, flying pancake, spaceship, paper plane, teacup, banana skateboard, flying banana, drill ship). New: the Evil Miner, the Little Pancake and Mining Robot pets, piece pets in white or black, face items (moustache, beard, clown nose, googly eyes, round glasses, eye patch), the Square Chess cap and T-shirt, Magnus without his cape, and Little Robot's metal lighter or darker. The buddy screen keeps your buddy in sight while you choose, with pictures of each item, and "Surprise me" puts together a random look. A signed-in player's club is a tile on Home.

## 1.7.2 — 29 November 2026
- Builds from the source code (F-Droid, GitHub releases) are offline only: no sign-in or sync, and no Internet permission. Backups to a file still work. Sign-in and sync stay in the Play Store app.
- The buddies are Square Chess's own characters and their artwork is no longer open source: Playful extras (the buddy and stickers) are in the Play Store app only. Builds from the source code, including F-Droid and GitHub releases, keep the worlds and everything else. A synced account keeps its buddy and stickers.

## 1.7.1
- Large tablets (about 9 inches and up, including 10-inch e-ink readers): text, buttons and tiles are larger, so the app suits the screen instead of looking like a stretched phone layout. The board still fills the space it has.
- The moves show as a list beside the board in landscape, or below it when there is room, instead of one scrolling line. Captured pieces share the other side.
- Puzzles, the course, progress, settings and help are at most a comfortable reading width on wide screens.
- Home uses two columns on wide screens only when there is something to put in the second one.
- The chapter summary's back link now says "‹ Course", where it goes.

## 1.7.0 — 28 November 2026
- Puzzle course: 27 short chapters of ten puzzles, from mate in one to endgames, with stars and a tip for each chapter.
- More ways to train puzzles: 29 single themes (fork, pin, back-rank mate and more), repeat sets of 10, 20 or 50 puzzles solved again and again with a time for each cycle, and a daily goal with a streak.
- After a wrong move in a puzzle, the app explains why it fails ("After d5, Black plays Bxf8. Black winning.") and can show the reply on the board.
- Progress by theme: puzzles per day, the themes to practise, and first-try accuracy for every theme.
- Ratings: a puzzle rating (it replaces the training level, so you keep your number) and a game rating for games against the computer. Each computer level has an estimated rating. Only a puzzle's first try counts; a game counts when it starts from the normal position without the evaluation, hints or taking back moves. A chart shows both ratings over 30 days. These are Square Chess ratings, not FIDE or online ratings.
- Optional sign-in to sync with squarechess.org (Settings → Sign in to sync): games, puzzle progress, ratings and your buddy on every device. The app now has the Internet permission for this, and uses it only after you sign in. Without an account, nothing leaves your device. Signing in happens in your browser; the app never sees your password. You can delete the account from the app or on the website.
- Backups: save and restore all your games, puzzle progress and settings as one file, without an account.
- The end of a game and a solved puzzle are clearer: the header keeps the result ("You won · Checkmate"), and a solved puzzle says so in large type with a Next button.

## 1.6.0 — 22 November 2026
- Playful extras (Settings, off by default): colourful worlds (Forest, Banana Jungle, Ocean and Space) that colour the board and the screens, and a buddy to choose: Little Robot, Magnus, the Girl, the Princess, Monkey, Sloth or Bob. The buddy cheers when you solve a puzzle, cries and says "try again" after a wrong move, and on bigger screens comments on games against the computer ("The computer played Nf3. Your move."). It sits beside or below the board and never makes the board smaller.
- Stickers for things you do (your first checkmate, puzzle streaks, winning against higher levels and more) unlock hats, things to hold, pets (every chess piece, the Lava Monster, Little Frosty and more) and other items. Magnus, the Girl and the Princess can have their skin tone and hair colour chosen; colours are never locked. "Unlock all items" lets you wear everything at once.
- Home on colour screens: tiles instead of a long list, a Continue card with the board, and your recent games. E-ink devices keep the plain list.
- Set up a position (Home, or "Set up from this position" in the game menu): place and remove pieces, choose who moves first, then play it against the computer or over the board.
- E-ink mode is unchanged: no worlds, the buddy in black and white without animation.
- Help & About: a link to squarechess.org.
- Fix: switching e-ink mode on, off and on again closed the app.

## 1.5.0 — 1 November 2026
- Chess clock: each panel has its own Turn button, so both players can read their own time. By default the top panel faces the player across the table.
- Screen readers: a board square says "selected" and "last move" after its name, and each new move is announced, also the computer's reply.
- Settings → Moves in words for screen readers: on by default ("White played Knight from g1 to f3"); off gives chess notation ("White played Nf3").

## 1.4.1 — 3 October 2026
- Release builds now use R8 code and resource shrinking. The APK is about half the size of the previous release, with the same app features.
- Added release checks for the optimized app and retained mapping files for crash reports.

## 1.4.0 — 2 October 2026
- Face-to-face pieces (Settings): in two-player games over the board, the pieces of the player at the top of the board are upside down, so both players see their own pieces upright when the phone or tablet lies flat between them. On by default; the layout and the texts do not turn.
- Board colours: a new Grey set. In e-ink mode, the dark squares can now be grey instead of lines (Settings → Board colours). Lines stay sharper in fast refresh modes.
- Close app: a button on Home and "Save & close app" in the game menu, for e-ink devices that hide the navigation bar. The game is saved before the app closes.
- Android 8.0 and newer (was Android 10), and 32-bit ARM devices such as older e-ink tablets. The APK is about half the size of 1.3.0.
- Fix: the game screen could close the database while a save was still running, which could crash the app on slow devices.

## 1.3.0 — 1 October 2026
- Puzzles (Home → Puzzles): 10,000 offline tactics puzzles from the Lichess puzzle database (CC0). Continue training picks puzzles near your training level; Quick 5 gives five puzzles and a short summary; Review mistakes brings back puzzles you solved with a mistake or a hint (again after 3, 7 and 30 days); Choose a theme trains checkmates, forks, pins, tactical motifs or endgames. The opponent's moves come automatically; a wrong move only shows "Not quite · try again". Solve by touch, drag or keyboard notation (SAN or UCI); Hint shows the move with the usual arrow. Works in e-ink mode. Puzzle progress is stored apart from your games (database version 7) and never appears in Game history. The engine is not used.
- Back key: Settings and Game history go back to Home; on the game screen Back clears a typed move, then leaves the review, then saves the game and goes Home.
- The board code is shared between games and puzzles (no change for games).

## 1.2.0 — 30 September 2026
- Optional evaluation: tick "Show evaluation" when you start a game against the computer or over the board. After each move the header shows the move's label (best move, good move, inaccuracy, mistake or blunder) and who is ahead, for example "+0.6 · White slightly better". The engine rates each position for 0.3 seconds at full strength, and the computer replies after the rating. The review shows the label of each move, and the move list counts each side's inaccuracies, mistakes and blunders. Off by default, because it uses more battery; the choice and the ratings are saved with the game (database version 6). Not available when you record a real-board game.
- Opening names: the header and the move list show the opening, for example "C60 Ruy Lopez", from the Lichess opening list (CC0). The names are in English in all languages.
- E-ink mode is on by default on more e-ink devices: Boyue/Likebook, Meebook, Bigme, Hanvon, Nook GlowLight, Tolino, Hisense A5 and A9, and other e-reader brands and boards. Brands that also make colour screens need an exact model.
- Castling: tap the king and then its own rook, or drag the king onto the rook. Tapping the king's destination square still works.
- With hints on, the Undo button now stays in the header and Review moves to the menu when there is not room for both.

## 1.1.0 — 30 September 2026
- Optional hints against the computer: tick "Allow hints" when you start the game. During your turn, Hint shows one suggested move from Fairy-Stockfish at full strength, as an arrow with a framed start square and a ring on the target square, plus the move in text ("Hint: Nf3 · Knight g1 → f3"). The shapes do not depend on colour. The hint never plays the move, does not stop the clock and is not saved in the PGN. It goes away when the position changes. Off by default; the choice is saved with the game (database version 5).
- E-ink mode (Settings): black and white only, without animations, for e-ink devices. Dark squares are hatched as in printed chess diagrams, and the selected square, the last move and check are shown by shapes. On by default on known e-ink devices.
- Languages: Simplified Chinese, Norwegian Bokmål, German, Spanish and French, in addition to English. The app follows the phone's language; Settings → Language chooses another one.
- Numbers from a held key: holding a letter key types its Alt character (E → 2 on a Titan), so long-press numbers work with keyboard apps such as PhysiBoard as well as Pastiera.
- E-ink mode: dialogs and menus have a black outline.
- Phones with a camera hole in the middle of the screen (for example the CMF Phone 2 Pro): the game header now sits below the camera instead of beside it.
- Fix: the standalone chess clock did not always pause when you left the app.

## 1.0.8 — 30 September 2026
- The APK no longer contains Google's encrypted dependency list (an extra signing block that F-Droid does not accept). The Play bundle still has it. No changes to the app itself.

## 1.0.7 — 30 September 2026
- Release builds use JDK 21, the same as the F-Droid build server, so F-Droid's build of the source matches the signed APK on GitHub Releases. No changes to the app itself.

## 1.0.6 — 29 September 2026
- Reproducible on any day and computer: the engine no longer embeds its compile date, and packaged assets keep LF line endings on every OS. No changes to the app itself.

## 1.0.5 — 29 September 2026
- Reproducible build: the native engine no longer embeds the build folder paths, so two builds of the same tag are byte-identical. This lets F-Droid publish the same signed APK as GitHub Releases. No changes to the app itself.
- F-Droid recipe (`.fdroid.yml`) and documentation (`docs/releases/fdroid.md`).
- CI uses the runner's Android SDK and current action versions; the release workflow can rebuild an existing tag.

## 1.0.4 — 29 September 2026
- Import games from a PGN file (Game history → Import): all games in the file, comments and variations ignored, duplicates skipped, unreadable games reported. Together with Export, this moves a game library between phones or between Play and other sources.
- New "How to play" guide in Help & About: game types, moving pieces, keyboard moves, levels, clocks, review, draws, game history and settings.
- About Square Chess and App information name the author, Christopher Ottesen.
- First standalone APK on GitHub Releases, signed with the standalone release key.
- Removed the Stockfish 19 build and the unused DataStore library; `verifyReleasePolicy` guards against proprietary Google libraries and new permissions.
- Emulator profile for the Light Phone III (1080 × 1240, 420 dpi).
- Repository prepared for open source: README, CONTRIBUTING, SECURITY, THIRD_PARTY_LICENSES, `docs/`, `fastlane/` store metadata, CI and tag-driven release workflows. Lint errors fixed.

## 1.0.3 — 29 September 2026 (Play internal testing)
- Drag-and-drop stays accurate after screen size changes.
- Game export works with more storage providers.

## 1.0.2 — 28 September 2026 (first Play release)
- Fairy-Stockfish (classical evaluation, no NNUE) replaces Stockfish 19; the app is about 80 MB smaller. Ten difficulty levels set the engine's own Skill Level and MultiPV.
- Fixed a race in the engine output pipe that could return the previous move.
- Full PGN export of the game library (filter by mode and period; save or share); game delete; dates and move counts in history.
- Resign against the computer; grouped game menu; last move in the header; review arrows no longer cover the board.
- Larger legal-move dots and capture rings, drag-and-drop, promotion with piece images, move sounds and vibration.
- Settings: sounds, vibration, legal moves, coordinates, board colours.
- Captured pieces and a move line appear only where the board cannot use the space.
- Privacy policy linked in Help & About.

## Before 1.0.2 — development
- Compact square board and physical-keyboard UCI/SAN entry.
- Computer, two-player and recording game types; integrated and standalone chess clocks.
- Room persistence with migrations, SAN history, promotion chooser, FEN import, PGN and FEN sharing.
