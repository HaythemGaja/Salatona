package com.leo.salah;

import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

/**
 * Actions on the athan notification: pause/resume other apps' media by
 * hand, and dismiss the notification itself. These are the manual fallback
 * for the automatic media pause — they work whether or not the athan
 * overlay is on screen, and they never start or stop the athan audio.
 *
 * <p>Dismiss is only offered on the KEPT notification after the athan
 * ends (the service is gone by then, so it just cancels a plain
 * notification). During the athan the notification is ongoing with a
 * "Stop athan" action instead — see AthanNotifPolicy: the old Dismiss
 * cancelled the foreground notification, which on this box stops the
 * foreground service and the athan with it.
 */
public class AthanNotifReceiver extends BroadcastReceiver {

    public static final String ACTION_TOGGLE_MEDIA = "com.leo.salah.NOTIF_TOGGLE_MEDIA";
    public static final String ACTION_DISMISS = "com.leo.salah.NOTIF_DISMISS";

    @Override
    public void onReceive(Context ctx, Intent in) {
        if (in == null || in.getAction() == null) return;
        try {
            if (ACTION_TOGGLE_MEDIA.equals(in.getAction())) {
                if (!MediaSessions.accessGranted(ctx)) {
                    Toast.makeText(ctx, Lang.t("Notification access needed"),
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                boolean hadManual = MediaSessions.hasManualPaused();
                boolean hadPlaying = !MediaSessions.playingOthers(ctx).isEmpty();
                MediaSessions.toggleManualPause(ctx);
                if (!hadManual && !hadPlaying && !AthanOverlayService.hasAutoPaused()) {
                    // Nothing Salatona can pause — amplayer (IPTV Smarters)
                    // exposes no MediaSession and ignores audio focus, so
                    // say so instead of failing silent: the user stops IPTV
                    // himself while the athan keeps playing.
                    Toast.makeText(ctx, Lang.t("No media to pause — stop it in the player app"),
                            Toast.LENGTH_SHORT).show();
                }
                refresh(ctx); // action label flips Pause <-> Resume
            } else if (ACTION_DISMISS.equals(in.getAction())) {
                // Kept notification only (the service is gone): just cancel
                // the plain notification. Never touches athan audio or
                // scheduling, and never stops the service.
                // N1 guard: a stale Dismiss broadcast landing in the same
                // instant a new athan starts must not cancel the live
                // foreground notification.
                if (!AthanOverlayService.isForegroundNotif()) {
                    AthanOverlayService.requestNotifDismiss();
                    NotificationManager nm = (NotificationManager)
                            ctx.getSystemService(Context.NOTIFICATION_SERVICE);
                    if (nm != null) nm.cancel(AthanOverlayService.NOTIF_ID);
                }
            }
        } catch (Exception ignored) {}
    }

    /** Re-post the athan notification so its media action label is current. */
    private void refresh(Context ctx) {
        try {
            NotificationManager nm = (NotificationManager)
                    ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(AthanOverlayService.NOTIF_ID,
                    AthanOverlayService.buildMediaNotif(ctx));
        } catch (Exception ignored) {}
    }
}
