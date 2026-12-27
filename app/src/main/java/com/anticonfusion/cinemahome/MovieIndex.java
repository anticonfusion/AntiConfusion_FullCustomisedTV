package com.anticonfusion.cinemahome;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

final class MovieIndex {
    static final int CLIP_MS = 6000;

    // MovieLibrary resolves the drive root. Recheck the folder independently before autoplay.
    static boolean clipAllowed(String path) {
        if (path == null || !path.startsWith("/storage/") || path.contains("/Memories/")) return false;
        int rootEnd = path.indexOf('/', "/storage/".length());
        return rootEnd > "/storage/".length() && !ignored(path.substring("/storage/".length(),rootEnd))
                && inMovies(path.substring(rootEnd+1));
    }

    static boolean memoryPath(String path) {
        if (path == null || !path.startsWith("/storage/")) return false;
        int end = path.indexOf('/', "/storage/".length());
        if (end <= "/storage/".length()) return false;
        String drive = path.substring("/storage/".length(), end);
        return !ignored(drive) && !drive.equals("emulated") && !drive.equals("self")
                && inMemories(path.substring(end+1));
    }

    static boolean memoryClipAllowed(String path) {
        return memoryPath(path) && video(path.substring(path.lastIndexOf('/')+1));
    }

    static long clipStart(long duration) {
        if (duration <= CLIP_MS) return -1;
        return Math.min(duration * 35 / 100, duration - CLIP_MS);
    }

    static final int IRIS_COLUMNS=5;
    static final int IRIS_PAGE=2*IRIS_COLUMNS;

    static int firstThumbnail(int selected) {
        return selected/IRIS_PAGE*IRIS_PAGE;
    }

    // Keep the preferred column when the last row is shorter than the first.
    static int nextRow(int selected,int column,int size,boolean down) {
        int row=selected/IRIS_COLUMNS+(down?1:-1);
        if (row<0 || row*IRIS_COLUMNS>=size) return selected;
        return Math.min(row*IRIS_COLUMNS+column,size-1);
    }

    static int minutes(long ms) {
        return ms<=0 ? 0 : (int)Math.max(1,(ms+30000)/60000);
    }

    private static final Pattern SEPARATORS = Pattern.compile("[._ ]+");

    static boolean ignored(String name) {
        return name.isEmpty() || name.startsWith(".") || name.equalsIgnoreCase("$RECYCLE.BIN")
                || name.equalsIgnoreCase("RECYCLER") || name.equalsIgnoreCase("RECYCLED")
                || name.equalsIgnoreCase("System Volume Information") || name.equalsIgnoreCase("Android");
    }

    // Some Android TV builds even index Windows recycle metadata as MP4 videos.
    static boolean visiblePath(String relative) {
        for (String part : relative.split("/", -1)) if (ignored(part)) return false;
        return true;
    }

    static boolean photo(String name) {
        int dot = name.lastIndexOf('.');
        if (dot <= 0 || name.startsWith(".")) return false;
        switch (name.substring(dot + 1).toLowerCase(Locale.ROOT)) {
            case "jpg": case "jpeg": case "png": case "webp": case "heif": case "heic":
            case "bmp": case "gif": case "avif": return true;
            default: return false;
        }
    }

    static boolean inMovies(String relative) {
        return relative.startsWith("Movies/") && visiblePath(relative) && video(relative.substring(relative.lastIndexOf('/')+1));
    }

    static boolean inMemories(String relative) {
        return (relative.equals("Memories") || relative.startsWith("Memories/")) && visiblePath(relative);
    }

    static boolean video(String name) {
        int dot = name.lastIndexOf('.');
        if (dot <= 0 || name.startsWith(".")) return false;
        switch (name.substring(dot + 1).toLowerCase(Locale.ROOT)) {
            case "mp4": case "mkv": case "m4v": case "avi": case "mov": case "webm":
            case "3gp": case "mpg": case "mpeg": case "ts": case "m2ts": case "wmv":
            case "vob": case "flv": case "mts": case "ogv": case "divx": return true;
            default: return false;
        }
    }

    static String title(String name) {
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        String title = SEPARATORS.matcher(stem).replaceAll(" ").trim();
        return title.isEmpty() ? name : title;
    }

    static int locate(List<MovieEntry> movies, String id) {
        for (int i = 0; i < movies.size(); ++i) if (movies.get(i).id.equals(id)) return i;
        return 0;
    }

    /** Fit the whole picture into the player, including portrait clips. */
    static int[] fit(int width, int height, int videoWidth, int videoHeight) {
        if (width <= 0 || height <= 0 || videoWidth <= 0 || videoHeight <= 0) return null;
        double scale = Math.min((double) width / videoWidth, (double) height / videoHeight);
        return new int[] {Math.max(1, (int) Math.round(videoWidth * scale)),
                          Math.max(1, (int) Math.round(videoHeight * scale))};
    }

    static int seekTarget(int current, int delta, int duration) {
        long target = (long) current + delta;
        return (int) Math.max(0, Math.min(target, duration > 0 ? duration : Integer.MAX_VALUE));
    }

    static int resume(int position, int duration) {
        if (position < 5000 || (duration > 0 && duration - position < 5000)) return 0;
        return position;
    }
}
