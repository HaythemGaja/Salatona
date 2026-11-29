package com.leo.salah;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** Fired by AlarmManager at prayer time (or pre-reminder). Keeps the alarm chain rolling. */
public class AthanAlarmReceiver extends BroadcastReceiver {

    private static final String CHAN = "athan_chan";
    private static final int FALLBACK_NOTIF_ID = 9911;

    @Override
    public void onReceive(Context ctx, Intent in) {
        // keep the rolling 2-day horizon scheduled
        try { AthanScheduler.scheduleAll(ctx); } catch (Exception ignored) {}

        int prayer = in.getIntExtra("prayer", 3);
        boolean pre = in.getBooleanExtra("pre", false);
        String kind = in.getStringExtra("kind");
        String label = kind != null ? kind
                : PrayerCalc.NAMES[Math.max(0, Math.min(4, prayer))] + (pre ? " (pre)" : "");

        // Stale delivery guard: if the device was off or in standby through
        // the prayer time, AlarmManager delivers the queued alarms in a
        // burst at wake — without this check every missed athan would play
        // one after another. More than AthanTiming.GRACE_MS late: skip the
        // alert entirely; the reschedule above already armed the next one.
        // Every delivery is recorded in Prefs (Settings → Permissions &
        // reliability → "Last athan check") so a missed athan leaves
        // evidence instead of failing silently.
        long when = in.getLongExtra("when", -1);
        if (when <= 0) when = deriveWhen(ctx, in); // alarms armed by v2.2-
        long now = System.currentTimeMillis();
        int v = AthanTiming.verdict(when, now);
        if (v == AthanTiming.SKIP_STALE) {
            record(ctx, label, when, "skipped: delivered too late", now);
            return;
        }
        if (v == AthanTiming.SKIP_UNKNOWN) {
            record(ctx, label, when, "skipped: unknown schedule", now);
            return;
        }

        Intent svc = new Intent(ctx, AthanOverlayService.class);
        svc.putExtra("prayer", prayer);
        svc.putExtra("pre", pre);
        if (kind != null) svc.putExtra("kind", kind);
        if (tryStart(ctx, svc)) {
            record(ctx, label, when, "played", now);
            return;
        }
        // The overlay service could not be started either way: record the
        // failure and at least surface a visible alert.
        record(ctx, label, when, "FAILED to start service", now);
        postFallbackNotification(ctx, label);
    }

    /** Start the overlay service, falling back to the other start method once. */
    private boolean tryStart(Context ctx, Intent svc) {
        try {
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(svc);
            else ctx.startService(svc);
            return true;
        } catch (Exception ignored) {}
        try {
            if (Build.VERSION.SDK_INT >= 26) ctx.startService(svc);
            else ctx.startService(svc);
            return true;
        } catch (Exception ignored) {}
        return false;
    }

    /** Last-resort visible alert when the athan service cannot be started. */
    private void postFallbackNotification(Context ctx, String label) {
        try {
            NotificationManager nm =
                    (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationChannel ch = new NotificationChannel(CHAN, "Athan",
                        NotificationManager.IMPORTANCE_HIGH);
                ch.setDescription("Athan playback and prayer alerts");
                nm.createNotificationChannel(ch);
            }
            Intent open = new Intent(ctx, MainActivity.class);
            open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent pi = PendingIntent.getActivity(ctx, FALLBACK_NOTIF_ID, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(ctx, CHAN)
                    : new Notification.Builder(ctx);
            b.setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                    .setContentTitle(label + " Athan")
                    .setContentText("Athan alert — tap to open Salatona")
                    .setContentIntent(pi)
                    .setAutoCancel(true);
            if (Build.VERSION.SDK_INT >= 26) {
                try { b.setFullScreenIntent(pi, true); } catch (Exception ignored) {}
            }
            nm.notify(FALLBACK_NOTIF_ID, b.build());
        } catch (Exception ignored) {}
    }

    /** Persist the one-line delivery record shown in Settings. */
    private static void record(Context ctx, String label, long when, String outcome, long now) {
        try {
            String s = label
                    + " · scheduled " + (when > 0 ? fmt(when, "HH:mm") : "--:--")
                    + " · " + outcome
                    + " · at " + fmt(now, "HH:mm:ss");
            Prefs p = new Prefs(ctx);
            p.setLastAthanCheck(s);
            p.setLastAthanCheckMs(now);
        } catch (Exception ignored) {}
    }

    private static String fmt(long ms, String pattern) {
        return new SimpleDateFormat(pattern, Locale.US).format(new Date(ms));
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
