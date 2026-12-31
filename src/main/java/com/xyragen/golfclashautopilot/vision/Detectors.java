// Copyright (C) 2026 Xyragen
// SPDX-License-Identifier: GPL-3.0-or-later

package com.xyragen.golfclashautopilot.vision;

import java.util.List;

/**
 * Colour and shape detectors for the Golf Clash shot interface. Every detector works on a
 * downscaled capture frame and uses sizes relative to the frame width, so the same
 * thresholds apply on any screen resolution.
 */
public final class Detectors {

    private Detectors() {
    }

    /**
     * Finds the orange Take Shot button at the bottom of the aim view.
     * Returns the button blob or null when the aim view is not showing our turn.
     */
    public static Blob findTakeShotButton(Frame f) {
        int w = f.width;
        int h = f.height;
        List<Blob> blobs = Blobs.find(f, 0, (int) (0.78f * h), w - 1, h - 1, new Blobs.ColorTest() {
            @Override
            public boolean matches(int rgb) {
                int r = (rgb >> 16) & 255;
                int g = (rgb >> 8) & 255;
                int b = rgb & 255;
                return r > 205 && g > 70 && g < 175 && b < 75;
            }
        }, Math.max(50, (int) (0.008f * w * w)));
        for (Blob b : blobs) {
            if (b.width() > 0.2f * w && b.height() > 0.03f * h && b.height() < 0.35f * h
                    && b.centerY() > 0.80f * h) {
                return b;
            }
        }
        return null;
    }

    /**
     * Finds the rainbow gauge in the pull back view. Returns null when no gauge is on screen.
     * The gauge is located by rows that are mostly saturated warm or lime pixels, then the
     * bullseye is refined from its blue ring.
     */
    public static Gauge findGauge(Frame f) {
        int w = f.width;
        int h = f.height;
        int yStart = (int) (0.14f * h);
        int yEnd = (int) (0.75f * h);
        int threshold = (int) (0.28f * w);

        int bestStart = -1;
        int bestEnd = -1;
        int curStart = -1;
        int lastAbove = -1;
        for (int y = yStart; y < yEnd; y++) {
            int base = y * w;
            int n = 0;
            for (int x = 0; x < w; x++) {
                if (isGaugePixel(f.pixels[base + x])) {
                    n++;
                }
            }
            if (n >= threshold) {
                if (curStart < 0) {
                    curStart = y;
                }
                lastAbove = y;
            } else if (curStart >= 0 && y - lastAbove > 3) {
                if (bestStart < 0 || lastAbove - curStart > bestEnd - bestStart) {
                    bestStart = curStart;
                    bestEnd = lastAbove;
                }
                curStart = -1;
            }
        }
        if (curStart >= 0 && (bestStart < 0 || lastAbove - curStart > bestEnd - bestStart)) {
            bestStart = curStart;
            bestEnd = lastAbove;
        }
        if (bestStart < 0) {
            return null;
        }
        int runLen = bestEnd - bestStart + 1;
        if (runLen < 0.08f * w) {
            return null;
        }

        int top = Math.max(0, bestStart - 2);
        int bottom = Math.min(h - 1, bestEnd + 2);
        int[] colCount = new int[w];
        for (int y = top; y <= bottom; y++) {
            int base = y * w;
            for (int x = 0; x < w; x++) {
                if (isGaugePixel(f.pixels[base + x])) {
                    colCount[x]++;
                }
            }
        }
        int minCol = Math.max(2, runLen / 12);
        int left = -1;
        int right = -1;
        for (int x = 0; x < w; x++) {
            if (colCount[x] >= minCol) {
                if (left < 0) {
                    left = x;
                }
                right = x;
            }
        }
        if (left < 0 || right - left < 0.38f * w) {
            return null;
        }

        float cx = (left + right) / 2f;
        float bullX = cx;
        float bullY = bestStart;
        boolean bullFound = false;
        List<Blob> rings = Blobs.find(f,
                (int) (cx - 0.25f * w), Math.max(0, bestStart - (int) (0.10f * h)),
                (int) (cx + 0.25f * w), Math.min(h - 1, bestStart + (int) (0.15f * h)),
                new Blobs.ColorTest() {
                    @Override
                    public boolean matches(int rgb) {
                        int r = (rgb >> 16) & 255;
                        int g = (rgb >> 8) & 255;
                        int b = rgb & 255;
                        return b > 110 && r < 115 && g < 135 && b - r > 40;
                    }
                }, Math.max(8, (int) (0.0004f * w * w)));
        for (Blob b : rings) {
            if (b.width() > 0.12f * w || b.height() > 0.16f * h) {
                continue;
            }
            bullX = b.centerX();
            bullY = b.centerY();
            bullFound = true;
            break;
        }
        return new Gauge(left, bestStart, right, bestEnd, bullX, bullY, bullFound);
    }

    /**
     * Finds the resting ball just below the gauge. The pulled ball and other white objects
     * are ignored by size and position filters; the topmost valid blob wins.
     */
    public static Blob findAnchorBall(Frame f, Gauge g) {
        int w = f.width;
        int h = f.height;
        int cx = (int) g.bullX;
        int x0 = cx - (int) (0.18f * w);
        int x1 = cx + (int) (0.18f * w);
        int y0 = g.bottom + 2;
        int y1 = Math.min(h - 1, g.bottom + (int) (0.30f * h));
        List<Blob> blobs = Blobs.find(f, x0, y0, x1, y1, WHITE_BALL, Math.max(30, (int) (0.0015f * w * w)));
        Blob best = null;
        for (Blob b : blobs) {
            if (b.width() < 0.06f * w || b.width() > 0.22f * w) {
                continue;
            }
            if (b.height() < 0.02f * h || b.height() > 0.24f * h) {
                continue;
            }
            if (Math.abs(b.centerX() - g.bullX) > 0.14f * w) {
                continue;
            }
            if (best == null || b.centerY() < best.centerY()) {
                best = b;
            }
        }
        return best;
    }

    /**
     * Finds the big ball at the end of the pull, which follows the finger while dragging.
     */
    public static Blob findPulledBall(Frame f, Gauge g, Blob anchor) {
        int w = f.width;
        int h = f.height;
        int cx = (int) g.bullX;
        int yStart = anchor != null ? anchor.bottom + 2 : g.bottom + (int) (0.10f * h);
        List<Blob> blobs = Blobs.find(f, cx - (int) (0.25f * w), yStart,
                cx + (int) (0.25f * w), h - 1, WHITE_BALL, Math.max(80, (int) (0.004f * w * w)));
        Blob best = null;
        for (Blob b : blobs) {
            if (b.width() < 0.11f * w || b.width() > 0.34f * w) {
                continue;
            }
            if (b.height() < 0.4f * b.width()) {
                continue;
            }
            if (Math.abs(b.centerX() - g.bullX) > 0.12f * w) {
                continue;
            }
            if (best == null || b.count > best.count) {
                best = b;
            }
        }
        return best;
    }

    /**
     * Finds the cyan power ring below the ball. Its centre is the pull position that gives
     * the power the game suggests for the current aim.
     */
    public static Blob findPowerRing(Frame f, Gauge g, Blob anchor) {
        int w = f.width;
        int h = f.height;
        int cx = (int) g.bullX;
        int yStart = anchor != null ? Math.min(h - 1, anchor.bottom + 2) : g.bottom + (int) (0.12f * h);
        List<Blob> blobs = Blobs.find(f, cx - (int) (0.35f * w), yStart,
                cx + (int) (0.35f * w), h - 1, new Blobs.ColorTest() {
                    @Override
                    public boolean matches(int rgb) {
                        int r = (rgb >> 16) & 255;
                        int g = (rgb >> 8) & 255;
                        int b = rgb & 255;
                        return g > 185 && b > 160 && r < 220 && g - r > 40 && b > g - 60;
                    }
                }, Math.max(80, (int) (0.0025f * w * w)));
        Blob best = null;
        for (Blob b : blobs) {
            if (b.width() < 0.18f * w || b.width() > 0.5f * w) {
                continue;
            }
            if (b.height() < 0.08f * h) {
                continue;
            }
            if (b.width() > b.height() * 2.2f) {
                continue;
            }
            if (Math.abs(b.centerX() - g.bullX) > 0.16f * w) {
                continue;
            }
            if (best == null || b.count > best.count) {
                best = b;
            }
        }
        return best;
    }

    /**
     * Returns the horizontal centroid of the white timing needle inside the gauge, or NaN
     * when the needle is not visible. Pixels close to the bullseye are skipped so its light
     * ring does not pull the centroid. The value equals the bullseye x exactly when the
     * needle points straight at the centre, which is the perfect release moment.
     */
    public static float findNeedleX(Frame f, Gauge g) {
        if (!g.bullFound) {
            return Float.NaN;
        }
        int w = f.width;
        float exR = 0.075f * w;
        float exR2 = exR * exR;
        int y0 = Math.max(g.top, (int) g.bullY);
        int y1 = g.bottom;
        int x0 = Math.max(0, (int) (g.bullX - 0.4f * w));
        int x1 = Math.min(w - 1, (int) (g.bullX + 0.4f * w));
        int count = 0;
        double sumX = 0;
        for (int y = y0; y <= y1; y++) {
            int base = y * w;
            float dy = y - g.bullY;
            for (int x = x0; x <= x1; x++) {
                float dx = x - g.bullX;
                if (dx * dx + dy * dy < exR2) {
                    continue;
                }
                int rgb = f.pixels[base + x];
                int r = (rgb >> 16) & 255;
                int gg = (rgb >> 8) & 255;
                int b = rgb & 255;
                if (r > 215 && gg > 215 && b > 215) {
                    count++;
                    sumX += x;
                }
            }
        }
        if (count < Math.max(10, (int) (0.0001f * w * w))) {
            return Float.NaN;
        }
        return (float) (sumX / count);
    }

    /**
     * Finds the yellow and blue landing target ring in the aim view.
     */
    public static Blob findAimTarget(Frame f) {
        int w = f.width;
        int h = f.height;
        List<Blob> blobs = Blobs.find(f, (int) (0.04f * w), (int) (0.15f * h),
                (int) (0.96f * w), (int) (0.80f * h), new Blobs.ColorTest() {
                    @Override
                    public boolean matches(int rgb) {
                        int r = (rgb >> 16) & 255;
                        int g = (rgb >> 8) & 255;
                        int b = rgb & 255;
                        boolean blue = b > 130 && r < 130 && b - r > 60 && g < 210;
                        boolean yellow = r > 220 && g > 190 && b < 110;
                        boolean cyan = g > 200 && b > 180 && r < 180;
                        return blue || yellow || cyan;
                    }
                }, Math.max(60, (int) (0.003f * w * w)));
        Blob best = null;
        for (Blob b : blobs) {
            if (b.width() < 0.10f * w || b.width() > 0.42f * w) {
                continue;
            }
            if (b.height() < 0.05f * h || b.height() > 0.30f * h) {
                continue;
            }
            if (b.width() > b.height() * 2.2f || b.height() > b.width() * 2.2f) {
                continue;
            }
            if (inWidgetZones(b, w, h)) {
                continue;
            }
            if (best == null || b.count > best.count) {
                best = b;
            }
        }
        return best;
    }

    /**
     * Finds the red pin flag on the course. A small bright red blob with a light pole below
     * it is accepted; red parts of the corner widgets and banners are skipped.
     */
    public static Blob findPin(Frame f) {
        int w = f.width;
        int h = f.height;
        List<Blob> blobs = Blobs.find(f, (int) (0.05f * w), (int) (0.16f * h),
                (int) (0.97f * w), (int) (0.74f * h), new Blobs.ColorTest() {
                    @Override
                    public boolean matches(int rgb) {
                        int r = (rgb >> 16) & 255;
                        int g = (rgb >> 8) & 255;
                        int b = rgb & 255;
                        return r > 180 && g < 85 && b < 85;
                    }
                }, Math.max(10, (int) (0.00012f * w * w)));
        Blob best = null;
        for (Blob b : blobs) {
            if (b.width() < 0.008f * w || b.width() > 0.09f * w) {
                continue;
            }
            if (b.height() < 0.008f * h || b.height() > 0.09f * h) {
                continue;
            }
            float ratio = (float) b.width() / b.height();
            if (ratio < 0.6f || ratio > 2.4f) {
                continue;
            }
            if (inWidgetZones(b, w, h)) {
                continue;
            }
            if (!hasPoleBelow(f, b)) {
                continue;
            }
            if (best == null || b.count > best.count) {
                best = b;
            }
        }
        return best;
    }

    private static boolean inWidgetZones(Blob b, int w, int h) {
        float cx = b.centerX();
        float cy = b.centerY();
        boolean windBox = cx < 0.27f * w && cy < 0.40f * h;
        boolean sideBoxes = cx > 0.74f * w && cy < 0.52f * h;
        return windBox || sideBoxes;
    }

    private static boolean hasPoleBelow(Frame f, Blob flag) {
        int w = f.width;
        int h = f.height;
        int x0 = Math.max(0, (int) (flag.centerX() - 0.012f * w));
        int x1 = Math.min(w - 1, (int) (flag.centerX() + 0.012f * w));
        int y0 = flag.bottom + 1;
        int y1 = Math.min(h - 1, flag.bottom + (int) (0.07f * h));
        int white = 0;
        for (int y = y0; y <= y1; y++) {
            int base = y * w;
            for (int x = x0; x <= x1; x++) {
                int rgb = f.pixels[base + x];
                int r = (rgb >> 16) & 255;
                int g = (rgb >> 8) & 255;
                int b = rgb & 255;
                if (r > 195 && g > 195 && b > 195) {
                    white++;
                }
            }
        }
        return white >= Math.max(4, (int) (0.00008f * w * w));
    }

    private static boolean isGaugePixel(int rgb) {
        int r = (rgb >> 16) & 255;
        int g = (rgb >> 8) & 255;
        int b = rgb & 255;
        if (b >= 100) {
            return false;
        }
        if (r > 200 && g > 50) {
            return true;
        }
        return g > 225 && r < 200 && g - r > 40;
    }

    private static final Blobs.ColorTest WHITE_BALL = new Blobs.ColorTest() {
        @Override
        public boolean matches(int rgb) {
            int r = (rgb >> 16) & 255;
            int g = (rgb >> 8) & 255;
            int b = rgb & 255;
            return r > 170 && g > 170 && b > 170;
        }
    };
}
