package com.anticonfusion.cinemahome;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.os.Environment;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk=31)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class FolderSlidesTest {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();

    @Test public void listUsesOnlyDirectPicturesAndRealFolders() throws Exception {
        File dir = temp.newFolder("Mum n Dad's album");
        File child = new File(dir, "Child");
        assertTrue(child.mkdir());
        assertTrue(new File(dir,"Android").mkdir());
        for (String name : new String[]{"a.JPEG","b.heIC","c.PNG","d.WEBP",".secret.jpg",
                "title.VOB","x.mov","Child/inside.jpg"}) Files.write(new File(dir,name).toPath(),new byte[]{1});
        Files.createFile(new File(dir,"empty.jpg").toPath());
        Files.createSymbolicLink(new File(dir,"alias.jpg").toPath(),new File(dir,"a.JPEG").toPath());
        FolderSlides.Listing seen = FolderSlides.list(dir,true,()->false);
        assertEquals(Collections.singletonList(child),seen.directories);
        assertEquals(4,seen.pictures.size());
        assertTrue(FolderSlides.list(dir,false,()->true).pictures.isEmpty());
        assertFalse(FolderSlides.allowed(Collections.singletonList(child),dir));
        assertFalse(FolderSlides.allowed(Collections.singletonList(dir),new File(dir,"Android")));
        assertTrue(FolderSlides.allowed(Collections.singletonList(dir),child));
    }

    @Test public void permutationDoesNotRepeatOnBoundariesOrCapAt100() {
        List<File> files = new ArrayList<>();
        for (int i=0;i<157;i++) files.add(new File(i+".jpeg"));
        File last = null;
        Random rand = new Random(42);
        for(int i=0;i<400;i++){
            FolderSlides.shuffle(files,last,rand);
            assertEquals(157,new HashSet<>(files).size());
            assertNotEquals(last,files.get(files.size()-1));
            last=files.get(0);
        }
    }

    @Test public void badImagesAreSkippedAndRemovalRecovers() throws Exception {
        File dir = new File(Environment.getExternalStorageDirectory(),"FolderTest");
        assertTrue(dir.mkdirs());
        Files.write(new File(dir,"broken.jpg").toPath(),new byte[]{1,2});
        File good = new File(dir,"actual.png");
        Bitmap src = Bitmap.createBitmap(30,30,Bitmap.Config.ARGB_8888);
        try (FileOutputStream stream = new FileOutputStream(good)) {
            assertTrue(src.compress(Bitmap.CompressFormat.PNG,100,stream));
        }
        FolderSlides slides = new FolderSlides(dir);
        assertNotNull(slides.next(RuntimeEnvironment.getApplication(),32,()->false));
        assertTrue(good.delete());
        assertNull(slides.next(RuntimeEnvironment.getApplication(),32,()->false));
        assertTrue(new File(dir,"broken.jpg").delete());
        assertTrue(dir.delete());
        assertNull(slides.next(RuntimeEnvironment.getApplication(),32,()->false));
    }

    @Test public void stopPreservesPreviousBackground() {
        SharedPreferences prefs=RuntimeEnvironment.getApplication().getSharedPreferences(Config.SETTINGS_NAME,0);
        prefs.edit().clear().putString(FolderSlides.PATH,"/storage/missing")
                .putInt(FolderSlides.MINUTES,15).putString(Config.WALLPAPER_CHOICE_KEY,"old.jpg").apply();
        try (var controller=Robolectric.buildActivity(WallpaperFolderActivity.class).setup()){
            AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();
            shadowOf(d).clickOnItem(0);
            assertFalse(prefs.contains(FolderSlides.PATH));
            assertFalse(prefs.contains(FolderSlides.MINUTES));
            assertEquals("old.jpg",prefs.getString(Config.WALLPAPER_CHOICE_KEY,null));
            assertEquals(1,prefs.getLong(Config.SETTINGS_REVISION_KEY,0));
            assertTrue(controller.get().isFinishing());
        }
    }
}
