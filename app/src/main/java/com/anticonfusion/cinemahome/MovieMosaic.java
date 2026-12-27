package com.anticonfusion.cinemahome;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;

/** The same browser at every depth. Folders fill the canvas until there is media to view. */
@android.annotation.SuppressLint("ViewConstructor")
final class MovieMosaic extends ViewGroup implements MovieClip.Listener {
    static final int PAGE = 6;
    private final MovieArtwork art;
    private final MovieClip clip;
    private final ImageView emblem, backButton;
    private final TextView heading, counter, photoName, empty;
    private final MosaicTile[] cells = new MosaicTile[PAGE];
    private final FrameLayout viewer;
    private final MosaicTile still;
    private List<MovieEntry> items;
    private MovieEntry current;
    private int first = -1, index, columns;
    private String totals;
    private boolean active, sharp;

    MovieMosaic(Context context, MovieArtwork art, Runnable back, Runnable activate, IntConsumer jump) {
        super(context);
        this.art = art;
        setBackground(new GradientDrawable(GradientDrawable.Orientation.TR_BL,
                new int[]{0xff232438,0xff121622,0xff0a0d16}));
        emblem = new ImageView(context);
        emblem.setImageResource(R.drawable.mosaic_albums);
        emblem.setOnClickListener(v -> back.run());
        addView(emblem);
        backButton = new ImageView(context);
        backButton.setImageResource(R.drawable.photo_back);
        addView(backButton);
        backButton.setContentDescription(context.getString(R.string.album_back));
        backButton.setOnClickListener(v -> back.run());
        heading = label(0xfffbfaf6,Gravity.START);
        heading.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        counter = label(0xffc6ccda,Gravity.END);
        empty = label(0xffdce0eb,Gravity.CENTER);
        empty.setOnClickListener(v -> activate.run());

        for (int i=0; i<PAGE; i++) {
            int slot = i;
            cells[i] = new MosaicTile(context,false);
            cells[i].setOnClickListener(v -> {
                int target = first+slot;
                if (items==null || target<0 || target>=items.size()) return;
                boolean open=target==index || items.get(target).kind==MovieEntry.Kind.ALBUM;
                if (target!=index) jump.accept(target);
                if (open) activate.run();
            });
            addView(cells[i]);
        }
        viewer = new FrameLayout(context);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xff06080d);
        bg.setCornerRadius(24f);
        viewer.setBackground(bg);
        viewer.setClipToOutline(true);
        TextureView video = new TextureView(context);
        video.setOpaque(false);
        viewer.addView(video,-1,-1);
        still = new MosaicTile(context,true);
        viewer.addView(still,-1,-1);
        photoName = PhotoViewer.label(viewer,false);
        viewer.setOnClickListener(v -> activate.run());
        addView(viewer);
        clip = new MovieClip(video,this,true);
        clear();
    }

    private TextView label(int color,int gravity) {
        TextView label=new TextView(getContext());
        label.setGravity(Gravity.CENTER_VERTICAL|gravity);
        label.setTextColor(color);
        label.setMaxLines(1);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setIncludeFontPadding(false);
        addView(label);
        return label;
    }

    @Override protected void onMeasure(int ws,int hs) {
        int w=MeasureSpec.getSize(ws), h=MeasureSpec.getSize(hs);
        if (w>0 && w!=getMeasuredWidth()) {
            heading.setTextSize(TypedValue.COMPLEX_UNIT_PX,w*.0313f);
            counter.setAutoSizeTextTypeUniformWithConfiguration(Math.max(1,(int)(w*.011f)),
                    Math.max(2,(int)(w*.017f)),1,TypedValue.COMPLEX_UNIT_PX);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_PX,w*.02f);
        }
        setMeasuredDimension(w,h);
    }

    private static void place(View v,int x,int y,int w,int h) {
        if (v.getVisibility()==GONE) return;
        v.measure(MeasureSpec.makeMeasureSpec(Math.max(0,w),MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(Math.max(0,h),MeasureSpec.EXACTLY));
        v.layout(x,y,x+v.getMeasuredWidth(),y+v.getMeasuredHeight());
    }

    @Override protected void onLayout(boolean changed,int l,int t,int r,int b) {
        int w=r-l, h=b-t, x=Math.round(.049f*w), y=Math.round(.19f*h);
        int icon=Math.round(.04f*w), cy=Math.round(.094f*h);
        place(emblem,x,cy-icon/2,icon,icon);
        place(backButton,x,cy-icon/2,icon,icon);
        place(heading,2*x,0,Math.round(.43f*w),cy*2);
        place(counter,Math.round(.54f*w),0,w-x-Math.round(.54f*w),cy*2);
        place(empty,x,y,w-2*x,h-2*y);
        if (current==null) return;
        boolean albums = columns==3;
        int width = albums ? w-2*x : Math.round(.34f*w);
        int height = Math.round((albums?.94f:.93f)*h)-y;
        int gapX = albums ? Math.round(.0235f*w) : MosaicTile.GAP;
        int gapY = albums ? Math.round(.02f*w) : MosaicTile.GAP;
        int rows = PAGE/columns;
        for (int i=0;i<PAGE;i++) {
            int col=i%columns, row=i/columns;
            int left=col*(width+gapX)/columns, top=row*(height+gapY)/rows;
            int right=(col+1)*(width+gapX)/columns-gapX;
            int bottom=(row+1)*(height+gapY)/rows-gapY;
            place(cells[i],x+left,y+top,right-left,bottom-top);
        }
        int start=Math.round(.415f*w);
        place(viewer,start,y,w-x-start,height);
    }

    private void describe(List<MovieEntry> entries) {
        int folders=0, photos=0;
        for (MovieEntry e:entries) {
            if (e.kind==MovieEntry.Kind.ALBUM) folders++;
            else if (e.kind==MovieEntry.Kind.PHOTO) photos++;
        }
        int videos=entries.size()-folders-photos;
        columns = folders==entries.size() ? 3 : 2;
        List<String> counts = new ArrayList<>(3);
        if (folders>0) counts.add(getResources().getQuantityString(R.plurals.memory_folders,folders,folders));
        if (photos>0) counts.add(getResources().getQuantityString(R.plurals.memory_photos,photos,photos));
        if (videos>0) counts.add(getResources().getQuantityString(R.plurals.memory_videos,videos,videos));
        totals=TextUtils.join("  ·  ",counts);
    }

    void show(List<MovieEntry> entries,int selected,MovieEntry parent,boolean searching) {
        if (entries.isEmpty()) clear();
        heading.setText(parent==null ? getContext().getString(R.string.memory_usb) : parent.title);
        emblem.setVisibility(parent==null?VISIBLE:GONE);
        backButton.setVisibility(parent==null?GONE:VISIBLE);
        if (entries.isEmpty()) {
            empty.setVisibility(VISIBLE);
            empty.setText(searching ? getContext().getString(R.string.memory_loading)
                    : getContext().getString(R.string.movie_empty)+"    ·    "+getContext().getString(R.string.movie_retry));
            return;
        }
        empty.setVisibility(GONE);
        if (items==entries && current==entries.get(selected)) return;
        clip.stop();
        int pageStart=selected/PAGE*PAGE;
        boolean bind = items!=entries || first!=pageStart;
        if (items!=entries) describe(entries);
        items=entries;
        first=pageStart;
        index=selected;
        current=items.get(index);
        sharp=false;
        boolean gallery=columns==2;
        viewer.setVisibility(gallery?VISIBLE:GONE);
        still.bind(gallery?current:null,false);
        PhotoViewer.caption(photoName,gallery?current:null);
        counter.setText(items.size()<=PAGE ? totals : getResources().getString(
                R.string.memory_page,totals,first/PAGE+1,(items.size()+PAGE-1)/PAGE));
        if (bind) {
            art.clear();
            for (int i=0;i<PAGE;i++) {
                MovieEntry entry=first+i<items.size()?items.get(first+i):null;
                cells[i].bind(entry,!gallery);
                cells[i].setVisibility(entry==null?GONE:VISIBLE);
            }
            // Load the focused cell first, then only the five other visible tiles.
            for (int i=0;i<PAGE;i++) {
                int slot=(index-first+i)%PAGE;
                if (first+slot>=items.size()) continue;
                loadCell(slot);
            }
            requestLayout();
        }
        for (int i=0;i<PAGE;i++) cells[i].setSelected(first+i==index);
        if (!gallery) return;
        still.mirror(cells[index-first]);
        if (current.kind==MovieEntry.Kind.PHOTO) {
            MovieEntry photo=current;
            art.focusedPhoto(photo,1280,image -> {
                if (photo!=current || image==null) return;
                sharp=true;
                still.bind(photo,false);
                still.append(image);
            });
        }
        if (active) clip.select(current);
    }

    private void loadCell(int slot) {
        MovieEntry entry=items.get(first+slot);
        MosaicTile cell=cells[slot];
        int revision=cell.revision();
        art.mosaic(entry,image -> {
            if (cell.revision()!=revision) return;
            cell.append(image);
            if (columns==2 && entry==current && !sharp) still.mirror(cell);
        });
    }

    // An Android indexing callback must never replace the user's current grid or selection.
    void refreshCover(MovieEntry folder) {
        if (items==null || folder==null) return;
        for (int i=0;i<PAGE && first+i<items.size();i++) {
            MovieEntry entry=items.get(first+i);
            if (entry.kind==MovieEntry.Kind.ALBUM && entry.id.equals(folder.id)) {
                if (cells[i].fullCover()) return;
                cells[i].bind(entry,columns==3);
                loadCell(i);
                return;
            }
        }
    }

    int columns() { return columns; }

    void setActive(boolean value) {
        if (active==value) return;
        active=value;
        if (active) clip.select(current);
        else {
            clip.stop();
            still.playing(false);
        }
    }

    @Override public void onDuration(MovieEntry entry,long ms) {
        if (entry!=current) return;
        long s=Math.max(1,ms/1000);
        String time=s>=3600 ? String.format(Locale.ROOT,"%d:%02d:%02d",s/3600,s/60%60,s%60)
                : String.format(Locale.ROOT,"%d:%02d",s/60,s%60);
        cells[index-first].setDuration(time);
        still.setDuration(time);
    }

    @Override public void onFirstFrame(MovieEntry entry) {
        if (active && entry==current) still.playing(true);
    }

    @Override public void onEnd(MovieEntry entry) {
        if (entry==current) still.playing(false);
    }

    void clear() {
        clip.stop();
        current=null;
        items=null;
        first=-1;
        columns=3;
        heading.setText(null);
        counter.setText(null);
        empty.setVisibility(GONE);
        viewer.setVisibility(GONE);
        still.bind(null,false);
        PhotoViewer.caption(photoName,null);
        for (MosaicTile tile:cells) {
            tile.bind(null,false);
            tile.setVisibility(GONE);
        }
    }

    void release() {
        clear();
        clip.destroy();
    }
}
