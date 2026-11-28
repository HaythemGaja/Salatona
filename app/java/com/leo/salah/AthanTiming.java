package com.leo.salah;

/**
 * Pure delivery-time maths for athan alarms. No Android dependencies so the
 * headless tests can exercise it directly.
 *
 * Alarms can be delivered late — the TV was in standby or off through one
 * or more prayer times and every queued alarm fires in a burst at wake.
 * An athan delivered long after its prayer time must be skipped, not
 * played: nobody wants yesterday's Maghrib announced at boot.
 */
public final class AthanTiming {

    private AthanTiming() {}

    /** How late an athan may be delivered and still play. */
    public static final long GRACE_MS = 5 * 60_000L;

    /**
     * True when an athan scheduled for {@code scheduledMs} should still be
     * played at {@code nowMs}: on time, early, or at most {@link #GRACE_MS}
     * late. Unknown schedule (scheduledMs &lt;= 0) never plays.
     */
    public static boolean shouldPlayAthan(long scheduledMs, long nowMs) {
        if (scheduledMs <= 0) return false;
        return nowMs - scheduledMs <= GRACE_MS;
    }
}
