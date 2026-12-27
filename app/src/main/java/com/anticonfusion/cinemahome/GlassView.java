package com.anticonfusion.cinemahome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

/**
 * A translucent glass slab: soft sheen fill, bright top specular, crisp rim and a faint outer glow.
 * One instance floats over the grid and is moved with spring animations between tiles.
 */
public class GlassView extends View {

    private final android.graphics.drawable.Drawable surface;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint specular = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float density;
    private float radius;
    /** Glow colour as 0xRRGGBB: white normally, a festival's accent (diya gold) while a festive skin is on. */
    private int glowRgb = 0xFFFFFF;
    /** Glow strength: the white glow stays faint, a coloured one needs more alpha to read as warm light. */
    private int glowAlpha = 0x30;
    /** glass_style rim or halo: no sheen and no fill, only the crisp rim (and, for halo, a lighter outer glow). */
    private final boolean cinema;
    private boolean flat;
    private boolean halo;

    public GlassView(Context context, AttributeSet attrs) {
        super(context, attrs);
        cinema = CinemaHeader.enabled(context);
        density = getResources().getDisplayMetrics().density;
        surface = context.getDrawable(R.drawable.pill_bg).mutate();
        surface.setState(new int[0]);
        radius = 20f * density;
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(1.5f * density);
        setAccent(0);
        glow.setStyle(Paint.Style.STROKE);
        // Cache the slab as a texture. The spring only changes translation, so the GPU can
        // move it without replaying clipPath and the glow on every frame. That path is
        // software-rendered on the MT5895 and is what makes the highlight crawl.
        setLayerType(LAYER_TYPE_HARDWARE, null);
    }

    /** Tints the rim and the outer glow; 0 restores the plain white glass. */
    void setAccent(int argb) {
        if (argb == 0) {
            glowRgb = cinema ? 0x8AD5FF : getResources().getColor(R.color.cinema_gold, null) & 0xFFFFFF;
            glowAlpha = 0x70;
            rim.setColor(0xD9000000 | glowRgb);
        } else {
            glowRgb = argb & 0xFFFFFF;
            glowAlpha = 0x70;
            // The rim is the accent lifted towards white, so the edge still reads as glass, not paint.
            int r = (((glowRgb >> 16) & 0xFF) + 255 * 2) / 3, g = (((glowRgb >> 8) & 0xFF) + 255 * 2) / 3,
                    b = ((glowRgb & 0xFF) + 255 * 2) / 3;
            rim.setColor(0xE6000000 | (r << 16) | (g << 8) | b);
        }
        invalidate();
    }

    /** One of Config's GLASS_* styles. */
    void setStyle(String style) {
        flat = Config.GLASS_RIM.equals(style) || Config.GLASS_HALO.equals(style);
        halo = Config.GLASS_HALO.equals(style);
        rim.setStrokeWidth((flat ? 2f : 1.5f) * density);
        invalidate();
    }

    void setRadius(float px) {
        radius = px;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        int diameter = Math.max(0, Math.min(w, h) - Math.round(4f * density));
        int left = (w - diameter) / 2;
        int top = (h - diameter) / 2;
        surface.setBounds(left, top, left + diameter, top + diameter);
        android.graphics.drawable.Drawable current = surface.getCurrent();
        if (current instanceof android.graphics.drawable.GradientDrawable) {
            ((android.graphics.drawable.GradientDrawable) current).setCornerRadius(diameter / 2f);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!cinema) {
            surface.draw(canvas);
            return;
        }
        float pad = 16f * density;
        rect.set(pad, pad, getWidth() - pad, getHeight() - pad);
        for (int i = 7; i >= 1; i--) {
            glow.setStrokeWidth(i * 4f * density);
            glow.setColor(((i == 1 ? 45 : 9) << 24) | glowRgb);
            canvas.drawRoundRect(rect, radius, radius, glow);
        }
        canvas.drawRoundRect(rect, radius, radius, rim);
    }
}
