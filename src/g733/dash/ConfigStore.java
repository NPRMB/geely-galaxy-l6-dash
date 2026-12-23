package g733.dash;

import android.content.Context;
import android.os.Environment;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;

/**
 * Loads HTML/JSON pages with external hot-reload override:
 * 1) /sdcard/Android/media/g733.dash/<name> (if present, instant hot-reload without rebuilding APK)
 * 2) APK assets/<name> fallback
 */
public final class ConfigStore {

    public static final File EXTERNAL_DIR =
            new File(Environment.getExternalStorageDirectory(), "Android/media/g733.dash");

    public static String resolveUrl(Context ctx, String fileName) {
        File ext = new File(EXTERNAL_DIR, fileName);
        if (ext.exists() && ext.isFile() && ext.canRead()) {
            return "file://" + ext.getAbsolutePath();
        }
        return "file:///android_asset/" + fileName;
    }

    public static byte[] readFileBytes(Context ctx, String fileName) {
        File ext = new File(EXTERNAL_DIR, fileName);
        if (ext.exists() && ext.isFile() && ext.canRead()) {
            try (InputStream is = new FileInputStream(ext)) {
                return readAll(is);
            } catch (Throwable ignored) {
            }
        }
        try (InputStream is = ctx.getAssets().open(fileName)) {
            return readAll(is);
        } catch (Throwable t) {
            return null;
        }
    }

    private static byte[] readAll(InputStream is) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) > 0) {
            bos.write(buf, 0, n);
        }
        return bos.toByteArray();
    }
}
