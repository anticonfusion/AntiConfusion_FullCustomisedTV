package com.anticonfusion.cinemahome;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import static android.view.View.MeasureSpec.*;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk={31,35},qualifiers="w960dp-h540dp-land-television-xhdpi-notouch")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CinemaUiTest {
    private final Application app=RuntimeEnvironment.getApplication();
    private final SharedPreferences prefs=app.getSharedPreferences(Config.SETTINGS_NAME,0);

    @Before public void reset(){prefs.edit().clear().commit();}

    static void render(View v,String name,int width,int height) throws IOException {
        for(int i=0;i<3;i++){
            v.measure(makeMeasureSpec(width,EXACTLY),makeMeasureSpec(height,EXACTLY));
            v.layout(0,0,width,height);
            shadowOf(Looper.getMainLooper()).idle();
        }
        Bitmap bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(bitmap));
        assertNotEquals(bitmap.getPixel(width/4,height/4),bitmap.getPixel(width/2,height*2/3));
        if (Build.VERSION.SDK_INT==31 && width==1920) {
            File dir=new File("build/screens");assertTrue(dir.isDirectory()||dir.mkdirs());
            try(OutputStream stream=new FileOutputStream(new File(dir,name+".png"))){
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,stream));
            }
        }
        bitmap.recycle();
    }

    @Test public void setupIsOptionalAndOneTime() throws Exception {
        assertTrue(CinemaSetup.firstLaunch(app));
        Intent i=new Intent(app,CinemaSetup.class).putExtra(CinemaSetup.WELCOME,true);
        try (var activity=Robolectric.buildActivity(CinemaSetup.class,i).setup()) {
            CinemaSetup setup=activity.get();
            assertFalse(CinemaSetup.firstLaunch(app));
            assertTrue(shadowOf(setup).getNextStartedActivity()==null);
            View body=setup.findViewById(android.R.id.content);
            render(body,"setup",1920,1080);
            LinearLayout menu=ReflectionHelpers.getField(setup,"menu");
            assertTrue(menu.getChildAt(0).performClick());
            assertTrue(setup.isFinishing());
        }
        assertEquals(Build.VERSION.SDK_INT>=33?2:1,DeviceProfile.media().length);
    }

    private ResolveInfo sample(int index) {
        String[] labels={"Orbit","Pulse","Gallery","Echo","Playhouse","Books","Studio"};
        int[] colors={0xff6253e4,0xffd03d6b,0xff139683,0xff3261d2,0xffea7029,0xffa458d4,0xff424984};
        ResolveInfo item=new ResolveInfo(){
            @Override public Drawable loadIcon(PackageManager pm){
                Bitmap b=Bitmap.createBitmap(160,160,Bitmap.Config.ARGB_8888);
                Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
                Canvas c=new Canvas(b);
                pen.setColor(colors[index]);
                c.drawRoundRect(4,4,156,156,48,48,pen);
                pen.setColor(Color.WHITE);
                pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(11);pen.setStrokeCap(Paint.Cap.ROUND);
                if(index==0) {
                    c.drawCircle(80,80,36,pen);c.rotate(-32,80,80);pen.setStrokeWidth(6);c.drawOval(18,65,142,95,pen);
                }else if(index==1){
                    for(int j=0;j<5;j++){int h=new int[]{14,28,45,18,34}[j];c.drawLine(40+j*20,80-h,40+j*20,80+h,pen);}
                }else if(index==2){
                    c.drawRoundRect(31,38,129,122,15,15,pen);c.drawCircle(62,66,6,pen);
                    c.drawLine(43,115,92,77,pen);c.drawLine(92,77,125,107,pen);
                }else if(index==3){
                    for(int j=0;j<3;j++) c.drawArc(15-j*24,61-j*24,53+j*24,99+j*24,-52,104,false,pen);
                    pen.setStyle(Paint.Style.FILL);c.drawCircle(116,45,14,pen);
                }else{
                    Path play=new Path();play.moveTo(57,37);play.lineTo(123,80);play.lineTo(57,123);play.close();
                    pen.setStyle(Paint.Style.FILL);c.drawPath(play,pen);
                }
                return new BitmapDrawable(app.getResources(),b);
            }
        };
        item.activityInfo=new ActivityInfo();item.activityInfo.applicationInfo=new ApplicationInfo();
        item.activityInfo.exported=true;item.activityInfo.packageName="demo.app"+index;
        item.activityInfo.name="demo.app"+index+".Main";item.nonLocalizedLabel=labels[index];
        return item;
    }

    @Test public void homeWithInstalledFixturesAndNoGrants() throws Exception {
        prefs.edit().putBoolean("setup_seen",true).putBoolean("animations",false).apply();
        try (var activity=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity host=activity.get();
            AppAdapter adapter=ReflectionHelpers.getField(host,"adapter");
            List<ResolveInfo> items=new ArrayList<>();
            for(int i=0;i<5;i++)items.add(sample(i));
            adapter.reload(Collections.emptyList(),items);
            assertEquals(5,adapter.appCount());
            View root=host.findViewById(R.id.root);
            render(root,"home",1920,1080);
            items.add(sample(5));items.add(sample(6));
            adapter.reload(Collections.emptyList(),items);
            assertEquals(7,adapter.appCount());
            assertTrue(LibraryApps.save(host,"demo.app0",false));
            adapter.reload(Collections.emptyList(),items);
            assertEquals(6,adapter.appCount());
            assertTrue(LibraryApps.save(host,"demo.app0",true));
            adapter.reload(Collections.emptyList(),items);
            assertEquals(7,adapter.appCount());
            assertTrue(host.findViewById(R.id.btnSettings).performClick());
            assertEquals(CinemaSetup.class.getName(),shadowOf(host).getNextStartedActivity().getComponent().getClassName());
        }
    }

    @Test @org.robolectric.annotation.Config(sdk=31,qualifiers="w1280dp-h720dp-land-television-mdpi-notouch")
    public void layout720p() throws Exception { verifyScreen(1280,720); }

    @Test @org.robolectric.annotation.Config(sdk=35,qualifiers="w960dp-h540dp-land-television-xxxhdpi-notouch")
    public void layout4k() throws Exception { verifyScreen(3840,2160); }

    private void verifyScreen(int width,int height) throws Exception {
        prefs.edit().putBoolean("setup_seen",true).putBoolean("animations",false).apply();
        try(var activity=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity host=activity.get();
            AppAdapter adapter=ReflectionHelpers.getField(host,"adapter");
            adapter.reload(Collections.emptyList(),Arrays.asList(sample(0),sample(1),sample(2),sample(3),sample(4)));
            View root=host.findViewById(R.id.root);
            assertEquals(width,host.getResources().getDisplayMetrics().widthPixels);
            render(root,"scaled",width,height);
            for (int id : new int[]{R.id.clock,R.id.btnSettings,R.id.card}) {
                View child=root.findViewById(id);
                assertNotNull(child);
                Rect rect=new Rect(0,0,child.getWidth(),child.getHeight());
                ((ViewGroup)root).offsetDescendantRectToMyCoords(child,rect);
                assertFalse(rect.isEmpty());
                assertTrue(rect.toShortString(),new Rect(0,0,width,height).contains(rect));
            }
        }
    }

    @Test public void importLeavesOriginalAndRespectsBackgroundChoice() throws Exception {
        File original=new File(app.getCacheDir(),"local.jpg");
        Bitmap src=Bitmap.createBitmap(64,48,Bitmap.Config.ARGB_8888);
        src.eraseColor(Color.BLUE);
        try(FileOutputStream out=new FileOutputStream(original)){assertTrue(src.compress(Bitmap.CompressFormat.JPEG,93,out));}
        byte[] before=java.nio.file.Files.readAllBytes(original.toPath());
        File dest=LocalWallpapers.importImage(app,null,original);
        assertTrue(dest.length()>0);
        assertArrayEquals(before,java.nio.file.Files.readAllBytes(original.toPath()));
        prefs.edit().putString(Config.WALLPAPER_CHOICE_KEY,dest.getName()).apply();
        assertEquals(dest,Config.load(app).wallpapers.get(0));
        prefs.edit().putString(Config.WALLPAPER_CHOICE_KEY,"none").apply();
        assertTrue(Config.load(app).wallpapers.isEmpty());
        assertThrows(IOException.class,()->LocalWallpapers.importImage(app,android.net.Uri.parse("https://example.invalid/a"),null));
    }

    @Test public void offlineIdentityAndNoInternetPermission() throws Exception {
        assertEquals("com.anticonfusion.cinemahome",app.getPackageName());
        PackageInfo details=app.getPackageManager().getPackageInfo(app.getPackageName(),PackageManager.GET_PERMISSIONS);
        assertFalse(Arrays.asList(details.requestedPermissions).contains(android.Manifest.permission.INTERNET));
        assertEquals("Cinema Home",app.getString(R.string.app_name));
    }

    @Test public void launchOnlyShowsWelcomeOnce() {
        try(var first=Robolectric.buildActivity(MainActivity.class).setup()){
            assertEquals(CinemaSetup.class.getName(),shadowOf(first.get()).getNextStartedActivity().getComponent().getClassName());
        }
        prefs.edit().putBoolean("setup_seen",true).apply();
        try(var next=Robolectric.buildActivity(MainActivity.class).setup()){
            assertNull(shadowOf(next.get()).getNextStartedActivity());
        }
    }

    @Test public void denyOrCancelDoesNotChangeTheWallpaper() throws Exception {
        try(var activity=Robolectric.buildActivity(CinemaSetup.class).setup()){
            CinemaSetup setup=activity.get();
            setup.onActivityResult(2,Activity.RESULT_CANCELED,null);
            assertNull(prefs.getString(Config.WALLPAPER_CHOICE_KEY,null));
            assertTrue(Config.load(setup).hiddenApps.isEmpty());
            assertTrue(Config.load(setup).appLibrarySelection);
            render(setup.findViewById(android.R.id.content),"settings",1920,1080);
        }
    }
}
