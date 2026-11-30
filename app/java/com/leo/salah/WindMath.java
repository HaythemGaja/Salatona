package com.leo.salah;

/**
 * Pure wind maths shared by the sky scene (tree/grass lean and sway) and the
 * timeline (wind direction arrow). No Android dependencies so the headless
 * tests can exercise it directly.
 *
 * Directions follow Open-Meteo: wind_direction_10m is the direction the wind
 * comes FROM, in degrees (0 = north, 90 = east). Things in the scene lean
 * the way the wind blows TOWARD, i.e. from + 180°.
 */
public final class WindMath {

    private WindMath() {}

    /**
     * Cloud drift in px per animation frame (~140 ms tick), from the real
     * wind speed. A light breeze barely moves a cloud: below 8 km/h the
     * drift is just the calm-air 0.15 px/frame (~1 px/s), and only above
     * that does the wind add to it — 40 km/h is ~14 px/s, still well
     * under the old fixed per-kind speeds (up to 9 px/frame = 64 px/s)
     * that made clouds race across the screen faster than any real wind.
     */
    public static float cloudDriftPxPerFrame(float speedKmh) {
        return Math.min(2.5f, 0.15f + Math.max(0f, speedKmh - 8f) * 0.057f);
    }

    /**
     * Wind-streak speed in px per frame, from the real wind speed. Below
     * 6 km/h the streaks crawl at 3 px/frame (~21 px/s); a 40 km/h gale
     * is 20 px/frame. The old 6 + speed*0.45 already streaked at
     * ~62 px/s in a 6 km/h breeze.
     */
    public static float windStreakPxPerFrame(float speedKmh) {
        return 3f + Math.max(0f, speedKmh - 6f) * 0.5f;
    }

    /** Speed at which the lean/sway reach full strength. */
    private static final float FULL_KMH = 40f;

    /**
     * Lean strength 0..1 for a wind speed: at or below 8 km/h the trees
     * and grass do not lean at all (a 6 km/h breeze is near-still),
     * 24 km/h is half lean, {@value #FULL_KMH}+ is full.
     */
    public static float leanAmount(float speedKmh) {
        if (speedKmh <= 8f) return 0f;
        float f = (speedKmh - 8f) / (FULL_KMH - 8f);
        return Math.max(0f, Math.min(1f, f));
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
     * Sway phase advance per animation frame (~140 ms tick). Slow on
     * purpose: a real tree sways over several seconds, not once a second.
     * Calm air is a near-still 17 s period; a 40 km/h gale is ~3 s.
     */
    public static float swaySpeed(float speedKmh) {
        return 0.05f + leanAmount(speedKmh) * 0.22f;
    }

    /**
     * Sway amplitude as a fraction of the max lean offset, 0..1. No lean,
     * no sway: at or below 8 km/h the trees and grass are still, and the
     * amplitude grows with the lean to full at a 40 km/h gale. (The old
     * 0.12 base amplitude swayed visibly even in calm air.)
     */
    public static float swayAmp(float speedKmh) {
        return leanAmount(speedKmh) * 0.67f;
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
