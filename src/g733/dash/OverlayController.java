package g733.dash;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.FrameLayout;

/**
 * Draggable floating HUD pill on main display (displayId=0).
 */
public final class OverlayController {

    private static final String PREFS = "g733_overlay_prefs";
    private static final String KEY_X = "overlay_x";
    private static final String KEY_Y = "overlay_y";
    private static final String KEY_ENABLED = "overlay_was_open";

    private final Context ctx;
    private final WindowManager wm;
    private FrameLayout container;
    private WebView webView;
    private WindowManager.LayoutParams lp;
    private boolean showing;

    public OverlayController(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.wm = (WindowManager) this.ctx.getSystemService(Context.WINDOW_SERVICE);
    }

    public boolean isShowing() {
        return showing;
    }

    public static boolean isPersistedEnabled(Context c) {
        return c.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_ENABLED, false);
    }

    public void setPersistedEnabled(boolean on) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ENABLED, on)
                .apply();
    }

    private void savePosition(int x, int y) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putInt(KEY_X, x)
                .putInt(KEY_Y, y)
                .apply();
    }

    public boolean show() {
        if (showing) return true;
        if (!Settings.canDrawOverlays(ctx)) return false;

        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        int savedX = Math.max(0, Math.min(1360, sp.getInt(KEY_X, 450)));
        int savedY = Math.max(0, Math.min(1840, sp.getInt(KEY_Y, 40)));

        lp = new WindowManager.LayoutParams(
                540,
                84,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = savedX;
        lp.y = savedY;

        container = new FrameLayout(ctx);
        webView = new WebView(ctx);
        webView.setBackgroundColor(Color.TRANSPARENT);
        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setAllowFileAccess(true);
        webView.loadUrl(ConfigStore.resolveUrl(ctx, "ui-overlay.html"));

        // Touch drag overlay position
        webView.setOnTouchListener(new View.OnTouchListener() {
            int startX, startY;
            float touchX, touchY;
            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                switch (ev.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = lp.x; startY = lp.y;
                        touchX = ev.getRawX(); touchY = ev.getRawY();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        lp.x = Math.max(0, Math.min(1360, startX + (int) (ev.getRawX() - touchX)));
                        lp.y = Math.max(0, Math.min(1840, startY + (int) (ev.getRawY() - touchY)));
                        try { wm.updateViewLayout(container, lp); } catch (Throwable ignored) {}
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        savePosition(lp.x, lp.y);
                        return true;
                }
                return false;
            }
        });

        container.addView(webView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        wm.addView(container, lp);
        showing = true;
        return true;
    }

    public void hide() {
        if (!showing) return;
        try {
            if (container != null) wm.removeView(container);
        } catch (Throwable ignored) {}
        try {
            if (webView != null) webView.destroy();
        } catch (Throwable ignored) {}
        webView = null;
        container = null;
        showing = false;
    }

    public void reload() {
        if (webView != null) {
            webView.loadUrl(ConfigStore.resolveUrl(ctx, "ui-overlay.html"));
        }
    }

    public void pushJson(String json) {
        if (showing && webView != null) {
            webView.evaluateJavascript("if(window.onData)window.onData(" + json + ");", null);
        }
    }
}
