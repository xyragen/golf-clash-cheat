// Copyright (C) 2026 Xyragen
// SPDX-License-Identifier: GPL-3.0-or-later

package com.xyragen.golfclashautopilot.vision;

/**
 * Draws synthetic 480 x 1040 capture frames that mimic the layout of the Golf Clash shot
 * interface. The proportions come from the screenshots that were used to build the
 * detectors: the gauge sits near 40 percent of the screen height, the ball below it and
 * the power ring near the bottom.
 */
public final class TestFrames {
    public static final int W = 480;
    public static final int H = 1040;
    public static final int GAUGE_CX = 240;
    public static final int GAUGE_TOP = 416;
    public static final int GAUGE_BOTTOM = 510;
    public static final int BULL_X = 240;
    public static final int BULL_Y = 432;
    public static final int ANCHOR_X = 240;
    public static final int ANCHOR_Y = 636;
    public static final int PULL_X = 240;
    public static final int PULL_Y = 866;
    public static final int TAKE_SHOT_X = 240;
    public static final int TAKE_SHOT_Y = 980;
    public static final int AIM_RING_X = 240;
    public static final int AIM_RING_Y = 572;
    public static final int PIN_X = 298;
    public static final int PIN_Y = 367;

    public final int width;
    public final int height;
    public final int[] pixels;

    public TestFrames(int width, int height) {
        this.width = width;
        this.height = height;
        pixels = new int[width * height];
        fill(0x5FC637);
    }

    public static TestFrames green() {
        return new TestFrames(W, H);
    }

    public void fill(int rgb) {
        for (int i = 0; i < pixels.length; i++) {
            pixels[i] = rgb;
        }
    }

    public TestFrames rect(int x0, int y0, int x1, int y1, int rgb) {
        int xa = Math.max(0, Math.min(x0, x1));
        int xb = Math.min(width - 1, Math.max(x0, x1));
        int ya = Math.max(0, Math.min(y0, y1));
        int yb = Math.min(height - 1, Math.max(y0, y1));
        for (int y = ya; y <= yb; y++) {
            for (int x = xa; x <= xb; x++) {
                pixels[y * width + x] = rgb;
            }
        }
        return this;
    }

    public TestFrames circle(int cx, int cy, int r, int rgb) {
        int r2 = r * r;
        for (int y = cy - r; y <= cy + r; y++) {
            if (y < 0 || y >= height) {
                continue;
            }
            for (int x = cx - r; x <= cx + r; x++) {
                if (x < 0 || x >= width) {
                    continue;
                }
                int dx = x - cx;
                int dy = y - cy;
                if (dx * dx + dy * dy <= r2) {
                    pixels[y * width + x] = rgb;
                }
            }
        }
        return this;
    }

    public TestFrames ring(int cx, int cy, int outer, int thickness, int rgb) {
        int inner = outer - thickness;
        int o2 = outer * outer;
        int i2 = inner * inner;
        for (int y = cy - outer; y <= cy + outer; y++) {
            if (y < 0 || y >= height) {
                continue;
            }
            for (int x = cx - outer; x <= cx + outer; x++) {
                if (x < 0 || x >= width) {
                    continue;
                }
                int dx = x - cx;
                int dy = y - cy;
                int d = dx * dx + dy * dy;
                if (d <= o2 && d > i2) {
                    pixels[y * width + x] = rgb;
                }
            }
        }
        return this;
    }

    public Frame frame() {
        return new Frame(width, height, pixels.clone());
    }

    /** Aim view with the Take Shot button and optionally the target ring and pin. */
    public static Frame aimFrame(int ringX, int ringY, int pinX, int pinY) {
        TestFrames t = green();
        t.rect(130, 920, 350, 1039, 0xF07A0A);
        t.rect(190, 950, 290, 1000, 0xFFFFFF);
        if (ringX >= 0) {
            t.circle(ringX, ringY, 40, 0xF2F6EE);
            t.circle(ringX, ringY, 34, 0xF8E83C);
            t.circle(ringX, ringY, 24, 0x3C6EE0);
            t.circle(ringX, ringY, 14, 0x96F0E0);
            t.circle(ringX, ringY, 8, 0xF07A0A);
        }
        if (pinX >= 0) {
            t.rect(pinX - 9, pinY - 7, pinX + 9, pinY + 7, 0xD42A2A);
            t.rect(pinX - 2, pinY + 1, pinX + 2, pinY + 31, 0xFFFFFF);
        }
        return t.frame();
    }

    public static Frame aimFrame(boolean withRingAndPin) {
        return withRingAndPin ? aimFrame(AIM_RING_X, AIM_RING_Y, PIN_X, PIN_Y)
                : aimFrame(-1, -1, -1, -1);
    }

    /** Shot view with the gauge, ball and a needle whose tip is shifted by tipOffsetPx. */
    public static Frame shotFrame(float tipOffsetPx) {
        return shotFrame(tipOffsetPx, PULL_Y, PULL_Y);
    }

    /**
     * Shot view with an optional pulled ball and power ring.
     *
     * @param pulledY y of the pulled ball centre, or -1 to leave the big ball out
     * @param ringY   y of the power ring centre, or -1 to leave the ring out
     */
    public static Frame shotFrame(float tipOffsetPx, int pulledY, int ringY) {
        TestFrames t = green();
        t.rect(98, GAUGE_TOP, 195, GAUGE_BOTTOM, 0xEE7A0A);
        t.rect(196, GAUGE_TOP, 283, GAUGE_BOTTOM, 0x8CFA1E);
        t.rect(284, GAUGE_TOP, 382, GAUGE_BOTTOM, 0xEE7A0A);

        t.circle(BULL_X, BULL_Y, 24, 0xEBF5F0);
        t.circle(BULL_X, BULL_Y, 19, 0x1E3741);
        t.circle(BULL_X, BULL_Y, 15, 0x374FA4);
        t.circle(BULL_X, BULL_Y, 11, 0xC85A2A);
        t.circle(BULL_X, BULL_Y, 8, 0xF5F050);
        t.circle(BULL_X, BULL_Y, 3, 0xD03030);

        t.circle(ANCHOR_X, ANCHOR_Y, 28, 0xE9E6DF);
        t.circle(ANCHOR_X + 9, ANCHOR_Y + 6, 17, 0x9FB2B0);

        if (pulledY >= 0) {
            t.circle(PULL_X, pulledY, 50, 0xE9E6DF);
            t.circle(PULL_X + 12, pulledY + 6, 30, 0x9FB2B0);
        }
        if (ringY >= 0) {
            t.ring(PULL_X, ringY, 68, 12, 0x96FBE0);
        }
        drawNeedle(t, tipOffsetPx);
        return t.frame();
    }

    private static void drawNeedle(TestFrames t, float tipOffsetPx) {
        for (int y = BULL_Y; y <= GAUGE_BOTTOM; y++) {
            float f = (ANCHOR_Y - y) / (float) (ANCHOR_Y - BULL_Y);
            int xi = Math.round(BULL_X + tipOffsetPx * f);
            t.rect(xi - 1, y, xi + 1, y, 0xFAFAFA);
        }
    }
}
