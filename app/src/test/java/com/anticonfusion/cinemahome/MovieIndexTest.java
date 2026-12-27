package com.anticonfusion.cinemahome;

import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import static org.junit.Assert.*;

public class MovieIndexTest {
    @Test public void fullScreenFitsWithoutCropping() {
        assertArrayEquals(new int[]{1908,1080}, MovieIndex.fit(1920,1080,848,480));
        assertArrayEquals(new int[]{608,1080}, MovieIndex.fit(1920,1080,1080,1920));
        assertArrayEquals(new int[]{1920,800}, MovieIndex.fit(1920,1080,1920,800));
        assertArrayEquals(new int[]{1280,720}, MovieIndex.fit(1280,720,3840,2160));
        assertNull(MovieIndex.fit(0,720,848,480));
        assertNull(MovieIndex.fit(1920,1080,0,0));
    }

    @Test public void remoteSeekStaysInsideClip() {
        assertEquals(0, MovieIndex.seekTarget(587, -10000, 19389));
        assertEquals(10750, MovieIndex.seekTarget(750, 10000, 19389));
        assertEquals(19389, MovieIndex.seekTarget(18700, 10000, 19389));
        assertEquals(Integer.MAX_VALUE, MovieIndex.seekTarget(Integer.MAX_VALUE-5,10000,-1));
    }

    @Test public void irisOnlyForMountedExternalStorage() {
        assertFalse(MovieLibrary.attached(false,true,"mounted"));
        assertFalse(MovieLibrary.attached(true,true,"mounted"));
        assertFalse(MovieLibrary.attached(true,false,"ejecting"));
        assertFalse(MovieLibrary.attached(true,false,"unmounted"));
        assertFalse(MovieLibrary.attached(true,false,"removed"));
        assertFalse(MovieLibrary.attached(true,false,null));
        assertTrue(MovieLibrary.attached(true,false,"mounted"));
        assertTrue(MovieLibrary.attached(true,false,"mounted_ro"));
    }

    @Test public void clipsOnlyFromHddMovies() {
        assertTrue(MovieIndex.clipAllowed("/storage/ABCD-1234/Movies/Archive/Film.mkv"));
        assertFalse(MovieIndex.clipAllowed("/storage/ABCD-1234/Memories/Movies/Film.mp4"));
        assertFalse(MovieIndex.clipAllowed("/storage/ABCD-1234/Movies/../Memories/Film.mp4"));
        assertFalse(MovieIndex.clipAllowed("/storage/ABCD-1234/Movies/.Trash/Film.mp4"));
        assertFalse(MovieIndex.clipAllowed("/storage/ABCD-1234/Movies/Memories/Film.mp4"));
        assertFalse(MovieIndex.clipAllowed("/storage/emulated/0/Movies/Film.mp4"));
        assertFalse(MovieIndex.clipAllowed(null));
    }

    @Test public void memoriesPreviewOnlyAcceptsVideoInAnActualAlbum() {
        String hdd="/storage/ABCD-1234/";
        assertTrue(MovieIndex.memoryClipAllowed(hdd+"Memories/Year/Day/Clip.MOV"));
        assertTrue(MovieIndex.memoryClipAllowed(hdd+"Memories/one.mp4"));
        for (String path : new String[]{"Movies/Film.mp4","Memories/Trip/Pic.jpg","Memories",
                "MemoriesCopy/Clip.mp4","Memories/../Movies/Film.mp4","Memories/.Trash/Clip.mp4",
                "Memories/Album/$RECYCLE.BIN/Clip.mp4","Memories/Clip.mp4/subtitles.srt"})
            assertFalse(MovieIndex.memoryClipAllowed(hdd+path));
        assertFalse(MovieIndex.memoryClipAllowed(null));
        assertFalse(MovieIndex.memoryClipAllowed("/storage/emulated/0/Memories/Private.mp4"));
        assertFalse(MovieIndex.memoryClipAllowed("/storage/self/Memories/Private.mp4"));
    }

    @Test public void clipsSeekWithinRuntimeAndSkipUnseekableFiles() {
        assertEquals(2520000L, MovieIndex.clipStart(7200000));
        assertEquals(1000, MovieIndex.clipStart(7000));
        assertEquals(-1, MovieIndex.clipStart(6000));
        assertEquals(-1, MovieIndex.clipStart(-1));
        assertEquals(6000, MovieIndex.CLIP_MS);
    }

    @Test public void actualRuntimeInMinutes() {
        assertEquals(0,MovieIndex.minutes(-1));
        assertEquals(0,MovieIndex.minutes(0));
        assertEquals(1,MovieIndex.minutes(4000));
        assertEquals(124,MovieIndex.minutes(7439999));
    }

    @Test public void twoRowIrisPagesAlwaysIncludeSelection() {
        for (int size : new int[]{1,3,5,6,7,10,11,19,20,96,2000}) {
            for (int selected=0;selected<size;selected++) {
                int first=MovieIndex.firstThumbnail(selected);
                int end=Math.min(first+10,size);
                assertEquals(0,first%10);
                assertTrue(first>=0 && end<=size && selected>=first && selected<end);
                int col=selected%5;
                int next=MovieIndex.nextRow(selected,col,size,true);
                assertTrue(next>=selected && next<size);
                if (next!=selected) assertEquals(selected,MovieIndex.nextRow(next,col,size,false));
                assertEquals(selected<5?selected:selected-5,MovieIndex.nextRow(selected,col,size,false));
            }
        }
    }

    @Test public void filtersSidecarsAndMetadata() {
        assertTrue(MovieIndex.video("Arrival.MKV"));
        assertFalse(MovieIndex.video("Arrival.mp4.srt"));
        assertFalse(MovieIndex.video("._Arrival.mp4"));
        assertFalse(MovieIndex.video("mp4"));
    }

    @Test public void excludesDeletedFilesEvenWhenAndroidReportsVideoMime() {
        assertFalse(MovieIndex.visiblePath("$RECYCLE.BIN/user/$I1234.MOV"));
        assertFalse(MovieIndex.visiblePath("Archive/$Recycle.Bin/user/Star.mkv"));
        assertFalse(MovieIndex.visiblePath(".Trashes/501/Clip.mp4"));
        assertFalse(MovieIndex.visiblePath("Android/data/cache/video.mp4"));
        assertFalse(MovieIndex.visiblePath("Films/../secret.mp4"));
        assertTrue(MovieIndex.visiblePath("Films/Recycled Earth (2021)/Feature.mkv"));
    }

    @Test public void scopesMoviesToOneRoot() {
        assertTrue(MovieIndex.inMovies("Movies/HD/Film.MKV"));
        assertFalse(MovieIndex.inMovies("Memories/Film.mp4"));
        assertFalse(MovieIndex.inMovies("Movies old/Film.mp4"));
        assertFalse(MovieIndex.inMovies("Movies/../Memories/Clip.m4v"));
        assertFalse(MovieIndex.inMovies("Movies/foo.jpg"));
        assertFalse(MovieIndex.inMovies("Movies/.Trashes/secret.mp4"));
    }

    @Test public void allowsOnlyMemoriesAlbumsAndPhotos() {
        assertTrue(MovieIndex.inMemories("Memories"));
        assertTrue(MovieIndex.inMemories("Memories/Archive/2024"));
        assertFalse(MovieIndex.inMemories("MemoriesCopy"));
        assertFalse(MovieIndex.inMemories("Memories/../Movies"));
        assertTrue(MovieIndex.photo("Picture.HEIC"));
        assertTrue(MovieIndex.photo("Picture.JPEG"));
        assertFalse(MovieIndex.photo("Clip.mp4"));
        assertFalse(MovieIndex.photo("._Picture.jpg"));
    }

    @Test public void memoryLabelsStillUseFriendlyDates() {
        assertEquals("2019 02 05",MovieIndex.title("2019.02.05.JPG"));
    }

    @Test public void keepsYearAndUnicode() {
        assertEquals("東京 2022", MovieIndex.title("東京._2022.mkv"));
        assertEquals("___.mp4", MovieIndex.title("___.mp4"));
    }

    @Test public void resumeBoundaries() {
        assertEquals(0, MovieIndex.resume(3500, 600000));
        assertEquals(0, MovieIndex.resume(599000, 600000));
        assertEquals(0, MovieIndex.resume(800000, 600000));
        assertEquals(123456, MovieIndex.resume(123456, 600000));
    }

    @Test public void selectsByDriveAndPathEvenIfTitlesMatch() {
        MovieEntry a = new MovieEntry("a/foo.mp4","foo",null,null,0);
        MovieEntry b = new MovieEntry("b/foo.mp4","foo",null,null,0);
        assertEquals(1,MovieIndex.locate(Arrays.asList(a,b),b.id));
        assertEquals(0,MovieIndex.locate(Arrays.asList(b,a),b.id));
        assertEquals(0,MovieIndex.locate(Collections.emptyList(),b.id));
    }
}
