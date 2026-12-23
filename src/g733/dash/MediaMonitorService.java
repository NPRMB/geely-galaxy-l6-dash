package g733.dash;

import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.util.Base64;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.util.List;

/**
 * Strictly READ-ONLY MediaSession + status-bar lyric observer.
 * Feeds song title, artist, album art (96x96 JPEG), playback progress, and live lyrics into SignalModel.
 */
public final class MediaMonitorService extends NotificationListenerService {

    private static final String TAG = "G733Media";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private MediaController activeController;
    private String lastArtKey = "";

    private final Runnable progressTick = new Runnable() {
        @Override
        public void run() {
            pollActiveSession();
            handler.postDelayed(this, 800);
        }
    };

    private final MediaController.Callback controllerCb = new MediaController.Callback() {
        @Override
        public void onMetadataChanged(MediaMetadata metadata) {
            pushFromController(activeController);
        }

        @Override
        public void onPlaybackStateChanged(PlaybackState state) {
            pushFromController(activeController);
        }
    };

    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        Log.i(TAG, "MediaMonitorService connected (read-only)");
        handler.removeCallbacks(progressTick);
        handler.post(progressTick);
    }

    @Override
    public void onListenerDisconnected() {
        handler.removeCallbacks(progressTick);
        detachController();
        super.onListenerDisconnected();
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null) return;
        String pkg = sbn.getPackageName();
        if (pkg == null) return;
        // Capture status-bar lyric pushes from QQ Music, NetEase, Kugou, Kuwo, Bluetooth, Flyme Music
        if (pkg.contains("music") || pkg.contains("kugou") || pkg.contains("kuwo")
                || pkg.contains("qqmusic") || pkg.contains("netease") || pkg.contains("bluetooth")) {
            Notification n = sbn.getNotification();
            if (n == null) return;
            CharSequence ticker = n.tickerText;
            if (ticker != null && ticker.length() > 1) {
                String line = ticker.toString().trim();
                DashService svc = DashService.getInstance();
                if (svc != null && !line.isEmpty()) {
                    svc.getModel().mediaLyric = line;
                }
            } else if (n.extras != null) {
                CharSequence txt = n.extras.getCharSequence(Notification.EXTRA_TEXT);
                if (txt != null && txt.length() > 1) {
                    DashService svc = DashService.getInstance();
                    if (svc != null && svc.getModel().mediaLyric.isEmpty()) {
                        svc.getModel().mediaLyric = txt.toString().trim();
                    }
                }
            }
        }
    }

    private void pollActiveSession() {
        try {
            MediaSessionManager mgr = (MediaSessionManager) getSystemService(Context.MEDIA_SESSION_SERVICE);
            if (mgr == null) return;
            ComponentName cn = new ComponentName(this, MediaMonitorService.class);
            List<MediaController> list = mgr.getActiveSessions(cn);
            MediaController pick = null;
            if (list != null && !list.isEmpty()) {
                for (MediaController mc : list) {
                    PlaybackState ps = mc.getPlaybackState();
                    if (ps != null && ps.getState() == PlaybackState.STATE_PLAYING) {
                        pick = mc;
                        break;
                    }
                }
                if (pick == null) pick = list.get(0);
            }
            if (pick != activeController) {
                detachController();
                activeController = pick;
                if (activeController != null) {
                    activeController.registerCallback(controllerCb, handler);
                }
            }
            pushFromController(activeController);
        } catch (Throwable ignored) {
        }
    }

    private void detachController() {
        if (activeController != null) {
            try { activeController.unregisterCallback(controllerCb); } catch (Throwable ignored) {}
            activeController = null;
        }
    }

    private void pushFromController(MediaController mc) {
        DashService svc = DashService.getInstance();
        if (svc == null) return;
        SignalModel m = svc.getModel();
        if (mc == null) {
            m.mediaPlaying = false;
            return;
        }
        MediaMetadata meta = mc.getMetadata();
        PlaybackState ps = mc.getPlaybackState();
        String pkg = mc.getPackageName();
        m.mediaSource = friendlySource(pkg);
        if (meta != null) {
            String title = safeStr(meta.getString(MediaMetadata.METADATA_KEY_TITLE));
            String artist = safeStr(meta.getString(MediaMetadata.METADATA_KEY_ARTIST));
            String album = safeStr(meta.getString(MediaMetadata.METADATA_KEY_ALBUM));
            long dur = meta.getLong(MediaMetadata.METADATA_KEY_DURATION);
            if (!title.isEmpty() && !title.equals(m.mediaTitle)) {
                m.mediaLyric = ""; // reset lyric on track change
            }
            m.mediaTitle = title;
            m.mediaArtist = artist;
            m.mediaAlbum = album;
            m.mediaDurMs = Math.max(0L, dur);

            // Some car players push current lyric into DISPLAY_SUBTITLE
            String sub = safeStr(meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE));
            if (!sub.isEmpty() && !sub.equals(artist) && !sub.equals(album)) {
                m.mediaLyric = sub;
            }

            String artKey = title + "|" + artist;
            if (!artKey.equals(lastArtKey)) {
                lastArtKey = artKey;
                Bitmap bmp = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
                if (bmp == null) bmp = meta.getBitmap(MediaMetadata.METADATA_KEY_ART);
                m.mediaArtB64 = encodeThumb(bmp);
            }
        }
        if (ps != null) {
            m.mediaPlaying = (ps.getState() == PlaybackState.STATE_PLAYING);
            long pos = ps.getPosition();
            m.mediaPosMs = Math.max(0L, pos);
        }
    }

    private static String encodeThumb(Bitmap bmp) {
        if (bmp == null) return "";
        try {
            Bitmap scaled = Bitmap.createScaledBitmap(bmp, 96, 96, true);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            scaled.compress(Bitmap.CompressFormat.JPEG, 78, bos);
            if (scaled != bmp) scaled.recycle();
            return "data:image/jpeg;base64," + Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP);
        } catch (Throwable t) {
            return "";
        }
    }

    private static String friendlySource(String pkg) {
        if (pkg == null) return "车机媒体";
        if (pkg.contains("qqmusic")) return "QQ 音乐";
        if (pkg.contains("netease")) return "网易云音乐";
        if (pkg.contains("kugou")) return "酷狗音乐";
        if (pkg.contains("kuwo")) return "酷我音乐";
        if (pkg.contains("bluetooth")) return "蓝牙音乐";
        return "车机媒体";
    }

    private static String safeStr(String s) {
        return s == null ? "" : s.trim();
    }
}
