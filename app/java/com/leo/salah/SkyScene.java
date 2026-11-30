package com.leo.salah;

/**
 * Two-hour sky variant (v2.8). The scene still follows the current prayer
 * (dawn/day/golden/dusk/night), but its brightness now also steps every
 * 2 hours, so the background visibly changes more often than once a salah
 * — the Isha scene used to sit unchanged for ~12 h overnight.
 *
 * The variant is deliberately brightness-only, never a different scene:
 * cycling the painters out of order (night at noon, golden at 3 AM, a
 * sun in a starry sky) would look wrong. Three variants cycle every
 * 6 hours: 0 = as painted, 1 = a touch brighter, 2 = a touch dimmer.
 * Pure (no Android dependencies) so the headless tests exercise it.
 */
public final class SkyScene {

    private SkyScene() {}

    /** Variant 0..2 for an hour of day; changes at every 2-hour boundary. */
    public static int variantForHour(int hour) {
        int h = ((hour % 24) + 24) % 24;
        return (h / 2) % 3;
    }

    /** Brightness factor for a variant: 0 = 1.00, 1 = 1.12, 2 = 0.88. */
    public static float brightnessForVariant(int variant) {
        switch (((variant % 3) + 3) % 3) {
            case 1: return 1.12f;
            case 2: return 0.88f;
            default: return 1.0f;
        }
    }

    /** Brightness factor for an hour of day. */
    public static float brightnessForHour(int hour) {
        return brightnessForVariant(variantForHour(hour));
    }

    /**
     * Scale a colour's RGB channels by a factor, keeping alpha and
     * clamping each channel at 255. Used by SkyView.gradient() so the
     * 2-hour variant tints the whole sky without repainting the scene.
     */
    public static int scaleColor(int color, float factor) {
        int a = (color >> 24) & 0xFF;
        int r = Math.min(255, Math.max(0, Math.round(((color >> 16) & 0xFF) * factor)));
        int g = Math.min(255, Math.max(0, Math.round(((color >> 8) & 0xFF) * factor)));
        int b = Math.min(255, Math.max(0, Math.round((color & 0xFF) * factor)));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
