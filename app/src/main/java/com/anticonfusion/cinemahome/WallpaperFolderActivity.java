package com.anticonfusion.cinemahome;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.WindowManager;
import android.widget.Toast;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Works with a D-pad on TVs where DocumentsUI is only a stub. */
public final class WallpaperFolderActivity extends Activity {
    private static final int[] MINUTES = {1, 5, 15, 30};
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private AlertDialog dialog;
    private File root;
    private SharedPreferences prefs;
    private volatile int generation;

    static void open(Activity host) {
        host.startActivityForResult(new Intent(host, WallpaperFolderActivity.class), FolderSlides.REQUEST);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        prefs = getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE);
        sources();
    }

    private void show(AlertDialog.Builder builder, Runnable back) {
        if (dialog != null) dialog.dismiss();
        dialog = builder.setOnCancelListener(d -> back.run()).show();
    }

    private void sources() {
        generation++;
        List<File> roots = FolderSlides.roots(this);
        List<String> rows = new ArrayList<>();
        boolean stop = prefs.contains(FolderSlides.PATH);
        if (stop) rows.add(getString(R.string.folder_stop));
        for (int i = 0; i < roots.size(); i++) {
            rows.add(i == roots.size() - 1 ? getString(R.string.folder_storage)
                    : getString(R.string.folder_drive, i + 1));
        }
        show(new AlertDialog.Builder(this).setTitle(R.string.folder_source)
                .setItems(rows.toArray(new String[0]), (d, i) -> {
                    if (stop && i == 0) { save(null, 0); return; }
                    root = roots.get(i - (stop ? 1 : 0));
                    String permission = Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_IMAGES
                            : Manifest.permission.READ_EXTERNAL_STORAGE;
                    if (checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) browse(root);
                    else requestPermissions(new String[]{permission}, FolderSlides.REQUEST);
                }), this::finish);
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(code, permissions, grants);
        if (code != FolderSlides.REQUEST) return;
        if (root != null && grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) browse(root);
        else {
            Toast.makeText(this, R.string.folder_permission, Toast.LENGTH_SHORT).show();
            finish();
        }
    }

    private void back(File dir) {
        if (dir.equals(root)) sources();
        else browse(dir.getParentFile());
    }

    private void browse(File dir) {
        int id = ++generation;
        show(new AlertDialog.Builder(this).setMessage(R.string.folder_loading), () -> back(dir));
        worker.execute(() -> {
            try {
                if (!FolderSlides.allowed(FolderSlides.roots(this), dir)) throw new IOException();
                FolderSlides.Listing listing = FolderSlides.list(dir, true, () -> id != generation);
                main.post(() -> {
                    if (id == generation && !isFinishing()) contents(dir, listing);
                });
            } catch (IOException | RuntimeException failure) {
                main.post(() -> {
                    if (generation != id || isFinishing()) return;
                    Toast.makeText(this, R.string.folder_missing, Toast.LENGTH_LONG).show();
                    sources();
                });
            }
        });
    }

    private void contents(File dir, FolderSlides.Listing listing) {
        int count = listing.pictures.size();
        List<String> rows = new ArrayList<>();
        if (count > 0) rows.add(getResources().getQuantityString(R.plurals.folder_use, count, count));
        rows.add(getString(R.string.folder_up));
        for (File child : listing.directories) rows.add(child.getName());
        String title = count == 0 && listing.directories.isEmpty() ? getString(R.string.folder_empty)
                : dir.equals(root) ? getString(R.string.folder_source) : dir.getName();
        show(new AlertDialog.Builder(this).setTitle(title)
                .setItems(rows.toArray(new String[0]), (d, i) -> {
                    if (count > 0 && i == 0) { interval(dir); return; }
                    int index = i - (count > 0 ? 2 : 1);
                    if (index < 0) back(dir);
                    else browse(listing.directories.get(index));
                }), () -> back(dir));
    }

    private void interval(File dir) {
        show(new AlertDialog.Builder(this).setTitle(R.string.folder_confirm)
                .setItems(R.array.folder_times, (d, i) -> save(dir, MINUTES[i])), () -> browse(dir));
    }

    private void save(File dir, int minutes) {
        SharedPreferences.Editor edit = prefs.edit();
        if (dir == null) edit.remove(FolderSlides.PATH).remove(FolderSlides.MINUTES);
        else edit.putString(FolderSlides.PATH, dir.getAbsolutePath()).putInt(FolderSlides.MINUTES, minutes);
        edit.putLong(Config.SETTINGS_REVISION_KEY, prefs.getLong(Config.SETTINGS_REVISION_KEY, 0) + 1).apply();
        setResult(RESULT_OK);
        finish();
    }

    @Override protected void onDestroy() {
        generation++;
        worker.shutdownNow();
        main.removeCallbacksAndMessages(null);
        if (dialog != null) dialog.dismiss();
        super.onDestroy();
    }
}
