package com.anticonfusion.cinemahome;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextClock;
import android.widget.TextView;

import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** Cinema composition, scaled from 1920 x 1080. Keep Home's live clocks, status labels and shortcut listeners. */
final class CinemaHeader {
    private final float scale;

    static boolean enabled(Context context) {
        return context.getResources().getBoolean(R.bool.cinema_layout);
    }

    private final Wash wash;
    void setDriveAvailable(boolean value) { wash.drive = value; wash.invalidate(); }
    void setMoreApps(boolean value) { wash.more = value; wash.invalidate(); }

    static CinemaHeader install(FrameLayout root) {
        return new CinemaHeader(root);
    }

    private CinemaHeader(FrameLayout root) {
        scale = root.getResources().getDisplayMetrics().widthPixels / 1920f;
        wash = new Wash(root.getContext());
        root.addView(wash, root.indexOfChild(root.findViewById(R.id.ambient)));

        LinearLayout block = root.findViewById(R.id.leftBlock);
        RelativeLayout header = (RelativeLayout) block.getParent();
        LinearLayout content = (LinearLayout) header.getParent();
        // The large clock floats behind the grid and doesn't consume any of its vertical space.
        header.removeView(block);
        FrameLayout.LayoutParams position = new FrameLayout.LayoutParams(px(875), WRAP_CONTENT);
        position.leftMargin = px(965);
        position.topMargin = px(257);
        root.addView(block, root.indexOfChild(content), position);
        block.setGravity(Gravity.CENTER_HORIZONTAL);
        TextClock clock = root.findViewById(R.id.clock);
        LinearLayout row = (LinearLayout) clock.getParent();
        row.setGravity(Gravity.CENTER_HORIZONTAL);
        text(clock, 190, 0xffffffff, -.042f);
        TextClock period = root.findViewById(R.id.ampm);
        text(period, 38, 0xffc4e4fa, .079f);
        period.setLayoutParams(item(WRAP_CONTENT, WRAP_CONTENT, 24));
        TextClock date = root.findViewById(R.id.date);
        date.setFormat12Hour("EEEE, d MMMM");
        date.setFormat24Hour("EEEE, d MMMM");
        date.setAllCaps(false);
        text(date, 32, 0xffc4cbd5, .034f);
        LinearLayout dateGroup = (LinearLayout) date.getParent();
        dateGroup.setGravity(Gravity.CENTER_HORIZONTAL);
        ((LinearLayout.LayoutParams) dateGroup.getLayoutParams()).gravity = Gravity.CENTER_HORIZONTAL;

        LinearLayout buttons = root.findViewById(R.id.topButtons);
        RelativeLayout.LayoutParams bar = new RelativeLayout.LayoutParams(WRAP_CONTENT, px(68));
        bar.addRule(RelativeLayout.ALIGN_PARENT_RIGHT);
        bar.rightMargin = px(99) - content.getPaddingRight();
        bar.topMargin = px(64) - content.getPaddingTop();
        buttons.setLayoutParams(bar);
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        TextView wifi = root.findViewById(R.id.connectedWifiName);
        TextView bluetooth = root.findViewById(R.id.connectedBluetoothName);
        LinearLayout status = (LinearLayout) wifi.getParent();
        status.setOrientation(LinearLayout.HORIZONTAL);
        status.setLayoutParams(item(WRAP_CONTENT, WRAP_CONTENT, 0));
        connection(root, wifi, R.drawable.ic_wifi, 0);
        connection(root, bluetooth, R.drawable.ic_bluetooth_shortcut, 32);
        View divider = new View(root.getContext());
        divider.setBackgroundColor(0x47ffffff);
        status.addView(divider, item(Math.max(1, px(1)), px(35), 32));
        shortcut(root.findViewById(R.id.btnSettings), 32);
    }

    private void connection(View root, TextView label, int drawable, int gap) {
        label.setLayoutParams(item(WRAP_CONTENT, px(35), gap));
        label.setMaxWidth(px(420));
        text(label, 25, 0xffe1e7ef, .008f);
        label.setCompoundDrawablePadding(px(13));
        label.setCompoundDrawables(icon(root, drawable), null, null, null);
    }

    private int px(int value) {
        return Math.round(value * scale);
    }

    private LinearLayout.LayoutParams item(int width, int height, int gap) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(width, height);
        params.setMarginStart(px(gap));
        return params;
    }

    private void text(TextView view, int size, int color, float spacing) {
        view.setIncludeFontPadding(false);
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * scale);
        view.setTextColor(color);
        view.setLetterSpacing(spacing);
    }

    private Drawable icon(View root, int id) {
        Drawable drawable = root.getContext().getDrawable(id).mutate();
        drawable.setTint(0xffe1e7ef);
        drawable.setBounds(0, 0, px(33), px(33));
        return drawable;
    }

    private void shortcut(TextView button, int gap) {
        if (button.length() > 0) button.setContentDescription(button.getText());
        button.setText(null);
        button.setLayoutParams(item(px(68), px(68), gap));
        int[] focused = {android.R.attr.state_focused};
        int[] normal = {};
        StateListDrawable background = new StateListDrawable();
        GradientDrawable selected = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xffffffff, 0xffdcf1ff});
        selected.setShape(GradientDrawable.OVAL);
        selected.setStroke(px(3), 0xffbdeaff);
        background.addState(focused, selected);
        GradientDrawable idle = new GradientDrawable();
        idle.setShape(GradientDrawable.OVAL);
        idle.setColor(0x0fffffff);
        idle.setStroke(Math.max(1, px(1)), 0x21ffffff);
        background.addState(normal, idle);
        button.setBackground(background);
        button.setCompoundDrawableTintList(new ColorStateList(new int[][]{focused, normal},
                new int[]{0xff122131, 0xffe1e7ef}));
        Drawable icon = button.getCompoundDrawablesRelative()[0];
        icon.setBounds(0, 0, px(33), px(33));
        button.setCompoundDrawablesRelative(icon, null, null, null);
        button.setCompoundDrawablePadding(0);
        button.setPaddingRelative((px(68) - px(33)) / 2, 0, 0, 0);
    }

    private static final class Wash extends View {
        private boolean drive, more;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Shader side = new LinearGradient(0, 0, 1920, 0,
                new int[]{0x00050810, 0x36050810, 0xff060910},
                new float[]{.30f, .43f, .79f}, Shader.TileMode.CLAMP);
        private final Shader glow = new RadialGradient(1613, 594, 867,
                0x7020384d, 0x0020384d, Shader.TileMode.CLAMP);
        private final Shader base = new LinearGradient(0, 1080, 0, 0,
                new int[]{0xff040810, 0xeb040810, 0xab04080f, 0x0004080f},
                new float[]{0, .06f, .22f, .48f}, Shader.TileMode.CLAMP);

        Wash(Context context) {
            super(context);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override protected void onDraw(Canvas canvas) {
            canvas.save();
            canvas.scale(getWidth() / 1920f, getHeight() / 1080f);
            paint.setShader(side);
            canvas.drawRect(0, 0, 1920, 1080, paint);
            canvas.save();
            canvas.scale(1, .368f, 1613, 594);
            paint.setShader(glow);
            canvas.drawRect(746, -273, 1920, 1461, paint);
            canvas.restore();
            paint.setShader(base);
            canvas.drawRect(0, 561, 1920, 1080, paint);
            if (drive || more) {
                paint.setShader(null);
                paint.setColor(0xb3ffffff);
                paint.setStrokeWidth(3f);
                canvas.drawLine(945, 1010, 961, 1024, paint);
                canvas.drawLine(959, 1024, 975, 1010, paint);
                paint.setColor(0xffffffff);
            }
            canvas.restore();
        }
    }
}
