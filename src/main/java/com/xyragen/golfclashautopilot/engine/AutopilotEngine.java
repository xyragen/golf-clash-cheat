// Copyright (C) 2026 Xyragen
// SPDX-License-Identifier: GPL-3.0-or-later

package com.xyragen.golfclashautopilot.engine;

import com.xyragen.golfclashautopilot.vision.Blob;
import com.xyragen.golfclashautopilot.vision.Detectors;
import com.xyragen.golfclashautopilot.vision.Frame;
import com.xyragen.golfclashautopilot.vision.Gauge;
import com.xyragen.golfclashautopilot.vision.NeedleTracker;

/**
 * Shot autopilot state machine.
 *
 * The engine consumes capture frames and drives a Gestures port:
 *   SCAN       look for the orange Take Shot button or an already open gauge
 *   AIM_DRAG   optional drag of the landing target ring onto the pin
 *   TOOK_SHOT  wait for the pull back view (rainbow gauge) to appear
 *   PULL_START wait until the ball pull gesture is being held
 *   HOLDING    align the ball with the cyan power ring, watch the timing needle and
 *              release when the needle passes the centre of the bullseye
 *   RELEASED   wait for the gauge to disappear before scanning the next shot
 *
 * Putts use a different interface (a glowing line instead of the rainbow gauge). The
 * engine never touches the screen in a putt view; it just waits until an aim view with a
 * Take Shot button comes back.
 *
 * All methods must be called on one thread. The release is scheduled through the
 * Scheduler so it is not limited by the frame rate.
 */
public final class AutopilotEngine {

    /** Tap and drag output. Coordinates are screen pixels. */
    public interface Gestures {
        boolean isReady();

        boolean tap(float x, float y);

        boolean drag(float x0, float y0, float x1, float y1, long durationMs);

        /** Starts a drag and keeps the finger down after it arrives at the end point. */
        boolean beginPull(float x0, float y0, float x1, float y1, long durationMs);

        /** Moves the held finger to a new point and keeps it down. */
        boolean continueHold(float x, float y, long durationMs);

        /** Lifts the held finger. This is the shot release. */
        boolean endHold();

        /** True when the finger is down and no stroke change is in flight. */
        boolean isHolding();
    }

    /** Delayed action runner used for the timed release. */
    public interface Scheduler {
        void postDelayed(Runnable action, long delayMs);

        void remove(Runnable action);
    }

    /** User tunable values. All distances are fractions of the screen size. */
    public static final class Config {
        public boolean aimAssist = true;
        /** Positive values release earlier to make up for capture and input latency. */
        public float releaseLeadMs = 20f;
        /** Pull height used when no cyan power ring is visible. */
        public float pullFraction = 0.21f;
    }

    public static final long TAP_MS = 50;
    public static final long AIM_DRAG_MS = 550;
    public static final long PULL_MS = 320;

    private static final long PULL_SETTLE_MS = PULL_MS + 150;
    private static final long ADJUST_HOLD_MS = 140;
    private static final long ADJUST_SPACING_MS = 280;
    private static final long ADJUST_SETTLE_MS = ADJUST_HOLD_MS + 170;
    private static final long WAIT_GAUGE_TIMEOUT_MS = 3500;
    private static final long AIM_DRAG_TIMEOUT_MS = AIM_DRAG_MS + 400;
    private static final long RELEASE_SETTLE_MS = 450;
    private static final long RELEASE_TIMEOUT_MS = 4500;
    private static final long COOLDOWN_MS = 500;
    private static final long TAKE_SHOT_MEMORY_MS = 1500;
    private static final long AIM_RETRY_MS = 1000;
    private static final long HOLD_MISS_TIMEOUT_MS = 900;
    private static final int MAX_AIM_DRAGS = 2;
    private static final float MIN_AIM_DRAG_FRACTION = 0.025f;
    private static final float MAX_AIM_DRAG_FRACTION = 0.80f;
    private static final float POWER_TOLERANCE_FRACTION = 0.014f;

    private enum Phase { OFF, SCAN, AIM_DRAG, TOOK_SHOT, PULL_START, HOLDING, RELEASED }

    private final Config config;
    private final Gestures gestures;
    private final Scheduler scheduler;
    private final NeedleTracker tracker = new NeedleTracker();

    private int screenW;
    private int screenH;

    private Phase phase = Phase.OFF;
    private boolean enabled;
    private String status = "Paused";
    private long lastFrameAt;
    private long stateSince;
    private long cooldownUntil;
    private long lastTakeShotAt = Long.MIN_VALUE / 4;
    private long lastAimDragAt = Long.MIN_VALUE / 4;
    private int aimDrags;
    private int takeShotFrames;
    private int missingGaugeFrames;

    private Gauge gauge;
    private Blob anchor;
    private boolean holding;
    private long adjustSettleUntil;
    private long lastAdjustAt;
    private long holdMissSince;
    private boolean releaseScheduled;
    private long scheduledReleaseAt;
    private Runnable releaseTask;

    public AutopilotEngine(Config config, Gestures gestures, Scheduler scheduler) {
        this.config = config;
        this.gestures = gestures;
        this.scheduler = scheduler;
    }

    public void setScreenSize(int width, int height) {
        this.screenW = width;
        this.screenH = height;
    }

    public synchronized boolean isEnabled() {
        return enabled;
    }

    public synchronized String status() {
        return status;
    }

    /**
     * Turns the autopilot on or off. Switching off lifts a finger that is still pulling,
     * so a held ball is never left stuck.
     */
    public synchronized void setEnabled(boolean on) {
        if (enabled == on) {
            return;
        }
        enabled = on;
        cancelRelease();
        if (!on) {
            if (gestures.isHolding()) {
                gestures.endHold();
            }
            holding = false;
            phase = Phase.OFF;
            status = "Paused";
            return;
        }
        phase = Phase.SCAN;
        stateSince = lastFrameAt;
        cooldownUntil = 0;
        takeShotFrames = 0;
        aimDrags = 0;
        tracker.reset();
        status = "Waiting for your turn";
    }

    /**
     * Processes one frame. frame pixels stay valid only during this call.
     *
     * @param frame downscaled capture frame
     * @param now   frame timestamp on the SystemClock.uptimeMillis() clock
     */
    public synchronized void onFrame(Frame frame, long now) {
        lastFrameAt = now;
        if (!enabled || frame == null || screenW <= 0 || screenH <= 0) {
            return;
        }
        if (!gestures.isReady()) {
            status = "Accessibility service is off";
            return;
        }
        float sx = screenW / (float) frame.width;
        float sy = screenH / (float) frame.height;
        if (phase == Phase.OFF) {
            phase = Phase.SCAN;
            stateSince = now;
        }
        switch (phase) {
            case SCAN:
                scan(frame, now, sx, sy);
                break;
            case AIM_DRAG:
                if (now - stateSince >= AIM_DRAG_TIMEOUT_MS) {
                    phase = Phase.SCAN;
                    stateSince = now;
                }
                break;
            case TOOK_SHOT:
                tookShot(frame, now, sx, sy);
                break;
            case PULL_START:
                pullStart(now);
                break;
            case HOLDING:
                holding(frame, now, sx, sy);
                break;
            case RELEASED:
                released(frame, now);
                break;
            default:
                break;
        }
        if (now - lastTakeShotAt > TAKE_SHOT_MEMORY_MS) {
            aimDrags = 0;
        }
    }

    private void scan(Frame f, long now, float sx, float sy) {
        if (now < cooldownUntil) {
            return;
        }
        Gauge g = Detectors.findGauge(f);
        if (g != null) {
            startPull(f, g, now, sx, sy);
            return;
        }
        Blob button = Detectors.findTakeShotButton(f);
        if (button == null) {
            takeShotFrames = 0;
            if (now - lastTakeShotAt > TAKE_SHOT_MEMORY_MS) {
                status = "Waiting for your turn";
            }
            return;
        }
        lastTakeShotAt = now;
        takeShotFrames++;
        if (takeShotFrames < 2) {
            return;
        }

        if (config.aimAssist && aimDrags < MAX_AIM_DRAGS && now - lastAimDragAt > AIM_RETRY_MS) {
            Blob ring = Detectors.findAimTarget(f);
            Blob pin = Detectors.findPin(f);
            if (ring != null && pin != null) {
                float fromX = ring.centerX() * sx;
                float fromY = ring.centerY() * sy;
                float toX = pin.centerX() * sx;
                float toY = pin.centerY() * sy;
                float dist = (float) Math.hypot(toX - fromX, toY - fromY);
                if (dist > MIN_AIM_DRAG_FRACTION * screenW && dist < MAX_AIM_DRAG_FRACTION * screenW) {
                    if (gestures.drag(fromX, fromY, toX, toY, AIM_DRAG_MS)) {
                        aimDrags++;
                        lastAimDragAt = now;
                        phase = Phase.AIM_DRAG;
                        stateSince = now;
                        status = "Aiming at the pin";
                        return;
                    }
                }
            }
        }
        if (gestures.tap(button.centerX() * sx, button.centerY() * sy)) {
            phase = Phase.TOOK_SHOT;
            stateSince = now;
            takeShotFrames = 0;
            status = "Take Shot";
        }
    }

    private void tookShot(Frame f, long now, float sx, float sy) {
        Gauge g = Detectors.findGauge(f);
        if (g != null) {
            startPull(f, g, now, sx, sy);
            return;
        }
        if (now - stateSince > WAIT_GAUGE_TIMEOUT_MS) {
            // Either the tap was missed or this is a putt view with a different interface.
            phase = Phase.SCAN;
            stateSince = now;
            status = "Waiting for the pull view";
        }
    }

    private void startPull(Frame f, Gauge g, long now, float sx, float sy) {
        Blob a = Detectors.findAnchorBall(f, g);
        if (a == null) {
            status = "Locating the ball";
            return;
        }
        Blob ring = Detectors.findPowerRing(f, g, a);
        float fromX = a.centerX() * sx;
        float fromY = a.centerY() * sy;
        float toX = fromX;
        float toY = fromY + config.pullFraction * screenH;
        if (ring != null) {
            toX = ring.centerX() * sx;
            toY = ring.centerY() * sy;
        }
        if (toY <= fromY + 0.04f * screenH) {
            toX = fromX;
            toY = fromY + config.pullFraction * screenH;
        }
        if (gestures.beginPull(fromX, fromY, toX, toY, PULL_MS)) {
            gauge = g;
            anchor = a;
            holding = false;
            holdMissSince = 0;
            missingGaugeFrames = 0;
            adjustSettleUntil = 0;
            lastAdjustAt = 0;
            tracker.reset();
            cancelRelease();
            phase = Phase.PULL_START;
            stateSince = now;
            status = "Pulling the ball";
        }
    }

    private void pullStart(long now) {
        if (!gestures.isHolding()) {
            if (now - stateSince > PULL_MS + 700) {
                phase = Phase.SCAN;
                stateSince = now;
                status = "Pull did not start";
            }
            return;
        }
        if (now - stateSince < PULL_SETTLE_MS) {
            return;
        }
        phase = Phase.HOLDING;
        stateSince = now;
        adjustSettleUntil = now + 120;
        holdMissSince = 0;
        tracker.reset();
        status = "Timing";
    }

    private void holding(Frame f, long now, float sx, float sy) {
        Gauge g = Detectors.findGauge(f);
        if (g == null) {
            missingGaugeFrames++;
            if (missingGaugeFrames >= 5) {
                cancelRelease();
                if (gestures.isHolding()) {
                    gestures.endHold();
                }
                holding = false;
                phase = Phase.RELEASED;
                stateSince = now;
                status = "Waiting for shot result";
            }
            return;
        }
        missingGaugeFrames = 0;
        gauge = g;

        Blob a = Detectors.findAnchorBall(f, g);
        if (a != null) {
            anchor = a;
        }

        if (!gestures.isHolding()) {
            // The gesture port is briefly busy while a continuation stroke starts.
            if (holdMissSince == 0) {
                holdMissSince = now;
            }
            if (now - holdMissSince > HOLD_MISS_TIMEOUT_MS) {
                cancelRelease();
                holding = false;
                phase = Phase.RELEASED;
                stateSince = now;
                status = "Pull was cancelled";
            }
            return;
        }
        holdMissSince = 0;

        // Align the pulled ball with the cyan power ring while the needle is not timed yet.
        if (!releaseScheduled && now >= adjustSettleUntil && now - lastAdjustAt > ADJUST_SPACING_MS) {
            Blob ring = Detectors.findPowerRing(f, g, anchor);
            if (ring != null) {
                Blob pulled = Detectors.findPulledBall(f, g, anchor);
                if (pulled != null) {
                    float dx = (ring.centerX() - pulled.centerX()) * sx;
                    float dy = (ring.centerY() - pulled.centerY()) * sy;
                    if (Math.hypot(dx, dy) > POWER_TOLERANCE_FRACTION * screenW) {
                        if (gestures.continueHold(ring.centerX() * sx, ring.centerY() * sy, ADJUST_HOLD_MS)) {
                            lastAdjustAt = now;
                            adjustSettleUntil = now + ADJUST_SETTLE_MS;
                            tracker.reset();
                            status = "Adjusting power";
                            return;
                        }
                    }
                }
            }
        }

        if (!releaseScheduled && now >= adjustSettleUntil) {
            float needleX = Detectors.findNeedleX(f, g);
            if (!Float.isNaN(needleX)) {
                tracker.addSample(now, needleX);
                Long crossing = tracker.predictCrossing(now, g.bullX, 0.5f * g.width());
                if (crossing != null) {
                    long dispatchAt = Math.round(crossing + config.releaseLeadMs);
                    scheduleRelease(dispatchAt, now);
                }
            }
        }
    }

    private void released(Frame f, long now) {
        long elapsed = now - stateSince;
        Gauge g = Detectors.findGauge(f);
        if ((g == null && elapsed >= RELEASE_SETTLE_MS) || elapsed >= RELEASE_TIMEOUT_MS) {
            phase = Phase.SCAN;
            stateSince = now;
            cooldownUntil = now + COOLDOWN_MS;
            takeShotFrames = 0;
            aimDrags = 0;
            tracker.reset();
            status = "Waiting for your turn";
        }
    }

    private void scheduleRelease(long dispatchAt, long now) {
        if (releaseScheduled && Math.abs(dispatchAt - scheduledReleaseAt) < 6) {
            return;
        }
        cancelRelease();
        releaseScheduled = true;
        scheduledReleaseAt = dispatchAt;
        releaseTask = new Runnable() {
            @Override
            public void run() {
                onReleaseTimer();
            }
        };
        scheduler.postDelayed(releaseTask, Math.max(0, dispatchAt - now));
    }

    private void cancelRelease() {
        if (releaseTask != null) {
            scheduler.remove(releaseTask);
            releaseTask = null;
        }
        releaseScheduled = false;
    }

    private synchronized void onReleaseTimer() {
        releaseTask = null;
        if (!enabled || phase != Phase.HOLDING) {
            releaseScheduled = false;
            return;
        }
        if (gestures.endHold()) {
            releaseScheduled = false;
            holding = false;
            phase = Phase.RELEASED;
            stateSince = scheduledReleaseAt;
            status = "Released";
        } else {
            // The gesture port was still finishing a stroke; try again right away.
            releaseTask = new Runnable() {
                @Override
                public void run() {
                    onReleaseTimer();
                }
            };
            scheduler.postDelayed(releaseTask, 8);
        }
    }
}
