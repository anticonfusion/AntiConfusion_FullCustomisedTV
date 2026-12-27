package com.anticonfusion.cinemahome;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class MovieTreeTest {
    private static MovieEntry video(String id) {
        return new MovieEntry(id,id.substring(id.lastIndexOf('/')+1),null,null,0);
    }

    @Test public void preservesEachFolderLevelAndOnlyItsDirectVideos() {
        MovieEntry top = video("usb/Movies/Top.mp4");
        MovieEntry mid = video("usb/Movies/Sci_Fi.2020/Film.mkv");
        MovieEntry deep = video("usb/Movies/Sci_Fi.2020/東京/Live/Show.MOV");
        MovieTree.Node root = MovieTree.build(Arrays.asList(deep,top,mid));
        assertEquals(3,root.count);
        assertEquals(Collections.singletonList(top),root.videos);
        assertEquals(1,root.children.size());
        MovieTree.Node sci = root.children.get(0);
        assertEquals("Sci_Fi.2020",sci.name);
        assertEquals(2,sci.count);
        assertEquals(Collections.singletonList(mid),sci.videos);
        MovieTree.Node tokyo = sci.children.get(0);
        assertEquals("東京",tokyo.name);
        assertTrue(tokyo.videos.isEmpty());
        assertEquals(Collections.singletonList(deep),tokyo.samples);
        MovieTree.Node live = tokyo.children.get(0);
        assertEquals("usb/Movies/Sci_Fi.2020/東京/Live",live.id);
        assertTrue(live.children.isEmpty());
        assertSame(deep,live.videos.get(0));
    }

    @Test public void separatesIdenticalFoldersOnDifferentDrives() {
        MovieEntry a = video("usb/Movies/Classic/Film.mkv");
        MovieEntry b = video("/storage/USB2/Movies/Classic/Film.mkv");
        MovieTree.Node root = MovieTree.build(Arrays.asList(a,b));
        assertEquals(2,root.children.size());
        assertEquals("/storage/USB2/Movies/Classic",root.children.get(0).id);
        assertSame(b,root.children.get(0).videos.get(0));
        assertEquals("usb/Movies/Classic",root.children.get(1).id);
        assertSame(a,root.children.get(1).videos.get(0));
    }

    @Test public void sortsByFilenameAndSharesCoversAcrossBranches() {
        MovieEntry a = video("usb/Movies/alpha/03 - apple.mkv");
        MovieEntry b = video("usb/Movies/alpha/02 - Blue.mp4");
        MovieEntry c = video("usb/Movies/alpha/01 - Zebra.mp4");
        MovieEntry d = video("usb/Movies/Beta/More/Day.mp4");
        MovieEntry e = video("usb/Movies/cat/Earth.mp4");
        MovieTree.Node root = MovieTree.build(Arrays.asList(e,d,c,b,a));
        assertEquals(5,root.count);
        assertEquals("alpha",root.children.get(0).name);
        assertEquals(Arrays.asList(c,b,a),root.children.get(0).videos);
        assertEquals(Arrays.asList(c,d,e),root.samples);
        assertEquals(Arrays.asList(c,b,a),MovieTree.build(Arrays.asList(c,b,a)).samples);
    }

    @Test public void rejectsInvalidEntriesBeforeCreatingAnyFolders() {
        MovieTree.Node root = MovieTree.build(Arrays.asList(
                video("usb/Memories/Movies/Clip.mp4"),video("usb/Movies/Other/Memories/Clip.mp4"),
                video("usb/Movies/Other/../Clip.mp4"),video("usb/Movies/Other/.Trash/Clip.mp4"),
                video("usb/Movies/$Recycle.Bin/Clip.mp4"),video("usb/Movies/Other/.hidden.mp4"),
                video("usb/Movies/Other/Poster.jpg"),video("usb/Movies/Other//Clip.mp4"),
                video("/storage//Movies/Clip.mp4"),video("/storage/vol/Sub/Movies/Clip.mp4"),
                video("usb/Movies Old/Clip.mp4"),video("Movies/Clip.mp4"),
                new MovieEntry("usb/Movies/Fake.mp4","Fake",null,null,0,MovieEntry.Kind.ALBUM)));
        assertEquals(0,root.count);
        assertTrue(root.children.isEmpty());
        assertTrue(root.videos.isEmpty());
        assertTrue(root.samples.isEmpty());
    }

    @Test public void mixedFolderRetainsSelectionAndKeepsItsOwnPlaylist() {
        MovieRoute route=new MovieRoute();
        MovieEntry loose=video("usb/Movies/A/loose.mp4");
        MovieEntry nested=video("usb/Movies/A/Nested/Movie.mkv");
        MovieEntry next=video("usb/Movies/A/Nested/Second.mp4");
        route.update(MovieTree.build(Arrays.asList(loose,nested,next)));
        assertTrue(route.choosing());
        route.open();
        assertFalse(route.iris());
        route.open();
        assertEquals(2,route.size());
        assertTrue(route.loose(0));
        route.open();
        assertEquals(Collections.singletonList(loose),route.playlist());
        route.back();
        route.selected=1;
        route.open();
        assertEquals(Arrays.asList(nested,next),route.playlist());
        route.remember(next.id);
        route.update(MovieTree.build(Arrays.asList(next,loose,nested)));
        assertEquals(next.id,route.last(""));
        route.back();
        assertEquals(1,route.selected);
        route.back();
        assertEquals(0,route.selected);
        route.back();
        assertTrue(route.choosing());
        assertTrue(route.playlist().isEmpty());
    }

    @Test public void mixedTilesDistinguishExtensionsAndSurviveRescans() {
        MovieEntry a=video("disk/Movies/Collection/A.mp4");
        MovieEntry b=video("disk/Movies/Collection/B.mkv");
        MovieEntry otherB=video("disk/Movies/Collection/B.mp4");
        MovieEntry child=video("disk/Movies/Collection/Sub/Movie.mp4");
        MovieRoute route=new MovieRoute();
        route.update(MovieTree.build(Arrays.asList(child,b,otherB)));
        route.open();
        assertFalse(route.labelFolders());
        route.open();
        assertTrue(route.labelFolders());
        assertEquals(3,route.size());
        assertTrue(route.loose(0));
        assertTrue(route.loose(1));
        assertFalse(route.loose(2));
        assertEquals("Sub",route.tile(2).name);
        route.selected=1;
        route.open();
        assertEquals(Arrays.asList(b,otherB),route.playlist());
        assertEquals(otherB.id,route.last(b.id));
        route.back();
        assertEquals(1,route.selected);
        route.update(MovieTree.build(Arrays.asList(a,child,b,otherB)));
        assertEquals(2,route.selected);
        route.selected=1;
        route.open();
        assertEquals(b.id,route.last(otherB.id));
        route.remember(a.id);
        route.back();
        assertEquals(0,route.selected);
        route.selected=3;
        route.update(MovieTree.build(Arrays.asList(child,otherB)));
        assertEquals(1,route.selected);
        route.open();
        assertEquals(Collections.singletonList(child),route.playlist());
    }

    @Test public void singleMovieDescendantsBecomeTheOriginalFilesAndKeepTheirFullPaths() {
        MovieEntry a=video("usb/Movies/Singles/A/Deep/Duplicate.mkv");
        MovieEntry b=video("usb/Movies/Singles/B/Duplicate.mkv");
        MovieEntry direct=video("usb/Movies/Singles/01 - Title.2020.1080p.mkv");
        MovieEntry grouped=video("usb/Movies/Singles/Pair/Part2.mkv");
        MovieEntry second=video("usb/Movies/Singles/Pair/Part1.mkv");
        MovieRoute route=new MovieRoute();
        route.update(MovieTree.build(Arrays.asList(b,direct,grouped,a,second)));
        route.open();
        assertEquals("Singles",route.tile(0).name);
        route.open();
        assertTrue(route.singles());
        List<MovieEntry> entries=route.playlist();
        assertEquals(4,entries.size());
        assertSame(direct,entries.get(0));
        assertSame(a,entries.get(1));
        assertSame(b,entries.get(2));
        assertEquals(MovieEntry.Kind.MOVIE_FOLDER,entries.get(3).kind);
        assertEquals("Pair",entries.get(3).title);
        assertEquals(5,route.folder().count);
        route.openIrisFolder(3);
        assertFalse(route.iris());
        assertEquals(2,route.size());
        route.back();
        assertEquals(entries.get(3).id,route.last(null));
    }

    @Test public void singlesRetainsFocusWhenASiblingIsAddedOrRemoved() {
        MovieRoute route=new MovieRoute();
        MovieEntry other=video("usb/Movies/Singles/First.mkv");
        MovieEntry a=video("usb/Movies/Singles/Series/A.mkv");
        MovieEntry b=video("usb/Movies/Singles/Series/Z.mkv");
        route.update(MovieTree.build(Arrays.asList(other,b)));
        route.open();
        route.open();
        assertSame(b,route.playlist().get(1));
        route.remember(b.id);
        route.update(MovieTree.build(Arrays.asList(a,b,other)));
        assertEquals(MovieEntry.Kind.MOVIE_FOLDER,route.playlist().get(1).kind);
        assertEquals(route.playlist().get(1).id,route.last(null));
        route.openIrisFolder(1);
        assertFalse(route.iris());
        route.update(MovieTree.build(Arrays.asList(b,other)));
        assertTrue(route.singles());
        assertEquals(b.id,route.last(null));
        assertSame(b,route.playlist().get(1));
        route.update(MovieTree.build(Arrays.asList(a,b,other)));
        route.update(MovieTree.build(Arrays.asList(b,other)));
        assertEquals(b.id,route.last(null));
    }

    @Test public void nestedCollectionsMixInlineTitlesAndRealGroupsAtEachLevel() {
        MovieEntry film=video("usb/Movies/Collections/Pack/One/Film.mp4");
        MovieEntry deep=video("usb/Movies/Collections/Pack/Two/Disc/Trailer.mp4");
        MovieEntry multi1=video("usb/Movies/Collections/Pack/Trilogy/Part1/A.mkv");
        MovieEntry multi2=video("usb/Movies/Collections/Pack/Trilogy/Part2/B.mkv");
        MovieEntry solo=video("usb/Movies/Collections/Extra/Only.avi");
        MovieRoute route=new MovieRoute();
        route.update(MovieTree.build(Arrays.asList(film,deep,multi1,multi2,solo)));
        route.open();
        assertEquals("Collections",route.tile(0).name);
        route.open();
        assertTrue(route.iris());
        assertSame(solo,route.playlist().get(0));
        assertEquals("Pack",route.playlist().get(1).title);
        route.openIrisFolder(1);
        assertSame(film,route.playlist().get(0));
        assertSame(deep,route.playlist().get(1));
        assertEquals("Trilogy",route.playlist().get(2).title);
        assertEquals(4,route.folder().count);
        route.openIrisFolder(2);
        assertEquals(Arrays.asList(multi1,multi2),route.playlist());
        route.back();
        assertEquals(2,MovieIndex.locate(route.playlist(),route.last(null)));
        route.back();
        assertEquals(1,MovieIndex.locate(route.playlist(),route.last(null)));
        route.back();
        assertFalse(route.iris());
        assertEquals("Collections",route.tile(route.selected).name);
    }

    @Test public void onlyTopLevelMovieCategoriesInlineFilmsAndKeepTheirOwnTile() {
        MovieEntry a=video("a/Movies/sINgLes/Private/A.mp4");
        MovieEntry b=video("b/Movies/COLLECTIONS/Single/Part/B.mkv");
        MovieEntry c=video("a/Movies/Other/Collections/Single/C.mp4");
        MovieTree.Node root=MovieTree.build(Arrays.asList(a,b,c));
        assertEquals(3,root.children.size());
        assertSame(b,root.children.get(0).videos.get(0));
        assertSame(c,root.children.get(1).children.get(0).children.get(0).videos.get(0));
        assertSame(a,root.children.get(2).videos.get(0));
    }

    @Test public void nestedFolderCalledSinglesUsesStandardNavigation() {
        MovieRoute route=new MovieRoute();
        route.update(MovieTree.build(Arrays.asList(video("usb/Movies/Other/Singles/A.mp4"),
                video("usb/Movies/Other/Singles/Sub/B.mp4"))));
        route.open();
        route.open();
        route.open();
        assertFalse(route.singles());
        assertFalse(route.iris());
        assertEquals(2,route.size());
    }

    @Test public void rootFilesAndFolderSelectionSurviveResorting() {
        MovieRoute route=new MovieRoute();
        MovieEntry a=video("a/Movies/Alpha/A.mp4"),b=video("a/Movies/Beta/B.mp4");
        MovieEntry film=video("a/Movies/Film.mp4");
        route.update(MovieTree.build(Arrays.asList(b,film)));
        route.open();
        route.selected=1;
        route.update(MovieTree.build(Arrays.asList(a,b,film)));
        assertEquals(2,route.selected);
        route.open();
        assertEquals(Collections.singletonList(b),route.playlist());
        route.update(MovieTree.build(Collections.singletonList(film)));
        assertEquals(Collections.singletonList(film),route.playlist());
        route.back();
        assertTrue(route.choosing());
        route.reset();
        assertEquals(0,route.folder().count);
    }
}
