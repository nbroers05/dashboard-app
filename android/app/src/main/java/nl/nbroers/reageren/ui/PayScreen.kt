package nl.nbroers.reageren.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import nl.nbroers.reageren.AppData
import nl.nbroers.reageren.Tijd
import nl.nbroers.reageren.logic.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Your AH pay: the gross amount of this pay period first, then the hours and how it adds up. */
@Composable
fun PayScreen(data: AppData, onBack: () -> Unit) {
    val pay = data.pay
    val sentence = if (pay == null) "Your shifts and what they pay." else "On your account ${if (pay.pay.period.exact) "on" else "around"} ${dayMonth(pay.pay.period.payday)}."
    Page("AH pay", sentence, if (LocalPaint.current.evening) Art.WATER else Art.MARKET, corner = { PaintButton("Back", onClick = onBack) }) {
        val wage = data.shared?.wage
        if (pay == null || wage == null) {
            when {
                !data.calendar -> Notice("No calendar", "Your shifts come from your calendar. Allow it in Settings.")
                data.shared == null -> Notice("Not linked", "Your wage comes from your dashboard. Link this phone in Settings.")
                wage == null -> Notice("No wage yet", "Open the dashboard on your PC once, then your wage is here too.")
                else -> Notice("No pay day in your calendar", "Put an appointment with \"salary\" in its name on the day you get paid. Then the pay period is clear.")
            }
            Hours(data)
            return@Page
        }
        Summary(pay, data.today.dayOfWeek.value - 1)
        Tile(padding = PaddingValues(18.dp, 16.dp, 18.dp, 8.dp)) {
            TileTitle("How it adds up", Modifier.padding(bottom = 10.dp))
            pay.pay.lines.forEach { ValueRow(it.name, it.sub, euro(it.amount, true)) }
            ValueRow("Gross", "This week ${euro(pay.weekGross, true)}", euro(pay.pay.gross, true), bold = true)
            pay.pay.net?.let { net -> ValueRow("Net, estimated", "${percentText((wage.netRatio!! * 1000).roundToInt() / 10.0)} of gross, from your payslips", euro(net, true), bold = true) }
        }
        val (done, todo) = pay.pay.shifts.partition { it.shift.eind <= data.now }
        ShiftList("Still to come", todo, wage)
        ShiftList("Worked", done.reversed(), wage)
        Note("Worked out from your calendar, so it's not a payslip." + if (wage.rules.isEmpty()) "" else " ${wage.rulesText}" + if (wage.addUp) ", added up." else ", and never both at once.")
    }
}

@Composable
private fun Summary(pay: PaySummary, today: Int) = Tile(ah = true, padding = PaddingValues(18.dp, 16.dp, 18.dp, 14.dp)) {
    val period = pay.pay.period
    TileTitle("This period, ${shortDay(period.start)} to ${shortDay(period.end.minusDays(1))}", Modifier.padding(bottom = 10.dp))
    // The price tag
    Box(Modifier.fillMaxWidth().rotate(-1.5f).drawBehind { boxShadow(6.dp, 4.dp, 8.dp, Color(0x55000000)); plate(6.dp, SolidColor(Color(0xFFFBFDFF)), null, null) }.padding(12.dp, 12.dp, 16.dp, 12.dp)) {
        Box(Modifier.align(Alignment.CenterStart).size(10.dp).background(Color(0xFF00A0DC), CircleShape))
        Column(Modifier.padding(start = 22.dp)) {
            BigNumber(euro(pay.pay.gross, false), size = 70f, color = Color(0xFF00648F))
            Txt("gross" + (pay.pay.net?.let { ", about ${euro(it, false)} net" } ?: ""), Modifier.padding(top = 6.dp), color = Color(0xFF1D2B33))
        }
    }
    Row(Modifier.padding(top = 18.dp), Arrangement.spacedBy(12.dp)) {
        HourBlock("This week", pay.weekDone, pay.weekPlanned)
        HourBlock("This period", pay.periodDone, pay.periodPlanned)
    }
    WeekBars(pay.days, today)
    Txt("White: worked. Dark: still to come.", Modifier.padding(top = 8.dp), 14f)
}

/** Without an amount: only the hours. */
@Composable
private fun Hours(data: AppData) {
    val shifts = data.events.filter { it.isAH }
    if (shifts.isEmpty()) return
    val monday = data.today.monday()
    val week = workMinutes(shifts, monday.ms(), monday.plusDays(7).ms(), data.now)
    val first = data.today.withDayOfMonth(1)
    val month = workMinutes(shifts, first.ms(), first.plusMonths(1).ms(), data.now)
    Tile(ah = true) { Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { HourBlock("This week", week.first, week.second); HourBlock("This month", month.first, month.second) } }
}

fun shortDay(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("d MMM", Locale.UK))

@Composable
private fun RowScope.HourBlock(name: String, done: Int, planned: Int) = Column(Modifier.weight(1f)) {
    Txt(name, size = 15f)
    BigNumber(hoursText(done), size = 38f, modifier = Modifier.padding(vertical = 3.dp))
    Txt("+ ${hoursText(planned)} planned", size = 15f)
}

@Composable
private fun WeekBars(days: List<Pair<Int, Boolean>>, today: Int) {
    val names = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    val large = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.2f
    val most = maxOf(days.maxOf { it.first }, 420)
    val spoken = days.mapIndexedNotNull { i, d -> if (d.first == 0) null else "${names[i]} ${hoursText(d.first)} ${if (d.second) "worked" else "planned"}" }.joinToString(", ").ifEmpty { "No shifts this week" }
    Column(Modifier.clearAndSetSemantics { contentDescription = spoken }) {
        Row(Modifier.padding(top = 12.dp).heightIn(min = 112.dp), Arrangement.spacedBy(6.dp), Alignment.Bottom) {
            days.forEach { (min, done) ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (min > 0) Txt("%d:%02d".format(min / 60, min % 60), Modifier.wrapContentWidth(unbounded = true), 14f, true, maxLines = 1)
                    val brush = if (min == 0) SolidColor(Color(0x40001B26)) else if (done) Brush.verticalGradient(listOf(Color.White, Color(0xFFD8EAF2))) else SolidColor(Color(0xFF00506F))
                    Box(Modifier.fillMaxWidth().height(if (min == 0) 3.dp else (91f * min / most).dp).background(brush, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)))
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(Color(0x99001B26)))
        Row(Modifier.padding(top = 5.dp), Arrangement.spacedBy(6.dp)) { names.forEachIndexed { i, n -> Txt(if (large) n.take(2) else n, Modifier.weight(1f), 14f, i == today, align = TextAlign.Center, maxLines = 1) } }
    }
}

@Composable
private fun ShiftList(title: String, shifts: List<ShiftPay>, wage: Wage) {
    if (shifts.isEmpty()) return
    Tile(padding = PaddingValues(18.dp, 16.dp, 18.dp, 8.dp)) {
        Row(Modifier.padding(bottom = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            TileTitle(title, Modifier.weight(1f))
            Note("${hoursText(shifts.sumOf { it.paidMinutes }.roundToInt())}, ${euro(shifts.sumOf { it.gross }, true)}", size = 15f)
        }
        shifts.forEach { s ->
            val extra = s.extras.entries.joinToString(", ") { (name, min) ->
                val pct = wage.rules.firstOrNull { it.name == name }?.percent
                name + (pct?.let { ", +${percentText(it)}" } ?: "") + if (min < s.paidMinutes - 1) " for ${hoursText(min.roundToInt())}" else ""
            }
            ValueRow(longDay(s.shift.start.day()), "${Tijd.uur(s.shift.start)} to ${Tijd.uur(s.shift.eind)}, ${hoursText(s.paidMinutes.roundToInt())}", euro(s.gross, true), bold = true, extra = extra)
        }
    }
}
