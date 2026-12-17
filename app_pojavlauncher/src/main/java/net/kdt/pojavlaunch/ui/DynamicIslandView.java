package net.kdt.pojavlaunch.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.hardware.input.InputManager;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import net.kdt.pojavlaunch.R;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;

/**
 * Collapsible dynamic-island status pill for the launcher.
 * Lives only in LauncherActivity (:launcher process), never over the game surface.
 */
public class DynamicIslandView extends LinearLayout {
    private static final String[] KERNELSU_PACKAGES = {
            "me.weishu.kernelsu", "com.rifsxd.ksunext"
    };

    private final TextView mSummary;
    private final TextView mDetails;
    private final GradientDrawable mBackground;
    private float mScale = 1f;
    private boolean mExpanded = false;
    private ValueAnimator mAnimator;
    private final GestureDetector mGestureDetector;
    private InputManager mInputManager;
    private boolean mListenerRegistered = false;

    private final InputManager.InputDeviceListener mDeviceListener = new InputManager.InputDeviceListener() {
        @Override public void onInputDeviceAdded(int deviceId) { refreshStatus(); }
        @Override public void onInputDeviceRemoved(int deviceId) { refreshStatus(); }
        @Override public void onInputDeviceChanged(int deviceId) { refreshStatus(); }
    };

    public DynamicIslandView(@NonNull Context context) {
        this(context, null);
    }

    public DynamicIslandView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        mScale = UiMotion.adaptiveScale(context);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        setPadding(dp(16), dp(7), dp(16), dp(7));
        setClickable(true);
        setFocusable(true);
        setFocusableInTouchMode(false);
        setElevation(dp(10));
        setClipToOutline(true);

        mBackground = new GradientDrawable();
        mBackground.setShape(GradientDrawable.RECTANGLE);
        mBackground.setColor(0xB80C1324);
        mBackground.setStroke(Math.max(1, dp(1)), 0x66FFFFFF);
        mBackground.setCornerRadius(dp(24));
        setBackground(mBackground);

        mSummary = new TextView(context);
        mSummary.setTextColor(0xFFFFFFFF);
        mSummary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f * mScale);
        mSummary.setTypeface(Typeface.DEFAULT_BOLD);
        mSummary.setSingleLine(true);
        mSummary.setGravity(Gravity.CENTER);
        mSummary.setIncludeFontPadding(false);
        addView(mSummary);

        mDetails = new TextView(context);
        mDetails.setTextColor(0xFFD8E4FF);
        mDetails.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f * mScale);
        mDetails.setGravity(Gravity.START);
        mDetails.setLineSpacing(dp(2), 1f);
        mDetails.setIncludeFontPadding(false);
        mDetails.setVisibility(GONE);
        LayoutParams detailsParams = new LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        detailsParams.topMargin = dp(6);
        addView(mDetails, detailsParams);

        mGestureDetector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(@NonNull MotionEvent e) { return true; }
            @Override public boolean onSingleTapUp(@NonNull MotionEvent e) {
                toggle();
                return true;
            }
            @Override public boolean onFling(@Nullable MotionEvent e1, @NonNull MotionEvent e2,
                                             float velocityX, float velocityY) {
                if (mExpanded && e1 != null && e2.getY() - e1.getY() > dp(20)) {
                    setExpanded(false, true);
                    return true;
                }
                return false;
            }
        });

        setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER
                    || keyCode == KeyEvent.KEYCODE_SPACE) {
                toggle();
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_ESCAPE && mExpanded) {
                setExpanded(false, true);
                return true;
            }
            return false;
        });

        mInputManager = (InputManager) context.getSystemService(Context.INPUT_SERVICE);
        UiMotion.installInteractive(this, true, 22f);
        refreshStatus();
    }

    private int dp(float value) {
        return Math.round(value * mScale * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (mInputManager != null && !mListenerRegistered) {
            try {
                mInputManager.registerInputDeviceListener(mDeviceListener, null);
                mListenerRegistered = true;
            } catch (Throwable ignored) {}
        }
        refreshStatus();
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelAnimator();
        if (mInputManager != null && mListenerRegistered) {
            try {
                mInputManager.unregisterInputDeviceListener(mDeviceListener);
            } catch (Throwable ignored) {}
            mListenerRegistered = false;
        }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        updateCorner();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        boolean handled = mGestureDetector.onTouchEvent(event);
        return handled || super.onTouchEvent(event);
    }

    @Override
    public boolean performClick() {
        toggle();
        return super.performClick();
    }

    /** Re-read the window configuration after rotation, split-screen or fold changes. */
    public void onWindowMetricsChanged() {
        float newScale = UiMotion.adaptiveScale(getContext());
        if (Math.abs(newScale - mScale) > 0.01f) {
            mScale = newScale;
            setPadding(dp(16), dp(7), dp(16), dp(7));
            mSummary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f * mScale);
            mDetails.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f * mScale);
            ViewGroup.LayoutParams dlp = mDetails.getLayoutParams();
            if (dlp instanceof LinearLayout.LayoutParams) {
                ((LinearLayout.LayoutParams) dlp).topMargin = dp(6);
                mDetails.setLayoutParams(dlp);
            }
            updateCorner();
        }
        refreshStatus();
    }

    private void toggle() {
        setExpanded(!mExpanded, true);
    }

    private void updateCorner() {
        int height = getHeight();
        float radius = mExpanded ? Math.min(dp(24), height / 2f) : height / 2f;
        if (radius <= 0) radius = dp(24);
        mBackground.setCornerRadius(radius);
        if (android.os.Build.VERSION.SDK_INT >= 21) {
            invalidateOutline();
        }
    }

    private void cancelAnimator() {
        if (mAnimator != null) {
            mAnimator.cancel();
            mAnimator = null;
        }
    }

    private int maxIslandWidth() {
        int windowWidth = getResources().getDisplayMetrics().widthPixels;
        if (getRootView() != null && getRootView().getWidth() > 0) {
            windowWidth = getRootView().getWidth();
        }
        return Math.max(dp(96), windowWidth - dp(32));
    }

    private void setExpanded(boolean expanded, boolean animate) {
        cancelAnimator();
        mExpanded = expanded;
        mDetails.setVisibility(expanded ? VISIBLE : GONE);
        mDetails.setAlpha(expanded ? 0f : 1f);

        int maxWidth = maxIslandWidth();
        measure(MeasureSpec.makeMeasureSpec(Math.max(maxWidth, dp(120)), MeasureSpec.AT_MOST),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        int targetWidth = Math.max(dp(96), Math.min(getMeasuredWidth(), maxWidth));
        int targetHeight = getMeasuredHeight();

        boolean canAnimate = animate && UiMotion.animationsEnabled(getContext()) && getWidth() > 0;
        if (!canAnimate) {
            ViewGroup.LayoutParams lp = getLayoutParams();
            lp.width = targetWidth;
            lp.height = targetHeight;
            setLayoutParams(lp);
            mDetails.setVisibility(expanded ? VISIBLE : GONE);
            mDetails.setAlpha(1f);
            updateCorner();
            updateAccessibility();
            return;
        }

        final int startWidth = getWidth();
        final int startHeight = getHeight();
        mDetails.setVisibility(VISIBLE);
        if (expanded) mDetails.setAlpha(0f);

        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(UiMotion.DURATION_MEDIUM);
        animator.setInterpolator(UiMotion.EASE_OUT);
        animator.addUpdateListener(a -> {
            float fraction = (Float) a.getAnimatedValue();
            int w = Math.round(startWidth + (targetWidth - startWidth) * fraction);
            int h = Math.round(startHeight + (targetHeight - startHeight) * fraction);
            ViewGroup.LayoutParams lp = getLayoutParams();
            if (lp.width != w || lp.height != h) {
                lp.width = w;
                lp.height = h;
                setLayoutParams(lp);
            }
            if (mExpanded) {
                mDetails.setAlpha(Math.min(1f, fraction * 1.6f));
            } else {
                mDetails.setAlpha(Math.max(0f, 1f - fraction * 1.8f));
            }
            updateCorner();
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                ViewGroup.LayoutParams lp = getLayoutParams();
                lp.width = targetWidth;
                lp.height = targetHeight;
                setLayoutParams(lp);
                mDetails.setVisibility(mExpanded ? VISIBLE : GONE);
                mDetails.setAlpha(1f);
                mAnimator = null;
                updateCorner();
            }
        });
        mAnimator = animator;
        animator.start();
    }

    private void updateAccessibility() {
        String summary = mSummary.getText().toString();
        setContentDescription(getContext().getString(R.string.mcdl_status_title) + ": " + summary);
    }

    /** Refresh all status values from real device state. */
    public void refreshStatus() {
        Context context = getContext();
        int keyboards = 0;
        int mice = 0;
        if (mInputManager != null) {
            try {
                for (int id : mInputManager.getInputDeviceIds()) {
                    InputDevice device = mInputManager.getInputDevice(id);
                    if (device == null) continue;
                    int sources = device.getSources();
                    if ((sources & InputDevice.SOURCE_KEYBOARD) == InputDevice.SOURCE_KEYBOARD) keyboards++;
                    boolean isMouse = (sources & InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE
                            || (sources & InputDevice.SOURCE_MOUSE_RELATIVE) == InputDevice.SOURCE_MOUSE_RELATIVE;
                    if (isMouse) mice++;
                }
            } catch (Throwable ignored) {}
        }

        boolean gyroAvailable = false;
        try {
            SensorManager sensorManager = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
            if (sensorManager != null) {
                gyroAvailable = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null;
            }
        } catch (Throwable ignored) {}

        String gyroSummary = context.getString(gyroAvailable
                ? R.string.mcdl_state_available : R.string.mcdl_state_unavailable);
        String gyroLine = context.getString(!gyroAvailable
                ? R.string.mcdl_status_gyro_absent
                : (LauncherPreferences.PREF_ENABLE_GYRO ? R.string.mcdl_status_gyro_on : R.string.mcdl_status_gyro_off));

        String keyboardLine = keyboards > 0
                ? context.getString(R.string.mcdl_status_keyboard_connected, keyboards)
                : context.getString(R.string.mcdl_status_keyboard_absent);
        String mouseLine = mice > 0
                ? context.getString(R.string.mcdl_status_mouse_connected, mice)
                : context.getString(R.string.mcdl_status_mouse_absent);

        int fpsLimit = 0;
        try {
            if (LauncherPreferences.DEFAULT_PREF != null) {
                fpsLimit = LauncherPreferences.DEFAULT_PREF.getInt("mcdl_max_fps", 0);
            }
        } catch (Throwable ignored) {}
        String fpsValue = fpsLimit > 0
                ? context.getString(R.string.mcdl_status_fps_value, fpsLimit)
                : context.getString(R.string.mcdl_status_fps_unset);
        String fpsLine = context.getString(R.string.mcdl_status_fps, fpsValue);

        String rootLine = context.getString(detectKernelSu()
                ? R.string.mcdl_status_root_installed : R.string.mcdl_status_root_absent);

        mSummary.setText(context.getString(R.string.mcdl_island_summary, keyboards, mice, gyroSummary));
        mDetails.setText(keyboardLine + "\n" + mouseLine + "\n"
                + context.getString(R.string.mcdl_status_capture_none) + "\n"
                + gyroLine + "\n" + fpsLine + "\n" + rootLine);
        if (!mExpanded && mAnimator == null) mDetails.setVisibility(GONE);
        updateAccessibility();

        if (getWidth() > 0 && mAnimator == null) {
            int maxWidth = maxIslandWidth();
            measure(MeasureSpec.makeMeasureSpec(Math.max(maxWidth, dp(120)), MeasureSpec.AT_MOST),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            int w = Math.max(dp(96), Math.min(getMeasuredWidth(), maxWidth));
            int h = getMeasuredHeight();
            ViewGroup.LayoutParams lp = getLayoutParams();
            if (lp.width != w || lp.height != h) {
                lp.width = w;
                lp.height = h;
                setLayoutParams(lp);
            }
            updateCorner();
        }
    }

    private boolean detectKernelSu() {
        PackageManager pm = getContext().getPackageManager();
        for (String pkg : KERNELSU_PACKAGES) {
            try {
                pm.getPackageInfo(pkg, 0);
                return true;
            } catch (PackageManager.NameNotFoundException ignored) {}
        }
        return false;
    }
}
