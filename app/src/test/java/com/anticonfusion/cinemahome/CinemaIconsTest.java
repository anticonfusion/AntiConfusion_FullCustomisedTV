package com.anticonfusion.cinemahome;

import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.util.Xml;
import java.io.StringReader;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.GraphicsMode;
import org.xmlpull.v1.XmlPullParser;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk=31)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CinemaIconsTest {
    private final Context ctx = RuntimeEnvironment.getApplication();
    private final ComponentName app = new ComponentName("tv.example","tv.example.TV");

    private static Map<String,String> parse(String items) throws Exception {
        XmlPullParser parser=Xml.newPullParser();
        parser.setInput(new StringReader("<resources>"+items+"</resources>"));
        return CinemaIcons.parse(parser);
    }
    @Test public void exactTvComponentBeatsPhoneVariant() throws Exception {
        Map<String,String> map=parse("<item component='ComponentInfo{tv.example/.Phone}' drawable='phone_logo'/>"
                +"<item component='ComponentInfo{tv.example/tv.example.TV}' drawable='tv_logo'/>");
        assertEquals("tv_logo",CinemaIcons.lookup(map,app));
        assertEquals("phone_logo",CinemaIcons.lookup(map,new ComponentName("tv.example","another")));
        assertNull(CinemaIcons.lookup(map,new ComponentName("tv.other","tv.example.TV")));
    }
    @Test public void onlyDrawableNamesAndValidComponentsAreAccepted() throws Exception {
        assertTrue(parse("<item component='ComponentInfo{tv.example/.TV}' drawable='other:drawable/unsafe'/>"
                +"<item component='broken' drawable='x'/><item drawable='../unsafe'/>").isEmpty());
    }
    @Test public void missingOrUninstalledPackKeepsAppIcon() {
        Drawable nativeIcon = new ColorDrawable(Color.RED);
        SharedPreferences prefs=ctx.getSharedPreferences(Config.SETTINGS_NAME,0);
        prefs.edit().clear().commit();
        assertSame(nativeIcon,new CinemaIcons(ctx).apply(app,nativeIcon));
        prefs.edit().putString(CinemaIcons.KEY,"no.such.pack").commit();
        assertSame(nativeIcon,new CinemaIcons(ctx).apply(app,nativeIcon));
    }
    @Test public void paddedIconsUseVisibleBounds() {
        Bitmap original=Bitmap.createBitmap(160,160,Bitmap.Config.ARGB_8888);
        Paint ink=new Paint();
        ink.setColor(Color.WHITE);
        new Canvas(original).drawRect(54,54,106,106,ink);
        Drawable icon=CinemaIcons.dark(ctx.getResources(),new BitmapDrawable(ctx.getResources(),original));
        icon.setBounds(0,0,160,160);
        Bitmap shown=Bitmap.createBitmap(160,160,Bitmap.Config.ARGB_8888);
        icon.draw(new Canvas(shown));
        assertEquals(0,Color.alpha(shown.getPixel(5,80)));
        assertTrue(Color.alpha(shown.getPixel(30,80))>220);
    }
    @Test public void darkModeRemovesFlatPlateAndInvertsTheMarkOnFocus() {
        Bitmap original=Bitmap.createBitmap(160,160,Bitmap.Config.ARGB_8888);
        original.eraseColor(Color.BLUE);
        Paint ink=new Paint();
        ink.setColor(Color.WHITE);
        new Canvas(original).drawRect(35,35,125,125,ink);
        Drawable icon=CinemaIcons.dark(ctx.getResources(),new BitmapDrawable(ctx.getResources(),original));
        icon.setBounds(0,0,160,160);
        Bitmap shown=Bitmap.createBitmap(160,160,Bitmap.Config.ARGB_8888);
        icon.draw(new Canvas(shown));
        assertEquals(0,Color.alpha(shown.getPixel(3,3)));
        assertTrue(Color.red(shown.getPixel(80,80))>230);
        icon.setState(new int[]{android.R.attr.state_selected});
        icon.draw(new Canvas(shown));
        assertTrue(Color.red(shown.getPixel(80,80))<45);
        assertEquals(Color.BLUE,original.getPixel(3,3));
    }
}
