// Copyright (C) 2026 Xyragen
// SPDX-License-Identifier: GPL-3.0-or-later

package com.xyragen.golfclashautopilot.vision;

/**
 * Geometry of the rainbow shot gauge that appears while the ball is pulled back.
 * left, right, top and bottom describe the coloured arc. bullX and bullY are the centre
 * of the bullseye, which is the point the needle must aim at for a perfect release.
 * When the bullseye was not found bullX falls back to the arc midpoint and bullY to the
 * top of the arc, and bullFound is false.
 */
public final class Gauge {
    public final int left;
    public final int top;
    public final int right;
    public final int bottom;
    public final float bullX;
    public final float bullY;
    public final boolean bullFound;

    public Gauge(int left, int top, int right, int bottom, float bullX, float bullY, boolean bullFound) {
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
        this.bullX = bullX;
        this.bullY = bullY;
        this.bullFound = bullFound;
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

    @Override
    public String toString() {
        return "Gauge{left=" + left + ", top=" + top + ", right=" + right + ", bottom=" + bottom
                + ", bullX=" + bullX + ", bullY=" + bullY + ", bullFound=" + bullFound + "}";
    }
}
