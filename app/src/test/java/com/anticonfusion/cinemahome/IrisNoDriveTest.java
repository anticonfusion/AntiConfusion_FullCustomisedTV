package com.anticonfusion.cinemahome;

import android.app.Activity;
import android.widget.FrameLayout;
import android.view.View;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import android.content.Intent;
import android.os.storage.StorageManager;
import android.net.Uri;
import java.io.File;
import org.robolectric.shadows.StorageVolumeBuilder;
import org.robolectric.shadows.ShadowStorageManager;
import static org.robolectric.Shadows.shadowOf;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=31)
public class IrisNoDriveTest {
    @Test public void ejectHidesTheHandleAndClosesAnOpenDrawer() {
        Activity host=Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root=new FrameLayout(host);
        host.setContentView(root);
        shadowOf(host.getApplication()).grantPermissions(android.Manifest.permission.READ_EXTERNAL_STORAGE);
        File disk=new File("/storage/MOCK-USB");
        ShadowStorageManager storage=shadowOf(host.getSystemService(StorageManager.class));
        storage.addStorageVolume(new StorageVolumeBuilder("disk",disk,"USB",android.os.Process.myUserHandle(),"mounted")
                .setIsRemovable(true).setIsEmulated(false).setFsUuid("MOCK-USB").build());
        MovieDrawer drawer=new MovieDrawer(host,false);
        drawer.start();
        drawer.resume();
        assertTrue(MovieLibrary.hasDrive(host));
        assertEquals(0,root.getChildCount());
        assertTrue(drawer.open());
        android.app.Dialog dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertNotNull(dialog);
        assertTrue(dialog.isShowing());
        storage.resetStorageVolumeList();
        host.sendBroadcast(new Intent(Intent.ACTION_MEDIA_EJECT,Uri.fromFile(disk)));
        shadowOf(android.os.Looper.getMainLooper()).idle();
        assertFalse(dialog.isShowing());
        assertEquals(0,root.getChildCount());
        assertFalse(drawer.open());
        drawer.destroy();
    }

    @Test public void downCannotOpenTheDrawerWithoutAHddEvenAfterResume() {
        Activity host=Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root=new FrameLayout(host);
        host.setContentView(root);
        assertFalse(MovieLibrary.hasDrive(host));
        MovieDrawer drawer=new MovieDrawer(host,false);
        for(int i=0;i<2;i++){
            drawer.start();
            drawer.resume();
            assertEquals(0,root.getChildCount());
            assertFalse(drawer.open());
            drawer.pause();
            drawer.stop();
        }
        drawer.destroy();
    }
}
