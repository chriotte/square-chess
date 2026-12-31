package com.dataespresso.squarechess

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The cases in parity.json (test resources) are answered the same by the website, which runs the
 * same file in its own logic tests. A failure here means the app and the website disagree.
 */
class ParityTest {
    private val cases = JSONObject(javaClass.classLoader!!.getResource("parity.json")!!.readText())
    private fun list(name: String): List<JSONObject> = cases.getJSONArray(name).let { a -> (0 until a.length()).map(a::getJSONObject) }
    private fun names(name: String): List<String> = cases.getJSONArray(name).let { a -> (0 until a.length()).map(a::getString) }
    private fun eval(j: JSONObject) = Eval(j.getInt("score"), if(j.isNull("mate")) null else j.getInt("mate"), j.optString("best").takeIf { !j.isNull("best") && it.isNotEmpty() })

    @Test fun winChance() = list("winChance").forEach {
        assertEquals("cp ${it.getInt("cp")}", it.getDouble("chance"), winChance(it.getInt("cp")), 1e-9)
    }
    @Test fun moveQuality() = list("moveQuality").forEach {
        assertEquals(it.toString(), it.getString("quality"),
            moveQuality(eval(it.getJSONObject("before")), eval(it.getJSONObject("after")), it.getString("move"), it.getBoolean("whiteMoved")).name)
    }
    @Test fun lead() = list("lead").forEach {
        assertEquals(it.toString(), it.getString("lead"), "lead_" + lead(eval(it.getJSONObject("eval"))).name.lowercase())
    }
    @Test fun scoreText() = list("scoreText").forEach {
        val e = Eval(it.getInt("score"), if(it.has("mate")) it.getInt("mate") else null)
        assertEquals(it.toString(), it.getString("text"), scoreText(e))
    }
    @Test fun savedEvaluations() = list("evaluations").forEach {
        val decoded = decodeEvaluations(it.getString("text"))
        val want = it.getJSONObject("decoded")
        assertEquals(want.keys().asSequence().map { it.toInt() }.toSet(), decoded.keys)
        want.keys().forEach { ply: String -> assertEquals(eval(want.getJSONObject(ply)), decoded[ply.toInt()]) }
        assertEquals(it.getString("encoded"), encodeEvaluations(decoded))
    }
    @Test fun elo() = list("elo").forEach {
        assertEquals(it.toString(), it.getInt("change"), eloChange(it.getInt("rating"), it.getInt("opponent"), it.getDouble("score"), it.getInt("count")))
    }
    @Test fun puzzleChange() = list("puzzleChange").forEach {
        assertEquals(it.toString(), it.getInt("change"),
            puzzleChange(it.getInt("rating"), AttemptResult.valueOf(it.getString("result")), it.getInt("puzzleRating"), it.getInt("count")))
    }
    @Test fun rateGame() = list("rateGame").forEach {
        fun rating(j: JSONObject) = GameRating(j.getInt("rating"), j.getInt("games"), j.getInt("wins"), j.getInt("draws"), j.getInt("losses"))
        assertEquals(it.toString(), Triple(rating(it.getJSONObject("after")), it.getInt("change"), it.getInt("opponent")),
            rateGame(rating(it.getJSONObject("before")), it.getInt("level"), it.getDouble("score")))
    }
    @Test fun ratingTexts() {
        list("ratingText").forEach { assertEquals(it.getString("text"), ratingText(it.getInt("value"), it.getInt("count"))) }
        list("changeText").forEach { assertEquals(it.getString("text"), changeText(it.getInt("change"))) }
    }
    @Test fun buddiesSlotsStickersAndItems() {
        assertEquals(names("buddies"), Buddy.entries.map { it.name })
        assertEquals(names("slots"), Slot.entries.map { it.name })
        assertEquals(names("stickers"), Sticker.entries.map { it.name })
        val items = cases.getJSONObject("items")
        assertEquals(items.keys().asSequence().toSet(), Item.entries.map { it.name }.toSet())
        Item.entries.forEach {
            val want = items.getJSONObject(it.name)
            assertEquals(it.name, want.getString("slot") to want.getString("sticker"), it.slot.name to it.sticker?.name)
        }
    }
    @Test fun outfits() = list("outfits").forEach {
        assertEquals(it.toString(), it.getString("encoded"), Outfit.decode(it.getString("text")).encode())
    }
    @Test fun puzzleCodes() = list("puzzleCodes").forEach {
        assertEquals(it.toString(), it.getString("code"), puzzleCodeOf(it.getString("text")))
    }
    @Test fun chess960() {
        list("chess960").forEach {
            assertEquals(it.toString(), it.getString("fen"), chess960Fen(it.getInt("number")))
            assertEquals(it.toString(), it.getInt("number"), chess960Number(it.getString("fen")))
        }
        list("chess960Games").forEach {
            val moves = it.getJSONArray("moves").let { a -> (0 until a.length()).map(a::getString) }
            val p = ChessPosition(it.getString("fen"), moves)
            if (it.has("kingMoves")) assertEquals(it.toString(), it.getJSONArray("kingMoves").let { a -> (0 until a.length()).map(a::getString) },
                p.legal.map { m -> m.toString() }.filter { m -> m.startsWith("b1") }.sorted())
            if (it.has("san")) assertEquals(it.toString(), it.getJSONArray("san").let { a -> (0 until a.length()).map(a::getString) }, p.san)
            if (it.has("placement")) assertEquals(it.toString(), it.getString("placement"), p.board.fen.substringBefore(' '))
        }
    }
}
