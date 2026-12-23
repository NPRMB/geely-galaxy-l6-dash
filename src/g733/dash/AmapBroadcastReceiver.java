package g733.dash;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.util.Log;

/**
 * Strictly read-only Amap Auto / Minimap navigation broadcast receiver.
 * Listens to standard AUTONAVI_STANDARD_BROADCAST_SEND (KEY_TYPE=10001 guide info,
 * KEY_TYPE=10019 nav state) without Root, Frida, or any invasive hooks.
 */
public final class AmapBroadcastReceiver extends BroadcastReceiver {

    private static final String TAG = "G733Nav";
    public static final String ACTION_AMAP = "AUTONAVI_STANDARD_BROADCAST_SEND";

    private final SignalModel model;
    private boolean registered = false;

    public AmapBroadcastReceiver(SignalModel model) {
        this.model = model;
    }

    public void register(Context ctx) {
        if (registered || ctx == null) return;
        try {
            IntentFilter f = new IntentFilter(ACTION_AMAP);
            ctx.registerReceiver(this, f);
            registered = true;
            Log.i(TAG, "Registered read-only Amap broadcast receiver");
        } catch (Throwable t) {
            Log.w(TAG, "Register Amap receiver failed", t);
        }
    }

    public void unregister(Context ctx) {
        if (!registered || ctx == null) return;
        try {
            ctx.unregisterReceiver(this);
        } catch (Throwable ignored) {}
        registered = false;
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !ACTION_AMAP.equals(intent.getAction())) return;
        try {
            int keyType = intent.getIntExtra("KEY_TYPE", 0);
            if (keyType == 10001) {
                // Standard TBT guidance info
                model.navActive = true;
                model.navIcon = intent.getIntExtra("ICON", 0);
                model.navSegRemainM = intent.getIntExtra("SEG_REMAIN_DIS", 0);
                model.navRouteRemainM = intent.getIntExtra("ROUTE_REMAIN_DIS", 0);
                model.navRouteRemainSec = intent.getIntExtra("ROUTE_REMAIN_TIME", 0);
                int spd = intent.getIntExtra("LIMITED_SPEED", 0);
                if (spd <= 0) spd = intent.getIntExtra("CAMERA_SPEED", 0);
                model.navLimitSpd = spd;
                String cur = intent.getStringExtra("CUR_ROAD_NAME");
                String next = intent.getStringExtra("NEXT_ROAD_NAME");
                if (cur != null) model.navRoadName = cur;
                if (next != null) model.navNextRoad = next;
            } else if (keyType == 10019) {
                // Navigation state change: 9=exit nav, 12=stop cruise, 2=app exit
                int state = intent.getIntExtra("EXTRA_STATE", -1);
                if (state == 9 || state == 12 || state == 2) {
                    model.navActive = false;
                    model.navIcon = 0;
                    model.navSegRemainM = 0;
                    model.navNextRoad = "";
                } else if (state == 8 || state == 10) {
                    model.navActive = true;
                }
            }
        } catch (Throwable ignored) {}
    }
}
