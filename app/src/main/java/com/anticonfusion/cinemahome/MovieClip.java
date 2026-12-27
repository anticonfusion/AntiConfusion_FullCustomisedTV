package com.anticonfusion.cinemahome;

import android.content.ContentResolver;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.view.Surface;
import android.view.TextureView;
import java.io.IOException;

/** One silent USB movie excerpt. The drawer covers the texture until onFirstFrame. */
final class MovieClip implements TextureView.SurfaceTextureListener {
    interface Listener {
        void onDuration(MovieEntry entry, long durationMs);
        void onFirstFrame(MovieEntry entry);
        void onEnd(MovieEntry entry);
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ContentResolver resolver;
    private final boolean memories;
    private TextureView texture;
    private Listener listener;
    private Handler worker;
    private volatile Preview current;

    MovieClip(TextureView texture, Listener listener) {
        this(texture, listener, false);
    }

    MovieClip(TextureView texture, Listener listener, boolean memories) {
        this.memories = memories;
        this.texture = texture;
        this.listener = listener;
        resolver = texture.getContext().getApplicationContext().getContentResolver();
        texture.setSurfaceTextureListener(this);
    }

    void select(MovieEntry entry) {
        stop();
        if (texture == null || entry == null || entry.kind != MovieEntry.Kind.VIDEO
                || entry.sourceFile == null || !"file".equals(entry.sourceFile.getScheme())
                || !(memories ? MovieIndex.memoryClipAllowed(entry.sourceFile.getPath())
                              : MovieIndex.clipAllowed(entry.sourceFile.getPath()))) return;
        Preview preview = new Preview(entry);
        current = preview;
        main.postDelayed(() -> {
            if (current != preview) return;
            preview.ready = true;
            begin();
        }, 480);
    }

    private void begin() {
        Preview preview = current;
        if (preview == null || !preview.ready || !texture.isAvailable()) return;
        preview.ready = false;
        if (worker == null) {
            HandlerThread thread = new HandlerThread("MovieClip");
            thread.start();
            worker = new Handler(thread.getLooper());
        }
        try {
            Surface surface = new Surface(texture.getSurfaceTexture());
            worker.post(() -> preview.open(surface));
        } catch (RuntimeException unavailable) {
            end(preview);
        }
    }

    void stop() {
        Preview old = current;
        current = null;
        main.removeCallbacksAndMessages(null);
        if (old != null && worker != null) worker.post(old::release);
    }

    void destroy() {
        stop();
        if (texture != null) texture.setSurfaceTextureListener(null);
        texture = null;
        listener = null;
        if (worker != null) worker.getLooper().quitSafely();
    }

    private void end(Preview preview) {
        if (current != preview) return;
        stop();
        listener.onEnd(preview.entry);
    }

    @Override public void onSurfaceTextureAvailable(SurfaceTexture surface, int w, int h) { begin(); }

    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) {
        if (current != null) end(current);
        return true;
    }

    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture surface, int w, int h) {
        if (current != null) current.crop();
    }

    @Override public void onSurfaceTextureUpdated(SurfaceTexture surface) {
        Preview preview = current;
        if (preview != null && preview.framesNeeded > 0 && --preview.framesNeeded == 0) {
            listener.onFirstFrame(preview.entry);
        }
    }

    private final class Preview {
        final MovieEntry entry;
        boolean ready;
        int width, height, framesNeeded;
        // Player and its callbacks are confined to the decoder thread.
        MediaPlayer player;
        final Runnable timeout = this::finish;

        Preview(MovieEntry entry) { this.entry = entry; }

        void crop() {
            int w = texture.getWidth(), h = texture.getHeight();
            if (width <= 0 || height <= 0 || w <= 0 || h <= 0) return;
            float ratio = ((float) width / height) * h / w;
            Matrix matrix = new Matrix();
            // Fit portrait recordings in full. Iris uses a crop behind the movie mask.
            if (memories) matrix.setScale(Math.min(1f, ratio), Math.min(1f, 1f / ratio), w/2f, h/2f);
            else matrix.setScale(Math.max(1f, ratio), Math.max(1f, 1f / ratio), w / 2f, h / 2f);
            texture.setTransform(matrix);
        }

        void size(int w, int h) {
            main.post(() -> {
                if (current != this || w <= 0 || h <= 0) return;
                width = w;
                height = h;
                crop();
            });
        }

        ParcelFileDescriptor source() throws IOException {
            if (memories) {
                java.io.File file = new java.io.File(entry.sourceFile.getPath());
                if (!file.equals(file.getCanonicalFile())) throw new IOException();
                return resolver.openFileDescriptor(entry.sourceFile, "r");
            }
            Uri uri = entry.uri;
            if (uri != null && "content".equals(uri.getScheme()) && "media".equals(uri.getAuthority())) {
                try {
                    ParcelFileDescriptor fd = resolver.openFileDescriptor(uri, "r");
                    if (fd != null) return fd;
                } catch (IOException | RuntimeException ignored) { /* Try the indexed USB path. */ }
            }
            return resolver.openFileDescriptor(entry.sourceFile, "r");
        }

        void open(Surface surface) {
            try {
                if (current != this) return;
                if (!surface.isValid()) throw new IOException();
                player = new MediaPlayer();
                player.setOnErrorListener((p, what, extra) -> { finish(); return true; });
                player.setOnCompletionListener(p -> finish());
                player.setOnVideoSizeChangedListener((p, w, h) -> size(w, h));
                player.setOnPreparedListener(this::prepared);
                player.setOnSeekCompleteListener(this::play);
                try (ParcelFileDescriptor fd = source()) {
                    if (current != this) return;
                    if (fd == null) throw new IOException();
                    player.setDataSource(fd.getFileDescriptor());
                }
                player.setSurface(surface);
                player.prepareAsync();
                worker.postDelayed(timeout, 8000);
            } catch (IOException | RuntimeException unavailable) {
                finish();
            } finally {
                surface.release();
            }
        }

        void prepared(MediaPlayer p) {
            if (current != this || player != p) return;
            try {
                long duration = p.getDuration();
                if (duration > 0) main.post(() -> {
                    if (current == this) listener.onDuration(entry, duration);
                });
                size(p.getVideoWidth(), p.getVideoHeight());
                p.setVolume(0f, 0f);
                long position = MovieIndex.clipStart(duration);
                if (memories && position <= 0) { play(p); return; }
                if (position < 0) { finish(); return; }
                p.seekTo(position, MediaPlayer.SEEK_PREVIOUS_SYNC);
            } catch (RuntimeException unavailable) {
                finish();
            }
        }

        void play(MediaPlayer p) {
            if (current != this || player != p) return;
            try {
                p.start();
                // Leave any pending frame from before seeking underneath the poster.
                main.post(() -> { if (current == this) framesNeeded = 2; });
                worker.removeCallbacks(timeout);
                worker.postDelayed(timeout, MovieIndex.CLIP_MS);
            } catch (RuntimeException unavailable) {
                finish();
            }
        }

        void finish() {
            release();
            main.post(() -> end(this));
        }

        void release() {
            worker.removeCallbacks(timeout);
            MediaPlayer old = player;
            player = null;
            if (old != null) {
                try { old.release(); } catch (RuntimeException ignored) { }
            }
        }
    }
}
