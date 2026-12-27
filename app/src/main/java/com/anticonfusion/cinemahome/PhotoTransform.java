package com.anticonfusion.cinemahome;

/** Fit the rotated image, then magnify about the viewport centre. Pan in screen pixels. */
final class PhotoTransform {
    private static final int[] STEPS = {100, 150, 200, 300, 400};
    private int step, angle;
    private float limitX, limitY;
    float x, y, scale;

    int percent() { return STEPS[step]; }
    int angle() { return angle; }
    boolean zoomed() { return step != 0; }

    void reset() {
        angle = 0;
        fitToScreen();
    }

    void fitToScreen() {
        step = 0;
        limitX = limitY = 0;
        x = y = 0;
    }

    void rotate() {
        angle = (angle + 90) % 360;
        x = y = 0;
    }

    void zoom(int delta) {
        int previous = percent();
        step = Math.floorMod(step + delta, STEPS.length);
        if (!zoomed()) {
            fitToScreen();
            return;
        }
        // Keep the same point under the centre of the screen when zooming further.
        x *= (float) percent() / previous;
        y *= (float) percent() / previous;
    }

    void fit(int width, int height, int imageWidth, int imageHeight) {
        boolean sideways = angle % 180 != 0;
        int w = sideways ? imageHeight : imageWidth;
        int h = sideways ? imageWidth : imageHeight;
        if (width <= 0 || height <= 0 || w <= 0 || h <= 0) {
            scale = limitX = limitY = 0;
        } else {
            scale = Math.min((float) width / w, (float) height / h) * percent() / 100f;
            limitX = Math.max(0, (w * scale - width) * .5f);
            limitY = Math.max(0, (h * scale - height) * .5f);
        }
        pan(0, 0);
    }

    boolean canPan(int dx, int dy) {
        // Ignore subpixel rounding when the photo fits on one axis.
        return (dx != 0 && limitX + dx * x > .5f)
                || (dy != 0 && limitY + dy * y > .5f);
    }

    void pan(float dx, float dy) {
        x = Math.max(-limitX, Math.min(limitX, x - dx));
        y = Math.max(-limitY, Math.min(limitY, y - dy));
    }
}
