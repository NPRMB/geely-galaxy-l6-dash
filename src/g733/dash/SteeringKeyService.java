package g733.dash;

import android.accessibilityservice.AccessibilityService;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/**
 * Lightweight global hardware key observer for steering-wheel blind toggle.
 * Strictly read-only: forwards KeyEvent to SteeringKeyManager and never blocks OEM keys.
 */
public final class SteeringKeyService extends AccessibilityService {

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // Unused: we only observe hardware KeyEvents.
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        DashService svc = DashService.getInstance();
        if (svc != null) {
            return svc.onHardwareKeyEvent(event);
        }
        return false;
    }
}
