// Copyright (C) 2026 Xyragen
// SPDX-License-Identifier: GPL-3.0-or-later

package com.xyragen.golfclashautopilot;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.view.accessibility.AccessibilityEvent;

/**
 * Accessibility service with the canPerformGestures capability enabled in
 * res/xml/accessibility_service_config.xml. It exists so GestureController can inject
 * taps and drags over Golf Clash. No window content is read.
 */
public final class AutopilotAccessibilityService extends AccessibilityService {

    private static volatile AutopilotAccessibilityService instance;

    /** Returns the connected service or null when the user has not enabled it. */
    public static AutopilotAccessibilityService instance() {
        return instance;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // No events are needed; gestures are the only purpose of this service.
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public boolean onUnbind(Intent intent) {
        instance = null;
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        instance = null;
        super.onDestroy();
    }
}
