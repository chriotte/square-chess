package com.dataespresso.squarechess

import com.github.bhlangonijr.chesslib.Board
import com.github.bhlangonijr.chesslib.Piece
import com.github.bhlangonijr.chesslib.PieceType
import com.github.bhlangonijr.chesslib.move.Move
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max

/*
 * Scoresheet decoding: turns what was read in each box of a handwritten scoresheet into a legal game.
 *
 * Pure logic on strings and numbers (no Android), so it can be ported to the website as it is:
 * the only outside part is a move generator (chesslib here, chess.js on the web).
 *
 * The idea: a box is never read on its own. At every box the decoder tries each legal move of the
 * position reached so far and asks how well that move, written the ways people write it ("Nxe4",
 * "NXE4", "NE4", "XE5" for "dxe5", "0-0" ...), fits what the recogniser saw. A beam search keeps the
 * best few games. So a misread letter, a missing "x" or "+", or a move the player wrote wrongly
 * still ends in a legal game: the legal move that fits best. A few repairs are allowed, each with a
 * cost: a box that holds no move (crossed out, scribbled), and a move that was played but not written.
 *
 * Scores are natural logarithms. [CellReading.fit] is 0 when a box shows exactly the written form,
 * and more negative the worse it fits.
 */

/** The recogniser's alphabet after folding case: files and pieces in capitals, 0 and O both "O". */
const val SCORESHEET_ALPHABET = "ABCDEFGHKNQROX12345678+#=-"

/** What the recogniser saw in one box. */
interface CellReading {
    /** No ink in the box. */
    val empty: Boolean
    /** How the box reads at best, for display (in [SCORESHEET_ALPHABET]). */
    val text: String
    /** How well the box fits [written] (a string in [SCORESHEET_ALPHABET]): 0 is a perfect fit, below 0 worse. */
    fun fit(written: String): Double
}

/** Characters often mistaken for each other in handwriting, both ways. */
val SCORESHEET_CONFUSIONS: List<Pair<Char, Char>> = listOf(
    'K' to 'R', 'K' to 'X', 'R' to 'A', 'R' to 'B', 'H' to '4', 'H' to 'N', 'H' to 'A', 'A' to '4',
    '1' to '7', 'C' to 'G', 'C' to '6', 'C' to 'E', 'G' to '6', 'B' to '6', 'B' to '8', 'B' to '3', 'B' to 'D', 'B' to 'R',
    'D' to 'O', 'O' to 'Q', 'O' to '6', 'Q' to 'G', 'Q' to '2',
    'E' to 'F', 'E' to '6', 'F' to '7', '5' to '6', '5' to '3', '3' to '8', '2' to '7', '6' to '8',
    'X' to '+', 'X' to 'K', 'N' to 'K', 'N' to 'R', '+' to '#', '-' to '=',
)

/** Letters outside the alphabet that stand for one inside it (I/l for 1, Z for 2, S for 5, b for 6 ...). */
private val LOOKALIKE = mapOf(
    'I' to '1', 'L' to '1', 'l' to '1', 'i' to '1', '|' to '1', 'J' to '1', 'T' to '+', 't' to '+',
    'Z' to '2', 'z' to '2', 'S' to '5', 's' to '5', 'b' to '6', 'P' to 'B', 'U' to 'D', 'V' to 'N',
    'M' to 'N', 'W' to 'N', 'Y' to 'X', 'y' to 'X', '0' to 'O', 'o' to 'O', 'q' to 'Q', '9' to 'G', '*' to '+',
)

/** Folds a typed or read string into [SCORESHEET_ALPHABET] (unknown characters are dropped). */
fun foldScoresheetText(raw: String): String = buildString {
    for (c in raw) {
        val folded = LOOKALIKE[c] ?: c.uppercaseChar()
        val mapped = LOOKALIKE[folded] ?: folded
        if (mapped in SCORESHEET_ALPHABET) append(mapped)
    }
}

private val confusable: Set<Long> = SCORESHEET_CONFUSIONS.flatMap { (a, b) -> listOf(key(a, b), key(b, a)) }.toSet()
private fun key(a: Char, b: Char) = (a.code.toLong() shl 16) or b.code.toLong()
/** Characters people leave out or add freely. */
private const val LIGHT = "X+#=-"

/** Cost of reading [a] where [b] was written. */
internal fun substitutionCost(a: Char, b: Char): Double = when {
    a == b -> 0.0
    key(a, b) in confusable -> 1.3
    else -> 4.0
}
private fun indelCost(c: Char) = if (c in LIGHT) 1.3 else 3.2

/** Weighted edit distance with the confusion table. */
internal fun scoresheetDistance(read: String, written: String): Double {
    val n = read.length; val m = written.length
    var prev = DoubleArray(m + 1)
    for (j in 1..m) prev[j] = prev[j - 1] + indelCost(written[j - 1])
    for (i in 1..n) {
        val cur = DoubleArray(m + 1)
        cur[0] = prev[0] + indelCost(read[i - 1])
        for (j in 1..m) {
            cur[j] = minOf(prev[j - 1] + substitutionCost(read[i - 1], written[j - 1]),
                prev[j] + indelCost(read[i - 1]), cur[j - 1] + indelCost(written[j - 1]))
        }
        prev = cur
    }
    return prev[m]
}

/**
 * A box read as a ranked list of strings with probabilities (from a recogniser that gives text, or
 * typed in tests). The fit of a written form is the best candidate's log-probability, less the edit
 * cost between them, relative to the top candidate.
 */
class TextReading(candidates: List<Pair<String, Double>>) : CellReading {
    constructor(vararg texts: String) : this(texts.mapIndexed { i, t -> t to 1.0 / (i + 1) })
    private val options = candidates.map { (t, p) -> foldScoresheetText(t) to ln(p.coerceAtLeast(1e-9)) }.filter { it.first.isNotEmpty() }
    private val top = options.maxOfOrNull { it.second } ?: 0.0
    override val empty = options.isEmpty()
    override val text = options.maxByOrNull { it.second }?.first.orEmpty()
    override fun fit(written: String): Double =
        if (empty) EMPTY_FIT else options.maxOf { (t, lp) -> lp - top - scoresheetDistance(t, written) }
}

/** The fit of any move to an empty box in the middle of a game (a player forgot to write it). */
const val EMPTY_FIT = -6.0

/**
 * A box read by the CTC recogniser: [logProbs] has one row per image column (frame) and one column
 * per class, class 0 being the CTC blank and class k the alphabet's (k-1)th character. The fit of a
 * written form is log P(written | box) by the CTC forward pass, relative to the best single path.
 * Each frame is first smoothed towards confusable characters, so one badly read letter costs a few
 * points rather than ruling a move out.
 */
class CtcReading(logProbs: Array<FloatArray>, private val inkless: Boolean = false) : CellReading {
    private val frames: Array<DoubleArray> = smooth(logProbs)
    /** The same in probabilities, for the forward pass. */
    private val probs: Array<DoubleArray> = Array(frames.size) { t -> DoubleArray(frames[t].size) { exp(frames[t][it]) } }
    private val best = frames.sumOf { f -> f.max() }
    override val text: String = run {
        val sb = StringBuilder(); var prev = 0
        for (f in frames) {
            var k = 0; for (c in f.indices) if (f[c] > f[k]) k = c
            if (k != prev && k != 0) sb.append(SCORESHEET_ALPHABET[k - 1])
            prev = k
        }
        sb.toString()
    }
    /** No ink, or nothing but blanks read. */
    override val empty: Boolean get() = inkless || text.isEmpty()
    private val cache = HashMap<String, Double>()
    override fun fit(written: String): Double = if (empty) EMPTY_FIT else cache.getOrPut(written) { forward(written) - best }

    /** log P(written) by the CTC forward pass, in probabilities rescaled every frame (no logarithm per step). */
    private fun forward(written: String): Double {
        val labels = written.mapNotNull { c -> SCORESHEET_ALPHABET.indexOf(c).takeIf { it >= 0 }?.plus(1) }
        val s = 2 * labels.size + 1
        val ext = IntArray(s) { if (it % 2 == 0) 0 else labels[it / 2] }
        if (labels.size > probs.size) return Double.NEGATIVE_INFINITY
        var alpha = DoubleArray(s); var next = DoubleArray(s)
        alpha[0] = probs[0][0]
        if (s > 1) alpha[1] = probs[0][ext[1]]
        var logScale = 0.0
        for (t in 1 until probs.size) {
            val p = probs[t]
            var sum = 0.0
            for (i in 0 until s) {
                var a = alpha[i]
                if (i >= 1) a += alpha[i - 1]
                if (i >= 2 && ext[i] != 0 && ext[i] != ext[i - 2]) a += alpha[i - 2]
                val v = a * p[ext[i]]
                next[i] = v; sum += v
            }
            if (sum <= 0.0) return Double.NEGATIVE_INFINITY
            for (i in 0 until s) next[i] /= sum
            logScale += ln(sum)
            val swap = alpha; alpha = next; next = swap
        }
        val end = if (s > 1) alpha[s - 1] + alpha[s - 2] else alpha[0]
        return if (end <= 0.0) Double.NEGATIVE_INFINITY else ln(end) + logScale
    }

    companion object {
        private val partners: Array<IntArray> = Array(SCORESHEET_ALPHABET.length + 1) { k ->
            if (k == 0) IntArray(0) else {
                val c = SCORESHEET_ALPHABET[k - 1]
                SCORESHEET_CONFUSIONS.mapNotNull { (a, b) -> when (c) { a -> b; b -> a; else -> null } }
                    .map { SCORESHEET_ALPHABET.indexOf(it) + 1 }.filter { it > 0 }.distinct().toIntArray()
            }
        }
        /** p' = 0.9 p + 0.08 (p of confusable characters, shared out) + 0.02 uniform. */
        fun smooth(lp: Array<FloatArray>): Array<DoubleArray> = Array(lp.size) { t ->
            val p = DoubleArray(lp[t].size) { exp(lp[t][it].toDouble()) }
            val q = DoubleArray(p.size) { 0.9 * p[it] + 0.02 / p.size }
            for (k in 1 until p.size) {
                val ps = partners[k]
                if (ps.isEmpty()) q[k] += 0.08 * p[k] else for (o in ps) q[o] += 0.08 * p[k] / ps.size
            }
            q[0] += 0.08 * p[0]
            DoubleArray(q.size) { ln(q[it]) }
        }
    }
}

/** Standard algebraic notation for [move] on [board] (before the move), with + or #. */
fun sanFor(board: Board, move: Move, legal: List<Move> = board.legalMoves(), whileMade: (Board) -> Unit = {}): String {
    val piece = board.getPiece(move.from)
    val type = piece.pieceType
    val sb = StringBuilder()
    val fileStep = move.to.file.ordinal - move.from.file.ordinal
    if (type == PieceType.KING && (fileStep == 2 || fileStep == -2)) sb.append(if (fileStep > 0) "O-O" else "O-O-O")
    else {
        val capture = board.getPiece(move.to) != Piece.NONE || (type == PieceType.PAWN && move.from.file != move.to.file)
        if (type == PieceType.PAWN) {
            if (capture) sb.append(fileChar(move.from)).append('x')
        } else {
            sb.append(type.sanSymbol)
            val rivals = if (type == PieceType.KING) emptyList() else legal.filter { it.to == move.to && it != move && board.getPiece(it.from) == piece }
            if (rivals.isNotEmpty()) {
                val sameFile = rivals.any { it.from.file == move.from.file }
                val sameRank = rivals.any { it.from.rank == move.from.rank }
                if (!sameFile) sb.append(fileChar(move.from))
                else if (!sameRank) sb.append(rankChar(move.from))
                else sb.append(fileChar(move.from)).append(rankChar(move.from))
            }
            if (capture) sb.append('x')
        }
        sb.append(fileChar(move.to)).append(rankChar(move.to))
        if (move.promotion != Piece.NONE) sb.append('=').append(move.promotion.pieceType.sanSymbol)
    }
    board.doMove(move)
    if (board.isKingAttacked) sb.append(if (board.legalMoves().isEmpty()) '#' else '+')
    whileMade(board)
    board.undoMove()
    return sb.toString()
}
private fun fileChar(sq: com.github.bhlangonijr.chesslib.Square) = 'a' + sq.file.ordinal
private fun rankChar(sq: com.github.bhlangonijr.chesslib.Square) = '1' + sq.rank.ordinal

/**
 * The ways a player may write a move, folded into [SCORESHEET_ALPHABET], each with a cost (how
 * unlikely that way is). The cost is added to the box's fit.
 */
fun writtenForms(san: String, from: String, to: String): List<Pair<String, Double>> {
    val suffix = san.takeLastWhile { it == '+' || it == '#' }
    val body = san.dropLast(suffix.length).uppercase()
    val cores = LinkedHashMap<String, Double>()
    fun add(form: String, cost: Double) { if (form.isNotEmpty() && (cores[form] ?: Double.MAX_VALUE) > cost) cores[form] = cost }
    add(body, 0.0)
    if (body.startsWith("O-O")) {
        add(body.replace("-", ""), 0.3)
    } else {
        // From the SAN, where a pawn's file is small and a bishop's B is not.
        val pawn = san[0] in 'a'..'h'
        if ('X' in body) {
            add(body.replace("X", ""), 1.2)
            if (pawn) { add(body.substring(1), 0.2); add(body.substring(2), 2.0) }
        }
        if ('=' in body) { add(body.replace("=", ""), 0.3); add(body.substringBefore('='), 1.5) }
        if (!pawn) {
            // Without a needed disambiguation, and without the piece letter (a part left out).
            val dest = body.takeLast(2)
            val capture = if ('X' in body) "X" else ""
            add(body[0] + capture + dest, 0.6)
            add(capture + dest, 3.0)
            add(dest, 3.5)
        }
        // Long algebraic: e2e4, Ng1-f3, Bc4xf7.
        val piece = if (pawn) "" else body[0].toString()
        val link = if ('X' in body) "X" else ""
        add(piece + from.uppercase() + link + to.uppercase(), 1.5)
        add(piece + from.uppercase() + (if (link.isEmpty()) "-" else link) + to.uppercase(), 1.5)
    }
    val out = ArrayList<Pair<String, Double>>()
    for ((core, cost) in cores) {
        when (suffix) {
            "+" -> { out += core + "+" to cost; out += core to cost + 0.6; out += "$core#" to cost + 2.5 }
            "#" -> { out += "$core#" to cost; out += "$core+" to cost + 0.5; out += core to cost + 0.9; out += "$core++" to cost + 0.7 }
            else -> { out += core to cost; out += "$core+" to cost + 2.0 }
        }
    }
    return out
}

/** How a decoded move came about. */
enum class DecodedKind {
    /** The box fits this move well. */
    READ,
    /** The box does not fit any legal move well: this is the best guess. */
    GUESSED,
    /** No box: a move the decoder added because the sheet seems to have left it out. */
    ADDED,
    /** Set by the person checking the sheet (a box's move, or a move they put in). */
    CHOSEN,
}

data class MoveOption(val san: String, val uci: String, val probability: Double)

/**
 * One half-move of the decoded game. [cell] is the box it was read from (null for a move without a
 * box: [DecodedKind.ADDED], or put in by the person). [at] is [cell], or for a move without a box,
 * the box it comes before (the number of boxes when it comes after them all).
 */
data class DecodedMove(
    val ply: Int,
    val cell: Int?,
    val san: String,
    val uci: String,
    val kind: DecodedKind,
    /** How sure the decoder is, 0..1, among the legal moves at this point. */
    val confidence: Double,
    /** The best moves at this point, most likely first (includes this move). */
    val options: List<MoveOption>,
    val at: Int,
) {
    /** Worth a look from the person: not read clearly. */
    val doubtful: Boolean get() = kind == DecodedKind.GUESSED || kind == DecodedKind.ADDED || (kind == DecodedKind.READ && confidence < 0.8)
    /** Set or put in by the person checking the sheet. */
    val byHand: Boolean get() = kind == DecodedKind.CHOSEN
}

data class DecodedGame(
    val initialFen: String,
    val moves: List<DecodedMove>,
    /** Boxes that the decoder treated as not holding a move. */
    val skippedCells: List<Int>,
    val score: Double,
    /** Boxes read (up to the last with ink). */
    val boxes: Int = 0,
    /** Boxes whose move set by the person no longer fits the moves before it, so it was left out. */
    val unfit: List<Int> = emptyList(),
    /** Boxes before which moves put in by the person no longer fit, so they were left out. */
    val unfitAdded: List<Int> = emptyList(),
) {
    val uci: List<String> get() = moves.map { it.uci }
}

/** A box the person fixed: the move played there, or [NO_MOVE] for a box that holds no move. */
const val NO_MOVE = "-"

/**
 * What the person changed on the check screen; the decoder keeps to it. Moves are given as SAN or
 * UCI and must be legal where they fall; one that is not is reported in [DecodedGame.unfit].
 */
data class SheetEdits(
    /** Box to the move written there, or [NO_MOVE]. */
    val boxes: Map<Int, String> = emptyMap(),
    /** Moves without a box that the person put in, played before the box of the key (in that order). */
    val added: Map<Int, List<String>> = emptyMap(),
    /** Boxes before which the decoder adds no move of its own (the person took one out there). */
    val noAdd: Set<Int> = emptySet(),
)

/** A position as a map key: the pieces, the side to move and castling (move counters and en passant left out). */
internal fun positionKey(fen: String): String = fen.split(' ').take(3).joinToString(" ")

class ScoresheetDecoder(
    val beamWidth: Int = 48,
    /** Cost of a box that holds no move. */
    val skipCost: Double = 9.0,
    /** Cost of a move that was not written down. */
    val addCost: Double = 9.0,
    val maxRepairs: Int = 4,
    /** Below this fit (with the form's cost) a move is a guess rather than a reading. */
    val guessBelow: Double = -3.5,
    /** Boxes ahead that check a doubtful move: the best game after each option is decoded this far. */
    val lookahead: Int = 6,
) {
    /** A game so far: [cell] is the next box to read. */
    private class Hyp(
        val fen: String, val key: String, val cell: Int, val score: Double, val parent: Hyp?, val uci: String?,
        val san: String?, val fromCell: Int?, val skipped: Int?, val repairs: Int,
        val lastTo: String?, val lastCapture: Boolean, val hand: Boolean,
    )

    /** A legal move with its SAN and the position it leads to. */
    private class Cand(val uci: String, val san: String, val fen: String, val capture: Boolean) {
        val key = positionKey(fen)
        val to: String = uci.substring(2, 4)
        val id = "$san $uci"
    }

    /** Written forms by move. */
    private val forms = HashMap<String, List<Pair<String, Double>>>()

    /** Legal moves by position; bounded, positions repeat mostly within a few boxes. */
    private val expansions = object : LinkedHashMap<String, List<Cand>>(1024, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Cand>>?) = size > 4000
    }

    private fun candidates(h: Hyp): List<Cand> = candidates(h.fen)
    private fun candidates(fen: String): List<Cand> = synchronized(expansions) { expansions[fen] } ?: expand(fen).also { synchronized(expansions) { expansions[fen] = it } }

    /** The legal moves in UCI order, so that the website's decoder meets them in the same order. */
    private fun expand(fen: String): List<Cand> {
        val board = SCRATCH.get()!!.apply { loadFromFen(fen) }
        val legal = board.legalMoves()
        return legal.map { m ->
            var after = ""
            val san = sanFor(board, m, legal) { after = it.fen }
            Cand(m.toString(), san, after, 'x' in san)
        }.sortedBy { it.uci }
    }

    /** A weak sense of what is played: recaptures and checks are common. */
    private fun prior(h: Hyp, c: Cand): Double {
        var p = 0.0
        if (h.lastCapture && c.capture && h.lastTo == c.to) p += 0.8
        if (c.capture) p += 0.2
        if (c.san.endsWith('+') || c.san.endsWith('#')) p += 0.2
        return p
    }

    private fun matches(c: Cand, move: String) = c.uci == move || c.san == move

    private inner class Run(val cells: List<CellReading>, val edits: SheetEdits) {
        private val fits = Array(cells.size) { HashMap<String, Double>() }
        /** Boxes where an edit did not fit (main search only). */
        val unfit = LinkedHashSet<Int>()
        val unfitAdded = LinkedHashSet<Int>()
        fun fit(i: Int, c: Cand): Double = fits[i].getOrPut(c.id) {
            synchronized(forms) { forms.getOrPut(c.id) { writtenForms(c.san, c.uci.substring(0, 2), c.to) } }.maxOf { (form, cost) -> cells[i].fit(form) - cost }
        }
        fun child(h: Hyp, c: Cand, cell: Int?, score: Double, nextCell: Int, repairs: Int, hand: Boolean = false) =
            Hyp(c.fen, c.key, nextCell, score, h, c.uci, c.san, cell, null, repairs, c.to, c.capture, hand)
        fun skip(h: Hyp, i: Int, score: Double, repairs: Int) =
            Hyp(h.fen, h.key, i + 1, score, h, null, null, null, i, repairs, h.lastTo, h.lastCapture, false)

        /** Plays the person's moves without a box on [h]; null when one is not legal there. */
        fun playAdded(h: Hyp, moves: List<String>, at: Int): Hyp? {
            var cur = h
            for (m in moves) {
                val c = candidates(cur).firstOrNull { matches(it, m) } ?: return null
                cur = child(cur, c, null, cur.score, at, cur.repairs, hand = true)
            }
            return cur
        }

        /**
         * Beam search over boxes [start] until [end] (exclusive), from [from]. The first [skipAdded]
         * of the person's moves before box [start] are already played. [addAtStart]: the decoder may
         * add a move of its own before box [start].
         */
        fun search(from: Hyp, start: Int, end: Int, width: Int = beamWidth, skipAdded: Int = 0, addAtStart: Boolean = false, main: Boolean = false): Hyp? {
            var beam = listOf(from)
            var i = start
            while (true) {
                val added = edits.added[i]?.drop(if (i == start) skipAdded else 0).orEmpty()
                if (added.isNotEmpty()) {
                    val played = beam.mapNotNull { playAdded(it, added, i) }
                    if (played.isEmpty()) { if (main) unfitAdded += i } else beam = played
                }
                if (i >= end) break
                var next = step(beam, i, edits.boxes[i], addAtStart || i > start)
                if (next.isEmpty() && edits.boxes[i] != null) {
                    if (main) unfit += i
                    next = step(beam, i, null, addAtStart || i > start)
                }
                beam = prune(next, width)
                if (beam.isEmpty()) return null
                i++
            }
            return beam.firstOrNull()
        }

        private fun step(beam: List<Hyp>, i: Int, forced: String?, mayAdd: Boolean): List<Hyp> {
            val next = ArrayList<Hyp>()
            var bestFit = Double.NEGATIVE_INFINITY
            // A box with little on it costs less to pass over than a full move.
            val skipHere = skipCost * (cells[i].text.length / 3.0).coerceIn(0.34, 1.0)
            for (h in beam) {
                if (forced == NO_MOVE) {
                    next += skip(h, i, h.score, h.repairs); continue
                }
                val cands = candidates(h)
                if (cands.isEmpty()) {
                    // The game is over (mate or stalemate): what follows is a closing mark or a note.
                    if (forced == null) next += skip(h, i, h.score - skipHere, h.repairs)
                    continue
                }
                for (c in cands) {
                    if (forced != null && !matches(c, forced)) continue
                    val f = if (forced != null) 0.0 else fit(i, c)
                    bestFit = max(bestFit, f)
                    next += child(h, c, i, h.score + f + prior(h, c), i + 1, h.repairs)
                }
                if (forced == null && h.repairs < maxRepairs) {
                    // The box holds no move (crossed out, a note).
                    next += skip(h, i, h.score - skipHere, h.repairs + 1)
                }
            }
            // Nothing fits this box well: perhaps a move before it was not written down. Try adding
            // one move, then reading the box as the move after it (from the best few games only).
            if (forced == null && bestFit < -3.0 && mayAdd && i !in edits.noAdd) for (h in beam.take(4)) {
                if (h.repairs >= maxRepairs) continue
                for (a in candidates(h)) {
                    val added = child(h, a, null, h.score - addCost + prior(h, a), i, h.repairs + 1)
                    for (c in candidates(added)) {
                        val f = fit(i, c)
                        if (f > -2.0) next += child(added, c, i, added.score + f + prior(added, c), i + 1, added.repairs)
                    }
                }
            }
            return next
        }
    }

    /**
     * Decodes [cells] (in the order of play: 1. White, 1. Black, 2. White ...) from [initialFen],
     * keeping to [edits]. With [prefix], those moves are kept as they are (with [prefixSkipped],
     * the boxes before [from] that hold no move), and only the boxes from [from] on are decoded:
     * after a correction, the moves before it stay and the ones after it are read again.
     */
    fun decode(
        cells: List<CellReading>, initialFen: String = START_FEN, edits: SheetEdits = SheetEdits(),
        prefix: List<DecodedMove> = emptyList(), prefixSkipped: List<Int> = emptyList(), from: Int = 0,
    ): DecodedGame {
        val used = cells.subList(0, minOf(cells.size, max(cells.indexOfLast { !it.empty } + 1, from)))
        val run = Run(used, edits)
        val board = Board().apply { loadFromFen(initialFen) }
        for (m in prefix) board.doMove(Move(m.uci, board.sideToMove))
        val last = prefix.lastOrNull()
        val rootFen = board.fen
        val root = Hyp(rootFen, positionKey(rootFen), from, 0.0, null, null, null, null, null, 0,
            last?.uci?.substring(2, 4), last?.san?.contains('x') == true, false)
        val already = prefix.count { it.cell == null && it.byHand && it.at == from }
        val best = run.search(root, from, used.size, skipAdded = already, addAtStart = prefix.isNotEmpty(), main = true)
            ?: return DecodedGame(initialFen, prefix, prefixSkipped, 0.0, used.size, run.unfit.toList(), run.unfitAdded.toList())
        val chain = generateSequence(best) { it.parent }.toList().asReversed()
        val moves = ArrayList(prefix); val skipped = ArrayList(prefixSkipped)
        for (k in 1 until chain.size) {
            val h = chain[k]; val before = chain[k - 1]
            if (h.uci == null) { h.skipped?.let { skipped += it }; continue }
            val cell = h.fromCell
            val options = candidates(before)
            val pinned = cell != null && edits.boxes[cell]?.let { p -> p == h.uci || p == h.san } == true
            val local = options.map { c -> c to (if (cell == null) 0.0 else run.fit(cell, c)) + prior(before, c) }
                .sortedByDescending { it.second }
            // Score each strong option by the best game that follows it for a few boxes, so a move the
            // rest of the game contradicts loses its weight.
            val localTop = local.first().second
            val localShare = exp(local.first { it.first.uci == h.uci }.second - localTop) / local.sumOf { exp(it.second - localTop) }
            val scored = if (cell == null || pinned || localShare > 0.9) local else {
                val end = minOf(used.size, cell + 1 + lookahead)
                val chosenTail = chain.lastOrNull { it.cell <= end && it.cell >= cell + 1 }
                val chosenScore = (chosenTail?.score ?: h.score) - before.score
                val top = local.first().second
                local.mapIndexed { n, (c, s) ->
                    if (c.uci == h.uci) c to chosenScore
                    else if (n >= 3 || s < top - 5.0) c to s - 50.0
                    else {
                        val after = run.child(before, c, cell, before.score + s, cell + 1, before.repairs)
                        val tail = run.search(after, cell + 1, chosenTail?.cell ?: (cell + 1), width = 6, addAtStart = true)
                        // The chosen move won over the whole game; an option that only does better over
                        // the next few boxes is a close call, not a better move.
                        c to minOf((tail?.score ?: Double.NEGATIVE_INFINITY) - before.score, chosenScore)
                    }
                }.sortedByDescending { it.second }
            }
            val top = scored.first().second
            val weights = scored.map { (c, s) -> c to exp(s - top) }
            val total = weights.sumOf { it.second }
            val ranked = weights.map { (c, w) -> MoveOption(c.san, c.uci, w / total) }
            val chosen = ranked.first { it.uci == h.uci }
            val kind = when {
                cell == null -> if (h.hand) DecodedKind.CHOSEN else DecodedKind.ADDED
                pinned -> DecodedKind.CHOSEN
                run.fit(cell, options.first { it.uci == h.uci }) < guessBelow -> DecodedKind.GUESSED
                else -> DecodedKind.READ
            }
            moves += DecodedMove(moves.size, cell, h.san!!, h.uci, kind,
                if (kind == DecodedKind.CHOSEN) 1.0 else chosen.probability, ranked.take(6), cell ?: h.cell)
        }
        return DecodedGame(initialFen, moves, skipped, best.score, used.size, run.unfit.toList(), run.unfitAdded.toList())
    }

    /** The legal moves on [fen] that best fit [reading], most likely first (for a box read as no move). */
    fun optionsFor(reading: CellReading, fen: String, count: Int = 5): List<MoveOption> {
        val scored = candidates(fen).map { c ->
            c to synchronized(forms) { forms.getOrPut(c.id) { writtenForms(c.san, c.uci.substring(0, 2), c.to) } }.maxOf { (form, cost) -> reading.fit(form) - cost }
        }.sortedByDescending { it.second }
        if (scored.isEmpty()) return emptyList()
        val top = scored.first().second
        val total = scored.sumOf { exp(it.second - top) }
        return scored.take(count).map { (c, s) -> MoveOption(c.san, c.uci, exp(s - top) / total) }
    }

    private companion object {
        /** One board per thread for working out positions; loading a FEN is cheaper than a new board. */
        val SCRATCH: ThreadLocal<Board> = ThreadLocal.withInitial { Board() }
    }

    /** The best game for each position, best first; equal scores keep the order they came in. */
    private fun prune(hyps: List<Hyp>, width: Int): List<Hyp> {
        val byPosition = LinkedHashMap<String, Hyp>()
        for (h in hyps) {
            val old = byPosition[h.key]
            if (old == null || old.score < h.score) byPosition[h.key] = h
        }
        return byPosition.values.sortedByDescending { it.score }.take(width)
    }
}

/** The result a decoded game ends with: mate is read from the board, anything else is left open. */
fun DecodedGame.result(): String {
    val position = runCatching { ChessPosition(initialFen, uci) }.getOrNull() ?: return "*"
    return position.automaticResult() ?: "*"
}

/** Moves worth a look. */
fun DecodedGame.doubtfulCount(): Int = moves.count { it.doubtful }
