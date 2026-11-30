# Salatona (صلاتنا)

Android TV prayer-times app: a full-day prayer timeline (Islamic
midnight → Islamic midnight), per-prayer athan with selectable voices,
weather forecast under each prayer, Hijri/Gregorian timetable, Qibla
compass, tasbih counter, post-prayer duas, and a Ramadan Suhoor/Iftar card.

- Package: `com.leo.salah` (upgrades existing installs in place)
- Prayer times: on-device PrayTimes engine (no API key)
- Weather: Open-Meteo hourly forecast (free, no API key)
- Current source release: v2.8 (versionCode 37)

## What is new in 2.8

Six fixes from the Mi Box:

- **Dismissing the athan notification no longer stops the athan.** The
  notification during the athan is now ongoing (not swipeable) with an
  explicit "Stop athan" action instead of Dismiss — the old Dismiss
  cancelled the foreground notification, which on this box stops the
  foreground service and the athan with it. The notification kept after
  the athan is still a plain dismissible one. Honest limit: IPTV
  Smarters' amplayer exposes no MediaSession and ignores audio focus,
  so Salatona cannot pause it — the Pause-media button now says so
  ("No media to pause — stop it in the player app") instead of failing
  silent, and the athan keeps playing while you stop IPTV yourself.
- **A 6 km/h breeze is near-still — and every speed is different.**
  Wind recalibrated to ONE linear scale (`windFactor` = speed/100 over
  0..100 km/h, no deadbands): clouds, streaks, fog, tree/grass lean
  and sway, rain slant and snow drift all scale with the same factor,
  so 3 km/h is strictly slower than 6, 6 slower than 8, 9, 10, 11, …,
  100 km/h. 0 km/h is still; 6 km/h stays slow (cloud drift 0.15
  px/frame, ~1 px/s, ~30 min to cross the screen); 100 km/h caps at
  2.5 px/frame (~18 px/s). Rain slants with the wind and snow blows
  sideways (nearly horizontal in a blizzard). Sway *frequency* is the
  one exception — sqrt of the factor, so the rhythm stays alive in a
  breeze (~13 s period at 6 km/h) while the tiny amplitude keeps the
  trees nearly still.
- **Per-prayer pre-reminder minutes.** Athan on/off and voice were
  already per-prayer; the reminder was global-only. Each prayer now
  has its own "Remind before athan" row (Same as global / Off / 5/10/
  15/30 min), the scheduler arms it per prayer, and the per-prayer
  status line shows it.
- **Language settings say what they do.** "Rotate language" is now
  "Alternate languages", Numbers "Follow language" is "Follow the
  language on screen", Clock "Follow TV" is "Follow TV clock"
  (Language keeps "Follow TV"), and one note explains the interaction:
  Language is the starting language, alternation switches from it,
  and Numbers set to follow switch too.
- **Settings stays left-to-right in Arabic.** The Settings screen no
  longer flips to RTL: rail on the left, chevrons point right, D-pad
  Left goes back to the rail. Scope is Settings only — the dashboard
  still flips with the language.
- **Dashboard background steps every 2 hours.** The scene still
  follows the current prayer, but its brightness now steps every
  2 hours through 3 variants (as painted / a touch brighter / a touch
  dimmer), so the background changes more often than once a salah —
  the Isha scene used to sit unchanged for ~12 h overnight. Never a
  different scene at the wrong time of day.
- Headless suite: 563,136 property checks (sections (m)–(q) new).

## What is new in 2.7

High-latitude prayer times, fixed worldwide — plus weather that follows
the city:

- **Isha no longer disappears in high-latitude summer (B1).** In London
  Isha used to wrap past midnight and land before Maghrib, so the app
  skipped it entirely — no Isha on the timeline, no Isha athan. The
  engine now detects when the sun never reaches the Fajr/Isha angle and
  falls back to the middle-of-the-night rule, and times that cross local
  midnight carry into the next day instead of wrapping (London Isha is
  now 00:03 the next day). Verified ordered for the full year in London,
  Reykjavik, Oslo and Tromsø across all 14 calculation methods, on a
  worldwide lat/lon grid, and even at the poles. Tripoli and the other
  in-domain cities are byte-identical to v2.6.
- **Times at the 24:00 boundary round correctly (B2).** A prayer at
  23:59:30+ used to map to 00:00 the *same* day (before 23:00); it now
  maps to 00:00 the next day.
- **Weather follows the city.** Changing city used to keep showing the
  old city's weather for up to 30 minutes (3 hours for the hourly
  forecast) because the cache only checked its age. The cache is now
  keyed by coordinates too, so a city change refetches immediately.
- Every bug ever fixed now has a property test (552,941 checks), and the
  invariants are proven or filed with counterexamples in
  `test/headless/INVARIANTS.md`.

## What is new in 2.6

Fixes from the first on-TV look at the v2.5 rotation:

- The wind now moves at real wind speed: clouds drift from the actual
  Open-Meteo wind (a calm sky barely moves, 40 km/h is ~16 px/s), tree
  sway runs over seconds instead of about once a second, and wind
  streaks scale with the wind too.
- Trees are round puffy canopies with a lighter crown, and grass is
  curved tapered blades that bend with the wind — no more stacked
  triangles and straight sticks.
- Digits follow the language everywhere, including the per-prayer
  forecast temperatures, feels-like, wind, humidity and rain under the
  timeline.
- The ⚙ gear stays pinned to the top-left corner in both languages.
- The dashboard re-renders every line (countdown, elapsed, event,
  weather, moon) in the current language on every flip, and each
  per-second section is guarded on its own so one bad line can never
  freeze the rest of the screen. Root cause found by a diagnostic
  build: Android rejects `Pattern.UNICODE_CHARACTER_CLASS` ("Unsupported
  flags: 256"), so the first pattern-based translation in Arabic mode
  threw every second and froze the countdown, event, weather and moon
  lines in English. Patterns now use plain `\d` and translate()
  normalises Eastern digits to Western before matching (the result is
  re-localised afterwards), so the same strings translate on the box
  exactly as they do in the headless tests.

## What is new in 2.5

The main screen and the screen saver rotate between Arabic and English
automatically — every 30 seconds by default, digits included.
**Settings → Language & time → Rotate language** switches it off or
picks 15 seconds, 30 seconds or 1 minute. The rotation survives the
athan overlay and the radio starting, and the per-second ticker stops
cleanly when the screen pauses.

## What is new in 2.1

The dashboard keeps its existing layout and display-only screensaver behavior.
The clock has a soft contrast shadow and the countdown has a subtle outline.
Manual Ambient display now updates the sky with prayer phase and weather, and
its exit hint fades after five seconds.

**Settings → Ramadan → Expanded Ramadan mode** is **off by default**. When
turned on, the existing Ramadan card gains the Ramadan day, fasting duration,
a progress line between Fajr and Maghrib, and the next Suhoor end time after
Iftar. It respects the Hijri date offset and does not show a next-day Ramadan
Suhoor on Eid. No new alarm or sound is added; the existing Taraweeh reminder
now lives in the Ramadan section.

Language, numbers and clock format have their own section and explicit choice
lists. Language switching keeps the selected settings section and row. Arabic
navigation mirrors correctly, digits obey the selected preference, and Arabic
letter spacing stays natural. A prayer-name index mismatch is also corrected.

See [update notes and validation](docs/UPDATE-2.1.md). No APK is included.

## What is new in 2.0

- **Arabic and English UI** — a language row (follow the TV, العربية, English),
  full RTL layout, Arabic-Indic or Western digits, and Arabic month/Hijri names.
- **Hijri date offset** — ±2 days on the Umm al-Qura calendar, shared by the
  dashboard, timetable, events and Ramadan/Taraweeh logic.
- **Friday mode** — Dhuhr becomes Jumu'ah from Fajr to Maghrib, with a Surat
  al-Kahf card from Thursday evening.
- **Quran radio** — 19 live stations and reciter channels, in a foreground
  player that pauses for the athan and resumes after it.
- **Qibla room mode** — tell Salatona which way the TV faces and it says
  whether the Qibla is ahead, left, right or behind you.
- **More calculation methods** — Dubai, Kuwait, Qatar, Singapore, Turkey,
  Oman Awqaf and Morocco Habous, plus per-country defaults when the city changes.
- **Arabic announcements** — a spoken Arabic athan option alongside the
  bundled voices and the custom audio file.
- **Unmute for the athan** — a muted TV is unmuted for the call and muted again
  afterwards.
- **Follow the TV's clock** — 12/24-hour follows the system setting (or can be
  forced in Settings).
- **Night colours** — a warmer, dimmer palette for the dark hours.

## Daylight saving

Prayer times are converted to the TV's local clock using the time-zone rules
in force **at each prayer's own instant**, so a transition that falls inside
the day is handled correctly. Settings → Prayer times → *Daylight saving*
adds the manual control some TVs need:

- **Auto** (default) — follow the TV's time zone and its DST rules.
- **On · +1 hour** — add an hour (TV stuck on winter time, or a fixed zone).
- **Off · −1 hour** — subtract an hour (TV that switched early, or is fixed
  an hour ahead).

The row shows the live zone and offset (`America/New_York · daylight saving
active · UTC−4`) so the result is easy to check. Every change reschedules the
athan alarms immediately. The conversion lives in `PrayerCalc.toLocal()` and
has headless checks in `test/`.

## Settings

Settings are grouped into Prayer times, Athan & alerts, Ramadan, Screen saver
& appearance, Language & time, Tools, Permissions & reliability, and About.
The scrollable rail is mirrored for Arabic.

- **Up/Down** browse; **OK/tap** opens a choice list or toggles a switch.
- Direction keys never change values in the main list. The arrow toward the
  content opens a section; the arrow toward the rail returns to navigation.
- **Back** returns from a detail page, then to sections, then to the dashboard.
- Volume uses a preview slider with **Apply** and **Cancel**.
- Each section remembers its row and scroll position. Language changes keep
  your current section and selection.

Prayer times shows city, timetable and Hijri date first. Calculation methods,
Asr school, daylight saving and minute adjustments live under **Advanced
prayer settings**. Athan & alerts shows common voice, volume and reminder
controls, followed by one link per prayer; each prayer has a short detail page.
Screen saver setup instructions are behind **Help**, keeping the main page short.

See [settings organization notes](docs/SETTINGS-UPDATE.md). This settings-only
revision retains all dashboard and screensaver source from the preceding package.

## Timeline

The salah day runs from Islamic midnight to Islamic midnight — midnight in
salah is half the night, halfway between Isha and Fajr. Eight anchors share
the line evenly (midnight, six prayers, midnight); the gold fill advances by
real time within each segment. A prayer lights up gold only from its time
until 30 minutes after.

## Build

`build-apk.sh` is the manual SDK-tools build (aapt2 + javac + d8 +
zipalign + apksigner). It expects this layout:

```
android-build/
  sdk/
    build-tools/34.0.0/
    platforms/android-34/android.jar
  debug.keystore          # signing key, kept OUTSIDE this repo
  salah/                  # this repo
```

Then:

```sh
bash build-apk.sh   # writes build/out/LeoSalah.apk
```

The SDK/JDK/keystore locations can also be set with `JAVA_HOME`,
`BUILD_TOOLS`, `ANDROID_JAR` and `KEYSTORE`, which is handy when the repo is
built outside that exact directory layout.

The debug keystore is not part of this repo. For a release build that
updates the existing install without losing data, sign with the release
key instead — never embed a keystore in the app or the repo.

## Tests

```sh
ANDROID_SDK_ROOT=../sdk bash test/run-dst-test.sh
```

Runs 84 headless checks (all 14 calculation methods, winter/summer/
transition days in New York, a half-hour zone, and the `toMillis` wall-clock
round-trip). No device needed; `android.jar` is only on the compile classpath.

[v1.27 verification notes and screenshots](docs/VERIFICATION.md) ·
[Ideas from Afnon](docs/AFNON-IDEAS.md)
