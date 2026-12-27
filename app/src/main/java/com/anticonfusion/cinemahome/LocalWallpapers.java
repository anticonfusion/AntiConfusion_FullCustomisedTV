package com.anticonfusion.cinemahome;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.storage.StorageVolume;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.ArrayList;
import java.util.List;

/** Import only the selected local image. No external paths, metadata or URI grants are retained. */
final class LocalWallpapers {
    private static final int MAX_INPUT = 24 * 1024 * 1024;

    static List<File> usb(Context context) {
        List<File> pictures = new ArrayList<>();
        for (StorageVolume drive : MovieLibrary.drives(context)) {
            File mount = Build.VERSION.SDK_INT >= 30 ? drive.getDirectory() : null;
            String id = drive.getUuid();
            if (mount == null && id != null && id.matches("[A-Za-z0-9_-]+")) mount = new File("/storage", id);
            if (mount == null) continue;
            File folder = new File(mount, "Wallpapers");
            if (!Files.isDirectory(folder.toPath(), LinkOption.NOFOLLOW_LINKS)) continue;
            for (File image : WallpaperRotation.images(folder)) {
                if (Files.isRegularFile(image.toPath(), LinkOption.NOFOLLOW_LINKS)) pictures.add(image);
            }
        }
        return pictures;
    }

    static File importImage(Context context, Uri uri, File usb) throws IOException {
        File root = Config.dir(context);
        if (root == null) throw new IOException();
        File dir = new File(root,"wallpapers");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException();
        if (!dir.getCanonicalFile().equals(new File(root.getCanonicalFile(),"wallpapers"))
                || WallpaperRotation.images(dir).size() >= 100) throw new IOException();
        if (usb == null && (uri == null || !"content".equals(uri.getScheme()))) throw new IOException();
        File tmp = File.createTempFile("image-", ".tmp", context.getCacheDir());
        try {
            try (InputStream input = usb == null ? context.getContentResolver().openInputStream(uri)
                    : Files.newInputStream(usb.toPath(), LinkOption.NOFOLLOW_LINKS);
                 OutputStream output = new FileOutputStream(tmp)) {
                if (input == null) throw new IOException();
                byte[] block = new byte[32768];
                int count = 0, read;
                while ((read=input.read(block)) != -1) {
                    count += read;
                    if (count > MAX_INPUT) throw new IOException();
                    output.write(block,0,read);
                }
            }
            int limit = DeviceProfile.lowMemory(context) ? 1280 : 1920;
            Bitmap picture = MovieArtwork.platformPhoto(tmp,limit);
            if (picture == null) picture = HeicPhoto.decode(tmp,limit,()->false);
            if (picture == null) throw new IOException();
            File pending = File.createTempFile("cinema-", ".part", dir);
            File dest = new File(dir, pending.getName().replace(".part",".jpg"));
            try {
                try (OutputStream out = new FileOutputStream(pending)) {
                    if (!picture.compress(Bitmap.CompressFormat.JPEG,93,out)) throw new IOException();
                }
                Files.move(pending.toPath(),dest.toPath());
                return dest;
            } finally {
                picture.recycle();
                Files.deleteIfExists(pending.toPath());
            }
        } finally { Files.deleteIfExists(tmp.toPath()); }
    }
}
