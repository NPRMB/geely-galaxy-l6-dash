package g733.dash;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Comparator;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Manages built-in + imported cluster HTML/ZIP themes and persistent projection configuration.
 * 100% offline, stored under /sdcard/Android/media/g733.dash/themes/ and SharedPreferences.
 */
public final class ThemeManager {

    public static final String BUILTIN_GEELY_3DIAL = "builtin_geely_3dial";
    public static final String BUILTIN_L6_REAR = "builtin_l6_rear";
    private static final String PREFS = "g733_cluster_cfg_v1";
    private static final String KEY_CFG = "config_json";

    private final Context ctx;
    private final File themesDir;

    public ThemeManager(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.themesDir = new File(ConfigStore.EXTERNAL_DIR, "themes");
    }

    public File getThemesDir() {
        if (!themesDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            themesDir.mkdirs();
        }
        return themesDir;
    }

    public JSONObject loadConfig() {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String raw = sp.getString(KEY_CFG, null);
        JSONObject cfg = null;
        if (raw != null && !raw.isEmpty()) {
            try { cfg = new JSONObject(raw); } catch (Throwable ignored) {}
        }
        if (cfg == null) cfg = new JSONObject();
        ensureDefaults(cfg);
        return cfg;
    }

    public String getConfigJson() {
        return loadConfig().toString();
    }

    public JSONObject saveConfigJson(String jsonStr) {
        JSONObject incoming;
        try {
            incoming = new JSONObject(jsonStr);
        } catch (Throwable t) {
            return loadConfig();
        }
        ensureDefaults(incoming);
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_CFG, incoming.toString())
                .apply();
        return incoming;
    }

    public void setActiveThemeId(String id) {
        if (id == null || id.isEmpty()) return;
        JSONObject cfg = loadConfig();
        try {
            cfg.put("activeThemeId", id);
            saveConfigJson(cfg.toString());
        } catch (Throwable ignored) {}
    }

    public String getActiveThemeId() {
        return loadConfig().optString("activeThemeId", BUILTIN_GEELY_3DIAL);
    }

    private static void ensureDefaults(JSONObject o) {
        try {
            if (!o.has("activeThemeId")) o.put("activeThemeId", BUILTIN_GEELY_3DIAL);
            if (!o.has("displayId")) o.put("displayId", 1);
            if (!o.has("x")) o.put("x", 0);
            if (!o.has("y")) o.put("y", 0);
            if (!o.has("w")) o.put("w", 1920);
            if (!o.has("h")) o.put("h", 532);
            if (!o.has("autoStart")) o.put("autoStart", false);
            if (!o.has("leftSlot")) o.put("leftSlot", "tpms_flow");
            if (!o.has("selfTestOnStart")) o.put("selfTestOnStart", true);
            if (!o.has("nightAutoDim")) o.put("nightAutoDim", true);
            if (!o.has("keyBind")) o.put("keyBind", "menu");
            if (!o.has("boundKeyCode")) o.put("boundKeyCode", 82);
            if (!o.has("customKeyBound")) o.put("customKeyBound", false);
            if (!o.has("keyLongPressMs")) o.put("keyLongPressMs", 3000);
            if (!o.has("blindSpotEnabled")) o.put("blindSpotEnabled", false);
            if (!o.has("bsLeftTurn")) o.put("bsLeftTurn", true);
            if (!o.has("bsRightTurn")) o.put("bsRightTurn", true);
            if (!o.has("bsHazard")) o.put("bsHazard", false);
            if (!o.has("bsReverse")) o.put("bsReverse", false);
            if (!o.has("bsDelaySec")) o.put("bsDelaySec", 2);
        } catch (Throwable ignored) {}
    }

    public String listThemesJson() {
        JSONArray arr = new JSONArray();
        String active = getActiveThemeId();
        try {
            JSONObject def = new JSONObject();
            def.put("id", BUILTIN_GEELY_3DIAL);
            def.put("name", "GEELY 碳纤三联混动");
            def.put("desc", "0-210km/h · 6000转红线 · 晨曦白L6实车左翼");
            def.put("ratio", "1920×532 · 内置");
            def.put("builtin", true);
            def.put("active", BUILTIN_GEELY_3DIAL.equals(active));
            def.put("previewPath", "ui-cluster.html");
            arr.put(def);

            JSONObject rear = new JSONObject();
            rear.put("id", BUILTIN_L6_REAR);
            rear.put("name", "银河 L6 智驾车尾");
            rear.put("desc", "晨曦白实车车尾 · 实时刹车/转向/尾灯 · 极简流光车道");
            rear.put("ratio", "1920×532 · 内置");
            rear.put("builtin", true);
            rear.put("active", BUILTIN_L6_REAR.equals(active));
            rear.put("previewPath", "ui-cluster-l6rear.html");
            arr.put(rear);

            File dir = getThemesDir();
            File[] children = dir.listFiles();
            if (children != null) {
                Arrays.sort(children, Comparator.comparing(File::getName));
                for (File f : children) {
                    if (f.isFile() && isHtml(f.getName())) {
                        String id = "ext_" + stripExt(f.getName());
                        JSONObject item = new JSONObject();
                        item.put("id", id);
                        item.put("name", stripExt(f.getName()));
                        item.put("desc", "外部导入单页仪表 (" + f.getName() + ")");
                        item.put("ratio", "自定义 · 外部导入");
                        item.put("builtin", false);
                        item.put("active", id.equals(active));
                        item.put("previewPath", "themes/" + f.getName());
                        arr.put(item);
                    } else if (f.isDirectory()) {
                        File idx = new File(f, "index.html");
                        if (!idx.exists()) continue;
                        String id = "ext_" + f.getName();
                        JSONObject meta = readMetaJson(new File(f, "theme.json"));
                        JSONObject item = new JSONObject();
                        item.put("id", id);
                        item.put("name", meta.optString("name", f.getName()));
                        item.put("desc", meta.optString("desc", "外部导入主题包 (" + f.getName() + ")"));
                        item.put("ratio", meta.optString("ratio", "自定义 · 主题包"));
                        item.put("builtin", false);
                        item.put("active", id.equals(active));
                        item.put("previewPath", "themes/" + f.getName() + "/index.html");
                        arr.put(item);
                    }
                }
            }
        } catch (Throwable ignored) {}
        return arr.toString();
    }

    public String resolveThemeUrl(String themeId) {
        if (themeId == null || BUILTIN_GEELY_3DIAL.equals(themeId)) {
            return ConfigStore.resolveUrl(ctx, "ui-cluster.html");
        }
        if (BUILTIN_L6_REAR.equals(themeId)) {
            return ConfigStore.resolveUrl(ctx, "ui-cluster-l6rear.html");
        }
        String rawName = themeId.startsWith("ext_") ? themeId.substring(4) : themeId;
        File dir = getThemesDir();
        File singleHtml = new File(dir, rawName + ".html");
        if (singleHtml.exists() && singleHtml.isFile()) {
            return "file://" + singleHtml.getAbsolutePath();
        }
        File singleHtm = new File(dir, rawName + ".htm");
        if (singleHtm.exists() && singleHtm.isFile()) {
            return "file://" + singleHtm.getAbsolutePath();
        }
        File subIdx = new File(new File(dir, rawName), "index.html");
        if (subIdx.exists() && subIdx.isFile()) {
            return "file://" + subIdx.getAbsolutePath();
        }
        return ConfigStore.resolveUrl(ctx, "ui-cluster.html");
    }

    public byte[] readThemeAsset(String relPath) {
        if (relPath == null || relPath.contains("..")) return null;
        File target = new File(getThemesDir(), relPath);
        if (!target.exists() || !target.isFile()) return null;
        try (InputStream is = new FileInputStream(target)) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
            return bos.toByteArray();
        } catch (Throwable t) {
            return null;
        }
    }

    public String importThemeBase64(String fileName, String base64) {
        try {
            byte[] data = Base64.decode(base64, Base64.DEFAULT);
            return importThemeBytes(fileName, data);
        } catch (Throwable t) {
            return "ERR:" + t.getMessage();
        }
    }

    public String importThemeBytes(String fileName, byte[] data) {
        if (fileName == null || data == null || data.length == 0) return "ERR:空文件";
        String clean = sanitizeName(fileName);
        File dir = getThemesDir();
        try {
            if (clean.toLowerCase().endsWith(".zip")) {
                String folderName = stripExt(clean);
                File outDir = new File(dir, folderName);
                deleteRecursive(outDir);
                //noinspection ResultOfMethodCallIgnored
                outDir.mkdirs();
                boolean foundHtml = false;
                try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(data))) {
                    ZipEntry ze;
                    while ((ze = zis.getNextEntry()) != null) {
                        String ename = ze.getName().replace('\\', '/');
                        if (ename.contains("..") || ename.startsWith("/")) continue;
                        File out = new File(outDir, ename);
                        if (ze.isDirectory()) {
                            //noinspection ResultOfMethodCallIgnored
                            out.mkdirs();
                        } else {
                            File parent = out.getParentFile();
                            if (parent != null && !parent.exists()) {
                                //noinspection ResultOfMethodCallIgnored
                                parent.mkdirs();
                            }
                            try (FileOutputStream fos = new FileOutputStream(out)) {
                                byte[] buf = new byte[8192];
                                int n;
                                while ((n = zis.read(buf)) > 0) fos.write(buf, 0, n);
                            }
                            if (ename.equalsIgnoreCase("index.html")) foundHtml = true;
                        }
                    }
                }
                if (!foundHtml) {
                    // Promote first .html file to index.html if needed
                    File[] fs = outDir.listFiles();
                    if (fs != null) {
                        for (File f : fs) {
                            if (f.isFile() && isHtml(f.getName())) {
                                //noinspection ResultOfMethodCallIgnored
                                f.renameTo(new File(outDir, "index.html"));
                                foundHtml = true;
                                break;
                            }
                        }
                    }
                }
                if (!foundHtml) {
                    deleteRecursive(outDir);
                    return "ERR:ZIP 包内未找到 index.html";
                }
                return "ext_" + folderName;
            } else if (isHtml(clean)) {
                String stem = stripExt(clean);
                File dest = new File(dir, stem + ".html");
                try (FileOutputStream fos = new FileOutputStream(dest)) {
                    fos.write(data);
                }
                return "ext_" + stem;
            } else {
                return "ERR:仅支持 .html 或 .zip 主题包";
            }
        } catch (Throwable t) {
            return "ERR:" + t.getMessage();
        }
    }

    public boolean deleteTheme(String themeId) {
        if (themeId == null || BUILTIN_GEELY_3DIAL.equals(themeId) || BUILTIN_L6_REAR.equals(themeId)) return false;
        String rawName = themeId.startsWith("ext_") ? themeId.substring(4) : themeId;
        File dir = getThemesDir();
        boolean removed = false;
        File f1 = new File(dir, rawName + ".html");
        if (f1.exists()) removed |= f1.delete();
        File f2 = new File(dir, rawName + ".htm");
        if (f2.exists()) removed |= f2.delete();
        File d1 = new File(dir, rawName);
        if (d1.exists() && d1.isDirectory()) {
            deleteRecursive(d1);
            removed = true;
        }
        if (themeId.equals(getActiveThemeId())) {
            setActiveThemeId(BUILTIN_GEELY_3DIAL);
        }
        return removed;
    }

    private static JSONObject readMetaJson(File f) {
        if (!f.exists() || !f.isFile()) return new JSONObject();
        try (InputStream is = new FileInputStream(f)) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
            return new JSONObject(new String(bos.toByteArray(), StandardCharsets.UTF_8));
        } catch (Throwable t) {
            return new JSONObject();
        }
    }

    private static boolean isHtml(String n) {
        String l = n.toLowerCase();
        return l.endsWith(".html") || l.endsWith(".htm");
    }

    private static String stripExt(String n) {
        int i = n.lastIndexOf('.');
        return i > 0 ? n.substring(0, i) : n;
    }

    private static String sanitizeName(String n) {
        String base = n.replace('\\', '/');
        int slash = base.lastIndexOf('/');
        if (slash >= 0) base = base.substring(slash + 1);
        base = base.replaceAll("[^a-zA-Z0-9._\\-\\u4e00-\\u9fa5]", "_");
        return base.isEmpty() ? "custom_theme.html" : base;
    }

    private static void deleteRecursive(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] cs = f.listFiles();
            if (cs != null) {
                for (File c : cs) deleteRecursive(c);
            }
        }
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }
}
