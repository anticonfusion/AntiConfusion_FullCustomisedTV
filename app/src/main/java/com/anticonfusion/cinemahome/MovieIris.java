package com.anticonfusion.cinemahome;

import android.animation.Animator;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.graphics.text.LineBreaker;
import android.os.CancellationSignal;
import android.text.Layout;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;

import java.util.List;

/** Full-screen 16:9 browser. The video stays behind an opaque still until a new frame arrives. */
@android.annotation.SuppressLint("ViewConstructor") // Built only by the drawer, never inflated.
final class MovieIris extends ViewGroup implements MovieClip.Listener {
    private static final int GOLD = 0xfff6ce8c;
    private final boolean animate;
    private final TextView home, section, position, title, detail, expanded;
    private final Scene scene;
    private final Poster cover;
    private final Poster[] dots = new Poster[MovieIndex.IRIS_PAGE];
    private final MovieFolders.Panel mosaic;
    private CancellationSignal folderRequest;
    private boolean twoRows;
    private final MovieClip clip;
    private final MovieArtwork art;
    private final TextView[] smallLabels;
    private final Runnable activate;
    private MovieEntry current;
    private int revision;
    private boolean enabled, full;
    private Animator reveal;

    MovieIris(Context context, boolean animate, MovieArtwork art, Runnable back, Runnable activate) {
        super(context);
        this.animate = animate;
        this.art = art;
        this.activate = activate;
        setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xff070b13,0xff101b2a,0xff060913}));
        scene = new Scene(context);
        addView(scene);
        TextureView video = new TextureView(context);
        scene.addView(video, -1, -1);
        cover = new Poster(context, false);
        scene.addView(cover, -1, -1);
        mosaic = new MovieFolders.Panel(context);
        mosaic.setClipToOutline(false); // The enclosing Iris mask clips all three frames.
        mosaic.setForeground(null);
        mosaic.setVisibility(GONE);
        scene.addView(mosaic,-1,-1);
        scene.setOnClickListener(v -> { if (!shrink()) activate.run(); });
        clip = new MovieClip(video, this);
        home = label(0xfff0f1f4);
        home.setGravity(Gravity.CENTER);
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(0x3a000000);
        pill.setCornerRadius(1000);
        pill.setStroke(2, 0x55ffffff);
        home.setBackground(pill);
        home.setOnClickListener(v -> back.run());
        section = label(0xffdbe1eb);
        position = label(0xffeff1f5);
        position.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        position.setLetterSpacing(.065f);
        title = label(0xfffffaf2);
        title.setTypeface(Typeface.SERIF);
        title.setMaxLines(5);
        if (android.os.Build.VERSION.SDK_INT>=29) title.setBreakStrategy(LineBreaker.BREAK_STRATEGY_BALANCED);
        title.setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE);
        title.setGravity(Gravity.START | Gravity.BOTTOM);
        title.setLetterSpacing(-.022f);
        title.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        title.setOnClickListener(v -> toggleTitle());
        detail = label(0xfff6dbb1);
        for (int i=0; i<dots.length; i++) {
            dots[i] = new Poster(context, true);
            addView(dots[i]);
        }
        smallLabels = new TextView[]{home,section,position};
        expanded = label(0xfffffaf2);
        expanded.setMaxLines(12);
        expanded.setBackgroundColor(0xf7080e18);
        expanded.setGravity(Gravity.CENTER);
        expanded.setTypeface(Typeface.SERIF);
        if (android.os.Build.VERSION.SDK_INT>=29) expanded.setBreakStrategy(LineBreaker.BREAK_STRATEGY_BALANCED);
        expanded.setVisibility(GONE);
        expanded.setOnClickListener(v -> hideTitle());
    }

    private TextView label(int color) {
        TextView t = new TextView(getContext());
        t.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        t.setIncludeFontPadding(false);
        t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setTextColor(color);
        addView(t);
        return t;
    }

    // Fractions of the TV canvas keep the title clear of the mask, even on scaled displays.
    private void place(View v, float left, float top, float width, float height) {
        int w=getMeasuredWidth(), h=getMeasuredHeight();
        int x=Math.round(w*left), y=Math.round(h*top);
        v.measure(MeasureSpec.makeMeasureSpec(Math.round(width*w),MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(Math.round(height*h),MeasureSpec.EXACTLY));
        v.layout(x,y,x+v.getMeasuredWidth(),y+v.getMeasuredHeight());
    }

    @Override protected void onMeasure(int ws,int hs) {
        int w=MeasureSpec.getSize(ws), h=MeasureSpec.getSize(hs);
        if (w>0 && w!=getMeasuredWidth()) {
            for (TextView t:smallLabels)
                t.setTextSize(TypedValue.COMPLEX_UNIT_PX,.0165f*w);
            detail.setTextSize(TypedValue.COMPLEX_UNIT_PX,.0185f*w);
            detail.setCompoundDrawablePadding(Math.round(w*.009f));
            title.setAutoSizeTextTypeUniformWithConfiguration(Math.max(1,Math.round(w*.0195f)),
                    Math.max(2,Math.round(w*.037f)),2,TypedValue.COMPLEX_UNIT_PX);
            expanded.setPadding(w/12,h/12,w/12,h/12);
            expanded.setAutoSizeTextTypeUniformWithConfiguration(Math.max(1,Math.round(w*.021f)),
                    Math.max(2,Math.round(w*.052f)),2,TypedValue.COMPLEX_UNIT_PX);
        }
        setMeasuredDimension(w,h);
    }

    @Override protected void onLayout(boolean changed, int l,int t,int r,int b) {
        place(home,.052f,.054f,.111f,.063f);
        place(section,.18f,.054f,.5f,.063f);
        place(position,.76f,.054f,.187f,.063f);
        if (full) place(scene,0,0,1,1);
        else place(scene,.398f,.16f,.57f,.76f);
        place(title,.053f,.17f,.322f,.365f);
        place(detail,.054f,.563f,.321f,.061f);
        float step=.325f/MovieIndex.IRIS_COLUMNS,diameter=step-.001f;
        for (int i=0; i<dots.length; i++) {
            int col=i%MovieIndex.IRIS_COLUMNS,row=i/MovieIndex.IRIS_COLUMNS;
            place(dots[i],.047f+step*col,(twoRows?.658f:.73f)+row*.132f,
                    diameter,diameter*getWidth()/getHeight());
        }
        place(expanded,0,0,1,1);
    }

    boolean overlayOpen() { return full || expanded.getVisibility()==VISIBLE; }

    boolean hideTitle() {
        if (expanded.getVisibility()!=VISIBLE) return false;
        expanded.setVisibility(GONE);
        return true;
    }

    boolean shrink() {
        if (!full) return false;
        full=false;
        scene.setTranslationZ(0);
        scene.full=false;
        requestLayout();
        return true;
    }

    void toggleFull() {
        if (shrink() || !enabled || current==null || current.kind!=MovieEntry.Kind.VIDEO
                || current.sourceFile==null
                || !MovieIndex.clipAllowed(current.sourceFile.getPath())) return;
        hideTitle();
        if (reveal!=null) reveal.cancel();
        full=true;
        scene.full=true;
        scene.setTranslationZ(1);
        requestLayout();
        // The six-second excerpt has its own player and never writes resume history.
        if (cover.getAlpha()>.99f) startVideo();
    }

    void toggleTitle() {
        shrink();
        if (hideTitle() || current==null) return;
        stopVideo();
        expanded.setText(current.title);
        expanded.setVisibility(VISIBLE);
    }

    void setActive(boolean active) {
        if (active==enabled) return;
        enabled=active;
        if (!active) stopVideo();
        else startVideo();
    }

    private void startVideo() {
        if (enabled && current!=null && expanded.getVisibility()!=VISIBLE
                && current.kind==MovieEntry.Kind.VIDEO) clip.select(current);
    }

    private void stopVideo() {
        shrink();
        clip.stop();
        cover.animate().cancel();
        cover.setAlpha(1f);
    }

    private void clearFolder() {
        if (folderRequest!=null) folderRequest.cancel();
        folderRequest=null;
        mosaic.setVisibility(GONE);
        mosaic.clear();
    }

    private void clearPreview() {
        ++revision;
        current=null;
        clearFolder();
        stopVideo();
        hideTitle();
        expanded.setText(null);
        if (reveal!=null) reveal.cancel();
        cover.show(null,0);
        title.setText(null);
        detail.setText(null);
        detail.setCompoundDrawables(null,null,null,null);
        position.setText(null);
    }

    void clear() {
        clearPreview();
        for (Poster dot:dots) dot.reset();
    }

    void release() {
        clear();
        clip.destroy();
    }

    void show(List<MovieEntry> items, int index, MovieRoute route, boolean searching,
              int direction, java.util.function.IntConsumer jump) {
        home.setText(R.string.movie_folder_back);
        section.setText(route.folder().name);
        if (items.isEmpty()) {
            clear();
            title.setText(searching?R.string.movie_loading:R.string.movie_empty);
            if (!searching) detail.setText(R.string.movie_retry);
            return;
        }
        MovieEntry entry=items.get(index);
        if (entry==current) return;
        boolean same=current!=null && current.id.equals(entry.id);
        if (!same) clearPreview();
        current=entry;
        boolean folder=entry.kind==MovieEntry.Kind.MOVIE_FOLDER;
        int token=++revision;
        title.setText(entry.title);
        position.setText(getResources().getString(R.string.movie_position,index+1,items.size()));
        if (folder) {
            if (same) clearFolder();
            detail.setText(R.string.movie_folder_label);
            mosaic.setVisibility(VISIBLE);
            folderRequest=new CancellationSignal();
            art.folderPreview(route.tile(index).samples,folderRequest,mosaic::append);
        } else {
            if (entry.durationMs>0 || !same) duration(entry.durationMs);
            if (!same) cover.show(null,1);
        }
        int first=MovieIndex.firstThumbnail(index);
        int count=Math.min(items.size()-first,dots.length);
        boolean both=items.size()>MovieIndex.IRIS_COLUMNS;
        if (twoRows!=both) { twoRows=both; requestLayout(); }
        for (int i=0; i<dots.length; i++) {
            Poster dot=dots[i];
            if (i>=count) { dot.reset(); continue; }
            int slot=first+i;
            MovieEntry neighbor=items.get(slot);
            // Keep decoded circles in place when the focus moves within a page.
            if (!neighbor.id.equals(dot.itemId)) {
                dot.itemId=neighbor.id;
                dot.show(null,1);
            }
            boolean selected=index==slot;
            dot.setVisibility(VISIBLE);
            dot.setSelected(selected);
            dot.setOnClickListener(v -> {if (selected) activate.run();else jump.accept(slot);});
            if (neighbor.kind==MovieEntry.Kind.MOVIE_FOLDER) {
                dot.show(null,Poster.FOLDER);
                dot.setContentDescription(neighbor.title+", "+getContext().getString(R.string.movie_folder_label));
                continue;
            }
            dot.setContentDescription(neighbor.title);
            if (dot.bitmap!=null && !dot.bitmap.isRecycled()) {
                if (selected) cover.show(dot.bitmap,1);
                continue;
            }
            if (selected) {
                art.load(entry,true,image -> {
                    if (token!=revision) return;
                    dot.show(image,1);
                    cover.show(image,1);
                });
            } else {
                dot.postDelayed(() -> {
                    if (revision!=token) return;
                    art.load(neighbor,false,image -> {
                        if (token==revision) dot.show(image,1);
                    });
                },190);
            }
        }
        if (!same && animate && direction!=0 && scene.isAttachedToWindow() && scene.getWidth()>0) {
            int x=(int)(scene.getWidth()*(direction>0?.81f:.19f));
            reveal=ViewAnimationUtils.createCircularReveal(scene,x,scene.getHeight()/2,0,
                    (float)Math.hypot(scene.getWidth(),scene.getHeight()));
            reveal.setDuration(440);
            reveal.start();
            title.animate().cancel();
            title.setAlpha(.3f);
            title.setTranslationY(getHeight()*.013f);
            title.animate().alpha(1).translationY(0).setDuration(260).start();
        }
        if (!same) startVideo();
    }

    private void duration(long millis) {
        int minutes=MovieIndex.minutes(millis);
        detail.setCompoundDrawablesRelativeWithIntrinsicBounds(minutes==0?0:R.drawable.iris_time,0,0,0);
        if (minutes==0) detail.setText(null);
        else if (minutes<60) detail.setText(getResources().getString(R.string.iris_minutes,minutes));
        else detail.setText(getResources().getString(R.string.iris_hours,minutes/60,minutes%60));
    }

    private boolean matching(MovieEntry item) {
        return current!=null && item.id.equals(current.id) && enabled;
    }
    @Override public void onDuration(MovieEntry item,long ms) { if (matching(item)) duration(ms); }
    @Override public void onFirstFrame(MovieEntry item) {
        if (matching(item)) cover.animate().alpha(0f).setDuration(animate?210:0).start();
    }
    @Override public void onEnd(MovieEntry item) {
        if (matching(item)) {
            shrink();
            cover.animate().alpha(1f).setDuration(animate?170:0).start();
        }
    }

    private static final class Scene extends FrameLayout {
        boolean full;
        private final Path shape=new Path();
        private final Paint outline=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box=new RectF();
        Scene(Context c) {
            super(c);
            outline.setColor(0x66ffe7bc);
            outline.setStyle(Paint.Style.STROKE);
            outline.setStrokeWidth(2f);
        }
        @Override protected void onSizeChanged(int w,int h,int oldW,int oldH) {
            box.set(1,1,w-1,h-1);
            shape.reset();
            float x=.42f*w,y=.58f*h,a=.04f*w,b=.05f*h;
            shape.addRoundRect(box,new float[]{x,y,a,b,x,y,a,b},Path.Direction.CW);
        }
        @Override protected void dispatchDraw(Canvas c) {
            if (full) { super.dispatchDraw(c); return; }
            int save=c.save();
            c.clipPath(shape);
            super.dispatchDraw(c);
            c.restoreToCount(save);
            c.drawPath(shape,outline);
        }
    }

    private static final class Poster extends View {
        static final int FOLDER=2;
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        private final RectF dst=new RectF();
        private final Path path=new Path();
        private final boolean circle;
        private Bitmap bitmap;
        private String itemId;
        private int icon;
        Poster(Context c,boolean circle) { super(c);this.circle=circle; }
        void reset() {
            itemId=null;
            show(null,0);
            setVisibility(INVISIBLE);
            setSelected(false);
            setContentDescription(null);
            setOnClickListener(null);
        }
        void show(Bitmap b,int symbol) { bitmap=b;icon=symbol;invalidate(); }
        @Override protected void onDraw(Canvas canvas) {
            float w=getWidth(),h=getHeight(),cx=w/2,cy=h/2;
            boolean active=isSelected();
            if (icon==FOLDER) {
                int save=canvas.save();
                canvas.translate(cx,cy-(active?h*.06f:0));
                float scale=w*(active?.043f:.036f);
                canvas.scale(scale,scale);
                path.reset();
                path.moveTo(-10,-6);
                path.quadTo(-10,-8,-8,-8);
                path.lineTo(-3,-8); path.lineTo(0,-5.5f); path.lineTo(8,-5.5f);
                path.quadTo(10,-5.5f,10,-3.5f);
                path.lineTo(10,5.5f); path.quadTo(10,7.5f,8,7.5f);
                path.lineTo(-8,7.5f); path.quadTo(-10,7.5f,-10,5.5f); path.close();
                p.setColor(active?0xffd79843:0xff657a92);
                canvas.drawPath(path,p);
                p.setColor(active?0xffffeac0:0xffdee6ed);
                canvas.drawRoundRect(-8.5f,-4,8.5f,4,1,1,p);
                p.setColor(active?GOLD:0xff9cb0c6);
                canvas.drawRoundRect(-10,-2.6f,10,7.5f,1.8f,1.8f,p);
                canvas.restoreToCount(save);
                return;
            }
            int save=canvas.save();
            if (circle) {
                cy-=active?h*.06f:0;
                float radius=w*(active?.39f:.342f);
                p.setColor(active?GOLD:0xff516178);
                canvas.drawCircle(cx,cy,radius+w*(active?.041f:.012f),p);
                path.reset();
                path.addCircle(cx,cy,radius,Path.Direction.CW);
                canvas.clipPath(path);
            }
            canvas.drawColor(0xff19283b);
            if (bitmap!=null && !bitmap.isRecycled()) {
                float scale=Math.max(w/bitmap.getWidth(),h/bitmap.getHeight());
                float x=scale*bitmap.getWidth()/2,y=scale*bitmap.getHeight()/2;
                dst.set(cx-x,cy-y,cx+x,cy+y);
                p.setColor(Color.WHITE);
                canvas.drawBitmap(bitmap,null,dst,p);
            } else if (icon!=0) {
                float u=Math.min(w,h)*.13f;
                p.setColor(0xffc9af87);
                path.reset();
                path.moveTo(cx-u*.56f,cy-u*.83f);
                path.lineTo(cx+u*.81f,cy);
                path.lineTo(cx-u*.56f,cy+u*.83f);
                path.close();
                canvas.drawPath(path,p);
            }
            if (circle && !active) canvas.drawColor(0x41000000);
            canvas.restoreToCount(save);
        }
    }
}
