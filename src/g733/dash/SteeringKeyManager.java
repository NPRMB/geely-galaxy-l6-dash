package g733.dash;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.KeyEvent;

import org.json.JSONObject;

/**
 * Steering-wheel blind-toggle state machine (100% read-only key observer).
 * - Default preset key: KEYCODE_MENU (82), also matches KEYCODE_MEDIA_TOP_MENU (226) until custom-learned.
 * - Learn mode: requires continuous hold >= 10,000 ms to bind a key (prevents accidental binding).
 * - Trigger mode: requires continuous hold >= 3,000 ms to toggle custom QNX cluster ON/OFF.
 * - Short presses are never consumed so OEM steering-wheel functions stay 100% intact.
 */
public final class SteeringKeyManager {

    private static final String TAG = "G733Key";
    public static final int DEFAULT_MENU_KEY = KeyEvent.KEYCODE_MENU; // 82
    public static final long LEARN_HOLD_MS = 10_000L;
    public static final long TRIGGER_HOLD_MS = 3_000L;

    private final DashService service;
    private final SignalModel model;
    private final ThemeManager themes;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private volatile int boundKeyCode = DEFAULT_MENU_KEY;
    private volatile boolean customBound = false;
    private volatile boolean enabled = true;

    private int activeDownCode = -1;
    private long activeDownTime = 0L;
    private boolean firedThisHold = false;

    private final Runnable holdTicker = new Runnable() {
        @Override
        public void run() {
            if (activeDownCode < 0) return;
            long elapsed = SystemClock.uptimeMillis() - activeDownTime;

            if (model.keyLearnActive) {
                model.keyLearnCode = activeDownCode;
                model.keyLearnHoldMs = (int) Math.min(LEARN_HOLD_MS, elapsed);
                double sec = Math.min(10.0, elapsed / 1000.0);
                model.keyLearnStatus = String.format("长按学习中 · 键码 %d (%.1fs / 10.0s)", activeDownCode, sec);
                if (elapsed >= LEARN_HOLD_MS && !firedThisHold) {
                    firedThisHold = true;
                    commitLearnedKey(activeDownCode);
                    return;
                }
                handler.postDelayed(this, 100);
            } else if (enabled && matchesBoundKey(activeDownCode)) {
                if (elapsed >= TRIGGER_HOLD_MS && !firedThisHold) {
                    firedThisHold = true;
                    boolean nextOn = !model.clusterEnabled;
                    Log.i(TAG, "Steering key " + activeDownCode + " held >=3s -> toggle cluster=" + nextOn);
                    service.setClusterEnabled(nextOn);
                    model.keyLearnStatus = "盲切触发：真仪表已" + (nextOn ? "开启" : "关闭");
                    return;
                }
                handler.postDelayed(this, 100);
            }
        }
    };

    public SteeringKeyManager(DashService service, SignalModel model, ThemeManager themes) {
        this.service = service;
        this.model = model;
        this.themes = themes;
        reloadFromConfig(themes.loadConfig());
    }

    public void reloadFromConfig(JSONObject cfg) {
        if (cfg == null) return;
        int savedCode = cfg.optInt("boundKeyCode", DEFAULT_MENU_KEY);
        if (savedCode > 0) boundKeyCode = savedCode;
        customBound = cfg.optBoolean("customKeyBound", false);
        enabled = !"off".equalsIgnoreCase(cfg.optString("keyBind", "menu"));
    }

    public void startLearn() {
        handler.post(() -> {
            activeDownCode = -1;
            firedThisHold = false;
            handler.removeCallbacks(holdTicker);
            model.keyLearnActive = true;
            model.keyLearnHoldMs = 0;
            model.keyLearnCode = 0;
            model.keyLearnStatus = "请长按方向盘目标按键超过 10 秒进行绑定...";
        });
    }

    public void cancelLearn() {
        handler.post(() -> {
            model.keyLearnActive = false;
            model.keyLearnHoldMs = 0;
            activeDownCode = -1;
            firedThisHold = false;
            handler.removeCallbacks(holdTicker);
            model.keyLearnStatus = "已取消按键学习（当前键码：" + boundKeyCode + "）";
        });
    }

    public void resetDefaultKey() {
        handler.post(() -> {
            model.keyLearnActive = false;
            model.keyLearnHoldMs = 0;
            boundKeyCode = DEFAULT_MENU_KEY;
            customBound = false;
            persistKey(DEFAULT_MENU_KEY, false);
            model.keyLearnStatus = "已恢复默认预设：菜单键 (KEYCODE_MENU=" + DEFAULT_MENU_KEY + ")";
        });
    }

    /**
     * Feed hardware KeyEvent from AccessibilityService or MainActivity.
     * Always returns false so OEM short-press behavior is never blocked.
     */
    public boolean onKeyEvent(KeyEvent ev) {
        if (ev == null) return false;
        onRawKey(ev.getAction(), ev.getKeyCode());
        return false;
    }

    /**
     * Thread-safe raw key entry point (fed directly by VHAL 0x11410A10 HW_KEY_INPUT
     * so blind toggle works even without AccessibilityService enabled).
     * action: 0 = ACTION_DOWN, 1 = ACTION_UP.
     */
    public void onRawKey(final int action, final int code) {
        if (code <= 0) return;
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post(() -> handleKeyOnMain(action, code));
        } else {
            handleKeyOnMain(action, code);
        }
    }

    private void handleKeyOnMain(int action, int code) {
        if (action == KeyEvent.ACTION_DOWN) {
            if (activeDownCode == code) return;
            activeDownCode = code;
            activeDownTime = SystemClock.uptimeMillis();
            firedThisHold = false;
            handler.removeCallbacks(holdTicker);
            if (model.keyLearnActive || (enabled && matchesBoundKey(code))) {
                handler.post(holdTicker);
            }
        } else if (action == KeyEvent.ACTION_UP) {
            if (activeDownCode == code) {
                long held = SystemClock.uptimeMillis() - activeDownTime;
                activeDownCode = -1;
                handler.removeCallbacks(holdTicker);
                if (model.keyLearnActive && !firedThisHold) {
                    model.keyLearnHoldMs = 0;
                    model.keyLearnStatus = String.format("按键 %d 仅按住 %.1fs（需 ≥10.0s），请继续长按重试", code, held / 1000.0);
                }
                firedThisHold = false;
            }
        }
    }

    private boolean matchesBoundKey(int code) {
        if (code == boundKeyCode) return true;
        // Before custom learning, accept both standard MENU (82) and MEDIA_TOP_MENU (226)
        return !customBound && boundKeyCode == DEFAULT_MENU_KEY && code == KeyEvent.KEYCODE_MEDIA_TOP_MENU;
    }

    private void commitLearnedKey(int code) {
        boundKeyCode = code;
        customBound = true;
        model.keyLearnActive = false;
        model.keyLearnHoldMs = (int) LEARN_HOLD_MS;
        model.keyLearnCode = code;
        persistKey(code, true);
        model.keyLearnStatus = "绑定成功！键码 " + code + "（日常长按 ≥3 秒开关真仪表）";
        Log.i(TAG, "Learned steering keyCode=" + code);
    }

    private void persistKey(int code, boolean custom) {
        try {
            JSONObject cfg = themes.loadConfig();
            cfg.put("boundKeyCode", code);
            cfg.put("customKeyBound", custom);
            cfg.put("keyBind", "menu");
            cfg.put("keyLongPressMs", (int) TRIGGER_HOLD_MS);
            themes.saveConfigJson(cfg.toString());
        } catch (Throwable ignored) {}
    }
}
