package com.anticonfusion.cinemahome;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.util.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** First run and remote-friendly settings share the same optional choices. */
public final class CinemaSetup extends Activity {
    static final int REQUEST = 716, LIBRARY = RESULT_FIRST_USER + 1, MEDIA = RESULT_FIRST_USER + 2;
    static final String WELCOME = "welcome", ROTATE = "local_rotation";
    private static final String SEEN = "setup_seen";
    private static final int ACCESS = 1, PICK = 2, USB = 3;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private SharedPreferences prefs;
    private LinearLayout menu;
    private float scale;
    private boolean busy;

    static boolean firstLaunch(Context context) {
        return !context.getSharedPreferences(Config.SETTINGS_NAME,MODE_PRIVATE).getBoolean(SEEN,false);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs=getSharedPreferences(Config.SETTINGS_NAME,MODE_PRIVATE);
        boolean first=getIntent().getBooleanExtra(WELCOME,false);
        DisplayMetrics screen=getResources().getDisplayMetrics();
        scale=Math.min(screen.widthPixels/1920f,screen.heightPixels/1080f);
        LinearLayout body=new LinearLayout(this);
        body.setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                new CinemaBackdrop(prefs.getInt(CinemaBackdrop.PREF,0)),
                new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,new int[]{0xe5070d1c,0xa6091021,0x33091021})
        }));
        body.setPadding(px(115),px(82),px(115),px(82));
        body.setGravity(Gravity.CENTER);
        LinearLayout intro=new LinearLayout(this);
        intro.setOrientation(LinearLayout.VERTICAL);
        intro.setPadding(0,0,px(90),0);
        intro.addView(label(getString(R.string.app_name).toUpperCase(Locale.ROOT),27,0xffffd78c));
        TextView title=label(getString(first ? R.string.welcome_title : R.string.settings),76,Color.WHITE);
        title.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        title.setPadding(0,px(15),0,px(20));
        intro.addView(title);
        TextView hint=label(getString(first ? R.string.welcome_copy : R.string.setup_copy),32,Color.WHITE);
        hint.setLineSpacing(px(7),1);
        intro.addView(hint);
        TextView device=label(getString(R.string.cinema_profile,Build.VERSION.RELEASE,screen.widthPixels,screen.heightPixels),24,0xffefe5d9);
        device.setPadding(0,px(44),0,0);
        intro.addView(device);
        body.addView(intro,new LinearLayout.LayoutParams(0,-2,1));
        ScrollView scroll=new ScrollView(this);
        scroll.setBackground(panel(0xeb0a101f,34));
        menu=new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setPadding(px(28),px(24),px(28),px(24));
        scroll.addView(menu);
        body.addView(scroll,new LinearLayout.LayoutParams(px(802),-2));
        setContentView(body);
        if(first) row(R.string.start_cinema,this::finish);
        if(first) row(R.string.cinema_access,this::permissions);
        if (MovieLibrary.hasDrive(this)) row(R.string.cinema_drive,()->{setResult(MEDIA);finish();});
        row(R.string.cinema_wallpapers,this::wallpapers);
        row(R.string.cinema_icon_style,this::icons);
        row(R.string.cinema_apps,()->{setResult(LIBRARY);finish();});
        row(R.string.reorder,()->{
            setResult(RESULT_OK,new Intent().putExtra(LauncherSettingsActivity.EXTRA_REORDER,true));
            finish();
        });
        if(!first) row(R.string.cinema_access,this::permissions);
        row(R.string.launcher_settings,()->startActivity(new Intent(this,LauncherSettingsActivity.class)));
        row(R.string.home_settings,()->startActivity(new Intent(this,HomeSettingsActivity.class)));
        row(R.string.cinema_tv,()->open(SystemSettings.intent(this,Settings.ACTION_SETTINGS)));
        menu.getChildAt(0).requestFocusFromTouch();
        prefs.edit().putBoolean(SEEN,true).apply();
    }

    private int px(int v){return Math.round(v*scale);}
    private GradientDrawable panel(int color,int radius){
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(px(radius));
        return bg;
    }
    private TextView label(String text,int size,int color){
        TextView t=new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX,px(size));
        t.setTextColor(color);
        t.setText(text);
        return t;
    }
    private void row(int name,Runnable action){
        TextView t=label(getString(name),32,Color.WHITE);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPaddingRelative(px(32),0,px(28),0);
        t.setFocusable(true);
        t.setFocusableInTouchMode(true);
        t.setBackground(panel(0x16ffffff,20));
        t.setOnFocusChangeListener((v,focused)->{
            t.setBackground(panel(focused ? 0xffffd38a : 0x16ffffff,20));
            t.setTextColor(focused ? 0xff14172a : Color.WHITE);
        });
        t.setOnClickListener(v->{ if(!busy) action.run(); });
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,px(88));
        lp.setMargins(0,px(6),0,px(6));
        menu.addView(t,lp);
    }
    private void open(Intent intent){
        if(intent!=null) try {startActivity(intent);return;}
        catch(ActivityNotFoundException|SecurityException ignored) {}
        toast(R.string.cinema_missing);
    }
    private void toast(int id){ Toast.makeText(this,id,Toast.LENGTH_LONG).show(); }
    private boolean granted(String[] permissions){
        for(String perm:permissions) if(checkSelfPermission(perm)!=PackageManager.PERMISSION_GRANTED)return false;
        return true;
    }
    private void manage(){
        open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));
    }
    private void permission(List<String> labels,List<Runnable> actions,int label,String[] names){
        boolean allowed=granted(names);
        labels.add(allowed ? getString(R.string.cinema_granted,getString(label)) : getString(label));
        actions.add(allowed ? this::manage : ()->requestPermissions(names,ACCESS));
    }
    private void directAccess() {
        if (Build.VERSION.SDK_INT < 30) return;
        new AlertDialog.Builder(this).setTitle(R.string.cinema_direct_access)
                .setMessage(R.string.cinema_direct_info)
                .setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(R.string.cinema_direct_manage,(dialog,index)->{
                    try {
                        startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                Uri.parse("package:" + getPackageName())));
                    } catch (ActivityNotFoundException | SecurityException missing) {
                        try { startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)); }
                        catch (ActivityNotFoundException | SecurityException unsupported) {
                            new AlertDialog.Builder(this).setMessage(R.string.cinema_direct_missing)
                                    .setPositiveButton(android.R.string.ok,null).show();
                        }
                    }
                }).show();
    }

    private void icons() {
        busy = true;
        worker.execute(() -> {
            Map<String,String> packs = CinemaIcons.available(this);
            runOnUiThread(() -> {
                busy = false;
                if (isFinishing() || isDestroyed()) return;
                List<String> values = new ArrayList<>(Arrays.asList("", CinemaIcons.DARK));
                List<String> labels = new ArrayList<>(Arrays.asList(getString(R.string.cinema_icon_default),
                        getString(R.string.cinema_icon_dark)));
                for (Map.Entry<String,String> entry : packs.entrySet()) {
                    values.add(entry.getKey());
                    labels.add(getString(R.string.cinema_icon_pack,entry.getValue()));
                }
                int selected = values.indexOf(prefs.getString(CinemaIcons.KEY, ""));
                TextView info = label(getString(R.string.cinema_icon_info),27,Color.WHITE);
                info.setPadding(px(45),px(32),px(45),px(20));
                new AlertDialog.Builder(this).setCustomTitle(info)
                        .setSingleChoiceItems(labels.toArray(new String[0]), selected, (d,i)->{
                            d.dismiss();
                            prefs.edit().putString(CinemaIcons.KEY,values.get(i)).apply();
                            revision();
                            finish();
                        }).setNegativeButton(android.R.string.cancel,null).show();
            });
        });
    }

    private void permissions(){
        List<String> labels=new ArrayList<>();
        List<Runnable> actions=new ArrayList<>();
        permission(labels,actions,R.string.cinema_media,DeviceProfile.media());
        if(DeviceProfile.wifi(this)) permission(labels,actions,R.string.cinema_ssid,DeviceProfile.wifiAccess());
        if(Build.VERSION.SDK_INT>=31 && DeviceProfile.bluetooth(this))
            permission(labels,actions,R.string.cinema_audio,new String[]{Manifest.permission.BLUETOOTH_CONNECT});
        if (Build.VERSION.SDK_INT >= 30) {
            String title = getString(R.string.cinema_direct_access);
            labels.add(MovieLibrary.directAccess() ? getString(R.string.cinema_granted, title) : title);
            actions.add(this::directAccess);
        }
        labels.add(getString(R.string.cinema_manage_access));
        actions.add(this::manage);
        TextView explanation=label(getString(R.string.cinema_access_info),27,Color.WHITE);
        explanation.setPadding(px(45),px(36),px(45),px(22));
        new AlertDialog.Builder(this).setCustomTitle(explanation)
                .setItems(labels.toArray(new String[0]),(d,i)->actions.get(i).run())
                .setNegativeButton(android.R.string.cancel,null).show();
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){
        super.onRequestPermissionsResult(code,permissions,results);
        if(isFinishing())return;
        if(code==ACCESS) permissions();
        if(code==USB) {
            if(results.length>0 && results[0]==PackageManager.PERMISSION_GRANTED) usb();
            else toast(R.string.cinema_no_usb);
        }
    }
    private List<File> collection(){
        File dir=Config.dir(this);
        return WallpaperRotation.images(dir==null ? null : new File(dir,"wallpapers"));
    }
    private void wallpapers(){
        List<String> labels=new ArrayList<>(Arrays.asList(getResources().getStringArray(R.array.cinema_landscapes)));
        List<Runnable> actions=new ArrayList<>();
        for(int i=0;i<labels.size();i++){
            int style=i;
            actions.add(()->apply(style,WallpaperRotation.CHOICE_NONE,false));
        }
        labels.add(getString(R.string.folder_slides));actions.add(()->WallpaperFolderActivity.open(this));
        labels.add(getString(R.string.cinema_picker));actions.add(this::pick);
        labels.add(getString(R.string.cinema_usb));actions.add(this::usb);
        List<File> files=collection();
        if(files.size()>1){
            labels.add(getString(R.string.cinema_rotate));actions.add(()->apply(-1,null,true));
        }
        if(!files.isEmpty()){
            labels.add(getString(R.string.cinema_remove));actions.add(()->manageFiles(files));
        }
        new AlertDialog.Builder(this).setTitle(R.string.cinema_wallpapers)
                .setItems(labels.toArray(new String[0]),(d,i)->actions.get(i).run()).show();
    }
    private void manageFiles(List<File> files){
        choose(files,f->{
            AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle(f.getName())
                    .setPositiveButton(R.string.wallpaper_label,(d,i)->apply(-1,f.getName(),false))
                    .setNegativeButton(android.R.string.cancel,null);
            if(f.getName().matches("cinema-[0-9]+[.]jpg")) {
                b.setNeutralButton(R.string.cinema_remove_action,(d,i)->new AlertDialog.Builder(this)
                        .setMessage(R.string.cinema_remove_copy)
                        .setPositiveButton(R.string.cinema_remove_action,(dialog,button)->{
                            if(!f.delete()) {toast(R.string.cinema_import_error);return;}
                            if(f.getName().equals(prefs.getString(Config.WALLPAPER_CHOICE_KEY,null)))
                                prefs.edit().remove(Config.WALLPAPER_CHOICE_KEY).apply();
                            revision();finish();
                        }).setNegativeButton(android.R.string.cancel,null).show());
            }
            b.show();
        });
    }
    private void choose(List<File> files,java.util.function.Consumer<File> action){
        String[] names=new String[files.size()];
        for(int i=0;i<names.length;i++)names[i]=files.get(i).getName();
        new AlertDialog.Builder(this).setTitle(R.string.wallpaper_label)
                .setItems(names,(d,i)->action.accept(files.get(i))).show();
    }
    private void revision(){
        prefs.edit().putLong(Config.SETTINGS_REVISION_KEY,prefs.getLong(Config.SETTINGS_REVISION_KEY,0)+1).apply();
    }
    private void apply(int style,String name,boolean rotate){
        SharedPreferences.Editor edit=prefs.edit().remove(FolderSlides.PATH).remove(FolderSlides.MINUTES).putBoolean(ROTATE,rotate);
        if(style>=0)edit.putInt(CinemaBackdrop.PREF,style);
        edit.putString(Config.WALLPAPER_CHOICE_KEY,name).apply();
        revision();
        toast(R.string.wallpaper_applied);
        finish();
    }
    private void pick(){
        Intent local=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("image/*").putExtra(Intent.EXTRA_LOCAL_ONLY,true);
        try{startActivityForResult(local,PICK);}
        catch(ActivityNotFoundException|SecurityException unavailable){toast(R.string.cinema_picker_missing);}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==FolderSlides.REQUEST && result==RESULT_OK)finish();
        if(request==PICK && result==RESULT_OK && data!=null && data.getData()!=null)
            load(data.getData(),null);
    }
    private void usb(){
        String[] access={DeviceProfile.media()[0]};
        if(!granted(access)){requestPermissions(access,USB);return;}
        busy=true;
        worker.execute(()->{
            List<File> files;
            try{files=LocalWallpapers.usb(this);}catch(RuntimeException unavailable){files=Collections.emptyList();}
            List<File> choices=files;
            runOnUiThread(()->{
                busy=false;
                if(isFinishing()||isDestroyed())return;
                if(choices.isEmpty())toast(R.string.cinema_no_usb);
                else choose(choices,f->load(null,f));
            });
        });
    }
    private void load(Uri uri,File file){
        busy=true;
        toast(R.string.cinema_busy);
        worker.execute(()->{
            String name=null;
            try {name=LocalWallpapers.importImage(this,uri,file).getName();}
            catch(IOException|RuntimeException badImage){/* Keep the previous wallpaper. */}
            String loaded=name;
            runOnUiThread(()->{
                busy=false;
                if(isFinishing()||isDestroyed())return;
                if(loaded==null)toast(R.string.cinema_import_error);
                else apply(-1,loaded,false);
            });
        });
    }
    @Override protected void onDestroy(){
        worker.shutdownNow();
        super.onDestroy();
    }
}
