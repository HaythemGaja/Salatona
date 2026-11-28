package com.leo.salah;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.Calendar;

/** Fired by AlarmManager at prayer time (or pre-reminder). Keeps the alarm chain rolling. */
public class AthanAlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent in) {
        // keep the rolling 2-day horizon scheduled
        try { AthanScheduler.scheduleAll(ctx); } catch (Exception ignored) {}

        // Stale delivery guard: if the device was off or in standby through
        // the prayer time, AlarmManager delivers the queued alarms in a
        // burst at wake — without this check every missed athan would play
        // one after another. More than AthanTiming.GRACE_MS late: skip the
        // alert entirely; the reschedule above already armed the next one.
        long when = in.getLongExtra("when", -1);
        if (when <= 0) when = deriveWhen(ctx, in); // alarms armed by v2.2-
        if (when > 0 && !AthanTiming.shouldPlayAthan(when, System.currentTimeMillis())) {
            return;
        }

        int prayer = in.getIntExtra("prayer", 3);
        boolean pre = in.getBooleanExtra("pre", false);
        Intent svc = new Intent(ctx, AthanOverlayService.class);
        svc.putExtra("prayer", prayer);
        svc.putExtra("pre", pre);
        String kind = in.getStringExtra("kind");
        if (kind != null) svc.putExtra("kind", kind);
        try {
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(svc);
            else ctx.startService(svc);
        } catch (Exception e) {
            // last resort: just reschedule already done above
        }
    }

    /**
     * Scheduled time for alarms armed before the "when" extra existed:
     * today's time for the prayer (minus the pre-reminder offset). Gentle
     * reminders cannot be derived — they play as before.
     */
    private long deriveWhen(Context ctx, Intent in) {
        try {
            if (in.getStringExtra("kind") != null) return -1;
            int prayer = in.getIntExtra("prayer", 3);
            Calendar day = Calendar.getInstance();
            double[] t = PrayerCalc.timesFor(ctx, day.get(Calendar.YEAR),
                    day.get(Calendar.MONTH) + 1, day.get(Calendar.DAY_OF_MONTH));
            long at = PrayerCalc.toMillis(t[PrayerCalc.TIME_IDX[prayer]], day);
            if (in.getBooleanExtra("pre", false))
                at -= new Prefs(ctx).preMin() * 60_000L;
            return at;
        } catch (Exception e) {
            return -1;
        }
    }
}
