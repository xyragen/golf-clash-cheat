// Copyright (C) 2026 Xyragen
// SPDX-License-Identifier: GPL-3.0-or-later

package com.xyragen.golfclashautopilot;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityService.GestureResultCallback;
import android.accessibilityservice.GestureDescription;
import android.accessibilityservice.GestureDescription.StrokeDescription;
import android.graphics.Path;
import android.os.Handler;
import android.os.Looper;

import com.xyragen.golfclashautopilot.engine.AutopilotEngine;

/**
 * Turns engine gestures into accessibility touch injection.
 *
 * A pull is built from continued strokes: beginPull dispatches a stroke with
 * willContinue=true, which keeps the pointer down after the drag completes. While the
 * pointer is down, continueHold moves it with a continuation stroke and endHold lifts it
 * with a final short stroke. That final lift is the shot release.
 *
 * All methods must be called on the main thread. When a method returns true the gesture
 * was accepted by the system; cancellation is reported through {@link #isHolding()}.
 */
public final class GestureController implements AutopilotEngine.Gestures {

    private static final long TAP_MS = AutopilotEngine.TAP_MS;
    private static final long RELEASE_MS = 2;

    private final Handler main = new Handler(Looper.getMainLooper());

    private StrokeDescription heldStroke;
    private float heldX;
    private float heldY;
    private boolean holding;
    private boolean busy;
    private StrokeDescription pendingStroke;
    private float pendingX;
    private float pendingY;

    @Override
    public boolean isReady() {
        return AutopilotAccessibilityService.instance() != null;
    }

    @Override
    public boolean tap(float x, float y) {
        AccessibilityService service = AutopilotAccessibilityService.instance();
        if (service == null || busy || holding) {
            return false;
        }
        Path path = new Path();
        path.moveTo(x, y);
        StrokeDescription stroke = new StrokeDescription(path, 0, TAP_MS);
        GestureDescription gesture = new GestureDescription.Builder().addStroke(stroke).build();
        busy = true;
        boolean ok = service.dispatchGesture(gesture, new GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription g) {
                busy = false;
            }

            @Override
            public void onCancelled(GestureDescription g) {
                busy = false;
            }
        }, main);
        if (!ok) {
            busy = false;
        }
        return ok;
    }

    @Override
    public boolean drag(float x0, float y0, float x1, float y1, long durationMs) {
        AccessibilityService service = AutopilotAccessibilityService.instance();
        if (service == null || busy || holding) {
            return false;
        }
        Path path = new Path();
        path.moveTo(x0, y0);
        path.lineTo(x1, y1);
        StrokeDescription stroke = new StrokeDescription(path, 0, Math.max(50, durationMs), false);
        GestureDescription gesture = new GestureDescription.Builder().addStroke(stroke).build();
        busy = true;
        boolean ok = service.dispatchGesture(gesture, new GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription g) {
                busy = false;
            }

            @Override
            public void onCancelled(GestureDescription g) {
                busy = false;
            }
        }, main);
        if (!ok) {
            busy = false;
        }
        return ok;
    }

    @Override
    public boolean beginPull(float x0, float y0, float x1, float y1, long durationMs) {
        AccessibilityService service = AutopilotAccessibilityService.instance();
        if (service == null || busy || holding) {
            return false;
        }
        Path path = new Path();
        path.moveTo(x0, y0);
        path.lineTo(x1, y1);
        final StrokeDescription stroke = new StrokeDescription(path, 0, Math.max(50, durationMs), true);
        GestureDescription gesture = new GestureDescription.Builder().addStroke(stroke).build();
        busy = true;
        pendingStroke = stroke;
        pendingX = x1;
        pendingY = y1;
        boolean ok = service.dispatchGesture(gesture, new GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription g) {
                busy = false;
                if (pendingStroke == stroke) {
                    heldStroke = stroke;
                    heldX = pendingX;
                    heldY = pendingY;
                    holding = true;
                    pendingStroke = null;
                }
            }

            @Override
            public void onCancelled(GestureDescription g) {
                busy = false;
                if (pendingStroke == stroke) {
                    pendingStroke = null;
                }
            }
        }, main);
        if (!ok) {
            busy = false;
            pendingStroke = null;
        }
        return ok;
    }

    @Override
    public boolean continueHold(float x, float y, long durationMs) {
        AccessibilityService service = AutopilotAccessibilityService.instance();
        if (service == null || busy || !holding || heldStroke == null) {
            return false;
        }
        Path path = new Path();
        path.moveTo(heldX, heldY);
        path.lineTo(x, y);
        final StrokeDescription next = heldStroke.continueStroke(path, 0, Math.max(30, durationMs), true);
        GestureDescription gesture = new GestureDescription.Builder().addStroke(next).build();
        busy = true;
        pendingStroke = next;
        pendingX = x;
        pendingY = y;
        boolean ok = service.dispatchGesture(gesture, new GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription g) {
                busy = false;
                if (pendingStroke == next) {
                    heldStroke = next;
                    heldX = pendingX;
                    heldY = pendingY;
                    pendingStroke = null;
                }
            }

            @Override
            public void onCancelled(GestureDescription g) {
                busy = false;
                if (pendingStroke == next) {
                    pendingStroke = null;
                    holding = false;
                    heldStroke = null;
                }
            }
        }, main);
        if (!ok) {
            busy = false;
            pendingStroke = null;
        }
        return ok;
    }

    @Override
    public boolean endHold() {
        AccessibilityService service = AutopilotAccessibilityService.instance();
        if (service == null || busy || !holding || heldStroke == null) {
            return false;
        }
        Path path = new Path();
        path.moveTo(heldX, heldY);
        final StrokeDescription last = heldStroke.continueStroke(path, 0, RELEASE_MS, false);
        GestureDescription gesture = new GestureDescription.Builder().addStroke(last).build();
        busy = true;
        boolean ok = service.dispatchGesture(gesture, new GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription g) {
                busy = false;
            }

            @Override
            public void onCancelled(GestureDescription g) {
                busy = false;
            }
        }, main);
        if (!ok) {
            busy = false;
            return false;
        }
        holding = false;
        heldStroke = null;
        return true;
    }

    @Override
    public boolean isHolding() {
        return holding && !busy;
    }
}
