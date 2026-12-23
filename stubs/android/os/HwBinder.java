package android.os;
public abstract class HwBinder implements IHwBinder {
    public static native IHwBinder getService(String iface, String serviceName, boolean retry) throws RemoteException;
    public static native void configureRpcThreadpool(long maxThreads, boolean callerWillJoin);
    public static native void enableInstrumentation();
    public abstract void onTransact(int code, HwParcel request, HwParcel reply, int flags) throws RemoteException;
    public final native void transact(int code, HwParcel request, HwParcel reply, int flags) throws RemoteException;
    public IHwInterface queryLocalInterface(String descriptor) { return null; }
    public boolean linkToDeath(DeathRecipient recipient, long cookie) { return true; }
    public boolean unlinkToDeath(DeathRecipient recipient) { return true; }
}
