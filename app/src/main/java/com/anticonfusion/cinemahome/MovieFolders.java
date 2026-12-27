package com.anticonfusion.cinemahome;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.CancellationSignal;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import java.util.List;
import java.util.function.IntConsumer;

/** The library chooser and movie folders have no access to the private album cache. */
@android.annotation.SuppressLint("ViewConstructor")
final class MovieFolders extends ViewGroup {
    private final MovieArtwork artwork;
    private final TextView heading, counter;
    private final ImageView icon, back;
    private final Card[] cards=new Card[MovieRoute.PAGE];
    private CancellationSignal page;
    private MovieTree.Node folder;
    private boolean chooser;
    private int first, size;

    MovieFolders(Context context, MovieArtwork artwork, Runnable up, IntConsumer enter) {
        super(context);
        this.artwork=artwork;
        setBackground(new GradientDrawable(GradientDrawable.Orientation.TR_BL,
                new int[]{0xff232438,0xff121622,0xff0a0d16}));
        icon=new ImageView(context);
        icon.setImageResource(R.drawable.movie_reel);
        addView(icon);
        heading=label(this,false);
        counter=label(this,true);
        back=new ImageView(context);
        back.setImageResource(R.drawable.photo_back);
        back.setContentDescription(context.getString(R.string.movie_folder_back));
        back.setOnClickListener(v -> up.run());
        addView(back);
        for (int i=0;i<cards.length;i++) {
            int slot=i;
            cards[i]=new Card(context);
            cards[i].setOnClickListener(v -> enter.accept(first+slot));
            addView(cards[i]);
        }
    }

    private static TextView label(ViewGroup parent,boolean end) {
        TextView v=new TextView(parent.getContext());
        v.setTextColor(end?0xffc5cad9:0xfffaf8f3);
        if (!end) v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        v.setMaxLines(1);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setGravity(Gravity.CENTER_VERTICAL | (end?Gravity.END:Gravity.START));
        v.setIncludeFontPadding(false);
        parent.addView(v);
        return v;
    }

    void show(MovieRoute route) {
        int start=route.selected/MovieRoute.PAGE*MovieRoute.PAGE;
        if (page==null || folder!=route.folder() || chooser!=route.choosing() || first!=start) {
            clear();
            page=new CancellationSignal();
            folder=route.folder();
            chooser=route.choosing();
            first=start;
            size=route.size();
            icon.setVisibility(chooser?VISIBLE:GONE);
            back.setVisibility(chooser?GONE:VISIBLE);
            heading.setText(chooser?getContext().getString(R.string.movie_library):folder.name);
            counter.setVisibility(size>cards.length?VISIBLE:GONE);
            if (size>cards.length) counter.setText(getResources().getString(R.string.movie_position,
                    first/cards.length+1,(size+cards.length-1)/cards.length));
            for (int i=0;i<cards.length && first+i<size;i++) {
                int slot=first+i;
                Card card=cards[i];
                card.setVisibility(VISIBLE);
                if (chooser) {
                    card.bindLibrary(slot==MovieRoute.MEMORIES);
                } else if (route.loose(slot)) {
                    card.bind(folder.videos.get(slot).title,"");
                } else {
                    card.bind(route.tile(slot).name,route.labelFolders()
                            ?getContext().getString(R.string.movie_folder_label):"");
                }
            }
            if (!chooser) loadFrames(route);
            requestLayout();
        }
        for (int i=0;i<cards.length;i++) cards[i].highlight(first+i==route.selected);
    }

    // Only the inner grids use drive frames. Show one per tile before filling each collage.
    private void loadFrames(MovieRoute route) {
        for (int k=0;k<3;k++) for (int i=0;i<cards.length && first+i<size;i++) {
            int slot=first+i;
            if (route.loose(slot)) {
                if (k==0) artwork.folderFrame(folder.videos.get(slot),page,cards[i]::append);
                continue;
            }
            List<MovieEntry> samples=route.tile(slot).samples;
            if (k<samples.size()) artwork.folderFrame(samples.get(k),page,cards[i]::append);
        }
    }

    void clear() {
        if (page!=null) page.cancel();
        page=null;
        folder=null;
        for (Card card:cards) {
            card.clear();
            card.setVisibility(GONE);
        }
    }

    private static void place(View v,int x,int y,int w,int h) {
        if (v.getVisibility()==GONE) return;
        v.measure(MeasureSpec.makeMeasureSpec(Math.max(0,w),MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(Math.max(0,h),MeasureSpec.EXACTLY));
        v.layout(x,y,x+v.getMeasuredWidth(),y+v.getMeasuredHeight());
    }

    @Override protected void onMeasure(int ws,int hs) {
        int w=MeasureSpec.getSize(ws);
        if (w!=getMeasuredWidth()) {
            heading.setTextSize(TypedValue.COMPLEX_UNIT_PX,w*.031f);
            counter.setTextSize(TypedValue.COMPLEX_UNIT_PX,w*.0168f);
        }
        setMeasuredDimension(w,MeasureSpec.getSize(hs));
    }

    @Override protected void onLayout(boolean changed,int left,int top,int right,int bottom) {
        int w=right-left,h=bottom-top,x=Math.round(w*.049f),cy=Math.round(h*.094f);
        int side=Math.round(w*.04f);
        place(icon,x,cy-side/2,side,side);
        place(back,x,cy-side/2,side,side);
        int pageWidth=counter.getVisibility()==VISIBLE?w/7:0;
        place(heading,x*2,0,w-3*x-pageWidth,2*cy);
        place(counter,w-x-pageWidth,0,pageWidth,2*cy);
        if (size==0) return;
        int columns=Math.min(3,size),gap=Math.round(w*(size<=2?.033f:.0235f));
        int cardWidth=size==1?w*45/100:(w-2*x-(columns-1)*gap)/columns;
        int cardHeight=size<=2?h*58/100:size==3?h/2:(h*75/100-w/50)/2;
        int y=size<=3?(h-cardHeight)/2+h/24:h*19/100;
        if (size==1) x=(w-cardWidth)/2;
        for (int i=0;i<cards.length;i++) place(cards[i],x+(i%columns)*(cardWidth+gap),
                y+(i/columns)*(cardHeight+w/50),cardWidth,cardHeight);
    }

    private static final class Card extends ViewGroup {
        private final TextView title,detail;
        private final Panel panel;
        Card(Context c) {
            super(c);
            panel=new Panel(c);
            addView(panel);
            title=label(this,false);
            title.setMaxLines(3);
            title.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
            detail=label(this,true);
            title.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            detail.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        void clear() { panel.clear(); }
        void bindLibrary(boolean memories) {
            bind(getContext().getString(memories?R.string.memory_usb:R.string.movie_usb),"");
            panel.illustration(memories);
        }
        void bind(String name,String summary) {
            title.setText(name);
            detail.setText(summary);
            setContentDescription(summary.isEmpty()?name:name+", "+summary);
        }
        void append(android.graphics.Bitmap image) { panel.append(image); }
        void highlight(boolean selected) {
            setSelected(selected);
            title.setTextColor(selected?MosaicTile.GOLD:0xfffaf8f3);
            panel.focusRing(selected);
        }
        @Override protected void onMeasure(int ws,int hs) {
            int w=MeasureSpec.getSize(ws);
            if (w>0 && w!=getMeasuredWidth()) {
                title.setAutoSizeTextTypeUniformWithConfiguration(Math.max(1,Math.round(w*.04f)),
                        Math.max(2,Math.round(w*.065f)),1,TypedValue.COMPLEX_UNIT_PX);
                detail.setTextSize(TypedValue.COMPLEX_UNIT_PX,w*.049f);
            }
            setMeasuredDimension(w,MeasureSpec.getSize(hs));
        }
        @Override protected void onLayout(boolean changed,int l,int t,int r,int b) {
            int w=r-l,h=b-t,ph=h*76/100;
            place(panel,0,0,w,ph);
            int right=detail.length()==0 ? 0 : Math.min(w*4/10,(int)detail.getPaint().measureText(detail.getText().toString())+5);
            place(title,1,ph,w-right-w/45,h-ph);
            place(detail,w-right,ph,right,h-ph);
        }
    }

    static final class Panel extends ViewGroup {
        private final ImageView[] pictures=new ImageView[3];
        private final GradientDrawable fill=new GradientDrawable(), ring=new GradientDrawable();
        private int count;
        Panel(Context c) {
            super(c);
            fill.setColor(0xff0c101a);
            setBackground(fill);
            setClipToOutline(true);
            ring.setColor(0);
            setForeground(ring);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            for (int i=0;i<3;i++) {
                pictures[i]=new ImageView(c);
                addView(pictures[i]);
            }
        }
        void clear() {
            count=0;
            for (ImageView image:pictures) {
                image.setImageDrawable(null);
                image.setBackground(null);
                image.setVisibility(GONE);
                image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            }
            pictures[0].setVisibility(VISIBLE);
            pictures[0].setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            pictures[0].setBackgroundColor(0xff1d2738);
            pictures[0].setImageResource(R.drawable.movie_reel);
        }
        void illustration(boolean memories) {
            int[] art=memories
                    ?new int[]{R.drawable.library_valley,R.drawable.library_sea,R.drawable.library_night}
                    :new int[]{R.drawable.library_clapper,R.drawable.library_popcorn,R.drawable.library_film};
            int[][] colors=memories
                    ?new int[][]{{0xff7e4368,0xffffae69,0xffffd596},{0xff086b91,0xffc5ece0},{0xff232052,0xffb583a6}}
                    :new int[][]{{0xff743768,0xffef7160,0xffffc069},{0xff075377,0xff4fc0b3},{0xff242153,0xff9261a4}};
            for (int i=0;i<3;i++) {
                pictures[i].setVisibility(VISIBLE);
                pictures[i].setScaleType(ImageView.ScaleType.CENTER_CROP);
                pictures[i].setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,colors[i]));
                pictures[i].setImageResource(art[i]);
            }
            count=3;
            requestLayout();
        }
        void append(android.graphics.Bitmap image) {
            if (count>=pictures.length) return;
            ImageView shot=pictures[count++];
            shot.setVisibility(VISIBLE);
            shot.setScaleType(ImageView.ScaleType.CENTER_CROP);
            shot.setImageBitmap(image);
            requestLayout();
        }
        void focusRing(boolean selected) {
            setSelected(selected);
            ring.setStroke(Math.max(4,getWidth()/85),selected?MosaicTile.GOLD:0x19ffffff);
        }
        @Override protected void onSizeChanged(int w,int h,int oldW,int oldH) {
            fill.setCornerRadius(w*.042f);
            ring.setCornerRadius(w*.042f);
            focusRing(isSelected());
            invalidateOutline();
        }
        @Override protected void onLayout(boolean changed,int l,int t,int r,int b) {
            int w=r-l,h=b-t,g=MosaicTile.GAP;
            int split=count<=1?w:Math.round((w-g)*(count==3?.638f:.5f));
            int top=count==3?(h-g)/2:h;
            place(pictures[0],0,0,split,h);
            if (count>=2) place(pictures[1],split+g,0,w-split-g,top);
            if (count==3) place(pictures[2],split+g,top+g,w-split-g,h-top-g);
        }
    }
}
