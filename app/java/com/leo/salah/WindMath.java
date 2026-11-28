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
     * wind speed: a 10 km/h breeze moves a cloud ~4 px/s across the sky,
     * 40 km/h ~16 px/s. Calm air still drifts a touch (0.15 px/frame).
     * The old fixed per-kind speeds (up to 9 px/frame = 64 px/s) made
     * clouds race across the screen faster than any real wind.
     */
    public static float cloudDriftPxPerFrame(float speedKmh) {
        return Math.min(2.5f, 0.15f + Math.max(0f, speedKmh) * 0.057f);
    }

    /** Wind-streak speed in px per frame, from the real wind speed. */
    public static float windStreakPxPerFrame(float speedKmh) {
        return 6f + Math.max(0f, speedKmh) * 0.45f;
    }

    /** Speed at which the lean/sway reach full strength. */
    private static final float FULL_KMH = 40f;

    /**
     * Lean strength 0..1 for a wind speed: calm (&lt;5 km/h) is nearly zero,
     * 30 km/h is strong, {@value #FULL_KMH}+ is full.
     */
    public static float leanAmount(float speedKmh) {
        if (speedKmh <= 2f) return 0f;
        float f = (speedKmh - 2f) / (FULL_KMH - 2f);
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

    /** Sway amplitude as a fraction of the max lean offset, 0..1. */
    public static float swayAmp(float speedKmh) {
        if (speedKmh <= 2f) return 0f;
        return 0.12f + leanAmount(speedKmh) * 0.55f;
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
