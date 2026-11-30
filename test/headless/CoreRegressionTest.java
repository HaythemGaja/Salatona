import com.leo.salah.*;
import android.content.Context;
import java.time.*;
import java.time.chrono.HijrahDate;
import java.time.temporal.ChronoField;
import java.util.*;

public class CoreRegressionTest {
    private static int checks;
    private static void check(boolean ok, String name) {
        if (!ok) throw new AssertionError(name);
        checks++;
    }
    public static void main(String[] args) {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        Locale.setDefault(Locale.US);
        Context c = new Context();
        Prefs p = new Prefs(c);
        check(!p.expandedRamadan(), "Expanded Ramadan must default off");
        p.setExpandedRamadan(true);
        check(new Prefs(c).expandedRamadan(), "Expanded Ramadan persists");
        p.setExpandedRamadan(false);
        check(!new Prefs(c).expandedRamadan(), "Expanded Ramadan switches off");
        p.setLanguage(1); p.setDigits(0); Lang.init(c);
        check(Lang.rtl(), "Arabic is RTL");
        check(Lang.t("🕌 العشاء in ٠١:٢٣").equals("🕌 العشاء بعد ٠١:٢٣"),
                "Countdown translates when digits are already Arabic");
        check(Lang.t("⏳ الظهر began ٠١:٠٥ ago").equals("⏳ بدأ الظهر منذ ٠١:٠٥"),
                "Elapsed text translates");
        // v2.6: the on-device fix — Android API 28 rejects
        // UNICODE_CHARACTER_CLASS, so patterns use plain \d and translate()
        // normalises Eastern digits first. These must pass WITHOUT the flag.
        check(Lang.t("🌙 Islamic New Year · in 190 days").equals("🌙 رأس السنة الهجرية · بعد ١٩٠ أيام"),
                "Event line translates with Eastern day count");
        check(Lang.t("☀ 9°C · Clear").equals("☀ ٩°م · صافٍ"),
                "Weather line translates with Eastern temperature");
        check(Lang.t("🕌 Maghrib in 00:59").equals("🕌 المغرب بعد ٠٠:٥٩"),
                "Countdown translates from Western digits");
        check(Lang.t("in 38 days").equals("بعد ٣٨ أيام"),
                "Day count translates");
        check(Lang.t("Qibla is 123° clockwise from North\nFace East").equals(
                "القبلة على ١٢٣° باتجاه عقارب الساعة من الشمال\nاتّجه نحو الشرق"),
                "Qibla line translates with Eastern degrees");
        // v2.6 reviewer blocker B1: the specific Suhoor/Iftar patterns must
        // be tried before the generic "in HH:MM" pattern, or "Suhoor ends"
        // and "Iftar" stay English on the Ramadan card
        check(Lang.t("🌙 Suhoor ends ٠٤:١٢ · in ٠١:٠٥").equals("🌙 ينتهي السحور ٠٤:١٢ · بعد ٠١:٠٥"),
                "Suhoor line translates with Eastern times");
        check(Lang.t("🌙 Iftar ٠٥:٣٠ · in ٠٢:١٥").equals("🌙 الإفطار ٠٥:٣٠ · بعد ٠٢:١٥"),
                "Iftar line translates with Eastern times");
        check(Lang.t("Expanded Ramadan mode").equals("وضع رمضان الموسّع"), "Ramadan translation");
        p.setDigits(2); Lang.init(c);
        check(Lang.num("١٢:٣٤ ۵۶").equals("12:34 56"), "Western digits override Arabic/Persian digits");
        check(!Lang.clock(new Date(), true).matches(".*[٠-٩].*"), "Clock respects Western digit preference");
        p.setDigits(1); Lang.init(c);
        check(Lang.num("12:34").equals("١٢:٣٤"), "Arabic digits");
        p.setLanguage(2); p.setDigits(0); Lang.init(c);
        check(!Lang.rtl(), "English restores LTR");
        check(Lang.t("Language").equals("Language"), "English restores labels");
        check(Lang.num("١٢:٣٤").equals("12:34"), "English restores Western digits");
        // language rotation: main screen and screen saver alternate Arabic ⇄ English
        check(p.rotateLangSecs() == 30, "rotation defaults to 30 seconds");
        check(p.rotateLangOpt() == 2, "rotation option defaults to 30 sec");
        p.setRotateLangOpt(3);
        check(p.rotateLangSecs() == 60, "rotation option 3 is 1 min");
        p.setRotateLangOpt(0);
        check(p.rotateLangSecs() == 0, "rotation option 0 is off");
        p.setRotateLangSecs(45);
        check(p.rotateLangOpt() == 2 && p.rotateLangSecs() == 30,
                "out-of-range interval heals to 30 sec");
        p.setLanguage(1); p.setDigits(0); p.setRotateLangSecs(30); Lang.init(c);
        check(Lang.rotating(), "rotation on at 30 seconds");
        check(Lang.ar(), "rotation starts in the set language");
        check(!Lang.maybeFlip(), "no flip before the interval");
        Lang.flipDisplay();
        check(!Lang.ar() && !Lang.rtl(), "flip switches to English LTR");
        check(Lang.num("١٢:٣٤").equals("12:34"), "flip restores Western digits");
        Lang.flipDisplay();
        check(Lang.ar() && Lang.rtl(), "flip back restores Arabic RTL");
        check(Lang.num("12:34").equals("١٢:٣٤"), "flip back restores Arabic-Indic digits");
        p.setRotateLangSecs(0); Lang.init(c);
        check(!Lang.rotating() && !Lang.maybeFlip(), "rotation off stays put");
        // init() must not clobber live rotation state: the athan overlay and
        // the radio player call Ui.init() while the dashboard is rotated
        p.setLanguage(1); p.setDigits(0); p.setRotateLangSecs(30); Lang.init(c);
        Lang.flipDisplay();
        check(!Lang.ar(), "rotated to English before re-init");
        Lang.init(c);
        check(!Lang.ar(), "re-init keeps the rotated language");
        // re-init must not re-arm the flip timer: sleep to just past the
        // original deadline and the flip must still fire on schedule
        p.setRotateLangSecs(1); Lang.init(c); // interval change resets the timer
        try { Thread.sleep(600); } catch (InterruptedException ignored) {}
        Lang.init(c); // same prefs: must preserve the original deadline
        try { Thread.sleep(600); } catch (InterruptedException ignored) {}
        check(Lang.maybeFlip(), "re-init keeps the original flip schedule");
        Lang.flipDisplay();
        check(Lang.ar(), "flip back to Arabic");
        p.setLanguage(2); Lang.init(c);
        check(!Lang.ar(), "changing the set language still applies on re-init");
        // pinned digits stay pinned across a flip either way
        p.setLanguage(1); p.setDigits(1); p.setRotateLangSecs(30); Lang.init(c);
        Lang.flipDisplay();
        check(Lang.num("12:34").equals("١٢:٣٤"), "pinned Arabic-Indic digits survive a flip to English");
        Lang.flipDisplay();
        check(Lang.num("12:34").equals("١٢:٣٤"), "pinned Arabic-Indic digits survive a flip back");
        p.setDigits(2); Lang.init(c);
        Lang.flipDisplay();
        check(Lang.num("١٢:٣٤").equals("12:34"), "pinned Western digits survive a flip");
        // the timer itself fires after the interval
        p.setLanguage(1); p.setDigits(0); p.setRotateLangSecs(1); Lang.init(c);
        check(!Lang.maybeFlip(), "no flip immediately after init");
        try { Thread.sleep(1100); } catch (InterruptedException ignored) {}
        check(Lang.maybeFlip(), "flip fires after the interval");
        check(!Lang.ar(), "flip after interval switches language");
        p.setRotateLangSecs(0); p.setLanguage(2); p.setDigits(0); Lang.init(c);
        String[] english={"Fajr","Dhuhr","Asr","Maghrib","Isha"};
        String[] arabic={"الفجر","الظهر","العصر","المغرب","العشاء"};
        for (int language=1; language<=2; language++) {
            p.setLanguage(language); Lang.init(c);
            for (int i=0;i<5;i++) {
                String name=PrayerCalc.name(c,i);
                check(name.equals((language==1?arabic:english)[i]) ||
                    (i==1 && PrayerCalc.isJumuah(c,System.currentTimeMillis()) && name.equals(Lang.t("Jumu'ah"))),
                    "Five-prayer index maps to timeline index: "+i+" language "+language);
            }
        }
        long fajr=1000000, maghrib=fajr+12*3600000L;
        check(!RamadanWindow.isFasting(fajr-1,fajr,maghrib), "Before Fajr");
        check(RamadanWindow.isFasting(fajr,fajr,maghrib), "At Fajr");
        check(RamadanWindow.progress(fajr+6*3600000L,fajr,maghrib)==500, "Halfway progress");
        check(!RamadanWindow.isFasting(maghrib,fajr,maghrib), "At Iftar fasting ends");
        check(RamadanWindow.progress(maghrib+1,fajr,maghrib)==1000, "Progress capped");
        check(RamadanWindow.progress(fajr-1,fajr,maghrib)==0, "Progress never negative");
        check(!RamadanWindow.isFasting(fajr,fajr,fajr) && RamadanWindow.progress(fajr,fajr,fajr)==0,
            "Invalid window handled without division by zero");
        LocalDate start=LocalDate.from(HijrahDate.of(1448,9,1));
        int length=HijrahDate.of(1448,9,1).lengthOfMonth();
        LocalDate last=start.plusDays(length-1);
        check(RamadanWindow.tomorrowIsRamadan(start,0), "Next Ramadan day");
        check(RamadanWindow.tomorrowIsRamadan(start.minusDays(1),0), "First Suhoor boundary");
        check(!RamadanWindow.tomorrowIsRamadan(last,0), "No Suhoor for Eid");
        check(RamadanWindow.tomorrowIsRamadan(last,-1), "Negative local sighting offset");
        check(!RamadanWindow.tomorrowIsRamadan(last.minusDays(1),1), "Positive local sighting offset");
        ZoneId ny=ZoneId.of("America/New_York");
        long a=ZonedDateTime.of(2027,3,14,1,30,0,0,ny).toInstant().toEpochMilli();
        long b=ZonedDateTime.of(2027,3,14,4,30,0,0,ny).toInstant().toEpochMilli();
        check(b-a==2*3600000L && RamadanWindow.progress(a+3600000L,a,b)==500,
            "DST uses elapsed time rather than wall-clock subtraction");
        // v2.2: media-pause setting defaults on and persists
        check(p.pauseMediaDuringAthan(), "Pause media during athan defaults on");
        p.setPauseMediaDuringAthan(false);
        check(!new Prefs(c).pauseMediaDuringAthan(), "Pause media during athan switches off");
        p.setPauseMediaDuringAthan(true);
        check(new Prefs(c).pauseMediaDuringAthan(), "Pause media during athan switches on");
        // v2.2: wind lean / sway mapping (Weather direction is FROM)
        // v2.8 revision: ONE linear scale windFactor = speed/100 — no
        // deadbands, so every speed step moves strictly faster; lean is
        // full only at 100 km/h (storm force), sway frequency is the
        // sqrt of the factor (see WindMath).
        check(WindMath.leanAmount(0) == 0f, "No lean when calm");
        check(WindMath.leanAmount(4) < 0.1f, "Barely any lean under 5 km/h");
        check(Math.abs(WindMath.leanAmount(30) - 0.3f) < 1e-6, "Lean is speed/100: 0.3 at 30 km/h");
        check(WindMath.leanAmount(100) == 1f, "Lean caps at full strength at 100 km/h");
        check(Math.abs(WindMath.leanX(30, 270) - 0.3f) < 1e-6, "West wind blows east: lean right, 0.3 at 30 km/h");
        check(Math.abs(WindMath.leanX(30, 90) + 0.3f) < 1e-6, "East wind blows west: lean left");
        check(Math.abs(WindMath.leanX(30, 0)) < 0.01f, "North wind: no sideways lean");
        check(WindMath.leanX(30, -1) == 0f, "Unknown direction: no lean");
        check(WindMath.swayAmp(0) == 0f, "No sway when calm");
        check(WindMath.swayAmp(30) > WindMath.swayAmp(10), "Sway grows with wind");
        check(WindMath.swaySpeed(30) > WindMath.swaySpeed(10), "Sway speeds up with wind");
        check(WindMath.swaySpeed(40) < 0.30f, "Sway stays slow even in a gale (~5 s period)");
        check(WindMath.swaySpeed(0) == 0f, "Calm sway is still");
        // v2.6: cloud drift and wind streaks follow the real wind speed and
        // are far slower than the old fixed per-kind speeds (9 px/frame)
        // v2.8 revision: linear scale — a 10 km/h breeze is 0.25 px/frame
        // (speed/100 * 2.5), 0 at calm, 1.0 at 40 km/h, capped 2.5 at 100
        check(WindMath.cloudDriftPxPerFrame(0) == 0f, "Calm clouds are still");
        check(WindMath.cloudDriftPxPerFrame(10) > 0.2f
                && WindMath.cloudDriftPxPerFrame(10) < 0.3f, "10 km/h breeze drifts ~0.25 px/frame");
        check(WindMath.cloudDriftPxPerFrame(40) < 2.5f, "Cloud drift caps below old fixed speeds");
        check(WindMath.cloudDriftPxPerFrame(40) > WindMath.cloudDriftPxPerFrame(10),
                "Cloud drift grows with wind");
        check(WindMath.windStreakPxPerFrame(10) < 26f, "Wind streaks slower than old fixed 26 px/frame");
        check(WindMath.windStreakPxPerFrame(40) > WindMath.windStreakPxPerFrame(10),
                "Wind streaks grow with wind");
        check(WindMath.arrowFor(270).equals("→"), "West wind arrow points east");
        check(WindMath.arrowFor(90).equals("←"), "East wind arrow points west");
        check(WindMath.arrowFor(0).equals("↓"), "North wind arrow points south");
        check(WindMath.arrowFor(180).equals("↑"), "South wind arrow points north");
        check(WindMath.arrowFor(-1).equals(""), "Unknown direction: no arrow");
        // v2.3: athan notification kept after the athan by default, persists
        check(p.keepAthanNotif(), "Keep athan notification defaults on");
        p.setKeepAthanNotif(false);
        check(!new Prefs(c).keepAthanNotif(), "Keep athan notification switches off");
        p.setKeepAthanNotif(true);
        check(new Prefs(c).keepAthanNotif(), "Keep athan notification switches on");
        // v2.3: stale athan delivery guard (device off / standby at prayer time)
        long t0 = 1_700_000_000_000L;
        check(AthanTiming.shouldPlayAthan(t0, t0), "Athan on time plays");
        check(AthanTiming.shouldPlayAthan(t0, t0 - 60_000), "Athan delivered early plays");
        check(AthanTiming.shouldPlayAthan(t0, t0 + 4 * 60_000), "Athan 4 min late plays");
        check(AthanTiming.shouldPlayAthan(t0, t0 + AthanTiming.GRACE_MS),
                "Athan exactly at the 5-minute grace still plays");
        check(!AthanTiming.shouldPlayAthan(t0, t0 + AthanTiming.GRACE_MS + 1),
                "Athan past the grace is skipped");
        check(!AthanTiming.shouldPlayAthan(t0, t0 + 3 * 3_600_000L),
                "Athan hours late (missed while off) is skipped");
        check(!AthanTiming.shouldPlayAthan(0, t0), "Unknown schedule never plays");
        check(!AthanTiming.shouldPlayAthan(-1, t0), "Missing schedule never plays");
        // v2.7: delivery verdicts (0=PLAY, 1=SKIP_STALE, 2=SKIP_UNKNOWN)
        check(AthanTiming.verdict(t0, t0) == 0, "Verdict: on time plays");
        check(AthanTiming.verdict(t0, t0 - 60_000) == 0, "Verdict: early plays");
        check(AthanTiming.verdict(t0, t0 + AthanTiming.GRACE_MS) == 0,
                "Verdict: exactly at grace still plays");
        check(AthanTiming.verdict(t0, t0 + AthanTiming.GRACE_MS + 1) == 1,
                "Verdict: past grace is stale");
        check(AthanTiming.verdict(t0, t0 + 3 * 3_600_000L) == 1,
                "Verdict: hours late is stale");
        check(AthanTiming.verdict(0, t0) == 2, "Verdict: zero schedule unknown");
        check(AthanTiming.verdict(-1, t0) == 2, "Verdict: negative schedule unknown");
        check(AthanTiming.verdict(-999_999, t0) == 2, "Verdict: any non-positive schedule unknown");
        // v2.7: athan delivery diagnostics default empty and persist
        check(p.nextAthanInfo().isEmpty(), "Next athan info starts empty");
        check(p.lastAthanCheck().isEmpty(), "Last athan check starts empty");
        p.setNextAthanInfo("Fajr · Mon 06:12");
        p.setLastAthanCheck("Isha · scheduled 18:43 · played · at 18:43:02");
        p.setLastAthanCheckMs(t0);
        check(new Prefs(c).nextAthanInfo().equals("Fajr · Mon 06:12"), "Next athan info persists");
        check(new Prefs(c).lastAthanCheck().startsWith("Isha · scheduled 18:43 · played"),
                "Last athan check persists");
        check(new Prefs(c).lastAthanCheckMs() == t0, "Last athan check timestamp persists");
        // v2.4: Islamic-events line rotation (dashboard cycles coming events)
        check(IslamicEvents.rotationIndex(0, 0) == -1, "No events: no rotation slot");
        check(IslamicEvents.rotationIndex(0, -3) == -1, "Bad count: no rotation slot");
        check(IslamicEvents.rotationIndex(0, 8) == 0, "Rotation starts at first event");
        check(IslamicEvents.rotationIndex(3999, 8) == 0, "First event holds ~4 s");
        check(IslamicEvents.rotationIndex(4000, 8) == 1, "Second event after 4 s");
        check(IslamicEvents.rotationIndex(4000L * 7, 8) == 7, "Last event in first cycle");
        check(IslamicEvents.rotationIndex(4000L * 8, 8) == 0, "Rotation wraps to first event");
        check(IslamicEvents.rotationIndex(4000L * 9 + 1, 8) == 1, "Second cycle continues in order");
        check(IslamicEvents.rotationIndex(123456, 1) == 0, "Single event always shows");
        java.util.List<IslamicEvents.Upcoming> up = IslamicEvents.upcoming(null);
        check(up.size() == IslamicEvents.NAMES.length, "All events are upcoming within a year");
        boolean sorted = true, ahead = true;
        for (int i = 0; i < up.size(); i++) {
            if (up.get(i).daysLeft < 0) ahead = false;
            if (i > 0 && up.get(i).daysLeft < up.get(i - 1).daysLeft) sorted = false;
        }
        check(ahead, "Upcoming events are today or ahead, never past");
        check(sorted, "Upcoming events are in date order");
        IslamicEvents.Upcoming nx = IslamicEvents.next(null);
        check(nx != null && up.get(0).name.equals(nx.name) && up.get(0).daysLeft == nx.daysLeft,
                "Rotation starts with the next event");
        System.out.println(checks+" language, prayer-name and Ramadan regression checks passed");
    }
}
