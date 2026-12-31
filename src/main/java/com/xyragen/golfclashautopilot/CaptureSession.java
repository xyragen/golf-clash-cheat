// Copyright (C) 2026 Xyragen
// SPDX-License-Identifier: GPL-3.0-or-later

package com.xyragen.golfclashautopilot;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Handler;
import android.os.SystemClock;

import java.nio.ByteBuffer;

/**
 * MediaProjection screen capture into a small reusable ARGB buffer.
 *
 * The virtual display renders the screen scaled down to frameWidth, so vision runs on
 * about half a million pixels per frame instead of ten million on a 1440 x 3120 phone.
 * Frames arrive on the handler passed to the constructor (the main thread for the
 * service). The pixel array is reused, so listeners must finish with it before returning.
 */
public final class CaptureSession {

    /** Receives frames and capture termination. Called on the handler thread. */
    public interface Listener {
        void onFrame(int[] pixels, int width, int height, long timeMs);

        void onCaptureStopped();
    }

    private final Handler handler;
    private final Listener listener;
    private MediaProjection projection;
    private VirtualDisplay virtualDisplay;
    private ImageReader imageReader;
    private int width;
    private int height;
    private int[] pixels;
    private boolean released;

    public CaptureSession(Handler handler, Listener listener) {
        this.handler = handler;
        this.listener = listener;
    }

    /**
     * Starts capture using the consent result from MediaProjectionManager.createScreenCaptureIntent.
     *
     * @return false when the projection could not be created; errors are not thrown
     */
    public boolean start(Context context, MediaProjectionManager manager, int resultCode,
                         Intent resultData, int screenWidth, int screenHeight, int frameWidth) {
        if (released || resultData == null || screenWidth <= 0 || screenHeight <= 0) {
            return false;
        }
        width = frameWidth;
        height = Math.round((float) frameWidth * screenHeight / screenWidth);
        height += height & 1;
        pixels = new int[width * height];

        MediaProjection mp = manager.getMediaProjection(resultCode, resultData);
        if (mp == null) {
            return false;
        }
        projection = mp;
        projection.registerCallback(new MediaProjection.Callback() {
            @Override
            public void onStop() {
                boolean notify = !released;
                releaseInternal(true);
                if (notify) {
                    listener.onCaptureStopped();
                }
            }
        }, handler);

        imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 3);
        imageReader.setOnImageAvailableListener(new ImageReader.OnImageAvailableListener() {
            @Override
            public void onImageAvailable(ImageReader reader) {
                Image image = reader.acquireLatestImage();
                if (image == null) {
                    return;
                }
                try {
                    readImage(image);
                } catch (RuntimeException e) {
                    // A torn down surface can throw here between a stop and this callback.
                } finally {
                    image.close();
                }
            }
        }, handler);

        int density = context.getResources().getDisplayMetrics().densityDpi;
        virtualDisplay = projection.createVirtualDisplay("autopilotCapture", width, height, density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, imageReader.getSurface(), null, handler);
        if (virtualDisplay == null) {
            releaseInternal(false);
            return false;
        }
        return true;
    }

    private void readImage(Image image) {
        Image.Plane plane = image.getPlanes()[0];
        ByteBuffer buffer = plane.getBuffer();
        buffer.rewind();
        int rowStride = plane.getRowStride();
        int pixelStride = plane.getPixelStride();
        int w = width;
        int h = height;
        for (int y = 0; y < h; y++) {
            int pos = y * rowStride;
            int out = y * w;
            for (int x = 0; x < w; x++, pos += pixelStride) {
                int r = buffer.get(pos) & 0xFF;
                int g = buffer.get(pos + 1) & 0xFF;
                int b = buffer.get(pos + 2) & 0xFF;
                pixels[out + x] = (r << 16) | (g << 8) | b;
            }
        }
        listener.onFrame(pixels, w, h, SystemClock.uptimeMillis());
    }

    /** Stops capture and releases the projection. Safe to call more than once. */
    public void stop() {
        releaseInternal(false);
    }

    private void releaseInternal(boolean fromSystem) {
        if (released) {
            return;
        }
        released = true;
        if (virtualDisplay != null) {
            virtualDisplay.release();
            virtualDisplay = null;
        }
        if (imageReader != null) {
            imageReader.close();
            imageReader = null;
        }
        if (projection != null) {
            MediaProjection p = projection;
            projection = null;
            if (!fromSystem) {
                p.stop();
            }
        }
    }
}
