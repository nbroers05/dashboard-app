# Phone app (Android)

The Dashboard app for the S24, in the Painted style (Jetpack Compose). It has three **spaces**, Dashboard, Vinted and Anime, each with its own tabs at the bottom. The button top left switches between them and shows one line about each. The app opens on the space you used last.

## Dashboard

- **Today**: what comes next (for a shift: when to leave home and whether it rains), today's tasks and Canvas, later tasks, check-in and AH pay. Type a task in plain words, like "dentist Tuesday 14:00".
- **Planner**: week or month, the day as a timeline, tasks of that day and deadlines. Tap your own appointment to move or delete it. Shifts, lectures, Canvas, repeating appointments and ones with guests can't be changed here.
- **Data**: 63 measurements over 7 days, 30 days or this year. The check-in answers stay closed until there are 120.
- **AH pay** (from Today or Data): gross for this pay period first, then hours, how it adds up and every shift.
- **Settings** (the gear): a part for Dashboard (link with the passphrase, calendar, phone use, version and the last crash) and a part for Vinted.

## Server messages

The server bridge on the home server writes the row `_server.status`. `ServerJob` reads it about every 15 minutes and tells each event once (`Server.kt`, `logic/ServerNews.kt`), in its own notification channel. Tapping it opens the app. The app only reads this row.

## Vinted

The shop that Claude runs on the PC. The phone shows how it stands and sends commands; the PC picks them up within a minute, or later when it's off.

- **Home**: shop and PC status, listed, sold and profit, Shoot item, Start run, photos not sent yet, to-dos with their buttons, and what Claude did.
- **Stock**: every item by status. Tap one to change its price or open it on Vinted.
- **Money**: profit, sales per week, best sellers and costs.
- **Shoot item**: a guided camera per kind of item with an outline, a level and a light check. Then look at the photos, add size, lowest price and notes, and send. What isn't sent stays on the phone.
- **Settings, Vinted**: pause, run model, notes to Claude, price changes and notifications.

The phone looks every 15 minutes or so (`ShopJob`) and notifies about something to ship, a purchase to approve or a finished run. Tapping it opens that to-do. Android asks for the camera the first time you shoot an item, and for notifications the first time you open Vinted.

The **widget** shows what comes next, the first two tasks and New task. It refreshes every half hour.

## Anime

The anime app on the home server, native. The server keeps the list; the phone shows it and sends changes (`AnimeHome.kt`, `logic/Anime.kt`, `ui/AnimeScreens.kt`).

- **Week**: what comes out per day with a countdown, and what's waiting for you.
- **List**: your list by status, search (also all of AniList), +1, score.
- **Season**: follow titles and switch downloading on or off.
- **More**: missing episodes, watch order, what Jellyfin counted, what's still on the disk.
- A page per title: status, episodes, score, notes, download, watch order, "Should I start this?".
- **Settings, Anime**: the server addresses, copy from MyAnimeList, download your list.

The phone tries `http://192.168.2.211:8585` (home), then `http://server:8585` (Tailscale); plain http is only allowed to these two (`res/xml/network.xml`). Away from both it shows the last fetched list, and changes wait on the phone. Sending starts from the newest list: only the changed field goes, and a +1 never lowers the count. Messages about new episodes come from Server messages.

Not on the phone: import of a MyAnimeList export file (use the web page), and the extras of the web page (the ship, the piano sounds, the congratulation screen, "ten years later").

## Where it comes from

- Calendar: the phone itself. Weather: Open-Meteo and Buienradar.
- Tasks, Canvas, exams and the wage: the dashboard's Supabase (`todo.items`, `_phone.status`, `_server.canvas`, `exams.list`, `_phone.wage`). The PC and the home server both prepare Canvas; the app takes the one read last, so it stays up to date while the PC is off.
- Vinted: the same Supabase and login. The PC writes `_vinted.state`; the phone writes `_vinted.cmd.*` and puts photos in the bucket `vinted-inbox`. The PC side is `helper/shop.py` in the dashboard.
- Measurements and check-ins: the private archive, with the token from the login bundle.
- The passphrase is never stored. What the app does store is locked with a key of the phone.

Links into the app: `dashboard://today`, `add`, `checkin`, `checkin-<unix time of the notification>`, `vinted` and `vinted/<to-do id>`.

## Adding a space

Add one entry to `SPACES` in `Spaces.kt`: a name, its tabs (each with a `Screen`), the line in the switcher and its part of Settings. The switcher, the bar at the bottom, Settings and remembering the last space follow from that list.

Keep these the same: the pay rules in `logic/Pay.kt` and `widgets/ah.js`; the words in `logic/Words.kt` and `widgets/plan-core.js`; the check-in columns in `Archief.kt` and `widgets/checkin.js`.

## Updating

The app looks for a newer release `telefoon-v...` when it opens, and shows it on Today and in Settings. Tap **Install**. The first time, Android asks to allow installing from Dashboard.

If Today shows no lectures or Canvas: turn those calendars on in the Samsung calendar app (Settings, Manage calendars).

## Once: the key (already done)

Every version must be signed with the same key. It is stored as a secret on GitHub (`maak-sleutel.py`, only needed if it's ever lost; a new key means removing the app first).

## Building and testing

- `bash tools/test.sh` runs all tests on the PC and saves a picture of every screen in `android/app/build/shots/`. Add a name to run a part: `bash tools/test.sh '*PayTest'`.
- `python tools/sheet.py home.webp today-day` puts pictures next to the design (`docs/design/shots/`).
- A push to the branch `new-app` tests on GitHub. A push to `main` that touches `android/` **makes a release**, and the phone then offers it.
- New version: raise `versionName` and `versionCode` in `app/build.gradle.kts`.

Tests use a made-up wage, shop and camera. Nothing personal goes into this public repo.

## Versions

| Version | What |
|---|---|
| 1.4.1 | **Canvas without the PC**: the home server reads the calendar too (`_server.canvas`); the app takes the newest of the two lists. |
| 1.4.0 | **Anime moves in**: a third space with the anime app of the home server: Week, List, Season, More and a page per title. Works without the server and sends later. |
| 1.3.0 | **Server messages**: the app reads how your home server is doing (`_server.status`) and can notify about problems (on), new films, new episodes, tips and new series (off). The switches are in Settings, Dashboard. |
| 1.2.0 | **Vinted moves in**: two spaces with a switcher top left, each with its own tabs. Vinted has Home, Stock, Money, the guided camera, notifications and a part in Settings, all in the Painted style and with the login the app already had. Replaces the separate Vinted Shop app. |
| 1.1.0 | **Phone use**: after one switch in Settings the app collects screen time, time per app, pickups and the last use of the day from Android's own log (`Phone.kt`, `logic/Usage.kt`) and sends whole days to the private archive. Data shows them, with an estimate of sleep. Only totals go to the dashboard, never what happens in an app. |
| 1.0.0 | **A new app**: Today, Planner, Data and AH pay in the Painted style, a widget and a new icon. Works without a connection and sends later. Moves and deletes your own appointments. AH pay follows the real pay periods (4 or 5 weeks). Gone: Reply, Media, the mini player, habits and Memory Lane. |
| 0.9.0 | Live to-do: the list (and the count on Today) refreshes every 3 seconds while the app is open, and a change on the phone pings the dashboard so it shows there within a second or two (dashboard 1.10.0). |
| 0.8.0 | English screen text. Reads `_phone.status` and `_phone.wage` (English wage fields; the old Dutch keys as fallback). Auto-update: checks GitHub for a newer `telefoon-v…` release on start and from Settings, downloads it and opens Android's installer. |
| 0.7.1 | Planner closed the app as soon as something without a time was in the list (all-day event or task without a time): fixed. New: crash log under Reply › settings (crash.exe), to pass on if the app ever closes. |
| 0.7.0 | **Phase D**: the Planner tab like the mockup (list, day, week, day strip, rain check, deadlines, habits). With that all five tabs exist. |
| 0.6.0 | **Phase C**: the Data tab like the mockup (check-in, key numbers, PC hours, Memory Lane). Linking with the passphrase now also gets the archive token from the login bundle. |
| 0.5.0 | **Phase B**: the Media tab like the mockup (player with lyrics, film, Episodes Left, F1, friends, Spotify month, feeds). |
| 0.4.0 | **Phase A of the new mockup**: five tabs (Today, Planner, Media, Data, Reply) and a mini player. Linking with the dashboard via your passphrase. |
| 0.3.0 | **Phone app, phase 1**: in the Huisstijl with three tabs. Name Dashboard, icon 窓. The download is called `dashboard-telefoon.apk` (tag `telefoon-v…`). |
| 0.2.0 | Hinge, Tinder and Bumble added. Snapchat notifications without a real sender left out. Last message under the name when the app sends the text along. |
| 0.1.0 | First version: read notifications, put rows in Supabase and remove them, set apps and groups. |
