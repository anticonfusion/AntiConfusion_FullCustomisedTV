package com.anticonfusion.cinemahome;

import android.content.Context;
import android.graphics.*;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;
import java.util.Arrays;

/** A folder collage, a media thumbnail or the still covering the large video surface. */
@android.annotation.SuppressLint("ViewConstructor") // Created by MovieMosaic with its display role.
final class MosaicTile extends View {
    static final int GAP = 4; // physical pixels even on a TV with scaled density
    static final int GOLD = 0xfff7ce86;
    private final TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path path = new Path();
    private final RectF box = new RectF();
    private final Bitmap[] shots = new Bitmap[3];
    private int count,revision;
    private MovieEntry item;
    private final boolean stage;
    private boolean caption, playing;
    private String duration;

    MosaicTile(Context context, boolean stage) {
        super(context);
        this.stage = stage;
        paint.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
    }

    int revision() { return revision; }
    boolean fullCover() { return count==shots.length; }

    void bind(MovieEntry entry, boolean caption) {
        revision++;
        item = entry;
        this.caption = caption;
        count = 0;
        playing = false;
        duration = null;
        Arrays.fill(shots,null);
        describe();
        invalidate();
    }

    private void describe() {
        MovieEntry entry=item;
        if (entry == null) setContentDescription(null);
        else {
            int type = entry.kind == MovieEntry.Kind.ALBUM ? R.string.album_label
                    : entry.kind == MovieEntry.Kind.PHOTO ? R.string.photo_label : R.string.memory_video;
            String description=getResources().getString(type) + ", " + entry.title;
            if (entry.kind==MovieEntry.Kind.ALBUM && count>0)
                description+=", "+getResources().getQuantityString(R.plurals.memory_cover,count,count);
            if (entry.kind==MovieEntry.Kind.PHOTO && count>0)
                description+=", "+getResources().getString(R.string.photo_loaded);
            setContentDescription(description);
        }
    }

    void append(Bitmap image) {
        if (count < shots.length) shots[count++] = image;
        if (item!=null && item.kind!=MovieEntry.Kind.VIDEO) describe();
        invalidate();
    }

    void mirror(MosaicTile tile) {
        System.arraycopy(tile.shots,0,shots,0,shots.length);
        count = tile.count;
        if (item!=null && item.kind==MovieEntry.Kind.PHOTO) describe();
        invalidate();
    }

    void setDuration(String text) { duration = text; invalidate(); }
    void playing(boolean value) { playing = value; invalidate(); }

    private void image(Canvas c, Bitmap b, int x, int y, int w, int h, boolean fit) {
        if (w<=0 || h<=0 || b==null || b.isRecycled()) return;
        int save = c.save();
        c.clipRect(x,y,x+w,y+h);
        float sx = (float) w / b.getWidth(), sy = (float) h / b.getHeight();
        float scale = fit ? Math.min(sx,sy) : Math.max(sx,sy);
        float dw = scale*b.getWidth(), dh = scale*b.getHeight();
        float left = x+(w-dw)/2f, top = y+(h-dh)/2f;
        box.set(left,top,left+dw,top+dh);
        paint.setColor(Color.WHITE);
        c.drawBitmap(b,null,box,paint);
        c.restoreToCount(save);
    }

    private void collage(Canvas c, int w, int h) {
        if (count == 1) {
            image(c,shots[0],0,0,w,h,stage && item.kind!=MovieEntry.Kind.ALBUM);
        } else if (count > 1) {
            int x = Math.round((w-GAP)*(count==3?.638f:.5f)), y = (h-GAP)/2;
            image(c,shots[0],0,0,x,h,false);
            image(c,shots[1],x+GAP,0,w-x-GAP,count==3?y:h,false);
            if (count==3) image(c,shots[2],x+GAP,y+GAP,w-x-GAP,h-y-GAP,false);
        } else {
            float u = Math.min(w,h)*.11f, x=w/2f, y=h/2f;
            paint.setColor(0xffa79a87);
            if (item.kind==MovieEntry.Kind.ALBUM) {
                c.drawRoundRect(x-1.55f*u,y-u,x,y,u*.18f,u*.18f,paint);
                c.drawRoundRect(x-1.55f*u,y-.62f*u,x+1.55f*u,y+u,u*.19f,u*.19f,paint);
            } else if (item.kind==MovieEntry.Kind.PHOTO) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(.13f*u);
                c.drawRoundRect(x-1.25f*u,y-u,x+1.25f*u,y+u,.18f*u,.18f*u,paint);
                c.drawCircle(x,y,.54f*u,paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }
    }

    private void videoBadge(Canvas c,int w,int h) {
        float size = stage ? w*.033f : w*.087f;
        paint.setTextSize(size);
        String value = playing ? getResources().getString(R.string.memory_muted) : duration;
        float length = value==null ? 0 : paint.measureText(value)+.42f*size;
        float right=w-.65f*size, y=h-1.43f*size, x=right-length-1.87f*size;
        paint.setColor(0xd2050811);
        c.drawRoundRect(x,y-.8f*size,right,y+.8f*size,.4f*size,.4f*size,paint);
        paint.setColor(Color.WHITE);
        float a=x+.54f*size;
        path.rewind();
        if (playing) {
            path.moveTo(a,y-.16f*size); path.rLineTo(.25f*size,0);
            path.lineTo(a+.61f*size,y-.49f*size); path.rLineTo(0,.98f*size);
            path.lineTo(a+.25f*size,y+.16f*size); path.lineTo(a,y+.16f*size);
            paint.setStrokeWidth(.085f*size);
            c.drawLine(a-.08f*size,y-.48f*size,a+.87f*size,y+.48f*size,paint);
        } else {
            path.moveTo(a,y-.42f*size); path.lineTo(a+.75f*size,y); path.lineTo(a,y+.42f*size);
        }
        path.close();
        c.drawPath(path,paint);
        if (value!=null) c.drawText(value,x+1.72f*size,y+.35f*size,paint);
    }

    @Override protected void onDraw(Canvas c) {
        if (item == null) return;
        int w=getWidth(), h=caption ? Math.round(getHeight()*.75f) : getHeight();
        float radius=w*(stage?.024f:.042f);
        int save=c.save();
        path.rewind();
        box.set(0,0,w,h);
        path.addRoundRect(box,radius,radius,Path.Direction.CW);
        c.clipPath(path);
        if (!playing) {
            c.drawColor(count==0 ? 0xff212637 : 0xff0b0e18);
            collage(c,w,h);
        }
        if (item.kind==MovieEntry.Kind.VIDEO) videoBadge(c,w,h);
        if (item.kind==MovieEntry.Kind.ALBUM && !caption) {
            float size=w*(stage?.038f:.086f);
            paint.setColor(0xd00a0d16);
            c.drawRect(0,h-1.95f*size,w,h,paint);
            title(c,w,size,h-.62f*size);
        }
        c.restoreToCount(save);
        if (caption) title(c,w,w*.065f,h+(getHeight()-h)*.68f);
        if (isSelected()) {
            float stroke=Math.max(3,w*(caption?.011f:.016f));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke);
            paint.setColor(GOLD);
            float inset=stroke/2f;
            c.drawRoundRect(inset,inset,w-inset,h-inset,radius,radius,paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }

    private void title(Canvas c,int w,float size,float y) {
        float x=caption ? 1f : .62f*size;
        paint.setTextSize(size);
        paint.setColor(isSelected()?GOLD:0xfff8f7f3);
        String label=TextUtils.ellipsize(item.title,paint,Math.max(0,w-2*x),TextUtils.TruncateAt.END).toString();
        c.drawText(label,x,y,paint);
    }
}
