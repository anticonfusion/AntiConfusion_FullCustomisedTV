package com.anticonfusion.cinemahome;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.net.Uri;
import android.os.CancellationSignal;
import android.os.Looper;
import android.os.storage.StorageManager;
import android.view.*;
import android.widget.FrameLayout;
import java.io.File;
import java.nio.file.Files;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.*;
import org.robolectric.util.ReflectionHelpers;
import static org.robolectric.Shadows.shadowOf;
import static org.junit.Assert.*;
import static android.view.KeyEvent.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=31)
public class MosaicTest {
    private Activity host;
    private MovieArtwork art;
    private MovieMosaic page;
    private File disk;
    private MovieDrawer drawer;
    private Dialog dialog;
    private ShadowStorageManager storage;

    @Before public void setup() throws Exception {
        host=Robolectric.buildActivity(Activity.class).setup().get();
        art=new MovieArtwork(host);
        page=new MovieMosaic(host,art,()->{},()->{},n->{});
        disk=Files.createTempDirectory(host.getFilesDir().toPath(),"test-usb").toFile();
        storage=shadowOf(host.getSystemService(StorageManager.class));
        storage.resetStorageVolumeList();
    }
    @After public void after() {
        if (drawer!=null) drawer.destroy();
        storage.resetStorageVolumeList();
        page.release();
        art.destroy();
    }

    private MovieEntry entry(String name,MovieEntry.Kind kind) {
        Uri file=Uri.fromFile(new File("/storage/FAKE-USB/Memories/"+name));
        return new MovieEntry(name,name,file,file,0,kind);
    }
    private List<MovieEntry> cells(int count,MovieEntry.Kind kind) {
        List<MovieEntry> result=new ArrayList<>();
        for(int i=0;i<count;i++) result.add(entry("Tile "+i,kind));
        return result;
    }
    private static void lay(View v,int w,int h) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
        v.layout(0,0,w,h);
    }
    private File write(String path) throws Exception {
        File file=new File(disk,path);
        file.getParentFile().mkdirs();
        Files.write(file.toPath(),new byte[]{1,2,3});
        return file;
    }

    @Test public void nestedFoldersAndMixedAlbumsHaveFourPhysicalPixelGaps() {
        List<MovieEntry> albums=cells(12,MovieEntry.Kind.ALBUM);
        page.show(albums,6,null,false);
        lay(page,1920,1080);
        assertEquals(3,page.columns());
        MosaicTile[] tiles=ReflectionHelpers.getField(page,"cells");
        FrameLayout viewer=ReflectionHelpers.getField(page,"viewer");
        assertEquals(View.GONE,viewer.getVisibility());
        assertTrue(tiles[0].isSelected());
        assertEquals(tiles[0].getTop(),tiles[2].getTop());
        page.show(albums,1,albums.get(0),false);
        assertEquals(3,page.columns());
        List<MovieEntry> mixed=cells(7,MovieEntry.Kind.PHOTO);
        mixed.set(0,albums.get(1));
        mixed.set(1,entry("clip.MOV",MovieEntry.Kind.VIDEO));
        page.show(mixed,1,albums.get(0),false);
        assertEquals(2,page.columns());
        assertEquals(View.VISIBLE,viewer.getVisibility());
        for(int w:new int[]{1280,1920,3840}) {
            lay(page,w,w*9/16);
            for(int i=0;i<6;i++) {
                if(i%2==0) assertEquals(4,tiles[i+1].getLeft()-tiles[i].getRight());
                if(i<4) assertEquals(4,tiles[i+2].getTop()-tiles[i].getBottom());
            }
            assertTrue(viewer.getLeft()>tiles[1].getRight());
            assertEquals(tiles[0].getTop(),viewer.getTop());
            assertEquals(tiles[5].getBottom(),viewer.getBottom());
            assertTrue(viewer.getWidth()>w/2);
        }
        page.show(mixed,6,albums.get(0),false);
        assertTrue(tiles[0].isSelected());
        for(int i=1;i<6;i++) {
            assertEquals(View.GONE,tiles[i].getVisibility());
            assertNull(tiles[i].getContentDescription());
        }
    }

    @Test public void previewStopsOnFocusLossOrMovingToAnotherTile() {
        List<MovieEntry> mixed=cells(3,MovieEntry.Kind.PHOTO);
        MovieEntry video=entry("A/B/clip.mp4",MovieEntry.Kind.VIDEO);
        mixed.set(1,video);
        MovieClip clip=ReflectionHelpers.getField(page,"clip");
        page.show(mixed,1,null,false);
        assertNull(ReflectionHelpers.getField(clip,"current"));
        page.setActive(true);
        assertNotNull(ReflectionHelpers.getField(clip,"current"));
        page.onFirstFrame(video);
        MosaicTile still=ReflectionHelpers.getField(page,"still");
        assertTrue((Boolean)ReflectionHelpers.getField(still,"playing"));
        page.setActive(false);
        assertFalse((Boolean)ReflectionHelpers.getField(still,"playing"));
        assertNull(ReflectionHelpers.getField(clip,"current"));
        page.setActive(true);
        page.show(mixed,2,null,false);
        page.onFirstFrame(video);
        assertFalse((Boolean)ReflectionHelpers.getField(still,"playing"));
        assertNull(ReflectionHelpers.getField(clip,"current"));
        page.show(mixed,1,null,false);
        page.clear();
        assertNull(ReflectionHelpers.getField(clip,"current"));
        assertNull(still.getContentDescription());
    }

    @Test public void coverOnlySamplesThreeInsideTheFolderAndNeverFollowsLinks() throws Exception {
        File album=new File(disk,"Memories/Album");
        File other=write("Movies/outside.mp4");
        write("Memories/Album/.Trash/hidden.jpg");
        write("Memories/Album/Ignore.txt");
        write("Memories/Album/._Thumbnail.jpg");
        Files.createSymbolicLink(new File(album,"symlink.mp4").toPath(),other.toPath());
        Files.createSymbolicLink(new File(album,"Movies").toPath(),other.getParentFile().toPath());
        for(int i=0;i<5;i++)write("Memories/Album/Year/Day/"+i+(i%2==0?".jpg":".mov"));
        List<File> picks=MovieLibrary.coverFiles(album,new CancellationSignal());
        assertEquals(3,new HashSet<>(picks).size());
        for(File pick:picks) assertEquals("Day",pick.getParentFile().getName());
        CancellationSignal cancel=new CancellationSignal();
        cancel.cancel();
        assertThrows(android.os.OperationCanceledException.class,()->MovieLibrary.coverFiles(album,cancel));
    }

    @Test public void unindexedDvdAlbumUsesOriginalReadOnlyFileUris() throws Exception {
        storage.addStorageVolume(new StorageVolumeBuilder("disk",disk,"USB",android.os.Process.myUserHandle(),"mounted")
                .setIsRemovable(true).setIsEmulated(false).setFsUuid("FAKE-USB").build());
        String album="Memories/Family's DVD/";
        write(album+"VIDEO_TS.IFO");
        write(album+"VTS_01_1.VOB");
        write(album+"VTS_01_2.vob");
        write(album+"VTS_01_3.VoB");
        write(album+"._VTS_01_4.VOB");
        Files.createSymbolicLink(new File(disk,album+"link.VOB").toPath(),write("elsewhere.VOB").toPath());
        List<MovieEntry> albums=MovieLibrary.scan(host,new CancellationSignal(),null,true,x->{});
        assertEquals(1,albums.size());
        List<MovieEntry> clips=MovieLibrary.scan(host,new CancellationSignal(),albums.get(0),true,x->{});
        assertEquals(3,clips.size());
        for (MovieEntry clip : clips) {
            assertEquals(MovieEntry.Kind.VIDEO,clip.kind);
            assertEquals("file",clip.sourceFile.getScheme());
            assertTrue(clip.sourceFile.getPath().contains(album));
            assertTrue(MovieIndex.memoryClipAllowed("/storage/FAKE-USB/"+album+new File(clip.sourceFile.getPath()).getName()));
        }
        assertEquals(6,new File(disk,album).list().length);
    }

    private void chooser() throws Exception {
        FrameLayout root=new FrameLayout(host);
        host.setContentView(root);
        shadowOf(host.getApplication()).grantPermissions(android.Manifest.permission.READ_EXTERNAL_STORAGE);
        storage.addStorageVolume(new StorageVolumeBuilder("disk",disk,"USB",android.os.Process.myUserHandle(),"mounted")
                .setIsRemovable(true).setIsEmulated(false).setFsUuid("FAKE-USB").build());
        drawer=new MovieDrawer(host,false);
        drawer.start(); drawer.resume();
        assertTrue(drawer.open());
        dialog=ShadowDialog.getLatestDialog();
        waitForScan();
        assertEquals(0,root.getChildCount());
    }
    private void startDrawer() throws Exception {
        chooser();
        key(KEYCODE_DPAD_RIGHT);
        key(KEYCODE_DPAD_CENTER);
        assertTrue((dialog.getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_SECURE)!=0);
        page.release();
        page=ReflectionHelpers.getField(drawer,"mosaic");
    }
    private void waitForScan() throws Exception {
        for (int i=0;i<100;i++) {
            shadowOf(Looper.getMainLooper()).idle();
            if (!(Boolean)ReflectionHelpers.getField(drawer,"loading")) return;
            Thread.sleep(10);
        }
        fail("Directory scan did not complete");
    }
    private void key(int code) throws Exception {
        dialog.dispatchKeyEvent(new KeyEvent(ACTION_DOWN,code));
        dialog.dispatchKeyEvent(new KeyEvent(ACTION_UP,code));
        waitForScan();
    }
    private int at() { return ReflectionHelpers.getField(drawer,"index"); }

    @Test public void noPrivateArtOnChooserAndBackRetainsLibrarySelection() throws Exception {
        write("Movies/A/Film.mp4");
        write("Memories/Private/Photo.jpg");
        chooser();
        MovieRoute route=ReflectionHelpers.getField(drawer,"route");
        MovieArtwork art=ReflectionHelpers.getField(drawer,"artwork");
        MovieFolders folders=ReflectionHelpers.getField(drawer,"folders");
        MovieIris iris=ReflectionHelpers.getField(drawer,"iris");
        assertTrue(route.choosing());
        assertNull(art.memories.listing(null));
        assertEquals(View.GONE,iris.getVisibility());
        assertEquals(View.VISIBLE,folders.getVisibility());
        lay(folders,1920,1080);
        View[] cards=ReflectionHelpers.getField(folders,"cards");
        assertTrue(cards[0].isSelected());
        assertTrue(cards[0].getWidth()>700);
        assertTrue(cards[0].getRight()<cards[1].getLeft());
        assertEquals("Memories",cards[1].getContentDescription());
        assertEquals(View.GONE,cards[2].getVisibility());
        key(KEYCODE_DPAD_RIGHT);
        assertNull(art.memories.listing(null));
        key(KEYCODE_DPAD_CENTER);
        assertNotNull(art.memories.listing(null));
        assertTrue((dialog.getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_SECURE)!=0);
        key(KEYCODE_BACK);
        assertEquals(View.VISIBLE,folders.getVisibility());
        assertTrue(cards[1].isSelected());
        assertEquals("Memories",cards[1].getContentDescription());
        assertEquals(0,dialog.getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_SECURE);
        key(KEYCODE_DPAD_UP);
        assertFalse(dialog.isShowing());
    }

    @Test public void upOnMoviesTileReturnsHome() throws Exception {
        chooser();
        key(KEYCODE_DPAD_UP);
        assertFalse(dialog.isShowing());
    }

    @Test public void bothLibraryTilesUseBundledIllustrationsAndNoMediaFrames() throws Exception {
        write("Movies/A/Some.mp4");
        write("Memories/Hidden/Private.jpg");
        chooser();
        MovieFolders grid=ReflectionHelpers.getField(drawer,"folders");
        View[] cards=ReflectionHelpers.getField(grid,"cards");
        int[][] artIds={{R.drawable.library_clapper,R.drawable.library_popcorn,R.drawable.library_film},
                {R.drawable.library_valley,R.drawable.library_sea,R.drawable.library_night}};
        for (int n=0;n<2;n++) {
            MovieFolders.Panel panel=ReflectionHelpers.getField(cards[n],"panel");
            assertEquals(3,(int)ReflectionHelpers.getField(panel,"count"));
            for (int i=0;i<3;i++) {
                android.widget.ImageView picture=(android.widget.ImageView)panel.getChildAt(i);
                assertEquals(View.VISIBLE,picture.getVisibility());
                assertEquals(artIds[n][i],shadowOf(picture.getDrawable()).getCreatedFromResId());
            }
        }
        MovieArtwork art=ReflectionHelpers.getField(drawer,"artwork");
        assertNull(art.memories.listing(null));
        assertEquals(0,((android.util.LruCache<?,?>)ReflectionHelpers.getField(art,"folderFrames")).size());
        key(KEYCODE_DPAD_CENTER);
        key(KEYCODE_BACK);
        MovieFolders.Panel cover=ReflectionHelpers.getField(cards[0],"panel");
        android.widget.ImageView first=(android.widget.ImageView)cover.getChildAt(0);
        assertEquals(R.drawable.library_clapper,shadowOf(first.getDrawable()).getCreatedFromResId());
    }

    @Test public void heldUpNeverLeavesLibraryGridIrisOrAnExpandedTitle() throws Exception {
        write("Movies/Singles/Only.mp4");
        chooser();
        MovieRoute route=ReflectionHelpers.getField(drawer,"route");
        MovieIris iris=ReflectionHelpers.getField(drawer,"iris");
        dialog.dispatchKeyEvent(new KeyEvent(0,100,ACTION_DOWN,KEYCODE_DPAD_UP,4));
        assertTrue(dialog.isShowing());
        assertTrue(route.choosing());
        key(KEYCODE_DPAD_CENTER);
        key(KEYCODE_DPAD_UP);
        assertFalse(route.choosing());
        assertEquals("Movies",route.folder().name);
        key(KEYCODE_DPAD_CENTER);
        key(KEYCODE_DPAD_UP);
        dialog.dispatchKeyEvent(new KeyEvent(0,100,ACTION_DOWN,KEYCODE_DPAD_UP,4));
        dialog.dispatchKeyEvent(new KeyEvent(ACTION_UP,KEYCODE_DPAD_UP));
        assertTrue(route.iris());
        assertEquals(0,at());
        for (int i=0;i<iris.getChildCount();i++) {
            View v=iris.getChildAt(i);
            assertFalse(v instanceof android.widget.ImageView);
            assertFalse("Show clip full screen".contentEquals(v.getContentDescription()==null?"":v.getContentDescription()));
        }
        key(KEYCODE_INFO);
        key(KEYCODE_DPAD_UP);
        assertTrue(iris.overlayOpen());
        key(KEYCODE_BACK);
        assertFalse(iris.overlayOpen());
        assertTrue(route.iris());
        key(KEYCODE_BACK);
        assertEquals("Movies",route.folder().name);
        key(KEYCODE_BACK);
        assertTrue(route.choosing());
        key(KEYCODE_BACK);
        assertFalse(dialog.isShowing());
    }

    @Test public void fileCaptionBelongsOnlyToSelectedPhoto() {
        Uri file=Uri.fromFile(new File("/storage/FAKE-USB/Memories/Family/Trip 07.HEIC"));
        MovieEntry photo=new MovieEntry("img","Trip 07",file,file,0,MovieEntry.Kind.PHOTO);
        List<MovieEntry> entries=Arrays.asList(photo,entry("clip.mp4",MovieEntry.Kind.VIDEO),entry("sub",MovieEntry.Kind.ALBUM));
        page.show(entries,0,null,false);
        lay(page,1920,1080);
        android.widget.TextView name=ReflectionHelpers.getField(page,"photoName");
        FrameLayout viewer=ReflectionHelpers.getField(page,"viewer");
        assertEquals("Trip 07.HEIC",name.getText().toString());
        assertEquals(View.VISIBLE,name.getVisibility());
        assertEquals(viewer.getWidth(),name.getLeft()+name.getRight(),1);
        assertTrue(name.getTop()>viewer.getHeight()*.75f);
        page.show(entries,1,null,false);
        assertEquals(View.GONE,name.getVisibility());
        page.show(entries,2,null,false);
        assertEquals(View.GONE,name.getVisibility());
        page.clear();
        assertEquals(0,name.length());
    }

    @Test public void photoControlsDoNotTransformTheNameOrChangeTheFile() throws Exception {
        PhotoViewer full=new PhotoViewer(host);
        MovieEntry entry=entry("My family, December 2026 trip, photos from the beautiful beach at sunset - 001234567890.jpg",MovieEntry.Kind.PHOTO);
        full.open(entry);
        Bitmap image=Bitmap.createBitmap(640,360,Bitmap.Config.ARGB_8888);
        full.display(image);
        lay(full,1920,1080);
        android.widget.TextView name=ReflectionHelpers.getField(full,"caption");
        android.widget.ImageView picture=ReflectionHelpers.getField(full,"image");
        PhotoTransform state=ReflectionHelpers.getField(full,"view");
        assertEquals(entry.title,name.getText().toString());
        assertEquals(1920,name.getLeft()+name.getRight(),1);
        assertTrue(name.getBottom()<1080 && name.getBottom()>940);
        assertTrue(name.getLeft()>0);
        assertFalse(full.key(KEYCODE_DPAD_CENTER,new KeyEvent(ACTION_DOWN,KEYCODE_DPAD_CENTER)));
        assertTrue(full.key(KEYCODE_DPAD_UP,new KeyEvent(ACTION_DOWN,KEYCODE_DPAD_UP)));
        assertEquals(150,state.percent());
        full.key(KEYCODE_DPAD_UP,new KeyEvent(0,100,ACTION_DOWN,KEYCODE_DPAD_UP,2));
        assertEquals(150,state.percent());
        assertTrue(full.key(KEYCODE_DPAD_RIGHT,new KeyEvent(ACTION_DOWN,KEYCODE_DPAD_RIGHT)));
        assertEquals(-192f,state.x,.01f);
        full.key(KEYCODE_BACK,new KeyEvent(ACTION_DOWN,KEYCODE_BACK));
        assertFalse(state.zoomed());
        assertFalse(full.key(KEYCODE_DPAD_RIGHT,new KeyEvent(ACTION_DOWN,KEYCODE_DPAD_RIGHT)));
        full.key(KEYCODE_DPAD_DOWN,new KeyEvent(ACTION_DOWN,KEYCODE_DPAD_DOWN));
        assertEquals(90,state.angle());
        assertEquals(0f,name.getRotation(),0f);
        assertEquals(0f,name.getTranslationX(),0f);
        assertEquals(640,image.getWidth());
        assertEquals(360,image.getHeight());
        assertNotNull(picture.getDrawable());
        full.open(entry("Next.jpg",MovieEntry.Kind.PHOTO));
        assertEquals(100,state.percent());
        assertEquals(0,state.angle());
        assertEquals("Next.jpg",name.getText().toString());
        full.clear();
        assertEquals(View.GONE,full.getVisibility());
        assertNull(picture.getDrawable());
        assertEquals(0,name.length());
    }

    @Test public void panArrowsAndRemoteUseTheSameStepsAndBackRestoresBrowsing() throws Exception {
        PhotoViewer full=new PhotoViewer(host);
        host.setContentView(full);
        full.open(entry("Pan.jpg",MovieEntry.Kind.PHOTO));
        assertTrue(full.isFocusableInTouchMode());
        assertTrue(full.hasFocus());
        full.display(Bitmap.createBitmap(640,360,Bitmap.Config.ARGB_8888));
        lay(full,1920,1080);
        PhotoTransform state=ReflectionHelpers.getField(full,"view");
        android.widget.LinearLayout bar=ReflectionHelpers.getField(full,"panBar");
        assertEquals(View.GONE,bar.getVisibility());
        full.key(KEYCODE_DPAD_UP,new KeyEvent(ACTION_DOWN,KEYCODE_DPAD_UP));
        lay(full,1920,1080);
        assertEquals(View.VISIBLE,bar.getVisibility());
        assertEquals(1920,bar.getLeft()+bar.getRight(),1);
        assertEquals(bar.getWidth(),bar.getChildAt(1).getLeft()+bar.getChildAt(4).getRight(),1);
        int[] keys={KEYCODE_DPAD_LEFT,KEYCODE_DPAD_UP,KEYCODE_DPAD_DOWN,KEYCODE_DPAD_RIGHT};
        int[] x={192,192,192,0}, y={0,108,0,0};
        for(int pass=0;pass<2;pass++) for(int i=0;i<4;i++) {
            if (pass==0) {
                assertTrue(full.key(keys[i],new KeyEvent(ACTION_DOWN,keys[i])));
                assertTrue(full.key(keys[i],new KeyEvent(ACTION_UP,keys[i])));
            } else assertTrue(bar.getChildAt(i+1).performClick());
            assertEquals(x[i],state.x,.01f);
            assertEquals(y[i],state.y,.01f);
            assertEquals(150,state.percent());
            assertEquals(0,state.angle());
        }
        for(int i=0;i<5;i++) assertTrue(full.key(KEYCODE_DPAD_LEFT,new KeyEvent(ACTION_DOWN,KEYCODE_DPAD_LEFT)));
        assertTrue(full.isFocused());
        assertFalse(bar.getChildAt(1).isEnabled());
        assertEquals(480,state.x,.01f);
        assertTrue(full.key(KEYCODE_DPAD_CENTER,new KeyEvent(ACTION_DOWN,KEYCODE_DPAD_CENTER)));
        assertEquals(200,state.percent());
        assertTrue(bar.getChildAt(1).isEnabled());
        assertTrue(full.key(KEYCODE_BACK,new KeyEvent(ACTION_DOWN,KEYCODE_BACK)));
        assertEquals(View.GONE,bar.getVisibility());
        assertEquals(100,state.percent());
        assertEquals(0,state.x,.01f);
        assertFalse(full.key(KEYCODE_DPAD_LEFT,new KeyEvent(ACTION_DOWN,KEYCODE_DPAD_LEFT)));
        assertFalse(full.key(KEYCODE_BACK,new KeyEvent(ACTION_DOWN,KEYCODE_BACK)));
    }

    @Test public void upStaysInsideMemoriesFoldersAndThePhotoViewer() throws Exception {
        write("Memories/Album/Photo.jpg");
        startDrawer();
        key(KEYCODE_DPAD_UP);
        assertEquals(View.VISIBLE,page.getVisibility());
        key(KEYCODE_DPAD_CENTER);
        key(KEYCODE_DPAD_UP);
        assertEquals(2,page.columns());
        View photo=ReflectionHelpers.getField(drawer,"fullPhoto");
        photo.setVisibility(View.VISIBLE);
        key(KEYCODE_DPAD_UP);
        assertEquals(View.VISIBLE,photo.getVisibility());
        key(KEYCODE_BACK);
        assertEquals(View.VISIBLE,photo.getVisibility());
        key(KEYCODE_BACK);
        assertEquals(View.GONE,photo.getVisibility());
        assertEquals(2,page.columns());
        key(KEYCODE_BACK);
        assertEquals(3,page.columns());
    }

    @Test public void movieGridScopesIrisToRealFoldersAndBackRestoresEachLevel() throws Exception {
        write("Movies/A/One.mp4");
        write("Movies/A/Sub/Two.mkv");
        write("Movies/A/Sub/Three.mp4");
        write("Movies/B/Four.mp4");
        write("Movies/A/cover.jpg");
        write("Memories/Private/Movie.mp4");
        chooser();
        MovieRoute route=ReflectionHelpers.getField(drawer,"route");
        MovieIris iris=ReflectionHelpers.getField(drawer,"iris");
        MovieFolders grid=ReflectionHelpers.getField(drawer,"folders");
        assertEquals(4,route.folder().count);
        key(KEYCODE_DPAD_CENTER);
        assertEquals(2,route.size());
        assertEquals("A",route.tile(0).name);
        key(KEYCODE_DPAD_CENTER);
        assertTrue(route.loose(0));
        key(KEYCODE_DPAD_CENTER);
        assertEquals(1,route.playlist().size());
        assertEquals("One.mp4",route.playlist().get(0).title);
        key(KEYCODE_BACK);
        key(KEYCODE_DPAD_RIGHT);
        key(KEYCODE_DPAD_CENTER);
        assertEquals(2,route.playlist().size());
        assertEquals("Sub",route.folder().name);
        assertEquals(View.VISIBLE,iris.getVisibility());
        assertEquals(View.GONE,grid.getVisibility());
        key(KEYCODE_DPAD_RIGHT);
        assertEquals(1,at());
        key(KEYCODE_DPAD_RIGHT);
        assertEquals(0,at());
        key(KEYCODE_DPAD_LEFT);
        assertEquals(1,at());
        key(KEYCODE_BACK);
        assertEquals(1,route.selected);
        assertEquals(View.GONE,iris.getVisibility());
        assertNull(ReflectionHelpers.getField(iris,"current"));
        key(KEYCODE_DPAD_CENTER);
        assertEquals(1,at());
        key(KEYCODE_BACK);
        key(KEYCODE_BACK);
        assertEquals(0,route.selected);
        key(KEYCODE_BACK);
        assertTrue(route.choosing());
        key(KEYCODE_BACK);
        assertFalse(dialog.isShowing());
    }

    @Test public void mixedGridShowsOnlyTitlesAndFolderLabelsAndStartsIrisAtSelection() throws Exception {
        write("Movies/Series/A.mp4");
        write("Movies/Series/B.2024.1080p.mkv");
        write("Movies/Series/Bonus/Further/Extra.mp4");
        write("Movies/Series/Other/Feature.mp4");
        chooser();
        MovieFolders grid=ReflectionHelpers.getField(drawer,"folders");
        View[] cards=ReflectionHelpers.getField(grid,"cards");
        View counter=ReflectionHelpers.getField(grid,"counter");
        MovieIris iris=ReflectionHelpers.getField(drawer,"iris");
        key(KEYCODE_DPAD_CENTER);
        assertEquals("Series",cards[0].getContentDescription());
        assertEquals(View.GONE,counter.getVisibility());
        key(KEYCODE_DPAD_CENTER);
        lay(grid,1920,1080);
        assertEquals("A.mp4",cards[0].getContentDescription());
        assertEquals("B.2024.1080p.mkv",cards[1].getContentDescription());
        assertEquals("Bonus, Folder",cards[2].getContentDescription());
        assertEquals("Other, Folder",cards[3].getContentDescription());
        assertEquals(View.GONE,cards[4].getVisibility());
        assertEquals(View.GONE,counter.getVisibility());
        key(KEYCODE_DPAD_RIGHT);
        key(KEYCODE_DPAD_CENTER);
        assertEquals(1,at());
        assertEquals("B.2024.1080p.mkv",((MovieEntry)ReflectionHelpers.getField(iris,"current")).title);
        key(KEYCODE_BACK);
        assertTrue(cards[1].isSelected());
        key(KEYCODE_DPAD_LEFT);
        key(KEYCODE_DPAD_CENTER);
        assertEquals(0,at());
        key(KEYCODE_DPAD_RIGHT);
        key(KEYCODE_BACK);
        assertTrue(cards[1].isSelected());
        key(KEYCODE_DPAD_RIGHT);
        key(KEYCODE_DPAD_CENTER);
        assertEquals("Further, Folder",cards[0].getContentDescription());
        key(KEYCODE_DPAD_CENTER);
        assertEquals("Extra.mp4",((MovieEntry)ReflectionHelpers.getField(iris,"current")).title);
        key(KEYCODE_BACK);
        key(KEYCODE_BACK);
        assertTrue(cards[2].isSelected());
    }

    @Test public void secondMixedPageRetainsTheExactMovieAndFolder() throws Exception {
        for(int i=0;i<8;i++) write("Movies/Series/Film"+i+".mp4");
        write("Movies/Series/Sub/Other.mp4");
        chooser();
        MovieFolders grid=ReflectionHelpers.getField(drawer,"folders");
        View[] cards=ReflectionHelpers.getField(grid,"cards");
        key(KEYCODE_DPAD_CENTER);
        key(KEYCODE_DPAD_CENTER);
        key(KEYCODE_PAGE_DOWN);
        key(KEYCODE_DPAD_RIGHT);
        assertEquals("Film7.mp4",cards[1].getContentDescription());
        assertEquals("Sub, Folder",cards[2].getContentDescription());
        key(KEYCODE_DPAD_CENTER);
        assertEquals(7,at());
        key(KEYCODE_BACK);
        assertTrue(cards[1].isSelected());
        key(KEYCODE_DPAD_RIGHT);
        key(KEYCODE_DPAD_CENTER);
        assertEquals(0,at());
        key(KEYCODE_BACK);
        assertTrue(cards[2].isSelected());
    }

    private void assertPlaysOriginalFile(File expected,MovieEntry entry) throws Exception {
        assertEquals(MovieEntry.Kind.VIDEO,entry.kind);
        assertEquals(expected.getName(),entry.title);
        assertNull(shadowOf(host).getNextStartedActivity());
        key(KEYCODE_DPAD_CENTER);
        Intent intent=shadowOf(host).getNextStartedActivity();
        assertNotNull(intent);
        assertEquals(MoviePlayerActivity.class.getName(),intent.getComponent().getClassName());
        assertEquals(expected.getAbsolutePath(),intent.getStringExtra("source"));
        assertEquals(entry.uri.toString(),intent.getStringExtra("uri"));
        assertEquals(entry.id,intent.getStringExtra("id"));
        assertFalse(intent.getBooleanExtra("private",true));
        assertNull(shadowOf(host).getNextStartedActivity());
    }

    @Test public void sixCirclesInSinglesAndOnePressPlaysTheNestedFile() throws Exception {
        for (int i=0;i<4;i++) write("Movies/Singles/Film"+i+".mp4");
        File wanted=write("Movies/Singles/Odyssey/Odyssey.2026.[1080p].mkv");
        write("Movies/Singles/Odyssey/poster.jpg");
        write("Movies/Singles/Odyssey/notes.srt");
        write("Movies/Singles/Other/Disc/Trailer.mp4");
        chooser();
        key(KEYCODE_DPAD_CENTER);
        key(KEYCODE_DPAD_CENTER);
        MovieIris iris=ReflectionHelpers.getField(drawer,"iris");
        View[] dots=ReflectionHelpers.getField(iris,"dots");
        for (int i=0;i<6;i++) {
            assertEquals(View.VISIBLE,dots[i].getVisibility());
            assertFalse(dots[i].getContentDescription().toString().endsWith(", Folder"));
        }
        for (int i=0;i<4;i++) key(KEYCODE_DPAD_RIGHT);
        assertTrue(dots[4].isSelected());
        assertEquals(wanted.getName(),dots[4].getContentDescription());
        assertEquals(View.GONE,((View)ReflectionHelpers.getField(iris,"mosaic")).getVisibility());
        assertFalse(iris.overlayOpen());
        assertPlaysOriginalFile(wanted,ReflectionHelpers.getField(iris,"current"));
    }

    @Test public void matchingMovieNamesStillPlayFromTheSelectedPath() throws Exception {
        write("Movies/Singles/Cut A/Feature.mkv");
        File wanted=write("Movies/Singles/Cut B/Feature.mkv");
        chooser();
        key(KEYCODE_DPAD_CENTER);
        key(KEYCODE_DPAD_CENTER);
        key(KEYCODE_DPAD_RIGHT);
        MovieIris iris=ReflectionHelpers.getField(drawer,"iris");
        assertPlaysOriginalFile(wanted,ReflectionHelpers.getField(iris,"current"));
    }

    @Test public void collectionsOpensWithOneMovieAndNineFolderIcons() throws Exception {
        File solo=write("Movies/Collections/Solo/Movie.2024.mkv");
        for (int i=0;i<9;i++) {
            write("Movies/Collections/Set"+i+"/A.mp4");
            write("Movies/Collections/Set"+i+"/Disc/B.mp4");
        }
        chooser();
        key(KEYCODE_DPAD_CENTER);
        key(KEYCODE_DPAD_CENTER);
        MovieIris iris=ReflectionHelpers.getField(drawer,"iris");
        View[] dots=ReflectionHelpers.getField(iris,"dots");
        assertEquals(solo.getName(),dots[0].getContentDescription());
        for (int i=1;i<10;i++) assertEquals("Set"+(i-1)+", Folder",dots[i].getContentDescription());
        key(KEYCODE_DPAD_DOWN);
        assertEquals(View.VISIBLE,((View)ReflectionHelpers.getField(iris,"mosaic")).getVisibility());
        key(KEYCODE_DPAD_CENTER);
        assertEquals("A.mp4",dots[0].getContentDescription());
        assertEquals("B.mp4",dots[1].getContentDescription());
        key(KEYCODE_BACK);
        assertTrue(dots[5].isSelected());
        key(KEYCODE_DPAD_UP);
        assertPlaysOriginalFile(solo,ReflectionHelpers.getField(iris,"current"));
    }

    @Test public void nestedCollectionMoviePlaysWithoutAnExtraScreen() throws Exception {
        write("Movies/Collections/Set/A.mp4");
        File wanted=write("Movies/Collections/Set/Bonus/Extras/Version_2.MKV");
        chooser();
        key(KEYCODE_DPAD_CENTER);
        key(KEYCODE_DPAD_CENTER);
        key(KEYCODE_DPAD_CENTER);
        key(KEYCODE_DPAD_RIGHT);
        MovieIris iris=ReflectionHelpers.getField(drawer,"iris");
        assertPlaysOriginalFile(wanted,ReflectionHelpers.getField(iris,"current"));
    }

    @Test public void singlesShowsFourMoviesAndTwoGenuineFolderIcons() throws Exception {
        String first="01 - A.b_C (2020) [1080p].MKV";
        for (String f:new String[]{first,"B.mp4","C.mp4","D.mkv","Bonus/Teaser_Mix.01.mkv",
                "Bonus/Teaser_Mix.02.mkv","Extra/Part/Sub.mp4","Extra/Part/Other.mp4"})
            write("Movies/Singles/"+f);
        chooser();
        key(KEYCODE_DPAD_CENTER);
        key(KEYCODE_DPAD_CENTER);
        MovieIris iris=ReflectionHelpers.getField(drawer,"iris");
        MovieFolders grid=ReflectionHelpers.getField(drawer,"folders");
        MovieFolders.Panel mosaic=ReflectionHelpers.getField(iris,"mosaic");
        View[] dots=ReflectionHelpers.getField(iris,"dots");
        View[] cards=ReflectionHelpers.getField(grid,"cards");
        assertEquals(View.VISIBLE,iris.getVisibility());
        assertEquals(View.GONE,grid.getVisibility());
        assertEquals(first,((MovieEntry)ReflectionHelpers.getField(iris,"current")).title);
        assertEquals(10,dots.length);
        for (int i=6;i<10;i++) assertEquals(View.INVISIBLE,dots[i].getVisibility());
        for (int w:new int[]{1280,1920,3840}) {
            lay(iris,w,w*9/16);
            for (int i=0;i<6;i++) {
                assertEquals(View.VISIBLE,dots[i].getVisibility());
                assertTrue(dots[i].getWidth()>0);
                if (i>0 && i<5) assertTrue(dots[i-1].getRight()<=dots[i].getLeft());
                if (i==5) {
                    assertEquals(dots[0].getLeft(),dots[i].getLeft());
                    assertTrue(dots[0].getBottom()<=dots[i].getTop());
                }
                assertTrue(dots[i].getRight()<w*.398f);
                assertEquals(i>=4,((Integer)ReflectionHelpers.getField(dots[i],"icon"))==2);
            }
        }
        assertEquals("Bonus, Folder",dots[4].getContentDescription());
        assertEquals("Extra, Folder",dots[5].getContentDescription());
        for(int i=0;i<4;i++) key(KEYCODE_DPAD_RIGHT);
        assertTrue(dots[4].isSelected());
        assertEquals(View.VISIBLE,mosaic.getVisibility());
        MovieClip clip=ReflectionHelpers.getField(iris,"clip");
        assertNull(ReflectionHelpers.getField(clip,"current"));
        CancellationSignal initial=ReflectionHelpers.getField(iris,"folderRequest");
        key(KEYCODE_MEDIA_PLAY_PAUSE);
        assertFalse((Boolean)ReflectionHelpers.getField(iris,"full"));
        key(KEYCODE_DPAD_DOWN);
        assertTrue(initial.isCanceled());
        assertTrue(dots[5].isSelected());
        key(KEYCODE_DPAD_DOWN);
        assertEquals(5,at());
        key(KEYCODE_DPAD_UP);
        assertTrue(dots[4].isSelected());
        key(KEYCODE_DPAD_CENTER);
        assertEquals(View.VISIBLE,grid.getVisibility());
        assertEquals(View.GONE,iris.getVisibility());
        assertEquals(View.GONE,mosaic.getVisibility());
        assertNull(shadowOf(host).getNextStartedActivity());
        assertEquals("Teaser_Mix.01.mkv",cards[0].getContentDescription());
        assertEquals("Teaser_Mix.02.mkv",cards[1].getContentDescription());
        key(KEYCODE_BACK);
        assertTrue(dots[4].isSelected());
        assertEquals(View.VISIBLE,mosaic.getVisibility());
        key(KEYCODE_DPAD_LEFT);
        assertEquals(View.GONE,mosaic.getVisibility());
        assertEquals("D.mkv",((MovieEntry)ReflectionHelpers.getField(iris,"current")).title);
        key(KEYCODE_BACK);
        assertEquals("Singles",cards[0].getContentDescription());
    }

    @Test public void multipleItemsInsideSinglesStillOpenInMosaic() throws Exception {
        write("Movies/Singles/Pair/Film.1.mkv");
        write("Movies/Singles/Pair/Film.2.mkv");
        chooser();
        key(KEYCODE_DPAD_CENTER);
        key(KEYCODE_DPAD_CENTER);
        MovieIris iris=ReflectionHelpers.getField(drawer,"iris");
        MovieFolders grid=ReflectionHelpers.getField(drawer,"folders");
        View[] cards=ReflectionHelpers.getField(grid,"cards");
        key(KEYCODE_DPAD_CENTER);
        assertEquals(View.VISIBLE,grid.getVisibility());
        assertEquals("Film.1.mkv",cards[0].getContentDescription());
        assertEquals("Film.2.mkv",cards[1].getContentDescription());
        key(KEYCODE_DPAD_RIGHT);
        key(KEYCODE_DPAD_CENTER);
        assertEquals("Film.2.mkv",((MovieEntry)ReflectionHelpers.getField(iris,"current")).title);
        assertNull(shadowOf(host).getNextStartedActivity());
        key(KEYCODE_BACK);
        assertTrue(cards[1].isSelected());
        key(KEYCODE_BACK);
        assertEquals(View.VISIBLE,iris.getVisibility());
        assertEquals("Pair",((MovieEntry)ReflectionHelpers.getField(iris,"current")).title);
    }

    @Test public void singlesWithMoreThanSixEntriesCanWrapAndEjectOnAFolder() throws Exception {
        for(int i=0;i<7;i++) write("Movies/Singles/Film"+i+".mp4");
        write("Movies/Singles/Only/Bonus.mp4");
        write("Movies/Singles/Only/Second.mp4");
        chooser();
        key(KEYCODE_DPAD_CENTER);
        key(KEYCODE_DPAD_CENTER);
        key(KEYCODE_DPAD_LEFT);
        assertEquals(7,at());
        MovieIris iris=ReflectionHelpers.getField(drawer,"iris");
        View[] dots=ReflectionHelpers.getField(iris,"dots");
        assertTrue(dots[7].isSelected());
        assertEquals("Only, Folder",dots[7].getContentDescription());
        CancellationSignal signal=ReflectionHelpers.getField(iris,"folderRequest");
        storage.resetStorageVolumeList();
        host.sendBroadcast(new Intent(Intent.ACTION_MEDIA_EJECT,Uri.fromFile(disk)));
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(signal.isCanceled());
        assertFalse(dialog.isShowing());
        assertFalse(drawer.open());
    }

    @Test public void irisMovesAcrossTenItemPagesIncludingAnIncompleteLastRow() throws Exception {
        for (int i=0;i<13;i++) write("Movies/Series/F"+(10+i)+".mp4");
        chooser();
        key(KEYCODE_DPAD_CENTER);
        key(KEYCODE_DPAD_CENTER);
        MovieIris iris=ReflectionHelpers.getField(drawer,"iris");
        View[] dots=ReflectionHelpers.getField(iris,"dots");
        lay(iris,1920,1080);
        for (int i=0;i<10;i++) {
            assertEquals(View.VISIBLE,dots[i].getVisibility());
            assertEquals(dots[i%5].getLeft(),dots[i].getLeft());
            assertEquals(dots[i<5?0:5].getTop(),dots[i].getTop());
        }
        for(int n=0;n<4;n++) key(KEYCODE_DPAD_RIGHT);
        key(KEYCODE_DPAD_DOWN);
        assertEquals(9,at());
        key(KEYCODE_DPAD_DOWN);
        assertEquals(12,at());
        assertTrue(dots[2].isSelected());
        assertEquals("F22.mp4",dots[2].getContentDescription());
        for (int i=3;i<10;i++) {
            assertEquals(View.INVISIBLE,dots[i].getVisibility());
            assertNull(dots[i].getContentDescription());
        }
        key(KEYCODE_DPAD_UP);
        assertEquals(9,at());
        key(KEYCODE_DPAD_RIGHT);
        assertEquals(10,at());
        key(KEYCODE_DPAD_LEFT);
        assertEquals(9,at());
        key(KEYCODE_DPAD_UP);
        assertEquals(4,at());
        key(KEYCODE_DPAD_UP);
        assertEquals(4,at());
        assertEquals(View.VISIBLE,iris.getVisibility());
        key(KEYCODE_BACK);
        assertEquals(View.GONE,iris.getVisibility());
    }

    @Test public void pageDownAndUpAndEjectAtDepth() throws Exception {
        for(int i=0;i<9;i++) write("Movies/A"+i+"/B/C/Film.mp4");
        chooser();
        MovieRoute route=ReflectionHelpers.getField(drawer,"route");
        key(KEYCODE_DPAD_CENTER);
        key(KEYCODE_PAGE_DOWN);
        assertEquals(6,route.selected);
        key(KEYCODE_DPAD_RIGHT);
        key(KEYCODE_DPAD_CENTER);
        assertEquals("A7",route.folder().name);
        key(KEYCODE_DPAD_UP);
        assertEquals("A7",route.folder().name);
        assertEquals(0,route.selected);
        key(KEYCODE_BACK);
        assertEquals(7,route.selected);
        key(KEYCODE_PAGE_UP);
        assertEquals(1,route.selected);
        for(int i=0;i<3;i++) key(KEYCODE_DPAD_CENTER);
        assertTrue(route.iris());
        storage.resetStorageVolumeList();
        host.sendBroadcast(new Intent(Intent.ACTION_MEDIA_EJECT,Uri.fromFile(disk)));
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(dialog.isShowing());
        assertFalse(drawer.open());
        assertTrue(route.choosing());
        assertEquals(0,route.folder().count);
    }

    @Test public void remoteOpensNestedMixedAlbumsAndBackRestoresExactTile() throws Exception {
        for (int i=0;i<8;i++)write("Memories/Folder"+i+"/a.jpg");
        write("Memories/Folder7/Sub/Other/clip.mp4");
        write("Memories/Folder7/Sub/Other/Still.jpg");
        startDrawer();
        assertEquals(3,page.columns());
        key(KEYCODE_DPAD_RIGHT);
        key(KEYCODE_DPAD_DOWN);
        assertEquals(4,at());
        key(KEYCODE_DPAD_UP);
        assertEquals(1,at());
        key(KEYCODE_PAGE_DOWN);
        assertEquals(7,at());
        key(KEYCODE_DPAD_CENTER);
        assertEquals(2,page.columns());
        assertEquals(0,at());
        key(KEYCODE_DPAD_CENTER);
        assertEquals(3,page.columns());
        key(KEYCODE_DPAD_CENTER);
        assertEquals(2,page.columns());
        key(KEYCODE_DPAD_RIGHT);
        assertEquals(1,at());
        key(KEYCODE_BACK);
        key(KEYCODE_BACK);
        key(KEYCODE_BACK);
        assertEquals(7,at());
        assertEquals(3,page.columns());
        key(KEYCODE_BACK);
        assertEquals(View.GONE,page.getVisibility());
        assertEquals(0,dialog.getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_SECURE);
        assertNull(ReflectionHelpers.getField(page,"current"));
        assertNull(host.getSharedPreferences(MoviePlayerActivity.STORE,0).getString("last_selection",null));
    }

    @Test public void albumScanSkipsLinksAndHandlesFoldersNamedLikePhotos() throws Exception {
        File photo=write("Memories/Group.jpg/Actual.jpg");
        File top=photo.getParentFile().getParentFile();
        File external=write("Movies/Other.mp4");
        Files.createSymbolicLink(new File(top,"outside.mp4").toPath(),external.toPath());
        Files.createSymbolicLink(new File(top,"outside").toPath(),external.getParentFile().toPath());
        write("Memories/Clip.mov");
        write("Memories/.hidden.jpg");
        startDrawer();
        List<MovieEntry> items=ReflectionHelpers.getField(drawer,"movies");
        assertEquals(2,items.size());
        assertEquals(MovieEntry.Kind.ALBUM,items.get(0).kind);
        assertEquals(MovieEntry.Kind.VIDEO,items.get(1).kind);
        key(KEYCODE_DPAD_CENTER);
        items=ReflectionHelpers.getField(drawer,"movies");
        assertEquals(1,items.size());
        assertEquals(MovieEntry.Kind.PHOTO,items.get(0).kind);
    }

    @Test public void clickOpensUnselectedSubfolderInOneStep() throws Exception {
        write("Memories/First/Photo.jpg");
        write("Memories/Second/Nested/Video.mp4");
        startDrawer();
        MosaicTile[] tiles=ReflectionHelpers.getField(page,"cells");
        assertTrue(tiles[1].performClick());
        waitForScan();
        assertEquals(3,page.columns());
        assertTrue(tiles[0].getContentDescription().toString().contains("Nested"));
        key(KEYCODE_DPAD_CENTER);
        assertEquals(2,page.columns());
        key(KEYCODE_BACK);
        key(KEYCODE_BACK);
        assertEquals(1,at());
    }

    @Test public void backAndReopenReuseExactListingsAndDoNotScheduleRescans() throws Exception {
        for(int i=0;i<24;i++) write("Memories/First/Shot"+i+".jpg");
        write("Memories/Second/Clip.mp4");
        startDrawer();
        List<MovieEntry> root=ReflectionHelpers.getField(drawer,"movies");
        key(KEYCODE_DPAD_CENTER);
        List<MovieEntry> first=ReflectionHelpers.getField(drawer,"movies");
        assertEquals(24,first.size());
        dialog.dispatchKeyEvent(new KeyEvent(ACTION_DOWN,KEYCODE_BACK));
        assertFalse((Boolean)ReflectionHelpers.getField(drawer,"loading"));
        assertSame(root,ReflectionHelpers.getField(drawer,"movies"));
        dialog.dispatchKeyEvent(new KeyEvent(ACTION_UP,KEYCODE_BACK));
        dialog.dispatchKeyEvent(new KeyEvent(ACTION_DOWN,KEYCODE_DPAD_CENTER));
        dialog.dispatchKeyEvent(new KeyEvent(ACTION_UP,KEYCODE_DPAD_CENTER));
        assertFalse((Boolean)ReflectionHelpers.getField(drawer,"loading"));
        assertSame(first,ReflectionHelpers.getField(drawer,"movies"));
        MovieArtwork artwork=ReflectionHelpers.getField(drawer,"artwork");
        assertSame(first,artwork.memories.listing(root.get(0)));
        drawer.trimMemory();
        assertNull(artwork.memories.listing(root.get(0)));
        assertSame(first,ReflectionHelpers.getField(drawer,"movies"));
        assertTrue(dialog.isShowing());
    }

    private static void drainUntil(java.util.function.BooleanSupplier done) throws Exception {
        for(int i=0;i<150 && !done.getAsBoolean();i++) {
            shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(5);
        }
        assertTrue(done.getAsBoolean());
    }

    @Test public void warmCoversAndPhotosAreDeliveredSynchronouslyEvenWithBadFirstCandidate() throws Exception {
        List<Bitmap> images=new ArrayList<>();
        List<MovieEntry> missing=new ArrayList<>();
        java.util.concurrent.atomic.AtomicInteger decodes=new java.util.concurrent.atomic.AtomicInteger();
        MosaicCache cache=new MosaicCache((file,token)-> {
            decodes.incrementAndGet();
            if(file.getName().startsWith("bad")) return null;
            return Bitmap.createBitmap(6,8,Bitmap.Config.ARGB_8888);
        },missing::add);
        try {
            MovieEntry album=entry("Recent",MovieEntry.Kind.ALBUM);
            File folder=new File(album.sourceFile.getPath());
            android.util.LruCache<String,List<File>> covers=ReflectionHelpers.getField(cache,"covers");
            covers.put(folder.getPath(),Arrays.asList(new File(folder,"bad.jpg"),new File(folder,"a.jpg"),
                    new File(folder,"b.mp4"),new File(folder,"c.png"),new File(folder,"unused.jpg")));
            cache.load(album,new CancellationSignal(),images::add);
            drainUntil(()->images.size()==3);
            assertEquals(4,decodes.get());
            assertTrue(missing.isEmpty());
            List<Bitmap> second=new ArrayList<>();
            cache.load(album,new CancellationSignal(),second::add);
            assertEquals(images,second);
            cache.load(entry("Recent/a.jpg",MovieEntry.Kind.PHOTO),new CancellationSignal(),second::add);
            assertSame(images.get(0),second.get(3));
            assertEquals(4,decodes.get());
            cache.reset();
            assertEquals(0,covers.size());
            assertEquals(0,((android.util.LruCache<?,?>)ReflectionHelpers.getField(cache,"photos")).size());
        } finally { cache.destroy(); }
    }

    @Test public void onlyMissingVisibleAlbumsRequestIndexingAndOldJobsCannotRepopulateCache() throws Exception {
        List<MovieEntry> missing=new ArrayList<>();
        List<Bitmap> images=new ArrayList<>();
        MosaicCache cache=new MosaicCache((file,t)->Bitmap.createBitmap(8,8,Bitmap.Config.ARGB_8888),missing::add);
        try {
            MovieEntry album=entry("NotYetIndexed",MovieEntry.Kind.ALBUM);
            cache.load(album,new CancellationSignal(),images::add);
            drainUntil(()->missing.size()==1);
            assertSame(album,missing.get(0));
            CancellationSignal cancelled=new CancellationSignal();
            cancelled.cancel();
            cache.load(album,cancelled,images::add);
            cache.load(entry("Old.jpg",MovieEntry.Kind.PHOTO),new CancellationSignal(),images::add);
            cache.reset();
            cache.load(entry("New.jpg",MovieEntry.Kind.PHOTO),new CancellationSignal(),images::add);
            drainUntil(()->!images.isEmpty());
            assertEquals(1,images.size());
            assertEquals(1,missing.size());
            android.util.LruCache<String,Bitmap> cacheImages=ReflectionHelpers.getField(cache,"photos");
            assertEquals(1,cacheImages.snapshot().size());
            assertTrue(cacheImages.snapshot().keySet().iterator().next().endsWith("/New.jpg"));
        } finally { cache.destroy(); }
    }

    @Test public void mediaChangesOnlyRetryPendingTilesAndKeepSelection() throws Exception {
        write("Memories/First/Photo.jpg");
        write("Memories/Second/Photo.jpg");
        startDrawer();
        key(KEYCODE_DPAD_RIGHT);
        List<MovieEntry> entries=ReflectionHelpers.getField(drawer,"movies");
        MovieEntry first=entries.get(0);
        String path=first.sourceFile.getPath();
        Map<String,MovieEntry> blanks=ReflectionHelpers.getField(drawer,"blankCovers");
        Set<String> pending=ReflectionHelpers.getField(drawer,"pending");
        pending.add(path);
        blanks.put(path,first);
        MosaicTile[] tiles=ReflectionHelpers.getField(page,"cells");
        int a=tiles[0].revision(),b=tiles[1].revision();
        Runnable check=ReflectionHelpers.getField(drawer,"retryCovers");
        check.run();
        check.run();
        assertEquals(a+1,tiles[0].revision());
        assertEquals(b,tiles[1].revision());
        assertEquals(1,at());
        Bitmap pixel=Bitmap.createBitmap(2,2,Bitmap.Config.ARGB_8888);
        for(int i=0;i<3;i++) tiles[0].append(pixel);
        page.refreshCover(first);
        assertEquals(a+1,tiles[0].revision());
        assertTrue(tiles[0].fullCover());
        pending.remove(path);
    }

    @Test public void ejectionDropsPrivateViewAndClosesGrid() throws Exception {
        write("Memories/Album/Photo.jpg");
        startDrawer();
        key(KEYCODE_DPAD_CENTER);
        assertTrue(dialog.isShowing());
        MovieArtwork artwork=ReflectionHelpers.getField(drawer,"artwork");
        assertNotNull(artwork.memories.listing(null));
        storage.resetStorageVolumeList();
        host.sendBroadcast(new Intent(Intent.ACTION_MEDIA_EJECT,Uri.fromFile(disk)));
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(dialog.isShowing());
        assertFalse(drawer.open());
        assertNull(artwork.memories.listing(null));
        assertNull(ReflectionHelpers.getField(page,"current"));
    }
}
