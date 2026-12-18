package nl.nbroers.reageren

import nl.nbroers.reageren.logic.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PayTest {
    private val file = JSONObject(resource("pay.json"))
    private val pays = file.getJSONArray("pays").objects()
    private fun shifts(c: JSONObject) = List(c.getJSONArray("shifts").length()) { c.getJSONArray("shifts").getJSONArray(it) }.map { ah(it.getString(0), it.getString(1)) }
    private fun run(c: JSONObject) = Wage(c.getJSONObject("wage")).period(shifts(c), Period(d(c.getString("from")), d(c.getString("to")), d(c.getString("to")).plusDays(7), true))
    private val december = run(pays[0])
    private fun payday(s: String) = listOf(ev("Salaris", s, s, allDay = true))

    @Test fun sameAsWebsite() = pays.forEach { c ->
        val r = run(c); val name = c.getString("name")
        assertEquals(name, c.getDouble("gross"), r.gross, 0.005)
        assertEquals(name, c.getDouble("net"), r.net!!, 0.005)
        val rows = c.getJSONArray("rows").objects()
        assertEquals(name, rows.size, r.shifts.size)
        rows.zip(r.shifts).forEach { (w, a) -> assertEquals(name, w.getDouble("gross"), a.gross, 0.005); assertEquals(name, w.getDouble("paid"), a.paidMinutes, 0.01) }
    }
    @Test fun samePeriodsAsWebsite() = file.getJSONArray("periods").objects().forEach { c ->
        val p = ahPeriod(c.getJSONArray("paydays").strings().flatMap { payday(it) }, at(c.getString("now") + "T15:10"))!!
        assertEquals(c.toString(), listOf(c.getString("start"), c.getString("end"), c.getString("payday"), c.getBoolean("exact")),
            listOf(p.start.toString(), p.end.toString(), p.payday.toString(), p.exact))
    }
    @Test fun mockupDecember() { assertEquals(1505.96, december.gross, 0.005); assertEquals(1430.67, december.net!!, 0.005) }
    @Test fun linesAddUp() = pays.forEach { c -> val r = run(c); assertEquals(c.getString("name"), r.gross, r.lines.sumOf { it.amount }, 0.005) }
    @Test fun lineNames() = assertEquals(listOf("Your shifts", "ADV hours paid out", "Holiday hours paid out", "Holiday allowance", "Profit share (WUK)"), december.lines.map { it.name })
    @Test fun noPayday() = assertNull(ahPeriod(emptyList(), at("2026-12-18")))
    @Test fun oldDutchWageFile() {
        val w = Wage(JSONObject("""{"brutoUurloon":15,"toeslagen":[{"naam":"Zondag","dagen":["zo"],"van":"00:00","tot":"24:00","procent":50}],"nettoVerhouding":0.95}"""))
        assertEquals(90.0, w.shift(ah("2026-12-20T08:00", "2026-12-20T12:00")).gross, 0.005)
    }
    @Test fun notFilledInYet() = assertEquals(0.0, Wage(JSONObject()).hourly, 0.0)
    @Test fun summary() {
        val events = shifts(pays[0]) + payday("2027-01-11") + ev("Salary talk with AHold", "2026-12-18T10:00", "2026-12-18T11:00").copy(titel = "Film")
        val s = paySummary(events, Wage(pays[0].getJSONObject("wage")), at("2026-12-18T15:10"))!!
        assertEquals(58 * 60 + 30, s.periodDone + s.periodPlanned)
        assertEquals(4 * 60 + 30, s.weekDone)
        assertEquals(9 * 60 + 30, s.weekPlanned)
        assertEquals(listOf(0, 0, 270, 0, 270, 0, 300), s.days.map { it.first })
        assertEquals(listOf(true, false, false), listOf(s.days[2].second, s.days[4].second, s.days[6].second))
        assertEquals("€ 1,506", euro(s.pay.gross, false))
        assertEquals("€ 247.50", euro(s.weekGross, true))
    }
    @Test fun halfwayAShift() {
        val s = paySummary(listOf(ah("2026-12-18T17:00", "2026-12-18T21:30")) + payday("2027-01-11"), Wage(pays[0].getJSONObject("wage")), at("2026-12-18T18:00"))!!
        assertEquals(60 to 210, s.weekDone to s.weekPlanned)
    }
}
