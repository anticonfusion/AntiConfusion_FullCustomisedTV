package com.anticonfusion.cinemahome;

import java.nio.ByteBuffer;
import org.junit.Test;
import static org.junit.Assert.*;

public class HeicGridTest {
    private static HeicGrid.Plane plane(int stride, int step, int... values) {
        ByteBuffer buffer = ByteBuffer.allocate(values.length+1);
        buffer.put((byte)55);
        for (int value : values) buffer.put((byte)value);
        buffer.position(1);
        return new HeicGrid.Plane(buffer, stride, step);
    }

    private static final HeicGrid.Plane NEUTRAL = plane(2,1,128,128,128,128);

    private static void check(HeicGrid grid, int... expected) {
        assertEquals(expected.length, grid.pixels.length);
        for (int i=0; i<expected.length; i++)
            assertEquals(0xff000000 | (expected[i]*0x010101), grid.pixels[i]);
    }

    @Test public void croppedTilesRotateAroundTheWholeImage() {
        int[][] expected = {{1,2,3,4,5,6},{4,1,5,2,6,3},{6,5,4,3,2,1},{3,6,2,5,1,4}};
        for (int i=0; i<4; i++) {
            HeicGrid grid = new HeicGrid(3,2,2,2,2,1,i*90,352,true,false);
            grid.put(0,0,0,2,2,plane(3,1,1,2,0,4,5,0),NEUTRAL,NEUTRAL);
            grid.put(1,0,0,2,2,plane(3,1,3,99,0,6,99,0),NEUTRAL,NEUTRAL);
            assertEquals(i%2==0 ? 3:2,grid.width);
            assertEquals(i%2==0 ? 2:3,grid.height);
            check(grid, expected[i]);
        }
    }

    @Test public void sampleGridCrossesRowsAndColumnsWithoutGaps() {
        HeicGrid grid = new HeicGrid(5,5,2,2,3,3,0,3,true,true);
        for(int i=0;i<9;i++) grid.put(i,0,0,2,2,plane(2,1,i,99,99,99),NEUTRAL,NEUTRAL);
        check(grid,0,1,2,3,4,5,6,7,8);
    }

    @Test public void croppedInterleavedChromaAndLimitedRange() {
        HeicGrid grid = new HeicGrid(2,1,2,1,1,1,0,352,false,true);
        grid.put(0,2,0,2,1,plane(4,1,0,0,16,235),plane(4,2,20,90,128,99),plane(4,2,0,0,128,98));
        check(grid,0,255);
        grid = new HeicGrid(1,1,1,1,1,1,0,352,true,false);
        grid.put(0,0,0,1,1,plane(1,1,76),plane(1,1,85),plane(1,1,255));
        assertEquals(0xfffe0000,grid.pixels[0]);
    }

    @Test public void boundsOnOutputAndInvalidMetadata() {
        for (int limit : new int[]{352,1280,1920}) {
            HeicGrid grid = new HeicGrid(4032,3024,512,512,8,6,90,limit,true,false);
            assertEquals(48,grid.count);
            assertEquals(limit*3/4,grid.width);
            assertEquals(limit,grid.height);
        }
        assertThrows(IllegalArgumentException.class, ()->new HeicGrid(4032,3024,512,512,7,6,90,352,true,false));
        assertThrows(IllegalArgumentException.class, ()->new HeicGrid(9000,9000,1,1,9000,9000,0,352,true,false));
        assertThrows(IllegalArgumentException.class, ()->new HeicGrid(4,4,0,4,1,1,0,352,true,false));
    }
}
