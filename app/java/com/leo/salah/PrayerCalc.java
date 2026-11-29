package com.leo.salah;

import android.content.Context;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.chrono.HijrahDate;
import java.time.temporal.ChronoField;
import java.util.Calendar;

/** Prayer-time helpers: today's times, next prayer, formatting, qibla, Hijri date. */
public class PrayerCalc {

    public static final String[] NAMES = {"Fajr", "Dhuhr", "Asr", "Maghrib", "Isha"};
    public static final String[] NAMES_AR = {"الفجر", "الظهر", "العصر", "المغرب", "العشاء"};
    /** times[] index for each prayer: fajr, dhuhr, asr, maghrib, isha */
    public static final int[] TIME_IDX = {0, 2, 3, 4, 5};
    /** display order on home screen: fajr, sunrise, dhuhr, asr, maghrib, isha */
    public static final String[] DISPLAY_NAMES = {"Fajr", "Sunrise", "Dhuhr", "Asr", "Maghrib", "Isha"};
    public static final String[] DISPLAY_AR = {"الفجر", "الشروق", "الظهر", "العصر", "المغرب", "العشاء"};

    /** times[] = {fajr, sunrise, dhuhr, asr, maghrib, isha, sunset} as fractional hours. */
    public static double[] timesFor(Context ctx, int year, int month, int day) {
        Prefs p = new Prefs(ctx);
        return timesFor(p, year, month, day, ZoneId.systemDefault());
    }

    /**
     * Times for one day, converted to local wall-clock hours with the UTC offset
     * that is in force at each prayer's own instant. This is what makes the TV's
     * daylight-saving rules — and the manual override in Settings — apply to the
     * whole day, including a transition that falls inside it.
     */
    static double[] timesFor(Prefs p, int year, int month, int day, ZoneId zone) {
        double[] utc = PrayerTimes.getTimes(year, month, day, p.lat(), p.lng(), 0,
                p.method(), p.asr(), p.tuneArray());
        return toLocal(utc, year, month, day, p.dstMode(), zone);
    }

    /**
     * Pure conversion from solar times in UTC hours to local hours. Public and
     * Android-free so it can be exercised by the headless tests.
     *
     * <p>Returned hours are hours since local midnight of the given date and
     * may fall outside [0, 24): Isha can be 24.05 (00:03 the next day) and
     * Fajr can be negative, because the day's prayers are unwrapped in
     * chronological order instead of each being wrapped mod 24 (the old
     * wrap put a 24.05 Isha at 0.05, before Maghrib — B1). The unwrap is
     * anchored on Dhuhr, which always sits near midday: walk backwards to
     * Fajr and forwards to Isha from it. A forward walk from Fajr would
     * cascade +24 h when Fajr itself wraps into the previous evening.
     * {@link #toMillis} carries out-of-range hours into the right day, and
     * {@link #formatTime} displays them mod 24.
     */
    public static double[] toLocal(double[] utc, int year, int month, int day,
                                   int dstMode, ZoneId zone) {
        Instant dayStart = LocalDate.of(year, month, day).atStartOfDay(ZoneOffset.UTC).toInstant();
        double[] local = new double[utc.length];
        for (int i = 0; i < utc.length; i++) {
            Instant at = dayStart.plusSeconds(Math.round(utc[i] * 3600.0));
            double h = utc[i] + Daylight.offsetHours(dstMode, at, zone);
            local[i] = ((h % 24) + 24) % 24;
        }
        if (local[1] > local[2]) local[1] -= 24; // sunrise before dhuhr
        if (local[0] > local[1]) local[0] -= 24; // fajr before sunrise
        if (local[3] < local[2]) local[3] += 24; // asr after dhuhr
        if (local[6] < local[3]) local[6] += 24; // sunset after asr
        if (local[4] < local[6]) local[4] += 24; // maghrib at/after sunset
        if (local[5] < local[4]) local[5] += 24; // isha after maghrib
        return local;
    }

    /**
     * Wall-clock millis for a fractional hour on the given calendar day.
     * Hours outside [0, 24) carry into the neighbouring day (Isha at 24.05
     * is 00:03 the next day; Fajr at -0.5 is 23:30 the previous day) instead
     * of being dropped mod 24 — the old code mapped 23.999 to 00:00 the
     * SAME day, before 23:00 (B2). Monotone in {@code hour}.
     */
    public static long toMillis(double hour, Calendar day) {
        Calendar c = (Calendar) day.clone();
        long totalMin = Math.round(hour * 60);
        long dayOff = Math.floorDiv(totalMin, 1440);
        int mins = (int) Math.floorMod(totalMin, 1440);
        c.add(Calendar.DATE, (int) dayOff);
        c.set(Calendar.HOUR_OF_DAY, mins / 60);
        c.set(Calendar.MINUTE, mins % 60);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    public static class NextPrayer {
        public final int prayer; // 0..4
        public final long atMillis;
        NextPrayer(int prayer, long atMillis) { this.prayer = prayer; this.atMillis = atMillis; }
    }

    /** Next upcoming prayer from now (1-minute grace so a just-passed prayer flips over). */
    public static NextPrayer next(Context ctx, long now) {
        Calendar c = Calendar.getInstance();
        double[] t = timesFor(ctx, c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1,
                c.get(Calendar.DAY_OF_MONTH));
        for (int i = 0; i < 5; i++) {
            long ms = toMillis(t[TIME_IDX[i]], c);
            if (ms > now + 60_000) return new NextPrayer(i, ms);
        }
        Calendar c2 = (Calendar) c.clone();
        c2.add(Calendar.DATE, 1);
        double[] t2 = timesFor(ctx, c2.get(Calendar.YEAR), c2.get(Calendar.MONTH) + 1,
                c2.get(Calendar.DAY_OF_MONTH));
        return new NextPrayer(0, toMillis(t2[TIME_IDX[0]], c2));
    }

    /** "7:04 PM" style (24-hour when the TV asks for it). */
    public static String formatTime(Context c, double hour) {
        int h = (int) Math.floor(hour);
        int m = (int) Math.round((hour - h) * 60);
        if (m == 60) { h++; m = 0; }
        h = ((h % 24) + 24) % 24;
        String out;
        if (Lang.is24Hour()) {
            out = (h < 10 ? "0" : "") + h + ":" + (m < 10 ? "0" : "") + m;
        } else {
            String ap = h < 12 ? (Lang.ar() ? "ص" : "AM") : (Lang.ar() ? "م" : "PM");
            int h12 = h % 12; if (h12 == 0) h12 = 12;
            out = h12 + ":" + (m < 10 ? "0" : "") + m + " " + ap;
        }
        return Lang.num(out);
    }

    /** 12-hour fallback for code without a Context. */
    public static String formatTime(double hour) {
        int h = (int) Math.floor(hour);
        int m = (int) Math.round((hour - h) * 60);
        if (m == 60) { h++; m = 0; }
        h = ((h % 24) + 24) % 24;
        String ap = h < 12 ? "AM" : "PM";
        int h12 = h % 12; if (h12 == 0) h12 = 12;
        return h12 + ":" + (m < 10 ? "0" : "") + m + " " + ap;
    }


    /** Localised prayer name; Dhuhr becomes Jumu'ah on Friday until Maghrib. */
    public static String name(Context c, int prayerIdx) {
        if (prayerIdx == 1 && isJumuah(c, System.currentTimeMillis()))
            return Lang.t("Jumu'ah");
        return prayerIdx >= 0 && prayerIdx < TIME_IDX.length
                ? Lang.prayer(TIME_IDX[prayerIdx]) : "";
    }

    /** True from Fajr-ish on Friday until that day's Maghrib. */
    public static boolean isJumuah(Context c, long now) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(now);
        if (cal.get(Calendar.DAY_OF_WEEK) != Calendar.FRIDAY) return false;
        double[] t = timesFor(c, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1,
                cal.get(Calendar.DAY_OF_MONTH));
        return now < toMillis(t[4], cal);
    }

    /** Surat al-Kahf time: Thursday after Maghrib through Friday until Maghrib. */
    public static boolean isKahfTime(Context c, long now) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(now);
        int dow = cal.get(Calendar.DAY_OF_WEEK);
        double[] t = timesFor(c, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1,
                cal.get(Calendar.DAY_OF_MONTH));
        long maghrib = toMillis(t[4], cal);
        return (dow == Calendar.THURSDAY && now >= maghrib)
                || (dow == Calendar.FRIDAY && now < maghrib);
    }

    /** Qibla bearing in degrees clockwise from true north. */
    public static double qiblaBearing(double lat, double lng) {
        double dLng = Math.toRadians(39.8262 - lng);
        double lat1 = Math.toRadians(lat), lat2 = Math.toRadians(21.4225);
        double y = Math.sin(dLng);
        double x = Math.cos(lat1) * Math.tan(lat2) - Math.sin(lat1) * Math.cos(dLng);
        return (Math.toDegrees(Math.atan2(y, x)) + 360) % 360;
    }

    public static String directionName(double bearing) {
        String[] dirs = {"North", "North-East", "East", "South-East",
                         "South", "South-West", "West", "North-West"};
        return dirs[(int) Math.round(bearing / 45.0) % 8];
    }

    public static final String[] MOON_EMOJI =
            {"🌑", "🌒", "🌓", "🌔", "🌕", "🌖", "🌗", "🌘"};
    public static final String[] MOON_NAMES =
            {"New Moon", "Waxing Crescent", "First Quarter", "Waxing Gibbous",
             "Full Moon", "Waning Gibbous", "Last Quarter", "Waning Crescent"};

    /** Moon phase index 0..7 for today (0 = new, 4 = full). */
    public static int moonPhase() {
        return ((int) (moonPhaseContinuous() * 8 + 0.5)) % 8;
    }

    /** Continuous moon phase 0..1 (0 = new, 0.5 = full). */
    public static double moonPhaseContinuous() {
        // synodic month 29.530588853 d; reference new moon 2000-01-06 18:14 UTC (JD 2451550.1)
        double jd = System.currentTimeMillis() / 86400000.0 + 2440587.5;
        double age = (jd - 2451550.1) % 29.530588853;
        if (age < 0) age += 29.530588853;
        return age / 29.530588853;
    }

    private static final String[] HIJRI_MONTHS = {"Muharram", "Safar", "Rabi' al-Awwal",
            "Rabi' al-Thani", "Jumada al-Ula", "Jumada al-Akhirah", "Rajab",
            "Sha'ban", "Ramadan", "Shawwal", "Dhu al-Qa'dah", "Dhu al-Hijjah"};

    public static int[] hijriToday(Context c) {
        int off = c == null ? 0 : new Prefs(c).hijriOffset();
        HijrahDate hd = HijrahDate.now().plus(off, java.time.temporal.ChronoUnit.DAYS);
        return new int[]{
                hd.get(ChronoField.DAY_OF_MONTH),
                hd.get(ChronoField.MONTH_OF_YEAR),
                hd.get(ChronoField.YEAR)};
    }

    public static int[] hijriToday() { return hijriToday(null); }

    public static String hijriDate(Context c) {
        int[] h = hijriToday(c);
        return Lang.hijriDate(h[0], h[1], h[2]);
    }

    public static String hijriDate() {
        return Lang.hijriDate(hijriToday()[0], hijriToday()[1], hijriToday()[2]);
    }

    /** Hijri month name for 1..12. */
    public static String hijriMonthName(int month1to12) {
        return HIJRI_MONTHS[(month1to12 - 1 + 12) % 12];
    }

    public static boolean isRamadan(Context c) { return hijriToday(c)[1] == 9; }
    public static boolean isRamadan() { return hijriToday()[1] == 9; }

    public static String dayKey(Calendar c) {
        return c.get(Calendar.YEAR) + "-" + (c.get(Calendar.MONTH) + 1)
                + "-" + c.get(Calendar.DAY_OF_MONTH);
    }
    public static String dayKey(long millis) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(millis);
        return dayKey(c);
    }
}
