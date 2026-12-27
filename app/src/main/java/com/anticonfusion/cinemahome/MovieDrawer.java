package com.anticonfusion.cinemahome;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.graphics.drawable.ColorDrawable;
import android.os.*;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Home owns the drive listener. Iris and Mosaic share one focus window. */
final class MovieDrawer {
    static final int PERMISSION_REQUEST = 821;
    private static final String LAST = "last_selection";
    private static final String READ_VIDEO = Build.VERSION.SDK_INT >= 33
            ? Manifest.permission.READ_MEDIA_VIDEO : Manifest.permission.READ_EXTERNAL_STORAGE;
    private final Activity host;
    private final boolean animate;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final MovieArtwork artwork;
    private final SharedPreferences history;
    private final MovieRoute route = new MovieRoute();
    private MovieFolders folders;
    private boolean driveAttached;
    interface DriveChanged { void onChange(boolean available); }
    DriveChanged driveChanged;

    private void setDriveAttached(boolean available) {
        if (driveAttached == available) return;
        driveAttached = available;
        if (driveChanged != null) driveChanged.onChange(available);
    }
    private List<MovieEntry> movies = Collections.emptyList();
    private int index;
    private int irisColumn;
    private boolean started, observing, loading, permissionPending, openAfterGrant;
    private CancellationSignal scan;
    private Dialog dialog;
    private MovieIris iris;
    private MovieMosaic mosaic;
    private boolean resumed, focused, centerDown, longPress;
    private final Runnable showLongTitle = () -> {
        if (centerDown && iris != null && !showingPhoto() && !movies.isEmpty()) {
            longPress = true;
            iris.toggleTitle();
        }
    };
    private PhotoViewer fullPhoto;
    private final java.util.ArrayDeque<MovieEntry> albums = new java.util.ArrayDeque<>();
    private boolean memories;
    private String returnTo;
    private boolean waitingImages;
    private boolean wasPlaying;
    private boolean showingPhoto() {
        return fullPhoto != null && fullPhoto.getVisibility() == View.VISIBLE;
    }

    private final java.util.Set<String> requested = new java.util.HashSet<>();
    private final java.util.Set<String> pending = new java.util.HashSet<>();
    // An index request for a large folder can run for a while. Retry a blank tile
    // when MediaStore publishes files, without waiting for the entire tree or polling.
    private final java.util.Map<String,MovieEntry> blankCovers = new java.util.HashMap<>();
    private boolean watchingCovers, retryPosted;
    private final Runnable retryCovers = () -> {
        retryPosted=false;
        if (!started || !memories || mosaic==null || showingPhoto()) return;
        for (MovieEntry entry:new java.util.ArrayList<>(blankCovers.values())) {
            String path=entry.sourceFile.getPath();
            blankCovers.remove(path);
            if (pending.contains(path)) mosaic.refreshCover(entry);
        }
    };
    private final ContentObserver coverChanges=new ContentObserver(main) {
        @Override public void onChange(boolean selfChange) {
            if (!watchingCovers || blankCovers.isEmpty() || retryPosted) return;
            retryPosted=true;
            main.postDelayed(retryCovers,900);
        }
    };
    private int mount;
    private final Runnable rescan = this::refreshDrive;
    private final Runnable onMediaChanged = () -> {
        if (started && !memories && !loading) refreshDrive();
    };
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            String event = intent.getAction();
            if (!Intent.ACTION_MEDIA_MOUNTED.equals(event)) {
                reset();
            } else forgetDrive();
            route.reset();
            main.removeCallbacks(rescan);
            main.postDelayed(rescan, 400);
        }
    };
    private final ContentObserver changed = new ContentObserver(main) {
        @Override public void onChange(boolean selfChange) {
            if (!started) return;
            main.removeCallbacks(onMediaChanged);
            main.postDelayed(onMediaChanged, 1400);
        }
    };

    MovieDrawer(Activity host, boolean animate) {
        this.host = host;
        this.animate = animate;
        this.artwork = new MovieArtwork(host,this::missingCover);
        history = host.getSharedPreferences(MoviePlayerActivity.STORE, Context.MODE_PRIVATE);
    }

    private int dp(int n) { return Math.round(n * host.getResources().getDisplayMetrics().density); }

    void start() {
        started = true;
        IntentFilter media = new IntentFilter(Intent.ACTION_MEDIA_MOUNTED);
        media.addAction(Intent.ACTION_MEDIA_UNMOUNTED);
        media.addAction(Intent.ACTION_MEDIA_EJECT);
        media.addAction(Intent.ACTION_MEDIA_REMOVED);
        media.addAction(Intent.ACTION_MEDIA_BAD_REMOVAL);
        media.addDataScheme("file");
        if (Build.VERSION.SDK_INT >= 33) host.registerReceiver(receiver, media, Context.RECEIVER_NOT_EXPORTED);
        else host.registerReceiver(receiver, media);
        refreshDrive();
    }

    private void syncPreviews() {
        boolean active = focused && resumed && !wasPlaying && !showingPhoto();
        if (iris != null) iris.setActive(active && !memories && route.iris());
        if (mosaic != null) mosaic.setActive(active && memories);
    }

    void pause() {
        resumed = false;
        cancelCenter();
        syncPreviews();
    }

    void resume() {
        resumed = true;
        wasPlaying = false;
        syncPreviews();
        if (started && !memories && !permissionPending && hasAccess()
                && driveAttached && !observing) {
            refreshDrive();
        }
        if (openAfterGrant && started && hasAccess()) {
            openAfterGrant = false;
            open();
        } else if (dialog != null && !movies.isEmpty() && !showingPhoto()) {
            showSelection();
        }
    }

    private boolean waitingVideo;

    private boolean hasAccess() {
        return hasVideo() || (Build.VERSION.SDK_INT>=33 && host.checkSelfPermission(
                Manifest.permission.READ_MEDIA_IMAGES)==PackageManager.PERMISSION_GRANTED);
    }

    private boolean hasVideo() {
        return host.checkSelfPermission(READ_VIDEO) == PackageManager.PERMISSION_GRANTED || MovieLibrary.directAccess();
    }

    private void refreshDrive() {
        if (!started) return;
        if (!MovieLibrary.hasDrive(host)) {
            reset();
            return;
        }
        setDriveAttached(true);
        if (!hasAccess()) {
            route.reset();
            forgetDrive();
            clearMovies();
            return;
        }
        if (!observing && !memories) {
            try {
                host.getContentResolver().registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                        true, changed);
                observing = true;
            } catch (RuntimeException ignored) { /* Still scan on mount and Home. */ }
        }
        if (scan != null) scan.cancel();
        CancellationSignal token = new CancellationSignal();
        scan = token;
        loading = true;
        if (dialog != null && movies.isEmpty()) showSelection();
        Context app = host.getApplicationContext();
        boolean privateLibrary = memories;
        MovieEntry folder = albums.peekLast();
        worker.execute(() -> {
            List<MovieEntry> entries;
            try {
                entries = MovieLibrary.scan(app, token, folder, privateLibrary,
                        path -> main.post(() -> requestIndex(path,token,folder,privateLibrary)));
            } catch (OperationCanceledException canceled) {
                return;
            } catch (RuntimeException failed) {
                entries = Collections.emptyList();
            }
            List<MovieEntry> result = entries;
            MovieTree.Node tree = privateLibrary ? null : MovieTree.build(result);
            main.post(() -> {
                if (!started || token.isCanceled() || token != scan) return;
                loading = false;
                if (privateLibrary) {
                    String current = movies.isEmpty() ? returnTo : movies.get(index).id;
                    returnTo = null;
                    movies = result;
                    artwork.memories.remember(folder,result);
                    index = MovieIndex.locate(movies,current);
                } else {
                    if (!movies.isEmpty()) route.remember(movies.get(index).id);
                    route.update(tree);
                    usePlaylist();
                }
                if (dialog != null) {
                    showSelection();
                }
            });
        });
    }

    private void stopCoverUpdates() {
        if (watchingCovers) host.getContentResolver().unregisterContentObserver(coverChanges);
        watchingCovers=false;
        retryPosted=false;
        blankCovers.clear();
        main.removeCallbacks(retryCovers);
    }

    private void missingCover(MovieEntry album) {
        if (!started || !memories || mosaic==null || scan==null || album.kind!=MovieEntry.Kind.ALBUM) return;
        String path=album.sourceFile.getPath();
        // Only a visible, verified Memories descendant is eligible for a cover refresh.
        if (!MovieIndex.memoryPath(path) || !path.contains("/Memories/")) return;
        requestIndex(path,scan,album,true);
        if (!pending.contains(path)) return;
        blankCovers.put(path,album);
        if (watchingCovers) return;
        try {
            ContentResolver resolver=host.getContentResolver();
            resolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,true,coverChanges);
            watchingCovers=true;
            resolver.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,true,coverChanges);
        } catch (RuntimeException unavailable) {
            stopCoverUpdates(); // The scanner's completion callback still refreshes this cover.
        }
    }

    // The Sony may enumerate directories before FUSE exposes the files. Ask the system
    // media scanner to catch up, once per folder/connection. Never poll or scan the HDD root.
    private void requestIndex(String path, CancellationSignal token, MovieEntry folder, boolean personal) {
        if (!started || token.isCanceled() || pending.contains(path) || !requested.add(path)) return;
        pending.add(path);
        int mounted=mount;
        try {
            android.media.MediaScannerConnection.scanFile(host.getApplicationContext(),
                    new String[]{path}, null, (file, uri) -> main.post(() -> {
                        if (mounted!=mount) return;
                        pending.remove(path);
                        blankCovers.remove(path);
                        if (pending.isEmpty()) stopCoverUpdates();
                        if (personal) artwork.memories.invalidate(folder);
                        if (!started || personal!=memories) return;
                        if (!sameAlbum(folder,albums.peekLast())) {
                            if (personal && mosaic!=null) mosaic.refreshCover(folder);
                            return;
                        }
                        if (showingPhoto()) return;
                        if (!loading) refreshDrive();
                        else if (personal || token == scan) {
                            // If the first listing is still in flight, read the final directory once.
                            main.removeCallbacks(rescan);
                            main.postDelayed(rescan, 550);
                        }
                    }));
        } catch (RuntimeException failure) {
            pending.remove(path);
            requested.remove(path);
        }
    }

    private static boolean sameAlbum(MovieEntry a, MovieEntry b) {
        return a == b || (a != null && b != null && a.id.equals(b.id));
    }

    private void usePlaylist() {
        movies=route.playlist();
        index=movies.isEmpty()?0:MovieIndex.locate(movies,route.last(history.getString(LAST,"")));
        irisColumn=index%MovieIndex.IRIS_COLUMNS;
    }

    boolean open() {
        if (!started || !driveAttached || host.isFinishing()) return false;
        // A press can arrive before the eject broadcast. Never open a stale row.
        if (!MovieLibrary.hasDrive(host)) { reset(); return false; }
        if (dialog != null || permissionPending) return true;
        if (!hasAccess()) {
            permissionPending = true;
            host.requestPermissions(DeviceProfile.media(), PERMISSION_REQUEST);
            return true;
        }
        route.chooser(MovieRoute.MOVIES);
        usePlaylist();
        buildDialog();
        showSelection();
        dialog.show();
        return true;
    }

    void permissionResult() {
        if (waitingVideo) {
            waitingVideo=false;
            if (dialog != null && hasVideo()) {
                openFolder(MovieRoute.MOVIES);
                refreshDrive();
            } else Toast.makeText(host,R.string.movie_denied,Toast.LENGTH_LONG).show();
            return;
        }
        if (waitingImages) {
            waitingImages = false;
            if (dialog != null && Build.VERSION.SDK_INT >= 33
                    && host.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED) {
                changeSection(true,null);
            } else Toast.makeText(host,R.string.movie_denied,Toast.LENGTH_LONG).show();
            return;
        }
        permissionPending = false;
        if (hasAccess()) {
            openAfterGrant = true;
            if (started) refreshDrive();
        } else {
            Toast.makeText(host, R.string.movie_denied, Toast.LENGTH_LONG).show();
        }
    }

    private void buildDialog() {
        Dialog window = new Dialog(host, android.R.style.Theme_Material_NoActionBar_Fullscreen) {
            @Override public void onWindowFocusChanged(boolean hasFocus) {
                super.onWindowFocusChanged(hasFocus);
                if (dialog != this) return;
                focused = hasFocus;
                if (!hasFocus) cancelCenter();
                syncPreviews();
            }
        };
        dialog = window;
        Window w = window.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(0xff070b13));
        w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        FrameLayout pages = new FrameLayout(host);
        folders = new MovieFolders(host,artwork,this::back,this::openFolder);
        pages.addView(folders,-1,-1);
        iris = new MovieIris(host,animate,artwork,this::back,this::activate);
        pages.addView(iris,-1,-1);
        mosaic = new MovieMosaic(host,artwork,this::back,this::activate,slot -> select(slot,0));
        mosaic.setVisibility(View.GONE);
        pages.addView(mosaic,-1,-1);
        fullPhoto = new PhotoViewer(host);
        pages.addView(fullPhoto,-1,-1);
        window.setContentView(pages);
        w.setLayout(-1,-1);
        window.setOnKeyListener((d, code, e) -> key(code,e));
        window.setOnCancelListener(d -> close());
        if (animate) {
            pages.setAlpha(0f);
            pages.setTranslationY(dp(26));
            pages.animate().alpha(1f).translationY(0f).setDuration(235).start();
        }
    }

    private void openFolder(int slot) {
        if (dialog==null || memories || route.iris() || slot<0 || slot>=route.size()) return;
        cancelCenter();
        route.selected=slot;
        if (route.choosing() && slot==MovieRoute.MEMORIES) {
            if (Build.VERSION.SDK_INT>=33 && !MovieLibrary.directAccess() && host.checkSelfPermission(
                    Manifest.permission.READ_MEDIA_IMAGES)!=PackageManager.PERMISSION_GRANTED) {
                waitingImages=true;
                host.requestPermissions(new String[]{Manifest.permission.READ_MEDIA_IMAGES},PERMISSION_REQUEST);
            } else changeSection(true,null);
            return;
        }
        if (route.choosing() && !hasVideo()) {
            waitingVideo=true;
            host.requestPermissions(new String[]{READ_VIDEO},PERMISSION_REQUEST);
            return;
        }
        route.open();
        usePlaylist();
        showSelection();
    }

    private void changeSection(boolean privateSection, String focusId) {
        if (dialog == null) return;
        cancelCenter();
        remember();
        if (privateSection) dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        clearMovies();
        memories = privateSection;
        returnTo = focusId;
        if (privateSection && hasAccess()) {
            List<MovieEntry> cached=artwork.memories.listing(albums.peekLast());
            if (cached!=null) {
                scan=new CancellationSignal();
                movies=cached;
                index=MovieIndex.locate(cached,focusId);
                returnTo=null;
                showSelection();
                return;
            }
        }
        if (!privateSection) {
            albums.clear();
            route.chooser(MovieRoute.MEMORIES);
            usePlaylist();
        }
        showSelection();
        if (!privateSection) dialog.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        refreshDrive();
    }

    private void back() {
        cancelCenter();
        if (!memories) {
            if (route.iris() && (iris.shrink() || iris.hideTitle())) return;
            if (route.choosing()) { close(); return; }
            remember();
            route.back();
            usePlaylist();
            showSelection();
            return;
        }
        if (showingPhoto()) {
            fullPhoto.clear();
            showSelection();
        } else if (!albums.isEmpty()) {
            MovieEntry previous = albums.removeLast();
            changeSection(true,previous.id);
        } else changeSection(false,null);
    }

    private void viewPhoto() {
        if (movies.isEmpty()) return;
        MovieEntry item = movies.get(index);
        fullPhoto.open(item);
        syncPreviews();
        artwork.fullSize(item, image -> {
            if (!showingPhoto() || movies.isEmpty() || movies.get(index) != item) return;
            if (image == null) {
                back();
                Toast.makeText(host,R.string.photo_unavailable,Toast.LENGTH_SHORT).show();
            } else fullPhoto.display(image);
        });
    }

    private void cancelCenter() {
        main.removeCallbacks(showLongTitle);
        centerDown = longPress = false;
    }

    private void select(int next,int direction) {
        cancelCenter();
        index = next;
        if (!memories) irisColumn=index%MovieIndex.IRIS_COLUMNS;
        showSelection(direction);
    }

    private void moveIrisRow(boolean down) {
        if (iris.overlayOpen()) return;
        int column=irisColumn;
        int next=MovieIndex.nextRow(index,column,movies.size(),down);
        if (next!=index) {
            select(next,down?1:-1);
            irisColumn=column;
        }
    }

    private boolean gridKey(int key,KeyEvent event) {
        int cols=memories?mosaic.columns():route.columns();
        int count=memories?movies.size():route.size();
        int current=memories?index:route.selected;
        int page=memories?MovieMosaic.PAGE:MovieRoute.PAGE;
        int next;
        switch (key) {
            case KeyEvent.KEYCODE_DPAD_LEFT: next=current-1; break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: next=current+1; break;
            case KeyEvent.KEYCODE_PAGE_UP: case KeyEvent.KEYCODE_CHANNEL_DOWN:
                next=Math.max(0,current-page);
                break;
            case KeyEvent.KEYCODE_PAGE_DOWN: case KeyEvent.KEYCODE_CHANNEL_UP:
                next=Math.min(count-1,current+page);
                break;
            case KeyEvent.KEYCODE_DPAD_UP:
                if (!memories && route.choosing()) {
                    if (event.getAction()==KeyEvent.ACTION_DOWN && event.getRepeatCount()==0) back();
                    return true;
                }
                if (count==0 || current<cols) return true;
                next=current-cols;
                break;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (count==0 || (current/cols+1)*cols>=count) return true;
                next=Math.min(current+cols,count-1);
                break;
            default: return false;
        }
        if (event.getAction()==KeyEvent.ACTION_DOWN && next>=0 && next<count && next!=current) {
            if (memories) select(next,0);
            else {
                cancelCenter();
                route.selected=next;
                showSelection();
            }
        }
        return true;
    }

    private boolean key(int key, KeyEvent event) {
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        boolean irisOpen=!memories && route.iris();
        if (showingPhoto() && fullPhoto.key(key,event)) {
            cancelCenter();
            return true;
        }
        if (!irisOpen && !showingPhoto() && gridKey(key,event)) return true;
        switch (key) {
            case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_ESCAPE:
                if (down && event.getRepeatCount() == 0) back();
                return true;
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN:
                // Grid and full-screen photo controls are handled above.
                if (irisOpen && down) moveIrisRow(key==KeyEvent.KEYCODE_DPAD_DOWN);
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_CHANNEL_DOWN: case KeyEvent.KEYCODE_CHANNEL_UP:
            case KeyEvent.KEYCODE_PAGE_DOWN: case KeyEvent.KEYCODE_PAGE_UP:
                if (down && movies.size() > 1) {
                    boolean right = key == KeyEvent.KEYCODE_DPAD_RIGHT
                            || key == KeyEvent.KEYCODE_CHANNEL_UP || key == KeyEvent.KEYCODE_PAGE_DOWN;
                    boolean page = key != KeyEvent.KEYCODE_DPAD_LEFT && key != KeyEvent.KEYCODE_DPAD_RIGHT;
                    if (showingPhoto()) {
                        if (event.getRepeatCount() != 0) return true;
                        int old = index;
                        do {
                            index = Math.floorMod(index + (right ? 1 : -1),movies.size());
                        } while (index != old && movies.get(index).kind != MovieEntry.Kind.PHOTO);
                        if (old != index) {
                            viewPhoto();
                        }
                        return true;
                    }
                    int step=right?1:-1;
                    int next=page?Math.max(0,Math.min(movies.size()-1,index+step*MovieIndex.IRIS_PAGE))
                            :Math.floorMod(index+step,movies.size());
                    if (next!=index) select(next,step);
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                if (down && event.getRepeatCount()==0) {
                    centerDown=true;
                    longPress=false;
                    if (irisOpen) main.postDelayed(showLongTitle,550);
                } else if (event.getAction()==KeyEvent.ACTION_UP && centerDown) {
                    boolean play=!longPress && !event.isCanceled();
                    cancelCenter();
                    if (play && (!irisOpen || !iris.hideTitle())) activate();
                }
                return true;
            case KeyEvent.KEYCODE_INFO:
                if (down && event.getRepeatCount()==0 && irisOpen) iris.toggleTitle();
                return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                if (down && event.getRepeatCount()==0 && irisOpen) iris.toggleFull();
                return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY:
                if (down && event.getRepeatCount()==0) activate();
                return true;
            default: return false;
        }
    }

    private void showSelection() { showSelection(0); }

    private void showSelection(int direction) {
        if (iris == null) return;
        boolean searching = loading || pending.stream().anyMatch(p -> memories
                ? (albums.isEmpty() ? p.endsWith("/Memories") : p.equals(albums.peekLast().sourceFile.getPath()))
                : p.endsWith("/Movies"));
        boolean irisOpen=!memories && route.iris();
        boolean grid=!memories && !irisOpen;
        if (!irisOpen && iris.getVisibility()==View.VISIBLE) iris.clear();
        if (!grid && folders.getVisibility()==View.VISIBLE) folders.clear();
        folders.setVisibility(grid ? View.VISIBLE : View.GONE);
        iris.setVisibility(irisOpen ? View.VISIBLE : View.GONE);
        mosaic.setVisibility(memories ? View.VISIBLE : View.GONE);
        syncPreviews();
        if (memories) mosaic.show(movies,index,albums.peekLast(),searching);
        else if (grid) folders.show(route);
        else iris.show(movies,index,route,searching,direction,
                    slot -> select(slot,Integer.compare(slot,index)));
    }

    private void remember() {
        if (movies.isEmpty()) return;
        if (memories) returnTo = movies.get(index).id;
        else {
            route.remember(movies.get(index).id);
            if (movies.get(index).kind==MovieEntry.Kind.VIDEO)
                history.edit().putString(LAST,movies.get(index).id).apply();
        }
    }

    private void activate() {
        if (!memories && !route.iris()) { openFolder(route.selected); return; }
        if (movies.isEmpty()) {
            if (!loading) {
                requested.clear();
                refreshDrive();
            }
            return;
        }
        MovieEntry movie = movies.get(index);
        if (movie.kind == MovieEntry.Kind.MOVIE_FOLDER) {
            route.openIrisFolder(index);
            usePlaylist();
            showSelection();
            return;
        }
        remember();
        if (movie.kind == MovieEntry.Kind.ALBUM) {
            albums.addLast(movie);
            changeSection(true, null);
            return;
        }
        if (movie.kind == MovieEntry.Kind.PHOTO) {
            if (showingPhoto()) back(); else viewPhoto();
            return;
        }
        wasPlaying = true;
        syncPreviews();
        host.startActivity(new Intent(host,MoviePlayerActivity.class)
                .putExtra("private",memories)
                .putExtra("id",movie.id).putExtra("uri",movie.uri.toString())
                .putExtra("source",movie.sourceFile.getPath()));
    }

    void close() {
        if (dialog == null) return;
        cancelCenter();
        remember();
        focused = false;
        Dialog closing=dialog;
        dialog=null;
        folders.clear();
        folders=null;
        iris.release();
        iris=null;
        mosaic.release();
        mosaic=null;
        closing.dismiss();
        fullPhoto.clear();
        fullPhoto = null;
        route.chooser(MovieRoute.MOVIES);
        if (memories) {
            albums.clear();
            memories = false;
            returnTo = null;
            clearMovies();
            if (started) refreshDrive();
        } else usePlaylist();
    }

    private void clearMovies() {
        stopCoverUpdates();
        if (folders != null) folders.clear();
        if (iris != null) iris.clear();
        if (mosaic != null) mosaic.clear();
        cancelCenter();
        if (scan != null) scan.cancel();
        scan = null;
        movies = Collections.emptyList();
        loading = false;
        artwork.clear();
        if (observing) host.getContentResolver().unregisterContentObserver(changed);
        observing = false;
    }

    void trimMemory() { artwork.memories.trim(); artwork.clearFolderFrames(); }

    private void forgetDrive() {
        stopCoverUpdates();
        ++mount;
        requested.clear();
        pending.clear();
        artwork.memories.reset();
        artwork.clearFolderFrames();
    }

    private void reset() {
        forgetDrive();
        setDriveAttached(false);
        openAfterGrant=false;
        waitingImages=false;
        returnTo=null;
        clearMovies();
        route.reset();
        memories = false;
        albums.clear();
        close();
    }

    void stop() {
        if (!started) return;
        started = false;
        setDriveAttached(false);
        pause();
        if (memories && !wasPlaying) close();
        host.unregisterReceiver(receiver);
        main.removeCallbacks(rescan);
        main.removeCallbacks(onMediaChanged);
        forgetDrive();
        remember();
        if (!wasPlaying) route.reset();
        clearMovies();
    }

    void destroy() {
        stop();
        close();
        artwork.destroy();
        worker.shutdownNow();
    }
}
