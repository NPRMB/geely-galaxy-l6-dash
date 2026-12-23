package g733.dash;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Restores DashService on car boot ONLY when the user left the overlay or auto-start cluster enabled.
 */
public final class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action)) {
            return;
        }
        try {
            boolean wantOverlay = OverlayController.isPersistedEnabled(context);
            boolean wantCluster = new ThemeManager(context).loadConfig().optBoolean("autoStart", false);
            if (wantOverlay || wantCluster) {
                Intent svc = new Intent(context, DashService.class);
                context.startForegroundService(svc);
            }
        } catch (Throwable ignored) {
        }
    }
}
