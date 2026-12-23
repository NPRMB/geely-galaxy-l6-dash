package g733.dash;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

/**
 * Main UI Activity hosting ui-main.html (NOS Energy Center + Custom Gauges + 2119 Props Browser).
 */
public final class MainActivity extends Activity {

    private static volatile MainActivity sActive;
    private WebView webView;

    public static MainActivity getActive() {
        return sActive;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sActive = this;

        Intent svc = new Intent(this, DashService.class);
        startForegroundService(svc);

        webView = new WebView(this);
        webView.setBackgroundColor(Color.parseColor("#080D16"));
        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setAllowFileAccess(true);
        ws.setAllowUniversalAccessFromFileURLs(true);
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                DashService svc = DashService.getInstance();
                if (svc != null) {
                    pushJson(svc.getModel().buildSnapshotJson(true));
                }
            }
        });
        webView.addJavascriptInterface(new JsBridge(), "G733Bridge");
        setContentView(webView);

        webView.loadUrl(ConfigStore.resolveUrl(this, "ui-main.html"));
    }

    @Override
    protected void onResume() {
        super.onResume();
        sActive = this;
        DashService svc = DashService.getInstance();
        if (svc != null) {
            svc.attachActivity(this);
        }
    }

    @Override
    protected void onPause() {
        if (sActive == this) sActive = null;
        DashService svc = DashService.getInstance();
        if (svc != null) {
            svc.detachActivity(this);
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (sActive == this) sActive = null;
        DashService svc = DashService.getInstance();
        if (svc != null) {
            svc.detachActivity(this);
        }
        if (webView != null) {
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }

    public void pushJson(final String json) {
        if (webView != null) {
            webView.evaluateJavascript("if(window.onData)window.onData(" + json + ");", null);
        }
    }

    public void reloadPage() {
        if (webView != null) {
            webView.loadUrl(ConfigStore.resolveUrl(this, "ui-main.html"));
        }
    }

    private final class JsBridge {
        @JavascriptInterface
        public void setOverlayEnabled(boolean on) {
            DashService s = DashService.getInstance();
            if (s != null) s.setOverlayEnabled(on);
        }

        @JavascriptInterface
        public void setClusterEnabled(boolean on) {
            DashService s = DashService.getInstance();
            if (s != null) s.setClusterEnabled(on);
        }

        @JavascriptInterface
        public void toggleClusterTestPattern() {
            DashService s = DashService.getInstance();
            if (s != null) s.toggleClusterTestPattern();
        }

        @JavascriptInterface
        public void reloadPages() {
            DashService s = DashService.getInstance();
            if (s != null) s.reloadPages();
        }

        @JavascriptInterface
        public void fixPermissions() {
            DashService s = DashService.getInstance();
            if (s != null) s.fixPermissions();
        }

        @JavascriptInterface
        public void reconnectVhal() {
            DashService s = DashService.getInstance();
            if (s != null) s.reconnectVhal();
        }

        @JavascriptInterface
        public String getThemesJson() {
            DashService s = DashService.getInstance();
            return s != null ? s.getThemesJson() : "[]";
        }

        @JavascriptInterface
        public void applyTheme(String id) {
            DashService s = DashService.getInstance();
            if (s != null) s.applyTheme(id);
        }

        @JavascriptInterface
        public String importThemeBase64(String fileName, String base64) {
            DashService s = DashService.getInstance();
            return s != null ? s.importThemeBase64(fileName, base64) : "ERR:服务未就绪";
        }

        @JavascriptInterface
        public boolean deleteTheme(String id) {
            DashService s = DashService.getInstance();
            return s != null && s.deleteTheme(id);
        }

        @JavascriptInterface
        public String getClusterConfigJson() {
            DashService s = DashService.getInstance();
            return s != null ? s.getClusterConfigJson() : "{}";
        }

        @JavascriptInterface
        public void saveClusterConfig(String json) {
            DashService s = DashService.getInstance();
            if (s != null) s.saveClusterConfig(json);
        }

        @JavascriptInterface
        public void runClusterSelfTest() {
            DashService s = DashService.getInstance();
            if (s != null) s.runClusterSelfTest();
        }

        @JavascriptInterface
        public void startKeyLearn() {
            DashService s = DashService.getInstance();
            if (s != null) s.startKeyLearn();
        }

        @JavascriptInterface
        public void cancelKeyLearn() {
            DashService s = DashService.getInstance();
            if (s != null) s.cancelKeyLearn();
        }

        @JavascriptInterface
        public void resetDefaultKey() {
            DashService s = DashService.getInstance();
            if (s != null) s.resetDefaultKey();
        }
    }

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent event) {
        DashService s = DashService.getInstance();
        if (s != null) s.onHardwareKeyEvent(event);
        return super.dispatchKeyEvent(event);
    }
}
