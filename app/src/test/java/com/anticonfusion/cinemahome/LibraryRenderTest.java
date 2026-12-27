package com.anticonfusion.cinemahome;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import java.io.File;
import java.io.FileOutputStream;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=31)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LibraryRenderTest {
    @Test public void renderIllustrations() throws Exception {
        Activity host=Robolectric.buildActivity(Activity.class).setup().get();
        MovieArtwork art=new MovieArtwork(host);
        MovieFolders grid=new MovieFolders(host,art,()->{},n->{});
        try {
            grid.show(new MovieRoute());
            int w=1920,h=1080;
            grid.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                         View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
            grid.layout(0,0,w,h);
            Bitmap frame=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
            grid.draw(new Canvas(frame));
            File output=new File("build/screens/library.png");
            assertTrue(output.getParentFile().isDirectory() || output.getParentFile().mkdirs());
            try (FileOutputStream s=new FileOutputStream(output)) {
                assertTrue(frame.compress(Bitmap.CompressFormat.PNG,100,s));
            }
            assertTrue(output.length()>25000);
        } finally { grid.clear(); art.destroy(); }
    }
}
