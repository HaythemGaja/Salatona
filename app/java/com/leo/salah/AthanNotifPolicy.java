package com.leo.salah;

/**
 * Pure policy for the athan notification: dismissing it must never stop
 * the athan. No Android dependencies, so the headless tests exercise it.
 *
 * <p>Background: the old notification had a "Dismiss" action that cancelled
 * the foreground notification (NotificationManager.cancel). On this box
 * (Xiaomi Mi Box) that removes the foreground notification, and the system
 * then stops the foreground service — and the athan with it. So during the
 * athan there is deliberately NO Dismiss action: the notification is
 * ongoing and the only way to stop the athan from it is the explicit
 * "Stop athan" action (or Dismiss on the on-screen overlay). After the
 * athan ends, the kept notification is a plain notification whose Dismiss
 * only cancels it — the service is already gone by then.
 *
 * <p>Demoting the service instead (stopForeground on dismiss) was
 * considered and rejected: Xiaomi kills demoted background services within
 * a minute, which would stop the athan anyway. Keeping the service
 * foreground for the 2–3 minutes of the athan is the robust behaviour.
 *
 * <p>Media note: IPTV Smarters plays through amplayer, a native player
 * that exposes no MediaSession and ignores audio focus, so Salatona
 * cannot pause it (the Pause-media action is best-effort via
 * MediaSessions). The athan keeps playing and the user stops IPTV
 * himself — that decoupling is the deliverable, not a media pause.
 */
public final class AthanNotifPolicy {

    private AthanNotifPolicy() {}

    /** Dismissing the athan notification never stops the athan. */
    public static boolean dismissStopsAthan() { return false; }

    /** The notification is ongoing while the athan plays: it cannot be
     * swiped away, and there is no Dismiss action on it. */
    public static boolean foregroundNotifOngoing() { return true; }

    /**
     * Keep the notification after the athan ends (the finishAll logic):
     * only when the athan itself played to completion, it was not a
     * pre-reminder or a gentle reminder, the user never asked to drop it,
     * and the "keep notification" setting is on.
     */
    public static boolean keepNotifAfterAthan(boolean audioFinished, boolean pre,
            String kind, boolean notifDismissRequested, boolean keepPref) {
        return audioFinished && !pre && kind == null
                && !notifDismissRequested && keepPref;
    }
}
