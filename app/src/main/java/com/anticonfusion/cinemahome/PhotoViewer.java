package com.anticonfusion.cinemahome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A view-only transform. The caption and controls are siblings, never part of the image matrix. */
@android.annotation.SuppressLint("ViewConstructor")
final class PhotoViewer extends FrameLayout {
    private final ImageView image;
    private final TextView caption, hint, zoomLabel;
    private final LinearLayout panBar;
    private final PanButton[] arrows;
    private final PhotoTransform view = new PhotoTransform();
    private final Matrix transform = new Matrix();
    private final Runnable hideHint;

    PhotoViewer(Context context) {
        super(context);
        setBackgroundColor(0xff000000);
        // Retain focus when a pointer taps a pan arrow. Otherwise Android can
        // consume the next D-pad press restoring focus to the grid underneath.
        setFocusableInTouchMode(true);
        setClickable(true);
        image = new ImageView(context);
        image.setScaleType(ImageView.ScaleType.MATRIX);
        addView(image, -1, -1);
        caption = label(this, false);
        hint = label(this, true);
        hideHint = () -> hint.setVisibility(GONE);
        float unit = getResources().getDisplayMetrics().widthPixels / 1920f;
        panBar = new LinearLayout(context);
        panBar.setLayoutDirection(LAYOUT_DIRECTION_LTR);
        panBar.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xe6080c13);
        bg.setCornerRadius(46 * unit);
        panBar.setBackground(bg);
        int pad = Math.round(10 * unit);
        panBar.setPadding(pad, pad, pad, pad);
        LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = Math.round(44 * unit);
        addView(panBar, lp);
        // Equal widths either side keep the four buttons centred at every zoom level.
        zoomLabel = panLabel(unit);
        arrows = new PanButton[] {
                new PanButton(KeyEvent.KEYCODE_DPAD_LEFT, -1, 0, 0, R.string.photo_left, unit),
                new PanButton(KeyEvent.KEYCODE_DPAD_UP, 0, -1, 90, R.string.photo_up, unit),
                new PanButton(KeyEvent.KEYCODE_DPAD_DOWN, 0, 1, 270, R.string.photo_down, unit),
                new PanButton(KeyEvent.KEYCODE_DPAD_RIGHT, 1, 0, 180, R.string.photo_right, unit)
        };
        panLabel(unit).setText(R.string.photo_fit);
        clear();
    }

    private TextView panLabel(float unit) {
        TextView label = new TextView(getContext());
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        label.setTextSize(TypedValue.COMPLEX_UNIT_PX, unit * 27);
        label.setTextColor(0xfff4f4f4);
        label.setGravity(Gravity.CENTER);
        label.setSingleLine();
        panBar.addView(label, Math.round(252 * unit), LayoutParams.WRAP_CONTENT);
        return label;
    }

    private final class PanButton extends ImageView {
        final int key, dx, dy;
        final GradientDrawable flash = new GradientDrawable();
        final Runnable release = () -> setBackground(null);

        PanButton(int key, int dx, int dy, int degrees, int description, float unit) {
            super(PhotoViewer.this.getContext());
            this.key = key;
            this.dx = dx;
            this.dy = dy;
            flash.setShape(GradientDrawable.OVAL);
            flash.setColor(0xff815821);
            setContentDescription(getResources().getString(description));
            setImageResource(R.drawable.photo_back);
            setScaleType(ScaleType.FIT_CENTER);
            setRotation(degrees);
            int pad = Math.round(5 * unit);
            setPadding(pad, pad, pad, pad);
            int size = Math.round(76 * unit);
            panBar.addView(this, size, size);
            setOnClickListener(v -> move());
            setFocusable(false);
        }

        void refresh() {
            boolean available = view.canPan(dx, dy);
            setEnabled(available);
            setAlpha(available ? 1f : .32f);
        }

        void move() {
            if (!view.zoomed() || !isEnabled()) return;
            view.pan(dx * PhotoViewer.this.getWidth() * .10f, dy * PhotoViewer.this.getHeight() * .10f);
            applyTransform();
            setBackground(flash);
            removeCallbacks(release);
            postDelayed(release, 150);
        }
    }

    static TextView label(FrameLayout parent, boolean controls) {
        Context context = parent.getContext();
        TextView text = new TextView(context);
        float unit = context.getResources().getDisplayMetrics().widthPixels / 1920f;
        boolean full = parent instanceof PhotoViewer;
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        text.setTextSize(TypedValue.COMPLEX_UNIT_PX, unit * (controls ? 27 : full ? 34 : 29));
        text.setTextColor(controls ? 0xffdcefff : 0xffffffff);
        text.setSingleLine();
        text.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        text.setGravity(Gravity.CENTER);
        int pad = Math.round(22 * unit);
        text.setPadding(pad, pad / 2, pad, pad / 2);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xc5080c13);
        bg.setCornerRadius(16 * unit);
        text.setBackground(bg);
        int wrap = LayoutParams.WRAP_CONTENT;
        LayoutParams lp = new LayoutParams(wrap, wrap, Gravity.CENTER_HORIZONTAL | (controls ? Gravity.TOP : Gravity.BOTTOM));
        int margin = Math.round((full ? 50 : 26) * unit);
        lp.setMargins(margin, margin, margin, margin);
        parent.addView(text, lp);
        text.setVisibility(GONE);
        return text;
    }

    static void caption(TextView text, MovieEntry entry) {
        String name = null;
        if (entry != null && entry.kind == MovieEntry.Kind.PHOTO) {
            if (entry.sourceFile != null) name = entry.sourceFile.getLastPathSegment();
            if (TextUtils.isEmpty(name)) name = entry.title;
        }
        text.setText(name);
        text.setVisibility(TextUtils.isEmpty(name) ? GONE : VISIBLE);
    }

    void open(MovieEntry entry) {
        view.reset();
        image.setImageDrawable(null);
        caption(caption, entry);
        setVisibility(VISIBLE);
        requestFocus();
        showControls();
    }

    void display(Bitmap bitmap) {
        image.setImageBitmap(bitmap);
        applyTransform();
        showControls();
    }

    void clear() {
        removeCallbacks(hideHint);
        view.reset();
        image.setImageDrawable(null);
        caption(caption, null);
        hint.setVisibility(GONE);
        panBar.setVisibility(GONE);
        setVisibility(GONE);
    }

    private void showControls() {
        removeCallbacks(hideHint);
        panBar.setVisibility(view.zoomed() ? VISIBLE : GONE);
        if (view.zoomed()) {
            hint.setVisibility(GONE);
            zoomLabel.setText(getResources().getString(R.string.photo_zoomed, view.percent()));
            return;
        }
        hint.setText(getResources().getString(R.string.photo_controls, view.percent(), view.angle()));
        hint.setVisibility(VISIBLE);
        postDelayed(hideHint, 4200);
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        applyTransform();
    }

    private void applyTransform() {
        Drawable drawable = image.getDrawable();
        if (drawable == null || getWidth() == 0 || getHeight() == 0) return;
        int w = drawable.getIntrinsicWidth(), h = drawable.getIntrinsicHeight();
        view.fit(getWidth(), getHeight(), w, h);
        transform.setTranslate(-w * .5f, -h * .5f);
        transform.postRotate(view.angle());
        transform.postScale(view.scale, view.scale);
        transform.postTranslate(getWidth() * .5f + view.x, getHeight() * .5f + view.y);
        image.setImageMatrix(transform);
        if (view.zoomed()) for (PanButton button : arrows) button.refresh();
    }

    /** Only consume photo controls. The drawer still owns browsing, Back and OK at fit. */
    boolean key(int key, KeyEvent event) {
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        boolean initial = down && event.getRepeatCount() == 0;
        switch (key) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                if (!view.zoomed()) return false;
                if (initial) view.zoom(1);
                break;
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_ESCAPE:
                if (!view.zoomed()) return false;
                if (initial) view.fitToScreen();
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (view.zoomed()) {
                    if (down) for (PanButton button : arrows) if (button.key == key) button.move();
                    return true;
                } else if (key == KeyEvent.KEYCODE_DPAD_UP) {
                    if (initial) view.zoom(1);
                } else if (key == KeyEvent.KEYCODE_DPAD_DOWN) {
                    if (initial) view.rotate();
                } else return false;
                break;
            case KeyEvent.KEYCODE_ZOOM_IN:
            case KeyEvent.KEYCODE_ZOOM_OUT:
                if (initial) view.zoom(key == KeyEvent.KEYCODE_ZOOM_IN ? 1 : -1);
                break;
            case KeyEvent.KEYCODE_INFO:
                break;
            default: return false;
        }
        if (down) {
            applyTransform();
            showControls();
        }
        return true;
    }
}
