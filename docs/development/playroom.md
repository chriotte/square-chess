# Playroom

Optional colour and play for Square Chess. With the Classic world and Playful extras off (the default), the app looks and behaves as before.

## Parts

| Part | Setting | Code |
|---|---|---|
| Recent games on Home | Always on, below the menu | `RecentGamesList` in `PlayroomUi.kt` |
| Worlds: Forest, Banana Jungle, Ocean, Space | Settings → World | `World` (`Playroom.kt`), palettes in `Palette.kt`, drawings in `WorldArt.kt` |
| Buddy and stickers | Settings → Playful extras | `Buddy`, `Item`, `Sticker` (`Playroom.kt`), figure in `BuddyArt.kt` (private; see below), rules in `Stickers.kt`, game remarks in `GameBuddy.kt` |

## Rules

- **The board never gets smaller.** In puzzles and computer games the buddy uses only the space beside the board (wide screens) or what is left below it after the review bar, move strip and captured rows (tall screens). On small screens such as the Titan 2 Elite it does not appear there at all.
- **The first screen of Home stays the same.** The recent-games list sits below the menu, reached by scrolling, with a link to the whole history.
- **On board screens the buddy speaks in a bubble.** In a world it stands in a small framed scene of that world (wood, bamboo, a brass or steel porthole); in Classic and on e-ink it stands on the screen itself.
- **The board screen stays plain.** Worlds are drawn behind Home, Settings, history, the buddy screen and the puzzle menu, never behind a board or the clock. A world gives the board its own square colours.
- **E-ink mode wins.** It ignores the world and draws the buddy as a still black line drawing.
- **Gentle motion, no nagging.** The buddy breathes, waves, jumps, cries and throws pancakes in short bursts: about six seconds after each change (a new line, pose or outfit) or a tap, then it settles and the screen stops redrawing. It holds still in e-ink mode and when the phone's animations are off. No streaks, no notifications. Losing never takes a sticker away.
- **Locked items explain themselves.** Tapping one shows its sticker and how to earn it under the chips. Unlock all items lets every item be worn; stickers are still earned by playing.
- **Stickers are worked out, not stored.** `earnedStickers` replays saved games and reads puzzle progress, so turning Playful extras on later gives credit for earlier games. Only the outfit, the chosen buddy and the stickers already announced are saved, with the other settings.
- **Drawn in code.** Worlds and buddies are shapes, so the APK carries no pictures and stays reproducible for F-Droid (the open source build, which has no buddies).

## The buddies' artwork

The buddies (their drawings, names, introductions and lines) and the Buddy pieces are not open source. They are kept in a private repository and built into the Play Store app only; `app/build.gradle.kts` adds them when the folder is present (`privateArt`, or `-PopenSource=true` to leave them out). Without them the app builds from `app/src/publicArt`: `BUDDY_ART` is false, the Playful extras switch and the Buddy pieces are hidden, and the saved Playroom choices are kept and synced unchanged. Worlds, stickers and the rest of the Playroom code stay in this repository.


## In games against the computer

`gameRemark` decides what the buddy says: its own line while the computer thinks, praise or a gentle "keep going" when the evaluation is on, "Check!" or "Nice capture!" otherwise, then "The computer played Nf3. Your move." and a warning when the king is in check. Screen readers already hear each move, so the buddy's card is read on request, not announced.

## Stickers

Each sticker is one condition in `earnedStickers`. "Player" means the person at the device: the human against the computer, and either side in a two-player or recorded game. The two puzzle-theme stickers (Hot streak, Far sight) wait until the puzzle pack has been read, which happens the first time Puzzles is opened.

## Tests

- `PlayroomTest.kt`: sticker rules on short real games, outfit saving, game remarks, and text contrast on every world's cards.
- `PlayroomDeviceTest.kt`: the buddy on Home, the recent-games list, the buddy screen, and no buddy with Playful extras off.

## Set up a position

Home → Set up a position (also Menu → Set up from this position during a game) opens `PositionEditorScreen` in `PositionEditor.kt`. Pieces are placed from a palette; tapping a square that holds the chosen piece empties it. Castling rights follow the kings and rooks still on their starting squares. `editorProblem` explains what blocks play (kings, pawns on the edge, the waiting side in check, a finished position), and the position then goes to the usual new-game dialog as a starting FEN, for a game against the computer or between two people. Tests: `PositionEditorTest.kt`.

## Home

Colour screens use `TileHome` (`HomeScreen.kt`): the game to continue, four tiles (computer, puzzles, over the board, set up a position), two small buttons (record a real game, chess clock) and recent games as a sideways row; screens 900 dp and wider get two columns, with the buddy and the recent games on the right. E-ink keeps the plain list in `MainActivity`, which suits e-paper. Both use the same labels, so tests and screen-reader users find options by the same names.
