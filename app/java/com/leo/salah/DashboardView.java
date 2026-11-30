package com.leo.salah;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Shared dashboard: header, big clock, weather + moon, full-day prayer
 * timeline (gold progress sweeps as the day advances), next-prayer countdown
 * pill, next-event countdown. Pure display — no interaction, no tracking.
 * Used by MainActivity and SalahDream (screensaver).
 */
public class DashboardView extends LinearLayout {

    private TextView headerView, dateView, ramadanView, clockView, countdownView;
    private TextView elapsedView, weatherView, phaseNameView;
    private LinearLayout ramadanCard;
    private TextView ramadanDetails;
    private android.widget.ProgressBar fastingProgress;
    private MoonView moonView;
    private TextView eventView, fridayView;
    /** Upcoming Islamic events in date order, cycled on eventView. */
    private List<IslamicEvents.Upcoming> upcomingEvents;
    private PrayerTimelineView timeline;
    /** Today's six timeline node times (Fajr..Isha) in millis. */
    private final long[] nodeMs = new long[6];
    /** Salah-day window: islamic midnight -> islamic midnight. */
    private long winStartMs, winEndMs;
    private double[] todayTimes;
    private String currentDay = "";
    private long tomorrowFajrMs, yesterdayIshaMs;
    private double tomorrowFajrTime;
    private boolean tomorrowIsRamadan;

    // sky-driving state, read by MainActivity / SalahDream tickers
    private int phasePrayer = 4;
    private float phaseProgress;
    private int weatherKind = Weather.CLEAR;
    private float windKmh;
    private float windDirDeg = -1;
    private long lastWeatherMs;
    private volatile Weather.Info lastInfo; // last fetched weather, for instant re-render on flip
    private long phaseStartMs;

    public int phasePrayer() { return phasePrayer; }
    public float phaseProgress() { return phaseProgress; }
    public int weatherKind() { return weatherKind; }
    public float windKmh() { return windKmh; }
    public float windDirDeg() { return windDirDeg; }

    /**
     * Brightness factor for the current 2-hour sky variant (v2.8): the
     * scene still follows the current prayer, but its brightness steps
     * every 2 hours so the background changes more often than once a
     * salah. Read by the MainActivity / AmbientActivity / SalahDream
     * tickers alongside setPhase.
     */
    public float skyBrightness() {
        return SkyScene.brightnessForHour(
                Calendar.getInstance().get(Calendar.HOUR_OF_DAY));
    }

    public DashboardView(Context c) {
        super(c);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        setLayoutDirection(Lang.rtl() ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        build();
    }

    private Context ctx() { return getContext(); }

    private void build() {
        headerView = Ui.label(ctx(), "", 30, Ui.TEXT);
        headerView.setTypeface(headerView.getTypeface(), android.graphics.Typeface.BOLD);
        headerView.setGravity(Gravity.CENTER);
        addView(headerView);

        dateView = Ui.label(ctx(), "", 17, 0xFFE0E0E0);
        dateView.setGravity(Gravity.CENTER);
        Ui.margin(dateView, 0, Ui.dp(ctx(), 2), 0, 0);
        addView(dateView);

        // Ramadan mode card: prominent Suhoor/Iftar countdown, only in Ramadan
        ramadanCard = new LinearLayout(ctx());
        ramadanCard.setOrientation(VERTICAL);
        ramadanCard.setGravity(Gravity.CENTER);
        ramadanCard.setBackground(Ui.roundBgStroke(0xFF4A3A10, Ui.GOLD,
                Ui.dp(ctx(), 2), Ui.dp(ctx(), 18)));
        int rp = Ui.dp(ctx(), 10);
        ramadanCard.setPadding(Ui.dp(ctx(), 28), rp, Ui.dp(ctx(), 28), rp);
        Ui.margin(ramadanCard, 0, Ui.dp(ctx(), 6), 0, 0);
        ramadanView = Ui.label(ctx(), "", 20, Ui.GOLD_BRIGHT);
        ramadanView.setTypeface(ramadanView.getTypeface(), android.graphics.Typeface.BOLD);
        ramadanView.setGravity(Gravity.CENTER);
        ramadanCard.addView(ramadanView);
        ramadanDetails = Ui.label(ctx(), "", 15, 0xFFE8DDBD);
        ramadanDetails.setGravity(Gravity.CENTER);
        ramadanDetails.setVisibility(View.GONE);
        ramadanCard.addView(ramadanDetails);
        fastingProgress = new android.widget.ProgressBar(ctx(), null,
                android.R.attr.progressBarStyleHorizontal);
        fastingProgress.setMax(1000);
        fastingProgress.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.GOLD));
        fastingProgress.setProgressBackgroundTintList(
                android.content.res.ColorStateList.valueOf(0x554A3A10));
        fastingProgress.setVisibility(View.GONE);
        ramadanCard.addView(fastingProgress, new LayoutParams(
                LayoutParams.MATCH_PARENT, Ui.dp(ctx(), 5)));
        addView(ramadanCard);

        eventView = Ui.label(ctx(), "", 19, Ui.GOLD_BRIGHT);
        eventView.setTypeface(eventView.getTypeface(), android.graphics.Typeface.BOLD);
        eventView.setGravity(Gravity.CENTER);
        Ui.margin(eventView, 0, Ui.dp(ctx(), 4), 0, 0);
        addView(eventView);

        fridayView = Ui.label(ctx(), "", 19, Ui.GOLD_BRIGHT);
        fridayView.setTypeface(fridayView.getTypeface(), android.graphics.Typeface.BOLD);
        fridayView.setGravity(Gravity.CENTER);
        Ui.margin(fridayView, 0, Ui.dp(ctx(), 4), 0, 0);
        addView(fridayView);

        clockView = Ui.label(ctx(), "--:--:--", 54, Ui.TEXT);
        clockView.setTypeface(clockView.getTypeface(), android.graphics.Typeface.BOLD);
        clockView.setGravity(Gravity.CENTER);
        clockView.setShadowLayer(Ui.dp(ctx(), 5), 0, Ui.dp(ctx(), 2), 0x99000000);
        clockView.setTextDirection(View.TEXT_DIRECTION_LTR);
        Ui.margin(clockView, 0, Ui.dp(ctx(), 4), 0, 0);
        addView(clockView);

        // weather + phase-accurate moon icon + moon phase name, one centered row
        LinearLayout wrow = new LinearLayout(ctx());
        wrow.setOrientation(HORIZONTAL);
        wrow.setGravity(Gravity.CENTER);
        Ui.margin(wrow, 0, Ui.dp(ctx(), 2), 0, 0);
        weatherView = Ui.label(ctx(), "", 17, 0xFFE0E0E0);
        weatherView.setGravity(Gravity.CENTER);
        wrow.addView(weatherView);
        moonView = new MoonView(ctx());
        Ui.margin(moonView, Ui.dp(ctx(), 12), 0, 0, 0);
        wrow.addView(moonView);
        phaseNameView = Ui.label(ctx(), "", 17, Ui.GOLD_BRIGHT);
        Ui.margin(phaseNameView, Ui.dp(ctx(), 8), 0, 0, 0);
        wrow.addView(phaseNameView);
        addView(wrow);
        // next-prayer countdown pill, centered above the timeline
        LinearLayout pillRow = new LinearLayout(ctx());
        pillRow.setOrientation(HORIZONTAL);
        pillRow.setGravity(Gravity.CENTER);
        Ui.margin(pillRow, 0, Ui.dp(ctx(), 10), 0, 0);
        LinearLayout pill = new LinearLayout(ctx());
        pill.setOrientation(VERTICAL);
        pill.setGravity(Gravity.CENTER);
        pill.setBackground(Ui.roundBgStroke(0xCC060B2E, 0x557F91AB,
                Ui.dp(ctx(), 1), Ui.dp(ctx(), 20)));
        int pp = Ui.dp(ctx(), 12);
        pill.setPadding(Ui.dp(ctx(), 32), pp, Ui.dp(ctx(), 32), pp);
        countdownView = Ui.label(ctx(), "", 26, Ui.GOLD_BRIGHT);
        countdownView.setTypeface(countdownView.getTypeface(), android.graphics.Typeface.BOLD);
        countdownView.setGravity(Gravity.CENTER);
        pill.addView(countdownView);
        elapsedView = Ui.label(ctx(), "", 16, 0xFFB0BEC5);
        elapsedView.setGravity(Gravity.CENTER);
        pill.addView(elapsedView);
        pillRow.addView(pill);
        addView(pillRow);

        // full-day prayer timeline: 7 nodes over a rolling 24h, gold progress sweeps with the day
        timeline = new PrayerTimelineView(ctx());
        Ui.margin(timeline, 0, Ui.dp(ctx(), 14), 0, 0);
        addView(timeline, new LayoutParams(LayoutParams.MATCH_PARENT,
                LayoutParams.WRAP_CONTENT));
    }
    // ---------------- data ----------------

    public void refreshDay() {
        Context c = ctx();
        Calendar cal = Calendar.getInstance();
        Prefs p = new Prefs(c);

        headerView.setText(Lang.t("🕌 Prayer times") + " - "
                + (Lang.ar() ? Cities.nameAr(p.cityName()) : p.cityName().toUpperCase()));
        String dateLine = Lang.fullDate(new Date())
                + "  ·  " + PrayerCalc.hijriDate(c);
        if (p.dstMode() != Daylight.AUTO) {
            dateLine += "  ·  " + Lang.t(p.dstMode() == Daylight.ON
                    ? "Time +1h" : "Time −1h");
        }
        dateView.setText(dateLine);

        todayTimes = PrayerCalc.timesFor(c, cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH));
        // neighbors for the pre-Fajr / post-Isha edges and the sky progress
        Calendar tmr = (Calendar) cal.clone();
        tmr.add(Calendar.DATE, 1);
        double[] tt = PrayerCalc.timesFor(c, tmr.get(Calendar.YEAR),
                tmr.get(Calendar.MONTH) + 1, tmr.get(Calendar.DAY_OF_MONTH));
        tomorrowFajrMs = PrayerCalc.toMillis(tt[0], tmr);
        tomorrowFajrTime = tt[0];
        java.time.LocalDate todayDate = java.time.Instant.ofEpochMilli(cal.getTimeInMillis())
                .atZone(java.time.ZoneId.systemDefault()).toLocalDate();
        tomorrowIsRamadan = RamadanWindow.tomorrowIsRamadan(todayDate, p.hijriOffset());
        Calendar yst = (Calendar) cal.clone();
        yst.add(Calendar.DATE, -1);
        double[] yt = PrayerCalc.timesFor(c, yst.get(Calendar.YEAR),
                yst.get(Calendar.MONTH) + 1, yst.get(Calendar.DAY_OF_MONTH));
        yesterdayIshaMs = PrayerCalc.toMillis(yt[5], yst);
        // ---- salah-day window: islamic midnight is halfway between Isha and Fajr
        long nowMs = System.currentTimeMillis();
        long fajrT = PrayerCalc.toMillis(todayTimes[0], cal);
        long ishaT = PrayerCalc.toMillis(todayTimes[5], cal);
        long fajrY = PrayerCalc.toMillis(yt[0], yst);
        long mToday = (yesterdayIshaMs + fajrT) / 2;   // last night's midnight
        long mTomorrow = (ishaT + tomorrowFajrMs) / 2; // tonight's midnight
        double[] baseT; Calendar baseCal; long wStart, wEnd;
        if (nowMs >= mToday) {
            baseT = todayTimes; baseCal = cal; wStart = mToday; wEnd = mTomorrow;
        } else {
            // before islamic midnight: still yesterday's salah day
            Calendar dby = (Calendar) yst.clone();
            dby.add(Calendar.DATE, -1);
            double[] dt = PrayerCalc.timesFor(c, dby.get(Calendar.YEAR),
                    dby.get(Calendar.MONTH) + 1, dby.get(Calendar.DAY_OF_MONTH));
            long ishaDby = PrayerCalc.toMillis(dt[5], dby);
            wStart = (ishaDby + fajrY) / 2;
            wEnd = mToday;
            baseT = yt; baseCal = yst;
        }
        winStartMs = wStart; winEndMs = wEnd;
        for (int i = 0; i < 6; i++) nodeMs[i] = PrayerCalc.toMillis(baseT[i], baseCal);
        timeline.setDayTimes(nodeMs, wStart, wEnd);
        String[] names = new String[6];
        for (int i = 0; i < 6; i++) {
            names[i] = (i == 2 && PrayerCalc.isJumuah(c, nowMs))
                    ? Lang.t("Jumu'ah") : Lang.prayer(i);
        }
        timeline.setNames(names);
        updateForecasts();

        boolean ramadan = PrayerCalc.isRamadan(c);
        ramadanCard.setVisibility(ramadan ? View.VISIBLE : View.GONE);

        upcomingEvents = IslamicEvents.upcoming(c);
        try { updateEventLine(System.currentTimeMillis()); } catch (Exception ignored) {}
        try { updateFridayCard(c); } catch (Exception ignored) {}

        lastWeatherMs = 0; // refresh weather right away on day/city change
        // re-render the cached weather + moon in the current language now:
        // the next fetch is up to a minute away and must not leave the old
        // language on screen after a flip or a day change
        if (lastInfo != null) {
            weatherView.setText(Lang.t(lastInfo.text));
        }
        phaseNameView.setText(Lang.t(PrayerCalc.MOON_NAMES[PrayerCalc.moonPhase()]));
        moonView.invalidate();
        // mark the day refreshed only once the whole refresh completed, so
        // a failure mid-refresh retries on the next tick instead of leaving
        // a half-refreshed day
        currentDay = PrayerCalc.dayKey(cal);
    }

    /**
     * Current prayer = the latest prayer whose time has passed (computed
     * directly from today's times, no grace tricks), plus 0..1 progress
     * toward the next prayer. Single source of truth for the elapsed line
     * and the sky background.
     */
    private void updatePhase(long now) {
        if (todayTimes == null) return;
        Calendar cc = Calendar.getInstance();
        int cur = -1;
        long start = 0;
        for (int i = 0; i < 5; i++) {
            long ms = PrayerCalc.toMillis(todayTimes[PrayerCalc.TIME_IDX[i]], cc);
            if (ms <= now) { cur = i; start = ms; }
        }
        long nextStart;
        if (cur < 0) {
            // before today's Fajr: the current prayer is yesterday's Isha
            cur = 4;
            start = yesterdayIshaMs;
            nextStart = PrayerCalc.toMillis(todayTimes[0], cc);
        } else {
            int next = (cur + 1) % 5;
            nextStart = (next == 0) ? tomorrowFajrMs
                    : PrayerCalc.toMillis(todayTimes[PrayerCalc.TIME_IDX[next]], cc);
        }
        phasePrayer = cur;
        phaseStartMs = start;
        long span = nextStart - start;
        phaseProgress = span > 0
                ? Math.max(0f, Math.min(1f, (now - start) / (float) span)) : 0f;
    }

    /**
     * The Islamic-event line under the date cycles every ~4 s through all
     * upcoming Islamic events in date order, wrapping back to the first
     * after the last; with a single upcoming event it simply stays on it.
     * Only the text of the existing single-line view changes — no layout
     * or size change. Driven by tick(), no extra timer. The list is
     * (re)built by refreshDay(); the per-second call only picks the slot.
     */
    private void updateEventLine(long now) {
        if (upcomingEvents == null) upcomingEvents = IslamicEvents.upcoming(ctx());
        int idx = IslamicEvents.rotationIndex(now, upcomingEvents.size());
        String ev = idx < 0 ? "" : IslamicEvents.displayText(upcomingEvents.get(idx), ctx());
        eventView.setText(ev);
        eventView.setVisibility(ev.isEmpty() ? View.GONE : View.VISIBLE);
    }

    /** "⏳ Dhuhr began 01:05 ago" — from the phase computed by updatePhase(). */
    private String elapsedText() {
        long mins = (System.currentTimeMillis() - phaseStartMs) / 60000;
        String when = mins < 1 ? Lang.t("just started")
                : "began " + formatHM(mins * 60000) + " ago";
        return Lang.t("⏳ " + PrayerCalc.name(ctx(), phasePrayer) + " " + when);
    }

    /** HH:MM, zero-padded ("00:32", "01:05"). */
    private static String formatHM(long ms) {
        long m = Math.max(0, ms / 60000);
        return Lang.num(String.format(Locale.US, "%02d:%02d", m / 60, m % 60));
    }

    private void updateFridayCard(Context c) {
        boolean show = PrayerCalc.isKahfTime(c, System.currentTimeMillis());
        fridayView.setText(Lang.t("🕌 Jumu'ah — read Surat al-Kahf"));
        fridayView.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    /** Per-prayer forecast under each timeline node (from cached hourly data). */
    private void updateForecasts() {
        try {
            int[] temps = new int[6];
            int[] kinds = new int[6];
            int[] feels = new int[6];
            float[] precip = new float[6];
            int[] wind = new int[6];
            int[] windDir = new int[6];
            int[] hum = new int[6];
            for (int i = 0; i < 6; i++) {
                Weather.Forecast f = Weather.hourlyAt(ctx(), nodeMs[i]);
                temps[i] = f == null ? Integer.MIN_VALUE : f.tempC;
                kinds[i] = f == null ? -1 : f.kind;
                feels[i] = f == null ? Integer.MIN_VALUE : f.feelsLikeC;
                precip[i] = f == null ? -1f : f.precipMm;
                wind[i] = f == null ? -1 : f.windKmh;
                windDir[i] = f == null ? -1 : f.windDirDeg;
                hum[i] = f == null ? -1 : f.humidityPct;
            }
            timeline.setForecasts(temps, kinds);
            timeline.setForecastDetails(feels, precip, wind, windDir, hum);
        } catch (Exception ignored) {}
    }

    /** Fetches weather at most once a minute; updates the line + sky. */
    private void updateWeather(Context ctx, long now) {
        if (now - lastWeatherMs < 60_000) return;
        lastWeatherMs = now;
        Weather.refresh(ctx, info -> {
            lastInfo = info;
            weatherKind = info.kind;
            windKmh = info.windKmh;
            windDirDeg = info.windDirDeg;
            int mi = PrayerCalc.moonPhase();
            weatherView.post(() -> {
                weatherView.setText(Lang.t(info.text));
                phaseNameView.setText(Lang.t(PrayerCalc.MOON_NAMES[mi]));
                moonView.invalidate();
                updateForecasts();
            });
        });
    }

    /**
     * Call every second. Handles clock, countdown, highlight flips and day
     * rollover. Each section is guarded on its own: a failure in one (a
     * bad event string, a weather hiccup) must never freeze the clock,
     * the countdown or the rest of the screen for the next second.
     */
    public void tick() {
        try {
            Calendar c = Calendar.getInstance();
            if (!PrayerCalc.dayKey(c).equals(currentDay)) {
                refreshDay();
                return;
            }
            long now0 = System.currentTimeMillis();
            if (winEndMs > 0 && (now0 >= winEndMs || now0 < winStartMs)) {
                refreshDay();
                return;
            }
        } catch (Exception ignored) {}

        try { clockView.setText(Lang.clock(new Date(), true)); } catch (Exception ignored) {}

        try {
            Context ctx = ctx();
            long now = System.currentTimeMillis();
            PrayerCalc.NextPrayer np = PrayerCalc.next(ctx, now);

            // timeline: which of the 6 nodes is next (-1 when the day is done)
            int next6 = -1;
            for (int i = 0; i < 6; i++) {
                if (nodeMs[i] > now) { next6 = i; break; }
            }
            timeline.setNow(now, next6);

            // next-prayer pill: "🕌 Isha in 00:32", plus the elapsed current prayer
            countdownView.setText(Lang.t("🕌 " + PrayerCalc.name(ctx, np.prayer)
                    + " in " + formatHM(np.atMillis - now)));
        } catch (Exception ignored) {}

        try {
            long now = System.currentTimeMillis();
            updatePhase(now);
            elapsedView.setText(elapsedText());
            elapsedView.setTextColor(0xFFB0BEC5);
        } catch (Exception ignored) {}

        try { updateEventLine(System.currentTimeMillis()); } catch (Exception ignored) {}
        try { updateFridayCard(ctx()); } catch (Exception ignored) {}

        try { updateWeather(ctx(), System.currentTimeMillis()); } catch (Exception ignored) {}

        try {
            Context ctx = ctx();
            long now = System.currentTimeMillis();
            Calendar c = Calendar.getInstance();
            if (PrayerCalc.isRamadan(ctx) && todayTimes != null) {
                long fajr = PrayerCalc.toMillis(todayTimes[0], c);
                long maghrib = PrayerCalc.toMillis(todayTimes[4], c);
                ramadanCard.setVisibility(View.VISIBLE);
                ramadanView.setText(Lang.t(now < fajr
                        ? "🌙 Suhoor ends " + PrayerCalc.formatTime(ctx, todayTimes[0])
                                + " · in " + formatHM(fajr - now)
                        : now < maghrib
                                ? "🌙 Iftar " + PrayerCalc.formatTime(ctx, todayTimes[4])
                                        + " · in " + formatHM(maghrib - now)
                                : "🌙 Iftar time — تقبل الله"));
                updateExpandedRamadan(ctx, now, fajr, maghrib);
            } else {
                ramadanCard.setVisibility(View.GONE);
            }
        } catch (Exception ignored) {}
    }

    /** Enrich the existing Ramadan card only when explicitly enabled. No new controls. */
    private void updateExpandedRamadan(Context ctx, long now,
                                       long fajr, long maghrib) {
        boolean expanded = new Prefs(ctx).expandedRamadan();
        ramadanDetails.setVisibility(expanded ? View.VISIBLE : View.GONE);
        fastingProgress.setVisibility(expanded && RamadanWindow.isFasting(now, fajr, maghrib)
                ? View.VISIBLE : View.GONE);
        if (!expanded) return;
        int[] hijri = PrayerCalc.hijriToday(ctx);
        String details = Lang.t("Ramadan") + " " + Lang.num(Integer.toString(hijri[0]));
        // Duration and progress use actual timestamps, including on a DST transition.
        if (maghrib > fajr) {
            details += " · " + Lang.t("Fasting duration") + " " + formatHM(maghrib - fajr);
            if (RamadanWindow.isFasting(now, fajr, maghrib)) {
                int progress = RamadanWindow.progress(now, fajr, maghrib);
                fastingProgress.setVisibility(View.VISIBLE);
                fastingProgress.setProgress(progress);
                fastingProgress.setContentDescription(Lang.t("Fasting progress") + " "
                        + Lang.num(Integer.toString(progress / 10)) + "%");
            }
        }
        if (now >= maghrib) {
            // Do not advertise a Ramadan fast for Shawwal 1.
            if (tomorrowIsRamadan) {
                details = Lang.t("Next Suhoor ends") + " " + PrayerCalc.formatTime(ctx, tomorrowFajrTime)
                        + " · " + Lang.t("in") + " " + formatHM(tomorrowFajrMs - now);
            }
        }
        ramadanDetails.setText(details);
    }
}
