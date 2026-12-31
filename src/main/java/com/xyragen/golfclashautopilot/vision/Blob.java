// Copyright (C) 2026 Xyragen
// SPDX-License-Identifier: GPL-3.0-or-later

package com.xyragen.golfclashautopilot.vision;

/**
 * A connected group of matching pixels with its bounding box and pixel count.
 * All coordinates are frame pixels and the edges are inclusive.
 */
public final class Blob {
    public final int count;
    public final int left;
    public final int top;
    public final int right;
    public final int bottom;

    public Blob(int count, int left, int top, int right, int bottom) {
        this.count = count;
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
    }

    public int width() {
        return right - left + 1;
    }

    public int height() {
        return bottom - top + 1;
    }

    public float centerX() {
        return (left + right) / 2f;
    }

    public float centerY() {
        return (top + bottom) / 2f;
    }

    @Override
    public String toString() {
        return "Blob{count=" + count + ", left=" + left + ", top=" + top
                + ", right=" + right + ", bottom=" + bottom + "}";
    }
}
