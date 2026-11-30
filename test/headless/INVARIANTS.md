# Salatona — invariants: proven or counterexample (slim audit, sections 3–4)

Property tests: `test/headless/PropertyTests.java` (552,941 checks) +
`test/headless/CoreRegressionTest.java` (118) + `test/DstTest.java` (84),
all green on `slim` via `test/run-headless.py`. Sweeps below were run as
scratch programs in `/tmp/sweep` (not committed); the headline
counterexamples are also documented as assertions on current behaviour at
the bottom of `PropertyTests.java` (section "FILED BUGS") — B1/B2 were
inverted to assert the FIXED behaviour in v2.7, B3-B5 remain filed.

Backup/restore keys (task 3l): **no such code exists in this repo.**
`grep -ri backup/restore app/java` finds only a radio fallback URL
(`backup.qurango.net`), volume restore and scroll restore. Skipped.

## Invariant table

| Invariant | Verdict | Evidence / bounds |
|---|---|---|
| Prayer times strictly increasing within a day | **PROVEN globally (v2.7 fixed B1)** | Before the fix: London 2026-05-23 MWL local `[Fajr 0.95, Sunrise 4.97, Dhuhr 12.95, Asr 17.22, Maghrib 20.94, Isha 0.057]` — Isha wrapped past midnight; 62 violating days in London in 2026 (MWL); 676/5110 London, 1951/5110 Reykjavik, 1557/5110 Oslo, 2932/5110 Tromso violating combos full-year × 14 methods; grid 4788/24024. After the fix (v2.7: NaN instead of clamping in `sunAngleTime`, middle-of-night fallback + synthetic 12 h day centred on Dhuhr for polar day/night, Dhuhr-anchored unwrap in `toLocal`): **zero violations** — London/Reykjavik/Oslo/Tromso full-year × 14 methods (20,440 combos), global grid lat −80..80 step 5° × lon −180..180 step 30° × solstices/equinoxes × 14 methods (24,024 combos), poles ±85/±89/±90 at both solstices × 14 methods. London 2026-05-23 MWL is now `[0.954, 4.971, 12.954, 17.221, 20.936, 24.057]` (Isha 00:03 next day); London 2026-06-21 `[1.037, 4.718, 13.037, 17.417, 21.355, 25.037]`; Reykjavik 2026-06-13 Turkey `[1.463, 2.877, 13.546, 18.393, 24.049, 25.463]`; Tromso 2026-06-21 `[0.765, 6.765, 12.765, 15.765, 18.765, 24.765]`, 2026-12-21 `[−0.301, 5.699, 11.699, 14.699, 17.699, 23.699]` (Fajr 23:42 previous day — the polar-night convention). Tripoli (+ New York, Mecca, Jakarta, Sydney, Cape Town) full-year × 14 methods **byte-identical to the v2.6 baseline** (SHA-256 pinned in the (j2) tests). **B6 (filed, real — found by the v2.7 reviewer):** `toLocal` evaluates the zone offset at `dayStart + wrapped-UTC-hour`, which for far-east longitudes is ~24 h after the true instant, so a DST transition in between is applied a day early — every prayer that day reads 1 h off. Observed: Auckland Fajr jumps +58 min on Sep 26 (DST starts Sep 27) and −59 min on Apr 4 (DST ends Apr 5); Sydney jumps Oct 3 (DST starts Oct 4). New York jumps on the correct days (Mar 8, Nov 1). Pre-existing, unchanged by v2.7; does not affect Tripoli, Bloomington, or any longitude west of ~UTC+9. Fix (follow-up): anchor the offset evaluation at the true instant, e.g. unwrap the UTC hour relative to local noon. The (j) suite cannot catch it (ordering/finiteness only); the Sydney pinned hash bakes in the buggy values as a no-change baseline. |
| `PrayerCalc.next()` always returns a future time | **PROVEN in-domain; COUNTEREXAMPLE out-of-domain — B5 (filed, documented)** | 2,000 random `now` across today (Tripoli): 0 violations. Proof sketch: today's prayers are checked with a 60 s grace, else tomorrow's Fajr, which is always after any `now` within today. Out-of-domain: `now` = today + 2 d returns tomorrow's Fajr, which is in the past relative to `now` (2026-11-30T04:24Z vs `now` 2026-11-30T23:00Z) — `next()` takes the day from the wall clock, not from its `now` argument. All callers pass current time, so this is a precondition note, not a live bug. |
| `Lang.num()` idempotent in a fixed digit mode; Eastern→Western→Eastern round-trip | **PROVEN** | 300 random 20-digit strings × modes {follow, Eastern, Western}: idempotence and round-trip hold. Argument: the digit map is a bijection on the three digit blocks (Western, Eastern U+0660–9, Persian U+06F0–9). |
| `Lang.t()` total: never throws, never null | **PROVEN for non-null input; contract note for null** | 3,000 fuzz strings (Arabic, Eastern/Persian digits, emoji, regex metachars, newlines, lone surrogates) + hostile list + a 20 k-char input: no throw, no null. `t(null)` returns `null` (same as `num(null)`) and `t("")` returns `""` — that is the current contract, not a bug. The pre-fix API-28 cause is covered by a source assertion (no `UNICODE_CHARACTER_CLASS` in `Lang.java`); the fuzz half cannot fail pre-fix code on a desktop JVM because the JVM accepts that flag — only Android API 28 throws. |
| `flipDisplay()` twice is the identity | **PROVEN** | All 36 pref states (language × digits × rotate): `ar()` and `eastern()` unchanged after two flips. Argument: toggles one boolean and recomputes `eastern` deterministically from `(digitsMode, ar)`. Assumes no `init()` between flips. |
| `WindMath.leanAmount` always in [0,1] | **COUNTEREXAMPLE — B3 (filed, theoretical)** | Holds for every finite float (5,000 random speeds incl. negatives and 10,000 km/h; monotone sweep 0–200 km/h). `leanAmount(NaN)` = `NaN` (the `windFactor` division propagates NaN), as do `swayAmp`, `swaySpeed`, `cloudDrift`, `leanX`, `rainDrift`, `snowDrift`, `fogDrift`. Unreachable from real weather: Open-Meteo JSON has no NaN literal and `Weather` parses with `getDouble`/`optDouble`, so no NaN can arrive. Filed as a robustness note, not a live bug. |
| Cloud drift bounded | **PROVEN (finite inputs)** | `cloudDriftPxPerFrame` == `2.5·windFactor` ∈ [0, 2.5] for 5,000 random speeds; strictly increasing in speed (ladder 3/6/8/9/10/11/20/40/100). (NaN caveat as B3.) |
| Wind streaks bounded by wind speed | **PROVEN as a formula** | `windStreakPxPerFrame` == `20·windFactor`, capped at 20 px/frame — linear in speed, no blow-up beyond that. Fog drifts at half the cloud speed, rain drift is `leanX·fall·0.8`, snow drift is `14·leanX`, all strictly increasing in speed for a fixed direction. |
| `AthanScheduler` only arms future alarms | **PROVEN headlessly** | Recording-`AlarmManager` stub: `scheduleAll` arms 10 alarms (all of today's remaining + tomorrow's, at the time run), every one `> now + 30 s`, in increasing order, each carrying a future `when` extra. Receiver: a 10-min-stale delivery starts no service; an on-time one does. |
| `IslamicEvents.upcoming()` sorted by `daysLeft`, no duplicates | **PROVEN for the current table** | Offsets −2..+2: size 8, `daysLeft ≥ 0`, sorted, unique names and unique `daysLeft`. Argument: one entry per `EVENTS` row, dates distinct. Gemini caveat: uniqueness of `daysLeft` depends on the table having distinct (month, day) pairs — true today; a future event added on an already-used Hijri date would tie on `daysLeft` (names would still be unique). |
| `RamadanWindow` boundaries consistent, no off-by-one | **PROVEN** | 500 random windows: `isFasting ⟺ fajr ≤ now < maghrib` (given `maghrib > fajr`); `progress` ∈ [0,1000], 0 at/before Fajr, 1000 at/after Maghrib, monotone, 500 at halfway. Hijri years 1447–1449 × offsets −2..+2: pre-Ramadan / last-day / Eid boundaries all agree with a direct `HijrahDate` lookup; offset equivalence `tomorrowIsRamadan(d, off) == tomorrowIsRamadan(d+off, 0)` holds. Degenerate windows (`maghrib ≤ fajr`) are safe: no fasting, progress 0, no division by zero. DST: progress uses elapsed millis, verified across the US spring-forward day. |
| Stale athan skipped (5-min grace) | **PROVEN** | 1,000 random (scheduled, now) pairs match `scheduled > 0 && now − scheduled ≤ GRACE_MS`; exact boundary: `GRACE_MS` plays, `GRACE_MS + 1` skips. Early delivery plays by design (alarms are armed ≤ 2 days ahead). |
| `PrayerCalc.toMillis` monotone in its hour argument | **PROVEN (v2.7 fixed B2)** | Before: `toMillis(23.999)` = 2026-06-15T00:00Z, *before* `toMillis(23.0)` = 23:00Z — the `m == 60 → h++; h % 24` step dropped the day increment. After: `toMillis` carries the day (`floorDiv(totalMin, 1440)`), so 23.999 = 2026-06-16T00:00Z; strictly increasing over a per-minute sweep from −1 h to 25 h; 24.057 → next day 00:03, −0.5 → previous day 23:30. `formatTime` uses `Math.floor` so out-of-range hours display correctly (24.057 → "12:03 AM", −0.5 → "11:30 PM"). |
| Weather follows the city (request + cache) | **PROVEN (v2.7 fixed stale-city cache)** | One source of truth: `Prefs.lat()/lng()` feeds both `PrayerCalc.timesFor` and `Weather.fetch` (via `Weather.requestUrl`, pure and tested). Displayed city name is the same `Prefs.cityName()` row. Bug found by the audit: the weather cache was keyed on TTL alone, so changing city served the old city's weather for up to 30 min (3 h for hourly forecasts). Fixed: the fetch stores its lat/lng; `load()`/`hourlyAt()` treat a coords mismatch (or a pre-fix cache without coords) as a miss and refetch. Offline fallback unchanged (a failed fetch still returns the stale cached reading rather than nothing). Property-tested in (w): URL carries the exact stored coords for 200 random cities; changing city changes the URL; `cacheValid` matches its definition on 300 random coord pairs (fresh + same coords → valid; different coords or stale → invalid). `hourlyAt`'s JSON-parsing path is not headless-runnable (no JSON parser in the harness), so its coords gate is covered by the `cacheValid` predicate it calls, not by an end-to-end test. |
| Other invariants found while reading | — | `Lang.num()` on forecast strings: every timeline number goes through `Lang.num()` (`PrayerTimelineView` lines 214/238/241/245/248) — property-tested on the exact strings built there. `IslamicEvents.rotationIndex`: cycles every slot, repeats each full cycle, single event always slot 0. |

## Filed bugs (do not fix silently)

- **B1 — FIXED in v2.7.** Isha wrapped past midnight at |lat| ≥ 48 in summer; ordering broke, Isha athan silently skipped.
  Was: London 2026-05-23, MWL: Isha local 0.057 < Maghrib 20.94. Also Reykjavik 2026-06-13, Turkey: Maghrib 0.027, Fajr == Isha == 1.46.
  Fix: `sunAngleTime` returns NaN when the sun never reaches the angle (no clamp); `adjustHighLats` applies the middle-of-night rule to NaN values at any latitude (diff rule still gated > 48°), with a synthetic 12 h day centred on Dhuhr when the sun never rises/sets and Asr forced through the fallback when there is no sunrise; `toLocal` unwraps the day anchored on Dhuhr so Isha can be 24.057. Now: London 2026-05-23 MWL `[0.954, 4.971, 12.954, 17.221, 20.936, 24.057]`; zero ordering violations full-year × 14 methods for London/Reykjavik/Oslo/Tromso, global grid 24,024 combos, poles ±85/±89/±90. Tripoli byte-identical (SHA-256 pinned in tests).
- **B2 — FIXED in v2.7.** `PrayerCalc.toMillis` non-monotone at the 24:00 boundary.
  Was: `toMillis(23.999, 2026-06-15T12:00Z)` = 2026-06-15T00:00Z, *before* `toMillis(23.0)` = 23:00Z. The `m == 60 → h++; h % 24` step dropped the day increment.
  Fix: `toMillis` carries the day (`floorDiv(totalMin, 1440)`). Now 23.999 = 2026-06-16T00:00Z; strictly increasing over a per-minute sweep from −1 h to 25 h.
- **B3 — `WindMath.*` return NaN for NaN input** (`leanAmount`, `swayAmp`, `swaySpeed`, `cloudDriftPxPerFrame`, `leanX`, `rainDriftPxPerFrame`, `snowDriftPxPerFrame`, `fogDriftPxPerFrame`, `windFactor`). Unreachable from Open-Meteo JSON; a `Float.isNaN` guard would close it.
- **B4 — `AthanTiming.shouldPlayAthan` overflows for absurd `long` values.**
  Concrete: `shouldPlayAthan(Long.MAX_VALUE, -1)` returns `true` (`now − scheduled` overflows to `Long.MIN_VALUE`). Practically unreachable (epoch millis ~1.7e12 vs `Long.MAX_VALUE` ~9.2e18). Fix direction: compare with subtraction-free logic if ever hardened.
- **B5 — `PrayerCalc.next()` day comes from the wall clock, not its `now` argument.**
  Concrete: `now` = today + 2 d → returns a past "next" prayer. Out-of-domain (callers pass current time); documented, not a live bug.

## What could not be tested headlessly, and why

- **Gear pin (g) / tick guards (h):** `MainActivity` and `DashboardView` are View classes needing the Android UI; verified by source assertion (gear: `Gravity.TOP | Gravity.LEFT` in both moods; tick: 8 per-section `try/catch` in `tick()`). The headless-executable equivalent — every per-second input string translating without throwing — is covered by the (a) fuzz.
- **Forecast rendering (d):** `PrayerTimelineView` draws on a Canvas; tested the exact `Lang.num()` calls it makes, on the exact strings it builds.
- **Event-line cycling (e):** the cycling *slot* (`IslamicEvents.rotationIndex`) and the *list* (`upcoming()`) are headless-tested; the `DashboardView.updateEventLine` wiring that picks the slot is View code, covered only by the source-level read.
- **(l) backup/restore keys:** no such code exists in this repo (see top).
- **On-device behaviour** (real athan delivery, Doze, TV rendering): not testable here by design — no device access in this task.

## Pre-fix verification (scratch copies in /tmp/verify-b, never in the repo)

| Variant | Result |
|---|---|
| (b) Suhoor/Iftar patterns moved below the generic pattern | FAILS (`CoreRegressionTest`: "Suhoor line translates with Eastern times") |
| (c) `init()` always resets | FAILS (`PropertyTests`: "(c) re-init keeps the rotated language") |
| (memo) memo invalidation removed | FAILS (`PropertyTests`: "(memo) digit change invalidates memo (Western now)") |
| (a) `UNICODE_CHARACTER_CLASS` present | FAILS (`PropertyTests`: "(a) no UNICODE_CHARACTER_CLASS flag in Lang.java") |

(Fuzz half of (a) cannot fail pre-fix code on a desktop JVM — see the table above.
(f) has no pre-fix code to revert to: the bounded formulas *are* the fix for the
old fixed per-kind speeds, e.g. 9 px/frame clouds; (i) pre-fix had no grace guard
at all, so the receiver test has nothing to revert against — the guard's
presence is the property.)

## Gemini second opinion

Consulted via `custom.gemini/bin/gemini.py` (`ask`): AGREE on 1–6, 8, 9
(ordering wrap cause, `toMillis` 24:00 bug, `num()` bijection, flip
involution, NaN propagation, overflow reachability, Ramadan monotonicity,
`next()` out-of-domain). On `upcoming()` uniqueness it raised the
hypothetical duplicate-date event — noted in the table above; the actual
table has distinct dates. Gemini was available (no 503 this time).

## Gemini second opinion — v2.7 fix design (before finalising)

Consulted on the B1/B2 fix design: AGREE the NaN + middle-of-night +
synthetic-day approach is sound (Dhuhr never NaN, so it anchors the
synthetic day); AGREE `toMillis` day-carry is DST-safe (add DATE, then set
wall-clock fields). Two catches adopted: (1) **anchor the `toLocal`
unwrap on Dhuhr** — a forward walk from Fajr cascades +24 h when Fajr
itself wraps into the previous evening (e.g. negative UTC offsets);
(2) **force Asr to NaN when there is no sunrise/sunset** — its shadow
angle can otherwise evaluate to a nonsense time in polar night. Also
adopted: gate the "further than half the night" branches on |lat| > 48
(NaN branches unconditional) so in-domain times stay byte-identical.
DST note (CORRECTED by the v2.7 review — the dismissal below was wrong):
`toLocal` evaluates the zone offset at `dayStart + wrapped-UTC-hour`,
which for far-east longitudes is ~24 h after the true instant, so a DST
transition in between is applied a day early. Filed as **B6** (see the
ordering row above): Auckland Fajr +58 min on Sep 26, Sydney Oct 3.
Pre-existing, unchanged by v2.7; does not affect Tripoli, Bloomington,
or longitudes west of ~UTC+9. Fix (follow-up): anchor the offset
evaluation at the true instant.
