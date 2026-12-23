package android.os;
public class HwBlob {
    public HwBlob(int size) {}
    public final native long handle();
    public final native byte getInt8(long offset);
    public final native int getInt32(long offset);
    public final native long getInt64(long offset);
    public final native float getFloat(long offset);
    public final native String getString(long offset);
    public final native void putInt8(long offset, byte x);
    public final native void putInt8Array(long offset, byte[] x);
    public final native void putInt32(long offset, int x);
    public final native void putInt64(long offset, long x);
    public final native void putFloat(long offset, float x);
    public final native void putBool(long offset, boolean x);
    public final native void putString(long offset, String x);
    public final native void putBlob(long offset, HwBlob blob);
}
