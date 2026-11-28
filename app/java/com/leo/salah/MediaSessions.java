package com.leo.salah;

import android.content.ComponentName;
import android.content.Context;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.provider.Settings;

import java.util.ArrayList;
import java.util.List;

/**
 * Helpers for pausing other apps' media during the athan. Everything here
 * is fail-open: without notification access (or on any error) the lists are
 * empty and callers simply do nothing.
 */
public class MediaSessions {

    /** True when the user has granted this app notification access. */
    public static boolean accessGranted(Context ctx) {
        try {
            String flat = Settings.Secure.getString(ctx.getContentResolver(),
                    "enabled_notification_listeners");
            if (flat == null) return false;
            String pkg = ctx.getPackageName();
            for (String part : flat.split(":")) {
                ComponentName cn = ComponentName.unflattenFromString(part);
                if (cn != null && pkg.equals(cn.getPackageName())) return true;
            }
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    /** Active media sessions belonging to other apps. Empty without access. */
    public static List<MediaController> activeOthers(Context ctx) {
        List<MediaController> out = new ArrayList<>();
        try {
            MediaSessionManager msm = (MediaSessionManager)
                    ctx.getSystemService(Context.MEDIA_SESSION_SERVICE);
            if (msm == null) return out;
            List<MediaController> all = msm.getActiveSessions(
                    new ComponentName(ctx, MediaListenerService.class));
            if (all == null) return out;
            for (MediaController c : all) {
                if (c != null && !ctx.getPackageName().equals(c.getPackageName()))
                    out.add(c);
            }
        } catch (Exception ignored) {}
        return out;
    }

    /** Subset of activeOthers() that is currently playing. */
    public static List<MediaController> playingOthers(Context ctx) {
        List<MediaController> out = new ArrayList<>();
        for (MediaController c : activeOthers(ctx)) {
            try {
                PlaybackState st = c.getPlaybackState();
                if (st != null && st.getState() == PlaybackState.STATE_PLAYING)
                    out.add(c);
            } catch (Exception ignored) {}
        }
        return out;
    }

    public static boolean isPlaying(MediaController c) {
        try {
            PlaybackState st = c.getPlaybackState();
            return st != null && st.getState() == PlaybackState.STATE_PLAYING;
        } catch (Exception e) {
            return false;
        }
    }

    public static void pause(MediaController c) {
        try { c.getTransportControls().pause(); } catch (Exception ignored) {}
    }

    public static void play(MediaController c) {
        try { c.getTransportControls().play(); } catch (Exception ignored) {}
    }

    // ---- shared manual pause (overlay button + athan notification) ----
    // Static so the state survives the overlay service stopping: the kept
    // athan notification can still resume exactly what was paused by hand.

    private static MediaController manualPaused;

    /** The session paused by hand via the overlay button or notification. */
    public static MediaController manualPaused() { return manualPaused; }

    public static void setManualPaused(MediaController c) { manualPaused = c; }

    /** True when the manual toggle should offer "Resume media". */
    public static boolean hasManualPaused() {
        return manualPaused != null && !isPlaying(manualPaused);
    }

    /**
     * Manual toggle used by the athan notification: resume the session we
     * paused by hand, or pause the first other app that is playing now.
     * Returns true if a session is paused by hand after the call.
     * Fail-open: without notification access nothing happens.
     */
    public static boolean toggleManualPause(Context ctx) {
        try {
            if (!accessGranted(ctx)) return hasManualPaused();
            if (manualPaused != null) {
                play(manualPaused);
                manualPaused = null;
                return false;
            }
            List<MediaController> playing = playingOthers(ctx);
            if (!playing.isEmpty()) {
                manualPaused = playing.get(0);
                pause(manualPaused);
                return true;
            }
            return false;
        } catch (Exception e) {
            return hasManualPaused();
        }
    }
}
