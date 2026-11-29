# Salatona — invariants: proven or counterexample (slim audit, sections 3–4)

Property tests: `test/headless/PropertyTests.java` (159,310 checks) +
`test/headless/CoreRegressionTest.java` (118) + `test/DstTest.java` (84),
all green on `slim` via `test/run-headless.py`. Sweeps below were run as
scratch programs in `/tmp/sweep` (not committed); the headline
counterexamples are also documented as assertions on current behaviour at
the bottom of `PropertyTests.java` (section "FILED BUGS") — invert them
when the bug is fixed, do not delete silently.

Backup/restore keys (task 3l): **no such code exists in this repo.**
`grep -ri backup/restore app/java` finds only a radio fallback URL
(`backup.qurango.net`), volume restore and scroll restore. Skipped.

## Invariant table

| Invariant | Verdict | Evidence / bounds |
|---|---|---|
| Prayer times strictly increasing within a day | **COUNTEREXAMPLE — B1 (filed)** | London 2026-05-23, default method MWL: local `[Fajr 0.95, Sunrise 4.97, Dhuhr 12.95, Asr 17.22, Maghrib 20.94, Isha 0.057]` — Isha (23:59 UTC) wraps past midnight local, so Isha < Maghrib. 62 violating days in London in 2026 (doy 143–204, May 23–Jul 23, MWL, any ordering violation); Reykjavik 636/13440 and London 220/13440 combos in the matched-city sweep; violations start at \|lat\| = 48 (26/672 at lat 48, 0/672 at lat 45). Also Reykjavik 2026-06-13 Turkey method: Maghrib itself wraps (`0.027`, sunset 23.91 + 7-min Turkey adjustment) and Fajr == Isha == 1.46. Root cause: `sunAngleTime` clamps `cosT` to [-1,1] when the sun never reaches the angle (astronomical twilight never ends), returning a near-midnight degenerate value; `adjustHighLats` does not trigger because `timeDiff(sunset, isha)` (3.68 h) is under half the night (4.04 h). Consequence: `toMillis` places the wrapped Isha at ~00:03 the *same* calendar day, so `next()` skips Isha after Maghrib and `AthanScheduler` never arms the Isha athan (guard `at > now + 30 s` filters it). **Proven domain: \|lat\| ≤ 45** (400 random lat/lng/method/date combos + 8 matched cities + Tripoli full-year × 14 methods: zero violations). Tripoli itself: zero violations, full-year, all methods. |
| `PrayerCalc.next()` always returns a future time | **PROVEN in-domain; COUNTEREXAMPLE out-of-domain — B5 (filed, documented)** | 2,000 random `now` across today (Tripoli): 0 violations. Proof sketch: today's prayers are checked with a 60 s grace, else tomorrow's Fajr, which is always after any `now` within today. Out-of-domain: `now` = today + 2 d returns tomorrow's Fajr, which is in the past relative to `now` (2026-11-30T04:24Z vs `now` 2026-11-30T23:00Z) — `next()` takes the day from the wall clock, not from its `now` argument. All callers pass current time, so this is a precondition note, not a live bug. |
| `Lang.num()` idempotent in a fixed digit mode; Eastern→Western→Eastern round-trip | **PROVEN** | 300 random 20-digit strings × modes {follow, Eastern, Western}: idempotence and round-trip hold. Argument: the digit map is a bijection on the three digit blocks (Western, Eastern U+0660–9, Persian U+06F0–9). |
| `Lang.t()` total: never throws, never null | **PROVEN for non-null input; contract note for null** | 3,000 fuzz strings (Arabic, Eastern/Persian digits, emoji, regex metachars, newlines, lone surrogates) + hostile list + a 20 k-char input: no throw, no null. `t(null)` returns `null` (same as `num(null)`) and `t("")` returns `""` — that is the current contract, not a bug. The pre-fix API-28 cause is covered by a source assertion (no `UNICODE_CHARACTER_CLASS` in `Lang.java`); the fuzz half cannot fail pre-fix code on a desktop JVM because the JVM accepts that flag — only Android API 28 throws. |
| `flipDisplay()` twice is the identity | **PROVEN** | All 36 pref states (language × digits × rotate): `ar()` and `eastern()` unchanged after two flips. Argument: toggles one boolean and recomputes `eastern` deterministically from `(digitsMode, ar)`. Assumes no `init()` between flips. |
| `WindMath.leanAmount` always in [0,1] | **COUNTEREXAMPLE — B3 (filed, theoretical)** | Holds for every finite float (5,000 random speeds incl. negatives and 10,000 km/h; monotone sweep 0–200 km/h). `leanAmount(NaN)` = `NaN` (Java `Math.min/max` propagate NaN), as do `swayAmp`, `swaySpeed`, `cloudDrift`, `leanX`. Unreachable from real weather: Open-Meteo JSON has no NaN literal and `Weather` parses with `getDouble`/`optDouble`, so no NaN can arrive. Filed as a robustness note, not a live bug. |
| Cloud drift bounded | **PROVEN (finite inputs)** | `cloudDriftPxPerFrame` ∈ [0.15, 2.5] for 5,000 random speeds; monotone in speed. (NaN caveat as B3.) |
| Wind streaks bounded by wind speed | **PROVEN as a formula** | `windStreakPxPerFrame` == `6 + 0.45·max(0, speed)` exactly — linear in speed, no blow-up beyond that. Note it is *not* absolutely bounded: 1,000 km/h → 456 px/frame, +∞ → ∞. That is the formula as written, not a bug. |
| `AthanScheduler` only arms future alarms | **PROVEN headlessly** | Recording-`AlarmManager` stub: `scheduleAll` arms 10 alarms (all of today's remaining + tomorrow's, at the time run), every one `> now + 30 s`, in increasing order, each carrying a future `when` extra. Receiver: a 10-min-stale delivery starts no service; an on-time one does. |
| `IslamicEvents.upcoming()` sorted by `daysLeft`, no duplicates | **PROVEN for the current table** | Offsets −2..+2: size 8, `daysLeft ≥ 0`, sorted, unique names and unique `daysLeft`. Argument: one entry per `EVENTS` row, dates distinct. Gemini caveat: uniqueness of `daysLeft` depends on the table having distinct (month, day) pairs — true today; a future event added on an already-used Hijri date would tie on `daysLeft` (names would still be unique). |
| `RamadanWindow` boundaries consistent, no off-by-one | **PROVEN** | 500 random windows: `isFasting ⟺ fajr ≤ now < maghrib` (given `maghrib > fajr`); `progress` ∈ [0,1000], 0 at/before Fajr, 1000 at/after Maghrib, monotone, 500 at halfway. Hijri years 1447–1449 × offsets −2..+2: pre-Ramadan / last-day / Eid boundaries all agree with a direct `HijrahDate` lookup; offset equivalence `tomorrowIsRamadan(d, off) == tomorrowIsRamadan(d+off, 0)` holds. Degenerate windows (`maghrib ≤ fajr`) are safe: no fasting, progress 0, no division by zero. DST: progress uses elapsed millis, verified across the US spring-forward day. |
| Stale athan skipped (5-min grace) | **PROVEN** | 1,000 random (scheduled, now) pairs match `scheduled > 0 && now − scheduled ≤ GRACE_MS`; exact boundary: `GRACE_MS` plays, `GRACE_MS + 1` skips. Early delivery plays by design (alarms are armed ≤ 2 days ahead). |
| Other invariants found while reading | — | `Lang.num()` on forecast strings: every timeline number goes through `Lang.num()` (`PrayerTimelineView` lines 214/238/241/245/248) — property-tested on the exact strings built there. `IslamicEvents.rotationIndex`: cycles every slot, repeats each full cycle, single event always slot 0. `PrayerCalc.toMillis` minute-rounding: see B2. |

## Filed bugs (do not fix silently)

- **B1 — Isha wraps past midnight at |lat| ≥ 48 in summer; ordering breaks, Isha athan silently skipped.**
  Concrete: London 2026-05-23, MWL: Isha local 0.057 < Maghrib 20.94. Also Reykjavik 2026-06-13, Turkey: Maghrib 0.027, Fajr == Isha == 1.46.
  Fix direction (not attempted): clamp/wrap-aware handling — e.g. treat a wrapped Isha as next-day 24 + x in the timeline/`toMillis` path, or a high-latitude fallback that actually triggers when the angle is never reached (check reachability, not just `timeDiff` vs half-night).
- **B2 — `PrayerCalc.toMillis` non-monotone at the 24:00 boundary.**
  Concrete: `toMillis(23.999, 2026-06-15T12:00Z)` = 2026-06-15T00:00Z, *before* `toMillis(23.0)` = 23:00Z. The `m == 60 → h++; h % 24` step drops the day increment. Reachable whenever a real prayer time lands in [23:59:30, 24:00) — the same wrap family as B1 (a time crossing midnight). Fix direction: carry the overflow into the next calendar day.
- **B3 — `WindMath.*` return NaN for NaN input** (`leanAmount`, `swayAmp`, `swaySpeed`, `cloudDriftPxPerFrame`, `leanX`). Unreachable from Open-Meteo JSON; a `Float.isNaN` guard would close it.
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
