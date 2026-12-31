// Copyright (C) 2026 Xyragen
// SPDX-License-Identifier: GPL-3.0-or-later

package com.xyragen.golfclashautopilot.vision;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Connected component search on colour masks. Kept generic so every detector can share one
 * flood fill instead of repeating it.
 */
public final class Blobs {

    /** Returns true for a packed 0xRRGGBB pixel that belongs to the mask. */
    public interface ColorTest {
        boolean matches(int rgb);
    }

    private Blobs() {
    }

    /**
     * Finds 4 connected blobs that match the colour test inside the inclusive region.
     * Blobs with fewer than minCount pixels are dropped. The list is sorted by count,
     * largest first.
     */
    public static List<Blob> find(Frame frame, int x0, int y0, int x1, int y1, ColorTest test, int minCount) {
        int w = frame.width;
        int h = frame.height;
        x0 = Math.max(0, x0);
        y0 = Math.max(0, y0);
        x1 = Math.min(w - 1, x1);
        y1 = Math.min(h - 1, y1);
        if (x0 > x1 || y0 > y1) {
            return Collections.emptyList();
        }

        int rw = x1 - x0 + 1;
        int rh = y1 - y0 + 1;
        boolean[] mask = new boolean[rw * rh];
        for (int y = y0; y <= y1; y++) {
            int base = y * w;
            int out = (y - y0) * rw;
            for (int x = x0; x <= x1; x++) {
                if (test.matches(frame.pixels[base + x])) {
                    mask[out + (x - x0)] = true;
                }
            }
        }

        List<Blob> result = new ArrayList<>();
        int[] queue = new int[rw * rh];
        for (int start = 0; start < mask.length; start++) {
            if (!mask[start]) {
                continue;
            }
            int qh = 0;
            int qt = 0;
            queue[qt++] = start;
            mask[start] = false;
            int count = 0;
            int minX = Integer.MAX_VALUE;
            int maxX = Integer.MIN_VALUE;
            int minY = Integer.MAX_VALUE;
            int maxY = Integer.MIN_VALUE;
            while (qh < qt) {
                int idx = queue[qh++];
                int cy = idx / rw;
                int cx = idx - cy * rw;
                count++;
                if (cx < minX) minX = cx;
                if (cx > maxX) maxX = cx;
                if (cy < minY) minY = cy;
                if (cy > maxY) maxY = cy;
                if (cx > 0 && mask[idx - 1]) {
                    mask[idx - 1] = false;
                    queue[qt++] = idx - 1;
                }
                if (cx < rw - 1 && mask[idx + 1]) {
                    mask[idx + 1] = false;
                    queue[qt++] = idx + 1;
                }
                if (cy > 0 && mask[idx - rw]) {
                    mask[idx - rw] = false;
                    queue[qt++] = idx - rw;
                }
                if (cy < rh - 1 && mask[idx + rw]) {
                    mask[idx + rw] = false;
                    queue[qt++] = idx + rw;
                }
            }
            if (count >= minCount) {
                result.add(new Blob(count, x0 + minX, y0 + minY, x0 + maxX, y0 + maxY));
            }
        }
        result.sort(new Comparator<Blob>() {
            @Override
            public int compare(Blob a, Blob b) {
                return Integer.compare(b.count, a.count);
            }
        });
        return result;
    }
}
