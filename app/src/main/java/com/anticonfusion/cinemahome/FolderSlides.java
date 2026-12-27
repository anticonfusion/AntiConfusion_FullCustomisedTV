package com.anticonfusion.cinemahome;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Environment;
import android.os.storage.StorageVolume;
import java.io.File;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.function.BooleanSupplier;

/** One explicit folder, direct children only. Shared by the browser and the background worker. */
final class FolderSlides {
    static final String PATH = "wallpaper_folder", MINUTES = "wallpaper_folder_minutes";
    static final int REQUEST = 809;
    final File folder;
    private final Random random = new Random();
    private final List<File> pending = new ArrayList<>();
    private File last;

    FolderSlides(File folder) { this.folder = folder; }

    static List<File> roots(Context context) {
        List<File> choices = new ArrayList<>();
        for (StorageVolume drive : MovieLibrary.drives(context)) {
            File root = Build.VERSION.SDK_INT >= 30 ? drive.getDirectory() : null;
            String id = drive.getUuid();
            if (root == null && id != null && id.matches("[A-Za-z0-9_-]+"))
                root = new File("/storage",id);
            if (root != null) choices.add(root);
        }
        choices.add(Environment.getExternalStorageDirectory());
        return choices;
    }

    static boolean allowed(List<File> roots,File dir) {
        try {
            if (!dir.isDirectory() || !dir.canRead()) return false;
            for (File root : roots) {
                if (!dir.toPath().startsWith(root.toPath())) continue;
                // A system-provided mount may itself have an alias. Never follow links inside it.
                if (dir.equals(root)) return true;
                for (Path part : root.toPath().relativize(dir.toPath()))
                    if (MovieIndex.ignored(part.toString())) return false;
                File expected = new File(root.getCanonicalFile(),root.toPath().relativize(dir.toPath()).toString());
                return dir.getCanonicalFile().equals(expected);
            }
        } catch (IOException | RuntimeException unavailable) { /* Removed, private or inaccessible. */ }
        return false;
    }

    static final class Listing {
        final List<File> directories = new ArrayList<>();
        final List<File> pictures = new ArrayList<>();
    }

    static Listing list(File folder, boolean browse, BooleanSupplier cancelled) throws IOException {
        Listing out = new Listing();
        try (DirectoryStream<Path> stream=Files.newDirectoryStream(folder.toPath())) {
            for (Path child : stream) {
                if (cancelled.getAsBoolean()) break;
                String name=child.getFileName().toString();
                if (MovieIndex.ignored(name)) continue;
                if (browse && Files.isDirectory(child,LinkOption.NOFOLLOW_LINKS)) {
                    out.directories.add(child.toFile());
                } else if (MovieIndex.photo(name) && Files.isRegularFile(child,LinkOption.NOFOLLOW_LINKS)
                        && child.toFile().length()>0) {
                    out.pictures.add(child.toFile());
                }
            }
        }
        out.directories.sort(Comparator.comparing(File::getName,String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    static void shuffle(List<File> files,File last,Random random) {
        Collections.shuffle(files,random);
        int end=files.size()-1;
        if (end>0 && files.get(end).equals(last)) Collections.swap(files,0,end);
    }

    // Called only on WallpaperPlayer's decoder thread. Never hold more than one decoded candidate.
    Bitmap next(Context context,int size,BooleanSupplier cancelled) {
        try {
            if (!allowed(roots(context),folder)) { pending.clear(); return null; }
            // If the tail of an existing round was removed or unreadable, try one fresh round.
            if (!pending.isEmpty()) {
                Bitmap frame = decodeNext(size, cancelled);
                if (frame != null || cancelled.getAsBoolean()) return frame;
            }
            if (pending.isEmpty()) {
                pending.addAll(list(folder,false,cancelled).pictures);
                shuffle(pending,last,random);
            }
            return decodeNext(size, cancelled);
        } catch (IOException | RuntimeException | OutOfMemoryError unavailable) {
            pending.clear();
            return null;
        }
    }

    private Bitmap decodeNext(int size, BooleanSupplier cancelled) {
        while (!pending.isEmpty() && !cancelled.getAsBoolean()) {
            try {
                File candidate=pending.remove(pending.size()-1);
                if (!Files.isRegularFile(candidate.toPath(),LinkOption.NOFOLLOW_LINKS)
                        || !candidate.getCanonicalFile().equals(new File(folder.getCanonicalFile(),candidate.getName()))) continue;
                Bitmap frame=MovieArtwork.photo(candidate,size,cancelled);
                if (frame!=null) { last=candidate; return frame; }
            } catch (IOException | RuntimeException unreadable) { /* Skip just this picture. */ }
        }
        return null;
    }
}
