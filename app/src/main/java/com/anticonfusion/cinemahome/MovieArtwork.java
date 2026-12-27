package com.anticonfusion.cinemahome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.os.Build;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.util.Size;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Never decode movies on the UI thread, and never retain a full collection of posters. */
final class MovieArtwork {
    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>(4 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) { return value.getAllocationByteCount(); }
    };
    private CancellationSignal generation = new CancellationSignal();
    private volatile int focus;
    private final LruCache<String,Bitmap> folderFrames = new LruCache<String,Bitmap>(8*1024*1024) {
        @Override protected int sizeOf(String key,Bitmap value) { return value.getAllocationByteCount(); }
    };

    final MosaicCache memories;

    MovieArtwork(Context context) { this(context,album -> {}); }

    MovieArtwork(Context context,Consumer<MovieEntry> missing) {
        this.context = context.getApplicationContext();
        memories = new MosaicCache((file,token) -> MovieIndex.photo(file.getName())
                ? photo(file,352,token::isCanceled) : frame(android.net.Uri.fromFile(file),token,352,352),missing);
    }

    void load(MovieEntry movie, boolean selected, Consumer<Bitmap> ready) {
        int request = selected ? ++focus : focus;
        Bitmap cached = cache.get(movie.id);
        if (cached != null) {
            ready.accept(cached);
            return;
        }
        CancellationSignal token = generation;
        Runnable submit = () -> {
            if (token.isCanceled() || (selected && request != focus)) return;
            worker.execute(() -> {
                if (token.isCanceled()) return;
                Bitmap image = cache.get(movie.id);
                if (image == null) image = decode(movie, token);
                if (image == null || token.isCanceled()) return;
                Bitmap result = image;
                main.post(() -> {
                    if (token.isCanceled()) return;
                    cache.put(movie.id, result);
                    if (!selected || request == focus) ready.accept(result);
                });
            });
        };
        // Avoid starting a decoder for every intermediate key repeat.
        main.postDelayed(submit, selected ? 95 : 0);
    }

    // Folder covers use the actual video frame before considering a shared poster.
    // A separate page token lets Iris take over immediately after OK.
    void folderFrame(MovieEntry movie, CancellationSignal page, Consumer<Bitmap> ready) {
        if (page.isCanceled() || movie.kind!=MovieEntry.Kind.VIDEO || movie.sourceFile==null
                || !MovieIndex.clipAllowed(movie.sourceFile.getPath())) return;
        Bitmap cached=folderFrames.get(movie.id);
        if (cached!=null) { ready.accept(cached); return; }
        worker.execute(() -> {
            if (page.isCanceled()) return;
            Bitmap image=null;
            if (Build.VERSION.SDK_INT>=29 && "content".equals(movie.uri.getScheme())) {
                try {
                    image=context.getContentResolver().loadThumbnail(movie.uri,new Size(416,320),page);
                } catch (IOException | RuntimeException ignored) { /* Try a direct frame. */ }
            }
            if (image==null) image=frame(movie.uri,page,416,320);
            if (image==null && !page.isCanceled()) {
                try { image=sidecar(new File(movie.sourceFile.getPath())); }
                catch (RuntimeException ignored) { /* The card keeps its placeholder. */ }
            }
            Bitmap result=image;
            if (result!=null && !page.isCanceled()) main.post(() -> {
                if (page.isCanceled()) return;
                folderFrames.put(movie.id,result);
                ready.accept(result);
            });
        });
    }

    void clearFolderFrames() { folderFrames.evictAll(); }

    // A one-film folder still has a collage. Use different keyframes from that
    // file, with one short-lived decoder and the same bounded frame cache.
    void folderPreview(List<MovieEntry> samples, CancellationSignal page, Consumer<Bitmap> ready) {
        for (MovieEntry sample:samples) folderFrame(sample,page,ready);
        if (samples.isEmpty() || samples.size()>=3 || Build.VERSION.SDK_INT<27) return;
        MovieEntry movie=samples.get(0);
        if (movie.kind!=MovieEntry.Kind.VIDEO || movie.sourceFile==null || movie.uri==null
                || !MovieIndex.clipAllowed(movie.sourceFile.getPath())) return;
        int extras=3-samples.size();
        worker.execute(() -> {
            MediaMetadataRetriever reader=null;
            try {
                long ms=movie.durationMs;
                for (int i=0;i<extras && !page.isCanceled();i++) {
                    String key=movie.id+"#iris-"+i;
                    Bitmap image=folderFrames.get(key);
                    if (image==null) {
                        if (reader==null) {
                            reader=new MediaMetadataRetriever();
                            reader.setDataSource(context,movie.uri);
                            if (ms<=0) ms=Long.parseLong(reader.extractMetadata(
                                    MediaMetadataRetriever.METADATA_KEY_DURATION));
                        }
                        if (ms<=0 || page.isCanceled()) return;
                        image=reader.getScaledFrameAtTime(ms*(i==0?340L:680L),
                                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,512,384);
                    }
                    if (image==null || page.isCanceled()) continue;
                    Bitmap shot=image;
                    main.post(() -> {
                        if (page.isCanceled()) return;
                        folderFrames.put(key,shot);
                        ready.accept(shot);
                    });
                }
            } catch (RuntimeException ignored) {
                // A codec or ejected drive may leave only the standard thumbnail.
            } finally {
                if (reader!=null) try { reader.release(); } catch (IOException | RuntimeException ignored) { }
            }
        });
    }

    private Bitmap decode(MovieEntry movie, CancellationSignal token) {
        if (movie.kind == MovieEntry.Kind.ALBUM || movie.kind == MovieEntry.Kind.MOVIE_FOLDER) return null;
        if (movie.kind == MovieEntry.Kind.PHOTO) {
            return photo(new File(movie.sourceFile.getPath()), 720, token::isCanceled);
        }
        try {
            Bitmap poster = sidecar(new File(movie.sourceFile.getPath()));
            if (poster != null) return poster;
        } catch (RuntimeException ignored) { /* Scoped storage may exclude artwork. */ }
        if (Build.VERSION.SDK_INT >= 29 && "content".equals(movie.uri.getScheme())) {
            try {
                return context.getContentResolver().loadThumbnail(movie.uri, new Size(640, 480), token);
            } catch (IOException | RuntimeException ignored) { /* Try the video's own decoder. */ }
        }
        return frame(movie.uri,token,640,480);
    }

    private Bitmap frame(android.net.Uri uri, CancellationSignal token, int width, int height) {
        if (token.isCanceled() || Build.VERSION.SDK_INT < 27) return null;
        MediaMetadataRetriever reader = new MediaMetadataRetriever();
        try {
            reader.setDataSource(context, uri);
            return reader.getScaledFrameAtTime(-1, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, width, height);
        } catch (RuntimeException ignored) {
            return null;
        } finally {
            try { reader.release(); } catch (IOException | RuntimeException ignored) { }
        }
    }

    // Only visible Mosaic cells request these. Never look for movie posters in a personal album.
    void mosaic(MovieEntry item, Consumer<Bitmap> ready) {
        memories.load(item,generation,ready);
    }

    private static Bitmap sidecar(File movie) {
        String name = movie.getName();
        int dot = name.lastIndexOf('.');
        if (dot <= 0) return null;
        String stem = name.substring(0, dot);
        for (String candidate : new String[]{stem + ".jpg", stem + ".png", stem + ".jpeg", "poster.jpg"}) {
            File file = new File(movie.getParentFile(), candidate);
            if (!Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS) || !file.canRead()) continue;
            Bitmap image = platformPhoto(file, 800);
            if (image != null) return image;
        }
        return null;
    }

    void fullSize(MovieEntry entry, Consumer<Bitmap> ready) {
        focusedPhoto(entry,DeviceProfile.lowMemory(context) ? 1280 : 1920,ready);
    }

    void focusedPhoto(MovieEntry entry, int limit, Consumer<Bitmap> ready) {
        CancellationSignal token = generation;
        int request = ++focus;
        main.postDelayed(() -> {
            if (request!=focus || token.isCanceled()) return;
            worker.execute(() -> {
                BooleanSupplier cancelled = () -> request != focus || token.isCanceled();
                if (cancelled.getAsBoolean()) return;
                Bitmap bitmap = photo(new File(entry.sourceFile.getPath()), limit, cancelled);
                main.post(() -> {
                    if (!token.isCanceled() && request == focus) ready.accept(bitmap);
                });
            });
        }, limit<1920 ? 110 : 0);
    }

    static Bitmap photo(File file, int limit, BooleanSupplier cancelled) {
        Bitmap result = platformPhoto(file, limit);
        if (result != null || cancelled.getAsBoolean()) return result;
        String name = file.getName().toLowerCase(Locale.ROOT);
        if (name.endsWith(".heic") || name.endsWith(".heif"))
            return HeicPhoto.decode(file, limit, cancelled);
        return null;
    }

    static Bitmap platformPhoto(File file, int limit) {
        try {
            if (Build.VERSION.SDK_INT >= 28) {
                return android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(file),
                        (decoder, info, source) -> {
                            Size size = info.getSize();
                            int longest = Math.max(size.getWidth(),size.getHeight());
                            if (longest > limit) decoder.setTargetSize(
                                    Math.max(1, (int)(size.getWidth() * (double)limit / longest)),
                                    Math.max(1, (int)(size.getHeight() * (double)limit / longest)));
                            decoder.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE);
                        });
            }
        } catch (IOException | RuntimeException unavailable) {
            // A file decoder may be missing on a TV. HEIC has a dedicated tile fallback.
            String lower = file.getName().toLowerCase(Locale.ROOT);
            if (lower.endsWith(".heic") || lower.endsWith(".heif")) return null;
        }
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getPath(), opts);
            if (opts.outWidth < 1 || opts.outHeight < 1) return null;
            opts.inJustDecodeBounds = false;
            opts.inSampleSize = 1;
            while (Math.max(opts.outWidth,opts.outHeight) / opts.inSampleSize > limit) opts.inSampleSize *= 2;
            return BitmapFactory.decodeFile(file.getPath(), opts);
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    void clear() {
        generation.cancel();
        generation = new CancellationSignal();
        main.removeCallbacksAndMessages(null);
        cache.evictAll();
    }

    void destroy() {
        clear();
        memories.destroy();
        worker.shutdownNow();
    }
}
