// Copyright (C) 2026 Xyragen
// SPDX-License-Identifier: GPL-3.0-or-later

package com.xyragen.golfclashautopilot.vision;

/**
 * Tracks the timing needle position over time and predicts when it will pass the centre
 * of the bullseye next. A short linear fit over recent samples is enough because the
 * needle moves almost straight while it is near the centre of the gauge.
 */
public final class NeedleTracker {
    private static final int CAPACITY = 64;
    private static final long WINDOW_MS = 90;

    private final long[] times = new long[CAPACITY];
    private final float[] xs = new float[CAPACITY];
    private int size = 0;
    private int head = 0;

    public void reset() {
        size = 0;
        head = 0;
    }

    /**
     * Adds a needle position sample. times run on the same clock as the one passed to
     * predictCrossing. NaN samples are ignored.
     */
    public void addSample(long timeMs, float x) {
        if (Float.isNaN(x) || Float.isInfinite(x)) {
            return;
        }
        if (size > 0) {
            int last = (head - 1 + CAPACITY) % CAPACITY;
            if (timeMs < times[last]) {
                return;
            }
            if (timeMs == times[last]) {
                xs[last] = x;
                return;
            }
        }
        times[head] = timeMs;
        xs[head] = x;
        head = (head + 1) % CAPACITY;
        if (size < CAPACITY) {
            size++;
        }
    }

    public int sampleCount() {
        return size;
    }

    /**
     * Predicts the time when the needle centre next reaches centerX.
     *
     * @param nowMs    current time on the sample clock
     * @param centerX  x of the bullseye centre
     * @param halfSpan half width of the gauge in frame pixels
     * @return predicted crossing time in milliseconds, or null when there is no usable
     *         prediction because the needle is too far from the centre, moving away from
     *         it, has no clear motion yet, or would cross too far in the future
     */
    public Long predictCrossing(long nowMs, float centerX, float halfSpan) {
        if (size < 2 || halfSpan <= 0) {
            return null;
        }
        int lastIdx = (head - 1 + CAPACITY) % CAPACITY;
        long lastT = times[lastIdx];
        float lastX = xs[lastIdx];
        if (nowMs - lastT > 250) {
            return null;
        }
        float offset = centerX - lastX;
        if (Math.abs(offset) > 0.3f * halfSpan) {
            return null;
        }

        // least squares slope of the samples in the recent window
        double sT = 0;
        double sX = 0;
        double sTT = 0;
        double sTX = 0;
        int n = 0;
        for (int k = 0; k < size; k++) {
            int idx = (head - 1 - k + CAPACITY) % CAPACITY;
            long age = lastT - times[idx];
            if (age > WINDOW_MS) {
                break;
            }
            sT += -age;
            sX += xs[idx];
            sTT += (double) age * age;
            sTX += xs[idx] * -age;
            n++;
        }
        if (n < 2) {
            return null;
        }
        double denom = n * sTT - sT * sT;
        if (Math.abs(denom) < 1e-6) {
            return null;
        }
        double v = (n * sTX - sT * sX) / denom; // pixels per ms
        if (Math.abs(v) < 0.03) {
            return null;
        }
        // v and offset must point the same way, otherwise the needle is leaving the centre
        if (v * offset <= 0) {
            return null;
        }
        long crossing = Math.round(lastT + offset / v);
        long dt = crossing - nowMs;
        if (dt < -25 || dt > 420) {
            return null;
        }
        return crossing;
    }
}
