package g733.dash;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.Display;

/**
 * Foreground service hosting VHAL engine, HTTP API, main-screen overlay, and displayId=1 cluster.
 */
public final class DashService extends Service {

    private static final String TAG = "G733Dash";
    private static final String CH_ID = "g733_dash_channel";

    private static volatile DashService instance;

    private final SignalModel model = new SignalModel();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private ThemeManager themeManager;
    private VhalEngine vhalEngine;
    private EcarxAdaptClient adaptClient;
    private HttpApiServer httpServer;
    private OverlayController overlay;
    private ClusterPresentation cluster;
    private QnxClusterStreamer qnxStreamer;
    private SteeringKeyManager keyManager;
    private AmapBroadcastReceiver navReceiver;
    private volatile MainActivity attachedActivity;

    private final Runnable pushTick = new Runnable() {
        @Override
        public void run() {
            try {
                MainActivity act = attachedActivity != null ? attachedActivity : MainActivity.getActive();
                boolean hasMain = act != null;
                boolean hasOv = overlay != null && overlay.isShowing();
                boolean hasCl = cluster != null && cluster.isShowing();
                if (hasMain || hasOv || hasCl) {
                    String coreJson = model.buildSnapshotJson(false);
                    if (hasOv) overlay.pushJson(coreJson);
                    if (hasCl) cluster.pushJson(coreJson);
                    if (hasMain) {
                        String fullJson = model.buildSnapshotJson(true);
                        act.pushJson(fullJson);
                    }
                }
            } catch (Throwable ignored) {
            }
            mainHandler.postDelayed(this, 250);
        }
    };

    public static DashService getInstance() {
        return instance;
    }

    public SignalModel getModel() {
        return model;
    }

    public void attachActivity(MainActivity act) {
        this.attachedActivity = act;
    }

    public void detachActivity(MainActivity act) {
        if (this.attachedActivity == act) {
            this.attachedActivity = null;
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        startForegroundCompat();
        updateDisplaySummary();

        overlay = new OverlayController(this);
        themeManager = new ThemeManager(this);
        keyManager = new SteeringKeyManager(this, model, themeManager);
        model.setHwKeyListener(keyManager::onRawKey);
        navReceiver = new AmapBroadcastReceiver(model);
        navReceiver.register(this);
        syncConfigToModel(themeManager.loadConfig());
        httpServer = new HttpApiServer(this, model, themeManager, this);
        httpServer.start();

        vhalEngine = new VhalEngine(this, model);
        vhalEngine.start();
        adaptClient = new EcarxAdaptClient(this, model);
        adaptClient.start();

        if (OverlayController.isPersistedEnabled(this)) {
            setOverlayEnabled(true);
        }
        if (themeManager.loadConfig().optBoolean("autoStart", false)) {
            setClusterEnabled(true);
        }

        mainHandler.postDelayed(pushTick, 300);
        Log.i(TAG, "DashService created");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        mainHandler.removeCallbacks(pushTick);
        if (overlay != null) overlay.hide();
        hideCluster();
        if (httpServer != null) httpServer.stop();
        if (navReceiver != null) navReceiver.unregister(this);
        if (adaptClient != null) adaptClient.stop();
        if (vhalEngine != null) vhalEngine.stop();
        instance = null;
        super.onDestroy();
    }

    private void startForegroundCompat() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            NotificationChannel ch = new NotificationChannel(CH_ID, "G733 车辆数据采集", NotificationManager.IMPORTANCE_LOW);
            nm.createNotificationChannel(ch);
        }
        Notification n = new Notification.Builder(this, CH_ID)
                .setContentTitle("G733 能量中心运行中")
                .setContentText("纯只读 VHAL 实时采集")
                .setSmallIcon(android.R.drawable.ic_menu_compass)
                .build();
        startForeground(1001, n);
    }

    public void setOverlayEnabled(final boolean enable) {
        mainHandler.post(() -> {
            if (overlay != null) {
                overlay.setPersistedEnabled(enable);
            }
            if (enable) {
                if (!Settings.canDrawOverlays(this)) {
                    fixPermissions();
                }
                boolean ok = overlay.show();
                model.overlayEnabled = ok;
                if (!ok) model.lastError = "悬浮窗权限未授予，请点「一键补齐权限」";
            } else {
                overlay.hide();
                model.overlayEnabled = false;
            }
        });
    }

    public void setClusterEnabled(final boolean enable) {
        if (enable && !Settings.canDrawOverlays(this)) {
            new Thread(() -> {
                fixPermissionsSync();
                mainHandler.post(() -> {
                    boolean ok = showCluster();
                    model.clusterEnabled = ok;
                });
            }, "g733-cluster-perm").start();
            return;
        }
        mainHandler.post(() -> {
            if (enable) {
                boolean ok = showCluster();
                model.clusterEnabled = ok;
            } else {
                hideCluster();
                model.clusterEnabled = false;
            }
        });
    }

    public void toggleClusterTestPattern() {
        mainHandler.post(() -> {
            if (cluster == null || !cluster.isShowing()) {
                setClusterEnabled(true);
            }
            mainHandler.postDelayed(() -> {
                if (cluster != null) cluster.toggleTestPattern();
            }, 350);
        });
    }

    public void reloadPages() {
        mainHandler.post(() -> {
            if (overlay != null) overlay.reload();
            if (cluster != null) cluster.reload();
            MainActivity act = attachedActivity;
            if (act != null) act.reloadPage();
        });
    }

    public void reconnectVhal() {
        if (vhalEngine != null) {
            vhalEngine.reconnect();
        }
    }

    public String getThemesJson() {
        return themeManager != null ? themeManager.listThemesJson() : "[]";
    }

    public String getClusterConfigJson() {
        return themeManager != null ? themeManager.getConfigJson() : "{}";
    }

    public void applyTheme(final String themeId) {
        if (themeManager == null) return;
        themeManager.setActiveThemeId(themeId);
        model.activeThemeId = themeManager.getActiveThemeId();
        mainHandler.post(() -> {
            if (cluster != null && cluster.isShowing()) {
                cluster.loadTheme(model.activeThemeId);
            }
        });
    }

    public String importThemeBase64(String fileName, String base64) {
        if (themeManager == null) return "ERR:服务未就绪";
        return themeManager.importThemeBase64(fileName, base64);
    }

    public boolean deleteTheme(String themeId) {
        if (themeManager == null) return false;
        boolean ok = themeManager.deleteTheme(themeId);
        model.activeThemeId = themeManager.getActiveThemeId();
        mainHandler.post(() -> {
            if (cluster != null && cluster.isShowing()) {
                cluster.loadTheme(model.activeThemeId);
            }
        });
        return ok;
    }

    public void saveClusterConfig(String json) {
        if (themeManager == null) return;
        org.json.JSONObject cfg = themeManager.saveConfigJson(json);
        syncConfigToModel(cfg);
        if (keyManager != null) keyManager.reloadFromConfig(cfg);
        mainHandler.post(() -> {
            if (cluster != null && cluster.isShowing()) {
                int cw = cfg.optInt("w", 1920);
                int ch = cfg.optInt("h", 532);
                cluster.applyBounds(cfg.optInt("x", 0), cfg.optInt("y", 0), cw, ch);
                if (qnxStreamer != null && qnxStreamer.isRunning()) {
                    qnxStreamer.stop();
                    qnxStreamer.start(cfg.optInt("x", 0), cfg.optInt("y", 0), cw, ch);
                }
            }
        });
    }

    public void runClusterSelfTest() {
        mainHandler.post(() -> {
            if (cluster != null && cluster.isShowing()) {
                cluster.runSelfTest();
            }
        });
    }

    public boolean onHardwareKeyEvent(android.view.KeyEvent ev) {
        return keyManager != null && keyManager.onKeyEvent(ev);
    }

    public void startKeyLearn() {
        if (keyManager != null) keyManager.startLearn();
    }

    public void cancelKeyLearn() {
        if (keyManager != null) keyManager.cancelLearn();
    }

    public void resetDefaultKey() {
        if (keyManager != null) keyManager.resetDefaultKey();
    }

    private void syncConfigToModel(org.json.JSONObject cfg) {
        if (cfg == null) return;
        model.activeThemeId = cfg.optString("activeThemeId", ThemeManager.BUILTIN_GEELY_3DIAL);
        model.leftSlot = cfg.optString("leftSlot", "tpms_flow");
        model.nightAutoDim = cfg.optBoolean("nightAutoDim", true);
        model.blindSpotEnabled = cfg.optBoolean("blindSpotEnabled", false);
        model.bsLeftTurn = cfg.optBoolean("bsLeftTurn", true);
        model.bsRightTurn = cfg.optBoolean("bsRightTurn", true);
        model.bsHazard = cfg.optBoolean("bsHazard", false);
        model.bsReverse = cfg.optBoolean("bsReverse", false);
        model.bsDelaySec = cfg.optInt("bsDelaySec", 2);
    }

    public void fixPermissions() {
        new Thread(this::fixPermissionsSync, "g733-perms").start();
    }

    private void fixPermissionsSync() {
        try {
            String pkg = getPackageName();
            String cmd = "appops set " + pkg + " SYSTEM_ALERT_WINDOW allow; "
                    + "pm grant " + pkg + " android.permission.READ_EXTERNAL_STORAGE 2>/dev/null; "
                    + "pm grant " + pkg + " android.permission.WRITE_EXTERNAL_STORAGE 2>/dev/null; "
                    + "cmd notification allow_listener " + pkg + "/" + pkg + ".MediaMonitorService 2>/dev/null; "
                    + "mkdir -p /sdcard/Android/media/g733.dash";
            Process p = new ProcessBuilder("/system/xbin/su", "0", "sh", "-c", cmd).start();
            p.waitFor();
            model.lastError = "权限补齐执行完成 (exit=" + p.exitValue() + ")";
        } catch (Throwable t) {
            model.lastError = "su 0 补权限失败: " + t.getMessage();
        }
    }

    private boolean showCluster() {
        if (cluster != null && cluster.isShowing()) return true;
        DisplayManager dm = (DisplayManager) getSystemService(Context.DISPLAY_SERVICE);
        if (dm == null) return false;
        int wantId = themeManager != null ? themeManager.loadConfig().optInt("displayId", 1) : 1;
        Display target = null;
        for (Display d : dm.getDisplays()) {
            if (d.getDisplayId() == wantId) {
                target = d;
                break;
            }
        }
        if (target == null) {
            for (Display d : dm.getDisplays()) {
                if (d.getDisplayId() != Display.DEFAULT_DISPLAY) {
                    target = d;
                    break;
                }
            }
        }
        if (target == null) {
            model.lastError = "未检测到第二屏 (displayId=" + wantId + ")";
            return false;
        }
        try {
            cluster = new ClusterPresentation(this, target, themeManager);
            cluster.show();
            org.json.JSONObject cfg = themeManager != null ? themeManager.loadConfig() : new org.json.JSONObject();
            int cx = cfg.optInt("x", 0);
            int cy = cfg.optInt("y", 0);
            int cw = cfg.optInt("w", 1920);
            int ch = cfg.optInt("h", 532);
            if (qnxStreamer == null) {
                qnxStreamer = new QnxClusterStreamer(this, () -> cluster != null ? cluster.getWebView() : null,
                        msg -> model.lastError = msg);
            }
            qnxStreamer.start(cx, cy, cw, ch);
            model.lastError = "真仪表投屏已启动 (QNX dpy-2 " + cw + "x" + ch + ")";
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "ClusterPresentation show failed", t);
            model.lastError = "真仪表投屏启动失败: " + t.getMessage();
            cluster = null;
            return false;
        }
    }

    private void hideCluster() {
        if (qnxStreamer != null) {
            try { qnxStreamer.stop(); } catch (Throwable ignored) {}
        }
        if (cluster != null) {
            try { cluster.dismiss(); } catch (Throwable ignored) {}
            cluster = null;
        }
    }

    private void updateDisplaySummary() {
        try {
            DisplayManager dm = (DisplayManager) getSystemService(Context.DISPLAY_SERVICE);
            if (dm == null) return;
            StringBuilder sb = new StringBuilder("检测到屏幕: ");
            Display[] ds = dm.getDisplays();
            for (int i = 0; i < ds.length; i++) {
                if (i > 0) sb.append(" | ");
                sb.append("id=").append(ds[i].getDisplayId()).append("(").append(ds[i].getName()).append(")");
            }
            model.displaySummary = sb.toString();
        } catch (Throwable ignored) {
        }
    }
}
