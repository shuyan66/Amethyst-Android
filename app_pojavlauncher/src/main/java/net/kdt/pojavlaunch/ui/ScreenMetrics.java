package net.kdt.pojavlaunch.ui;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.graphics.Rect;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;

import java.util.Locale;

/** Runtime screen metrics for the adaptive UI. No resolution is hardcoded. */
public final class ScreenMetrics {
    public int windowWidthPx;
    public int windowHeightPx;
    public int screenWidthPx;
    public int screenHeightPx;
    public int availableWidthPx;
    public int availableHeightPx;
    public int insetLeft;
    public int insetTop;
    public int insetRight;
    public int insetBottom;
    public int densityDpi;
    public float density;
    public float fontScale;
    public int orientation;
    public float refreshRate;
    public float physicalWidthIn;
    public float physicalHeightIn;
    public float diagonalIn;
    public boolean multiWindow;

    private ScreenMetrics() {}

    @SuppressWarnings("deprecation")
    public static ScreenMetrics capture(Context context) {
        ScreenMetrics m = new ScreenMetrics();
        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        m.density = dm.density;
        m.densityDpi = dm.densityDpi;
        m.fontScale = context.getResources().getConfiguration().fontScale;
        m.orientation = context.getResources().getConfiguration().orientation;
        if (context instanceof Activity) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                m.multiWindow = ((Activity) context).isInMultiWindowMode();
            }
        }

        WindowManager windowManager = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        Display display = null;
        if (windowManager != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                WindowMetrics metrics = windowManager.getCurrentWindowMetrics();
                Rect bounds = metrics.getBounds();
                m.windowWidthPx = bounds.width();
                m.windowHeightPx = bounds.height();
                WindowInsets insets = metrics.getWindowInsets();
                if (insets != null) {
                    Insets safe = insets.getInsets(
                            WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                    m.insetLeft = safe.left;
                    m.insetTop = safe.top;
                    m.insetRight = safe.right;
                    m.insetBottom = safe.bottom;
                }
                display = context.getDisplay();
            } else {
                DisplayMetrics windowDm = new DisplayMetrics();
                windowManager.getDefaultDisplay().getMetrics(windowDm);
                m.windowWidthPx = windowDm.widthPixels;
                m.windowHeightPx = windowDm.heightPixels;
                display = windowManager.getDefaultDisplay();
            }
        }

        if (display != null) {
            Display.Mode mode = display.getMode();
            if (mode != null) {
                m.screenWidthPx = mode.getPhysicalWidth();
                m.screenHeightPx = mode.getPhysicalHeight();
                m.refreshRate = mode.getRefreshRate();
            }
            DisplayMetrics real = new DisplayMetrics();
            display.getRealMetrics(real);
            if (m.screenWidthPx <= 0) m.screenWidthPx = real.widthPixels;
            if (m.screenHeightPx <= 0) m.screenHeightPx = real.heightPixels;
            if (m.refreshRate <= 0f) m.refreshRate = display.getRefreshRate();
            if (real.xdpi > 0f && real.ydpi > 0f) {
                m.physicalWidthIn = m.screenWidthPx / real.xdpi;
                m.physicalHeightIn = m.screenHeightPx / real.ydpi;
                m.diagonalIn = (float) Math.sqrt(
                        m.physicalWidthIn * m.physicalWidthIn + m.physicalHeightIn * m.physicalHeightIn);
            }
        }

        if (m.windowWidthPx <= 0) {
            m.windowWidthPx = context.getResources().getConfiguration().screenWidthDp * Math.max(1, Math.round(dm.density));
            m.windowHeightPx = context.getResources().getConfiguration().screenHeightDp * Math.max(1, Math.round(dm.density));
        }
        if (m.screenWidthPx <= 0) m.screenWidthPx = m.windowWidthPx;
        if (m.screenHeightPx <= 0) m.screenHeightPx = m.windowHeightPx;

        m.availableWidthPx = Math.max(0, m.windowWidthPx - m.insetLeft - m.insetRight);
        m.availableHeightPx = Math.max(0, m.windowHeightPx - m.insetTop - m.insetBottom);
        return m;
    }

    public static String describe(Context context) {
        ScreenMetrics m = capture(context);
        Locale locale = Locale.US;
        StringBuilder sb = new StringBuilder();
        sb.append("物理屏幕：").append(m.screenWidthPx).append(" × ").append(m.screenHeightPx).append(" px\n");
        sb.append("应用窗口：").append(m.windowWidthPx).append(" × ").append(m.windowHeightPx).append(" px\n");
        sb.append("可用区域：").append(m.availableWidthPx).append(" × ").append(m.availableHeightPx)
                .append(" px（安全边距 左").append(m.insetLeft).append(" 上").append(m.insetTop)
                .append(" 右").append(m.insetRight).append(" 下").append(m.insetBottom).append("）\n");
        sb.append("密度：").append(m.densityDpi).append(" dpi / density ").append(String.format(locale, "%.2f", m.density))
                .append(" / 字体缩放 ").append(String.format(locale, "%.2f", m.fontScale)).append("\n");
        sb.append("方向：").append(m.orientation == Configuration.ORIENTATION_LANDSCAPE ? "横屏" : "竖屏")
                .append(" / 多窗口：").append(m.multiWindow ? "是" : "否").append("\n");
        sb.append("刷新率：").append(String.format(locale, "%.2f", m.refreshRate)).append(" Hz\n");
        if (m.diagonalIn > 0f) {
            sb.append("物理尺寸：").append(String.format(locale, "%.1f × %.1f 英寸（对角线 %.1f 英寸）",
                    m.physicalWidthIn, m.physicalHeightIn, m.diagonalIn)).append("\n");
        } else {
            sb.append("物理尺寸：设备未提供 xdpi/ydpi\n");
        }
        sb.append("游戏渲染表面：由游戏运行时窗口与分辨率缩放决定，不与应用窗口混用");
        return sb.toString();
    }
}
