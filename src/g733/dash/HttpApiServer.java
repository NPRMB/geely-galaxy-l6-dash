package g733.dash;

import android.content.Context;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;

/**
 * Lightweight embedded HTTP server (:8765) for live /json feed, LAN theme uploader, and projection API.
 */
public final class HttpApiServer {

    public static final int PORT = 8765;

    private static final String UPLOAD_PAGE_HTML = "<!DOCTYPE html><html lang='zh-Hans'><head><meta charset='UTF-8'>"
            + "<meta name='viewport' content='width=device-width,initial-scale=1'>"
            + "<title>G733 局域网仪表主题上传</title><style>"
            + "body{margin:0;padding:24px;background:#0a0d10;color:#eef1f5;font-family:system-ui,sans-serif;max-width:560px;margin:0 auto}"
            + "h2{font-size:20px;font-weight:600;margin:0 0 8px}p{color:#9ba4b0;font-size:14px;line-height:1.5}"
            + ".drop{margin:20px 0;padding:36px 20px;border:1px dashed rgba(238,242,247,.25);border-radius:14px;background:#13171c;text-align:center}"
            + "input[type=file]{margin-top:12px;color:#eef1f5}"
            + "button{margin-top:16px;height:40px;padding:0 20px;border-radius:8px;border:none;background:#eef1f5;color:#0a0d10;font-size:14px;font-weight:600;cursor:pointer}"
            + "#msg{margin-top:14px;font-size:13px;color:#34c77b;white-space:pre-wrap}"
            + "</style></head><body><h2>G733 仪表主题无线上传</h2>"
            + "<p>选择单个 <b>.html</b> 或完整 <b>.zip</b> 主题包，上传后立即出现在车机「仪表投屏」主题库中。</p>"
            + "<div class='drop'><input id='f' type='file' accept='.html,.htm,.zip'><br>"
            + "<button onclick='up()'>上传并导入到车机</button><div id='msg'></div></div>"
            + "<script>async function up(){const el=document.getElementById('f');if(!el.files[0])return;"
            + "const file=el.files[0];const msg=document.getElementById('msg');msg.textContent='上传中...';"
            + "const r=await fetch('/api/themes/import?name='+encodeURIComponent(file.name),{method:'POST',body:file});"
            + "msg.textContent=await r.text();}</script></body></html>";

    private final Context ctx;
    private final SignalModel model;
    private final ThemeManager themes;
    private final DashService service;
    private volatile boolean running;
    private ServerSocket serverSocket;

    public HttpApiServer(Context ctx, SignalModel model, ThemeManager themes, DashService service) {
        this.ctx = ctx.getApplicationContext();
        this.model = model;
        this.themes = themes;
        this.service = service;
    }

    public void start() {
        if (running) return;
        running = true;
        model.httpUrl = "http://" + getLocalIp() + ":" + PORT;
        new Thread(() -> {
            try {
                serverSocket = new ServerSocket(PORT);
                while (running) {
                    Socket s = serverSocket.accept();
                    new Thread(() -> handleClient(s), "http-req").start();
                }
            } catch (Throwable ignored) {
            }
        }, "g733-http").start();
    }

    public void stop() {
        running = false;
        try { if (serverSocket != null) serverSocket.close(); } catch (Throwable ignored) {}
    }

    private void handleClient(Socket s) {
        try {
            s.setSoTimeout(15000);
            BufferedInputStream bis = new BufferedInputStream(s.getInputStream());
            String reqLine = readLine(bis);
            if (reqLine == null || reqLine.isEmpty()) return;
            String[] parts = reqLine.split(" ");
            String method = parts.length >= 1 ? parts[0].toUpperCase() : "GET";
            String rawPath = parts.length >= 2 ? parts[1] : "/";

            int contentLength = 0;
            String line;
            while ((line = readLine(bis)) != null && !line.isEmpty()) {
                int idx = line.indexOf(':');
                if (idx > 0) {
                    String k = line.substring(0, idx).trim().toLowerCase();
                    if ("content-length".equals(k)) {
                        try { contentLength = Integer.parseInt(line.substring(idx + 1).trim()); } catch (Throwable ignored) {}
                    }
                }
            }

            String path = rawPath;
            Map<String, String> query = new HashMap<>();
            int q = rawPath.indexOf('?');
            if (q >= 0) {
                path = rawPath.substring(0, q);
                parseQuery(rawPath.substring(q + 1), query);
            }

            OutputStream os = s.getOutputStream();
            if ("OPTIONS".equals(method)) {
                writeResp(os, "204 No Content", "text/plain", new byte[0]);
                return;
            }

            if ("/json".equals(path)) {
                writeJson(os, model.buildSnapshotJson(true));
            } else if ("/upload".equals(path)) {
                writeResp(os, "200 OK", "text/html; charset=utf-8", UPLOAD_PAGE_HTML.getBytes(StandardCharsets.UTF_8));
            } else if ("/api/themes".equals(path)) {
                writeJson(os, themes.listThemesJson());
            } else if ("/api/themes/import".equals(path) && "POST".equals(method)) {
                if (contentLength <= 0 || contentLength > 32 * 1024 * 1024) {
                    writeResp(os, "400 Bad Request", "text/plain; charset=utf-8", "文件过大或为空".getBytes(StandardCharsets.UTF_8));
                    return;
                }
                byte[] body = readExact(bis, contentLength);
                String name = query.getOrDefault("name", "custom_theme.html");
                String res = themes.importThemeBytes(name, body);
                if (res.startsWith("ERR:")) {
                    writeResp(os, "400 Bad Request", "text/plain; charset=utf-8", res.getBytes(StandardCharsets.UTF_8));
                } else {
                    writeJson(os, "{\"ok\":true,\"id\":\"" + res + "\",\"themes\":" + themes.listThemesJson() + "}");
                }
            } else if ("/api/themes/apply".equals(path) && "POST".equals(method)) {
                if (contentLength > 0) readExact(bis, Math.min(contentLength, 4096));
                String id = query.getOrDefault("id", ThemeManager.BUILTIN_GEELY_3DIAL);
                service.applyTheme(id);
                writeJson(os, "{\"ok\":true,\"activeThemeId\":\"" + id + "\",\"themes\":" + themes.listThemesJson() + "}");
            } else if ("/api/themes/delete".equals(path) && "POST".equals(method)) {
                if (contentLength > 0) readExact(bis, Math.min(contentLength, 4096));
                String id = query.get("id");
                boolean ok = service.deleteTheme(id);
                writeJson(os, "{\"ok\":" + ok + ",\"themes\":" + themes.listThemesJson() + "}");
            } else if ("/api/config".equals(path)) {
                if ("POST".equals(method) && contentLength > 0 && contentLength < 65536) {
                    byte[] body = readExact(bis, contentLength);
                    service.saveClusterConfig(new String(body, StandardCharsets.UTF_8));
                }
                writeJson(os, themes.getConfigJson());
            } else if ("/api/selftest".equals(path) && "POST".equals(method)) {
                service.runClusterSelfTest();
                writeJson(os, "{\"ok\":true}");
            } else if ("/api/cluster".equals(path)) {
                boolean on = "1".equals(query.get("on")) || "true".equalsIgnoreCase(query.get("on"));
                service.setClusterEnabled(on);
                writeJson(os, "{\"ok\":true,\"clusterEnabled\":" + on + "}");
            } else if (path.startsWith("/themes/")) {
                String rel = path.substring("/themes/".length());
                byte[] body = themes.readThemeAsset(rel);
                if (body == null) {
                    writeResp(os, "404 Not Found", "text/plain", "Not Found".getBytes(StandardCharsets.UTF_8));
                } else {
                    writeResp(os, "200 OK", mimeFor(rel), body);
                }
            } else {
                String fn = "/".equals(path) ? "ui-main.html" : path.substring(1);
                if (fn.contains("..")) {
                    writeResp(os, "403 Forbidden", "text/plain", "Forbidden".getBytes(StandardCharsets.UTF_8));
                } else {
                    byte[] body = ConfigStore.readFileBytes(ctx, fn);
                    if (body == null) {
                        writeResp(os, "404 Not Found", "text/plain", "Not Found".getBytes(StandardCharsets.UTF_8));
                    } else {
                        writeResp(os, "200 OK", mimeFor(fn), body);
                    }
                }
            }
        } catch (Throwable ignored) {
        } finally {
            try { s.close(); } catch (Throwable ignored) {}
        }
    }

    private static String mimeFor(String fn) {
        String l = fn.toLowerCase();
        if (l.endsWith(".json")) return "application/json; charset=utf-8";
        if (l.endsWith(".js")) return "application/javascript; charset=utf-8";
        if (l.endsWith(".css")) return "text/css; charset=utf-8";
        if (l.endsWith(".webp")) return "image/webp";
        if (l.endsWith(".png")) return "image/png";
        if (l.endsWith(".jpg") || l.endsWith(".jpeg")) return "image/jpeg";
        if (l.endsWith(".svg")) return "image/svg+xml";
        return "text/html; charset=utf-8";
    }

    private static void parseQuery(String qs, Map<String, String> out) {
        for (String kv : qs.split("&")) {
            int eq = kv.indexOf('=');
            if (eq > 0) {
                try {
                    out.put(URLDecoder.decode(kv.substring(0, eq), "UTF-8"),
                            URLDecoder.decode(kv.substring(eq + 1), "UTF-8"));
                } catch (Throwable ignored) {}
            }
        }
    }

    private static String readLine(InputStream is) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        int b;
        while ((b = is.read()) != -1) {
            if (b == '\n') break;
            if (b != '\r') bos.write(b);
        }
        if (b == -1 && bos.size() == 0) return null;
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }

    private static byte[] readExact(InputStream is, int len) throws Exception {
        byte[] buf = new byte[len];
        int off = 0;
        while (off < len) {
            int n = is.read(buf, off, len - off);
            if (n <= 0) break;
            off += n;
        }
        if (off == len) return buf;
        byte[] trimmed = new byte[off];
        System.arraycopy(buf, 0, trimmed, 0, off);
        return trimmed;
    }

    private static void writeJson(OutputStream os, String json) throws Exception {
        writeResp(os, "200 OK", "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
    }

    private static void writeResp(OutputStream os, String status, String ctype, byte[] body) throws Exception {
        String hdr = "HTTP/1.1 " + status + "\r\n"
                + "Content-Type: " + ctype + "\r\n"
                + "Content-Length: " + body.length + "\r\n"
                + "Access-Control-Allow-Origin: *\r\n"
                + "Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n"
                + "Access-Control-Allow-Headers: Content-Type\r\n"
                + "Cache-Control: no-store\r\n"
                + "Connection: close\r\n\r\n";
        os.write(hdr.getBytes(StandardCharsets.US_ASCII));
        os.write(body);
        os.flush();
    }

    private static String getLocalIp() {
        try {
            Enumeration<NetworkInterface> nis = NetworkInterface.getNetworkInterfaces();
            while (nis != null && nis.hasMoreElements()) {
                NetworkInterface ni = nis.nextElement();
                if (!ni.isUp() || ni.isLoopback()) continue;
                Enumeration<InetAddress> addrs = ni.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress a = addrs.nextElement();
                    if (a instanceof Inet4Address && !a.isLoopbackAddress()) {
                        return a.getHostAddress();
                    }
                }
            }
        } catch (Throwable ignored) {}
        return "127.0.0.1";
    }
}
