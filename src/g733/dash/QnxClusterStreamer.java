package g733.dash;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.webkit.WebView;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.zip.CRC32;

/**
 * Streams 1920x532 cluster WebView frames over TCP gcp/1 to QNX /tmp/g733_dash_dim_dpy2
 * (QNX Screen dpy-2, z=5: above cluster-hmi order 3, safely below EarlyTT on dpy-1).
 *
 * Safety guarantees:
 * - Zero writes to QNX /apps or system partitions; daemon runs strictly in RAM (/tmp).
 * - Never kills or alters OEM CMW_Cluster or EarlyTT.
 * - Sends BYE on stop() and relies on 4s daemon watchdog so OEM cluster is always restored.
 */
public final class QnxClusterStreamer {

    private static final String TAG = "G733QnxCast";
    private static final String QNX_HOST = "192.168.118.2";
    private static final int QNX_PORT = 50210;
    private static final int QNX_TELNET_PORT = 23;
    private static final String QNX_USER = "root";
    private static final String QNX_PASS = "fGh4dalvHp4ubmb2";
    private static final String DAEMON_NAME = "g733_dash_dim_dpy2";
    private static final String DAEMON_ASSET = "g733_dash_dim_dpy2.bin";
    private static final String NFS_SHARED_DIR = "/data/vendor/nfs/shared";
    private static final int MAGIC = 0x31504347;

    public interface StatusCallback {
        void onStatus(String msg);
    }

    public interface WebViewProvider {
        WebView getWebView();
    }

    private final Context appCtx;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final WebViewProvider viewProvider;
    private final StatusCallback statusCb;

    private volatile boolean running;
    private volatile int winX = 0;
    private volatile int winY = 0;
    private volatile int winW = 1920;
    private volatile int winH = 532;
    private Thread worker;
    private volatile Socket activeSocket;

    public QnxClusterStreamer(Context ctx, WebViewProvider viewProvider, StatusCallback statusCb) {
        this.appCtx = ctx.getApplicationContext();
        this.viewProvider = viewProvider;
        this.statusCb = statusCb;
    }

    public boolean isRunning() {
        return running;
    }

    public synchronized void start(int x, int y, int w, int h) {
        this.winX = Math.max(0, x);
        this.winY = Math.max(0, y);
        this.winW = (w >= 320 && w <= 1920) ? w : 1920;
        this.winH = (h >= 120 && h <= 532) ? h : 532;
        if (running) return;
        running = true;
        worker = new Thread(this::runLoop, "g733-qnx-cast");
        worker.start();
    }

    public synchronized void stop() {
        running = false;
        Socket s = activeSocket;
        activeSocket = null;
        if (s != null) {
            try {
                OutputStream out = s.getOutputStream();
                out.write(gcpMessage(0x0005, 0, 999999, new byte[0]));
                out.flush();
            } catch (Throwable ignored) {}
            try { s.close(); } catch (Throwable ignored) {}
        }
        Thread t = worker;
        worker = null;
        if (t != null) {
            t.interrupt();
        }
    }

    private void report(String msg) {
        Log.i(TAG, msg);
        if (statusCb != null) statusCb.onStatus(msg);
    }

    private void runLoop() {
        int seq = 1;
        Bitmap bmp = null;
        ByteBuffer pxBuf = null;
        byte[] rgba = null;
        int lastW = 0, lastH = 0;

        while (running) {
            Socket sock = null;
            try {
                if (!isPortOpen(QNX_HOST, QNX_PORT, 450)) {
                    report("正在通过 QNX /tmp 拉起真仪表叠加服务...");
                    ensureQnxDaemonRunning();
                    Thread.sleep(700);
                }
                if (!running) break;

                sock = new Socket();
                sock.connect(new InetSocketAddress(QNX_HOST, QNX_PORT), 2500);
                sock.setTcpNoDelay(true);
                sock.setSoTimeout(4000);
                activeSocket = sock;

                OutputStream out = sock.getOutputStream();
                InputStream in = sock.getInputStream();

                int w = winW, h = winH, x = winX, y = winY;
                out.write(gcpMessage(0x0001, 0, seq++, buildHello(x, y, w, h, 10)));
                out.flush();
                int ackType = readReplyType(in);
                if (ackType != 0x0002) {
                    throw new EOFException("HELLO_ACK expected, got 0x" + Integer.toHexString(ackType));
                }

                report("真仪表已点亮 (QNX dpy-2 z=5 " + w + "x" + h + ")");

                if (bmp == null || lastW != w || lastH != h) {
                    if (bmp != null) bmp.recycle();
                    bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                    rgba = new byte[w * h * 4];
                    pxBuf = ByteBuffer.wrap(rgba);
                    lastW = w;
                    lastH = h;
                }

                long lastFrameMs = 0;
                long lastPingMs = System.currentTimeMillis();
                int frameCount = 0;

                while (running) {
                    if (winW != lastW || winH != lastH || winX != x || winY != y) {
                        break; // reconnect cleanly with new bounds
                    }
                    long now = System.currentTimeMillis();
                    if (now - lastFrameMs >= 110) {
                        boolean ok = captureWebView(bmp);
                        if (ok) {
                            pxBuf.rewind();
                            bmp.copyPixelsToBuffer(pxBuf);
                            byte[] framePayload = buildFrame(rgba, w, h);
                            out.write(gcpMessage(0x0010, 0x0001, seq++, framePayload));
                            out.flush();
                            int ft = readReplyType(in);
                            if (ft != 0x0011 && ft != 0x0004) {
                                throw new EOFException("Unexpected frame reply 0x" + Integer.toHexString(ft));
                            }
                            lastFrameMs = System.currentTimeMillis();
                            lastPingMs = lastFrameMs;
                            frameCount++;
                            if (frameCount == 1) {
                                report("真仪表实时推流中 (QNX dpy-2 " + w + "x" + h + ")");
                            }
                        } else if (now - lastPingMs >= 1200) {
                            out.write(gcpMessage(0x0003, 0, seq++, new byte[0]));
                            out.flush();
                            readReplyType(in);
                            lastPingMs = now;
                        }
                    }
                    Thread.sleep(25);
                }

                if (!running) {
                    try {
                        out.write(gcpMessage(0x0005, 0, seq++, new byte[0]));
                        out.flush();
                    } catch (Throwable ignored) {}
                }
            } catch (Throwable t) {
                if (running) {
                    report("真仪表推流重试中: " + t.getMessage());
                    try { Thread.sleep(1500); } catch (InterruptedException ignored) {}
                }
            } finally {
                activeSocket = null;
                if (sock != null) {
                    try { sock.close(); } catch (Throwable ignored) {}
                }
            }
        }

        if (bmp != null) {
            try { bmp.recycle(); } catch (Throwable ignored) {}
        }
        report("真仪表叠加层已撤回 (原车仪表恢复)");
    }

    private boolean captureWebView(final Bitmap target) {
        final WebView wv = viewProvider != null ? viewProvider.getWebView() : null;
        if (wv == null) return false;
        final CountDownLatch latch = new CountDownLatch(1);
        final boolean[] ok = { false };
        mainHandler.post(() -> {
            try {
                if (wv.getWidth() > 0 && wv.getHeight() > 0) {
                    Canvas c = new Canvas(target);
                    c.drawColor(Color.BLACK);
                    float sx = (float) target.getWidth() / (float) wv.getWidth();
                    float sy = (float) target.getHeight() / (float) wv.getHeight();
                    if (Math.abs(sx - 1f) > 0.002f || Math.abs(sy - 1f) > 0.002f) {
                        c.scale(sx, sy);
                    }
                    wv.draw(c);
                    ok[0] = true;
                }
            } catch (Throwable ignored) {
            } finally {
                latch.countDown();
            }
        });
        try {
            latch.await(500, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ignored) {}
        return ok[0];
    }

    private static boolean isPortOpen(String host, int port, int timeoutMs) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(host, port), timeoutMs);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Cold-boot-proof QNX daemon launcher:
     * 1) Ensures /shared/g733_dash_dim_dpy2 exists (restoring from bundled 29KB APK asset via direct NFS
     *    or su 0 copy if QNX /shared was wiped on overnight cold boot).
     * 2) Connects via RFC-854 Telnet (IAC DO->WONT / WILL->DONT + exact "Password for root@localhost:" match).
     * 3) Copies to RAM /tmp and launches detached via QNX 7.0 native `/bin/on -d` (fallback ksh subshell).
     * 4) Verifies PID via deterministic `pidin -F '%a %256n'` + `G733_DAEMON_RESULT=` marker.
     * 5) Falls back to base64 telnet transfer directly to /tmp if /shared is unavailable.
     */
    private void ensureQnxDaemonRunning() throws Exception {
        ensureSharedBinaryPresent();
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(QNX_HOST, QNX_TELNET_PORT), 3000);
            s.setSoTimeout(4000);
            OutputStream out = s.getOutputStream();
            InputStream in = s.getInputStream();

            waitForAnyPrompt(in, out, new String[]{"login:"}, 5000);
            writeLine(out, QNX_USER);
            waitForAnyPrompt(in, out, new String[]{"password for", "password:"}, 5000);
            writeLine(out, QNX_PASS);
            waitForAnyPrompt(in, out, new String[]{"# ", "\n#"}, 5000);

            String startExpr = "(/bin/on -d /tmp/" + DAEMON_NAME + " --port " + QNX_PORT
                    + " --z 5 --watchdog-ms 4000 </dev/null >/tmp/g733_dash_dim.log 2>&1"
                    + " || (/tmp/" + DAEMON_NAME + " --port " + QNX_PORT
                    + " --z 5 --watchdog-ms 4000 </dev/null >/tmp/g733_dash_dim.log 2>&1 &))";
            String checkPid = "pid=`/bin/pidin -F '%a %256n' 2>/dev/null | /usr/bin/awk '$2 ~ /" + DAEMON_NAME
                    + "/ {print $1; exit}'`; "
                    + "if [ -n \"$pid\" ]; then echo G733_DAEMON_RESULT=RUNNING:$pid; else echo G733_DAEMON_RESULT=STOPPED; fi";

            String launchCmd = "slay -f " + DAEMON_NAME + " 2>/dev/null; "
                    + "if [ -f /shared/" + DAEMON_NAME + " ]; then "
                    + "cp /shared/" + DAEMON_NAME + " /tmp/" + DAEMON_NAME + " && "
                    + "chmod 755 /tmp/" + DAEMON_NAME + " && "
                    + startExpr + "; sleep 1; " + checkPid
                    + "; else echo G733_DAEMON_RESULT=MISSING_SHARED; fi";
            writeLine(out, launchCmd);
            String resp = waitForAnyPrompt(in, out, new String[]{
                    "g733_daemon_result=running:", "g733_daemon_result=missing_shared", "g733_daemon_result=stopped"
            }, 4500);

            if (resp.contains("missing_shared")) {
                // Layer 4 fallback: stream bundled 29KB binary via base64 directly to QNX RAM /tmp
                byte[] bin = readBundledDaemon();
                if (bin != null && bin.length > 1000) {
                    String b64 = android.util.Base64.encodeToString(bin, android.util.Base64.NO_WRAP);
                    writeLine(out, "rm -f /tmp/" + DAEMON_NAME + ".b64 /tmp/" + DAEMON_NAME);
                    int chunk = 700;
                    for (int off = 0; off < b64.length(); off += chunk) {
                        String part = b64.substring(off, Math.min(b64.length(), off + chunk));
                        writeLine(out, "printf '%s' '" + part + "' >> /tmp/" + DAEMON_NAME + ".b64");
                    }
                    writeLine(out, "base64 -d /tmp/" + DAEMON_NAME + ".b64 > /tmp/" + DAEMON_NAME
                            + " && rm -f /tmp/" + DAEMON_NAME + ".b64 && chmod 755 /tmp/" + DAEMON_NAME
                            + " && " + startExpr + "; sleep 1; " + checkPid);
                    waitForAnyPrompt(in, out, new String[]{"g733_daemon_result=running:", "g733_daemon_result=stopped"}, 4500);
                }
            }
            writeLine(out, "exit");
        }
    }

    /**
     * Adjusts ONLY our own /tmp/g733_dash_dim_dpy2 QNX Screen window visibility/z-order via /bin/screencmd.
     * Strictly never touches OEM cluster-hmi, EarlyTT, FUSA-ONEOS, or hud-hmi windows.
     */
    public void setOwnWindowPropsAsync(final Boolean visible, final Integer zOrder) {
        new Thread(() -> {
            try (Socket s = new Socket()) {
                s.connect(new InetSocketAddress(QNX_HOST, QNX_TELNET_PORT), 2000);
                s.setSoTimeout(3000);
                OutputStream out = s.getOutputStream();
                InputStream in = s.getInputStream();
                waitForAnyPrompt(in, out, new String[]{"login:"}, 3000);
                writeLine(out, QNX_USER);
                waitForAnyPrompt(in, out, new String[]{"password for", "password:"}, 3000);
                writeLine(out, QNX_PASS);
                waitForAnyPrompt(in, out, new String[]{"# ", "\n#"}, 3000);
                StringBuilder cmd = new StringBuilder();
                cmd.append("pid=`/bin/pidin -F '%a %256n' 2>/dev/null | /usr/bin/awk '$2 ~ /").append(DAEMON_NAME).append("/ {print $1; exit}'`; ");
                cmd.append("if [ -n \"$pid\" ]; then for w in /dev/screen/$pid/win-*; do [ -f \"$w\" ] || continue; wn=${w##*/}; ");
                if (visible != null) {
                    cmd.append("/bin/screencmd setiv \"$wn\" SCREEN_PROPERTY_VISIBLE ").append(visible ? "1" : "0").append(" >/dev/null 2>&1; ");
                }
                if (zOrder != null && zOrder >= 4 && zOrder <= 8) {
                    cmd.append("/bin/screencmd setiv \"$wn\" SCREEN_PROPERTY_ZORDER ").append(zOrder).append(" >/dev/null 2>&1; ");
                }
                cmd.append("done; /bin/screencmd apply >/dev/null 2>&1; echo G733_SCREENCMD_OK; else echo G733_SCREENCMD_NO_PID; fi");
                writeLine(out, cmd.toString());
                waitForAnyPrompt(in, out, new String[]{"g733_screencmd_ok", "g733_screencmd_no_pid"}, 3000);
                writeLine(out, "exit");
            } catch (Throwable ignored) {}
        }, "g733-qnx-screencmd").start();
    }

    private void ensureSharedBinaryPresent() {
        java.io.File nfsTarget = new java.io.File(NFS_SHARED_DIR, DAEMON_NAME);
        if (nfsTarget.exists() && nfsTarget.length() > 10000) return;
        byte[] bin = readBundledDaemon();
        if (bin == null || bin.length < 10000) return;
        // Try direct write to /data/vendor/nfs/shared
        try (java.io.FileOutputStream fos = new java.io.FileOutputStream(nfsTarget)) {
            fos.write(bin);
            fos.flush();
            return;
        } catch (Throwable ignored) {}
        // Fallback: stage in app cache and copy to /data/vendor/nfs/shared via /system/xbin/su 0
        try {
            java.io.File cacheBin = new java.io.File(appCtx.getCacheDir(), DAEMON_NAME);
            try (java.io.FileOutputStream fos = new java.io.FileOutputStream(cacheBin)) {
                fos.write(bin);
            }
            Process p = new ProcessBuilder("/system/xbin/su", "0", "sh", "-c",
                    "cp '" + cacheBin.getAbsolutePath() + "' '" + nfsTarget.getAbsolutePath() + "' && chmod 755 '" + nfsTarget.getAbsolutePath() + "'").start();
            p.waitFor(3, TimeUnit.SECONDS);
        } catch (Throwable ignored) {}
    }

    private byte[] readBundledDaemon() {
        try (InputStream is = appCtx.getAssets().open(DAEMON_ASSET)) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream(32768);
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
            return bos.toByteArray();
        } catch (Throwable t) {
            return null;
        }
    }

    private static void writeLine(OutputStream out, String line) throws Exception {
        out.write((line + "\r\n").getBytes(StandardCharsets.US_ASCII));
        out.flush();
    }

    private static void waitForPrompt(InputStream in, OutputStream out, String prompt, long timeoutMs) {
        waitForAnyPrompt(in, out, new String[]{prompt.toLowerCase()}, timeoutMs);
    }

    /**
     * Reads telnet stream, automatically answering IAC DO -> WONT and IAC WILL -> DONT,
     * until any target prompt substring appears or timeoutMs elapses.
     */
    private static String waitForAnyPrompt(InputStream in, OutputStream out, String[] targets, long timeoutMs) {
        long end = System.currentTimeMillis() + timeoutMs;
        StringBuilder sb = new StringBuilder(256);
        while (System.currentTimeMillis() < end) {
            try {
                if (in.available() <= 0) {
                    Thread.sleep(30);
                    continue;
                }
                int b = in.read();
                if (b < 0) break;
                if (b == 0xFF) { // Telnet IAC
                    int cmd = in.read();
                    if (cmd < 0) break;
                    if (cmd == 0xFD || cmd == 0xFE || cmd == 0xFB || cmd == 0xFC) {
                        int opt = in.read();
                        if (opt < 0) break;
                        if (cmd == 0xFD) {
                            out.write(new byte[]{(byte) 0xFF, (byte) 0xFC, (byte) opt});
                            out.flush();
                        } else if (cmd == 0xFB) {
                            out.write(new byte[]{(byte) 0xFF, (byte) 0xFE, (byte) opt});
                            out.flush();
                        }
                    } else if (cmd == 0xFA) { // SB ... IAC SE
                        int prev = 0;
                        while (true) {
                            int x = in.read();
                            if (x < 0 || (prev == 0xFF && x == 0xF0)) break;
                            prev = x;
                        }
                    }
                    continue;
                }
                if (b >= 32 && b < 127 || b == '\n' || b == '\r') {
                    sb.append((char) b);
                    String low = sb.toString().toLowerCase();
                    for (String t : targets) {
                        if (low.contains(t)) return low;
                    }
                }
            } catch (Throwable ignored) {
                break;
            }
        }
        return sb.toString().toLowerCase();
    }

    private static int readReplyType(InputStream in) throws Exception {
        byte[] hdr = new byte[24];
        int got = 0;
        while (got < 24) {
            int r = in.read(hdr, got, 24 - got);
            if (r < 0) throw new EOFException("EOF reading gcp/1 header");
            got += r;
        }
        ByteBuffer b = ByteBuffer.wrap(hdr).order(ByteOrder.LITTLE_ENDIAN);
        if (b.getInt(0) != MAGIC) throw new EOFException("Bad gcp/1 magic");
        int type = b.getShort(4) & 0xffff;
        int len = b.getInt(12);
        if (len > 0 && len < 4096) {
            byte[] skip = new byte[len];
            int sg = 0;
            while (sg < len) {
                int r = in.read(skip, sg, len - sg);
                if (r < 0) break;
                sg += r;
            }
        }
        return type;
    }

    private static int crc32(byte[] b, int off, int len) {
        CRC32 c = new CRC32();
        c.update(b, off, len);
        return (int) c.getValue();
    }

    private static byte[] gcpMessage(int type, int flags, int seq, byte[] payload) {
        ByteBuffer b = ByteBuffer.allocate(24 + payload.length).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(MAGIC).putShort((short) type).putShort((short) flags)
                .putInt(seq).putInt(payload.length).putInt(crc32(payload, 0, payload.length));
        b.putInt(crc32(b.array(), 0, 20));
        b.put(payload);
        return b.array();
    }

    private static byte[] buildHello(int x, int y, int w, int h, int fps) {
        byte[] name = "g733-dash".getBytes(StandardCharsets.UTF_8);
        ByteBuffer b = ByteBuffer.allocate(56 + 2 + name.length).order(ByteOrder.LITTLE_ENDIAN);
        b.putShort((short) 1).putShort((short) 1)
                .putInt(x).putInt(y).putInt(w).putInt(h).putInt(0)
                .putShort((short) 3).putShort((short) fps).putInt(0);
        b.put(name);
        b.position(56);
        b.putShort((short) name.length).put(name);
        return b.array();
    }

    private static byte[] buildFrame(byte[] rgba, int w, int h) {
        byte[] rle = rle32(rgba);
        boolean useRle = rle.length < rgba.length;
        byte[] data = useRle ? rle : rgba;
        ByteBuffer b = ByteBuffer.allocate(24 + data.length).order(ByteOrder.LITTLE_ENDIAN);
        b.putShort((short) (useRle ? 1 : 0)).putShort((short) 0)
                .putInt(0).putInt(0).putInt(w).putInt(h).putInt(rgba.length).put(data);
        return b.array();
    }

    private static byte[] rle32(byte[] px) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(px.length / 6);
        int n = px.length / 4;
        int i = 0;
        while (i < n) {
            int o0 = i * 4;
            int run = 1;
            while (i + run < n && run < 128) {
                int o1 = (i + run) * 4;
                if (px[o0] == px[o1] && px[o0 + 1] == px[o1 + 1]
                        && px[o0 + 2] == px[o1 + 2] && px[o0 + 3] == px[o1 + 3]) {
                    run++;
                } else {
                    break;
                }
            }
            if (run >= 2) {
                out.write(0x80 | (run - 1));
                out.write(px, o0, 4);
                i += run;
            } else {
                int start = i;
                int cnt = 0;
                while (i < n && cnt < 128) {
                    if (i + 1 < n) {
                        int a = i * 4, c = (i + 1) * 4;
                        if (px[a] == px[c] && px[a + 1] == px[c + 1]
                                && px[a + 2] == px[c + 2] && px[a + 3] == px[c + 3]) {
                            break;
                        }
                    }
                    cnt++;
                    i++;
                }
                out.write(cnt - 1);
                out.write(px, start * 4, cnt * 4);
            }
        }
        return out.toByteArray();
    }
}
