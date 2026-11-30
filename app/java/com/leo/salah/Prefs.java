package com.leo.salah;

import android.content.Context;
import android.content.SharedPreferences;

/** All user settings for Salatona. */
public class Prefs {
    private static final String F = "leo_salah";
    private final SharedPreferences s;

    public Prefs(Context c) { s = c.getSharedPreferences(F, Context.MODE_PRIVATE); }

    // ---- location ----
    public String cityName() { return s.getString("city_name", "Tripoli"); }
    public String cityCountry() { return s.getString("city_country", "Libya"); }
    public double lat() { return Double.longBitsToDouble(s.getLong("lat", Double.doubleToLongBits(32.9003))); }
    public double lng() { return Double.longBitsToDouble(s.getLong("lng", Double.doubleToLongBits(13.1858))); }
    public void setCity(String name, String country, double lat, double lng) {
        s.edit().putString("city_name", name).putString("city_country", country)
                .putLong("lat", Double.doubleToLongBits(lat))
                .putLong("lng", Double.doubleToLongBits(lng)).apply();
    }

    // ---- calculation ----
    public int method() { return s.getInt("method", PrayerTimes.MWL); }
    public void setMethod(int m) { s.edit().putInt("method", m).apply(); }
    public int asr() { return s.getInt("asr", 0); } // 0 Shafi'i, 1 Hanafi
    public void setAsr(int a) { s.edit().putInt("asr", a).apply(); }

    // ---- daylight saving ----
    /** 0 = follow the TV zone, 1 = force summer time (+1h), 2 = force standard time. */
    public int dstMode() { return s.getInt("dst_mode", 0); }
    public void setDstMode(int m) {
        s.edit().putInt("dst_mode", Math.max(0, Math.min(2, m))).apply();
    }

    // ---- hijri ----
    /** Days added to the Umm al-Qura date, -2..+2, for local moon sighting. */
    public int hijriOffset() { return s.getInt("hijri_offset", 0); }
    public void setHijriOffset(int d) {
        s.edit().putInt("hijri_offset", Math.max(-2, Math.min(2, d))).apply();
    }

    // ---- language and display ----
    /** 0 = follow the TV, 1 = Arabic, 2 = English. */
    public int language() { return s.getInt("language", 0); }
    public void setLanguage(int l) { s.edit().putInt("language", l).apply(); }

    // ---- language rotation (main screen + screen saver) ----
    /** Seconds between Arabic ⇄ English flips on the dashboard screens; 0 = off. */
    public int rotateLangSecs() { return s.getInt("rotate_lang_secs", 30); }
    public void setRotateLangSecs(int secs) {
        s.edit().putInt("rotate_lang_secs", Math.max(0, Math.min(3600, secs))).apply();
    }
    /** Settings-row options for the rotation interval, in seconds. */
    public static final int[] ROTATE_LANG_SECS = {0, 15, 30, 60};
    /** Settings-row option index (0..3) for the stored interval. */
    public int rotateLangOpt() {
        int secs = rotateLangSecs();
        for (int i = 0; i < ROTATE_LANG_SECS.length; i++)
            if (ROTATE_LANG_SECS[i] == secs) return i;
        setRotateLangSecs(30); // stored value outside the list: heal to the default
        return 2;
    }
    public void setRotateLangOpt(int o) {
        setRotateLangSecs(ROTATE_LANG_SECS[
                Math.max(0, Math.min(ROTATE_LANG_SECS.length - 1, o))]);
    }

    /** 0 = follow the language, 1 = Arabic-Indic digits, 2 = Western digits. */
    public int digits() { return s.getInt("digits", 0); }
    public void setDigits(int d) { s.edit().putInt("digits", Math.max(0, Math.min(2, d))).apply(); }

    /** 0 = follow the TV, 1 = 12-hour, 2 = 24-hour. */
    public int clockMode() { return s.getInt("clock_mode", 0); }
    public void setClockMode(int m) { s.edit().putInt("clock_mode", m).apply(); }

    public boolean night() { return s.getBoolean("night_mode", false); }
    public void setNight(boolean n) { s.edit().putBoolean("night_mode", n).apply(); }

    // ---- qibla room mode ----
    /** Compass direction the TV faces: -1 unset, 0 North … 7 North-West (45° steps). */
    public int facing() { return s.getInt("facing", -1); }
    public void setFacing(int f) { s.edit().putInt("facing", f).apply(); }

    // ---- radio ----
    public String radioStation() { return s.getString("radio_station", "mishary_alafasi"); }
    public void setRadioStation(String id) { s.edit().putString("radio_station", id).apply(); }

    // per-prayer minute adjustments: keys tune_0..tune_5 (fajr,sunrise,dhuhr,asr,maghrib,isha)
    public int tune(int timeIdx) { return s.getInt("tune_" + timeIdx, 0); }
    public void setTune(int timeIdx, int min) { s.edit().putInt("tune_" + timeIdx, min).apply(); }
    public int[] tuneArray() {
        return new int[]{tune(0), tune(1), tune(2), tune(3), tune(4), tune(5), 0};
    }

    // ---- athan voice ----
    // 0..2 bundled voices, 3 Libyan (Dokali Elalam), 4 custom file, 5 spoken announcement
    public int voice() {
        // one-time migration for the v1.7 voice list (custom 3->4, spoken 4->5)
        if (!s.getBoolean("voice_migrated_v17", false)) {
            int v = s.getInt("voice", 0);
            if (v >= 3) s.edit().putInt("voice", v + 1).apply();
            s.edit().putBoolean("voice_migrated_v17", true).apply();
        }
        return s.getInt("voice", 0);
    }
    public void setVoice(int v) { s.edit().putInt("voice", v).apply(); }
    public String customUri() { return s.getString("custom_uri", ""); }
    public void setCustomUri(String u) { s.edit().putString("custom_uri", u).apply(); }
    public int athanVol() { return s.getInt("athan_vol", 80); }
    public void setAthanVol(int v) { s.edit().putInt("athan_vol", Math.max(0, Math.min(100, v))).apply(); }
    public boolean fadeIn() { return s.getBoolean("fade_in", true); }
    public void setFadeIn(boolean b) { s.edit().putBoolean("fade_in", b).apply(); }

    // per-prayer athan on/off (prayer idx 0..4 = fajr,dhuhr,asr,maghrib,isha)
    public boolean athanOn(int prayerIdx) { return s.getBoolean("athan_" + prayerIdx, true); }
    public void setAthanOn(int prayerIdx, boolean on) { s.edit().putBoolean("athan_" + prayerIdx, on).apply(); }

    // ---- behavior ----
    public int preMin() { return s.getInt("pre_min", 0); }
    public void setPreMin(int m) { s.edit().putInt("pre_min", m).apply(); }
    public int quietMin() { return s.getInt("quiet_min", 0); }
    public void setQuietMin(int m) { s.edit().putInt("quiet_min", m).apply(); }
    public int overlayStyle() { return s.getInt("overlay_style", 0); } // 0 full, 1 banner
    public void setOverlayStyle(int st) { s.edit().putInt("overlay_style", st).apply(); }

    // ---- media pause during athan (needs notification access) ----
    public boolean pauseMediaDuringAthan() { return s.getBoolean("pause_media_athan", true); }
    public void setPauseMediaDuringAthan(boolean b) {
        s.edit().putBoolean("pause_media_athan", b).apply();
    }

    // ---- athan notification kept after the athan (manual media fallback) ----
    public boolean keepAthanNotif() { return s.getBoolean("keep_athan_notif", true); }
    public void setKeepAthanNotif(boolean b) {
        s.edit().putBoolean("keep_athan_notif", b).apply();
    }

    public String scheduledDay() { return s.getString("scheduled_day", ""); }
    public void setScheduledDay(String d) { s.edit().putString("scheduled_day", d).apply(); }

    // ---- athan delivery diagnostics (v2.7) ----
    /** One-line record of the most recent athan delivery outcome. */
    public String lastAthanCheck() { return s.getString("last_athan_check", ""); }
    public void setLastAthanCheck(String v) { s.edit().putString("last_athan_check", v).apply(); }
    public long lastAthanCheckMs() { return s.getLong("last_athan_check_ms", 0); }
    public void setLastAthanCheckMs(long ms) { s.edit().putLong("last_athan_check_ms", ms).apply(); }
    /** "<prayer> · <EEE HH:mm>" of the earliest athan alarm currently armed. */
    public String nextAthanInfo() { return s.getString("next_athan_info", ""); }
    public void setNextAthanInfo(String v) { s.edit().putString("next_athan_info", v).apply(); }

    public static final String[] VOICE_NAMES = {
            "Athan · Voice 1", "Athan · Voice 2", "Athan · Voice 3",
            "🇱🇾 Libyan · Dokali Elalam",
            "Custom audio file…", "Spoken announcement", "Arabic announcement" };

    // ---- per-prayer athan voice ----
    // stored: -1 = same as global, 0..3 bundled/Libyan voices, 5 = spoken announcement
    // (custom file stays global-only)
    public int prayerVoice(int prayerIdx) { return s.getInt("pvoice_" + prayerIdx, -1); }
    public void setPrayerVoice(int prayerIdx, int v) {
        s.edit().putInt("pvoice_" + prayerIdx, v).apply();
    }
    public int effectiveVoice(int prayerIdx) {
        int v = prayerVoice(prayerIdx);
        return v < 0 ? voice() : v;
    }
    public static final String[] PRAYER_VOICE_OPTS = {
            "🌐 Same as global",
            "Athan · Voice 1", "Athan · Voice 2", "Athan · Voice 3",
            "🇱🇾 Libyan · Dokali Elalam", "Spoken announcement",
            "Arabic announcement" };
    /** cycle-row option index (0..6) for a prayer; -1 stored = 0 (global). */
    public static int prayerVoiceOpt(int stored) {
        return stored < 0 ? 0 : (stored >= 5 ? stored : stored + 1);
    }
    /** stored value for a cycle-row option index (0..6). */
    public static int prayerVoiceStored(int opt) {
        return opt == 0 ? -1 : (opt >= 5 ? opt : opt - 1);
    }

    // ---- per-prayer pre-reminder minutes ----
    // stored: -1 = same as global, 0 = off, else minutes before the athan.
    // The global "Remind before athan" is the default every prayer follows
    // until its own row says otherwise.
    public static final String[] PRAYER_PREMIN_OPTS = {
            "🌐 Same as global",
            "Off", "5 min before", "10 min before", "15 min before", "30 min before" };
    private static final int[] PREMIN_VALUES = { -1, 0, 5, 10, 15, 30 };
    public int preMin(int prayerIdx) { return s.getInt("premin_" + prayerIdx, -1); }
    public void setPreMin(int prayerIdx, int m) {
        s.edit().putInt("premin_" + prayerIdx, m).apply();
    }
    public int effectivePreMin(int prayerIdx) {
        int m = preMin(prayerIdx);
        return m < 0 ? preMin() : m;
    }
    /** cycle-row option index (0..5) for a prayer; -1 stored = 0 (global). */
    public static int preMinOpt(int stored) {
        for (int i = 0; i < PREMIN_VALUES.length; i++)
            if (PREMIN_VALUES[i] == stored) return i;
        return 0;
    }
    /** stored value for a cycle-row option index (0..5). */
    public static int preMinStored(int opt) {
        if (opt < 0) opt = 0;
        if (opt >= PREMIN_VALUES.length) opt = PREMIN_VALUES.length - 1;
        return PREMIN_VALUES[opt];
    }

    // ---- ramadan reminders ----
    /** Extra screensaver information is opt-in; the original card stays the default. */
    public boolean expandedRamadan() { return s.getBoolean("expanded_ramadan", false); }
    public void setExpandedRamadan(boolean b) {
        s.edit().putBoolean("expanded_ramadan", b).apply();
    }
    public boolean taraweeh() { return s.getBoolean("taraweeh", true); }
    public void setTaraweeh(boolean b) { s.edit().putBoolean("taraweeh", b).apply(); }
}
