package com.anticonfusion.cinemahome;

import org.junit.Test;
import static org.junit.Assert.*;

public class PhotoTransformTest {
    @Test public void portraitLandscapeAndSquareFitAtEveryAngle() {
        for (int[] size : new int[][]{{1920,1080},{1080,1920},{1000,1000},{8000,800},{22,80}}) {
            PhotoTransform view = new PhotoTransform();
            for (int quarter=0; quarter<4; quarter++) {
                assertEquals(quarter*90,view.angle());
                view.fit(1920,1080,size[0],size[1]);
                float w = size[quarter%2]*view.scale, h = size[1-quarter%2]*view.scale;
                assertTrue(w<=1920.01f && h<=1080.01f);
                assertTrue(w>=1919.99f || h>=1079.99f);
                view.rotate();
            }
            assertEquals(0,view.angle());
        }
    }

    @Test public void boundedPanAndStepCycle() {
        PhotoTransform view = new PhotoTransform();
        for (int expected : new int[]{150,200,300,400,100}) {
            view.zoom(1);
            assertEquals(expected,view.percent());
        }
        view.zoom(1);
        view.fit(1920,1080,1920,1080);
        view.pan(4000,-4000);
        assertEquals(-480,view.x,.01f);
        assertEquals(270,view.y,.01f);
        view.pan(-4000,4000);
        assertEquals(480,view.x,.01f);
        assertEquals(-270,view.y,.01f);
        view.rotate();
        view.fit(1920,1080,1920,1080);
        view.pan(100,100);
        assertEquals(0,view.x,.01f);
        assertEquals(-100,view.y,.01f);
        assertFalse(view.canPan(1,0));
        assertFalse(view.canPan(-1,0));
        view.fitToScreen();
        assertEquals(90,view.angle());
        assertEquals(100,view.percent());
        assertEquals(0,view.y,.01f);
        view.reset();
        assertFalse(view.zoomed());
        assertEquals(0,view.angle());
        assertEquals(0,view.y,.01f);
    }

    @Test public void arrowLimitsAndZoomKeepTheChosenArea() {
        PhotoTransform view = new PhotoTransform();
        view.zoom(1);
        view.fit(1920,1080,1920,1080);
        view.pan(-192,108);
        view.zoom(1);
        view.fit(1920,1080,1920,1080);
        assertEquals(256,view.x,.01f);
        assertEquals(-144,view.y,.01f);
        for (int sign : new int[]{-1,1}) {
            view.pan(sign*5000,sign*5000);
            assertFalse(view.canPan(sign,0));
            assertFalse(view.canPan(0,sign));
            assertTrue(view.canPan(-sign,0));
            assertTrue(view.canPan(0,-sign));
        }
        view.fitToScreen();
        assertEquals(0,view.x,.01f);
        assertEquals(0,view.y,.01f);
    }
}
