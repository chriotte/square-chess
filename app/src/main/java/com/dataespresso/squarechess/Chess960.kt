package com.dataespresso.squarechess

/**
 * Chess960 (Fischer random chess): the pieces of the back rank are shuffled, the same for both
 * sides, with the bishops on opposite colours and the king between the rooks. The 960 starting
 * positions are numbered 0–959 in the usual (Scharnagl) way; number 518 is the standard position.
 *
 * A Chess960 game is a game whose starting position names its castling rooks by file (Shredder-FEN,
 * "HAha"), so the game needs nothing else to be told apart: chesslib, the engine and the website
 * read it from the position. Castling is the king onto its own rook (h1 or a1 in the move list, as
 * in UCI Chess960); the king and rook end where they would in ordinary chess.
 */
const val CHESS960_POSITIONS=960
const val CHESS960_STANDARD=518

/** The white back rank of position [number] (0–959), as piece letters from a to h. */
fun chess960BackRank(number: Int): String {
    require(number in 0 until CHESS960_POSITIONS) { "Chess960 position $number" }
    val rank=CharArray(8) { ' ' }
    var n=number
    rank[2*(n%4)+1]='B'; n/=4          // light-squared bishop: b, d, f or h
    rank[2*(n%4)]='B'; n/=4            // dark-squared bishop: a, c, e or g
    fun place(piece: Char, index: Int) { rank[rank.indices.filter { rank[it]==' ' }[index]]=piece }
    place('Q',n%6); n/=6
    val (first,second)=KNIGHTS[n]
    // Both knights' places are counted among the same five free squares.
    val free=rank.indices.filter { rank[it]==' ' }
    rank[free[first]]='N'; rank[free[second]]='N'
    // The three left: rook, king, rook.
    "RKR".forEach { place(it,0) }
    return String(rank)
}

private val KNIGHTS=listOf(0 to 1,0 to 2,0 to 3,0 to 4,1 to 2,1 to 3,1 to 4,2 to 3,2 to 4,3 to 4)

/** The starting position (FEN) of Chess960 position [number], with its castling rooks named by file. */
fun chess960Fen(number: Int): String {
    val rank=chess960BackRank(number)
    val rooks=rank.indices.filter { rank[it]=='R' }.map { 'A'+it }.sortedDescending().joinToString("")
    return "${rank.lowercase()}/pppppppp/8/8/8/8/PPPPPPPP/$rank w $rooks${rooks.lowercase()} - 0 1"
}

/** A random Chess960 position number. */
fun randomChess960(random: kotlin.random.Random=kotlin.random.Random.Default): Int = random.nextInt(CHESS960_POSITIONS)

/** Whether a game from [fen] is played by the Chess960 rules: its castling rights name rooks by file. */
fun isChess960Fen(fen: String): Boolean = fen.split(" ").getOrNull(2)?.any { it in 'A'..'H' || it in 'a'..'h' } == true

/** The number of the Chess960 starting position [fen], or null when it is not one. */
fun chess960Number(fen: String): Int? {
    if(!isChess960Fen(fen)) return null
    val placement=fen.substringBefore(' ')
    return (0 until CHESS960_POSITIONS).firstOrNull { chess960Fen(it).substringBefore(' ')==placement }
}
