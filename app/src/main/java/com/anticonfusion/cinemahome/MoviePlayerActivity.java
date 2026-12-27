package com.anticonfusion.cinemahome;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.SurfaceTexture;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.view.Surface;
import android.view.TextureView;

import java.io.FileDescriptor;
import java.io.IOException;
import java.io.PrintWriter;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.MediaController;
import android.widget.Toast;

/** Only launched by the drawer. Never hand a drive URI to an external app. */
public final class MoviePlayerActivity extends Activity implements TextureView.SurfaceTextureListener,
        MediaController.MediaPlayerControl {
    static final String STORE = "usb_movies";
    private FrameLayout frame;
    private TextureView video;
    private MediaPlayer player;
    private AudioManager audio;
    private AudioFocusRequest focus;
    private final AudioAttributes attributes = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build();
    private int videoWidth, videoHeight, duration, position = -1;
    private boolean resumed, hasFocus, interrupted;
    private long frames;
    private MediaController controls;
    private SharedPreferences history;
    private String id;
    private boolean prepared, ended, autoStart = true;
    private final BroadcastReceiver eject = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (intent.getData() == null) return;
            String path = intent.getData().getPath();
            String file = getIntent().getStringExtra("source");
            if (path != null && file != null && file.startsWith(path + "/")) finish();
        }
    };

    @Override protected void onCreate(Bundle savedState) {
        super.onCreate(savedState);
        if (getIntent().getBooleanExtra("private",false)) {
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        }
        id = getIntent().getStringExtra("id");
        history = getSharedPreferences(STORE, MODE_PRIVATE);
        frame = new FrameLayout(this);
        video = new TextureView(this);
        video.setOpaque(false);
        frame.addView(video, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        frame.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> fitVideo());
        setContentView(frame);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION);
        // Android gives the floating controller its own focused window. Keep D-pad
        // transport keys working there too, even when the timeline is paused.
        controls = new MediaController(this) {
            @Override public boolean dispatchKeyEvent(KeyEvent event) {
                return handleTransport(event) || super.dispatchKeyEvent(event);
            }
        };
        controls.setAnchorView(frame);
        controls.setMediaPlayer(this);
        controls.setEnabled(false);
        audio = getSystemService(AudioManager.class);
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attributes).setOnAudioFocusChangeListener(this::focusChanged).build();
        video.setOnClickListener(v -> {
            if (controls.isShowing()) controls.hide(); else if (prepared) controls.show();
        });
        video.setSurfaceTextureListener(this);
        IntentFilter filter = new IntentFilter(Intent.ACTION_MEDIA_EJECT);
        filter.addAction(Intent.ACTION_MEDIA_UNMOUNTED);
        filter.addAction(Intent.ACTION_MEDIA_REMOVED);
        filter.addAction(Intent.ACTION_MEDIA_BAD_REMOVAL);
        filter.addDataScheme("file");
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(eject, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(eject, filter);
    }

    private void fitVideo() {
        int[] size = MovieIndex.fit(frame.getWidth(), frame.getHeight(), videoWidth, videoHeight);
        if (size == null) return;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) video.getLayoutParams();
        if (lp.width == size[0] && lp.height == size[1]) return;
        lp.width = size[0];
        lp.height = size[1];
        video.setLayoutParams(lp);
    }

    @Override public void onSurfaceTextureAvailable(SurfaceTexture texture, int width, int height) {
        if (player != null || isFinishing()) return;
        frames = 0;
        try {
            MediaPlayer current = new MediaPlayer();
            player = current;
            current.setAudioAttributes(attributes);
            current.setOnErrorListener((p,what,extra) -> {
                if (p == player) fail();
                return true;
            });
            current.setOnCompletionListener(p -> {
                if (p != player || isFinishing()) return;
                ended = true;
                history.edit().remove(id).apply();
                finish();
            });
            current.setOnVideoSizeChangedListener((p,w,h) -> {
                if (p == player && w > 0 && h > 0) {
                    videoWidth = w;
                    videoHeight = h;
                    fitVideo();
                }
            });
            current.setOnPreparedListener(p -> {
                if (p != player || isFinishing()) return;
                prepared = true;
                duration = p.getDuration();
                videoWidth = p.getVideoWidth();
                videoHeight = p.getVideoHeight();
                fitVideo();
                controls.setEnabled(true);
                if (position < 0) position = MovieIndex.resume(history.getInt(id, 0), duration);
                if (position > 0) p.seekTo(position, MediaPlayer.SEEK_CLOSEST);
                playIfReady();
            });
            // Bind the decoder to the same graphics path as the working muted preview.
            Uri uri = Uri.parse(getIntent().getStringExtra("uri"));
            try (ParcelFileDescriptor fd = getContentResolver().openFileDescriptor(uri, "r")) {
                if (fd == null) throw new IOException();
                current.setDataSource(fd.getFileDescriptor());
            }
            Surface output = new Surface(texture);
            try { current.setSurface(output); } finally { output.release(); }
            current.prepareAsync();
        } catch (IOException | RuntimeException error) {
            fail();
        }
    }

    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture texture, int w, int h) {}
    @Override public void onSurfaceTextureUpdated(SurfaceTexture texture) { frames++; }
    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture texture) {
        rememberPosition();
        releasePlayer();
        return true;
    }

    // ADB diagnostics expose frame delivery, never the filename or pixels.
    @Override public void dump(String prefix, FileDescriptor fd, PrintWriter out, String[] args) {
        super.dump(prefix, fd, out, args);
        if (video != null) out.println(prefix + "MovieTexture frames=" + frames + " playing=" + isPlaying()
                + " ms=" + getCurrentPosition() + "/" + duration + " source=" + videoWidth + "x" + videoHeight
                + " view=" + video.getWidth() + "x" + video.getHeight() + " visible=" + video.isShown());
    }

    private void rememberPosition() {
        if (!prepared || ended) return;
        position = getCurrentPosition();
        int saved = MovieIndex.resume(position, duration);
        if (saved == 0) history.edit().remove(id).apply();
        else history.edit().putInt(id, saved).apply();
    }

    private void releasePlayer() {
        prepared = false;
        controls.hide();
        controls.setEnabled(false);
        video.setKeepScreenOn(false);
        if (player != null) {
            MediaPlayer old = player;
            player = null;
            old.release();
        }
        abandonFocus();
    }

    private void abandonFocus() {
        if (hasFocus) audio.abandonAudioFocusRequest(focus);
        hasFocus = interrupted = false;
    }

    private void focusChanged(int change) {
        if (!hasFocus || player == null || !prepared) return;
        if (change == AudioManager.AUDIOFOCUS_GAIN) {
            interrupted = false;
            player.setVolume(1f,1f);
            playIfReady();
        } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
            player.setVolume(.2f,.2f);
        } else {
            interrupted = true;
            suspendPlayback();
            if (change == AudioManager.AUDIOFOCUS_LOSS) {
                autoStart = false;
                abandonFocus();
            }
        }
    }

    private void playIfReady() {
        if (!prepared || !resumed || !autoStart || interrupted || isFinishing() || ended) return;
        if (!hasFocus) {
            hasFocus = audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
            if (!hasFocus) return;
            player.setVolume(1f,1f);
        }
        if (!isPlaying()) player.start();
        video.setKeepScreenOn(true);
    }

    private void suspendPlayback() {
        if (isPlaying()) player.pause();
        video.setKeepScreenOn(false);
    }

    @Override public void start() { autoStart = true; playIfReady(); }
    @Override public void pause() { autoStart = false; suspendPlayback(); }
    @Override public boolean isPlaying() { return prepared && player.isPlaying(); }
    @Override public int getDuration() { return prepared ? duration : -1; }
    @Override public int getCurrentPosition() { return prepared ? player.getCurrentPosition() : Math.max(0, position); }
    @Override public void seekTo(int target) {
        if (prepared) player.seekTo(MovieIndex.seekTarget(target, 0, duration), MediaPlayer.SEEK_CLOSEST);
    }
    @Override public boolean canPause() { return true; }
    @Override public boolean canSeekForward() { return duration > 0; }
    @Override public boolean canSeekBackward() { return duration > 0; }
    @Override public int getBufferPercentage() { return 100; }
    @Override public int getAudioSessionId() { return prepared ? player.getAudioSessionId() : 0; }

    private void fail() {
        if (isFinishing()) return;
        releasePlayer();
        Toast.makeText(this, R.string.movie_unplayable, Toast.LENGTH_LONG).show();
        finish();
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        playIfReady();
    }

    @Override protected void onPause() {
        resumed = false;
        rememberPosition();
        suspendPlayback();
        abandonFocus();
        controls.hide();
        super.onPause();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        return handleTransport(event) || super.dispatchKeyEvent(event);
    }

    private boolean handleTransport(KeyEvent event) {
        int key = event.getKeyCode();
        if (key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER
                || key == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || key == KeyEvent.KEYCODE_DPAD_LEFT
                || key == KeyEvent.KEYCODE_DPAD_RIGHT) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && prepared) {
                if (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    seekTo(MovieIndex.seekTarget(getCurrentPosition(),
                            key == KeyEvent.KEYCODE_DPAD_LEFT ? -10000 : 10000, duration));
                } else if (event.getRepeatCount() == 0) {
                    if (isPlaying()) pause(); else start();
                }
                controls.show(isPlaying() ? 2500 : 0);
            }
            return true;
        }
        return false;
    }

    @Override protected void onDestroy() {
        unregisterReceiver(eject);
        releasePlayer();
        super.onDestroy();
    }
}
