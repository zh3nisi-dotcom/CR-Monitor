# ChessPing — chess-results.com tournaments on Android

[English](README.en.md) · [Русский](README.ru.md) · [Қазақша](README.kk.md) · [Glossary](GLOSSARY.md)

An app for following tournaments on [chess-results.com](https://chess-results.com): search, round pairings and results, standings, following players, and background notifications. The interface is in English (default), Russian and Kazakh.

## Search

- **Tournaments** — by name, country, city, chief arbiter, arbiter, organizer, director, time control, system and period. "Filter results" also narrows what was found by a word (a club name, for example).
- **Players** — by last name (several spellings separated by commas, e.g. `Абдумалик, Abdumalik`; results are merged), first name, FIDE ID, country and club. Results are grouped per player with their tournaments and final rank; a tap opens the player card in that tournament.
- **Clubs** — two modes: "Club players" (who from the club played where, grouped by tournament) and "Club tournaments" (search by organizer and name).
- **Link or number** — paste a chess-results link or a tournament number. chess-results links from the browser or messengers also open in the app (via "Open with" or "Share").

## Following a tournament

The views are built from the site's own navigation, so everything the organizer published is available:

- **Info** — organizer, arbiters, venue, dates, time control, the event's sections and external links (live boards, etc.).
- **Start list**, **Standings** (after any round), **Crosstable**.
- **Pairings** — one card per board: colour, rating, points, result; a round selector.
- **Team events** — "Teams", "Team matches", "Boards", "Team players".
- **More…** — every other page of the tournament (alphabetical list, statistics, schedule, not paired, …).
- **Player card** — points, rank, rating, performance and every game with colour and result; a "Follow" button.

In long lists, at the top under the tournament name, there is a word search (name, club, city) and a "Compact" switch: the table fits the screen width with no sideways scrolling, and extra columns (IDs, national rating, extra tie-breaks, crosstable rounds) are hidden. The club is shown as a second line under the player's name. The ⌕ button goes back to search. The current round and an open player card refresh themselves every minute. For tournaments older than 5 days the site hides its navigation behind a "Show tournament details" button; the app presses it for you.

## Notifications

- ☆ adds a tournament to **Favorites**; 🔔 on its card turns on alerts for **new round pairings**.
- "Follow" on a player card adds the player to **My players**: you get alerts for each **pairing** (opponent and colour) and **result**.
- **The playing schedule is taken into account.** Background checks read the tournament's "Playing schedule" page (once a day) and check a tournament only the day before a round day, on that day and the day after. For a "Saturday, Sunday and the next Saturday" event, checks run Fri–Mon and again Fri–Sun, and the weekdays in between cost no requests and no battery. A tournament with no dates in its schedule is checked as usual. "Check now" checks everything at once. Favorites and My players show the next round with its date and time.
- **Settings** has the check interval (60–360 min; no more than once an hour, to keep the load on the site low), a switch for each alert type and "Check now". Checks run through Android's job scheduler, so times may drift to save battery. **Alerts are not guaranteed** — check the schedule yourself before a round.

## Install

Download the APK **only** from [github.com/zh3nisi-dotcom/cr-monitor](https://github.com/zh3nisi-dotcom/cr-monitor): copies from elsewhere may be modified. The app tells you about new versions itself (once a day it reads `version.json` in the repository).

You can verify the APK by its signing-key fingerprint (SHA-256), the same for every version:

`1A:9F:63:C5:6D:37:EE:0C:9C:52:DF:B1:C7:4E:46:5C:78:72:B4:F3:15:67:8E:94:BA:82:8E:27:88:EB:6B:57`

Command: `apksigner verify --print-certs ChessPing-v1.1.2.apk`


Download the latest APK from [Releases](https://github.com/zh3nisi-dotcom/cr-monitor/releases/latest) to the phone and open it (allow installs from that source). Android 8.0 or newer. Updates are signed with the same key and install over the old version.

## How it works

The app reads public chess-results.com pages (it requests the English pages for parsing; the interface language is independent). It waits between requests, at least a second in the background, to keep the load on the site low. It is not affiliated with chess-results.com.

## Building

No Gradle or AndroidX: `tools/apkres.py` (binary manifest and `resources.arsc`) → `kotlinc` → `d8` → `tools/zipalign.py` → `apksigner`. Run `KS_PASS=… tools/build.sh`. Page parsing (`src/kz/crmonitor/core`) has no Android dependencies and is tested on the JVM.

## Author and license

Author: **Zhenis Talgatuly** · [zh3nisi@gmail.com](mailto:zh3nisi@gmail.com) · [github.com/zh3nisi-dotcom/cr-monitor](https://github.com/zh3nisi-dotcom/cr-monitor)

Free to use for non-commercial purposes: personal, educational, clubs, federations and other non-profit organizations. Commercial use only with the author's permission. Terms: [PolyForm Noncommercial 1.0.0](../LICENSE.md). Uses the Kotlin standard library ([Apache License 2.0](../LICENSES/kotlin-stdlib/LICENSE.txt)).
