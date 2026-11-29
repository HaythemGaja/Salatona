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

    /** Delivery verdicts returned by {@link #verdict}. */
    public static final int PLAY = 0;
    public static final int SKIP_STALE = 1;
    public static final int SKIP_UNKNOWN = 2;

    /**
     * Verdict for an athan scheduled for {@code scheduledMs} delivered at
     * {@code nowMs}: {@link #PLAY} when on time, early, or at most
     * {@link #GRACE_MS} late; {@link #SKIP_STALE} when delivered later than
     * that; {@link #SKIP_UNKNOWN} when the schedule is unknown
     * (scheduledMs &lt;= 0).
     */
    public static int verdict(long scheduledMs, long nowMs) {
        if (scheduledMs <= 0) return SKIP_UNKNOWN;
        return nowMs - scheduledMs <= GRACE_MS ? PLAY : SKIP_STALE;
    }

    /**
     * True when an athan scheduled for {@code scheduledMs} should still be
     * played at {@code nowMs}: on time, early, or at most {@link #GRACE_MS}
     * late. Unknown schedule (scheduledMs &lt;= 0) never plays.
     */
    public static boolean shouldPlayAthan(long scheduledMs, long nowMs) {
        return verdict(scheduledMs, nowMs) == PLAY;
    }
}
