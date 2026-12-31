// Copyright (C) 2026 Xyragen
// SPDX-License-Identifier: GPL-3.0-or-later

package com.xyragen.golfclashautopilot;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Small floating pill shown above every app. A tap toggles the autopilot and a drag moves
 * it. It also shows the engine state so the player can see what the autopilot is doing.
 *
 * The window uses FLAG_SECURE so it stays out of our own screen capture. Must be created
 * and shown on the main thread, and only when Settings.canDrawOverlays is true.
 */
public final class OverlayPanel {

    /** Called when the pill is tapped. */
    public interface ToggleListener {
        void onToggle(boolean enabled);
    }

    private final Context context;
    private final WindowManager windowManager;
    private final LinearLayout root;
    private final TextView title;
    private final TextView statusText;
    private WindowManager.LayoutParams params;
    private ToggleListener toggleListener;
    private boolean enabled;
    private boolean shown;
    private float downRawX;
    private float downRawY;
    private int startX;
    private int startY;
    private boolean moved;

    public OverlayPanel(Context context) {
        this.context = context;
        this.windowManager = context.getSystemService(WindowManager.class);

        int pad = dp(10);
        root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        root.setMinimumWidth(dp(120));

        title = new TextView(context);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Color.WHITE);

        statusText = new TextView(context);
        statusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        statusText.setTextColor(Color.WHITE);

        root.addView(title);
        root.addView(statusText);
        setEnabled(false);

        root.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downRawX = event.getRawX();
                        downRawY = event.getRawY();
                        startX = params.x;
                        startY = params.y;
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx = Math.round(event.getRawX() - downRawX);
                        int dy = Math.round(event.getRawY() - downRawY);
                        if (Math.abs(dx) > dp(6) || Math.abs(dy) > dp(6)) {
                            moved = true;
                        }
                        params.x = startX + dx;
                        params.y = startY + dy;
                        windowManager.updateViewLayout(root, params);
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!moved && toggleListener != null) {
                            toggleListener.onToggle(!enabled);
                        }
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    /** Adds the pill to the screen. Does nothing when overlay permission is missing. */
    public void show() {
        if (shown || !android.provider.Settings.canDrawOverlays(context)) {
            return;
        }
        params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_SECURE,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        params.y = dp(8);
        windowManager.addView(root, params);
        shown = true;
    }

    public void hide() {
        if (!shown) {
            return;
        }
        try {
            windowManager.removeView(root);
        } catch (IllegalArgumentException ignored) {
            // The window may already be gone after a permission revoke.
        }
        shown = false;
    }

    public void setToggleListener(ToggleListener listener) {
        this.toggleListener = listener;
    }

    public void setEnabled(boolean on) {
        enabled = on;
        title.setText(on ? "AUTOPILOT ON" : "AUTOPILOT OFF");
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(14));
        bg.setColor(on ? 0xE01B5E20 : 0xE0455A64);
        bg.setStroke(dp(1), 0x66FFFFFF);
        root.setBackground(bg);
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setStatus(String text) {
        statusText.setText(text);
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                context.getResources().getDisplayMetrics()));
    }
}
