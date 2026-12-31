// Copyright (C) 2026 Xyragen
// SPDX-License-Identifier: GPL-3.0-or-later

package com.xyragen.golfclashautopilot.vision;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class DetectorsTest {

    @Test
    public void aimViewHasButtonButNoGauge() {
        Frame f = TestFrames.aimFrame(false);
        assertNull(Detectors.findGauge(f));
        Blob button = Detectors.findTakeShotButton(f);
        assertNotNull(button);
        assertEquals(TestFrames.TAKE_SHOT_X, button.centerX(), 2f);
        assertEquals(TestFrames.TAKE_SHOT_Y, button.centerY(), 2f);
        assertNull(Detectors.findAimTarget(f));
        assertNull(Detectors.findPin(f));
    }

    @Test
    public void aimViewFindsTargetRingAndPin() {
        Frame f = TestFrames.aimFrame(true);
        Blob ring = Detectors.findAimTarget(f);
        assertNotNull(ring);
        assertEquals(TestFrames.AIM_RING_X, ring.centerX(), 2f);
        assertEquals(TestFrames.AIM_RING_Y, ring.centerY(), 2f);
        Blob pin = Detectors.findPin(f);
        assertNotNull(pin);
        assertEquals(TestFrames.PIN_X, pin.centerX(), 3f);
    }

    @Test
    public void emptyGreenFrameHasNoDetections() {
        Frame f = TestFrames.green().frame();
        assertNull(Detectors.findGauge(f));
        assertNull(Detectors.findTakeShotButton(f));
        assertNull(Detectors.findAimTarget(f));
        assertNull(Detectors.findPin(f));
    }

    @Test
    public void shotViewDetectsGaugeBallAndPowerRing() {
        Frame f = TestFrames.shotFrame(0f);
        assertNull(Detectors.findTakeShotButton(f));
        Gauge g = Detectors.findGauge(f);
        assertNotNull(g);
        assertTrue(g.bullFound);
        assertEquals(TestFrames.BULL_X, g.bullX, 3f);
        assertEquals(TestFrames.BULL_Y, g.bullY, 3f);
        assertTrue(g.width() > 0.4f * TestFrames.W);

        Blob anchor = Detectors.findAnchorBall(f, g);
        assertNotNull(anchor);
        assertEquals(TestFrames.ANCHOR_X, anchor.centerX(), 3f);
        assertEquals(TestFrames.ANCHOR_Y, anchor.centerY(), 3f);

        Blob pulled = Detectors.findPulledBall(f, g, anchor);
        assertNotNull(pulled);
        assertEquals(TestFrames.PULL_X, pulled.centerX(), 3f);
        assertEquals(TestFrames.PULL_Y, pulled.centerY(), 3f);

        Blob ring = Detectors.findPowerRing(f, g, anchor);
        assertNotNull(ring);
        assertEquals(TestFrames.PULL_X, ring.centerX(), 3f);
        assertEquals(TestFrames.PULL_Y, ring.centerY(), 3f);
    }

    @Test
    public void shotViewWithoutRingStillFindsBall() {
        Frame f = TestFrames.shotFrame(0f, TestFrames.PULL_Y, -1);
        Gauge g = Detectors.findGauge(f);
        assertNotNull(g);
        Blob anchor = Detectors.findAnchorBall(f, g);
        assertNotNull(anchor);
        assertNull(Detectors.findPowerRing(f, g, anchor));
    }

    @Test
    public void pulledBallDetectedAwayFromRing() {
        // ball above the ring so the two shapes do not overlap in the synthetic frame
        Frame f = TestFrames.shotFrame(0f, 740, TestFrames.PULL_Y);
        Gauge g = Detectors.findGauge(f);
        Blob anchor = Detectors.findAnchorBall(f, g);
        Blob pulled = Detectors.findPulledBall(f, g, anchor);
        assertNotNull(pulled);
        assertEquals(740, pulled.centerY(), 3f);
        Blob ring = Detectors.findPowerRing(f, g, anchor);
        assertNotNull(ring);
        assertEquals(TestFrames.PULL_Y, ring.centerY(), 3f);
    }

    @Test
    public void needleIsCentredWhenStraight() {
        Frame f = TestFrames.shotFrame(0f);
        Gauge g = Detectors.findGauge(f);
        float x = Detectors.findNeedleX(f, g);
        assertEquals(g.bullX, x, 1.0f);
    }

    @Test
    public void needleCentroidMovesWithTilt() {
        Gauge ref = Detectors.findGauge(TestFrames.shotFrame(0f));
        float centre = Detectors.findNeedleX(TestFrames.shotFrame(0f), ref);
        float left = Detectors.findNeedleX(TestFrames.shotFrame(-70f), ref);
        float right = Detectors.findNeedleX(TestFrames.shotFrame(70f), ref);
        assertTrue("left " + left + " should be left of " + centre, left < centre - 10f);
        assertTrue("right " + right + " should be right of " + centre, right > centre + 10f);
        float near = Detectors.findNeedleX(TestFrames.shotFrame(30f), ref);
        assertTrue(near > centre && near < right);
    }

    @Test
    public void needleMissingWithoutBullseye() {
        Gauge g = new Gauge(98, 416, 382, 510, 240, 416, false);
        assertTrue(Float.isNaN(Detectors.findNeedleX(TestFrames.shotFrame(0f), g)));
    }
}
