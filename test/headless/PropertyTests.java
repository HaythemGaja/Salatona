import com.leo.salah.*;
import android.content.Context;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Intent;
import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.time.chrono.HijrahDate;
import java.time.temporal.ChronoField;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Property tests for Salatona — one per bug ever fixed (sections a–k),
 * plus the batch-2 Lang.t memo, plus the task-4 invariants that are
 * headless-testable. Randomised inputs; each property states its domain.
 *
 * Honesty notes (see also test/headless/INVARIANTS.md):
 * - (a) the Arabic-mode freeze only reproduces on Android API 28, where
 *   Pattern.UNICODE_CHARACTER_CLASS throws. A desktop JVM accepts the flag,
 *   so the fuzz part cannot fail pre-fix code here; the source assertion
 *   (no UNICODE_CHARACTER_CLASS anywhere in Lang.java) is the part that
 *   fails pre-fix. Both are in this file.
 * - (g)/(h) the gear pin and the tick guards live in View classes outside
 *   the headless harness, so they are source assertions (repo root comes
 *   from -Dsalatona.root, set by test/run-headless.py).
 * - (i) AthanScheduler/AthanAlarmReceiver ARE tested here, via the minimal
 *   recording stubs added to test/run-headless.py (AlarmManager,
 *   PendingIntent, Intent, BroadcastReceiver, Build) plus stub
 *   MainActivity/AthanOverlayService classes used only at compile time.
 * - Prayer-time ordering holds only for |lat| <= ~45. The London/Reykjavik
 *   summer counterexamples are documented as filed bugs at the bottom of
 *   this file (assertions on the CURRENT behaviour, to be inverted on fix).
 */
public class PropertyTests {
    private static int checks;
    private static int skipped;
    private static final Random RND = new Random(20261128L);

    private static void check(boolean ok, String name) {
        if (!ok) throw new AssertionError(name);
        checks++;
    }
    private static void note(String s) { System.out.println("  note: " + s); }

    private static String repoRoot() {
        String r = System.getProperty("salatona.root");
        if (r != null) return r;
        return System.getProperty("user.dir");
    }
    private static String readSource(String rel) throws Exception {
        Path p = Paths.get(repoRoot(), rel);
        if (!Files.exists(p)) throw new AssertionError("source not found: " + p);
        return new String(Files.readAllBytes(p), "UTF-8");
    }
    private static boolean hasWesternDigits(String s) {
        for (int i = 0; i < s.length(); i++)
            if (s.charAt(i) >= '0' && s.charAt(i) <= '9') return true;
        return false;
    }
    private static boolean hasEasternDigits(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= '٠' && c <= '٩') || (c >= '۰' && c <= '۹')) return true;
        }
        return false;
    }

    // ---------- fuzz corpus ----------
    private static final String ALPHABET =
            "abcXYZ 0123456789.:/\\-_\n\t" +
            "٠١٢٣٤٥٦٧٨٩۰۱۲۳۴۵۶۷۸۹" +
            "ابتثجحخدرزسشصضطظعغفقكلمنهوي" +
            "🌙🕌⏳☀🌤⛅☁🌧❄💨°·‹›✓●○" +
            ".*+?()[]{}^$|\"'<>!@#%&_=,;~`";
    private static String randString(int maxLen) {
        int n = RND.nextInt(maxLen + 1);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n; i++) {
            char c = ALPHABET.charAt(RND.nextInt(ALPHABET.length()));
            b.append(c);
            // sometimes append a supplementary-plane char (emoji) as a pair
            if (RND.nextInt(40) == 0) b.appendCodePoint(0x1F600 + RND.nextInt(80));
        }
        return b.toString();
    }
    private static String randTime() {
        return String.format(Locale.US, "%02d:%02d", RND.nextInt(24), RND.nextInt(60));
    }

    public static void main(String[] args) throws Exception {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        Locale.setDefault(Locale.US);
        Context c = new Context();
        Prefs p = new Prefs(c);

        // ================= (a) Arabic-mode freeze: t() never throws =================
        p.setLanguage(1); p.setDigits(0); Lang.init(c);
        check(Lang.ar(), "(a) Arabic mode on");
        for (int i = 0; i < 3000; i++) {
            String s = randString(60);
            String out = Lang.t(s); // must not throw
            check(out != null, "(a) t() never returns null for non-null input: [" + s + "]");
        }
        // long input: no catastrophic backtracking in the ~35 patterns
        StringBuilder longS = new StringBuilder();
        for (int i = 0; i < 20000; i++) longS.append((char) ('a' + RND.nextInt(26)));
        long t0 = System.nanoTime();
        String longOut = Lang.t(longS.toString());
        check(longOut != null && System.nanoTime() - t0 < 5_000_000_000L,
                "(a) 20k-char input translates promptly");
        // targeted hostile inputs: every regex metacharacter, lone digits, newlines
        for (String s : new String[]{"(.*)", "a+b?c[d]e{f}g^h$i|j\\k", "٠١٢٣٤٥٦٧٨٩",
                "۱۲۳۴۵", "🌙🌙🌙", "in 99:99", "Suhoor ends in 01:30",
                "line1\nline2", "‹  ›", "‹", "›", "\uD800\uD800", "a\u0301\u0644\u0633\u0644\u0627\u0645"}) {
            String out = Lang.t(s);
            check(out != null, "(a) hostile input never throws/null: [" + s + "]");
        }
        check(Lang.t(null) == null, "(a) contract: t(null) is null (same as num(null))");
        check(Lang.t("").equals(""), "(a) contract: t(\"\") is \"\"");
        // the actual pre-fix cause, as a source assertion (JVM accepts the flag,
        // Android API 28 throws "Unsupported flags: 256" — so only this fails pre-fix)
        String langSrc = readSource("app/java/com/leo/salah/Lang.java");
        check(!langSrc.contains("UNICODE_CHARACTER_CLASS"),
                "(a) no UNICODE_CHARACTER_CLASS flag in Lang.java (API 28 rejects it)");
        check(!langSrc.contains("Pattern.compile") && langSrc.contains("PCACHE"),
                "(a) patterns go through the PCACHE, not per-call compile");
        System.out.println("  (a) Arabic-mode freeze fuzz: 3000 random + hostile + 20k-char inputs");

        // ================= (b) Suhoor/Iftar not shadowed by generic pattern =================
        for (int i = 0; i < 200; i++) {
            String t1 = randTime(), t2 = randTime();
            String suhoor = "🌙 Suhoor ends " + t1 + " · in " + t2;
            String outS = Lang.t(suhoor);
            check(outS.startsWith("🌙 ينتهي السحور"), "(b) Suhoor line keeps its form: " + suhoor + " -> " + outS);
            check(outS.contains("بعد"), "(b) Suhoor line has بعد: " + outS);
            String iftar = "🌙 Iftar " + t1 + " · in " + t2;
            String outI = Lang.t(iftar);
            check(outI.startsWith("🌙 الإفطار"), "(b) Iftar line keeps its form: " + iftar + " -> " + outI);
            check(outI.contains("بعد"), "(b) Iftar line has بعد: " + outI);
            // Eastern-digit inputs must work too (normalised before matching)
            String suhoorE = "🌙 Suhoor ends " + Lang.num(t1) + " · in " + Lang.num(t2);
            check(Lang.t(suhoorE).startsWith("🌙 ينتهي السحور"),
                    "(b) Suhoor line with Eastern digits: " + suhoorE);
        }
        // the generic pattern still works for ordinary countdowns
        for (int i = 0; i < 50; i++) {
            String g = "🕌 " + (RND.nextBoolean() ? "Maghrib" : "Isha") + " in " + randTime();
            String out = Lang.t(g);
            check(out.contains("بعد") && !out.contains("ينتهي") && !out.contains("الإفطار"),
                    "(b) generic countdown unaffected: " + g + " -> " + out);
        }
        System.out.println("  (b) Suhoor/Iftar shadowing: 200 random times each + 50 generic");

        // ================= (c) init() must not reset live rotation =================
        for (int trial = 0; trial < 20; trial++) {
            int lang = 1 + RND.nextInt(2), dig = RND.nextInt(3), rot = new int[]{0, 15, 30, 60}[RND.nextInt(4)];
            p.setLanguage(lang); p.setDigits(dig); p.setRotateLangSecs(rot); Lang.init(c);
            boolean before = Lang.ar();
            Lang.flipDisplay();
            boolean flipped = Lang.ar();
            Lang.init(c); // unchanged settings
            check(Lang.ar() == flipped, "(c) re-init keeps rotated language (trial " + trial + ")");
            // changing exactly one setting must reset to the base language
            p.setLanguage(lang == 1 ? 2 : 1); Lang.init(c);
            check(Lang.ar() == (lang != 1), "(c) language change still resets (trial " + trial + ")");
            p.setLanguage(lang); Lang.init(c);
            check(Lang.ar() == (lang == 1), "(c) language change back resets (trial " + trial + ")");
            // digits change also resets (it is a language-related setting)
            Lang.flipDisplay();
            p.setDigits(dig == 1 ? 2 : 1); Lang.init(c);
            check(Lang.ar() == (lang == 1), "(c) digits change resets (trial " + trial + ")");
            p.setDigits(dig); Lang.init(c);
            check(Lang.ar() == (lang == 1), "(c) digits change back resets (trial " + trial + ")");
            check(before == (lang == 1), "(c) sanity: base language (trial " + trial + ")");
        }
        // flip cadence survives a no-change re-init (timer not re-armed)
        p.setLanguage(1); p.setDigits(0); p.setRotateLangSecs(1); Lang.init(c);
        try { Thread.sleep(600); } catch (InterruptedException ignored) {}
        Lang.init(c);
        try { Thread.sleep(600); } catch (InterruptedException ignored) {}
        check(Lang.maybeFlip(), "(c) re-init keeps the original flip schedule");
        System.out.println("  (c) init() rotation preservation: 20 random pref combos + timer");

        // ================= (d) forecast temps/details follow digit mode =================
        for (int i = 0; i < 300; i++) {
            int temp = -30 + RND.nextInt(80), feels = -30 + RND.nextInt(80);
            int wind = RND.nextInt(150), hum = RND.nextInt(101);
            float precip = RND.nextFloat() * 25;
            // exactly the strings PrayerTimelineView builds (it is a View, so
            // the headless equivalent is the same Lang.num() call on them)
            String[] parts = {
                    temp + "°",
                    "≈" + feels + "°",
                    String.valueOf(wind),
                    String.valueOf(hum) + "%",
                    (precip < 10 ? String.format(Locale.US, "%.1f", precip)
                                 : String.valueOf(Math.round(precip))) + "mm",
                    "☀ " + temp + "°C · Clear",
            };
            for (int mode = 0; mode < 3; mode++) {
                p.setLanguage(1); p.setDigits(mode); Lang.init(c); // Arabic, digits follow/pinned
                boolean eastern = Lang.eastern();
                for (String s : parts) {
                    String out = Lang.num(s);
                    if (eastern) check(!hasWesternDigits(out) && (hasEasternDigits(out) == hasWesternDigits(s)),
                            "(d) Arabic-mode forecast uses Eastern digits: " + s + " -> " + out);
                    else check(!hasEasternDigits(out),
                            "(d) Western-pinned forecast has no Eastern digits: " + s + " -> " + out);
                }
                // the full weather line translates with Eastern temperature
                String w = Lang.t("☀ " + temp + "°C · Clear");
                if (eastern) check(!hasWesternDigits(w), "(d) weather line Eastern digits: " + w);
            }
            p.setLanguage(2); p.setDigits(0); Lang.init(c); // English
            for (String s : parts) {
                String out = Lang.num(s);
                check(!hasEasternDigits(out), "(d) English-mode forecast uses Western digits: " + s + " -> " + out);
            }
        }
        System.out.println("  (d) forecast digit mode: 300 random forecasts x digit modes");

        // ================= (e) event line cycling =================
        for (int count = 1; count <= 8; count++) {
            for (int i = 0; i < 200; i++) {
                long now = (RND.nextLong() & Long.MAX_VALUE) % 10_000_000L;
                int idx = IslamicEvents.rotationIndex(now, count);
                check(idx >= 0 && idx < count, "(e) rotation index in range");
                check(IslamicEvents.rotationIndex(now + 4000L * count, count) == idx,
                        "(e) rotation repeats every full cycle");
                check(IslamicEvents.rotationIndex(now + 4000L, count) == (idx + 1) % count,
                        "(e) rotation advances one slot per 4 s");
            }
            // a full cycle visits every slot exactly once
            Set<Integer> seen = new HashSet<>();
            for (int k = 0; k < count; k++) seen.add(IslamicEvents.rotationIndex(k * 4000L, count));
            check(seen.size() == count, "(e) full cycle visits every event (count=" + count + ")");
        }
        for (int off = -2; off <= 2; off++) {
            p.setHijriOffset(off);
            List<IslamicEvents.Upcoming> up = IslamicEvents.upcoming(c);
            check(up.size() == IslamicEvents.NAMES.length, "(e) all events upcoming (offset " + off + ")");
            Set<String> names = new HashSet<>();
            Set<Long> days = new HashSet<>();
            for (int i = 0; i < up.size(); i++) {
                check(up.get(i).daysLeft >= 0, "(e) upcoming never past (offset " + off + ")");
                check(names.add(up.get(i).name), "(e) no duplicate event names (offset " + off + ")");
                check(days.add(up.get(i).daysLeft), "(e) no duplicate daysLeft (offset " + off + ")");
                if (i > 0) check(up.get(i).daysLeft >= up.get(i - 1).daysLeft,
                        "(e) upcoming sorted by daysLeft (offset " + off + ")");
            }
            check(up.get(0).name.equals(IslamicEvents.next(c).name),
                    "(e) rotation starts at next() (offset " + off + ")");
        }
        p.setHijriOffset(0);
        System.out.println("  (e) event cycling: rotationIndex fuzz + upcoming() over offsets -2..2");

        // ================= (f) wind bounded by wind speed =================
        for (int i = 0; i < 5000; i++) {
            float speed = RND.nextFloat() * 200; // 0..200 km/h
            if (RND.nextInt(10) == 0) speed = -RND.nextFloat() * 50; // negative (bad sensor)
            if (RND.nextInt(20) == 0) speed = 1000 + RND.nextFloat() * 9000; // storm extreme
            float drift = WindMath.cloudDriftPxPerFrame(speed);
            check(drift >= 0.15f && drift <= 2.5f, "(f) cloud drift bounded [0.15,2.5]: " + speed + " -> " + drift);
            float streak = WindMath.windStreakPxPerFrame(speed);
            check(Math.abs(streak - (6f + Math.max(0f, speed) * 0.45f)) < 1e-4,
                    "(f) streak is exactly the linear-in-speed formula: " + speed + " -> " + streak);
            float lean = WindMath.leanAmount(speed);
            check(lean >= 0f && lean <= 1f, "(f) leanAmount in [0,1]: " + speed + " -> " + lean);
            float lx = WindMath.leanX(speed, RND.nextFloat() * 360f);
            check(lx >= -1f && lx <= 1f, "(f) leanX in [-1,1]: " + speed + " -> " + lx);
            float swayS = WindMath.swaySpeed(speed);
            check(swayS >= 0.05f && swayS <= 0.27f + 1e-6, "(f) swaySpeed in [0.05,0.27]: " + speed + " -> " + swayS);
            float swayA = WindMath.swayAmp(speed);
            check(swayA >= 0f && swayA <= 0.67f + 1e-6, "(f) swayAmp in [0,0.67]: " + speed + " -> " + swayA);
        }
        // monotonicity: more wind never means less drift/streak/lean/sway
        float prevD = -1, prevS = -1, prevL = -1;
        for (float speed = 0; speed <= 200; speed += 0.5f) {
            float d = WindMath.cloudDriftPxPerFrame(speed);
            float s = WindMath.windStreakPxPerFrame(speed);
            float l = WindMath.leanAmount(speed);
            check(d >= prevD && s >= prevS && l >= prevL, "(f) wind outputs monotone in speed");
            prevD = d; prevS = s; prevL = l;
        }
        check(WindMath.cloudDriftPxPerFrame(0) == 0.15f, "(f) calm drift is the 0.15 floor");
        check(WindMath.cloudDriftPxPerFrame(10) < 1.0f, "(f) 10 km/h drift under 1 px/frame");
        System.out.println("  (f) wind bounds: 5000 random speeds + monotone sweep 0..200 km/h");

        // ================= (g) gear pinned LEFT in both moods =================
        String mainSrc = readSource("app/java/com/leo/salah/MainActivity.java");
        int gearAt = mainSrc.indexOf("gear = ");
        check(gearAt >= 0, "(g) gear setup found in MainActivity");
        String gearBlock = mainSrc.substring(gearAt, Math.min(mainSrc.length(), gearAt + 800));
        check(gearBlock.contains("Gravity.TOP | Gravity.LEFT"),
                "(g) gear pinned Gravity.TOP | Gravity.LEFT: " + gearBlock.replace("\n", " "));
        check(!gearBlock.contains("Gravity.RIGHT"),
                "(g) gear block never uses Gravity.RIGHT in either mood");
        check(mainSrc.contains("pinned top-left in both moods"),
                "(g) pinning intent documented in source");
        System.out.println("  (g) gear pin: source assertion on MainActivity (View class, not headless-runnable)");

        // ================= (h) tick sections guarded =================
        String dashSrc = readSource("app/java/com/leo/salah/DashboardView.java");
        int tickAt = dashSrc.indexOf("public void tick()");
        check(tickAt >= 0, "(h) tick() found in DashboardView");
        String tickBody = dashSrc.substring(tickAt, dashSrc.indexOf("Enrich the existing Ramadan card", tickAt));
        int guards = 0, idx = 0;
        while ((idx = tickBody.indexOf("catch (Exception ignored)", idx)) >= 0) { guards++; idx++; }
        check(guards >= 7, "(h) tick() has per-section guards, found " + guards);
        for (String section : new String[]{"clockView.setText", "updateEventLine", "updateFridayCard",
                "updateWeather", "updatePhase", "countdownView.setText", "refreshDay"}) {
            check(tickBody.contains(section), "(h) tick() still covers section: " + section);
        }
        // headless-executable equivalent of "one bad line must not freeze the rest":
        // the per-second inputs (clock, countdown, event, weather strings) all
        // translate without throwing — see (a) — and maybeFlip never throws.
        for (int i = 0; i < 200; i++) Lang.maybeFlip();
        System.out.println("  (h) tick guards: " + guards + " per-section try/catch in tick() (source assertion; View not headless-runnable)");

        // ================= (i) stale athan skipped + scheduler arms future only =================
        long nowMs = System.currentTimeMillis();
        for (int i = 0; i < 1000; i++) {
            long sched = nowMs + (RND.nextLong() % (30L * 24 * 3600_000L));
            long at = nowMs + (RND.nextLong() % (30L * 24 * 3600_000L));
            boolean expect = sched > 0 && (at - sched) <= AthanTiming.GRACE_MS;
            // (overflow-safe formulation of the same rule, for the realistic domain)
            check(AthanTiming.shouldPlayAthan(sched, at) == expect,
                    "(i) shouldPlayAthan matches the grace rule: sched=" + sched + " at=" + at);
        }
        check(AthanTiming.shouldPlayAthan(nowMs, nowMs + AthanTiming.GRACE_MS), "(i) exactly at grace plays");
        check(!AthanTiming.shouldPlayAthan(nowMs, nowMs + AthanTiming.GRACE_MS + 1), "(i) 1 ms past grace skips");
        check(AthanTiming.shouldPlayAthan(nowMs, nowMs - 365L * 24 * 3600_000L),
                "(i) early delivery plays by design (alarms are armed at most 2 days ahead, so unbounded-early is unreachable)");
        check(!AthanTiming.shouldPlayAthan(0, nowMs) && !AthanTiming.shouldPlayAthan(-5, nowMs),
                "(i) unknown/missing schedule never plays");
        // --- scheduler: only future alarms, via recording AlarmManager stub ---
        Context.testAlarmManager = new AlarmManager();
        AlarmManager.armedTimes.clear(); AlarmManager.armedIntents.clear();
        Context.startedServices.clear();
        long before = System.currentTimeMillis();
        AthanScheduler.scheduleAll(c);
        check(!AlarmManager.armedTimes.isEmpty(), "(i) scheduler arms at least one alarm");
        check(AlarmManager.armedTimes.size() >= 5 && AlarmManager.armedTimes.size() <= 11,
                "(i) scheduler arms 5..11 alarms (today remainder + tomorrow + maybe Taraweeh): " + AlarmManager.armedTimes.size());
        int schedulerArmed = AlarmManager.armedTimes.size();
        long prev = Long.MIN_VALUE;
        for (long when : AlarmManager.armedTimes) {
            check(when > before + 30_000, "(i) every armed alarm is >30 s in the future: " + when + " vs " + before);
            check(when > prev, "(i) armed alarms in increasing order");
            prev = when;
        }
        // every armed intent carries its scheduled time for the stale guard
        for (PendingIntent pi : AlarmManager.armedIntents) {
            check(pi.getIntent().getLongExtra("when", -1) > before + 30_000,
                    "(i) armed intent carries a future 'when' extra");
        }
        // --- receiver: stale delivery skipped, fresh delivery plays ---
        AlarmManager.armedTimes.clear();
        Context.startedServices.clear();
        Intent stale = new Intent(c, AthanAlarmReceiver.class);
        stale.putExtra("prayer", 3); stale.putExtra("pre", false);
        stale.putExtra("when", System.currentTimeMillis() - 10 * 60_000L);
        new AthanAlarmReceiver().onReceive(c, stale);
        check(Context.startedServices.isEmpty(), "(i) receiver skips a 10-min-stale athan");
        Intent fresh = new Intent(c, AthanAlarmReceiver.class);
        fresh.putExtra("prayer", 3); fresh.putExtra("pre", false);
        fresh.putExtra("when", System.currentTimeMillis());
        new AthanAlarmReceiver().onReceive(c, fresh);
        check(Context.startedServices.size() == 1, "(i) receiver plays an on-time athan");
        // missing 'when' (pre-v2.3 alarms): derived from today's prayer time —
        // only assert when a prayer is provably stale, else skip honestly
        double[] todayT = PrayerCalc.timesFor(c, Calendar.getInstance().get(Calendar.YEAR),
                Calendar.getInstance().get(Calendar.MONTH) + 1,
                Calendar.getInstance().get(Calendar.DAY_OF_MONTH));
        Calendar cal = Calendar.getInstance();
        int staleIdx = -1;
        for (int pi = 0; pi < 5; pi++) {
            long ms = PrayerCalc.toMillis(todayT[PrayerCalc.TIME_IDX[pi]], cal);
            if (ms < System.currentTimeMillis() - AthanTiming.GRACE_MS) staleIdx = pi;
        }
        if (staleIdx >= 0) {
            Context.startedServices.clear();
            Intent legacy = new Intent(c, AthanAlarmReceiver.class);
            legacy.putExtra("prayer", staleIdx); legacy.putExtra("pre", false);
            new AthanAlarmReceiver().onReceive(c, legacy);
            check(Context.startedServices.isEmpty(),
                    "(i) receiver derives a stale time for legacy alarms and skips it");
        } else { skipped++; note("(i) legacy deriveWhen case skipped: no prayer is stale yet today"); }
        System.out.println("  (i) stale athan: 1000 random grace pairs + scheduler (" + schedulerArmed + " alarms) + receiver stale/fresh");

        // ================= (j) DST / timezone: sane ordering =================
        int[] tune = new int[7];
        Object[][] cities = {{40.7, -74.0, "America/New_York"}, {32.9, 13.18, "Africa/Tripoli"},
                {-33.9, 151.2, "Australia/Sydney"}, {22.57, 88.36, "Asia/Kolkata"},
                {21.42, 39.82, "Asia/Riyadh"}, {35.7, 139.7, "Asia/Tokyo"},
                {30.0, 31.2, "Africa/Cairo"}, {25.2, 55.3, "Asia/Dubai"}};
        for (Object[] city : cities) {
            for (int trial = 0; trial < 60; trial++) {
                int y = 2026 + RND.nextInt(2), m = 1 + RND.nextInt(12), d = 1 + RND.nextInt(28);
                int method = RND.nextInt(14), asr = RND.nextInt(2);
                int dst = RND.nextInt(3);
                double[] utc = PrayerTimes.getTimes(y, m, d, (Double) city[0], (Double) city[1], 0, method, asr, tune);
                double[] loc = PrayerCalc.toLocal(utc, y, m, d, dst, ZoneId.of((String) city[2]));
                for (int i = 0; i < 6; i++) check(Double.isFinite(loc[i]), "(j) finite local time");
                for (int i = 0; i < 5; i++)
                    check(loc[i] < loc[i + 1], "(j) ordered: " + city[2] + " " + y + "-" + m + "-" + d
                            + " m" + method + " asr" + asr + " dst" + dst + " loc=" + Arrays.toString(loc));
            }
        }
        // random latitudes inside the proven domain |lat| <= 45, fixed-offset zones
        for (int trial = 0; trial < 400; trial++) {
            double lat = -45 + RND.nextDouble() * 90, lng = -180 + RND.nextDouble() * 360;
            int y = 2026 + RND.nextInt(2), m = 1 + RND.nextInt(12), d = 1 + RND.nextInt(28);
            int method = RND.nextInt(14), asr = RND.nextInt(2);
            ZoneId zone = ZoneId.ofOffset("UTC", ZoneOffset.ofHours((int) Math.round(lng / 15.0)));
            double[] utc = PrayerTimes.getTimes(y, m, d, lat, lng, 0, method, asr, tune);
            double[] loc = PrayerCalc.toLocal(utc, y, m, d, Daylight.AUTO, zone);
            for (int i = 0; i < 5; i++)
                check(loc[i] < loc[i + 1], "(j) ordered random |lat|<=45: lat=" + lat + " lng=" + lng
                        + " " + y + "-" + m + "-" + d + " m" + method + " loc=" + Arrays.toString(loc));
        }
        // DST transition days themselves, all methods (matched cities, |lat| <= 45)
        for (Object[] city : cities) {
            for (int y : new int[]{2026, 2027}) for (int m = 1; m <= 12; m++) for (int d : new int[]{1, 8, 15, 22, 28}) {
                for (int method = 0; method < 14; method++) {
                    double[] utc = PrayerTimes.getTimes(y, m, d, (Double) city[0], (Double) city[1], 0, method, 0, tune);
                    double[] loc = PrayerCalc.toLocal(utc, y, m, d, Daylight.AUTO, ZoneId.of((String) city[2]));
                    for (int i = 0; i < 5; i++)
                        check(loc[i] < loc[i + 1], "(j) ordered on transition sweep: " + city[2] + " " + y + "-" + m + "-" + d + " m" + method);
                }
            }
        }
        // Tripoli, the user's city: full-year exhaustive, all methods — zero violations
        int tripoliDays = 0;
        for (int m = 1; m <= 12; m++) for (int d = 1; d <= 28; d++) {
            tripoliDays++;
            for (int method = 0; method < 14; method++) {
                double[] utc = PrayerTimes.getTimes(2026, m, d, 32.9003, 13.1858, 0, method, 0, tune);
                double[] loc = PrayerCalc.toLocal(utc, 2026, m, d, Daylight.AUTO, ZoneId.of("Africa/Tripoli"));
                for (int i = 0; i < 5; i++) check(loc[i] < loc[i + 1],
                        "(j) Tripoli ordered 2026-" + m + "-" + d + " m" + method);
            }
        }
        System.out.println("  (j) DST/timezone: 8 matched cities x random + 400 random |lat|<=45 + transition sweep + Tripoli full year (" + tripoliDays + " days x 14 methods)");

        // ================= (k) Hijri offset + Ramadan window =================
        for (int trial = 0; trial < 500; trial++) {
            long fajr = (RND.nextLong() & Long.MAX_VALUE) % 2_000_000_000_000L;
            long len = 3600_000L + (RND.nextLong() & Long.MAX_VALUE) % (20L * 3600_000L);
            long maghrib = fajr + len;
            long now = fajr - 3600_000L + (RND.nextLong() & Long.MAX_VALUE) % (len + 2 * 3600_000L);
            check(RamadanWindow.isFasting(now, fajr, maghrib) == (now >= fajr && now < maghrib),
                    "(k) isFasting matches its definition");
            int prog = RamadanWindow.progress(now, fajr, maghrib);
            check(prog >= 0 && prog <= 1000, "(k) progress in [0,1000]");
            if (now <= fajr) check(prog == 0, "(k) progress 0 at/before Fajr");
            if (now >= maghrib) check(prog == 1000, "(k) progress 1000 at/after Maghrib");
            if (now > fajr && now < maghrib) check(prog > 0 && prog < 1000, "(k) progress partial mid-fast");
        }
        // progress is monotone in `now` across a fast
        {
            long fajr = 1_000_000L, maghrib = fajr + 12 * 3600_000L;
            int prevProg = -1;
            for (long now = fajr; now <= maghrib; now += 600_000L) {
                int pr = RamadanWindow.progress(now, fajr, maghrib);
                check(pr >= prevProg, "(k) progress monotone");
                prevProg = pr;
            }
            check(RamadanWindow.progress(fajr + 6 * 3600_000L, fajr, maghrib) == 500, "(k) halfway is 500");
        }
        // degenerate windows never divide by zero and never claim fasting
        check(!RamadanWindow.isFasting(2000L, 1000L, 1000L) && RamadanWindow.progress(2000L, 1000L, 1000L) == 0,
                "(k) degenerate window (fajr==maghrib) is safe and consistent");
        check(!RamadanWindow.isFasting(2000L, 3000L, 1000L) && RamadanWindow.progress(2000L, 3000L, 1000L) == 0,
                "(k) degenerate window (maghrib<fajr) is safe and consistent");
        // Ramadan boundaries, Hijri years 1447..1449, all offsets
        for (int hy = 1447; hy <= 1449; hy++) {
            LocalDate r1 = LocalDate.from(HijrahDate.of(hy, 9, 1));
            int len = HijrahDate.of(hy, 9, 1).lengthOfMonth();
            LocalDate last = r1.plusDays(len - 1);
            for (int off = -2; off <= 2; off++) {
                check(RamadanWindow.tomorrowIsRamadan(r1.minusDays(1), off)
                                == (HijrahDate.from(r1.plusDays(off)).get(ChronoField.MONTH_OF_YEAR) == 9),
                        "(k) pre-Ramadan boundary hy" + hy + " off" + off);
                check(RamadanWindow.tomorrowIsRamadan(last.minusDays(1), off)
                                == (HijrahDate.from(last.plusDays(off)).get(ChronoField.MONTH_OF_YEAR) == 9),
                        "(k) last-Ramadan-day boundary hy" + hy + " off" + off);
                check(RamadanWindow.tomorrowIsRamadan(last, off)
                                == (HijrahDate.from(last.plusDays(1 + off)).get(ChronoField.MONTH_OF_YEAR) == 9),
                        "(k) Eid boundary hy" + hy + " off" + off);
                // offset shifts the lookup day, nothing else
                check(RamadanWindow.tomorrowIsRamadan(r1.minusDays(1), off)
                                == RamadanWindow.tomorrowIsRamadan(r1.minusDays(1).plusDays(off), 0),
                        "(k) offset equivalence hy" + hy + " off" + off);
            }
        }
        // random dates: tomorrowIsRamadan agrees with a direct Hijrah lookup
        for (int i = 0; i < 500; i++) {
            LocalDate d = LocalDate.of(2025, 1, 1).plusDays(RND.nextInt(1500));
            int off = -2 + RND.nextInt(5);
            boolean expect = HijrahDate.from(d.plusDays(1L + off)).get(ChronoField.MONTH_OF_YEAR) == 9;
            check(RamadanWindow.tomorrowIsRamadan(d, off) == expect,
                    "(k) tomorrowIsRamadan agrees with HijrahDate: " + d + " off" + off);
        }
        System.out.println("  (k) Hijri/Ramadan: 500 random windows + monotone + boundaries hy1447-1449 x offsets + 500 random dates");

        // ================= batch-2 memo: memoised == fresh across state changes =================
        String[] memoStrings = {"🕌 Maghrib in 00:59", "🌙 Suhoor ends 04:12 · in 01:05",
                "🌙 Iftar 05:30 · in 02:15", "☀ 31°C · Clear", "Fajr", "Settings",
                "⏳ Dhuhr began 01:05 ago", "🌙 Ramadan · in 142 days", "in 38 days",
                "Qibla is 123° clockwise from North\nFace East", "Language", "Athan for Fajr"};
        for (int trial = 0; trial < 30; trial++) {
            // random Arabic-mode state, translate, flip twice, translate again
            int dig = RND.nextInt(3);
            p.setLanguage(1); p.setDigits(dig); p.setRotateLangSecs(30); Lang.init(c);
            Map<String, String> first = new HashMap<>();
            for (String s : memoStrings) first.put(s, Lang.t(s));
            Lang.flipDisplay(); // English
            for (String s : memoStrings) {
                String en = Lang.t(s);
                check(!hasEasternDigits(en) || dig == 1,
                        "(memo) English flip has no stale Eastern digits (pinned digits excepted): " + s + " -> " + en);
            }
            Lang.flipDisplay(); // back to Arabic
            for (String s : memoStrings)
                check(Lang.t(s).equals(first.get(s)), "(memo) flip-twice identity: " + s);
            // digit-mode change via init must invalidate the memo
            p.setDigits(dig == 2 ? 1 : 2); Lang.init(c);
            for (String s : memoStrings) {
                String out = Lang.t(s);
                if (Lang.eastern()) check(!hasWesternDigits(out),
                        "(memo) digit change invalidates memo (Eastern now): " + s + " -> " + out);
                else check(!hasEasternDigits(out),
                        "(memo) digit change invalidates memo (Western now): " + s + " -> " + out);
            }
            p.setDigits(dig); Lang.init(c);
            for (String s : memoStrings)
                check(Lang.t(s).equals(first.get(s)), "(memo) digits restored identity: " + s);
            // fuzz strings through the same flip cycle
            for (int i = 0; i < 100; i++) {
                String s = randString(40);
                p.setLanguage(1); p.setDigits(0); Lang.init(c);
                String a1 = Lang.t(s);
                Lang.flipDisplay(); String e = Lang.t(s);
                Lang.flipDisplay(); String a2 = Lang.t(s);
                check(a1.equals(a2), "(memo) fuzz flip-twice identity: [" + s + "]");
                check(!hasEasternDigits(e), "(memo) fuzz English flip has no Eastern digits: [" + s + "] -> [" + e + "]");
            }
        }
        System.out.println("  (memo) batch-2 memo: 30 trials x 12 strings + 100 fuzz strings per trial, flip + digit-change invalidation");

        // ================= task-4 invariants (headless-testable) =================
        // next() always returns a future time — now sampled across today
        p.setLanguage(2); p.setDigits(0); Lang.init(c);
        Calendar todayCal = Calendar.getInstance();
        todayCal.set(Calendar.HOUR_OF_DAY, 0); todayCal.set(Calendar.MINUTE, 0);
        todayCal.set(Calendar.SECOND, 0); todayCal.set(Calendar.MILLISECOND, 0);
        long dayStart = todayCal.getTimeInMillis();
        for (int i = 0; i < 2000; i++) {
            long now = dayStart + (long) (RND.nextDouble() * 24 * 3600_000L);
            PrayerCalc.NextPrayer np = PrayerCalc.next(c, now);
            check(np.atMillis > now, "(inv) next() returns a future time: now=" + Instant.ofEpochMilli(now)
                    + " at=" + Instant.ofEpochMilli(np.atMillis));
        }
        // flipDisplay() twice is the identity, over all pref states
        for (int lang : new int[]{0, 1, 2}) for (int dig : new int[]{0, 1, 2}) for (int rot : new int[]{0, 15, 30, 60}) {
            p.setLanguage(lang); p.setDigits(dig); p.setRotateLangSecs(rot); Lang.init(c);
            boolean a0 = Lang.ar(), e0 = Lang.eastern();
            Lang.flipDisplay(); Lang.flipDisplay();
            check(Lang.ar() == a0 && Lang.eastern() == e0, "(inv) flipDisplay twice is identity");
        }
        // Lang.num() idempotent within a fixed digit mode; round-trip across modes
        String digitSoup = "0123456789٠١٢٣٤٥٦٧٨٩۰۱۲۳۴۵۶۷۸۹";
        for (int trial = 0; trial < 300; trial++) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 20; i++) sb.append(digitSoup.charAt(RND.nextInt(digitSoup.length())));
            String s = sb.toString();
            for (int dig : new int[]{0, 1, 2}) {
                p.setLanguage(1); p.setDigits(dig); Lang.init(c);
                String once = Lang.num(s);
                check(Lang.num(once).equals(once), "(inv) num() idempotent");
            }
            p.setDigits(1); Lang.init(c); String east = Lang.num(s);
            p.setDigits(2); Lang.init(c); String west = Lang.num(east);
            p.setDigits(1); Lang.init(c);
            check(Lang.num(west).equals(east), "(inv) num() Eastern->Western->Eastern round-trip");
        }
        // IslamicEvents.upcoming() sorted, no duplicates (today + offsets)
        for (int off = -2; off <= 2; off++) {
            p.setHijriOffset(off);
            List<IslamicEvents.Upcoming> up = IslamicEvents.upcoming(c);
            Set<String> seen = new HashSet<>();
            for (int i = 0; i < up.size(); i++) {
                check(seen.add(up.get(i).name), "(inv) upcoming() no duplicate names");
                if (i > 0) check(up.get(i).daysLeft >= up.get(i - 1).daysLeft, "(inv) upcoming() sorted");
            }
        }
        p.setHijriOffset(0);
        System.out.println("  (inv) next() future x2000, flip identity x36 states, num() idempotence/round-trip x300, upcoming() sorted/dedup");

        // ================= FILED BUGS (current behaviour, asserted to document it) ============
        // These assert the BUGGY behaviour found by the sweeps. If the bug is
        // fixed, invert the assertion. See test/headless/INVARIANTS.md.
        // B1: Isha wraps past midnight in high-latitude summer — ordering breaks.
        {
            int[] tuneB = new int[7];
            double[] utc = PrayerTimes.getTimes(2026, 5, 23, 51.5, -0.12, 0, PrayerTimes.MWL, 0, tuneB);
            double[] loc = PrayerCalc.toLocal(utc, 2026, 5, 23, Daylight.AUTO, ZoneId.of("Europe/London"));
            check(!(loc[4] < loc[5]), "BUG-B1 documents: London 2026-05-23 MWL Isha (" + loc[5] + ") wraps before Maghrib (" + loc[4] + ")");
            // the wrapped Isha maps onto 00:03 the SAME calendar day — ~21 h early —
            // so the timeline, next-prayer and scheduler all treat Isha as already past
            Calendar londonDay = Calendar.getInstance(TimeZone.getTimeZone("Europe/London"));
            londonDay.set(2026, Calendar.MAY, 23, 12, 0, 0); londonDay.set(Calendar.MILLISECOND, 0);
            check(PrayerCalc.toMillis(loc[5], londonDay) < PrayerCalc.toMillis(loc[4], londonDay),
                    "BUG-B1 documents: toMillis puts wrapped Isha before Maghrib on the same day");
        }
        // B2: toMillis() is not monotone at the 24:00 boundary (23:59:30+ wraps to 00:00 same day).
        {
            Calendar calB = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
            calB.set(2026, 5, 15, 12, 0, 0); calB.set(Calendar.MILLISECOND, 0);
            check(PrayerCalc.toMillis(23.999, calB) < PrayerCalc.toMillis(23.0, calB),
                    "BUG-B2 documents: toMillis(23.999) lands before toMillis(23.0)");
        }
        // B3: WindMath is unbounded/NaN for NaN input (unreachable from Open-Meteo JSON,
        // which has no NaN literal — but the pure function does not defend it).
        check(Float.isNaN(WindMath.leanAmount(Float.NaN)), "BUG-B3 documents: leanAmount(NaN) is NaN, not in [0,1]");
        check(Float.isNaN(WindMath.cloudDriftPxPerFrame(Float.NaN)), "BUG-B3 documents: cloudDrift(NaN) is NaN");
        // B4: AthanTiming overflows for absurd long values (scheduled=MAX, now=-1).
        check(AthanTiming.shouldPlayAthan(Long.MAX_VALUE, -1L), "BUG-B4 documents: shouldPlayAthan overflows for Long.MAX_VALUE/-1");
        // B5: PrayerCalc.next() uses the wall-clock day, not the day of its `now`
        // argument — a `now` 2 days ahead gets a past "next" prayer. Callers always
        // pass current time, so this is out-of-domain, documented not fixed.
        {
            long farFuture = dayStart + 2 * 24 * 3600_000L + 3600_000L;
            PrayerCalc.NextPrayer np = PrayerCalc.next(c, farFuture);
            check(np.atMillis <= farFuture, "BUG-B5 documents: next() with now=+2d returns a past time");
        }
        System.out.println("  (filed bugs) B1-B5 documented as assertions on current behaviour");

        System.out.println(checks + " property checks passed (" + skipped + " skipped)");
    }
}
