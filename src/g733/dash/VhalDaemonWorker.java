package g733.dash;

import java.io.BufferedWriter;
import java.io.OutputStreamWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Root-side fallback read-only VHAL daemon launched via:
 *   su 0 sh -c "CLASSPATH=<apk> app_process64 /system/bin g733.dash.VhalDaemonWorker 40123"
 * Streams prop updates as simple TSV lines (propId\ttype\tvalue) over 127.0.0.1.
 */
public final class VhalDaemonWorker {

    public static final int DEFAULT_PORT = 40123;

    public static void main(String[] args) {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : DEFAULT_PORT;
        final ConcurrentHashMap<Integer, Object> cache = new ConcurrentHashMap<>();
        final List<BufferedWriter> clients = new CopyOnWriteArrayList<>();

        VhalHidClient client = new VhalHidClient();
        try {
            int count = client.connectAndSubscribe((propId, val) -> {
                cache.put(propId, val);
                String line = encodeLine(propId, val);
                for (BufferedWriter w : clients) {
                    try {
                        synchronized (w) {
                            w.write(line);
                            w.newLine();
                            w.flush();
                        }
                    } catch (Throwable t) {
                        clients.remove(w);
                    }
                }
            });
            System.out.println("[VhalDaemonWorker] VHAL ready configs=" + count + " port=" + port);

            ServerSocket ss = new ServerSocket(port, 4, InetAddress.getByName("127.0.0.1"));
            while (true) {
                final Socket s = ss.accept();
                new Thread(() -> {
                    try {
                        BufferedWriter bw = new BufferedWriter(
                                new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8));
                        synchronized (bw) {
                            bw.write("META\t" + count);
                            bw.newLine();
                            for (Map.Entry<Integer, Object> e : cache.entrySet()) {
                                bw.write(encodeLine(e.getKey(), e.getValue()));
                                bw.newLine();
                            }
                            bw.flush();
                        }
                        clients.add(bw);
                        // Keep open until client closes
                        while (s.getInputStream().read() != -1) {
                        }
                        clients.remove(bw);
                        s.close();
                    } catch (Throwable ignored) {
                    }
                }, "vhal-client").start();
            }
        } catch (Throwable t) {
            t.printStackTrace(System.err);
            System.exit(1);
        }
    }

    static String encodeLine(int propId, Object val) {
        if (val instanceof Integer) return "P\t" + propId + "\tI\t" + val;
        if (val instanceof Long) return "P\t" + propId + "\tL\t" + val;
        if (val instanceof Float || val instanceof Double) return "P\t" + propId + "\tF\t" + val;
        if (val instanceof Boolean) return "P\t" + propId + "\tB\t" + (((Boolean) val) ? "1" : "0");
        return "P\t" + propId + "\tS\t" + String.valueOf(val).replace('\n', ' ').replace('\r', ' ');
    }
}
