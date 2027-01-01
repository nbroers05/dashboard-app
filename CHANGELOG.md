# Changelog

The phone app has its own list in [android/README.md](android/README.md). Below: its newest version in short, then the Windows app, retired on 19-11-2026.

## Phone app 1.4.1 (1 Jan 2027)

- Canvas deadlines stay up to date while the PC is off: the home server reads the calendar every 15 minutes (`_server.canvas`) and the app takes the newest of that list and the dashboard's.

## Phone app 1.4.0 (1 Jan 2027)

- A third space, Anime: the anime app of the home server, native. Week (with countdowns), List (search, +1, status, score), Season (follow and download), a page per title and More (missing episodes, watch order, Jellyfin, disk).
- Without the server the last fetched list stays, and changes wait and are sent later. A waiting +1 never lowers the count.
- Plain http is only allowed to the two addresses of the home server. Not released yet: it is on a branch.

## Phone app 1.3.0 (31 Dec 2026)

- Messages from the home server: problems (on), new films, new episodes, tips and new series (off). Switches in Settings, Dashboard. Not released yet: it is on a branch.

## Phone app 1.2.0 (28 Dec 2026)

- Two spaces, Dashboard and Vinted, with a switcher top left and their own tabs. The app opens on the one you used last.
- Vinted: Home, Stock, Money, guided camera, notifications and a part in Settings. It replaces the separate Vinted Shop app.
- New permissions: camera (asked at the first Shoot item) and notifications.

## 0.1.1 (2 nov 2026)

- Titelbalk werkte niet: Tauri vergelijkt de rechten van een website alleen op de origin (`https://nbroers05.github.io`), niet op het pad. Het patroon `…/Dashboard/*` paste daardoor nooit en elke vensteropdracht werd geweigerd ("not allowed by ACL"). Nu staat er de origin; binnen die origin laat de app alleen `/Dashboard/` toe.
- Links met `target=_blank` deden niets: de opener-plugin onderschepte de klik en vroeg via IPC om te openen, wat de site (terecht) niet mag. Dat onderscheppen staat uit; de app vangt het nieuwe venster zelf op en opent het in de standaardbrowser.
- Links naar andere sites openen nu op een eigen thread in de standaardbrowser, en elke poging komt in `%LOCALAPPDATA%\io.github.nbroers05.dashboard\logs\app.log`.

## 0.1.0 (2 nov 2026)

Eerste versie (fase 1 van het grote idee "App (pc eerst)").

- Venster zonder Windows-rand dat `https://nbroers05.github.io/Dashboard/?app=pc` laadt; de titelbalk tekent het dashboard zelf
- Onthoudt positie, maat, gemaximaliseerd en schermvullend
- Eén exemplaar: tweede start = bestaand venster naar voren
- Systeemvak: klik = tonen/verbergen; menu met Tonen, Opnieuw laden, Automatisch opstarten (standaard uit), Afsluiten
- Sluitknop = naar het systeemvak
- Dashboard en Spotify-inlog blijven in de app; andere links en nieuwe vensters gaan naar de standaardbrowser
- Website mag alleen de titelbalk-vensterrechten gebruiken, en alleen vanaf `https://nbroers05.github.io/Dashboard/*`
- Gebouwd door GitHub Actions; niet ondertekend
