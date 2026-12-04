package com.dataespresso.squarechess

import androidx.room.*
import kotlin.random.Random

/** How an attempt ended. Only FIRST_TRY counts as solved without help. */
enum class AttemptResult { FIRST_TRY, WITH_HELP, ABANDONED }

/**
 * What the player has done with one puzzle. The catalogue itself is a read-only asset; only
 * this progress is stored. [reviewStep] is null for puzzles outside the review cycle.
 */
@Entity(tableName="puzzle_progress")
data class PuzzleProgress(
    @PrimaryKey val puzzleId: String,
    val attempts: Int,
    val solved: Int,
    val firstTrySolved: Int,
    val mistakes: Int,
    val hints: Int,
    val lastResult: String,
    val lastAttemptAt: Long,
    val reviewStep: Int?,
    val nextReviewAt: Long?,
    /** The first attempt: its result, when it was, and the rating change it made (Rated puzzles only). */
    val firstResult: String? = null,
    val firstAt: Long? = null,
    val ratedChange: Int? = null,
    /** The last attempt that was not solved first try. */
    val lastMissAt: Long? = null,
    /** Put on Practise again by hand ("Save for practice"). */
    @ColumnInfo(defaultValue="0") val saved: Boolean = false,
    /** When it left Practise again after three first-try days. */
    val clearedAt: Long? = null,
    /** The last local day ("yyyy-MM-dd") it counted toward the daily goal: each puzzle counts once a day. */
    val lastDay: String? = null,
) {
    val onList: Boolean get() = reviewStep != null
    fun ready(now: Long): Boolean = onList && (nextReviewAt ?: 0L) <= now
}

@Dao interface PuzzleProgressDao {
    @Query("SELECT * FROM puzzle_progress") suspend fun all(): List<PuzzleProgress>
    @Query("SELECT * FROM puzzle_progress WHERE puzzleId = :id") suspend fun get(id: String): PuzzleProgress?
    @Insert(onConflict=OnConflictStrategy.REPLACE) suspend fun save(progress: PuzzleProgress)
    @Query("DELETE FROM puzzle_progress") suspend fun deleteAll()
    @Query("SELECT puzzleId AS id, lastAttemptAt AS updated FROM puzzle_progress") suspend fun stamps(): List<RecordStamp>
}

private const val DAY_MS=24*60*60*1000L
/**
 * Practise again: a puzzle leaves the list after first-try solves on three different days: from the
 * next day, then at least 3 days later, then at least 7 days later. A miss or a hint starts the count
 * again. (The same rules as the website's puzzles.js; earlier versions used steps 0 to 3.)
 */
const val PRACTICE_DAYS=3
private val PRACTICE_GAPS_MS=listOf(3*DAY_MS,7*DAY_MS)
/** Kept so synced records from earlier versions (steps 0 to 3) are read. */
const val MAX_REVIEW_STEP=3

/** The next local midnight after [now]. */
fun nextDay(now: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Long =
    java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

/**
 * The progress after one attempt. [retry]: "Try again" straight after, which never moves the puzzle
 * on the list. [ratedChange]: the rating change this first attempt made (Rated puzzles only).
 */
fun recordAttempt(old: PuzzleProgress?, puzzleId: String, result: AttemptResult, mistakes: Int, hint: Boolean, now: Long,
                  retry: Boolean = false, ratedChange: Int? = null, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): PuzzleProgress {
    var step=old?.reviewStep; var due=old?.nextReviewAt; var cleared=old?.clearedAt
    if(result!=AttemptResult.FIRST_TRY) { step=0; due=nextDay(now,zone) }
    else if(old!=null && old.onList && !retry && now>=(old.nextReviewAt ?: 0L)) {
        val counted=minOf(old.reviewStep!!,PRACTICE_DAYS-1)+1
        if(counted>=PRACTICE_DAYS) { step=null; due=null; cleared=now } else { step=counted; due=now+PRACTICE_GAPS_MS[counted-1] }
    }
    val first=(old?.attempts ?: 0)==0
    return PuzzleProgress(
        puzzleId=puzzleId,
        attempts=(old?.attempts ?: 0)+1,
        solved=(old?.solved ?: 0)+if(result!=AttemptResult.ABANDONED) 1 else 0,
        firstTrySolved=(old?.firstTrySolved ?: 0)+if(result==AttemptResult.FIRST_TRY) 1 else 0,
        mistakes=(old?.mistakes ?: 0)+mistakes,
        hints=(old?.hints ?: 0)+if(hint) 1 else 0,
        lastResult=result.name,
        lastAttemptAt=now,
        reviewStep=step,
        nextReviewAt=due,
        firstResult=if(first) result.name else old?.firstResult,
        firstAt=if(first) now else old?.firstAt,
        ratedChange=if(first) ratedChange else old?.ratedChange,
        lastMissAt=if(result!=AttemptResult.FIRST_TRY) now else old?.lastMissAt,
        saved=(old?.saved ?: false) && step!=null,
        clearedAt=cleared,
        lastDay=old?.lastDay,
    )
}
/** "Save for practice": on the list, ready now. */
fun PuzzleProgress.savedForPractice(now: Long): PuzzleProgress =
    copy(saved=true, reviewStep=reviewStep ?: 0, nextReviewAt=if(onList) nextReviewAt else now, lastAttemptAt=maxOf(lastAttemptAt,now))
/** "Remove from the list". */
fun PuzzleProgress.removedFromPractice(now: Long): PuzzleProgress =
    copy(saved=false, reviewStep=null, nextReviewAt=null, lastAttemptAt=maxOf(lastAttemptAt,now))
/** Whether the first try was solved cleanly (older records without firstResult: only when it is certain). */
fun PuzzleProgress?.firstTryClean(): Boolean {
    if(this==null || attempts<=0) return false
    firstResult?.let { return it==AttemptResult.FIRST_TRY.name }
    return if(attempts==1) lastResult==AttemptResult.FIRST_TRY.name else firstTrySolved==attempts
}
/** The Practise again list: ready puzzles first (longest waiting first), then the others by when they are ready. */
data class PracticeList(val ready: List<PuzzleProgress>, val later: List<PuzzleProgress>) { val size: Int get() = ready.size+later.size }
fun practiceList(progress: Collection<PuzzleProgress>, now: Long): PracticeList {
    val list=progress.filter { it.onList }.sortedBy { it.nextReviewAt ?: 0L }
    return PracticeList(list.filter { it.ready(now) }, list.filterNot { it.ready(now) })
}
/** A synced record against this device's: the newer one wins, the first try is the earliest either knows. */
fun mergePuzzleRecords(local: PuzzleProgress?, remote: PuzzleProgress): PuzzleProgress {
    if(local==null) return remote
    val newer=if(remote.lastAttemptAt>local.lastAttemptAt) remote else local
    val older=if(newer===remote) local else remote
    val first=if(older.firstAt!=null && (newer.firstAt==null || older.firstAt<newer.firstAt)) older else newer
    return newer.copy(firstAt=first.firstAt, firstResult=first.firstResult, ratedChange=first.ratedChange)
}
/**
 * The puzzle of the day: the same puzzle for everyone on a date (FNV-1a hash of "yyyy-MM-dd" over the
 * pack, among puzzles rated 800 to 1800), the same as the website's dailyPuzzle.
 */
fun dailyPuzzle(pool: List<Puzzle>, day: String): Puzzle? {
    val pick=pool.filter { it.rating in 800..1800 }
    if(pick.isEmpty()) return null
    var hash=0x811c9dc5L
    for(c in day) { hash=hash xor c.code.toLong(); hash=(hash*0x01000193L) and 0xffffffffL }
    return pick[(hash%pick.size).toInt()]
}
/** Difficulty for Rated puzzles: how far from the player's rating to look. */
enum class PuzzleDifficulty(val offset: Int) { EASIER(-300), NORMAL(0), HARDER(300) }

/** The puzzle rating a new player starts with; stored as "trainingLevel" (see Rating.kt). */
const val START_TRAINING_LEVEL=1100
const val MIN_TRAINING_LEVEL=600
const val MAX_TRAINING_LEVEL=2500

/**
 * A new puzzle near [level]: first unseen puzzles within 150 points, then within 300, then any
 * unseen one, then the least recently seen. [group] or a single [tag] limits the themes; [avoid]
 * (for example the last few puzzles, or a Quick 5 set) is never chosen while anything else is left.
 */
fun choosePuzzle(pool: List<Puzzle>, level: Int, progress: Map<String,PuzzleProgress>, avoid: Set<String>,
                 group: ThemeGroup?, random: Random, tag: String? = null): Puzzle? {
    val matching=pool.filter { (group==null || group in it.group) && (tag==null || tag in it.themes) && it.id !in avoid }
    if(matching.isEmpty()) return null
    val unseen=matching.filter { it.id !in progress }
    for(band in listOf(150,300)) {
        val near=unseen.filter { kotlin.math.abs(it.rating-level)<=band }
        if(near.isNotEmpty()) return near[random.nextInt(near.size)]
    }
    if(unseen.isNotEmpty()) return unseen.minBy { kotlin.math.abs(it.rating-level) }
    return matching.minBy { progress[it.id]?.lastAttemptAt ?: 0L }
}

/** Puzzles due for review at [now], the longest overdue first. */
fun dueForReview(progress: Collection<PuzzleProgress>, now: Long): List<String> = practiceList(progress,now).ready.map { it.puzzleId }

/** Totals for the Progress panel. */
data class PuzzleTotals(val attempted: Int, val solvedFirstTry: Int, val solvedWithHelp: Int, val due: Int,
                        val onList: Int = 0, val cleared: Int = 0, val firstTryRate: Double = 0.0)

fun puzzleTotals(progress: Collection<PuzzleProgress>, now: Long): PuzzleTotals {
    val list=practiceList(progress,now)
    return PuzzleTotals(
        attempted=progress.size,
        solvedFirstTry=progress.count { it.firstTrySolved>0 },
        solvedWithHelp=progress.count { it.firstTrySolved==0 && it.solved>0 },
        due=list.ready.size, onList=list.size, cleared=progress.count { it.clearedAt!=null },
        firstTryRate=if(progress.isEmpty()) 0.0 else progress.count { it.firstTryClean() }.toDouble()/progress.size
    )
}

/** One finished puzzle in a Quick 5 set. */
data class QuickResult(val puzzleId: String, val result: AttemptResult, val hint: Boolean)
const val QUICK_SET_SIZE=5
