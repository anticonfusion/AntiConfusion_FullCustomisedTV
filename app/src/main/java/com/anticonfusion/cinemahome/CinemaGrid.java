package com.anticonfusion.cinemahome;

/** Shared row geometry for layout and directional navigation. */
final class CinemaGrid {
    static final int COLUMNS = 5;
    static final float SCALE = 1.075f;
    static final float RADIUS = .205f;

    static int offset(int position, int count, int columns, int inner) {
        if (position < 0 || position >= count) return 0;
        int remaining = count - position / columns * columns;
        return Math.round(Math.max(0, columns - remaining) * inner / (2f * columns));
    }

    // Choose the nearest column in a centred short row. Break ties towards the same column.
    static int vertical(int pos, int count, int columns, boolean down) {
        int next = (pos / columns + (down ? 1 : -1)) * columns;
        if (next < 0 || next >= count) return pos;
        int diff = offset(pos, count, columns, columns * 2) - offset(next, count, columns, columns * 2);
        int column = Math.max(0, Math.min(columns - 1, pos % columns + diff / 2));
        return Math.min(count - 1, next + column);
    }

    static int width(int inner, int columns, float density) {
        int desired = Math.round(123f * density);
        return inner <= 0 ? desired : Math.min(desired, Math.round(.78f * inner / columns));
    }
}
