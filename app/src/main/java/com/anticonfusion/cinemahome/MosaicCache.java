package com.anticonfusion.cinemahome;

import android.graphics.Bitmap;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.os.OperationCanceledException;
import android.util.LruCache;

import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Private, RAM-only data for one mount. Cache reads and writes happen on the main
 * thread. Moving to another grid cancels outstanding work without dropping warm tiles. */
final class MosaicCache {
    interface Decoder { Bitmap decode(File file, CancellationSignal token); }

    private static final int MIB = 1024*1024;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService workers = Executors.newFixedThreadPool(2);
    private final Decoder decoder;
    private final Consumer<MovieEntry> missing;
    private final LruCache<String,List<MovieEntry>> listings =
            new LruCache<String,List<MovieEntry>>(8192) {
                @Override protected int sizeOf(String key,List<MovieEntry> entries) {
                    return Math.max(64,entries.size());
                }
            };
    private final LruCache<String,List<File>> covers = new LruCache<>(128);
    private final LruCache<String,Bitmap> photos = new LruCache<String,Bitmap>(
            (int)Math.min(20L*MIB,Runtime.getRuntime().maxMemory()/10)) {
        @Override protected int sizeOf(String key,Bitmap image) {
            return image.getAllocationByteCount();
        }
    };
    private int epoch;

    MosaicCache(Decoder decoder,Consumer<MovieEntry> missing) {
        this.decoder=decoder;
        this.missing=missing;
    }

    private String key(MovieEntry album) {
        return album==null ? "" : album.sourceFile.getPath();
    }

    List<MovieEntry> listing(MovieEntry album) { return listings.get(key(album)); }

    void remember(MovieEntry album,List<MovieEntry> entries) {
        // Empty is commonly a transient state while MediaProvider indexes the HDD.
        if (entries.isEmpty()) listings.remove(key(album));
        else if (entries.size()<=listings.maxSize()) listings.put(key(album),entries);
    }

    void invalidate(MovieEntry album) {
        listings.remove(key(album));
        List<File> picks=covers.get(key(album));
        if (picks!=null && picks.size()<3) covers.remove(key(album));
    }

    void load(MovieEntry item,CancellationSignal token,Consumer<Bitmap> ready) {
        String path=key(item);
        if (token.isCanceled() || !MovieIndex.memoryPath(path)) return;
        Load load=new Load(item,token,ready);
        if (item.kind!=MovieEntry.Kind.ALBUM) load.start(Collections.singletonList(new File(path)));
        else {
            List<File> cached=covers.get(path);
            if (cached!=null) load.start(cached);
            else workers.execute(() -> {
                if (token.isCanceled()) return;
                File dir=new File(path);
                try {
                    if (!dir.equals(dir.getCanonicalFile())) return;
                    // Keep spare candidates so an unreadable file doesn't leave a hole.
                    List<File> files=MovieLibrary.coverFiles(dir,token,9);
                    main.post(() -> {
                        if (!load.valid()) return;
                        if (!files.isEmpty()) covers.put(path,files);
                        load.start(files);
                    });
                } catch (IOException | SecurityException | OperationCanceledException ignored) {
                    // Never scan an unverified folder or follow a removed drive.
                }
            });
        }
    }

    private final class Load {
        final MovieEntry item;
        final CancellationSignal token;
        final Consumer<Bitmap> ready;
        final int generation=epoch;
        final List<File> usable=new java.util.ArrayList<>(3);
        List<File> files;
        int next,shown;

        Load(MovieEntry item,CancellationSignal token,Consumer<Bitmap> ready) {
            this.item=item;
            this.token=token;
            this.ready=ready;
        }

        boolean valid() { return !token.isCanceled() && generation==epoch; }

        void start(List<File> files) {
            this.files=files;
            advance();
        }

        // On a cache hit the caller gets the image before the first layout pass.
        // On a miss only one decode per tile queues at a time, so all six make progress.
        void advance() {
            while (valid() && next<files.size() && shown<3) {
                File file=files.get(next++);
                Bitmap cached=photos.get(file.getPath());
                if (cached==null) {
                    workers.execute(() -> decode(file));
                    return;
                }
                shown++;
                usable.add(file);
                ready.accept(cached);
            }
            if (valid() && item.kind==MovieEntry.Kind.ALBUM) {
                // Remember successful picks, not a broken first candidate that would
                // block even a completely warm collage on every visit.
                if (shown>0) covers.put(key(item),usable);
                else covers.remove(key(item));
                if (shown==0) missing.accept(item);
            }
        }

        void decode(File file) {
            if (token.isCanceled()) return;
            Bitmap result=null;
            try {
                if (MovieIndex.memoryPath(file.getPath()) && file.equals(file.getCanonicalFile()))
                    result=decoder.decode(file,token);
            } catch (IOException | RuntimeException ignored) { /* Try another candidate. */ }
            Bitmap bitmap=result;
            main.post(() -> {
                if (!valid()) return;
                if (bitmap!=null) {
                    photos.put(file.getPath(),bitmap);
                    shown++;
                    usable.add(file);
                    ready.accept(bitmap);
                }
                advance();
            });
        }
    }

    void trim() {
        listings.evictAll();
        photos.evictAll();
        covers.evictAll();
    }

    void reset() {
        ++epoch;
        trim();
        main.removeCallbacksAndMessages(null);
    }

    void destroy() {
        reset();
        workers.shutdownNow();
    }
}
