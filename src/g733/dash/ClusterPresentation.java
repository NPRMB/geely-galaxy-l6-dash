package g733.dash;

import android.app.Presentation;
import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Display;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;

/**
 * Native Android Presentation on displayId=1 hosting the active cluster theme HTML.
 * Supports dynamic theme switching, X/Y/W/H canvas geometry, test pattern, and pointer self-test.
 */
public final class ClusterPresentation extends Presentation {

    private final Context appCtx;
    private final ThemeManager themes;
    private WebView webView;
    private boolean testPatternOn;
    private String currentUrl;

    public ClusterPresentation(Context outerContext, Display display, ThemeManager themes) {
        super(outerContext, display);
        this.appCtx = outerContext.getApplicationContext();
        this.themes = themes;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        JSONObject cfg = themes.loadConfig();
        Window w = getWindow();
        if (w != null) {
            w.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY);
            w.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                    | WindowManager.LayoutParams.FLAG_FULLSCREEN);
            applyWindowBounds(w, cfg.optInt("x", 0), cfg.optInt("y", 0), cfg.optInt("w", 1920), cfg.optInt("h", 532));
        }
        webView = new WebView(getContext());
        webView.setBackgroundColor(Color.BLACK);
        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setAllowFileAccess(true);
        ws.setAllowUniversalAccessFromFileURLs(true);
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                if (themes.loadConfig().optBoolean("selfTestOnStart", true)) {
                    runSelfTest();
                }
            }
        });
        setContentView(webView);
        currentUrl = themes.resolveThemeUrl(themes.getActiveThemeId());
        webView.loadUrl(currentUrl);
    }

    private static void applyWindowBounds(Window w, int x, int y, int width, int height) {
        WindowManager.LayoutParams lp = w.getAttributes();
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = x;
        lp.y = y;
        int cw = (width >= 320 && width <= 1920) ? width : 1920;
        int ch = (height >= 120 && height <= 532) ? height : 532;
        lp.width = cw;
        lp.height = ch;
        w.setAttributes(lp);
    }

    public void applyBounds(int x, int y, int width, int height) {
        Window w = getWindow();
        if (w != null && isShowing()) {
            applyWindowBounds(w, x, y, width, height);
        }
    }

    public void loadTheme(String themeId) {
        currentUrl = themes.resolveThemeUrl(themeId);
        if (webView != null) {
            webView.loadUrl(currentUrl);
        }
    }

    public void reload() {
        loadTheme(themes.getActiveThemeId());
    }

    public void runSelfTest() {
        if (webView != null) {
            webView.evaluateJavascript("if(window.runSelfTest)window.runSelfTest();", null);
        }
    }

    public void toggleTestPattern() {
        testPatternOn = !testPatternOn;
        if (webView != null) {
            webView.evaluateJavascript("if(window.setTestPattern)window.setTestPattern(" + testPatternOn + ");", null);
        }
    }

    public WebView getWebView() {
        return webView;
    }

    public void pushJson(String json) {
        if (webView != null && isShowing()) {
            webView.evaluateJavascript("if(window.onData)window.onData(" + json + ");", null);
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (webView != null) {
            try { webView.destroy(); } catch (Throwable ignored) {}
            webView = null;
        }
    }
}
