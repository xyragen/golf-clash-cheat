// Copyright (C) 2026 Xyragen
// SPDX-License-Identifier: GPL-3.0-or-later

package com.xyragen.golfclashautopilot.vision;

/**
 * One screen capture frame. Pixels are packed 0xRRGGBB values in row major order and the
 * buffer is reused by the capture session, so a frame must not be kept after the callback
 * that delivered it returns.
 */
public final class Frame {
    public final int width;
    public final int height;
    public final int[] pixels;

    public Frame(int width, int height, int[] pixels) {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Frame size must be positive");
        }
        if (pixels == null || pixels.length < width * height) {
            throw new IllegalArgumentException("Pixel buffer is too small for the frame size");
        }
        this.width = width;
        this.height = height;
        this.pixels = pixels;
    }
}
