package com.sam.videoplayer;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.shape.CornerFamily;
import com.google.android.material.shape.MaterialShapeDrawable;
import com.google.android.material.shape.ShapeAppearanceModel;

/**
 * v1.29: Material 3 Expressive design tokens and the small view factories every screen uses.
 * Colour roles, the expressive type scale, the shape scale and spring motion live here so the
 * screens stay consistent and the look can be changed in one place.
 */
public class Ui {

    // ---------------------------------------------------------------- colour roles (dark, expressive)
    public static final int PRIMARY = Color.parseColor("#CFBCFF");
    public static final int ON_PRIMARY = Color.parseColor("#381E72");
    public static final int PRIMARY_CONTAINER = Color.parseColor("#4F378B");
    public static final int ON_PRIMARY_CONTAINER = Color.parseColor("#EADDFF");
    public static final int SECONDARY_CONTAINER = Color.parseColor("#4A4458");
    public static final int ON_SECONDARY_CONTAINER = Color.parseColor("#E8DEF8");
    public static final int TERTIARY = Color.parseColor("#7FF8E3");
    public static final int ON_TERTIARY = Color.parseColor("#00382F");
    public static final int TERTIARY_CONTAINER = Color.parseColor("#005045");
    public static final int ON_TERTIARY_CONTAINER = Color.parseColor("#7FF8E3");
    public static final int SURFACE = Color.parseColor("#0F1115");
    public static final int ON_SURFACE = Color.parseColor("#E6E1E5");
    public static final int ON_SURFACE_VARIANT = Color.parseColor("#CAC4D0");
    public static final int SURFACE_CONTAINER_LOWEST = Color.parseColor("#0A0A0E");
    public static final int SURFACE_CONTAINER_LOW = Color.parseColor("#14141A");
    public static final int SURFACE_CONTAINER = Color.parseColor("#1A1A22");
    public static final int SURFACE_CONTAINER_HIGH = Color.parseColor("#24242E");
    public static final int SURFACE_CONTAINER_HIGHEST = Color.parseColor("#2E2E3A");
    public static final int OUTLINE = Color.parseColor("#938F99");
    public static final int OUTLINE_VARIANT = Color.parseColor("#49454F");
    public static final int ERROR = Color.parseColor("#FFB4AB");

    // ---------------------------------------------------------------- shape scale
    public static final float SHAPE_XS = 4, SHAPE_S = 8, SHAPE_M = 12, SHAPE_L = 16, SHAPE_XL = 28;

    // ---------------------------------------------------------------- expressive type scale (sp)
    public static final float DISPLAY_SMALL = 36, HEADLINE_MEDIUM = 28, HEADLINE_SMALL = 24,
            TITLE_LARGE = 22, TITLE_MEDIUM = 16, BODY_LARGE = 16, BODY_MEDIUM = 14,
            LABEL_LARGE = 14, LABEL_MEDIUM = 12, LABEL_SMALL = 11;

    // ---------------------------------------------------------------- motion
    /** Material 3 emphasized decelerate: fast start, long soft landing. */
    public static final Interpolator EMPHASIZED_DECELERATE = new PathInterpolator(0.05f, 0.7f, 0.1f, 1f);
    /** Material 3 emphasized accelerate: slow build, quick exit. */
    public static final Interpolator EMPHASIZED_ACCELERATE = new PathInterpolator(0.3f, 0f, 0.8f, 0.15f);
    public static final Interpolator EMPHASIZED = new PathInterpolator(0.2f, 0f, 0f, 1f);
    public static final long DUR_SHORT2 = 180, DUR_MEDIUM1 = 250, DUR_MEDIUM2 = 320, DUR_LONG2 = 480;

    // ---------------------------------------------------------------- typefaces
    public static Typeface medium(Context c) { return Typeface.create("sans-serif-medium", Typeface.NORMAL); }
    public static Typeface bold(Context c) { return Typeface.create("sans-serif", Typeface.BOLD); }
    public static Typeface regular(Context c) { return Typeface.create("sans-serif", Typeface.NORMAL); }

    // ---------------------------------------------------------------- shapes
    /** Rounded container from the shape scale (dp). */
    public static MaterialShapeDrawable rounded(Context c, int color, float radiusDp) {
        ShapeAppearanceModel m = ShapeAppearanceModel.builder()
                .setAllCorners(CornerFamily.ROUNDED, dp(c, radiusDp)).build();
        MaterialShapeDrawable d = new MaterialShapeDrawable(m);
        d.setFillColor(android.content.res.ColorStateList.valueOf(color));
        return d;
    }

    /** Expressive pill: fully rounded ends. */
    public static MaterialShapeDrawable pill(Context c, int color) {
        return rounded(c, color, 100f);
    }

    /** Expressive arch: big top corners, small bottom corners. */
    public static MaterialShapeDrawable arch(Context c, int color) {
        ShapeAppearanceModel m = ShapeAppearanceModel.builder()
                .setTopLeftCorner(CornerFamily.ROUNDED, dp(c, 26))
                .setTopRightCorner(CornerFamily.ROUNDED, dp(c, 26))
                .setBottomLeftCorner(CornerFamily.ROUNDED, dp(c, 6))
                .setBottomRightCorner(CornerFamily.ROUNDED, dp(c, 6)).build();
        MaterialShapeDrawable d = new MaterialShapeDrawable(m);
        d.setFillColor(android.content.res.ColorStateList.valueOf(color));
        return d;
    }

    /** Expressive cut corner: three rounded corners and one clipped corner. */
    public static MaterialShapeDrawable cut(Context c, int color) {
        ShapeAppearanceModel m = ShapeAppearanceModel.builder()
                .setTopLeftCorner(CornerFamily.ROUNDED, dp(c, 18))
                .setTopRightCorner(CornerFamily.CUT, dp(c, 18))
                .setBottomLeftCorner(CornerFamily.ROUNDED, dp(c, 18))
                .setBottomRightCorner(CornerFamily.ROUNDED, dp(c, 18)).build();
        MaterialShapeDrawable d = new MaterialShapeDrawable(m);
        d.setFillColor(android.content.res.ColorStateList.valueOf(color));
        return d;
    }

    public static int dp(Context c, float v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    // ---------------------------------------------------------------- text factories
    public static TextView text(Context c, CharSequence s, float sp, int color, Typeface tf) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(tf);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setIncludeFontPadding(false);
        return t;
    }

    public static TextView title(Context c, CharSequence s) {
        TextView t = text(c, s, TITLE_LARGE, ON_SURFACE, medium(c));
        t.setLetterSpacing(0f);
        return t;
    }

    public static TextView label(Context c, CharSequence s) {
        return text(c, s, LABEL_LARGE, ON_SURFACE_VARIANT, medium(c));
    }

    // ---------------------------------------------------------------- icon buttons
    /**
     * A tonal icon button: the M3 filled/tonal shape, 48dp minimum touch target.
     * sizeDp is the visual circle, touch target is padded out to at least 48dp.
     */
    public static ImageView iconButton(Context c, int res, int sizeDp, int bgColor, int tint, float radiusDp) {
        ImageView iv = new ImageView(c);
        iv.setImageResource(res);
        int pad = dp(c, sizeDp * 0.24f);
        iv.setPadding(pad, pad, pad, pad);
        iv.setBackground(radiusDp >= 100 ? pill(c, bgColor) : rounded(c, bgColor, radiusDp));
        iv.setColorFilter(tint);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        pressSpring(iv);
        return iv;
    }

    public static ImageView iconButton(Context c, int res, int sizeDp, int bgColor, int tint) {
        return iconButton(c, res, sizeDp, bgColor, tint, 100f);
    }

    /** Plain icon with no container, still spring-pressed. */
    public static ImageView icon(Context c, int res, int sizeDp, int tint) {
        ImageView iv = new ImageView(c);
        iv.setImageResource(res);
        int pad = dp(c, sizeDp * 0.2f);
        iv.setPadding(pad, pad, pad, pad);
        iv.setColorFilter(tint);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        pressSpring(iv);
        return iv;
    }

    // ---------------------------------------------------------------- motion helpers
    /** Expressive press feedback: the surface gives a little under the finger and springs back. */
    public static void pressSpring(View v) {
        v.setOnTouchListener((view, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    springTo(view, DynamicAnimation.SCALE_X, 0.92f);
                    springTo(view, DynamicAnimation.SCALE_Y, 0.92f);
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    springTo(view, DynamicAnimation.SCALE_X, 1f);
                    springTo(view, DynamicAnimation.SCALE_Y, 1f);
                    break;
            }
            return false;
        });
    }

    public static void springTo(View v, DynamicAnimation.ViewProperty prop, float to) {
        try {
            SpringForce f = new SpringForce(to)
                    .setDampingRatio(SpringForce.DAMPING_RATIO_LOW_BOUNCY)
                    .setStiffness(SpringForce.STIFFNESS_MEDIUM);
            SpringAnimation a = new SpringAnimation(v, prop);
            a.setSpring(f);
            a.setStartVelocity(0f);
            a.start();
        } catch (Throwable ignored) {
        }
    }

    // ---------------------------------------------------------------- dialog
    public static MaterialAlertDialogBuilder dialog(Context c) {
        return new MaterialAlertDialogBuilder(c);
    }

    // ---------------------------------------------------------------- misc
    public static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public static void pad(View v, Context c, int l, int t, int r, int b) {
        v.setPadding(dp(c, l), dp(c, t), dp(c, r), dp(c, b));
    }
}
