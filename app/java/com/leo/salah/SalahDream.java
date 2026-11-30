package com.leo.salah;

import android.os.Handler;
import android.os.Looper;
import android.service.dreams.DreamService;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

/**
 * TV screensaver ("Daydream"): shows the prayer dashboard while the TV is idle.
 * Enable in system Settings → Device Preferences → Screen saver → Salatona.
 */
public class SalahDream extends DreamService {

    private DashboardView dashboard;
    private SkyView sky;
    private FrameLayout frame;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean tickerRunning;
    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (!tickerRunning) return;
            try {
                if (Lang.maybeFlip()) {
                    // language rotation: re-render the whole screen in the new language
                    int dir = Lang.rtl() ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR;
                    frame.setLayoutDirection(dir);
                    if (dashboard != null) dashboard.setLayoutDirection(dir);
                    if (dashboard != null) dashboard.refreshDay();
                }
                if (dashboard != null) dashboard.tick();
                if (sky != null && dashboard != null) {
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
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(false);
        setFullscreen(true);
        Ui.init(this);

        FrameLayout frame = new FrameLayout(this);
        this.frame = frame;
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

        setContentView(frame);
        dashboard.refreshDay();
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        tickerRunning = true;
        handler.post(ticker);
    }

    @Override
    public void onDreamingStopped() {
        tickerRunning = false;
        handler.removeCallbacks(ticker);
        super.onDreamingStopped();
    }

    @Override
    public void onDetachedFromWindow() {
        tickerRunning = false;
        handler.removeCallbacks(ticker);
        super.onDetachedFromWindow();
    }
}
