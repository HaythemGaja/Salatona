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
                MediaSessions.toggleManualPause(ctx);
                refresh(ctx); // action label flips Pause <-> Resume
            } else if (ACTION_DISMISS.equals(in.getAction())) {
                // Never touches athan audio or scheduling: if the athan is
                // still playing (foreground notification, cannot be swiped
                // or cancelled yet) the service drops it when the athan
                // ends instead of keeping it.
                AthanOverlayService.requestNotifDismiss();
                NotificationManager nm = (NotificationManager)
                        ctx.getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null) nm.cancel(AthanOverlayService.NOTIF_ID);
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
