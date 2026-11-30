package com.leo.salah;

/**
 * Pure wind maths shared by the sky scene (tree/grass lean and sway,
 * clouds, streaks, rain, snow, fog) and the timeline (wind direction
 * arrow). No Android dependencies so the headless tests can exercise it
 * directly.
 *
 * Directions follow Open-Meteo: wind_direction_10m is the direction the
 * wind comes FROM, in degrees (0 = north, 90 = east). Things in the
 * scene lean the way the wind blows TOWARD, i.e. from + 180°.
 *
 * ONE shared scale (v2.8 revision, Haythem's correction of the v2.8
 * deadbands): {@link #windFactor} maps wind speed linearly to 0..1
 * over 0..100 km/h — no flat zones, so 3 km/h is visibly slower than
 * 6, 6 slower than 8, 9, 10, 11, …, 100 km/h. Every element's movement
 * is its maximum times that factor, so all of them scale together and
 * stay strictly increasing in speed. 0 km/h is still (factor 0);
 * 6 km/h stays slow in absolute terms (cloud drift 0.15 px/frame,
 * ~1 px/s, ~30 min to cross a 1920 px screen — the "nearly move"
 * he asked for); 100 km/h is fast but capped (clouds cross in
 * ~1.8 min, never the old fixed 9 px/frame = 64 px/s race).
 *
 * The single exception is sway *frequency* ({@link #swaySpeed}):
 * rhythm is perceived differently from velocity — a linear phase
 * speed would freeze the sway to a ~55 s period at 6 km/h, so the
 * trees would look dead rather than nearly still. It uses the
 * square root of the factor instead: still strictly increasing,
 * ~13 s period at 6 km/h, ~3.3 s at 100 km/h. Amplitude (what the
 * eye actually reads as "how much it moves") stays linear.
 */
public final class WindMath {

    private WindMath() {}

    /**
     * The shared wind scale: 0 at calm, 1 at 100 km/h (storm force),
     * linear in between, clamped above 100 and below 0. Strictly
     * increasing on [0, 100]. NaN propagates (filed B3 — unreachable
     * from Open-Meteo JSON, which has no NaN literal).
     */
    public static float windFactor(float speedKmh) {
        if (speedKmh <= 0f) return 0f;
        if (speedKmh >= 100f) return 1f;
        return speedKmh / 100f;
    }

    /**
     * Cloud drift in px per animation frame (~140 ms tick). Linear in
     * the wind: 0 at calm, 0.15 at 6 km/h (~1 px/s), 0.25 at 10 km/h,
     * 1.0 at 40 km/h (~7 px/s), 2.5 at 100 km/h (~18 px/s).
     */
    public static float cloudDriftPxPerFrame(float speedKmh) {
        return 2.5f * windFactor(speedKmh);
    }

    /**
     * Wind-streak speed in px per frame. Streaks are rushing air, so
     * they run faster than the clouds: 1.2 at 6 km/h (~9 px/s),
     * 2 at 10 km/h, 8 at 40 km/h, 20 at 100 km/h (~143 px/s).
     */
    public static float windStreakPxPerFrame(float speedKmh) {
        return 20f * windFactor(speedKmh);
    }

    /**
     * Fog-band drift in px per frame. Fog is heavy air: it crawls at
     * half the cloud speed — 0.075 at 6 km/h, 1.25 at 100 km/h.
     */
    public static float fogDriftPxPerFrame(float speedKmh) {
        return 0.5f * cloudDriftPxPerFrame(speedKmh);
    }

    /**
     * Advance a fog band's wrapped crawl offset by one animation frame
     * (see SkyView.drawFog). The offset is ACCUMULATED, not recomputed
     * as frame*drift (review N1): when the wind changes, the band moves
     * by one frame's new drift instead of teleporting by up to 0.2*width
     * in a single frame. The wrap period is the band spacing, 0.2*width.
     *
     * N2: the period is floored at 1 px, so a zero-width view can never
     * produce NaN from a modulo by zero. A non-finite drift (B3,
     * unreachable from Open-Meteo JSON) leaves the offset untouched
     * instead of poisoning it, and a non-finite offset resets to 0 —
     * the result is always finite and in [0, period).
     */
    public static float advanceFogOffset(float offset, float driftPxPerFrame,
                                         float widthPx) {
        float period = Math.max(1f, widthPx * 0.2f);
        if (!Float.isFinite(offset)) offset = 0f;
        float next = Float.isFinite(driftPxPerFrame)
                ? offset + driftPxPerFrame : offset;
        next %= period;
        if (next < 0f) next += period;
        return next;
    }

    /** Lean strength 0..1: 0 at calm, 0.06 at 6 km/h, 0.4 at 40 km/h, full at 100 km/h. */
    public static float leanAmount(float speedKmh) {
        return windFactor(speedKmh);
    }

    /**
     * Signed horizontal lean -1..1 for the landscape scene: positive leans
     * right (wind blowing toward the east side of the screen), negative left.
     * A pure north/south wind has no sideways lean on a side view.
     */
    public static float leanX(float speedKmh, float dirFromDeg) {
        if (dirFromDeg < 0) return 0f;
        double towardRad = Math.toRadians(dirFromDeg + 180.0);
        return (float) (Math.sin(towardRad) * leanAmount(speedKmh));
    }

    /**
     * Sway phase advance per animation frame (~140 ms tick). The one
     * deliberate exception to the linear scale (see the class note):
     * the square root of the factor, so the rhythm stays alive in a
     * light breeze — ~19 s period at 3 km/h, ~13 s at 6 km/h,
     * ~7 s at 20 km/h, ~5 s at 40 km/h, ~3.3 s at 100 km/h.
     * Amplitude, not frequency, is what makes the trees look still
     * at low wind (see {@link #swayAmp}).
     */
    public static float swaySpeed(float speedKmh) {
        return 0.27f * (float) Math.sqrt(windFactor(speedKmh));
    }

    /**
     * Sway amplitude as a fraction of the max lean offset, 0..1:
     * 0 at calm, 0.04 at 6 km/h (nearly still), 0.134 at 20 km/h,
     * 0.268 at 40 km/h, 0.67 at 100 km/h. Always lean*0.67.
     */
    public static float swayAmp(float speedKmh) {
        return leanAmount(speedKmh) * 0.67f;
    }

    /**
     * Rain horizontal drift in px per frame: the wind pushes each
     * drop sideways in proportion to its fall speed, so the streak
     * slants with the wind. Signed by the wind's east-west component
     * (see {@link #leanX}): 0 for a north/south wind or calm air,
     * up to 0.8x the fall speed in a 100 km/h east/west gale.
     * Draw the drop's streak along its velocity vector and it stays
     * continuous at any speed (see SkyView.drawRain).
     */
    public static float rainDriftPxPerFrame(float speedKmh, float dirFromDeg,
                                            float fallPxPerFrame) {
        return leanX(speedKmh, dirFromDeg) * fallPxPerFrame * 0.8f;
    }

    /**
     * Snow horizontal drift in px per frame, on top of the flakes'
     * own flutter. Snow falls slowly so the wind dominates it:
     * 0.84 at 6 km/h (~6 px/s, a gentle sideways wander), 2.8 at
     * 20 km/h, 5.6 at 40 km/h, 14 at 100 km/h (~100 px/s — a
     * blizzard, flakes blown nearly horizontal). Signed by the
     * wind's east-west component; 0 for a north/south wind or calm.
     */
    public static float snowDriftPxPerFrame(float speedKmh, float dirFromDeg) {
        return 14f * leanX(speedKmh, dirFromDeg);
    }

    /**
     * Arrow for the direction the wind blows TOWARD (8-point), e.g. a wind
     * from the west (270°) blows east, so "→". "" when direction unknown.
     */
    public static String arrowFor(float dirFromDeg) {
        if (dirFromDeg < 0) return "";
        String[] arrows = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};
        double toward = (dirFromDeg + 180.0) % 360.0;
        int idx = (int) Math.round(toward / 45.0) % 8;
        return arrows[idx];
    }
}
