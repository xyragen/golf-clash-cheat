// Copyright (C) 2026 Xyragen
// SPDX-License-Identifier: GPL-3.0-or-later

package com.xyragen.golfclashautopilot.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.xyragen.golfclashautopilot.vision.Frame;
import com.xyragen.golfclashautopilot.vision.TestFrames;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.PriorityQueue;

public class AutopilotEngineTest {

    private static final int SCREEN_W = 1440;
    private static final int SCREEN_H = 3120;
    private static final float SCALE = SCREEN_W / (float) TestFrames.W;
    private static final long FRAME_MS = 30;
    private static final long T0 = 1000;

    private static final class Task implements Comparable<Task> {
        final long at;
        final long seq;
        final Runnable runnable;

        Task(long at, long seq, Runnable runnable) {
            this.at = at;
            this.seq = seq;
            this.runnable = runnable;
        }

        @Override
        public int compareTo(Task o) {
            if (at != o.at) {
                return Long.compare(at, o.at);
            }
            return Long.compare(seq, o.seq);
        }
    }

    /** Virtual clock that runs delayed engine tasks in order. */
    private static final class FakeScheduler implements AutopilotEngine.Scheduler {
        long now;
        long seq;
        final PriorityQueue<Task> queue = new PriorityQueue<>();

        @Override
        public void postDelayed(Runnable action, long delayMs) {
            queue.add(new Task(now + Math.max(0, delayMs), seq++, action));
        }

        @Override
        public void remove(Runnable action) {
            queue.removeIf(t -> t.runnable == action);
        }

        void advanceTo(long target) {
            while (true) {
                Task t = queue.peek();
                if (t == null || t.at > target) {
                    break;
                }
                queue.poll();
                now = Math.max(now, t.at);
                t.runnable.run();
            }
            now = target;
        }

        boolean hasPending() {
            return !queue.isEmpty();
        }
    }

    /** Records every gesture and behaves like an eventually completing drag. */
    private static final class FakeGestures implements AutopilotEngine.Gestures {
        final FakeScheduler clock;
        boolean ready = true;
        boolean holding;
        long holdReadyAt;
        final List<String> calls = new ArrayList<>();
        long tapAt = -1;
        float tapX;
        float tapY;
        long dragAt = -1;
        float dragX0;
        float dragY0;
        float dragX1;
        float dragY1;
        long pullAt = -1;
        float pullX0;
        float pullY0;
        float pullX1;
        float pullY1;
        long pullDuration;
        int continueCount;
        float lastContinueX;
        float lastContinueY;
        long endHoldAt = -1;

        FakeGestures(FakeScheduler clock) {
            this.clock = clock;
        }

        @Override
        public boolean isReady() {
            return ready;
        }

        @Override
        public boolean tap(float x, float y) {
            calls.add("tap");
            tapAt = clock.now;
            tapX = x;
            tapY = y;
            return true;
        }

        @Override
        public boolean drag(float x0, float y0, float x1, float y1, long durationMs) {
            calls.add("drag");
            dragAt = clock.now;
            dragX0 = x0;
            dragY0 = y0;
            dragX1 = x1;
            dragY1 = y1;
            return true;
        }

        @Override
        public boolean beginPull(float x0, float y0, float x1, float y1, long durationMs) {
            calls.add("beginPull");
            pullAt = clock.now;
            pullX0 = x0;
            pullY0 = y0;
            pullX1 = x1;
            pullY1 = y1;
            pullDuration = durationMs;
            holding = true;
            holdReadyAt = clock.now + durationMs;
            return true;
        }

        @Override
        public boolean continueHold(float x, float y, long durationMs) {
            calls.add("continueHold");
            continueCount++;
            lastContinueX = x;
            lastContinueY = y;
            holdReadyAt = clock.now + durationMs;
            return true;
        }

        @Override
        public boolean endHold() {
            calls.add("endHold");
            holding = false;
            endHoldAt = clock.now;
            return true;
        }

        @Override
        public boolean isHolding() {
            return holding && clock.now >= holdReadyAt;
        }
    }

    private static final class Rig {
        final FakeScheduler scheduler = new FakeScheduler();
        final FakeGestures gestures = new FakeGestures(scheduler);
        final AutopilotEngine engine;

        Rig(boolean aimAssist, int releaseLeadMs) {
            this(aimAssist, releaseLeadMs, 0.21f);
        }

        Rig(boolean aimAssist, int releaseLeadMs, float pullFraction) {
            AutopilotEngine.Config config = new AutopilotEngine.Config();
            config.aimAssist = aimAssist;
            config.releaseLeadMs = releaseLeadMs;
            config.pullFraction = pullFraction;
            engine = new AutopilotEngine(config, gestures, scheduler);
            engine.setScreenSize(SCREEN_W, SCREEN_H);
            scheduler.now = T0;
            engine.setEnabled(true);
        }

        void frame(Frame f, long t) {
            scheduler.advanceTo(t);
            engine.onFrame(f, t);
        }
    }

    private static float sineTip(long t, long start, long periodMs) {
        return (float) (120.0 * Math.sin(2 * Math.PI * (t - start) / periodMs));
    }

    @Test
    public void playsShotAndReleasesOnCentre() {
        Rig rig = new Rig(false, 20);
        Frame aim = TestFrames.aimFrame(false);
        rig.frame(aim, T0);
        rig.frame(aim, T0 + FRAME_MS);

        assertEquals(1, rig.gestures.calls.size());
        assertEquals("tap", rig.gestures.calls.get(0));
        assertEquals(T0 + FRAME_MS, rig.gestures.tapAt);
        assertEquals(TestFrames.TAKE_SHOT_X * SCALE, rig.gestures.tapX, 2f);
        assertEquals(TestFrames.TAKE_SHOT_Y * SCALE, rig.gestures.tapY, 2f);

        long start = T0 + 2 * FRAME_MS;
        long period = 900;
        long expectedRelease = start + 450 + 450 + 20; // first holdable crossing plus lead
        for (long t = start; t <= 2250; t += FRAME_MS) {
            rig.frame(TestFrames.shotFrame(sineTip(t, start, period)), t);
        }

        assertEquals("beginPull", rig.gestures.calls.get(1));
        assertEquals("endHold", rig.gestures.calls.get(2));
        assertEquals(TestFrames.ANCHOR_X * SCALE, rig.gestures.pullX0, 2f);
        assertEquals(TestFrames.ANCHOR_Y * SCALE, rig.gestures.pullY0, 2f);
        assertEquals(TestFrames.PULL_X * SCALE, rig.gestures.pullX1, 2f);
        assertEquals(TestFrames.PULL_Y * SCALE, rig.gestures.pullY1, 2f);
        assertEquals(AutopilotEngine.PULL_MS, rig.gestures.pullDuration);
        assertTrue("released at " + rig.gestures.endHoldAt + " expected about " + expectedRelease,
                Math.abs(rig.gestures.endHoldAt - expectedRelease) <= 40);

        // the gauge is gone, the engine runs its cooldown, then the next aim view arrives
        rig.frame(TestFrames.aimFrame(false), 2500);
        assertEquals(3, rig.gestures.calls.size());
        rig.frame(aim, 3100);
        rig.frame(aim, 3130);
        rig.frame(aim, 3160);
        assertEquals("tap", rig.gestures.calls.get(3));
        assertEquals(3130, rig.gestures.tapAt);
    }

    @Test
    public void adjustsBallIntoPowerRingWhenRingAppearsLate() {
        Rig rig = new Rig(false, 20, 0.10f);
        Frame aim = TestFrames.aimFrame(false);
        rig.frame(aim, T0);
        rig.frame(aim, T0 + FRAME_MS);

        long start = T0 + 2 * FRAME_MS;
        long period = 1000;
        int fallbackY = Math.round(TestFrames.ANCHOR_Y + 0.10f * TestFrames.H); // 740
        long expectedRelease = start + 1000 + 20;

        // ring is not visible during the first frames, so the pull uses the fallback height
        for (long t = start; t <= 1300; t += FRAME_MS) {
            rig.frame(TestFrames.shotFrame(sineTip(t, start, period), fallbackY, -1), t);
        }
        assertEquals("beginPull", rig.gestures.calls.get(1));
        assertEquals(fallbackY * SCALE, rig.gestures.pullY1, 3f);

        // the ring shows up below the ball; the engine should move the ball into it once
        for (long t = 1330; t <= 1700; t += FRAME_MS) {
            rig.frame(TestFrames.shotFrame(sineTip(t, start, period), fallbackY, TestFrames.PULL_Y), t);
        }
        assertEquals(1, rig.gestures.continueCount);
        assertEquals(TestFrames.PULL_X * SCALE, rig.gestures.lastContinueX, 2f);
        assertEquals(TestFrames.PULL_Y * SCALE, rig.gestures.lastContinueY, 2f);

        // the ball is inside the ring now, so no further adjustment is needed
        for (long t = 1730; t <= 2300; t += FRAME_MS) {
            rig.frame(TestFrames.shotFrame(sineTip(t, start, period), TestFrames.PULL_Y, TestFrames.PULL_Y), t);
        }
        assertEquals(1, rig.gestures.continueCount);
        assertEquals("endHold", rig.gestures.calls.get(rig.gestures.calls.size() - 1));
        assertTrue("released at " + rig.gestures.endHoldAt + " expected about " + expectedRelease,
                Math.abs(rig.gestures.endHoldAt - expectedRelease) <= 40);
    }

    @Test
    public void aimAssistDragsTargetRingToPinThenTakesShot() {
        Rig rig = new Rig(true, 20);
        Frame withTargets = TestFrames.aimFrame(TestFrames.AIM_RING_X, TestFrames.AIM_RING_Y,
                TestFrames.PIN_X, TestFrames.PIN_Y);
        rig.frame(withTargets, T0);
        rig.frame(withTargets, T0 + FRAME_MS);

        assertEquals(1, rig.gestures.calls.size());
        assertEquals("drag", rig.gestures.calls.get(0));
        assertEquals(TestFrames.AIM_RING_X * SCALE, rig.gestures.dragX0, 2f);
        assertEquals(TestFrames.AIM_RING_Y * SCALE, rig.gestures.dragY0, 2f);
        assertEquals(TestFrames.PIN_X * SCALE, rig.gestures.dragX1, 3f);
        assertEquals(TestFrames.PIN_Y * SCALE, rig.gestures.dragY1, 3f);
        long dragAt = rig.gestures.dragAt;

        // after the drag the ring sits on the pin, so the engine just taps Take Shot
        Frame aligned = TestFrames.aimFrame(TestFrames.PIN_X, TestFrames.PIN_Y,
                TestFrames.PIN_X, TestFrames.PIN_Y);
        for (long t = T0 + 2 * FRAME_MS; t <= dragAt + 1300; t += FRAME_MS) {
            rig.frame(aligned, t);
        }
        assertEquals(2, rig.gestures.calls.size());
        assertEquals("tap", rig.gestures.calls.get(1));
        assertTrue(rig.gestures.tapAt > dragAt);
        assertEquals(0, rig.gestures.continueCount);
    }

    @Test
    public void puttViewDoesNotGrabTheBall() {
        Rig rig = new Rig(false, 20);
        Frame aim = TestFrames.aimFrame(false);
        rig.frame(aim, T0);
        rig.frame(aim, T0 + FRAME_MS);
        assertEquals("tap", rig.gestures.calls.get(0));

        // no rainbow gauge ever appears, as in a putt view
        Frame green = TestFrames.green().frame();
        for (long t = T0 + 2 * FRAME_MS; t <= T0 + 4700; t += FRAME_MS) {
            rig.frame(green, t);
        }
        assertEquals(1, rig.gestures.calls.size());
        assertEquals("Waiting for your turn", rig.engine.status());

        // back in the aim view the autopilot carries on
        rig.frame(aim, T0 + 4800);
        rig.frame(aim, T0 + 4830);
        assertEquals("tap", rig.gestures.calls.get(1));
    }

    @Test
    public void disablingDuringHoldLiftsTheFinger() {
        Rig rig = new Rig(false, 20);
        Frame aim = TestFrames.aimFrame(false);
        rig.frame(aim, T0);
        rig.frame(aim, T0 + FRAME_MS);
        long start = T0 + 2 * FRAME_MS;
        // needle stays on the centre, so no release is predicted
        for (long t = start; t <= 1700; t += FRAME_MS) {
            rig.frame(TestFrames.shotFrame(0f), t);
        }
        assertEquals("Timing", rig.engine.status());
        assertTrue(rig.gestures.isHolding());

        rig.engine.setEnabled(false);
        assertEquals("endHold", rig.gestures.calls.get(rig.gestures.calls.size() - 1));
        assertEquals("Paused", rig.engine.status());
        assertFalse(rig.gestures.isHolding());
        assertFalse(rig.scheduler.hasPending());

        rig.scheduler.advanceTo(4000);
        assertEquals(3, rig.gestures.calls.size());
    }
}
