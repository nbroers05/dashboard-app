# Phone use and sleep: design

Status: approved and built on 21 December 2026. Target: phone app 1.1.0, plus small changes in the private archive. The dashboard only gets a label that sleep is estimated.

## Why

Noah wants to know more about themself. Phone use is the biggest gap that the app can fill: the tiles Phone and Sleep in Data are empty, and so is the row "Phone away by 23:00" on the dashboard. Android keeps the details only a few days, so it can't be collected later.

## Goals

- Screen time, time per app, pickups, and first and last use, every day, without Noah doing anything after one switch.
- An estimate of sleep from the time that both the phone and the PC were left alone.
- A missing day is "no data", never 0.

## Not now

Notifications, places, photos, limits or warnings about phone use, real sleep from a watch. The number of check-ins a day stays three.

## It has failed if

- it sends anything that happens inside an app (texts, titles, sites, contacts);
- Noah notices the battery or a notification from it;
- an estimate is shown as if it were measured.

## Approaches

1. **The app reads Android's own usage log (picked).** One switch, no extra app, works back a few days. Cost: special access that Noah turns on by hand.
2. ActivityWatch on the phone with an export now and then. The archive can already read it, but it needs a second app and exporting by hand.
3. Screen time from Samsung's Digital Wellbeing. It has no way for other apps to read it.

## What Noah sees

- **Settings in the app**, a tile "Phone use": what is collected, a button "Turn on", and after that "On, last sent yesterday". Turning it off in Android stops it. If Android says "Restricted setting", the tile explains the extra step: App info, three dots, Allow restricted settings.
- **Data**: the tiles Phone and Sleep fill up. Under "Phone and PC" come Pickups and "Last use of the day" (as a clock time), and a list of the most used apps on the phone. Sleep says "estimated" next to the number.
- **Dashboard**: "Phone away by 23:00" and today's phone time in Rhythm appear by themselves.

## Rules

- **Use** = the screen is on, the phone is unlocked and an app is in front. The home screen and the lock screen don't count. Music with the screen off doesn't count.
- **A pickup** = the phone is unlocked.
- **A day** runs from midnight to midnight. An app that is open at midnight is split over both days.
- **Last use** belongs to the evening it started: use until 05:00 counts for the day before.
- **Sleep estimate**: the longest stretch without phone use between 20:00 and 13:00.
  - A look of less than 5 minutes in the night doesn't end it; those minutes are taken off.
  - If the PC was still used in the first half of that stretch, it starts when the PC was left alone. Use of the PC in the morning ends it.
  - Shorter than 3 or longer than 14 hours: no estimate for that night.
  - It counts for the day you wake up. A night measured by Google Health always wins.
- Only days that are over are sent to the archive. A day for which Android no longer has everything is left out.

## What is sent, and where

| Where | What |
|---|---|
| Private archive, `data/phone-use/<month>.csv` | per day and app: date, app name, minutes |
| Private archive, `data/phone-days/<month>.csv` | per day: minutes, pickups, first use, last use; and start, end and looked-at minutes of the longest quiet stretch |
| Supabase, `_phone.rhythm` | last use and total minutes per day, the last 14 days, and today's minutes so far. No app names |

App names say something about a person, so they only go to the private archive. Nothing goes into a public repo.

## How it works

- **App**: permission `PACKAGE_USAGE_STATS`; `logic/Usage.kt` turns the raw log into days (pure, tested with made-up logs); a job every three hours and each opening of the app send the days that are missing, up to 7 back. It uses the same waiting list and sending as the check-ins, so it works without a connection and never sends a day twice (key: date, or date and app).
- **Archive**: the two sources in `lib.py` (KEYS) and `aggregate.py`: `phone_min`, `phone_pickups`, `phone_last` in the computer group, `sleep_h` and `sleep_estimated` (1 = estimated) in the body group. The sleep rule with the PC lives here, because only the archive knows both.
- **Data page in the app**: two new measurements, a clock-time format, "estimated" at Sleep, and the app list.

## Tests

Made-up logs for: an app over midnight, screen off without an app-closed event, a restart of the phone, no access, the clock change, a look at 04:00, a night with the PC on until 02:00, a night out (less than 3 hours), a day with half a log. The numbers of the first days are compared with Digital Wellbeing on Noah's phone.

## Left to the builder

Names of functions, the exact time of the daily job, the wording of small texts.
