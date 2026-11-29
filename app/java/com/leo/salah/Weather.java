package com.leo.salah;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;
import java.util.Scanner;

/**
 * Current weather via Open-Meteo (free, no API key). Results are cached for
 * 30 minutes; when offline the last cached reading is reused, so the
 * dashboard and sky keep working with no internet.
 */
public class Weather {

    public static final int CLEAR = 0, PARTLY = 1, CLOUDY = 2, FOG = 3,
            DRIZZLE = 4, RAIN = 5, STORM = 6, SNOW = 7, WIND = 8;

    public static class Info {
        public final String text; // e.g. "☀ 31°C · Clear"
        public final int kind;
        public final float windKmh;
        /** Direction the current wind comes FROM (degrees); -1 = unknown. */
        public final float windDirDeg;
        Info(String t, int k, float w, float wd) {
            text = t; kind = k; windKmh = w; windDirDeg = wd;
        }
    }

    /** One hourly forecast point. */
    public static class Forecast {
        public final int tempC;
        public final int kind;
        public final int feelsLikeC;
        public final float precipMm;
        public final int windKmh;
        /** Direction the wind comes FROM (degrees); -1 = unknown. */
        public final int windDirDeg;
        /** Relative humidity %; -1 = unknown. */
        public final int humidityPct;
        Forecast(int t, int k) { this(t, k, t, 0f, 0, -1, -1); }
        Forecast(int t, int k, int feels, float precip, int wind, int windDir, int hum) {
            tempC = t; kind = k; feelsLikeC = feels; precipMm = precip;
            windKmh = wind; windDirDeg = windDir; humidityPct = hum;
        }
    }

    public interface Cb { void on(Info info); }

    private static final long MAX_AGE = 30 * 60 * 1000L;
    private static final long HOURLY_MAX_AGE = 3 * 3600 * 1000L;

    /** Always calls back (on a background thread). */
    public static void refresh(Context ctx, Cb cb) {
        new Thread(() -> cb.on(load(ctx))).start();
    }

    private static SharedPreferences sp(Context ctx) {
        return ctx.getSharedPreferences("weather", Context.MODE_PRIVATE);
    }

    private static Info load(Context ctx) {
        SharedPreferences s = sp(ctx);
        Info cached = readCache(s);
        long ts = s.getLong("ts", 0);
        Prefs p = new Prefs(ctx);
        double[] cc = cachedCoords(s);
        // A cached reading is only usable when it is fresh AND for the
        // current city: without the coords check, changing city served the
        // old city's weather for up to 30 minutes (3 h for hourly).
        if (cached != null && cc != null
                && cacheValid(ts, System.currentTimeMillis(), MAX_AGE, cc[0], cc[1], p.lat(), p.lng()))
            return cached;
        Info fresh = fetch(ctx);
        if (fresh != null) return fresh;
        return cached != null ? cached : new Info("", CLEAR, 0, -1);
    }

    /** Coordinates a cached reading was fetched for, or null (pre-fix cache). */
    private static double[] cachedCoords(SharedPreferences s) {
        if (!s.contains("lat")) return null;
        return new double[]{Double.longBitsToDouble(s.getLong("lat", 0)),
                Double.longBitsToDouble(s.getLong("lng", 0))};
    }

    /**
     * Pure cache decision, for the headless tests: fresh enough AND fetched
     * for these coordinates (within ~10 m, the precision of the request).
     * A null-coords cache never validates — callers treat it as a miss and
     * refetch, so caches written before coords were stored heal on first use.
     */
    public static boolean cacheValid(long cachedTs, long now, long maxAgeMs,
                                     double cachedLat, double cachedLng,
                                     double lat, double lng) {
        return now - cachedTs < maxAgeMs
                && Math.abs(cachedLat - lat) < 1e-4
                && Math.abs(cachedLng - lng) < 1e-4;
    }

    /** Open-Meteo request URL for these coordinates (pure, for tests). */
    public static String requestUrl(double lat, double lng) {
        return String.format(Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f"
                        + "&current=temperature_2m,weather_code,wind_speed_10m,wind_direction_10m,is_day"
                        + "&hourly=temperature_2m,weather_code,apparent_temperature,precipitation,"
                        + "wind_speed_10m,wind_direction_10m,relative_humidity_2m"
                        + "&timezone=auto&forecast_days=3",
                lat, lng);
    }

    private static Info readCache(SharedPreferences s) {
        if (!s.contains("ts")) return null;
        return build(s.getFloat("temp", 0), s.getInt("code", 0),
                s.getFloat("wind", 0), s.getBoolean("day", true),
                s.getFloat("winddir", -1));
    }

    private static Info fetch(Context ctx) {
        HttpURLConnection c = null;
        try {
            Prefs p = new Prefs(ctx);
            String url = requestUrl(p.lat(), p.lng());
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(10000);
            StringBuilder sb = new StringBuilder();
            try (Scanner sc = new Scanner(c.getInputStream())) {
                while (sc.hasNextLine()) sb.append(sc.nextLine());
            }
            JSONObject root = new JSONObject(sb.toString());
            JSONObject cur = root.getJSONObject("current");
            float temp = (float) cur.getDouble("temperature_2m");
            int code = cur.getInt("weather_code");
            float wind = (float) cur.getDouble("wind_speed_10m");
            float windDir = (float) cur.optDouble("wind_direction_10m", -1);
            boolean day = cur.optInt("is_day", 1) == 1;
            SharedPreferences.Editor e = sp(ctx).edit()
                    .putFloat("temp", temp).putInt("code", code)
                    .putFloat("wind", wind).putFloat("winddir", windDir)
                    .putBoolean("day", day)
                    .putLong("lat", Double.doubleToLongBits(p.lat()))
                    .putLong("lng", Double.doubleToLongBits(p.lng()))
                    .putLong("ts", System.currentTimeMillis());
            // cache the hourly arrays for per-prayer forecasts
            if (root.has("hourly")) {
                e.putString("hourly", root.getJSONObject("hourly").toString());
                e.putLong("hts", System.currentTimeMillis());
            }
            e.apply();
            return build(temp, code, wind, day, windDir);
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /**
     * Forecast for the hour containing timeMs, from the cached hourly data.
     * Synchronous and cheap; null when nothing cached (offline / not fetched).
     */
    public static Forecast hourlyAt(Context ctx, long timeMs) {
        try {
            SharedPreferences s = sp(ctx);
            String js = s.getString("hourly", null);
            double[] cc = cachedCoords(s);
            Prefs p = new Prefs(ctx);
            // Wrong-city hourly data is worse than none: the timeline would
            // show another city's forecast under this city's prayers.
            if (js == null || cc == null
                    || !cacheValid(s.getLong("hts", 0), System.currentTimeMillis(),
                            HOURLY_MAX_AGE, cc[0], cc[1], p.lat(), p.lng()))
                return null;
            JSONObject h = new JSONObject(js);
            org.json.JSONArray times = h.getJSONArray("time");
            org.json.JSONArray temps = h.getJSONArray("temperature_2m");
            org.json.JSONArray codes = h.getJSONArray("weather_code");
            if (times.length() == 0) return null;
            // hourly entries are "yyyy-MM-dd'T'HH:mm" in the location's tz
            java.text.SimpleDateFormat f =
                    new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US);
            long first = f.parse(times.getString(0)).getTime();
            int idx = (int) ((timeMs - first) / 3600_000L);
            if (idx < 0 || idx >= times.length()) return null;
            int tempC = (int) Math.round(temps.getDouble(idx));
            // extended fields: absent in caches written by older versions
            int feels = optRound(h, "apparent_temperature", idx, tempC);
            float precip = (float) optDouble(h, "precipitation", idx, 0);
            int wind = optRound(h, "wind_speed_10m", idx, 0);
            int windDir = optRound(h, "wind_direction_10m", idx, -1);
            int hum = optRound(h, "relative_humidity_2m", idx, -1);
            return new Forecast(tempC, kindFor(codes.getInt(idx)),
                    feels, precip, wind, windDir, hum);
        } catch (Exception e) {
            return null;
        }
    }

    /** Rounded value of an optional hourly array at idx, or def when absent. */
    private static int optRound(JSONObject h, String key, int idx, int def) {
        double v = optDouble(h, key, idx, Double.NaN);
        return Double.isNaN(v) ? def : (int) Math.round(v);
    }

    private static double optDouble(JSONObject h, String key, int idx, double def) {
        try {
            org.json.JSONArray a = h.optJSONArray(key);
            if (a == null || idx >= a.length()) return def;
            return a.optDouble(idx, def);
        } catch (Exception e) {
            return def;
        }
    }

    /** Maps an Open-Meteo weather_code to one of the kind constants. */
    public static int kindFor(int code) {
        switch (code) {
            case 0: case 1: return code == 0 ? CLEAR : PARTLY;
            case 2: return PARTLY;
            case 3: return CLOUDY;
            case 45: case 48: return FOG;
            case 51: case 53: case 55: case 56: case 57: return DRIZZLE;
            case 61: case 63: case 65: case 66: case 67:
            case 80: case 81: case 82: return RAIN;
            case 71: case 73: case 75: case 77: case 85: case 86: return SNOW;
            case 95: case 96: case 99: return STORM;
            default: return CLEAR;
        }
    }

    private static Info build(float temp, int code, float windKmh, boolean day,
                              float windDirDeg) {
        int kind;
        String icon, label;
        switch (code) {
            case 0:  kind = CLEAR;   icon = day ? "☀" : "🌙"; label = "Clear"; break;
            case 1:  kind = PARTLY;  icon = "🌤"; label = "Mostly clear"; break;
            case 2:  kind = PARTLY;  icon = "⛅"; label = "Partly cloudy"; break;
            case 3:  kind = CLOUDY;  icon = "☁"; label = "Cloudy"; break;
            case 45: case 48:
                kind = FOG;     icon = "🌫"; label = "Foggy"; break;
            case 51: case 53: case 55: case 56: case 57:
                kind = DRIZZLE; icon = "🌦"; label = "Drizzle"; break;
            case 61: case 63: case 65: case 66: case 67:
            case 80: case 81: case 82:
                kind = RAIN;    icon = "🌧"; label = "Rain"; break;
            case 71: case 73: case 75: case 77: case 85: case 86:
                kind = SNOW;    icon = "🌨"; label = "Snow"; break;
            case 95: case 96: case 99:
                kind = STORM;   icon = "⛈"; label = "Storm"; break;
            default:
                kind = CLEAR;   icon = day ? "☀" : "🌙"; label = "Clear"; break;
        }
        if (windKmh >= 30 && (kind == CLEAR || kind == PARTLY || kind == CLOUDY)) {
            kind = WIND; icon = "💨"; label = "Windy";
        }
        return new Info(icon + " " + Math.round(temp) + "°C · " + label, kind,
                windKmh, windDirDeg);
    }
}
