package android.os;
import java.util.ArrayList;
public class HwParcel {
    public HwParcel() {}
    public final native void writeInterfaceToken(String interfaceName);
    public final native void enforceInterface(String interfaceName);
    public final native void writeInt32(int val);
    public final native void writeStrongBinder(IHwBinder binder);
    public final native void writeBuffer(HwBlob blob);
    public final native void writeStatus(int status);
    public final native void writeString(String val);
    public final native void writeStringVector(ArrayList<String> val);
    public final native int readInt32();
    public final native String readString();
    public final native ArrayList<String> readStringVector();
    public final native HwBlob readBuffer(long expectedSize);
    public final native HwBlob readEmbeddedBuffer(long expectedSize, long parentHandle, long parentOffset, boolean nullable);
    public final native void verifySuccess();
    public final native void releaseTemporaryStorage();
    public final native void release();
    public final native void send();
}
