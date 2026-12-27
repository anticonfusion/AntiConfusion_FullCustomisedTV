package com.anticonfusion.cinemahome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.widget.TextView;

/** Small labels remain readable over both dark and bright wallpapers. */
public class OutlinedTextView extends TextView {
    private boolean drawingOutline;
    public OutlinedTextView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (getCurrentTextColor() == Color.WHITE) {
            super.onDraw(canvas);
            return;
        }
        TextPaint paint = getPaint();
        int color = getCurrentTextColor();
        Paint.Style style = paint.getStyle();
        float width = paint.getStrokeWidth();
        drawingOutline = true;
        try {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1f * getResources().getDisplayMetrics().density);
            paint.setStrokeJoin(Paint.Join.ROUND);
            setTextColor(Color.WHITE);
            super.onDraw(canvas);
            paint.setStyle(Paint.Style.FILL);
            setTextColor(color);
            super.onDraw(canvas);
        } finally {
            setTextColor(color);
            paint.setStyle(style);
            paint.setStrokeWidth(width);
            drawingOutline = false;
        }
    }

    @Override
    public void invalidate() {
        // The two paint passes must not request another frame just for their temporary colors.
        if (!drawingOutline) super.invalidate();
    }
}
