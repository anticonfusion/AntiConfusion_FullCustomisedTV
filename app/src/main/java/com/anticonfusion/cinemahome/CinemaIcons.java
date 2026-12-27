package com.anticonfusion.cinemahome;

import android.content.*;
import android.content.pm.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Build;
import android.util.DisplayMetrics;
import android.util.Xml;
import android.widget.ImageView;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.xmlpull.v1.XmlPullParser;

/** Local appearance only. Launch components and app labels always come from PackageManager. */
final class CinemaIcons {
    static final String KEY = "cinema_icon_style", DARK = ":dark";
    static final String[] ACTIONS = {"org.adw.launcher.THEMES", "com.novalauncher.THEME",
            "com.anddoes.launcher.THEME", "com.teslacoilsw.launcher.THEME", "com.gau.go.launcherex.theme"};
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private final Context context;
    private final String style;
    private Resources resources;
    private Map<String,String> mapping;

    CinemaIcons(Context ctx) {
        context = ctx.getApplicationContext();
        style = ctx.getSharedPreferences(Config.SETTINGS_NAME,0).getString(KEY,"");
    }

    // Per reload, so replacing a pack or installing another application picks up fresh resources.
    void bind(ImageView view, AppAdapter.Entry entry) {
        view.setTag(entry);
        if (style.isEmpty() || entry.kind != AppAdapter.Entry.APP || entry.icon == null) {
            view.setImageDrawable(entry.icon);
            return;
        }
        if (entry.styled != null) { view.setImageDrawable(entry.styled); return; }
        view.setImageDrawable(entry.icon);
        Drawable.ConstantState source = entry.icon.getConstantState();
        WORKER.execute(() -> {
            Drawable result = null;
            try {
                // Never change bounds or filters of the drawable currently attached to the UI.
                Drawable original = source == null ? context.getPackageManager().getActivityIcon(entry.component)
                        : source.newDrawable(context.getResources()).mutate();
                result = apply(entry.component, original);
            } catch (PackageManager.NameNotFoundException | RuntimeException | OutOfMemoryError ignored) { }
            Drawable icon = result == null ? entry.icon : result;
            view.post(() -> {
                entry.styled = icon;
                if (view.getTag() == entry) view.setImageDrawable(icon);
            });
        });
    }

    // The library calls this on its own loader with an independent CinemaIcons instance.
    Drawable apply(ComponentName component, Drawable original) {
        if (style.isEmpty() || original == null) return original;
        try {
            if (DARK.equals(style)) return dark(context.getResources(), original);
            if (mapping == null) {
                mapping = Collections.emptyMap();
                resources = context.getPackageManager().getResourcesForApplication(style);
                mapping = read(resources,style);
            }
            String name = lookup(mapping,component);
            if (name != null && resources != null) {
                int id = resources.getIdentifier(name, "drawable", style);
                if (id != 0) return resources.getDrawableForDensity(id,DisplayMetrics.DENSITY_XHIGH,null);
            }
        } catch (PackageManager.NameNotFoundException | RuntimeException | OutOfMemoryError unavailable) {
            // A missing, updated or unsupported icon pack must never prevent launch.
        }
        return original;
    }

    static Map<String,String> available(Context ctx) {
        Map<String,String> found = new LinkedHashMap<>();
        PackageManager pm = ctx.getPackageManager();
        Set<String> checked = new HashSet<>();
        for (String action : ACTIONS) {
            try {
                for (ResolveInfo ri : pm.queryIntentActivities(new Intent(action),0)) {
                    if (ri.activityInfo == null) continue;
                    String pkg = ri.activityInfo.packageName;
                    if (!checked.add(pkg)) continue;
                    try {
                        Resources res = pm.getResourcesForApplication(pkg);
                        if (!read(res,pkg).isEmpty()) {
                            String label = ri.activityInfo.applicationInfo.loadLabel(pm).toString().trim();
                            found.put(pkg, label.isEmpty() ? pkg : label);
                        }
                    } catch (PackageManager.NameNotFoundException | RuntimeException | OutOfMemoryError ignored) { }
                }
            } catch (RuntimeException ignored) { }
        }
        return found;
    }

    private static Map<String,String> read(Resources res, String pkg) {
        int id = res.getIdentifier("appfilter","xml",pkg);
        if (id != 0) {
            try (XmlResourceParser xml = res.getXml(id)) {
                Map<String,String> m = parse(xml);
                if (!m.isEmpty()) return m;
            } catch (Exception ignored) { }
        }
        try (InputStream in = res.getAssets().open("appfilter.xml")) {
            if (in.available() > 8 * 1024 * 1024) return Collections.emptyMap();
            XmlPullParser xml = Xml.newPullParser();
            xml.setInput(in, null);
            return parse(xml);
        } catch (Exception ignored) { return Collections.emptyMap(); }
    }

    static Map<String,String> parse(XmlPullParser xml) throws Exception {
        Map<String,String> result = new HashMap<>();
        for (int i=0; i<120000; i++) {
            int event = xml.nextToken();
            if (event == XmlPullParser.END_DOCUMENT) break;
            if (event == XmlPullParser.DOCDECL) return Collections.emptyMap();
            if (event != XmlPullParser.START_TAG || !"item".equals(xml.getName())) continue;
            String key = xml.getAttributeValue(null,"component");
            String name = xml.getAttributeValue(null,"drawable");
            if (key == null || key.length()>512 || name == null || name.length()>180) continue;
            if (key.startsWith("ComponentInfo{") && key.endsWith("}"))
                key = key.substring(14,key.length()-1);
            ComponentName component = ComponentName.unflattenFromString(key);
            if (component == null || !safeName(name)) continue;
            result.put(component.flattenToString(),name);
            // TV launch activities often differ from their mobile counterparts.
            result.putIfAbsent(component.getPackageName(),name);
        }
        return result;
    }

    private static boolean safeName(String value) {
        if (value.isEmpty()) return false;
        for (int i=0; i<value.length(); i++) {
            char c = value.charAt(i);
            if (!(c>='a' && c<='z' || c>='0' && c<='9' || c=='_')) return false;
        }
        return true;
    }

    static String lookup(Map<String,String> names, ComponentName component) {
        String exact = names.get(component.flattenToString());
        return exact != null ? exact : names.get(component.getPackageName());
    }

    /** Prefer Android's own monochrome layer. For older flat icons, preserve internal contrast
     * and suppress uniform plates instead of tinting a fully opaque rectangle solid white. */
    static Drawable dark(Resources res, Drawable source) {
        Drawable mark = source;
        if (source instanceof AdaptiveIconDrawable) {
            AdaptiveIconDrawable adaptive = (AdaptiveIconDrawable)source;
            Drawable mono = Build.VERSION.SDK_INT >= 33 ? adaptive.getMonochrome() : null;
            mark = mono == null ? adaptive.getForeground() : mono;
        }
        if (mark == null) return source;
        final int size=160;
        Bitmap icon=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);
        Rect old=mark.copyBounds();
        int w=Math.max(1,mark.getIntrinsicWidth()), h=Math.max(1,mark.getIntrinsicHeight());
        float scale=(float)size / Math.max(w,h);
        int x=(size-Math.round(w*scale))/2, y=(size-Math.round(h*scale))/2;
        try {
            mark.setBounds(x,y,size-x,size-y);
            mark.draw(new Canvas(icon));
        } finally { mark.setBounds(old); }
        int[] pixels=new int[size*size];
        icon.getPixels(pixels,0,size,0,0,size,size);
        int base=plate(pixels,size);
        int ink=0, left=size, top=size, right=-1, bottom=-1;
        for (int i=0;i<pixels.length;i++) {
            int color=pixels[i];
            int alpha=Color.alpha(color);
            if (base!=0) {
                int contrast=Math.max(Math.abs(Color.red(base)-Color.red(color)),
                        Math.max(Math.abs(Color.green(base)-Color.green(color)),
                                Math.abs(Color.blue(base)-Color.blue(color))));
                alpha=alpha*Math.min(255, Math.max(0,(contrast-6)*3))/255;
            } else {
                int luminance=(Color.red(color)*3+Color.green(color)*6+Color.blue(color))/10;
                alpha=alpha*(150+luminance*105/255)/255;
            }
            if (alpha>60) {
                ink++;
                left=Math.min(left,i%size);
                right=Math.max(right,i%size);
                top=Math.min(top,i/size);
                bottom=Math.max(bottom,i/size);
            }
            pixels[i]=(alpha<<24)|0xffffff;
        }
        if (ink < size*size/90 || ink > size*size*94/100) {
            // Flat/complex artwork: retain shading so a logo is still recognizable.
            BitmapDrawable gray = new BitmapDrawable(res,icon);
            ColorMatrix matrix=new ColorMatrix();
            matrix.setSaturation(0);
            // Lift very dark artwork above the tile without flattening details.
            matrix.postConcat(new ColorMatrix(new float[]{
                    .78f,0,0,0,54, 0,.78f,0,0,54, 0,0,.78f,0,54, 0,0,0,1,0}));
            gray.setColorFilter(new ColorMatrixColorFilter(matrix));
            return gray;
        }
        icon.setPixels(pixels,0,size,0,0,size,size);
        // Android adaptive foregrounds include wide insets for masks. Give visible
        // marks the same visual size even when their source icons use different padding.
        int extent=Math.max(right-left+1,bottom-top+1);
        if (extent < size*0.68f) {
            Bitmap centered=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);
            Canvas canvas=new Canvas(centered);
            canvas.translate(size/2f,size/2f);
            float zoom=Math.min(2.25f,size*.72f/extent);
            canvas.scale(zoom,zoom);
            canvas.drawBitmap(icon,-(left+right+1)/2f,-(top+bottom+1)/2f,new Paint(Paint.FILTER_BITMAP_FLAG));
            icon=centered;
        }
        BitmapDrawable result = new BitmapDrawable(res,icon);
        result.setTintList(new ColorStateList(new int[][]{{android.R.attr.state_selected},{}},
                new int[]{0xff141b28,0xfff5f7fc}));
        return result;
    }

    private static int plate(int[] pixels,int size) {
        int[] samples={pixels[size/2],pixels[size*(size-1)+size/2],pixels[size*size/2],
                pixels[size*size/2+size-1],pixels[0],pixels[size-1],pixels[size*size-1],pixels[size*size-size]};
        for (int c : samples) {
            if (Color.alpha(c)<240) continue;
            int matches=0;
            for (int other : samples) if (c==other) matches++;
            if (matches>=4) return c;
        }
        return 0;
    }
}
