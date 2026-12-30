package com.dataespresso.squarechess

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Cases the scoresheet decoder must answer the same in the app and on the website
 * (scoresheet_parity.json, next to parity.json; the website's qa/logic.test.mjs runs them too).
 * Each case is a sheet typed box by box, decoded, then corrected step by step.
 *
 * To write the expected answers again after a deliberate change to the decoder:
 * SCORESHEET_PARITY_WRITE=src/test/resources/scoresheet_parity.json ./gradlew testDebugUnitTest --tests '*ScoresheetParityTest*'
 */
class ScoresheetParityTest {
    private val file = JSONObject(javaClass.classLoader!!.getResource("scoresheet_parity.json")!!.readText())

    private fun boxes(sheet: JSONObject): List<String> {
        val base = file.getJSONArray("sheet").let { a -> List(a.length()) { a.getString(it) } }
        var list: MutableList<String> = when (sheet.optString("base")) {
            "sheet" -> base.toMutableList()
            "misread" -> misread(base).toMutableList()
            "bare" -> base.map { it.replace("X", "").replace("+", "").replace("#", "") }.toMutableList()
            else -> sheet.getJSONArray("boxes").let { a -> MutableList(a.length()) { a.getString(it) } }
        }
        if (sheet.has("take")) list = list.take(sheet.getInt("take")).toMutableList()
        if (sheet.has("remove")) list.removeAt(sheet.getInt("remove"))
        if (sheet.has("set")) { val s = sheet.getJSONArray("set"); list[s.getInt(0)] = s.getString(1) }
        if (sheet.has("insert")) { val s = sheet.getJSONArray("insert"); list.add(s.getInt(0), s.getString(1)) }
        return list
    }

    /** One box in three with one letter mistaken (as in ScoresheetDecoderTest); the website does the same. */
    private fun misread(sheet: List<String>): List<String> {
        val swaps = listOf('K' to 'R', 'H' to '4', '1' to 'l', '6' to 'b', 'C' to 'G', 'D' to '0', '2' to 'Z', '5' to 'S').toMap()
        return sheet.mapIndexed { i, t ->
            if (i % 3 != 1) t else {
                val at = t.indexOfFirst { it in swaps }
                if (at < 0) t else t.substring(0, at) + swaps.getValue(t[at]) + t.substring(at + 1)
            }
        }
    }

    private fun answer(s: CheckState) = JSONObject()
        .put("san", JSONArray(s.game.moves.map { it.san }))
        .put("kinds", JSONArray(s.game.moves.map { it.kind.name[0].toString() }))
        .put("cells", JSONArray(s.game.moves.map { it.cell ?: -1 }))
        .put("confidence", JSONArray(s.game.moves.map { (it.confidence * 100).roundToInt() }))
        .put("skipped", JSONArray(s.game.skippedCells))
        .put("unfit", JSONArray(s.unfit))
        .put("updated", JSONArray(s.updated.sorted()))

    private fun run(case: JSONObject): JSONArray {
        val opts = case.optJSONObject("decoder") ?: JSONObject()
        val decoder = ScoresheetDecoder(maxRepairs = opts.optInt("maxRepairs", 4))
        val check = ScoresheetCheck(boxes(case.getJSONObject("sheet")).map { TextReading(it) }, decoder)
        var state = check.start()
        val answers = JSONArray().put(answer(state))
        val steps = case.optJSONArray("steps") ?: JSONArray()
        for (k in 0 until steps.length()) {
            val st = steps.getJSONObject(k)
            state = when (st.getString("op")) {
                "change" -> check.change(state, st.getInt("ply"), st.getString("move"))
                "insert" -> check.insert(state, st.getInt("ply"), st.getString("move"))
                "delete" -> check.delete(state, st.getInt("ply"))
                "readBox" -> check.readBox(state, st.getInt("cell"), st.getString("move"))
                else -> error(st.toString())
            }
            answers.put(answer(state))
        }
        return answers
    }

    private fun typed(case: JSONObject): JSONObject = when (val t = readTypedMove(case.getString("text"), case.getString("fen"))) {
        is TypedMove.Found -> JSONObject().put("found", t.san)
        is TypedMove.Several -> JSONObject().put("several", JSONArray(t.options.map { it.san }))
        TypedMove.NotLegal -> JSONObject().put("notLegal", true)
        TypedMove.Unreadable -> JSONObject().put("unreadable", true)
    }

    private fun ctc(case: JSONObject): JSONArray {
        val frames = case.getJSONArray("frames")
        val lp = Array(frames.length()) { t -> frames.getJSONArray(t).let { r -> FloatArray(r.length()) { r.getDouble(it).toFloat() } } }
        val r = CtcReading(lp)
        val written = case.getJSONArray("written")
        return JSONArray((0 until written.length()).map { r.fit(written.getString(it)) }).put(r.text)
    }

    @Test fun decoderCases() {
        val write = System.getenv("SCORESHEET_PARITY_WRITE")
        val cases = file.getJSONArray("cases")
        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            val got = run(c)
            if (write != null) c.put("expect", got)
            else assertEquals(c.getString("name"), c.getJSONArray("expect").toString(), got.toString())
        }
        val typed = file.getJSONArray("typed")
        for (i in 0 until typed.length()) {
            val c = typed.getJSONObject(i)
            if (write != null) c.put("expect", typed(c)) else assertEquals(c.toString(), c.getJSONObject("expect").toString(), typed(c).toString())
        }
        val forms = file.getJSONArray("forms")
        for (i in 0 until forms.length()) {
            val c = forms.getJSONObject(i)
            val got = JSONArray(writtenForms(c.getString("san"), c.getString("from"), c.getString("to")).map { JSONArray().put(it.first).put(it.second) })
            if (write != null) c.put("expect", got) else assertEquals(c.toString(), c.getJSONArray("expect").toString(), got.toString())
        }
        val ctc = file.getJSONArray("ctc")
        for (i in 0 until ctc.length()) {
            val c = ctc.getJSONObject(i)
            val got = ctc(c)
            if (write != null) c.put("expect", got) else {
                val e = c.getJSONArray("expect")
                for (k in 0 until got.length() - 1) assertTrue("$k ${e.getDouble(k)} ${got.getDouble(k)}", abs(e.getDouble(k) - got.getDouble(k)) < 1e-9)
                assertEquals(e.getString(e.length() - 1), got.getString(got.length() - 1))
            }
        }
        if (write != null) File(write).writeText(file.toString(1) + "\n")
    }
}
