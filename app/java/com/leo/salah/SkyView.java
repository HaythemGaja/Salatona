package com.leo.salah;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

import java.util.Random;

import static com.leo.salah.Weather.CLEAR;
import static com.leo.salah.Weather.CLOUDY;
import static com.leo.salah.Weather.DRIZZLE;
import static com.leo.salah.Weather.FOG;
import static com.leo.salah.Weather.PARTLY;
import static com.leo.salah.Weather.RAIN;
import static com.leo.salah.Weather.SNOW;
import static com.leo.salah.Weather.STORM;
import static com.leo.salah.Weather.WIND;

/**
 * Prayer-driven sky. The scene follows the CURRENT prayer, not the clock:
 * Fajr = dawn with a rising sun, Dhuhr = high midday sun, Asr = golden
 * afternoon with a descending sun, Maghrib = sunset, Isha = night with
 * moon and stars. The sun/moon travel as the prayer period progresses.
 * Since v2.8 the scene's brightness also steps every 2 hours (see
 * SkyScene / setBrightness), so the background changes more often than
 * once a salah without ever painting the wrong time of day.
 *
 * Live weather overlays (clouds, rain, snow, fog, wind streaks, lightning)
 * come from the cached Open-Meteo feed via setWeatherKind().
 */
public class SkyView extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private float[] sx, sy, sr, sa;       // stars
    private float[] cx, cy, cs;           // clouds (x, y, scale)
    private float[] dx, dy, ds;           // rain/snow drops (x, y, speed)
    private float[] wx, wy;               // wind streaks
    private float[] tx, tScale, tPhase;   // trees (x fraction, scale, sway phase)
    private float[] gx, gH, gPhase;       // grass blades (x fraction, height, phase)
    private Path farMountains, nearMountains;
    private int w, h;

    private int prayer = 4;               // current prayer 0..4
    private float progress;               // 0..1 through the prayer period
    private float brightness = 1f;        // 2-hour sky variant factor (v2.8)
    private int weatherKind = CLEAR;
    private float windKmh;                // current wind speed (for tree/grass lean)
    private float windDirDeg = -1;        // direction wind comes FROM; -1 unknown
    private int flash;                    // lightning frames remaining
    private long frame;                   // animation frame counter
    private float fogOffset;              // accumulated fog crawl, px (wraps at 0.2*w)
    private final Random animRnd = new Random();

    public SkyView(Context c) {
        super(c);
    }

    /** Current prayer index (0 Fajr .. 4 Isha) + 0..1 progress to next prayer. */
    public void setPhase(int prayerIdx, float prog) {
        prayer = Math.max(0, Math.min(4, prayerIdx));
        progress = Math.max(0f, Math.min(1f, prog));
        invalidate();
    }

    /**
     * 2-hour sky variant brightness (v2.8): scales the sky gradient so
     * the background steps every 2 hours instead of only at each salah.
     * The scene itself (which prayer, sun/moon position) is untouched.
     */
    public void setBrightness(float f) {
        brightness = Math.max(0.5f, Math.min(1.5f, f));
        invalidate();
    }

    public void setWeatherKind(int kind) {
        if (kind != weatherKind) {
            weatherKind = kind;
            invalidate();
        }
    }

    /**
     * Current wind for the tree/grass scene: speed in km/h and the direction
     * it comes FROM in degrees (-1 = unknown, trees then lean with the sway
     * only). Trees lean the way the wind blows toward.
     */
    public void setWind(float kmh, float dirFromDeg) {
        if (Math.abs(kmh - windKmh) > 0.5f || Math.abs(dirFromDeg - windDirDeg) > 1f) {
            windKmh = kmh;
            windDirDeg = dirFromDeg;
            invalidate();
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        this.w = w;
        this.h = h;
        Random rnd = new Random(42);
        int n = 140;
        sx = new float[n]; sy = new float[n]; sr = new float[n]; sa = new float[n];
        for (int i = 0; i < n; i++) {
            sx[i] = rnd.nextFloat() * w;
            sy[i] = rnd.nextFloat() * h * 0.62f;
            sr[i] = 1 + rnd.nextFloat() * 2.4f;
            sa[i] = 90 + rnd.nextInt(165);
        }
        cx = new float[7]; cy = new float[7]; cs = new float[7];
        for (int i = 0; i < 7; i++) {
            cx[i] = rnd.nextFloat() * (w + 400) - 200;
            cy[i] = h * (0.06f + rnd.nextFloat() * 0.30f);
            cs[i] = 0.7f + rnd.nextFloat() * 0.9f;
        }
        dx = new float[90]; dy = new float[90]; ds = new float[90];
        for (int i = 0; i < 90; i++) resetDrop(i, rnd, true);
        wx = new float[12]; wy = new float[12];
        for (int i = 0; i < 12; i++) {
            wx[i] = rnd.nextFloat() * w;
            wy[i] = rnd.nextFloat() * h * 0.7f;
        }
        farMountains = ridge(rnd, h * 0.74f, h * 0.10f, 7);
        nearMountains = ridge(new Random(99), h * 0.84f, h * 0.12f, 5);
        Random veg = new Random(7);
        tx = new float[7]; tScale = new float[7]; tPhase = new float[7];
        for (int i = 0; i < tx.length; i++) {
            tx[i] = 0.04f + veg.nextFloat() * 0.92f;
            tScale[i] = 0.7f + veg.nextFloat() * 0.6f;
            tPhase[i] = veg.nextFloat() * 6.28f;
        }
        gx = new float[70]; gH = new float[70]; gPhase = new float[70];
        for (int i = 0; i < gx.length; i++) {
            gx[i] = veg.nextFloat();
            gH[i] = 0.6f + veg.nextFloat() * 0.8f;
            gPhase[i] = veg.nextFloat() * 6.28f;
        }
    }

    private void resetDrop(int i, Random rnd, boolean anywhere) {
        dx[i] = rnd.nextFloat() * (w + 100);
        dy[i] = anywhere ? rnd.nextFloat() * h : -30 - rnd.nextFloat() * 120;
        ds[i] = 0.7f + rnd.nextFloat() * 0.8f;
    }

    private Path ridge(Random rnd, float baseY, float amp, int peaks) {
        Path p = new Path();
        p.moveTo(0, baseY + rnd.nextFloat() * amp * 0.3f);
        float step = (float) w / peaks;
        for (int i = 0; i < peaks; i++) {
            float x = step * (i + 1);
            float y = baseY - rnd.nextFloat() * amp;
            p.lineTo(x - step / 2, y);
            p.lineTo(x, baseY - rnd.nextFloat() * amp * 0.25f);
        }
        p.lineTo(w, baseY);
        p.lineTo(w, h);
        p.lineTo(0, h);
        p.close();
        return p;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (w == 0) return;
        frame++;
        boolean night = prayer == 4;
        switch (prayer) {
            case 0: drawDawnScene(canvas); break;
            case 1: drawDayScene(canvas, false); break;
            case 2: drawDayScene(canvas, true); break;
            case 3: drawDuskScene(canvas); break;
            default: drawNightScene(canvas); break;
        }
        drawClouds(canvas, night);
        mountains(canvas, mountainFar(), mountainNear());
        drawTreesGrass(canvas);
        switch (weatherKind) {
            case DRIZZLE: drawRain(canvas, 40, 10, false); break;
            case RAIN: drawRain(canvas, 90, 22, false); break;
            case STORM: drawRain(canvas, 90, 26, true); break;
            case SNOW: drawSnow(canvas); break;
            case FOG: drawFog(canvas); break;
            case WIND: drawWind(canvas); break;
            default: break;
        }
        if (animated()) postInvalidateDelayed(140);
    }

    private boolean animated() {
        return weatherKind == DRIZZLE || weatherKind == RAIN
                || weatherKind == STORM || weatherKind == SNOW
                || weatherKind == FOG || weatherKind == WIND
                || windKmh >= 3f; // trees and grass sway in any real wind
    }

    // ---------------- trees & grass (wind) ----------------

    private int canopyColor() {
        switch (prayer) {
            case 1: return 0xFF2F6B3C;
            case 2: return 0xFF2A5A34;
            case 0: return 0xFF1C3524;
            case 3: return 0xFF16281C;
            default: return 0xFF0E2416;
        }
    }

    private int grassColor() {
        switch (prayer) {
            case 1: return 0xFF3E7D46;
            case 2: return 0xFF386E3E;
            case 0: return 0xFF24422C;
            case 3: return 0xFF1D3323;
            default: return 0xFF14301D;
        }
    }

    /**
     * Trees and grass along the bottom foreground. Both lean the way the
     * wind blows toward: the sideways lean comes from the wind's east-west
     * component (WindMath.leanX), and each plant sways around that lean
     * with a speed/amplitude that grow with the wind speed. Calm air =
     * upright and still.
     */
    private void drawTreesGrass(Canvas canvas) {
        if (tx == null || gx == null) return;
        float lean = WindMath.leanX(windKmh, windDirDeg);
        float phase = frame * WindMath.swaySpeed(windKmh);
        float amp = WindMath.swayAmp(windKmh);
        float ground = h * 0.995f;

        // grass: curved, tapered blades rooted near the bottom edge, bending
        // with the wind instead of straight sticks
        Path blade = new Path();
        paint.setColor(grassColor());
        for (int i = 0; i < gx.length; i++) {
            float bx = gx[i] * w;
            float by = ground - (i % 5) * h * 0.004f;
            float bh = h * 0.045f * gH[i];
            float sway = (float) Math.sin(phase + gPhase[i]) * amp * 0.45f;
            float tipX = bx + (lean + sway) * bh * 1.1f;
            float tipY = by - bh;
            float bw = Math.max(2.5f, h * 0.006f);
            float midX = bx + (lean + sway) * bh * 0.55f;
            float midY = by - bh * 0.6f;
            blade.reset();
            blade.moveTo(bx - bw * 0.5f, by);
            blade.quadTo(midX - bw * 0.3f, midY, tipX, tipY);
            blade.quadTo(midX + bw * 0.3f, midY, bx + bw * 0.5f, by);
            blade.close();
            canvas.drawPath(blade, paint);
        }

        // trees: trunk + a round, puffy canopy of overlapping circles with a
        // lighter crown, tops pushed by the wind — not stacked triangles
        int trunk = prayer == 4 ? 0xFF0B0E14 : 0xFF3A2A20;
        int canopy = canopyColor();
        int crown = lighten(canopy, 0.18f);
        for (int i = 0; i < tx.length; i++) {
            float bx = tx[i] * w;
            float th = h * 0.17f * tScale[i];
            float by = ground - (i % 3) * h * 0.01f;
            float sway = (float) Math.sin(phase * 0.8f + tPhase[i]) * amp * 0.3f;
            float off = (lean + sway) * 0.38f * th;
            paint.setColor(trunk);
            paint.setStrokeWidth(Math.max(2f, th * 0.045f));
            canvas.drawLine(bx, by, bx + off * 0.45f, by - th * 0.32f, paint);
            float ccx = bx + off;
            float ccy = by - th * 0.62f;
            float r = th * 0.30f;
            paint.setColor(canopy);
            canvas.drawCircle(ccx, ccy, r, paint);
            canvas.drawCircle(ccx - r * 0.75f, ccy + r * 0.30f, r * 0.62f, paint);
            canvas.drawCircle(ccx + r * 0.75f, ccy + r * 0.30f, r * 0.62f, paint);
            paint.setColor(crown);
            canvas.drawCircle(ccx, ccy - r * 0.55f, r * 0.66f, paint);
        }
    }

    /** Move each colour channel a fraction of the way toward white. */
    private static int lighten(int c, float f) {
        int r = (int) (((c >> 16) & 0xFF) + (255 - ((c >> 16) & 0xFF)) * f);
        int g = (int) (((c >> 8) & 0xFF) + (255 - ((c >> 8) & 0xFF)) * f);
        int b = (int) ((c & 0xFF) + (255 - (c & 0xFF)) * f);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private int mountainFar() {
        switch (prayer) {
            case 0: return 0xFF241543;
            case 1: return 0xFF3E6B8A;
            case 2: return 0xFF4A4A55;
            case 3: return 0xFF1E1440;
            default: return 0xFF0A1440;
        }
    }

    private int mountainNear() {
        switch (prayer) {
            case 0: return 0xFF160D2E;
            case 1: return 0xFF2A4A5E;
            case 2: return 0xFF2E2E3A;
            case 3: return 0xFF100B28;
            default: return 0xFF060C28;
        }
    }

    // ---------------- scenes ----------------

    private void drawNightScene(Canvas canvas) {
        gradient(canvas, new int[]{0xFF060B2E, 0xFF0B1E5B, 0xFF1E5AA8, 0xFF3E8FD4},
                new float[]{0f, 0.45f, 0.75f, 1f});
        // moon drifts slowly west as the night progresses
        float mx = w * (0.82f - 0.10f * progress);
        float my = h * (0.16f + 0.05f * (float) Math.sin(progress * Math.PI));
        glow(canvas, mx, my, h * 0.22f, 0x55FFF8E1);
        // phase-accurate moon, not a generic full disc
        MoonDraw.draw(canvas, mx, my, h * 0.035f, PrayerCalc.moonPhaseContinuous(),
                0xFFFFF8E1, 0xFF141B3D);
        stars(canvas, 1.0f);
    }

    private void drawDawnScene(Canvas canvas) {
        gradient(canvas, new int[]{0xFF2B1B4E, 0xFF8E3A6E, 0xFFFF9E5E, 0xFFFFD08A},
                new float[]{0f, 0.45f, 0.75f, 1f});
        // sun rises through the Fajr period
        float x = w * (0.30f + 0.20f * progress);
        float y = h * (0.70f - 0.24f * progress);
        glow(canvas, x, y, h * 0.30f, 0x99FFB45E);
        paint.setColor(0xFFFFE0A3);
        canvas.drawCircle(x, y, h * 0.05f, paint);
        stars(canvas, 0.35f * (1 - progress));
    }

    /** warm=false: Dhuhr midday sun; warm=true: Asr golden descent. */
    private void drawDayScene(Canvas canvas, boolean warm) {
        if (!warm) {
            gradient(canvas, new int[]{0xFF2E7BD6, 0xFF5EA9E8, 0xFF9FD4F5, 0xFFCDEBFA},
                    new float[]{0f, 0.45f, 0.75f, 1f});
        } else {
            gradient(canvas, new int[]{0xFF3A6EA8, 0xFF7FA8C8, 0xFFF0B46A, 0xFFFFD9A0},
                    new float[]{0f, 0.45f, 0.75f, 1f});
        }
        float x, y;
        if (!warm) { // Dhuhr -> Asr: high sun drifting west
            x = w * (0.40f + 0.32f * progress);
            y = h * (0.14f + 0.12f * progress);
        } else {     // Asr -> Maghrib: golden descent toward the horizon
            x = w * (0.66f + 0.20f * progress);
            y = h * (0.28f + 0.30f * progress);
        }
        glow(canvas, x, y, h * 0.26f, warm ? 0x99FFC46A : 0x88FFF3B0);
        paint.setColor(warm ? 0xFFFFD98A : 0xFFFFF176);
        canvas.drawCircle(x, y, h * 0.055f, paint);
    }

    private void drawDuskScene(Canvas canvas) {
        gradient(canvas, new int[]{0xFF1A1B4E, 0xFF6E2A6E, 0xFFFF7E4A, 0xFFFFB45E},
                new float[]{0f, 0.45f, 0.75f, 1f});
        // sun sinks below the horizon through the Maghrib period
        float x = w * 0.5f;
        float y = h * (0.58f + 0.22f * progress);
        int glowAlpha = (int) (0x99 * (1 - progress * 0.7f));
        glow(canvas, x, y, h * 0.30f, (glowAlpha << 24) | 0x00FF8E4A);
        paint.setColor(0xFFFFD08A);
        paint.setAlpha((int) (255 * (1 - progress * 0.85f)));
        canvas.drawCircle(x, y, h * 0.05f, paint);
        paint.setAlpha(255);
        stars(canvas, 0.5f * progress);
    }

    // ---------------- weather ----------------

    private void drawClouds(Canvas canvas, boolean night) {
        int count, alpha;
        switch (weatherKind) {
            case CLEAR: count = 2; alpha = 70; break;
            case PARTLY: count = 4; alpha = 130; break;
            case CLOUDY: count = 7; alpha = 200; break;
            case DRIZZLE:
            case RAIN:
            case STORM: count = 6; alpha = 215; break;
            case SNOW: count = 5; alpha = 185; break;
            case WIND: count = 3; alpha = 110; break;
            case FOG: return; // fog draws its own bands
            default: count = 2; alpha = 70; break;
        }
        int base = night ? 0xFF2A3450 : 0xFFFFFFFF;
        if (weatherKind == RAIN || weatherKind == STORM || weatherKind == DRIZZLE)
            base = night ? 0xFF232B40 : 0xFFB9C4D4;
        paint.setColor(base);
        paint.setAlpha(alpha);
        float r = h * 0.055f;
        // Drift follows the real wind speed (WindMath), one linear
        // scale for every element: 0 at calm, 0.15 px/frame (~1 px/s)
        // at 6 km/h, 1.0 at 40 km/h (~7 px/s), 2.5 at 100 km/h.
        float drift = WindMath.cloudDriftPxPerFrame(windKmh);
        for (int i = 0; i < count; i++) {
            cx[i] += drift;
            if (cx[i] - 200 * cs[i] > w) {
                cx[i] = -200 * cs[i];
                cy[i] = h * (0.06f + animRnd.nextFloat() * 0.30f);
            }
            float x = cx[i], y = cy[i], s = cs[i];
            // puffy cloud = 3 overlapping circles
            canvas.drawCircle(x, y, r * s, paint);
            canvas.drawCircle(x - r * 0.9f * s, y + r * 0.25f * s, r * 0.7f * s, paint);
            canvas.drawCircle(x + r * 0.9f * s, y + r * 0.25f * s, r * 0.7f * s, paint);
        }
        paint.setAlpha(255);
    }

    private void drawRain(Canvas canvas, int n, float speed, boolean lightning) {
        paint.setColor(0xFF9FC8E8);
        paint.setAlpha(170);
        paint.setStrokeWidth(Math.max(2, w / 480));
        // Wind slants the rain: each drop drifts sideways in proportion
        // to its fall speed (WindMath), and the streak is drawn along
        // its velocity vector — exactly one frame's displacement — so
        // it stays a continuous streak at any wind speed instead of
        // disconnected dots. Calm air: vertical rain, no slant.
        for (int i = 0; i < n; i++) {
            float fall = ds[i] * speed;
            float vx = WindMath.rainDriftPxPerFrame(windKmh, windDirDeg, fall);
            dx[i] += vx;
            dy[i] += fall;
            if (dx[i] < -20) dx[i] = w + 20;
            else if (dx[i] > w + 20) dx[i] = -20;
            if (dy[i] > h) resetDrop(i, animRnd, false);
            float x = dx[i], y = dy[i];
            canvas.drawLine(x - vx, y - fall, x, y, paint);
        }
        paint.setAlpha(255);
        if (lightning) {
            if (flash > 0) {
                paint.setColor(0xFFFFFFFF);
                paint.setAlpha(90);
                canvas.drawRect(0, 0, w, h, paint);
                paint.setAlpha(255);
                flash--;
            } else if (animRnd.nextFloat() < 0.02) {
                flash = 3;
            }
        }
    }

    private void drawSnow(Canvas canvas) {
        paint.setColor(0xFFFFFFFF);
        // Snow falls slowly so the wind dominates it: flakes drift
        // sideways with the wind (WindMath) on top of their own
        // flutter wobble — a gentle wander in a breeze, nearly
        // horizontal in a blizzard. Wrapped so the population stays
        // on screen instead of streaming off downwind.
        for (int i = 0; i < 70; i++) {
            dy[i] += ds[i] * 4;
            dx[i] += (float) Math.sin((dy[i] + i * 37) * 0.05) * 1.5f;
            dx[i] += WindMath.snowDriftPxPerFrame(windKmh, windDirDeg);
            if (dx[i] < -20) dx[i] = w + 20;
            else if (dx[i] > w + 20) dx[i] = -20;
            if (dy[i] > h) resetDrop(i, animRnd, false);
            paint.setAlpha(200);
            canvas.drawCircle(dx[i], dy[i], 2 + ds[i] * 3, paint);
        }
        paint.setAlpha(255);
    }

    private void drawFog(Canvas canvas) {
        paint.setColor(0xFFC9D4E2);
        // Fog bands crawl downwind at half the cloud speed (WindMath),
        // wrapping so the drift never runs away; the sine term is the
        // fog breathing in place. Calm air: no crawl, only the breath.
        // The crawl offset is ACCUMULATED per frame (WindMath), not
        // recomputed as frame*drift: when the wind changes the band
        // moves by one frame's new drift instead of teleporting
        // (review N1). The step is NaN-safe at zero width (N2).
        float drift = WindMath.fogDriftPxPerFrame(windKmh);
        fogOffset = WindMath.advanceFogOffset(fogOffset, drift, w);
        for (int i = 0; i < 3; i++) {
            float y = h * (0.35f + i * 0.16f);
            float shift = fogOffset + (float) (Math.sin(frame * 0.02 + i * 2.1) * w * 0.02);
            rect.set(-w * 0.1f + shift, y, w * 1.1f + shift, y + h * 0.09f);
            paint.setAlpha(55);
            canvas.drawRoundRect(rect, h * 0.045f, h * 0.045f, paint);
        }
        paint.setAlpha(255);
    }

    private void drawWind(Canvas canvas) {
        paint.setColor(0xFFFFFFFF);
        paint.setAlpha(110);
        paint.setStrokeWidth(Math.max(2, w / 640));
        for (int i = 0; i < wx.length; i++) {
            wx[i] += WindMath.windStreakPxPerFrame(windKmh);
            if (wx[i] > w + 140) {
                wx[i] = -140;
                wy[i] = animRnd.nextFloat() * h * 0.7f;
            }
            canvas.drawLine(wx[i], wy[i], wx[i] + 130, wy[i] - 8, paint);
        }
        paint.setAlpha(255);
    }

    // ---------------- helpers ----------------

    private void gradient(Canvas canvas, int[] colors, float[] stops) {
        int[] scaled = colors;
        if (brightness != 1f) {
            scaled = new int[colors.length];
            for (int i = 0; i < colors.length; i++)
                scaled[i] = SkyScene.scaleColor(colors[i], brightness);
        }
        paint.setShader(new LinearGradient(0, 0, 0, h, scaled, stops,
                Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, paint);
        paint.setShader(null);
    }

    private void glow(Canvas canvas, float x, float y, float r, int color) {
        paint.setShader(new RadialGradient(x, y, r,
                new int[]{color, 0x00000000}, null, Shader.TileMode.CLAMP));
        canvas.drawCircle(x, y, r, paint);
        paint.setShader(null);
    }

    private void stars(Canvas canvas, float alphaScale) {
        if (alphaScale <= 0) return;
        for (int i = 0; i < sx.length; i++) {
            paint.setColor(0xFFFFFF);
            paint.setAlpha((int) (sa[i] * alphaScale));
            canvas.drawCircle(sx[i], sy[i], sr[i], paint);
        }
        paint.setAlpha(255);
    }

    private void mountains(Canvas canvas, int far, int near) {
        paint.setColor(far);
        canvas.drawPath(farMountains, paint);
        paint.setColor(near);
        canvas.drawPath(nearMountains, paint);
    }
}
