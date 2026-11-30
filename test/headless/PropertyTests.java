import com.leo.salah.*;
import android.content.Context;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Intent;
import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.*;
import java.time.chrono.HijrahDate;
import java.time.temporal.ChronoField;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Property tests for Salatona — one per bug ever fixed (sections a–q),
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
 * - Prayer-time ordering now holds globally (v2.7 fixed B1/B2): the
 *   (j2) section sweeps a lat/lon grid, full-year London/Reykjavik/Oslo/
 *   Tromso and the poles, and pins Tripoli (+ 6 in-domain cities,
 *   incl. Bloomington, the user's city) byte-identical to the v2.6
 *   baseline by SHA-256. B1/B2 are asserted as FIXED at the bottom of
 *   this file; B3-B6 remain filed bugs (assertions on current behaviour).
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

        // ================= (f) wind: one linear scale, strictly monotone =================
        // v2.8 revision (Haythem's correction of the v2.8 deadbands): a single
        // shared factor windFactor = speed/100 over 0..100 km/h drives every
        // element — no flat zones, so 3 km/h is strictly slower than 6, 6 than
        // 8, 9, 10, 11, 20, 40, 100. 0 km/h is still; 6 km/h stays slow
        // (cloud drift 0.15 px/frame, ~1 px/s); 100 km/h is capped.
        // Sway *frequency* is the one deliberate exception: sqrt of the
        // factor (see WindMath) — still strictly increasing, but the rhythm
        // stays alive in a breeze instead of freezing to a ~55 s period.
        for (int i = 0; i < 5000; i++) {
            float speed = RND.nextFloat() * 200; // 0..200 km/h
            if (RND.nextInt(10) == 0) speed = -RND.nextFloat() * 50; // negative (bad sensor)
            if (RND.nextInt(20) == 0) speed = 1000 + RND.nextFloat() * 9000; // storm extreme
            float f = WindMath.windFactor(speed);
            check(f >= 0f && f <= 1f, "(f) windFactor in [0,1]: " + speed + " -> " + f);
            check(Math.abs(f - Math.max(0f, Math.min(1f, speed / 100f))) < 1e-6,
                    "(f) windFactor is exactly speed/100 clamped: " + speed + " -> " + f);
            float drift = WindMath.cloudDriftPxPerFrame(speed);
            check(drift >= 0f && drift <= 2.5f, "(f) cloud drift bounded [0,2.5]: " + speed + " -> " + drift);
            check(Math.abs(drift - 2.5f * f) < 1e-6,
                    "(f) drift is exactly 2.5*factor: " + speed + " -> " + drift);
            float streak = WindMath.windStreakPxPerFrame(speed);
            check(Math.abs(streak - 20f * f) < 1e-6,
                    "(f) streak is exactly 20*factor: " + speed + " -> " + streak);
            float fog = WindMath.fogDriftPxPerFrame(speed);
            check(Math.abs(fog - 0.5f * drift) < 1e-6,
                    "(f) fog drift is half the cloud drift: " + speed + " -> " + fog);
            float lean = WindMath.leanAmount(speed);
            check(lean >= 0f && lean <= 1f, "(f) leanAmount in [0,1]: " + speed + " -> " + lean);
            check(Math.abs(lean - f) < 1e-6, "(f) leanAmount is the factor: " + speed + " -> " + lean);
            float lx = WindMath.leanX(speed, RND.nextFloat() * 360f);
            check(lx >= -1f && lx <= 1f, "(f) leanX in [-1,1]: " + speed + " -> " + lx);
            float swayS = WindMath.swaySpeed(speed);
            check(swayS >= 0f && swayS <= 0.27f + 1e-6, "(f) swaySpeed in [0,0.27]: " + speed + " -> " + swayS);
            check(Math.abs(swayS - 0.27f * (float) Math.sqrt(f)) < 1e-6,
                    "(f) swaySpeed is 0.27*sqrt(factor): " + speed + " -> " + swayS);
            float swayA = WindMath.swayAmp(speed);
            check(swayA >= 0f && swayA <= 0.67f + 1e-6, "(f) swayAmp in [0,0.67]: " + speed + " -> " + swayA);
            check(Math.abs(swayA - lean * 0.67f) < 1e-6, "(f) swayAmp is lean*0.67: " + speed + " -> " + swayA);
            // rain/snow drift with a fixed east wind (from 270 = blows east):
            // strictly increasing in speed, 0 at calm, signed by direction.
            float rain = WindMath.rainDriftPxPerFrame(speed, 270f, 20f);
            check(Math.abs(rain - lean * 20f * 0.8f) < 1e-4,
                    "(f) rain drift is leanX*fall*0.8: " + speed + " -> " + rain);
            float snow = WindMath.snowDriftPxPerFrame(speed, 270f);
            check(Math.abs(snow - 14f * lean) < 1e-6,
                    "(f) snow drift is 14*leanX: " + speed + " -> " + snow);
            check(Math.abs(WindMath.rainDriftPxPerFrame(speed, 0f, 20f)) < 1e-6,
                    "(f) north wind: rain falls vertical: " + speed);
            check(Math.abs(WindMath.snowDriftPxPerFrame(speed, 0f)) < 1e-6,
                    "(f) north wind: snow falls vertical: " + speed);
        }
        // strict monotonicity on the speed ladder: every step must move
        // strictly faster — 3 < 6 < 8 < 9 < 10 < 11 < 20 < 40 < 100.
        {
            float[] ladder = {3f, 6f, 8f, 9f, 10f, 11f, 20f, 40f, 100f};
            for (int i = 1; i < ladder.length; i++) {
                float lo = ladder[i - 1], hi = ladder[i];
                check(WindMath.cloudDriftPxPerFrame(hi) > WindMath.cloudDriftPxPerFrame(lo),
                        "(f) cloud drift strictly increases: " + lo + " -> " + hi);
                check(WindMath.windStreakPxPerFrame(hi) > WindMath.windStreakPxPerFrame(lo),
                        "(f) wind streaks strictly increase: " + lo + " -> " + hi);
                check(WindMath.fogDriftPxPerFrame(hi) > WindMath.fogDriftPxPerFrame(lo),
                        "(f) fog drift strictly increases: " + lo + " -> " + hi);
                check(WindMath.leanAmount(hi) > WindMath.leanAmount(lo),
                        "(f) lean strictly increases: " + lo + " -> " + hi);
                check(WindMath.swayAmp(hi) > WindMath.swayAmp(lo),
                        "(f) sway amplitude strictly increases: " + lo + " -> " + hi);
                check(WindMath.swaySpeed(hi) > WindMath.swaySpeed(lo),
                        "(f) sway speed strictly increases: " + lo + " -> " + hi);
                check(WindMath.rainDriftPxPerFrame(hi, 270f, 20f) > WindMath.rainDriftPxPerFrame(lo, 270f, 20f),
                        "(f) rain drift strictly increases: " + lo + " -> " + hi);
                check(WindMath.snowDriftPxPerFrame(hi, 270f) > WindMath.snowDriftPxPerFrame(lo, 270f),
                        "(f) snow drift strictly increases: " + lo + " -> " + hi);
            }
        }
        // monotonicity sweep: more wind never means less movement
        float prevD = -1, prevS = -1, prevL = -1;
        for (float speed = 0; speed <= 200; speed += 0.5f) {
            float d = WindMath.cloudDriftPxPerFrame(speed);
            float s = WindMath.windStreakPxPerFrame(speed);
            float l = WindMath.leanAmount(speed);
            check(d >= prevD && s >= prevS && l >= prevL, "(f) wind outputs monotone in speed");
            prevD = d; prevS = s; prevL = l;
        }
        // calm is still; 6 km/h is slow in absolute terms; 100 km/h is capped
        check(WindMath.windFactor(0) == 0f, "(f) calm factor is 0");
        check(WindMath.cloudDriftPxPerFrame(0) == 0f, "(f) calm clouds are still");
        check(WindMath.windStreakPxPerFrame(0) == 0f, "(f) calm streaks are still");
        check(WindMath.leanAmount(0) == 0f, "(f) calm lean is 0");
        check(WindMath.swayAmp(0) == 0f, "(f) calm sway amplitude is 0");
        check(WindMath.swaySpeed(0) == 0f, "(f) calm sway speed is 0");
        check(WindMath.rainDriftPxPerFrame(0, 270f, 20f) == 0f, "(f) calm rain falls vertical");
        check(WindMath.snowDriftPxPerFrame(0, 270f) == 0f, "(f) calm snow falls vertical");
        check(Math.abs(WindMath.cloudDriftPxPerFrame(6) - 0.15f) < 1e-6, "(f) 6 km/h drift 0.15 px/frame (~1 px/s)");
        check(WindMath.cloudDriftPxPerFrame(6) < 0.2f, "(f) 6 km/h drift under 0.2 px/frame");
        check(Math.abs(WindMath.windStreakPxPerFrame(6) - 1.2f) < 1e-6, "(f) 6 km/h streaks 1.2 px/frame");
        check(Math.abs(WindMath.leanAmount(6) - 0.06f) < 1e-6, "(f) 6 km/h lean 0.06");
        check(Math.abs(WindMath.swayAmp(6) - 0.0402f) < 1e-4, "(f) 6 km/h sway amp 0.04");
        check(WindMath.swaySpeed(6) > 0.05f && WindMath.swaySpeed(6) < 0.08f,
                "(f) 6 km/h sway period ~13 s (sqrt curve): " + WindMath.swaySpeed(6));
        check(WindMath.cloudDriftPxPerFrame(10) < 1.0f, "(f) 10 km/h drift under 1 px/frame");
        check(Math.abs(WindMath.cloudDriftPxPerFrame(20) - 0.5f) < 1e-6, "(f) 20 km/h drift 0.5 px/frame");
        check(Math.abs(WindMath.windStreakPxPerFrame(20) - 4f) < 1e-6, "(f) 20 km/h streaks 4 px/frame");
        check(Math.abs(WindMath.leanAmount(20) - 0.2f) < 1e-6, "(f) 20 km/h lean 0.2");
        check(Math.abs(WindMath.swayAmp(20) - 0.134f) < 1e-4, "(f) 20 km/h sway amp 0.134");
        check(Math.abs(WindMath.cloudDriftPxPerFrame(40) - 1.0f) < 1e-6, "(f) 40 km/h drift 1.0 px/frame");
        check(Math.abs(WindMath.windStreakPxPerFrame(40) - 8f) < 1e-6, "(f) 40 km/h streaks 8 px/frame");
        check(Math.abs(WindMath.leanAmount(40) - 0.4f) < 1e-6, "(f) 40 km/h lean 0.4");
        check(Math.abs(WindMath.swayAmp(40) - 0.268f) < 1e-4, "(f) 40 km/h sway amp 0.268");
        check(Math.abs(WindMath.swaySpeed(40) - 0.27f * (float) Math.sqrt(0.4f)) < 1e-6,
                "(f) 40 km/h sway speed is 0.27*sqrt(0.4)");
        check(WindMath.cloudDriftPxPerFrame(100) == 2.5f, "(f) 100 km/h drift caps at 2.5 px/frame");
        check(WindMath.windStreakPxPerFrame(100) == 20f, "(f) 100 km/h streaks cap at 20 px/frame");
        check(WindMath.leanAmount(100) == 1f, "(f) 100 km/h lean is full");
        check(WindMath.swayAmp(100) == 0.67f, "(f) 100 km/h sway amp is full 0.67");
        check(WindMath.swaySpeed(100) == 0.27f, "(f) 100 km/h sway is the ~3.3 s storm");
        check(WindMath.cloudDriftPxPerFrame(200) == 2.5f, "(f) 200 km/h drift still caps at 2.5");
        check(WindMath.windFactor(-5f) == 0f, "(f) negative speed clamps to 0");
        // fog offset (review N1/N2): accumulated, not frame*drift — a wind
        // change moves the band by one frame's new drift, never a teleport;
        // the step is NaN-safe at zero width.
        for (int i = 0; i < 1000; i++) {
            float width = 100f + RND.nextFloat() * 3820f; // 100..3920 px
            float period = Math.max(1f, width * 0.2f);
            float d1 = WindMath.fogDriftPxPerFrame(RND.nextFloat() * 100f);
            float d2 = WindMath.fogDriftPxPerFrame(RND.nextFloat() * 100f);
            float off = RND.nextFloat() * period;
            for (int f = 0; f < 200; f++) off = WindMath.advanceFogOffset(off, d1, width);
            float before = off;
            off = WindMath.advanceFogOffset(off, d2, width);
            // the step across the wind change is exactly one frame of the
            // NEW drift (mod the wrap) — the old frame*drift formula would
            // have jumped by ~frame*(d2-d1) instead.
            float step = off - before;
            if (step < 0f) step += period;
            check(Math.abs(step - d2) < 1e-3,
                    "(f) fog step across wind change is one frame of new drift: " + before + " -> " + off + " (d2 " + d2 + ")");
            check(off >= 0f && off < period && Float.isFinite(off),
                    "(f) fog offset stays finite in [0, period): " + off + " / " + period);
        }
        // long crawl at storm drift never escapes the wrap, even across a resize
        {
            float off = 0f;
            for (int f = 0; f < 10000; f++) off = WindMath.advanceFogOffset(off, 1.25f, 1920f);
            check(off >= 0f && off < 384f, "(f) fog offset wraps over 10000 storm frames: " + off);
            off = WindMath.advanceFogOffset(off, 1.25f, 3840f); // screen grew: still in range
            check(off >= 0f && off < 768f, "(f) fog offset survives a resize: " + off);
        }
        // N2: zero / negative width can never produce NaN; a non-finite
        // drift leaves the offset untouched instead of poisoning it.
        check(Float.isFinite(WindMath.advanceFogOffset(0f, 0.5f, 0f)),
                "(f) fog offset at zero width is finite");
        check(WindMath.advanceFogOffset(0f, 0.5f, 0f) == 0.5f,
                "(f) fog offset at zero width advances by the drift (period floored at 1)");
        check(Float.isFinite(WindMath.advanceFogOffset(10f, 0.5f, -100f)),
                "(f) fog offset at negative width is finite");
        check(WindMath.advanceFogOffset(10f, Float.NaN, 1920f) == 10f,
                "(f) NaN drift leaves the fog offset untouched");
        check(Float.isFinite(WindMath.advanceFogOffset(Float.NaN, 0.5f, 1920f)),
                "(f) NaN offset resets to a finite value");
        // the view really uses the helper (source assertion): no absolute
        // frame*drift recomputation left in drawFog.
        String skySrcFog = readSource("app/java/com/leo/salah/SkyView.java");
        check(skySrcFog.contains("advanceFogOffset(fogOffset, drift, w)"),
                "(f) SkyView.drawFog advances the accumulated fog offset");
        check(!skySrcFog.contains("frame * drift"),
                "(f) no frame*drift recomputation left in SkyView");
        System.out.println("  (f) wind: one linear scale — 5000 random speeds + strict ladder 3..100 + sweep + 0/6/20/40/100 pins");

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
        // random latitudes, fixed-offset zones (subset of the (j2) global grid)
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

        // ================= (j2) global ordering (B1 fix, v2.7) =================
        // Headline cases: Isha lands after Maghrib, on the next calendar day.
        {
            double[] utc = PrayerTimes.getTimes(2026, 5, 23, 51.5, -0.12, 0, PrayerTimes.MWL, 0, tune);
            double[] loc = PrayerCalc.toLocal(utc, 2026, 5, 23, Daylight.AUTO, ZoneId.of("Europe/London"));
            check(loc[4] < loc[5], "(j2) London 2026-05-23 MWL Isha after Maghrib");
            check(Math.abs(loc[5] - 24.057) < 0.01, "(j2) London Isha is 24.057 (00:03 next day), got " + loc[5]);
            double[] utc21 = PrayerTimes.getTimes(2026, 6, 21, 51.5, -0.12, 0, PrayerTimes.MWL, 0, tune);
            double[] loc21 = PrayerCalc.toLocal(utc21, 2026, 6, 21, Daylight.AUTO, ZoneId.of("Europe/London"));
            for (int i = 0; i < 5; i++) check(loc21[i] < loc21[i + 1], "(j2) London 2026-06-21 ordered");
            check(Math.abs(loc21[0] - loc21[5]) > 1, "(j2) London solstice Fajr != Isha (no clamp collapse)");
            double[] utcR = PrayerTimes.getTimes(2026, 6, 13, 64.1466, -21.9426, 0, PrayerTimes.TURKEY, 0, tune);
            double[] locR = PrayerCalc.toLocal(utcR, 2026, 6, 13, Daylight.AUTO, ZoneId.of("Atlantic/Reykjavik"));
            for (int i = 0; i < 5; i++) check(locR[i] < locR[i + 1], "(j2) Reykjavik 2026-06-13 Turkey ordered");
            Calendar londonDay = Calendar.getInstance(TimeZone.getTimeZone("Europe/London"));
            londonDay.set(2026, Calendar.MAY, 23, 12, 0, 0); londonDay.set(Calendar.MILLISECOND, 0);
            check(PrayerCalc.toMillis(loc[5], londonDay) > PrayerCalc.toMillis(loc[4], londonDay),
                    "(j2) toMillis puts London Isha after Maghrib");
        }
        // toMillis is monotone across the 24:00 boundary (B2 fix)
        {
            Calendar calB = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
            calB.set(2026, 5, 15, 12, 0, 0); calB.set(Calendar.MILLISECOND, 0);
            check(PrayerCalc.toMillis(23.999, calB) > PrayerCalc.toMillis(23.0, calB), "(j2) B2 fixed: toMillis monotone at 24:00");
            check(PrayerCalc.toMillis(23.999, calB) == PrayerCalc.toMillis(24.0, calB), "(j2) B2 fixed: 23.999 == 24.0 (next-day 00:00)");
            check(PrayerCalc.toMillis(-0.5, calB) == PrayerCalc.toMillis(23.5, calB) - 24 * 3600_000L, "(j2) negative hour is previous day 23:30");
            long prevMs = Long.MIN_VALUE;
            for (int k = -60; k <= 1500; k++) {
                long ms = PrayerCalc.toMillis(k / 60.0, calB);
                check(ms > prevMs, "(j2) toMillis strictly increasing at k=" + k);
                prevMs = ms;
            }
            check(PrayerCalc.formatTime(24.057).equals("12:03 AM"), "(j2) formatTime(24.057) is 12:03 AM, got " + PrayerCalc.formatTime(24.057));
            check(PrayerCalc.formatTime(-0.5).equals("11:30 PM"), "(j2) formatTime(-0.5) is 11:30 PM, got " + PrayerCalc.formatTime(-0.5));
        }
        // Full-year x all methods for the high-latitude cities
        // (before the fix: London 676, Reykjavik 1951, Oslo 1557, Tromso 2932 violating combos)
        Object[][] hiCities = {{51.5, -0.12, "Europe/London"}, {64.1466, -21.9426, "Atlantic/Reykjavik"},
                {59.9139, 10.7522, "Europe/Oslo"}, {69.6492, 18.9560, "Europe/Oslo"}};
        LocalDate d0 = LocalDate.of(2026, 1, 1);
        for (Object[] city : hiCities) {
            for (int doy = 0; doy < 365; doy++) {
                LocalDate d = d0.plusDays(doy);
                for (int method = 0; method < 14; method++) {
                    double[] utc = PrayerTimes.getTimes(d.getYear(), d.getMonthValue(), d.getDayOfMonth(),
                            (Double) city[0], (Double) city[1], 0, method, 0, tune);
                    double[] loc = PrayerCalc.toLocal(utc, d.getYear(), d.getMonthValue(), d.getDayOfMonth(),
                            Daylight.AUTO, ZoneId.of((String) city[2]));
                    for (int i = 0; i < 5; i++)
                        check(loc[i] < loc[i + 1], "(j2) ordered " + city[2] + " doy=" + (doy + 1) + " m" + method);
                }
            }
        }
        // Global grid: lat -80..80 step 5, lon -180..180 step 30, solstices/equinoxes, all methods
        // (before the fix: 4788/24024 violating combos)
        int[][] gridDates = {{2026, 3, 20}, {2026, 6, 21}, {2026, 9, 22}, {2026, 12, 21}};
        for (int lat = -80; lat <= 80; lat += 5) {
            for (int lon = -180; lon <= 180; lon += 30) {
                ZoneId zone = ZoneId.ofOffset("UTC", ZoneOffset.ofHours((int) Math.round(lon / 15.0)));
                for (int[] dm : gridDates) {
                    for (int method = 0; method < 14; method++) {
                        double[] utc = PrayerTimes.getTimes(dm[0], dm[1], dm[2], lat, lon, 0, method, 0, tune);
                        double[] loc = PrayerCalc.toLocal(utc, dm[0], dm[1], dm[2], Daylight.AUTO, zone);
                        for (int i = 0; i < 7; i++) check(Double.isFinite(loc[i]), "(j2) finite grid lat=" + lat + " lon=" + lon);
                        for (int i = 0; i < 5; i++)
                            check(loc[i] < loc[i + 1], "(j2) ordered grid lat=" + lat + " lon=" + lon + " " + dm[0] + "-" + dm[1] + "-" + dm[2] + " m" + method);
                    }
                }
            }
        }
        // Poles: even +/-90 at both solstices order (synthetic-day fallback)
        for (double lat : new double[]{85, -85, 89, -89, 90, -90}) {
            for (int[] dm : new int[][]{{2026, 6, 21}, {2026, 12, 21}}) {
                for (int method = 0; method < 14; method++) {
                    double[] utc = PrayerTimes.getTimes(dm[0], dm[1], dm[2], lat, 0, 0, method, 0, tune);
                    double[] loc = PrayerCalc.toLocal(utc, dm[0], dm[1], dm[2], Daylight.AUTO, ZoneOffset.ofHours(0));
                    for (int i = 0; i < 5; i++)
                        check(loc[i] < loc[i + 1], "(j2) ordered pole lat=" + lat + " " + dm[0] + "-" + dm[1] + "-" + dm[2] + " m" + method);
                }
            }
        }
        // Tripoli (+ 6 other in-domain cities, incl. Bloomington) byte-identical
        // to the v2.6 baseline: regenerate the canonical full-year x 14-method
        // dump and compare SHA-256. NOTE (review N4): Sydney's hash is a
        // no-change pin, not a correctness pin — it bakes in the B6 DST bug, so
        // if B6 is ever fixed only Sydney's hash changes.
        {
            String[] names = {"Tripoli", "NewYork", "Mecca", "Jakarta", "Sydney", "CapeTown", "Bloomington"};
            double[][] lls = {{32.9003, 13.1858}, {40.7128, -74.0060}, {21.4225, 39.8262},
                    {-6.2088, 106.8456}, {-33.8688, 151.2093}, {-33.9249, 18.4241},
                    {39.1653, -86.5264}};
            String[] zones = {"Africa/Tripoli", "America/New_York", "Asia/Riyadh", "Asia/Jakarta",
                    "Australia/Sydney", "Africa/Johannesburg", "America/Indiana/Indianapolis"};
            String[] hashes = {"5637d8e44bce29d784f437f5fb7d8db7ff69d2de123b3136f8d2c5b0cd5859d1",
                    "9a0b53b7361ffa506949478e26a7c52015e550463d02518b8910eb06643ddee2",
                    "b38244c90c2c3369eb13aa86f6c8bffa85e7ec98aa099f6df2e0ca732c1184ee",
                    "5f018197ec656c0fe72f1d7c798117edf52cd127b939c088f7b33afbf799df46",
                    "fbe282a8eb963e1c54661de1cfde317811b25b4ab51ace1c3198c7f314c00dd4",
                    "cc8ad881dec393053c986886632ba0956ca0d4eff44bd37afae0825e6217c765",
                    "84e5229c7d13b79b60bd22beac3918910a83c3a6476214e1797c7a1e4a5dcf54"};
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (int ci = 0; ci < names.length; ci++) {
                StringBuilder sb = new StringBuilder();
                for (int doy = 0; doy < 365; doy++) {
                    LocalDate d = d0.plusDays(doy);
                    for (int method = 0; method < 14; method++) {
                        double[] utc = PrayerTimes.getTimes(d.getYear(), d.getMonthValue(), d.getDayOfMonth(),
                                lls[ci][0], lls[ci][1], 0, method, 0, tune);
                        double[] loc = PrayerCalc.toLocal(utc, d.getYear(), d.getMonthValue(), d.getDayOfMonth(),
                                Daylight.AUTO, ZoneId.of(zones[ci]));
                        sb.append(String.format(Locale.US, "%03d %02d %.6f %.6f %.6f %.6f %.6f %.6f%n",
                                doy + 1, method, loc[0], loc[1], loc[2], loc[3], loc[4], loc[5]));
                    }
                }
                byte[] digest = md.digest(sb.toString().getBytes("UTF-8"));
                StringBuilder hex = new StringBuilder();
                for (byte b : digest) hex.append(String.format("%02x", b));
                check(hex.toString().equals(hashes[ci]),
                        "(j2) " + names[ci] + " times byte-identical to v2.6 baseline");
            }
        }
        System.out.println("  (j2) global ordering: London/Reykjavik/Oslo/Tromso full-year x 14 methods + grid + poles + 7-city baseline hashes");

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

        // ================= (w) weather follows the city =================
        // (w1) the request URL carries exactly the stored coordinates
        for (int trial = 0; trial < 200; trial++) {
            double lat = -90 + RND.nextDouble() * 180, lng = -180 + RND.nextDouble() * 360;
            String url = Weather.requestUrl(lat, lng);
            check(url.contains("latitude=" + String.format(Locale.US, "%.4f", lat)), "(w) request URL has the latitude");
            check(url.contains("longitude=" + String.format(Locale.US, "%.4f", lng)), "(w) request URL has the longitude");
        }
        // (w2) prayer times and weather read the SAME stored coordinates, and
        // changing the city changes the weather request (and the displayed name)
        {
            Context ctxW = new Context();
            Prefs prefsW = new Prefs(ctxW);
            prefsW.setCity("Tripoli", "Libya", 32.9003, 13.1858);
            String urlTripoli = Weather.requestUrl(prefsW.lat(), prefsW.lng());
            check(urlTripoli.contains("latitude=32.9003") && urlTripoli.contains("longitude=13.1858"),
                    "(w) Tripoli request URL matches stored coords");
            double[] utcTripoli = PrayerTimes.getTimes(2026, 6, 15, prefsW.lat(), prefsW.lng(), 0, PrayerTimes.MWL, 0, tune);
            double[] locTripoli = PrayerCalc.toLocal(utcTripoli, 2026, 6, 15, Daylight.AUTO, ZoneId.of("Africa/Tripoli"));
            for (int i = 0; i < 5; i++) check(locTripoli[i] < locTripoli[i + 1], "(w) Tripoli times ordered for the same coords");
            prefsW.setCity("London", "United Kingdom", 51.5074, -0.1278);
            String urlLondon = Weather.requestUrl(prefsW.lat(), prefsW.lng());
            check(!urlLondon.equals(urlTripoli), "(w) changing city changes the weather request");
            check(urlLondon.contains("latitude=51.5074") && urlLondon.contains("longitude=-0.1278"),
                    "(w) London request URL matches the new stored coords");
            check(prefsW.cityName().equals("London"), "(w) displayed city name follows the same setCity");
        }
        // (w3) the cache decision: fresh + same coords -> usable; a city
        // change invalidates even a fresh cache; stale invalidates even
        // for the same coords
        {
            long now = 1_800_000_000_000L, maxAge = 30 * 60 * 1000L;
            check(Weather.cacheValid(now - 1000, now, maxAge, 32.9003, 13.1858, 32.9003, 13.1858),
                    "(w) fresh same-city cache is valid");
            check(!Weather.cacheValid(now - 1000, now, maxAge, 32.9003, 13.1858, 51.5074, -0.1278),
                    "(w) fresh cache for the OLD city is invalid after a city change");
            check(!Weather.cacheValid(now - maxAge, now, maxAge, 32.9003, 13.1858, 32.9003, 13.1858),
                    "(w) stale same-city cache is invalid");
            check(Weather.cacheValid(now - maxAge + 1, now, maxAge, 32.9003, 13.1858, 32.9003, 13.1858),
                    "(w) cache 1 ms before expiry is still valid");
            check(!Weather.cacheValid(now - 1000, now, maxAge, 32.9003, 13.1858, 32.9003 + 0.001, 13.1858),
                    "(w) coords 0.001 deg off are a different city");
            check(Weather.cacheValid(now - 1000, now, maxAge, 32.9003, 13.1858, 32.9003 + 0.00001, 13.1858),
                    "(w) coords within rounding tolerance still match");
            check(!Weather.cacheValid(now - 1000, now, 3 * 3600 * 1000L, 32.9003, 13.1858, 51.5074, -0.1278),
                    "(w) hourly cache also invalid after a city change");
            for (int trial = 0; trial < 300; trial++) {
                double lat = -90 + RND.nextDouble() * 180, lng = -180 + RND.nextDouble() * 360;
                double lat2 = lat + (RND.nextBoolean() ? 0 : (RND.nextDouble() - 0.5) * 2);
                double lng2 = lng + (RND.nextBoolean() ? 0 : (RND.nextDouble() - 0.5) * 2);
                boolean expect = Math.abs(lat - lat2) < 1e-4 && Math.abs(lng - lng2) < 1e-4;
                check(Weather.cacheValid(now - 1000, now, maxAge, lat, lng, lat2, lng2) == expect,
                        "(w) cacheValid matches its definition on random coords");
            }
        }
        System.out.println("  (w) weather follows the city: request URL + cache invalidation on city change");

        // ================= (m) v2.8: dismissing the athan notification must NOT stop the athan =================
        // (m1) the contract, as a truth table over all 32 input combinations:
        // the notification is kept after the athan only when the athan itself
        // played to the end, it was not a pre-reminder, it was not a gentle
        // reminder, it was not dismissed, and the keep setting is on.
        check(!AthanNotifPolicy.dismissStopsAthan(), "(m) dismissing the athan notification never stops the athan");
        check(AthanNotifPolicy.foregroundNotifOngoing(), "(m) the foreground athan notification is ongoing (not swipeable)");
        for (int mask = 0; mask < 32; mask++) {
            boolean audio = (mask & 1) != 0, pre = (mask & 2) != 0, kindNull = (mask & 4) != 0,
                    dismissed = (mask & 8) != 0, keep = (mask & 16) != 0;
            boolean expect = audio && !pre && kindNull && !dismissed && keep;
            check(AthanNotifPolicy.keepNotifAfterAthan(audio, pre, kindNull ? null : "gentle",
                    dismissed, keep) == expect,
                    "(m) keepNotif truth table mask=" + mask + " audio=" + audio + " pre=" + pre
                    + " kindNull=" + kindNull + " dismissed=" + dismissed + " keep=" + keep);
        }
        // (m2) the new strings exist in the dictionary (Arabic mode on)
        p.setLanguage(1); p.setDigits(0); Lang.init(c);
        check(Lang.t("Stop athan").equals("إيقاف الأذان"), "(m) 'Stop athan' translates to Arabic");
        check(Lang.t("No media to pause — stop it in the player app").equals("لا توجد وسائط لإيقافها — أوقفها من تطبيق المشغّل"),
                "(m) 'No media to pause' toast translates to Arabic");
        check(Lang.t("Tap Stop athan to stop").equals("اضغط «إيقاف الأذان» للإيقاف"),
                "(m) foreground notification text points at the Stop action, in Arabic");
        p.setLanguage(0); Lang.init(c);
        // (m3) source assertions: the service builds the foreground
        // notification ongoing with an explicit "Stop athan" action, and the
        // Dismiss action exists only in the kept-notification branch.
        String overlaySrc = readSource("app/java/com/leo/salah/AthanOverlayService.java");
        check(overlaySrc.contains("setOngoing(true)"), "(m) foreground athan notification is setOngoing(true)");
        check(overlaySrc.contains("Lang.t(\"Stop athan\")"), "(m) foreground notification has a 'Stop athan' action");
        check(overlaySrc.contains("buildMediaNotif(this, title, text, true)"), "(m) buildNotif builds the foreground kind");
        check(overlaySrc.contains("buildMediaNotif(this,") && overlaySrc.contains(", false)"),
                "(m) finishAll rebuilds the kept notification as the plain kind");
        int dismissRefs = 0, dIdx = 0;
        while ((dIdx = overlaySrc.indexOf("ACTION_DISMISS", dIdx)) >= 0) { dismissRefs++; dIdx++; }
        check(dismissRefs == 1, "(m) ACTION_DISMISS appears exactly once in the service (kept branch only), found " + dismissRefs);
        check(overlaySrc.contains("AthanNotifPolicy.keepNotifAfterAthan("),
                "(m) finishAll decides the kept notification through AthanNotifPolicy");
        check(overlaySrc.contains("Lang.t(\"No media to pause — stop it in the player app\")"),
                "(m) overlay button says so when nothing is pausable");
        check(overlaySrc.contains("Lang.t(pre ? \"Prayer begins shortly\" : \"Tap Stop athan to stop\")"),
                "(m) foreground notification text points at the Stop action, not the removed Dismiss");
        check(!overlaySrc.contains("Tap Dismiss on screen to stop"),
                "(m) old 'Tap Dismiss on screen to stop' text is gone");
        int fgResets = 0, fIdx = 0;
        while ((fIdx = overlaySrc.indexOf("foregroundNotif = false;", fIdx)) >= 0) { fgResets++; fIdx++; }
        check(fgResets == 2, "(m) foregroundNotif reset in both finishAll and onDestroy, found " + fgResets);
        String receiverSrc = readSource("app/java/com/leo/salah/AthanNotifReceiver.java");
        check(receiverSrc.contains("AthanOverlayService.hasAutoPaused()"),
                "(m) receiver toast is suppressed when the athan already auto-paused media");
        check(receiverSrc.contains("Lang.t(\"No media to pause — stop it in the player app\")"),
                "(m) receiver says so when nothing is pausable");
        System.out.println("  (m) dismiss-vs-stop: 32-combo truth table + ongoing/Stop-action source assertions + new strings");

        // ================= (n) v2.8: per-prayer pre-reminder minutes =================
        // (n1) Prefs: default follows global; per-prayer override wins; 0
        // turns it off for that prayer even when the global is on; -1
        // follows the global again.
        {
            Context ctxN = new Context();
            Prefs pn = new Prefs(ctxN);
            pn.setPreMin(0);
            for (int i = 0; i < 5; i++) {
                check(pn.preMin(i) == -1, "(n) per-prayer reminder defaults to follow-global");
                check(pn.effectivePreMin(i) == 0, "(n) effective reminder defaults to the global 0");
            }
            pn.setPreMin(10);
            for (int i = 0; i < 5; i++) check(pn.effectivePreMin(i) == 10, "(n) global 10 applies to every prayer by default");
            pn.setPreMin(0, 5);
            check(pn.effectivePreMin(0) == 5, "(n) Fajr override 5 wins over global 10");
            check(pn.effectivePreMin(1) == 10, "(n) Dhuhr still follows the global 10");
            pn.setPreMin(1, 0);
            check(pn.effectivePreMin(1) == 0, "(n) Dhuhr 0 turns the reminder off despite global 10");
            pn.setPreMin(0, -1);
            check(pn.effectivePreMin(0) == 10, "(n) Fajr -1 follows the global again");
            // option index round-trip for every stored value
            for (int stored : new int[]{-1, 0, 5, 10, 15, 30})
                check(Prefs.preMinStored(Prefs.preMinOpt(stored)) == stored, "(n) preMin opt round-trip for " + stored);
            check(Prefs.preMinStored(99) == 30, "(n) preMinStored clamps out-of-range to 30");
            check(Prefs.preMinOpt(7) == 0, "(n) preMinOpt of an unknown stored value falls back to global");
        }
        // (n2) scheduler: a per-prayer 10-min Fajr reminder arms a pre-alarm
        // at Fajr minus 10 min while the global is 0 — and no other prayer
        // gets one.
        {
            p.setPreMin(0);
            for (int i = 0; i < 5; i++) p.setPreMin(i, -1);
            p.setPreMin(0, 10);
            Context.testAlarmManager = new AlarmManager();
            AlarmManager.armedTimes.clear(); AlarmManager.armedIntents.clear();
            AthanScheduler.scheduleAll(c);
            Calendar today = Calendar.getInstance();
            Calendar tomorrow = Calendar.getInstance();
            tomorrow.add(Calendar.DAY_OF_MONTH, 1);
            long[] fajr = new long[2];
            Calendar[] days = {today, tomorrow};
            for (int d = 0; d < 2; d++) {
                double[] t = PrayerCalc.timesFor(c, days[d].get(Calendar.YEAR),
                        days[d].get(Calendar.MONTH) + 1, days[d].get(Calendar.DAY_OF_MONTH));
                fajr[d] = PrayerCalc.toMillis(t[PrayerCalc.TIME_IDX[0]], days[d]);
            }
            int preCount = 0;
            for (PendingIntent pi : AlarmManager.armedIntents) {
                Intent in = pi.getIntent();
                if (in.getBooleanExtra("pre", false)) {
                    preCount++;
                    check(in.getIntExtra("prayer", -1) == 0, "(n) the only pre-alarm is Fajr's");
                    long when = in.getLongExtra("when", -1);
                    check(when + 10 * 60_000L == fajr[0] || when + 10 * 60_000L == fajr[1],
                            "(n) Fajr pre-alarm is exactly Fajr minus 10 min: when=" + when);
                }
            }
            check(preCount >= 1 && preCount <= 2, "(n) Fajr pre-alarm armed for today remainder + tomorrow: " + preCount);
            p.setPreMin(0, -1); // restore: follow global again
        }
        // (n3) the per-prayer row exists in Settings (source assertions —
        // SettingsActivity needs the Android UI, so it is not headless-runnable)
        String settingsSrc = readSource("app/java/com/leo/salah/SettingsActivity.java");
        check(settingsSrc.contains("choiceRow(\"Remind before athan\", Prefs.PRAYER_PREMIN_OPTS"),
                "(n) per-prayer detail page has a 'Remind before athan' row");
        check(settingsSrc.contains("Prefs.preMinOpt(p.preMin(prayer))")
                && settingsSrc.contains("Prefs.preMinStored(v)"),
                "(n) per-prayer row reads/writes through the preMin opt helpers");
        check(settingsSrc.contains("PRAYER_PREMIN_OPTS[Prefs.preMinOpt(p.preMin(i))]"),
                "(n) per-prayer status line shows the reminder");
        check(readSource("app/java/com/leo/salah/AthanScheduler.java").contains("p.effectivePreMin(i)"),
                "(n) scheduler uses the effective (per-prayer) reminder");
        check(readSource("app/java/com/leo/salah/AthanOverlayService.java").contains("effectivePreMin(prayerIdx)"),
                "(n) overlay 'begins in X minutes' uses the effective reminder");
        System.out.println("  (n) per-prayer reminder: Prefs defaults/overrides + scheduler arms Fajr-10min only + Settings rows");

        // ================= (o) v2.8: language section says what it does =================
        // The old labels fought: "Rotate language" flipped the dashboard
        // regardless of the Language choice, "Follow language" (numbers) and
        // "Follow TV" (clock) used the same word for different things.
        // The new labels name the interaction, and one note explains it.
        {
            p.setLanguage(1); p.setDigits(0); Lang.init(c);
            check(Lang.t("Alternate languages").equals("تبديل اللغات"), "(o) 'Alternate languages' translates to Arabic");
            check(Lang.t("Follow the language on screen").equals("حسب اللغة على الشاشة"), "(o) 'Follow the language on screen' translates to Arabic");
            check(Lang.t("Follow TV clock").equals("حسب ساعة التلفاز"), "(o) 'Follow TV clock' translates to Arabic");
            check(Lang.t("Same as global uses the main Athan voice selection and the global reminder.").equals("«نفس الإعداد العام» يستخدم صوت الأذان الرئيسي والتذكير العام."),
                    "(o) per-prayer 'Same as global' note translates to Arabic");
            check(Lang.t("Language is the starting language. When Alternate languages is on, the main screen and screen saver switch between Arabic and English every few seconds, starting from the Language above — and Numbers set to Follow the language on screen switch too. Turn it Off to stay in one language.").startsWith("اللغة هي لغة البداية"),
                    "(o) language interaction note translates to Arabic");
            p.setLanguage(0); Lang.init(c);
        }
        check(settingsSrc.contains("choiceRow(\"Alternate languages\""),
                "(o) language section uses 'Alternate languages'");
        check(!settingsSrc.contains("\"Rotate language\""),
                "(o) old 'Rotate language' label is gone");
        check(!settingsSrc.contains("\"Follow language\""),
                "(o) old ambiguous 'Follow language' option is gone");
        check(settingsSrc.contains("\"Follow TV clock\""),
                "(o) clock row says 'Follow TV clock', distinct from Language's 'Follow TV'");
        check(settingsSrc.contains("starting from the Language above"),
                "(o) the note explains that alternation starts from the Language choice");
        check(readSource("app/java/com/leo/salah/Lang.java").contains("put(\"Alternate languages\""),
                "(o) dictionary has the new 'Alternate languages' entry");
        // review catch: every single-literal note() in Settings must have a
        // dictionary entry, or it renders in English in Arabic mode. The
        // two v2.8 notes were missing; two pre-existing ones were too.
        {
            String langDictSrc = readSource("app/java/com/leo/salah/Lang.java");
            int noteCount = 0, nPos = 0;
            while ((nPos = settingsSrc.indexOf("note(\"", nPos)) >= 0) {
                int s = nPos + 6, e = s;
                StringBuilder lit = new StringBuilder();
                while (e < settingsSrc.length()) {
                    char ch = settingsSrc.charAt(e);
                    if (ch == '\\' && e + 1 < settingsSrc.length()) { lit.append(ch); lit.append(settingsSrc.charAt(e + 1)); e += 2; continue; }
                    if (ch == '"') break;
                    lit.append(ch); e++;
                }
                if (e < settingsSrc.length() && settingsSrc.charAt(e) == '"'
                        && e + 1 < settingsSrc.length() && settingsSrc.charAt(e + 1) == ')') {
                    noteCount++;
                    check(langDictSrc.contains("put(\"" + lit.toString() + "\","),
                            "(o) note has a dictionary entry: " + lit.toString().substring(0, Math.min(40, lit.length())));
                }
                nPos = e + 1;
            }
            check(noteCount == 9, "(o) single-literal note() calls counted: " + noteCount);
        }
        System.out.println("  (o) language section: renamed labels translate + old labels gone + interaction note");

        // ================= (p) v2.8: Settings stays LTR in Arabic =================
        // Source assertions — SettingsActivity needs the Android UI, so it
        // is not headless-runnable. The dashboard must keep flipping: only
        // Settings is forced LTR.
        check(!settingsSrc.contains("Lang.rtl()"),
                "(p) no Lang.rtl() left anywhere in SettingsActivity");
        check(settingsSrc.contains("getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_LTR)"),
                "(p) Settings decor view is forced LTR in onCreate");
        check(settingsSrc.contains("root.setLayoutDirection(View.LAYOUT_DIRECTION_LTR)"),
                "(p) Settings root is forced LTR in onCreate");
        check(settingsSrc.contains("int towardRail = KeyEvent.KEYCODE_DPAD_LEFT;"),
                "(p) D-pad Left always goes back to the rail");
        check(settingsSrc.contains("&& keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)"),
                "(p) D-pad Right always enters a category from the rail");
        check(!settingsSrc.contains("‹"),
                "(p) no left-pointing chevron left in Settings");
        check(settingsSrc.contains("window.getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_LTR)"),
                "(p) Settings dialogs are LTR too");
        check(readSource("app/java/com/leo/salah/MainActivity.java").contains("Lang.rtl()"),
                "(p) dashboard still flips with the language (Settings-only scope)");
        check(readSource("app/java/com/leo/salah/DashboardView.java").contains("Lang.rtl()"),
                "(p) DashboardView still flips with the language (Settings-only scope)");
        // review catch: BaseActivity.onResume posts applyDirection, which
        // would set the decor back to RTL in Arabic — onResume must
        // re-assert LTR in a post queued after it.
        {
            int resumeAt = settingsSrc.indexOf("protected void onResume()");
            int pauseAt = settingsSrc.indexOf("protected void onPause()", resumeAt);
            String resumeBody = settingsSrc.substring(resumeAt, pauseAt);
            check(resumeBody.contains("setLayoutDirection(View.LAYOUT_DIRECTION_LTR)"),
                    "(p) onResume re-asserts LTR after BaseActivity's applyDirection post");
            check(resumeBody.contains(".post(() ->"),
                    "(p) the onResume re-assert is posted, so it runs after BaseActivity's");
        }
        System.out.println("  (p) Settings LTR: forced in onCreate + keys/chevrons/dialogs unconditional, dashboard untouched");

        // ================= (q) v2.8: dashboard background steps every 2 hours =================
        // The scene still follows the current prayer; only its brightness
        // steps, every 2 h, through 3 variants on a 6 h cycle — never a
        // different scene at the wrong time of day.
        for (int h = 0; h < 24; h++) {
            check(SkyScene.variantForHour(h) == (h / 2) % 3,
                    "(q) variant for hour " + h + " is " + ((h / 2) % 3));
            check(SkyScene.brightnessForHour(h) >= 0.88f && SkyScene.brightnessForHour(h) <= 1.12f,
                    "(q) brightness for hour " + h + " stays in [0.88,1.12]");
            if (h % 2 == 0) check(SkyScene.variantForHour(h) != SkyScene.variantForHour((h + 23) % 24),
                    "(q) variant changes at the " + h + ":00 boundary");
        }
        check(SkyScene.variantForHour(0) == 0 && SkyScene.variantForHour(2) == 1
                && SkyScene.variantForHour(4) == 2 && SkyScene.variantForHour(6) == 0,
                "(q) variants cycle 0,1,2,0 over 0/2/4/6h");
        check(SkyScene.variantForHour(24) == 0 && SkyScene.variantForHour(-2) == 2,
                "(q) variant wraps past midnight and handles negative hours");
        check(SkyScene.brightnessForVariant(0) == 1.0f, "(q) variant 0 is as painted");
        check(SkyScene.brightnessForVariant(1) == 1.12f, "(q) variant 1 is a touch brighter");
        check(SkyScene.brightnessForVariant(2) == 0.88f, "(q) variant 2 is a touch dimmer");
        check(SkyScene.brightnessForVariant(3) == 1.0f && SkyScene.brightnessForVariant(-1) == 0.88f,
                "(q) brightness is periodic in the variant");
        int[] counts = new int[3];
        for (int h = 0; h < 24; h++) counts[SkyScene.variantForHour(h)]++;
        check(counts[0] == 8 && counts[1] == 8 && counts[2] == 8,
                "(q) each variant covers exactly 8 hours a day");
        // scaleColor: identity, halving, clamping, alpha preserved
        check(SkyScene.scaleColor(0xFF804020, 1.0f) == 0xFF804020, "(q) scaleColor 1.0 is identity");
        check(SkyScene.scaleColor(0xFF804020, 0.5f) == 0xFF402010, "(q) scaleColor 0.5 halves the channels");
        check(SkyScene.scaleColor(0xFFC8C8C8, 1.12f) == 0xFFE0E0E0, "(q) scaleColor 1.12 brightens 200->224");
        check(SkyScene.scaleColor(0xFFFAFAFA, 1.12f) == 0xFFFFFFFF, "(q) scaleColor clamps at 255");
        check(SkyScene.scaleColor(0x80404040, 2.0f) == 0x80808080, "(q) scaleColor keeps alpha");
        check(SkyScene.scaleColor(0xFF804020, 0f) == 0xFF000000, "(q) scaleColor 0 is black");
        // wiring (source assertions — SkyView/DashboardView need the Android UI)
        String skySrc = readSource("app/java/com/leo/salah/SkyView.java");
        check(skySrc.contains("public void setBrightness(float f)"),
                "(q) SkyView has setBrightness");
        check(skySrc.contains("SkyScene.scaleColor(colors[i], brightness)"),
                "(q) SkyView gradient scales its colours by the brightness");
        String dashSrcQ = readSource("app/java/com/leo/salah/DashboardView.java");
        check(dashSrcQ.contains("SkyScene.brightnessForHour("),
                "(q) DashboardView computes the brightness from the hour");
        for (String f : new String[]{"MainActivity.java", "AmbientActivity.java", "SalahDream.java"}) {
            check(readSource("app/java/com/leo/salah/" + f).contains("sky.setBrightness(dashboard.skyBrightness())"),
                    "(q) " + f + " passes the brightness to the sky each tick");
        }
        System.out.println("  (q) 2-hour sky variant: 24-hour sweep + scaleColor + ticker wiring");

        // ================= FILED BUGS (current behaviour, asserted to document it) ============
        // B1/B2 were fixed in v2.7: their assertions below now assert the FIXED
        // behaviour (inverted on fix, per the note that used to be here).
        // B3-B6 are still filed bugs. See test/headless/INVARIANTS.md.
        // B1 FIXED (v2.7): Isha no longer wraps past midnight — it lands at
        // 24.057 (00:03 the next day) and toMillis carries it there, so
        // next() and the scheduler see it. The full sweeps are in (j2).
        {
            int[] tuneB = new int[7];
            double[] utc = PrayerTimes.getTimes(2026, 5, 23, 51.5, -0.12, 0, PrayerTimes.MWL, 0, tuneB);
            double[] loc = PrayerCalc.toLocal(utc, 2026, 5, 23, Daylight.AUTO, ZoneId.of("Europe/London"));
            check(loc[4] < loc[5], "B1 FIXED: London 2026-05-23 MWL Isha (" + loc[5] + ") is after Maghrib (" + loc[4] + ")");
            Calendar londonDay = Calendar.getInstance(TimeZone.getTimeZone("Europe/London"));
            londonDay.set(2026, Calendar.MAY, 23, 12, 0, 0); londonDay.set(Calendar.MILLISECOND, 0);
            check(PrayerCalc.toMillis(loc[5], londonDay) > PrayerCalc.toMillis(loc[4], londonDay),
                    "B1 FIXED: toMillis puts Isha after Maghrib (next day 00:03)");
        }
        // B2 FIXED (v2.7): toMillis() is monotone at the 24:00 boundary.
        {
            Calendar calB = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
            calB.set(2026, 5, 15, 12, 0, 0); calB.set(Calendar.MILLISECOND, 0);
            check(PrayerCalc.toMillis(23.999, calB) > PrayerCalc.toMillis(23.0, calB),
                    "B2 FIXED: toMillis(23.999) lands after toMillis(23.0)");
            check(PrayerCalc.toMillis(23.999, calB) == PrayerCalc.toMillis(24.0, calB),
                    "B2 FIXED: toMillis(23.999) is next-day 00:00");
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
        // B6 (filed, real — v2.7 review): toLocal applies a DST transition a
        // day early for far-east longitudes (offset evaluated ~24 h after the
        // true instant). Auckland Fajr jumps ~+58 min on Sep 26, a day before
        // DST starts Sep 27 (Sydney jumps Oct 3; New York is correct).
        // Pre-existing, unchanged by v2.7; does not affect Tripoli/Bloomington.
        // Fix: anchor the offset evaluation at the true instant.
        {
            int[] tune6 = new int[7];
            double[] utcA = PrayerTimes.getTimes(2026, 9, 25, -36.8485, 174.7633, 0, PrayerTimes.MWL, 0, tune6);
            double[] utcB = PrayerTimes.getTimes(2026, 9, 26, -36.8485, 174.7633, 0, PrayerTimes.MWL, 0, tune6);
            double[] locA = PrayerCalc.toLocal(utcA, 2026, 9, 25, Daylight.AUTO, ZoneId.of("Pacific/Auckland"));
            double[] locB = PrayerCalc.toLocal(utcB, 2026, 9, 26, Daylight.AUTO, ZoneId.of("Pacific/Auckland"));
            double jumpMin = (locB[0] - locA[0]) * 60;
            check(jumpMin > 50 && jumpMin < 65,
                    "BUG-B6 documents: Auckland Fajr jumps ~+58 min on Sep 26, a day before DST starts Sep 27 (got " + jumpMin + " min)");
        }
        System.out.println("  (filed bugs) B1-B2 fixed (asserted), B3-B6 documented as assertions on current behaviour");

        System.out.println(checks + " property checks passed (" + skipped + " skipped)");
    }
}
