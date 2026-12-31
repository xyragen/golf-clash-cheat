// Copyright (C) 2026 Xyragen
// SPDX-License-Identifier: GPL-3.0-or-later

package com.xyragen.golfclashautopilot;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Rect;
import android.graphics.drawable.Icon;
import android.media.projection.MediaProjectionManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.WindowManager;

import com.xyragen.golfclashautopilot.engine.AutopilotEngine;
import com.xyragen.golfclashautopilot.vision.Frame;

/**
 * Foreground service that owns the screen capture, the floating pill and the shot engine.
 *
 * Start it with ACTION_START and the result of the MediaProjection consent dialog in
 * EXTRA_RESULT_CODE and EXTRA_RESULT_DATA. Pass ACTION_STOP to stop it. While it runs it
 * shows an ongoing notification (media projection type) and the overlay pill. The user
 * can pause the autopilot with a tap on the pill without stopping the capture.
 *
 * Everything runs on the main thread: the capture session delivers frames there and the
 * accessibility gestures are dispatched from there too, which keeps the engine simple
 * and avoids locks between a worker thread and the gesture port.
 */
public final class AutopilotService extends Service {
    public static final String ACTION_START = "com.xyragen.golfclashautopilot.action.START";
    public static final String ACTION_STOP = "com.xyragen.golfclashautopilot.action.STOP";
    public static final String EXTRA_RESULT_CODE = "resultCode";
    public static final String EXTRA_RESULT_DATA = "resultData";

    private static final String CHANNEL_ID = "autopilot";
    private static final int NOTIFICATION_ID = 1;
    /** Width of the captured analysis frame. 480 keeps a 1440 x 3120 screen near 100 KB. */
    private static final int CAPTURE_FRAME_WIDTH = 480;

    private static volatile boolean running;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AutopilotEngine.Scheduler scheduler = new AutopilotEngine.Scheduler() {
        @Override
        public void postDelayed(Runnable action, long delayMs) {
            mainHandler.postDelayed(action, Math.max(0, delayMs));
        }

        @Override
        public void remove(Runnable action) {
            mainHandler.removeCallbacks(action);
        }
    };

    private CaptureSession capture;
    private AutopilotEngine engine;
    private OverlayPanel overlay;
    private String lastStatus = "";
    private long lastStatusAt;

    /** True while the service is capturing and the autopilot is available. */
    public static boolean isRunning() {
        return running;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "Autopilot",
                NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("Shown while the Golf Clash autopilot is capturing the screen");
        nm.createNotificationChannel(channel);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;
        if (ACTION_STOP.equals(action)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!ACTION_START.equals(action) || running) {
            return START_NOT_STICKY;
        }
        int resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED);
        Intent resultData = intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent.class);
        if (resultCode != Activity.RESULT_OK || resultData == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        startForeground(NOTIFICATION_ID, buildNotification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        startAutopilot(resultCode, resultData);
        return START_NOT_STICKY;
    }

    private void startAutopilot(int resultCode, Intent resultData) {
        WindowManager wm = getSystemService(WindowManager.class);
        Rect bounds = wm.getMaximumWindowMetrics().getBounds();
        int screenW = bounds.width();
        int screenH = bounds.height();

        final GestureController gestures = new GestureController();
        AutopilotEngine.Config config = new AutopilotSettings(this).toConfig();
        engine = new AutopilotEngine(config, gestures, scheduler);
        engine.setScreenSize(screenW, screenH);

        overlay = new OverlayPanel(this);
        overlay.setToggleListener(new OverlayPanel.ToggleListener() {
            @Override
            public void onToggle(boolean enabled) {
                engine.setEnabled(enabled);
                overlay.setEnabled(enabled);
                overlay.setStatus(engine.status());
                lastStatus = engine.status();
                lastStatusAt = 0;
            }
        });
        overlay.show();
        overlay.setEnabled(false);
        overlay.setStatus("Starting");

        capture = new CaptureSession(mainHandler, new CaptureSession.Listener() {
            @Override
            public void onFrame(int[] pixels, int width, int height, long timeMs) {
                engine.onFrame(new Frame(width, height, pixels), timeMs);
                updateOverlay(timeMs);
            }

            @Override
            public void onCaptureStopped() {
                stopSelf();
            }
        });
        MediaProjectionManager mpm = getSystemService(MediaProjectionManager.class);
        if (!capture.start(this, mpm, resultCode, resultData, screenW, screenH, CAPTURE_FRAME_WIDTH)) {
            overlay.setStatus("Screen capture failed");
            stopSelf();
            return;
        }
        running = true;
        engine.setEnabled(true);
        overlay.setEnabled(true);
        overlay.setStatus(engine.status());
        lastStatus = engine.status();
        lastStatusAt = 0;
    }

    private void updateOverlay(long now) {
        if (overlay == null || engine == null) {
            return;
        }
        boolean on = engine.isEnabled();
        if (overlay.isEnabled() != on) {
            overlay.setEnabled(on);
        }
        String s = engine.status();
        if (!s.equals(lastStatus) && now - lastStatusAt > 100) {
            lastStatus = s;
            lastStatusAt = now;
            overlay.setStatus(s);
        }
    }

    private Notification buildNotification() {
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, AutopilotService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Golf Clash Autopilot")
                .setContentText("Tap the floating pill to pause or resume.")
                .setContentIntent(open)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(
                        Icon.createWithResource(this, R.drawable.ic_notification), "Stop", stop).build())
                .build();
    }

    @Override
    public void onDestroy() {
        running = false;
        if (engine != null) {
            engine.setEnabled(false);
        }
        if (capture != null) {
            capture.stop();
            capture = null;
        }
        if (overlay != null) {
            overlay.hide();
            overlay = null;
        }
        mainHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
