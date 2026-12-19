package com.dataespresso.squarechess

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*

/**
 * Puzzles: the board while a puzzle is on, the summaries after a run, the training pages, and
 * otherwise the puzzle landing page. [myPuzzles]: the player can make and receive puzzles (signed
 * in, Play Store app). [cancelDraft] clears a typed move and says whether there was one; it reads the
 * activity's current draft. [onScreen] leaves for another screen of the app ("home", "mypuzzles").
 */
@Composable fun PuzzleScreens(puzzleUi: PuzzleUi, puzzles: PuzzleViewModel, prefs: AppSettings, draft: NotationDraft, earned: Set<Sticker>,
                              myPuzzles: Boolean, myPuzzlesWaiting: Int, onClearDraft: () -> Unit, onPlayDraft: () -> Unit, cancelDraft: () -> Boolean, onScreen: (String) -> Unit) {
    when {
        puzzleUi.session!=null -> {
            // Back clears a typed move first (the BackHandler above), then leaves the puzzle.
            // A puzzle players made goes back to My puzzles.
            val leave={ val custom=puzzleUi.mode==PuzzleMode.CUSTOM; puzzles.exit(); if(custom && myPuzzles) onScreen("mypuzzles") }
            BackHandler(draft.text.isEmpty()) { leave() }
            PuzzleBoardScreen(puzzleUi,prefs,draft,earned,
                onMove={ move -> onClearDraft(); puzzles.move(move) },
                onHint={puzzles.showHint()},onHideHint={puzzles.hideHint()},onNext={puzzles.next()},
                onExit={ onClearDraft(); leave() },
                onClearDraft={onClearDraft()},onPlayDraft=onPlayDraft,
                cancelDraft=cancelDraft,
                onTogglePreview={puzzles.togglePreview()},
                onSolution={puzzles.showSolution()},onSolutionStep={puzzles.solutionStep()},
                onTryAgain={ onClearDraft(); puzzles.tryAgain() },onKeep={ puzzles.keepForPractice(it) })
        }
        puzzleUi.quickFinished -> {
            BackHandler { puzzles.exit() }
            QuickSummary(puzzleUi,onAgain={puzzles.startQuick()},onDone={puzzles.exit()})
        }
        puzzleUi.customSummaryShown -> {
            BackHandler { puzzles.closeCustom() }
            CustomSummary(puzzleUi,onAgain={ puzzles.startCustom(it) },
                onMyPuzzles=if(myPuzzles) { { puzzles.closeCustom(); onScreen("mypuzzles") } } else null,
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
            BackHandler { onScreen("home") }
            PuzzleLanding(puzzleUi,onHome={onScreen("home")},onTraining={puzzles.startTraining()},
                onQuick={puzzles.startQuick()},onReview={puzzles.startReview()},onTheme={puzzles.startTheme(it)},
                onTag={puzzles.startTag(it)},onView={puzzles.openView(it)},onGoal={puzzles.setGoal(it)},
                onDaily={puzzles.startDaily()},onShowRating={puzzles.setShowRating(it)},
                myPuzzlesWaiting=if(myPuzzles) myPuzzlesWaiting else null,onMyPuzzles={onScreen("mypuzzles")})
        }
    }
}
