package com.anticonfusion.cinemahome;

import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.CancellationSignal;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.MediaStore.Video.Media;
import java.io.File;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Background, read-only index. Stable drive/path IDs survive remounts and MediaStore ID changes. */
final class MovieLibrary {
    private static final int MAX_MOVIES = 2000;
    private static final int MAX_FILES = 20000;
    private final Map<String, MovieEntry> movies = new HashMap<>();
    private final CancellationSignal signal;
    private int remaining;

    private MovieLibrary(CancellationSignal signal) { this.signal = signal; }

    static boolean directAccess() {
        if (Build.VERSION.SDK_INT < 30) return false;
        try { return Environment.isExternalStorageManager(); }
        catch (RuntimeException unavailable) {
            // Some Android builds index the primary volume even when there are no volumes.
            return false;
        }
    }

    static boolean hasDrive(Context context) { return !drives(context).isEmpty(); }

    static boolean attached(boolean removable, boolean emulated, String state) {
        return removable && !emulated && (Environment.MEDIA_MOUNTED.equals(state)
                || Environment.MEDIA_MOUNTED_READ_ONLY.equals(state));
    }

    static List<StorageVolume> drives(Context context) {
        List<StorageVolume> result = new ArrayList<>();
        try {
            StorageManager manager = context.getSystemService(StorageManager.class);
            if (manager == null) return result;
            for (StorageVolume volume : manager.getStorageVolumes()) {
                String state = volume.getState();
                if (attached(volume.isRemovable(), volume.isEmulated(), state)) result.add(volume);
            }
        } catch (RuntimeException ignored) {
            // A storage service restart need not take down Home.
        }
        return result;
    }

    static List<MovieEntry> scan(Context context, CancellationSignal signal, MovieEntry album,
                                 boolean memories, java.util.function.Consumer<String> refresh) {
        MovieLibrary library = new MovieLibrary(signal);
        signal.throwIfCanceled();
        for (StorageVolume volume : drives(context)) {
            signal.throwIfCanceled();
            if (library.movies.size() >= MAX_MOVIES) break;
            File root = Build.VERSION.SDK_INT >= 30 ? volume.getDirectory() : null;
            String uuid = volume.getUuid();
            if (root == null && uuid != null && uuid.matches("[A-Za-z0-9_-]+")) {
                root = new File("/storage", uuid);
            }
            if (root == null) continue;
            String drive = uuid == null ? root.getAbsolutePath() : uuid.toLowerCase(Locale.ROOT);
            if (memories) {
                // Only the opened folder contributes items. Mosaic separately samples visible covers.
                if (album != null && !album.id.startsWith(drive + "/")) continue;
                String relative = album == null ? "Memories" : album.id.substring(drive.length()+1);
                if (!MovieIndex.inMemories(relative)) continue;
                File folder = new File(root,relative);
                if (safeFolder(root,folder)) {
                    int before=library.movies.size();
                    library.album(folder, root, drive);
                    // Ask Android to catch up only for a folder that still appears empty.
                    if (library.movies.size()==before) refresh.accept(folder.getAbsolutePath());
                }
            } else {
                File folder = new File(root,"Movies");
                if (Files.isSymbolicLink(folder.toPath())) continue;
                int before = library.movies.size();
                library.query(context, root, drive);
                // A public directory scan reports new items through MediaStore. Avoid hundreds
                // of slow filesystem probes on every return to an already indexed shelf.
                if (safeFolder(root,folder)) {
                    refresh.accept(folder.getAbsolutePath());
                    // With direct access, even a populated index can omit unclassified .VOB
                    // titles. Merge the bounded read-only walk, retaining indexed URIs and durations.
                    if (before == library.movies.size() || directAccess()) {
                        library.remaining = MAX_FILES;
                        library.walk(folder.toPath(), root, drive, 0);
                    }
                }
            }
        }
        signal.throwIfCanceled();
        List<MovieEntry> result = new ArrayList<>(library.movies.values());
        result.sort(Comparator.comparingInt((MovieEntry m) -> m.kind == MovieEntry.Kind.ALBUM ? 0 : 1)
                .thenComparing(m -> m.title, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(m -> m.id));
        return result;
    }

    private static boolean safeFolder(File root, File dir) {
        try {
            return dir.isDirectory() && dir.getCanonicalFile().equals(new File(root.getCanonicalFile(),
                    root.toPath().relativize(dir.toPath()).toString()));
        } catch (IOException | SecurityException unavailable) { return false; }
    }

    /** Bounded breadth-first sampling for one visible cover. A child folder can itself
     * contain only folders. Never follow shortcuts out of the chosen album. */
    static List<File> coverFiles(File folder, CancellationSignal signal) {
        return coverFiles(folder, signal, 3);
    }

    static List<File> coverFiles(File folder, CancellationSignal signal, int limit) {
        List<File> files = new ArrayList<>(limit);
        ArrayDeque<Path> queue = new ArrayDeque<>();
        queue.add(folder.toPath());
        int budget = 512;
        for (int i=0; i<32 && !queue.isEmpty(); i++) {
            signal.throwIfCanceled();
            Path dir = queue.removeFirst();
            if (!safeFolder(folder,dir.toFile()) || Files.isSymbolicLink(dir)) continue;
            try (DirectoryStream<Path> children = Files.newDirectoryStream(dir)) {
                for (Path path : children) {
                    signal.throwIfCanceled();
                    if (--budget < 0) return files;
                    String name = path.getFileName().toString();
                    if (MovieIndex.ignored(name)) continue;
                    try {
                        BasicFileAttributes info = Files.readAttributes(path, BasicFileAttributes.class,
                                LinkOption.NOFOLLOW_LINKS);
                        if (info.isDirectory()) {
                            queue.addLast(path);
                            // Do not spend the entire budget on a list of subfolders.
                            if (queue.size()>=32 && files.isEmpty()) break;
                        }
                        else if (info.isRegularFile() && info.size()>0
                                && (MovieIndex.photo(name) || MovieIndex.video(name))) {
                            files.add(path.toFile());
                            if (files.size()==limit) return files;
                        }
                    } catch (IOException | SecurityException ignored) { /* Try the next file. */ }
                }
            } catch (IOException | java.nio.file.DirectoryIteratorException | SecurityException ignored) {
                // The volume may have been ejected while making this cover.
            }
        }
        return files;
    }

    private void album(File folder, File root, String drive) {
        try (DirectoryStream<Path> paths = Files.newDirectoryStream(folder.toPath())) {
            for (Path path : paths) {
                signal.throwIfCanceled();
                if (movies.size() >= MAX_FILES) break;
                File file = path.toFile();
                String name = file.getName();
                if (MovieIndex.ignored(name)) continue;
                // One USB metadata read per entry instead of probing for a link, then a
                // directory separately. Keep the directory test first even for names like .jpg.
                BasicFileAttributes attrs;
                try {
                    attrs = Files.readAttributes(path,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
                } catch (IOException | SecurityException unavailable) {
                    continue;
                }
                MovieEntry.Kind kind;
                if (attrs.isDirectory()) kind = MovieEntry.Kind.ALBUM;
                else if (!attrs.isRegularFile()) continue;
                else if (MovieIndex.photo(name)) kind = MovieEntry.Kind.PHOTO;
                else if (MovieIndex.video(name)) kind = MovieEntry.Kind.VIDEO;
                else continue;
                String id = drive + "/" + root.toPath().relativize(path);
                String title = kind == MovieEntry.Kind.ALBUM ? name : MovieIndex.title(name);
                Uri uri = Uri.fromFile(file);
                movies.putIfAbsent(id, new MovieEntry(id, title, uri, uri, 0, kind));
            }
        } catch (IOException | java.nio.file.DirectoryIteratorException | SecurityException ignored) {
            // Home stays usable even if this album was removed while reading it.
        }
    }

    @SuppressWarnings("deprecation")
    private void query(Context context, File root, String drive) {
        // The merged collection works on pre-Q too. Enforce the exact mount boundary even for SQL wildcards.
        String prefix = root.getAbsolutePath() + File.separator;
        Uri collection = Media.EXTERNAL_CONTENT_URI;
        String[] columns = {Media._ID, Media.DATA, Media.DURATION};
        try (Cursor rows = context.getContentResolver().query(collection, columns,
                Media.DATA + " LIKE ?", new String[]{prefix + "Movies/%"}, Media.DISPLAY_NAME + " ASC", signal)) {
            if (rows == null) return;
            for (int i = 0; i < MAX_FILES && movies.size() < MAX_MOVIES; i++) {
                signal.throwIfCanceled();
                if (!rows.moveToNext()) break;
                String path = rows.getString(1);
                if (path == null || !path.startsWith(prefix)
                        || !MovieIndex.inMovies(path.substring(prefix.length()))) continue;
                File file = new File(path);
                if (!file.toPath().normalize().equals(file.toPath()) || file.getName().startsWith(".")) continue;
                add(root, drive, file, ContentUris.withAppendedId(collection, rows.getLong(0)),
                        Math.max(0, rows.getLong(2)));
            }
        } catch (RuntimeException unavailable) {
            signal.throwIfCanceled();
        }
    }

    private void walk(Path directory, File root, String drive, int depth) {
        if (depth > 12 || remaining <= 0 || movies.size() >= MAX_MOVIES) return;
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(directory)) {
            for (Path path : entries) {
                signal.throwIfCanceled();
                if (--remaining < 0 || movies.size() >= MAX_MOVIES) return;
                String name = path.getFileName().toString();
                if (MovieIndex.ignored(name)) continue;
                try {
                    BasicFileAttributes attrs = Files.readAttributes(path, BasicFileAttributes.class,
                            LinkOption.NOFOLLOW_LINKS);
                    if (attrs.isDirectory()) walk(path, root, drive, depth + 1);
                    else if (attrs.isRegularFile() && attrs.size() > 0 && MovieIndex.video(name)
                            && Files.isReadable(path)) {
                        // Internal VideoView only, never shared with an external player.
                        add(root, drive, path.toFile(), Uri.fromFile(path.toFile()), 0);
                    }
                } catch (IOException | SecurityException ignored) {
                    // Unreadable entry. Continue with siblings.
                }
            }
        } catch (IOException | java.nio.file.DirectoryIteratorException | SecurityException ignored) {
            // Scoped storage or drive removal can make an entire directory inaccessible.
        }
    }

    private void add(File root, String drive, File file, Uri uri, long duration) {
        String id = drive + "/" + root.toPath().relativize(file.toPath());
        String name = file.getName();
        // Resolve sidecars lazily at cover load so a large library does not mean thousands of file probes.
        movies.putIfAbsent(id, new MovieEntry(id, name, uri, Uri.fromFile(file), duration));
    }
}
