package net.kdt.pojavlaunch.ui;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;

import net.kdt.pojavlaunch.R;

/** Shared motion helpers for the MCDL glass UI layer. */
public final class UiMotion {
    public static final long DURATION_PRESS = 120L;
    public static final long DURATION_RELEASE = 160L;
    public static final long DURATION_SHORT = 180L;
    public static final long DURATION_MEDIUM = 280L;
    public static final Interpolator EASE_OUT = new DecelerateInterpolator(2.2f);

    private UiMotion() {}

    /** Respect the system "Remove animations" / animator scale settings. */
    public static boolean animationsEnabled(Context context) {
        if (context == null) return false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                if (!android.animation.ValueAnimator.areAnimatorsEnabled()) return false;
            } catch (Throwable ignored) {}
        }
        try {
            float scale = Settings.Global.getFloat(
                    context.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
            return scale > 0f;
        } catch (Throwable ignored) {
            return true;
        }
    }

    public static float dp(Context context, float value) {
        return value * context.getResources().getDisplayMetrics().density;
    }

    /** Scales glass corners, blur and island size for small windows / split screen. */
    public static float adaptiveScale(Context context) {
        Configuration cfg = context.getResources().getConfiguration();
        int widthDp = cfg.screenWidthDp;
        int heightDp = cfg.screenHeightDp;
        if (widthDp <= 0 || heightDp <= 0) {
            DisplayMetrics dm = context.getResources().getDisplayMetrics();
            widthDp = Math.round(dm.widthPixels / dm.density);
            heightDp = Math.round(dm.heightPixels / dm.density);
        }
        int minDim = Math.min(widthDp, heightDp);
        if (minDim < 300) return 0.82f;
        if (minDim < 340) return 0.9f;
        return 1f;
    }

    /**
     * Adds focus/hover/press feedback while keeping click dispatch intact.
     * The touch listener returns false so rapid clicks are not swallowed or duplicated.
     */
    public static void installInteractive(final View view, boolean ring, final float ringRadiusDp) {
        if (view == null) return;
        final Context context = view.getContext();
        final Drawable ringDrawable;
        if (ring && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            ringDrawable = context.getDrawable(R.drawable.mcdl_focus_ring);
        } else {
            ringDrawable = null;
        }
        view.setOnFocusChangeListener((v, hasFocus) -> {
            animateScale(v, hasFocus ? 1.03f : 1f, hasFocus ? 2f : 0f, context, DURATION_SHORT);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                v.setForeground(hasFocus ? ringDrawable : null);
            }
        });
        view.setOnHoverListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_HOVER_ENTER) {
                animateScale(v, 1.02f, 1.5f, context, DURATION_SHORT);
            } else if (action == MotionEvent.ACTION_HOVER_EXIT && !v.isFocused()) {
                animateScale(v, 1f, 0f, context, DURATION_SHORT);
            }
            return false;
        });
        view.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                animateScale(v, 0.965f, 0f, context, DURATION_PRESS);
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                boolean focused = v.isFocused();
                animateScale(v, focused ? 1.03f : 1f, focused ? 2f : 0f, context, DURATION_RELEASE);
            }
            return false;
        });
    }

    private static void animateScale(View view, float scale, float elevationDp, Context context, long duration) {
        if (!animationsEnabled(context)) {
            view.setScaleX(scale);
            view.setScaleY(scale);
            view.setTranslationZ(dp(context, elevationDp));
            return;
        }
        view.animate()
                .scaleX(scale)
                .scaleY(scale)
                .translationZ(dp(context, elevationDp))
                .setDuration(duration)
                .setInterpolator(EASE_OUT)
                .start();
    }

    /** Light staggered fade/slide entrance. Skipped when animations are disabled. */
    public static void staggerIn(View... views) {
        if (views == null || views.length == 0) return;
        Context context = views[0].getContext();
        boolean animate = animationsEnabled(context);
        for (int i = 0; i < views.length; i++) {
            View view = views[i];
            if (view == null) continue;
            if (!animate) {
                view.setAlpha(1f);
                view.setTranslationY(0f);
                continue;
            }
            view.setAlpha(0f);
            view.setTranslationY(dp(context, 10f));
            view.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setStartDelay(i * 35L)
                    .setDuration(300L)
                    .setInterpolator(EASE_OUT)
                    .start();
        }
    }
}
