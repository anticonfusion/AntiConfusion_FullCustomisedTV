package com.anticonfusion.cinemahome;

import java.nio.ByteBuffer;

/** Compose the visible portion of HEIC tiles directly into a scaled, upright raster. */
final class HeicGrid {
    final int width, height, tileWidth, tileHeight, count;
    final int[] pixels;
    private final int columns, angle, sourceWidth, sourceHeight;
    private final int[] sampleX, sampleY;
    private final int yScale, bias, redV, greenU, greenV, blueU;

    HeicGrid(int w, int h, int tw, int th, int cols, int rows, int rotation, int limit,
             boolean fullRange, boolean rec709) {
        if (w < 1 || h < 1 || w > 32768 || h > 32768 || tw < 1 || th < 1
                || tw > 8192 || th > 8192 || (long)tw * th > 16777216
                || cols != (w - 1) / tw + 1 || rows != (h - 1) / th + 1
                || (long)cols * rows > 512 || (long)cols * rows * tw * th > 100000000
                || rotation < 0 || rotation >= 360 || rotation % 90 != 0
                || limit < 1 || limit > 1920) throw new IllegalArgumentException("Invalid HEIC layout");
        sourceWidth = w;
        sourceHeight = h;
        tileWidth = tw;
        tileHeight = th;
        columns = cols;
        count = cols * rows;
        angle = rotation;
        sampleX = samples(w, Math.max(w,h), limit);
        sampleY = samples(h, Math.max(w,h), limit);
        width = angle % 180 == 0 ? sampleX.length : sampleY.length;
        height = angle % 180 == 0 ? sampleY.length : sampleX.length;
        pixels = new int[width * height];

        // Fixed-point Y'CbCr conversion. Respect both full and video-range HEVC.
        yScale = fullRange ? 256 : 298;
        bias = 128 - (fullRange ? 0 : 16 * yScale);
        redV = rec709 ? (fullRange ? 403 : 459) : (fullRange ? 359 : 409);
        greenU = rec709 ? (fullRange ? 48 : 55) : (fullRange ? 88 : 100);
        greenV = rec709 ? (fullRange ? 120 : 136) : (fullRange ? 183 : 208);
        blueU = rec709 ? (fullRange ? 475 : 541) : (fullRange ? 454 : 516);
    }

    // A common sampling grid across the image avoids seams at partial tile boundaries.
    private static int[] samples(int source, int longest, int limit) {
        int size = longest <= limit ? source : Math.max(1, source * limit / longest);
        int[] positions = new int[size];
        for (int i = 0; i < size; i++) positions[i] = (2*i + 1) * source / (2*size);
        return positions;
    }

    static final class Plane {
        final ByteBuffer data;
        final int row, step, offset;

        Plane(ByteBuffer data, int row, int step) {
            this.data = data;
            this.row = row;
            this.step = step;
            offset = data.position();
        }

        int at(int x, int y) {
            return data.get(offset + row*y + step*x) & 255;
        }
    }

    private static int channel(int value) {
        return Math.max(0, Math.min(255, value >> 8));
    }

    void put(int index, int left, int top, int w, int h, Plane y, Plane u, Plane v) {
        int x0 = index % columns * tileWidth, y0 = index / columns * tileHeight;
        int endX = Math.min(sourceWidth, x0 + tileWidth);
        int endY = Math.min(sourceHeight, y0 + tileHeight);
        if (index < 0 || index >= count || left < 0 || top < 0 || w < endX-x0 || h < endY-y0)
            throw new IllegalArgumentException("Incomplete HEIC tile");
        int first = 0;
        while (first < sampleX.length && sampleX[first] < x0) first++;
        int stride = angle == 0 ? 1 : angle == 90 ? width : angle == 180 ? -1 : -width;
        for (int j = 0; j < sampleY.length && sampleY[j] < endY; j++) {
            if (sampleY[j] < y0) continue;
            int sy = top + sampleY[j] - y0;
            int start;
            switch (angle) {
                case 90:  start = width - 1 - j; break;
                case 180: start = pixels.length - 1 - j * width; break;
                case 270: start = pixels.length - width + j; break;
                default:  start = j * width;
            }
            for (int i = first; i < sampleX.length && sampleX[i] < endX; i++) {
                int sx = left + sampleX[i] - x0;
                int yy = yScale * y.at(sx,sy) + bias;
                int cb = u.at(sx/2,sy/2) - 128, cr = v.at(sx/2,sy/2) - 128;
                pixels[start + i * stride] = 0xff000000 | channel(yy + redV * cr) << 16
                        | channel(yy - greenU * cb - greenV * cr) << 8 | channel(yy + blueU * cb);
            }
        }
    }
}
