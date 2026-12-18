# New phone app (1.0.0) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the five-tab phone app by the approved design: Today, Planner, Data and AH pay, plus a widget, in the Painted style.

**Architecture:** Same app (id `nl.nbroers.reageren`, same key, same storage), so it installs over 0.9.0 and stays linked. The screens are rewritten; login, archive, calendar reading, weather and the updater stay. Everything that calculates (pay, dates in words, tasks, day layout, measurements) is plain Kotlin without Android, tested apart from the screens.

**Tech Stack:** Kotlin, Jetpack Compose (BOM 2024.10.01), Glance 1.1.1 (widget), JUnit 4, Robolectric and Roborazzi (tests and screenshots), GitHub Actions.

**Spec:** `docs/design/` (source of the approved mockup: `app.js` is the logic, `make.py` Today, `planner.html`, `pay.html`, `sheet.html`; pictures in `shots/`). Online: https://claude.ai/artifact/RLcDcsiLmW3dKe4npCpNQy. Colours: `../design-language/system/project/tokens.json`; rules: `../design-language/DESIGN.md`.

## Global Constraints

- All screen text in English, sentence case, copied from the mockup. Name "Dashboard". Icon: the crow on the clouds.
- This repo is public: no wage, age, address, IBAN, employee number or archive data in code, tests or screenshots. Tests use the made-up wage €15.00.
- `applicationId`, signing key, `minSdk 29`, the preferences file `reageren` and the `Vault` alias never change.
- Work on branch `new-app`. Nothing goes to `main` before Task 15: a push to `main` releases a version and the phone updates itself to it.
- No Android SDK on the PC: tests run in GitHub Actions (`gh run watch`, `gh run view --log-failed`).
- `git add <file>` by name, never `git add -A`.
- Today shows only how many check-ins were done, never the values. Mood, energy, focus and stress stay closed everywhere in the app until there are 120 check-ins (`dashboard-data/HYPOTHESES.md`).
- The pay rules equal `dashboard/widgets/ah.js`, the words equal `dashboard/widgets/plan-core.js`. Change one, change the other.
- Touch targets at least 44 dp. Text scales with the phone's font size up to 1.3 without being cut off.
- Evening theme (red) between sunset and sunrise, day theme (blue) otherwise. Painting on Today: field before 12:00, clouds after, water in the evening. Planner shade, Data sea, AH pay market.

## Decisions that differ from the mockup

| Mockup | App | Why |
|---|---|---|
| Sleep opens the Data page | Steps opens it until there is sleep data | The archive has no sleep, heart rate or phone time yet |
| Mood is one of the eight tiles | Tile says "Opens at 120 check-ins" with the count | The rule written down before the check-ins started |
| "7 days" ends yesterday | A group filled by hand ends at its own last day, with "Up to 27 October" under the number | Places, YouTube, messages and money are imported now and then |
| Every own appointment can be moved or deleted | Not when it repeats or has guests: then "Change this one in your calendar" | Moving one would change the whole series or mail people |
| Notification drawn as the app's own | The ntfy notification stays; tapping it opens the check-in in the app | The random times stay the same, so the check-in data stays comparable |

Gone from the app: Reply, Media with the mini player, habits, Memory Lane and the notification access.

## Review Focus

1. No connection while adding or ticking a task: it shows at once, survives closing the app, and is sent later without overwriting newer website changes (Task 4).
2. The 5-week AH period from 30 November to 3 January, and shifts across midnight or the clock change (Task 2).
3. A day in the archive that is missing is not a zero: averages skip it, the chart leaves a gap (Task 10).
4. No calendar permission, not linked, or an expired archive token: each screen says what to do and the rest keeps working (Tasks 7, 8, 9, 11).
5. Overlapping, all-day and past-midnight appointments stay readable in the day view (Task 8).

## Files

All in `android/app/src/main/java/nl/nbroers/reageren/` unless noted. New code has English names.

| File | Responsibility |
|---|---|
| `logic/Pay.kt` | Wage rules, AH period, pay calculation (replaces `Loon.kt`) |
| `logic/Words.kt` | Dates in words, repeats |
| `logic/Tasks.kt` | The task list and its changes |
| `logic/Day.kt` | Day layout, marks, summary sentences, deadlines |
| `logic/Measures.kt` | The 63 measurements, periods, totals, notes |
| `Store.kt` | Copies on the phone, waiting changes, sending |
| `Bronnen.kt` (change) | Calendar also moves and deletes; weather unchanged |
| `ui/Painted.kt` | Colours, type and the shared parts |
| `ui/TodayScreen.kt`, `PlannerScreen.kt`, `PayScreen.kt`, `DataScreen.kt`, `CheckinSheet.kt`, `SettingsScreen.kt` | One screen each |
| `App.kt`, `MainActivity.kt` (rewrite) | Navigation, theme, links into the app |
| `Widget.kt` | The home screen widget |
| removed in Task 14 | `Loon.kt`, `Schermen.kt`, `Planner.kt`, `PlannerData.kt`, `Data.kt`, `Media.kt`, `Openbaar.kt`, `Outbox.kt`, `ReplyListener.kt`, `ui/Huisstijl.kt` |

Tests: `android/app/src/test/java/nl/nbroers/reageren/`.

---

### Task 1: Branch, tests and screenshots in GitHub

**Files:** Create `.github/workflows/test.yml`, `android/app/src/test/java/nl/nbroers/reageren/ShotTest.kt`; modify `android/app/build.gradle.kts`, `android/build.gradle.kts`.

**Interfaces:** Produces `fun shot(name: String, content: @Composable () -> Unit)`, which writes `android/app/build/shots/<name>.png` at 412 × 892 dp.

- [ ] **Step 1:** Create branch `new-app`. Commit `docs/`.
- [ ] **Step 2:** Add test dependencies: `junit:junit:4.13.2`, `org.robolectric:robolectric:4.13`, `io.github.takahirom.roborazzi:roborazzi-compose:1.32.2`, `androidx.compose.ui:ui-test-junit4`. Set `testOptions.unitTests.isIncludeAndroidResources = true`.
- [ ] **Step 3:** `test.yml`: on push to `new-app`, run `gradle --no-daemon testDebugUnitTest assembleDebug` and upload `app/build/shots` as artifact `shots`, also when a test fails. It has no signing secrets and makes no release.
- [ ] **Step 4:** Write `ShotTest.hello`, which shoots a plain text, push, and fetch it with `gh run download -n shots`.
Expected: green run and `hello.png` on the PC. Check with `gh release list` that no release was made.
- [ ] **Step 5:** Commit "Test and screenshot build for the new app".

### Task 2: AH pay

**Files:** Create `logic/Pay.kt`, `test/PayTest.kt`, `test/resources/pay.json`, `tools/fixtures.js`.

**Interfaces:**
- Consumes: `Afspraak` from `Bronnen.kt`.
- Produces:
```kotlin
data class Period(val start: LocalDate, val end: LocalDate, val payday: LocalDate, val exact: Boolean) // end = first day after
data class ShiftPay(val shift: Afspraak, val paidMinutes: Double, val gross: Double, val extras: Map<String, Double>) // allowance name to minutes
data class PayLine(val name: String, val sub: String, val amount: Double)
data class PayResult(val period: Period, val shifts: List<ShiftPay>, val lines: List<PayLine>, val gross: Double, val net: Double?)
class Wage(raw: JSONObject) {
    val hourly: Double
    fun shift(s: Afspraak, from: Long = Long.MIN_VALUE, to: Long = Long.MAX_VALUE): ShiftPay
    fun period(shifts: List<Afspraak>, p: Period): PayResult
}
fun ahPeriod(events: List<Afspraak>, now: Long): Period?   // null without a pay day in the calendar
data class PaySummary(val pay: PayResult, val weekGross: Double, val weekDone: Int, val weekPlanned: Int, val periodDone: Int, val periodPlanned: Int, val days: List<Pair<Int, Boolean>>) // minutes; days Monday to Sunday, true = worked
fun paySummary(events: List<Afspraak>, wage: Wage, now: Long): PaySummary?
fun euro(amount: Double, cents: Boolean): String   // "€ 1,506" or "€ 1,505.96"
```

- [ ] **Step 1:** `tools/fixtures.js` cuts `toMin` up to `missing`, and `period`, out of `dashboard/widgets/ah.js`, runs them with a made-up wage file (€15.00, Sunday +50%, public holiday +100%, highest counts, ADV 9%, holiday hours 11.1%, 8%, 3.46%, net 0.95) and writes inputs with answers to `pay.json`. Cases: the mockup's December, a shift across midnight into Sunday, a Sunday that is also Christmas, a shift in the night of 28 March 2027, a shift across the period's end, a shift with an unpaid break.
- [ ] **Step 2:** Write the tests:
```kotlin
@Test fun sameAsWebsite() = cases("pay.json").forEach { c -> assertEquals(c.gross, c.run().gross, 0.005) }
@Test fun mockupDecember() { assertEquals(1505.96, december.gross, 0.005); assertEquals(1430.67, december.net!!, 0.005) }
@Test fun linesAddUp() = assertEquals(december.gross, december.lines.sumOf { it.amount }, 0.005)
@Test fun longPeriod() { val p = ahPeriod(paydayOn("2027-01-11"), at("2027-01-02")); assertEquals(d("2026-11-30"), p!!.start); assertEquals(d("2027-01-04"), p.end) }
@Test fun nextIsFourWeeks() = assertEquals(d("2027-02-01"), ahPeriod(paydayOn("2027-01-11"), at("2027-01-05"))!!.end)
@Test fun summary() { val s = paySummary(decemberEvents, wage, at("2026-12-18T15:10"))!!; assertEquals(58 * 60 + 30, s.periodDone + s.periodPlanned); assertEquals("€ 1,506", euro(s.pay.gross, false)) }
@Test fun noPayday() = assertNull(ahPeriod(emptyList(), at("2026-12-18")))
```
- [ ] **Step 3:** Push; expected: compile failure on `Wage`.
- [ ] **Step 4:** Implement by moving the rules of `Loon.kt` (including `normalize`) and adding `LONG = setOf("2026-11-30")` with 35 days, which `Loon.kt` misses. `lines` in order: Your shifts, the paid-out hours by their own names, fixed allowances, Holiday allowance (only when paid per period), Profit share (WUK).
- [ ] **Step 5:** Push; expected: green. Commit.

### Task 3: Dates in words and the task list

**Files:** Create `logic/Words.kt`, `logic/Tasks.kt`, `test/WordsTest.kt`, `test/TasksTest.kt`, `test/resources/words.json`; modify `tools/fixtures.js`.

**Interfaces:** Produces:
```kotlin
data class Parsed(val text: String, val due: LocalDate?, val time: LocalTime?, val minutes: Int?, val rep: JSONObject?, val energy: String?, val exam: Boolean)
fun parseWords(input: String, today: LocalDate): Parsed
fun nextOn(rep: JSONObject, from: LocalDate, inclusive: Boolean, anchor: LocalDate): LocalDate?
sealed interface Change { data class Add(val task: JSONObject) : Change; data class Tick(val id: String, val done: Boolean, val at: Long) : Change
    data class Move(val id: String, val due: LocalDate) : Change; data class Remove(val id: String) : Change }
fun applyChanges(items: JSONArray, changes: List<Change>): JSONArray
fun newTask(p: Parsed, fallbackDay: LocalDate?): JSONObject   // { id, text, done, due?, time?, dur?, rep?, en? }, as in todo.js
```

- [ ] **Step 1:** Let `fixtures.js` load `plan-core.js` with a stub `DASH` and write 60 sentences with the website's answer to `words.json`, for Friday 18 December 2026. At least: "dentist Tuesday 14:00", "laundry every sunday 10:00 30 min low", "in 3 days", "4-12", "dec 24", "next monday", "tonight", "3pm", "exam AQM 4 dec 9:00", "30 eggs", "" and "14:00".
- [ ] **Step 2:** Write `WordsTest.sameAsWebsite` over all 60, and:
```kotlin
@Test fun unknownFieldsStay() // a task with "hist" and "x": 1 keeps both after Tick
@Test fun repeatMovesOn()     // weekly task due 2026-12-18, ticked: done = false, due = 2026-12-25, hist ends with 2026-12-18
@Test fun tickOnRemovedTask() // Tick for an id that is gone: list unchanged
@Test fun addTwice()          // the same Add applied twice: one task
@Test fun typedOnOtherDay()   // "Laundry" with fallbackDay 2026-12-20: due = 2026-12-20; "Laundry monday": 2026-12-21
```
- [ ] **Step 3:** Push; expected: failure. Implement; an exam becomes an ordinary task called "Exam AQM". Push; expected: green. Commit.

### Task 4: Copies on the phone and waiting changes

**Files:** Create `Store.kt`, `test/StoreTest.kt`; modify `Dash.kt`, `Archief.kt`.

**Interfaces:**
- Consumes: `Change`, `applyChanges` (Task 3).
- Produces:
```kotlin
object Store {
    val shared: StateFlow<Gedeeld?>            // last known copy first, then fresh; waiting changes already applied
    val waiting: StateFlow<Int>
    fun change(context: Context, c: Change)    // shows at once, saves on the phone, then sends
    fun canvasDone(context: Context, id: String, done: Boolean)
    suspend fun refresh(context: Context)
    suspend fun aggregate(context: Context, group: String): JSONObject?  // copy on the phone, refreshed at most hourly
}
```
- `Gedeeld` also gets `exams: JSONArray?` (key `exams.list`).

- [ ] **Step 1:** Write tests with a fake server behind an interface `Remote { fun read(): JSONArray; fun write(items: JSONArray) }`:
```kotlin
@Test fun offlineAddSurvivesRestart()  // write fails, new Store on the same files: task still there, waiting == 1
@Test fun sendsOnFreshList()           // website added "B" meanwhile: the written list holds "A" and "B"
@Test fun failedReadWritesNothing()    // read throws: write is never called
@Test fun orderKept()                  // Add then Tick on that task while offline: sent as one ticked task
```
- [ ] **Step 2:** Push; expected: failure. Implement: files in `filesDir`, written to a temporary name and renamed; sending always reads, applies, writes, then clears only the changes it sent. Keep the 3-second refresh while the app is open, and the ping from `Dash.zetTodo`.
- [ ] **Step 3:** Push; expected: green. Commit.

### Task 5: Moving and deleting an appointment

**Files:** Modify `Bronnen.kt`, `AndroidManifest.xml` (`WRITE_CALENDAR`); create `test/AgendaTest.kt`.

**Interfaces:** `Afspraak` gets `eventId: Long` and `editable: Boolean`. Produces `Agenda.move(context, a: Afspraak, to: LocalDate): Boolean` and `Agenda.delete(context, a: Afspraak): Boolean`.

- [ ] **Step 1:** Tests with a fake calendar provider: `editable` is false for AH, Canvas and timetable events, a repeating event, one with guests, and a calendar without write access. `move` keeps the clock time and length, also from 27 to 28 March 2027. `delete` removes only that event.
- [ ] **Step 2:** Push; expected: failure. Implement. The permission is asked at the first Move or Delete, not at the start.
- [ ] **Step 3:** Push; expected: green. Commit.

### Task 6: The Painted parts

**Files:** Create `ui/Painted.kt`, `test/PaintedShots.kt`, `res/drawable-nodpi/` (`clouds`, `field`, `water`, `shade`, `sea`, `market`, `walker` as webp, at most 1080 px wide), `res/drawable/crow.xml`, `res/font/` (Archivo, Arimo and the title letter as ttf).

**Interfaces:** Produces `PaintedTheme(evening: Boolean, content)`, `LocalPaint.current` (one colour per token), `Scene(title, sentence, painting, action)`, `Tile(ah: Boolean, onClick, content)`, `TileTitle`, `BigNumber(text, unit, size)`, `TickRow(name, sub, late, done, onToggle)`, `PaintButton(text, main, onClick)`, `Segments(options, selected, onSelect)`, `PaintField`, `Sheet(title, onClose, content)`, `Dock(selected, onSelect)`, and `fun dayPart(now: Long, rise: Long, set: Long): Part` with `MORNING, AFTERNOON, EVENING`.

- [ ] **Step 1:** Test `dayPart`: one minute before sunrise and at sunset is `EVENING`, 11:59 `MORNING`, 12:00 `AFTERNOON`; without weather data sunrise is 07:00 and sunset 20:00.
- [ ] **Step 2:** Build the parts with the values from `tokens.json` and `docs/design/painted.css`. Convert the fonts with fontTools and put each licence text next to `android/FONTS.md`.
- [ ] **Step 3:** Shoot one sheet with every part, by day and in the evening, also at font size 1.3. Lay it next to `docs/design/shots/home.webp` and fix differences in colour, border, shadow and type. Commit.

### Task 7: Today

**Files:** Create `ui/TodayScreen.kt`, `logic/Day.kt`, `test/DayTest.kt`, `test/TodayShots.kt`; rewrite `App.kt`, `MainActivity.kt`.

**Interfaces:**
- Consumes: Tasks 2, 3, 4, 6.
- Produces:
```kotlin
data class TodoRow(val id: String, val name: String, val sub: String, val late: Boolean, val done: Boolean, val canvas: Boolean, val day: LocalDate?)
fun todoRows(shared: Gedeeld, now: Long): List<TodoRow>      // tasks and Canvas together, late first, then by time
data class NextUp(val title: String, val big: String, val bigSub: String, val note: String, val ah: Boolean)
fun nextUp(events: List<Afspraak>, weather: Weer?, now: Long): NextUp?
enum class Screen { TODAY, PLANNER, DATA, PAY, SETTINGS }
```

- [ ] **Step 1:** Tests: AH at 17:00 gives "16:35" and "leave home" (25 minutes before); during a shift it shows when it ends; after the last appointment it shows tomorrow's first; a Canvas item due Monday reads "4 days late" on Friday; a task ticked today stays in the list until midnight; tasks without a date stand under Tomorrow and later.
- [ ] **Step 2:** Build the screen as in `make.py`: next up, Today, Tomorrow and later (folded by day, open in the evening), Check-in tile, AH pay tile. Below: the field with "Add" and the understood words above it while typing, then the dock with Today, Planner and Data. Back goes to Today, then out of the app.
- [ ] **Step 3:** States: not linked, calendar not allowed, offline ("2 changes waiting for a connection"), nothing left for today, no pay day, new version available.
- [ ] **Step 4:** Shoot day, evening, typing and each state with the mockup's made-up data; compare with `home.webp` and `homeeve.webp`. Commit.

### Task 8: Planner

**Files:** Create `ui/PlannerScreen.kt`, `test/PlannerShots.kt`; extend `logic/Day.kt`, `test/DayTest.kt`.

**Interfaces:**
- Consumes: Tasks 3, 4, 5, 7.
- Produces `data class Placed(val item: PlanItem, val top: Float, val height: Float, val column: Int, val columns: Int)`, `fun layout(items: List<PlanItem>, day: LocalDate, now: Long): DayLayout`, `fun deadlines(shared: Gedeeld, now: Long): List<Deadline>`. `PlanItem(event: Afspraak?, task: JSONObject?)` holds one of the two; `DayLayout(allDay: List<PlanItem>, timed: List<Placed>, firstHour: Int, lastHour: Int)`; `Deadline(name: String, date: String, left: String, late: Boolean)`.

- [ ] **Step 1:** Tests: two overlapping items get columns 0 and 1 of 2; three that overlap only in a chain get two columns; an item from 22:00 to 02:00 ends at 24:00 today and starts at 00:00 tomorrow; an all-day item stands above the hours; a 10-minute item is at least 44 dp high; the hours run from the first to the last item and include now on today. Deadlines join Canvas (not handed in) and `exams.list`, late first.
- [ ] **Step 2:** Build as in `planner.html`: week strip with back and forward, Month, marks (stripe for Appie, dot for the rest), the day with hours and the now line, To do this day, Deadlines. A typed task without a day lands on the chosen day.
- [ ] **Step 3:** The pop-up from `sheet.html`: move to the next four days or delete. Delete waits 6 seconds with "Undo", and also runs when the app closes in between. A fixed or repeating one shows its sentence instead of buttons.
- [ ] **Step 4:** Shoot week, month, pop-up, evening, a full day with overlaps, and no permission; compare with `planner.webp`, `month.webp`, `sheet.webp`. Commit.

### Task 9: AH pay

**Files:** Create `ui/PayScreen.kt`, `test/PayShots.kt`.

**Interfaces:** Consumes `paySummary`, `euro` (Task 2), parts (Task 6). Produces `PayScreen(onBack)`.

- [ ] **Step 1:** Build as in `pay.html`: price tag with gross and net, this week and this period with planned hours, bars per day, How it adds up, Still to come, Worked, the note. The allowance percentages in the note come from the wage settings.
- [ ] **Step 2:** States: no wage yet ("Open the dashboard on your PC once"), no pay day in the calendar (this month's hours, no amount), an estimated pay day ("around").
- [ ] **Step 3:** Shoot the whole page by day and in the evening; compare with `pay-tall.webp`. Commit.

### Task 10: Measurements

**Files:** Create `logic/Measures.kt`, `test/MeasuresTest.kt`.

**Interfaces:** Produces:
```kotlin
data class Measure(val id: String, val name: String, val group: String, val source: String, val keys: List<String>, val unit: String, val format: Fmt, val sum: Boolean, val range: Triple<Int, Int, Int>?, val monthly: Boolean)
val MEASURES: List<Measure>; val FAVOURITES: List<String>
enum class Span { WEEK, MONTH, YEAR }
data class Series(val labels: List<LocalDate>, val values: List<Double?>, val total: Double?, val note: String, val upTo: LocalDate?)
fun series(m: Measure, data: JSONObject, span: Span, today: LocalDate): Series
fun checkinsOpen(checkins: JSONObject): Boolean   // sum of daily.checkins >= 120
```
`source` is the file in `data/aggregates/`, `keys` the keys in `daily`. Minutes become hours. Money comes from `monthly[month].cats`, with the archive's Dutch category names mapped to the mockup's English ones.

- [ ] **Step 1:** Tests: a missing day is `null` and is left out of the average; a stored 0 counts; a group whose last day is over 3 days old ends there and sets `upTo`; a week compares with the 7 days before and says nothing when those are missing; the year gives twelve months with the current one "so far"; a measurement without any data has `total == null`; 119 check-ins is closed, 120 open; every one of the 63 has a unique id and a group.
- [ ] **Step 2:** Push; expected: failure. Implement with the names, units, groups and note sentences from `app.js`. Push; expected: green.
- [ ] **Step 3:** On the PC, compare every `source` and key with the real files in `dashboard-data/data/aggregates/` by a script that prints names and dates only, never values. Expected: every key exists; the ones without data are listed. Commit.

### Task 11: Data

**Files:** Create `ui/DataScreen.kt`, `test/DataShots.kt`.

**Interfaces:** Consumes `series`, `MEASURES` (Task 10), `Store.aggregate` (Task 4), `paySummary` (Task 2).

- [ ] **Step 1:** Build as in `planner.html`: 7 days, 30 days and the year, number, note, chart with tappable bars (dots for scales), Show all the numbers, eight tiles, and Everything with twelve folded groups and their top lists. Only the group on screen is fetched; the large files (weather, Spotify) load when their group opens.
- [ ] **Step 2:** States: no data yet, up to an older day, check-in values closed, loading, archive token expired (with a button to Settings), offline with the last copy.
- [ ] **Step 3:** AH hours come from the phone's calendar, as on the Pay page, with the button "Your pay".
- [ ] **Step 4:** Shoot each state, 30 days in the evening and the whole page; compare with `data.webp`, `datamonth.webp`, `all-tall.webp`. Commit.

### Task 12: Check-in

**Files:** Create `ui/CheckinSheet.kt`, `test/CheckinTest.kt`; modify `Archief.kt`, `AndroidManifest.xml`.

**Interfaces:** `Archief.checkin(context, values, note, promptUnix: Long?)`. Link into the app: `dashboard://checkin-<unix>`.

- [ ] **Step 1:** Tests: with a prompt the row has `trigger = prompt`, `prompt_utc` and `delay_min` like `checkin.js`; without one `manual` and both empty; a link with letters or a time in the future opens an ordinary check-in; saving is off until all four are chosen.
- [ ] **Step 2:** Build the pop-up from `make.py`; opening the link when the app is already open works too (`launchMode="singleTop"`).
- [ ] **Step 3:** Shoot it; push; expected: green. Commit. The link in `dashboard-data/config.json` changes only in Task 15.

### Task 13: Icon and widget

**Files:** Create `Widget.kt`, `res/xml/widget.xml`; modify `res/mipmap-anydpi-v26/ic_app.xml`, `AndroidManifest.xml`, `build.gradle.kts`.

**Interfaces:** Consumes `nextUp`, `todoRows`, `Store.change`. Links: `dashboard://today`, `dashboard://add`.

- [ ] **Step 1:** Icon: the clouds as background, the crow as front, and a one-colour version for themed icons.
- [ ] **Step 2:** Widget with Glance: next up, at most two tasks with a tick, New task and Open. It refreshes every 30 minutes and after every change in the app. A tick without a connection waits like in the app.
- [ ] **Step 3:** Test that a widget tick ends up in `Store` as `Change.Tick`. Shoot the icon. Commit.

### Task 14: Settings and clearing out

**Files:** Create `ui/SettingsScreen.kt`; remove the files listed under Files; modify `AndroidManifest.xml`, `android/README.md`, `README.md`, `CHANGELOG.md`.

- [ ] **Step 1:** Settings behind the gear: link with the passphrase (or unlink), calendar access, version and update, crash log. The user types the passphrase; it is never stored.
- [ ] **Step 2:** Remove the old screens, the listener service, the planner login and `_telefoon.*`. At the first start, clear the planner login and the Reply settings from the preferences; keep `dash.pw`, the archive token and waiting check-ins.
- [ ] **Step 3:** Test `upgradeFrom090`: with 0.9.0's preferences the app starts linked, waiting check-ins are still there, and Reply keys are gone.
- [ ] **Step 4:** Run `grep -rniE "reply|huisstijl|_telefoon" android/app/src/main`. Expected: only the preferences clean-up. Commit.

### Task 15: Review and release

- [ ] **Step 1:** Lay all shots next to the design once more, read the whole branch with a fresh reviewer, and fix what comes out.
- [ ] **Step 2:** Set `versionCode = 11`, `versionName = "1.0.0"`, and the release text in `android.yml`. Update `android/README.md`.
- [ ] **Step 3:** Ask the user for a go to release, then merge `new-app` into `main`. Expected: green run and release `telefoon-v1.0.0` with the download.
- [ ] **Step 4:** The user installs it and goes through: linked, Today, add and tick a task (check it on the website), Planner, AH pay next to the website's amount, Data, widget.
- [ ] **Step 5:** After that works: set `esm.url` in `dashboard-data/config.json` to `dashboard://checkin`, so the next notification opens the app. If something is wrong with 1.0.0, the fix goes out as 1.0.1, because Android doesn't install an older version over a newer one.
- [ ] **Step 6:** Update memory, the phase pane and `dashboard/CLAUDE.md` (the phone app reads `exams.list`, no longer feeds).
