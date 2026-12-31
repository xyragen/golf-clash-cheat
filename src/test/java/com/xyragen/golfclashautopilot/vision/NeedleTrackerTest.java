// Copyright (C) 2026 Xyragen
// SPDX-License-Identifier: GPL-3.0-or-later

package com.xyragen.golfclashautopilot.vision;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class NeedleTrackerTest {
    private static final float CENTER = 240f;
    private static final float HALF_SPAN = 144f;

    private static float sineX(long t, long period, float amplitude) {
        return CENTER + amplitude * (float) Math.sin(2 * Math.PI * t / period);
    }

    @Test
    public void predictsCentreCrossingOfSineSweep() {
        long period = 1000;
        float amplitude = 120f;
        NeedleTracker tracker = new NeedleTracker();
        Long predicted = null;
        for (long t = 0; t <= period; t += 30) {
            tracker.addSample(t, sineX(t, period, amplitude));
            if (t > period * 0.65) {
                Long p = tracker.predictCrossing(t, CENTER, HALF_SPAN);
                if (p != null) {
                    predicted = p;
                }
            }
        }
        assertNotNull("expected a prediction before the crossing", predicted);
        // the sine needle passes the centre at the half period and again at the full period
        assertTrue("predicted " + predicted, Math.abs(predicted - period / 2) <= 25
                || Math.abs(predicted - period) <= 25);
    }

    @Test
    public void predictsLinearSweep() {
        NeedleTracker tracker = new NeedleTracker();
        // needle moves 0.8 px per ms from left to right, crossing centre at t = 1100
        long intersection = 1100;
        for (long t = 900; t <= 1080; t += 30) {
            tracker.addSample(t, CENTER - 0.8f * (intersection - t));
        }
        Long p = tracker.predictCrossing(1080, CENTER, HALF_SPAN);
        assertNotNull(p);
        assertTrue("predicted " + p, Math.abs(p - intersection) <= 12);
    }

    @Test
    public void noPredictionWhileMovingAway() {
        NeedleTracker tracker = new NeedleTracker();
        for (long t = 0; t <= 120; t += 30) {
            tracker.addSample(t, CENTER + 0.5f * t);
        }
        assertNull(tracker.predictCrossing(120, CENTER, HALF_SPAN));
    }

    @Test
    public void noPredictionWhenFarFromCentre() {
        NeedleTracker tracker = new NeedleTracker();
        for (long t = 0; t <= 120; t += 30) {
            tracker.addSample(t, CENTER - 140f + 0.5f * t);
        }
        // still about 80 px away, outside the 0.3 * halfSpan gate
        assertNull(tracker.predictCrossing(120, CENTER, HALF_SPAN));
    }

    @Test
    public void noPredictionWhenStill() {
        NeedleTracker tracker = new NeedleTracker();
        for (long t = 0; t <= 120; t += 30) {
            tracker.addSample(t, CENTER - 10f);
        }
        assertNull(tracker.predictCrossing(120, CENTER, HALF_SPAN));
    }

    @Test
    public void noPredictionWithoutSamples() {
        NeedleTracker tracker = new NeedleTracker();
        assertNull(tracker.predictCrossing(100, CENTER, HALF_SPAN));
        tracker.addSample(100, Float.NaN);
        assertNull(tracker.predictCrossing(100, CENTER, HALF_SPAN));
    }

    @Test
    public void noisySamplesStillPredictWithinTolerance() {
        long period = 800;
        float amplitude = 120f;
        NeedleTracker tracker = new NeedleTracker();
        float[] noise = {0f, 0.6f, -0.4f, 0.8f, -0.7f, 0.2f, -0.5f, 0.3f, -0.8f, 0.4f, -0.2f, 0.7f};
        int k = 0;
        boolean close = false;
        long now = 0;
        for (long t = 0; t <= period; t += 30) {
            tracker.addSample(t, sineX(t, period, amplitude) + noise[k % noise.length]);
            k++;
            now = t;
            Long p = tracker.predictCrossing(t, CENTER, HALF_SPAN);
            if (p != null && (Math.abs(p - period / 2) <= 40 || Math.abs(p - period * 3 / 2) <= 40)) {
                close = true;
            }
        }
        assertTrue("no prediction near the crossing within 40 ms, last sample at " + now, close);
    }

    @Test
    public void samplesOlderThanWindowAreIgnored() {
        NeedleTracker tracker = new NeedleTracker();
        tracker.addSample(0, CENTER - 40);
        tracker.addSample(500, CENTER - 20);
        tracker.addSample(530, CENTER - 10);
        // only the last two samples are inside the window; predicted crossing near 560
        Long p = tracker.predictCrossing(530, CENTER, HALF_SPAN);
        assertNotNull(p);
        assertTrue("predicted " + p, Math.abs(p - 560) <= 25);
    }
}
