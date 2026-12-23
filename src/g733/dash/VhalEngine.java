package g733.dash;

import android.content.Context;
import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * Dual-mode strictly read-only VHAL engine:
 * 1) Tries direct in-process HIDL IVehicle/default (works when Permissive/uid permits).
 * 2) Falls back seamlessly to su 0 app_process64 VhalDaemonWorker over 127.0.0.1:40123.
 */
public final class VhalEngine {

    private static final String TAG = "G733Dash";

    private final Context ctx;
    private final SignalModel model;
    private volatile boolean running;
    private Thread workerThread;
    private VhalHidClient directClient;
    private Socket daemonSocket;

    public VhalEngine(Context ctx, SignalModel model) {
        this.ctx = ctx.getApplicationContext();
        this.model = model;
    }

    public synchronized void start() {
        if (running) return;
        running = true;
        workerThread = new Thread(this::runLoop, "g733-vhal-engine");
        workerThread.start();
    }

    public synchronized void stop() {
        running = false;
        if (daemonSocket != null) {
            try { daemonSocket.close(); } catch (Throwable ignored) {}
            daemonSocket = null;
        }
        Thread t = workerThread;
        workerThread = null;
        if (t != null) {
            t.interrupt();
            try { t.join(800); } catch (InterruptedException ignored) {}
        }
        if (directClient != null) {
            try { directClient.close(); } catch (Throwable ignored) {}
            directClient = null;
        }
    }

    public synchronized void reconnect() {
        stop();
        start();
    }

    private void runLoop() {
        while (running) {
            // Strategy 1: Direct in-process HIDL VHAL
            try {
                model.mode = "正在尝试直连 VHAL...";
                VhalHidClient c = new VhalHidClient();
                directClient = c;
                int cfgCount = c.connectAndSubscribe(model::updateRaw);
                model.configCount = cfgCount;
                model.connected = true;
                model.mode = "直连 HIDL VHAL (只读)";
                model.lastError = "";
                Log.i(TAG, "Direct HIDL VHAL connected configs=" + cfgCount);
                while (running) {
                    Thread.sleep(2000);
                }
                return;
            } catch (Throwable t) {
                Log.w(TAG, "Direct HIDL failed, falling back to root daemon: " + t);
                if (directClient != null) {
                    try { directClient.close(); } catch (Throwable ignored) {}
                    directClient = null;
                }
                model.lastError = "直连失败(" + t.getClass().getSimpleName() + ")，切换 Root 守护进程";
            }

            if (!running) return;

            // Strategy 2: Root daemon fallback (su 0 app_process64)
            try {
                model.mode = "连接 Root VHAL 守护进程...";
                if (!tryConnectDaemon()) {
                    launchRootDaemon();
                    Thread.sleep(1500);
                    if (!tryConnectDaemon()) {
                        model.connected = false;
                        model.mode = "等待 Root VHAL 通道";
                        Thread.sleep(4000);
                        continue;
                    }
                }
            } catch (Throwable t) {
                model.connected = false;
                model.lastError = "Daemon 异常: " + t.getMessage();
                Log.w(TAG, "Daemon loop error", t);
                try { Thread.sleep(4000); } catch (InterruptedException ignored) {}
            }
        }
    }

    private void launchRootDaemon() {
        try {
            String apkPath = ctx.getApplicationInfo().sourceDir;
            String cmd = "CLASSPATH=" + apkPath + " nohup app_process64 /system/bin g733.dash.VhalDaemonWorker "
                    + VhalDaemonWorker.DEFAULT_PORT + " >/dev/null 2>&1 &";
            // G733 toybox su uses `su 0 sh -c ...`
            Process p = new ProcessBuilder("/system/xbin/su", "0", "sh", "-c", cmd).start();
            p.waitFor();
            Log.i(TAG, "Launched root VhalDaemonWorker exit=" + p.exitValue());
        } catch (Throwable t) {
            Log.w(TAG, "su 0 launch failed: " + t);
            model.lastError = "su 0 启动守护进程失败: " + t.getMessage();
        }
    }

    private boolean tryConnectDaemon() {
        try {
            Socket s = new Socket("127.0.0.1", VhalDaemonWorker.DEFAULT_PORT);
            daemonSocket = s;
            model.connected = true;
            model.mode = "Root VHAL Daemon (只读)";
            model.lastError = "";
            Log.i(TAG, "Connected to VhalDaemonWorker on 127.0.0.1:" + VhalDaemonWorker.DEFAULT_PORT);
            BufferedReader br = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            String line;
            while (running && (line = br.readLine()) != null) {
                parseDaemonLine(line);
            }
            s.close();
            daemonSocket = null;
            model.connected = false;
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private void parseDaemonLine(String line) {
        String[] parts = line.split("\t", 4);
        if (parts.length < 2) return;
        try {
            if ("META".equals(parts[0])) {
                model.configCount = Integer.parseInt(parts[1]);
                return;
            }
            if ("P".equals(parts[0]) && parts.length >= 4) {
                int pid = Integer.parseInt(parts[1]);
                String tp = parts[2];
                String raw = parts[3];
                if ("I".equals(tp)) model.updateRaw(pid, Integer.valueOf(raw));
                else if ("L".equals(tp)) model.updateRaw(pid, Long.valueOf(raw));
                else if ("F".equals(tp)) model.updateRaw(pid, Float.valueOf(raw));
                else if ("B".equals(tp)) model.updateRaw(pid, "1".equals(raw));
                else model.updateRaw(pid, raw);
            }
        } catch (Throwable ignored) {
        }
    }
}
