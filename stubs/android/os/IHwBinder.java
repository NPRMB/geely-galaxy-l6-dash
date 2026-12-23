package android.os;
public interface IHwBinder {
    public interface DeathRecipient {
        void serviceDied(long cookie);
    }
    void transact(int code, HwParcel request, HwParcel reply, int flags) throws RemoteException;
    IHwInterface queryLocalInterface(String descriptor);
    boolean linkToDeath(DeathRecipient recipient, long cookie);
    boolean unlinkToDeath(DeathRecipient recipient);
}
