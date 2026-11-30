package com.leo.salah;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

/**
 * Manual ambient display: fullscreen prayer dashboard that keeps the screen on.
 * For Google TV (Android 12+) devices, where the system hides third-party
 * screensavers from Settings, this is the zero-setup way to keep the prayer
 * clock on screen. Press any button to exit.
 */
public class AmbientActivity extends BaseActivity {

    private DashboardView dashboard;
    private SkyView sky;
    private TextView hint;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean tickerRunning;
    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (!tickerRunning) return;
            try {
                if (dashboard != null) {
                    if (Lang.maybeFlip()) {
                        // language rotation: re-render the whole screen in the new language
                        int dir = Lang.rtl() ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR;
                        getWindow().getDecorView().setLayoutDirection(dir);
                        dashboard.setLayoutDirection(dir);
                        dashboard.refreshDay();
                        hint.setText(Lang.t("Press any button to exit"));
                    }
                    dashboard.tick();
                    sky.setPhase(dashboard.phasePrayer(), dashboard.phaseProgress());
                    sky.setBrightness(dashboard.skyBrightness());
                    sky.setWeatherKind(dashboard.weatherKind());
                    sky.setWind(dashboard.windKmh(), dashboard.windDirDeg());
                }
            } catch (Exception ignored) {}
            if (tickerRunning) handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        FrameLayout frame = new FrameLayout(this);
        sky = new SkyView(this);
        frame.addView(sky,
                new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT));

        dashboard = new DashboardView(this);
        dashboard.setGravity(Gravity.CENTER);
        int pad = Ui.dp(this, 36);
        dashboard.setPadding(pad, Ui.dp(this, 24), pad, Ui.dp(this, 24));
        frame.addView(dashboard, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER));

        TextView hint = Ui.label(this, "Press any button to exit", 15, 0xFFB0BEC5);
        this.hint = hint;
        hint.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        hlp.bottomMargin = Ui.dp(this, 24);
        frame.addView(hint, hlp);
        hint.postDelayed(() -> hint.animate().alpha(0f).setDuration(800).start(), 5000);

        setContentView(frame);
    }

    @Override
    protected void onResume() {
        super.onResume();
        dashboard.refreshDay();
        tickerRunning = true;
        handler.post(ticker);
    }

    @Override
    protected void onPause() {
        super.onPause();
        tickerRunning = false;
        handler.removeCallbacks(ticker);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        finish();
        return true;
    }
}
