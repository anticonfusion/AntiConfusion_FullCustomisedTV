package com.anticonfusion.cinemahome;

import org.junit.Test;
import static org.junit.Assert.*;

public class CinemaGridTest {
    @Test public void everyRowIsCentredAfterInstallOrRemoval() {
        int cols = CinemaGrid.COLUMNS;
        assertEquals(5, cols);
        for (int n = 1; n <= 32; n++) {
            for (int i = 0; i < n; i++) {
                int offset = CinemaGrid.offset(i, n, cols, 1600);
                int size = Math.min(cols, n - i / cols * cols);
                assertEquals(1600, offset * 2 + size * 320);
            }
            assertEquals(0, CinemaGrid.offset(n, n, cols, 1600));
        }
    }
    @Test public void partialRowIsReachableInBothDirections() {
        for (int n = 6; n < 25; n++) {
            for (int i = 5; i < n; i++) {
                int up = CinemaGrid.vertical(i, n, 5, false);
                assertEquals(i / 5 - 1, up / 5);
                assertEquals(i, CinemaGrid.vertical(up, n, 5, true));
            }
        }
        assertEquals(5, CinemaGrid.vertical(4, 6, 5, true));
        assertEquals(2, CinemaGrid.vertical(5, 6, 5, false));
    }
    @Test public void zoomLeavesAGap() {
        for (int w : new int[] {720, 1060, 1656, 3320}) {
            assertTrue(CinemaGrid.width(w, 5, 2f) * CinemaGrid.SCALE < w / 5f);
        }
    }
}
