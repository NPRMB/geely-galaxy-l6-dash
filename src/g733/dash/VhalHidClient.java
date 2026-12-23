package g733.dash;

import android.os.HwBinder;
import android.os.HwBlob;
import android.os.HwParcel;
import android.os.IHwBinder;
import android.os.IHwInterface;
import android.os.RemoteException;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Strictly READ-ONLY HIDL VHAL 2.0 client (android.hardware.automotive.vehicle@2.0::IVehicle/default).
 * Intentionally omits set() (transact code 4) for vehicle driving safety.
 */
public final class VhalHidClient {

    private static final String IFACE_IBASE = "android.hidl.base@1.0::IBase";
    private static final String IFACE_IVEHICLE = "android.hardware.automotive.vehicle@2.0::IVehicle";
    private static final String IFACE_CALLBACK = "android.hardware.automotive.vehicle@2.0::IVehicleCallback";

    private static final int TYPE_MASK = 0x00ff0000;
    private static final int AREA_MASK = 0x0f000000;
    private static final int AREA_GLOBAL = 0x01000000;

    private static final int TYPE_STRING = 0x00100000;
    private static final int TYPE_BOOLEAN = 0x00200000;
    private static final int TYPE_INT32 = 0x00400000;
    private static final int TYPE_INT32_VEC = 0x00410000;
    private static final int TYPE_INT64 = 0x00500000;
    private static final int TYPE_INT64_VEC = 0x00510000;
    private static final int TYPE_FLOAT = 0x00600000;
    private static final int TYPE_FLOAT_VEC = 0x00610000;
    private static final int TYPE_BYTES = 0x00700000;

    public interface Listener {
        void onPropertyValue(int propId, Object decodedValue);
    }

    public static final class PropCfg {
        public int prop;
        public int access;
        public int changeMode;
        public int firstAreaId;
        public float minRate;
        public float maxRate;
    }

    private IHwBinder service;
    private CallbackStub callback;
    private final List<Integer> subscribedIds = new ArrayList<>();

    public int connectAndSubscribe(final Listener listener) throws Exception {
        HwBinder.configureRpcThreadpool(4L, false);
        service = HwBinder.getService(IFACE_IVEHICLE, "default", false);
        if (service == null) {
            throw new IllegalStateException("IVehicle/default unavailable");
        }

        List<PropCfg> configs = getAllPropConfigs();
        if (configs.isEmpty()) {
            throw new IllegalStateException("IVehicle returned 0 configs");
        }

        // Initial read snapshot for all readable properties
        for (PropCfg cfg : configs) {
            if ((cfg.access & 1) == 0) continue;
            try {
                Object val = getOne(cfg.prop, cfg.firstAreaId);
                if (val != null) {
                    listener.onPropertyValue(cfg.prop, val);
                }
            } catch (Throwable ignored) {
            }
        }

        // Subscribe to all readable dynamic properties (event-driven, zero polling)
        callback = new CallbackStub(listener);
        List<PropCfg> subList = new ArrayList<>();
        for (PropCfg cfg : configs) {
            if ((cfg.access & 1) != 0 && cfg.changeMode != 0) {
                subList.add(cfg);
            }
        }
        int st = subscribeBatch(subList);
        if (st == 0) {
            for (PropCfg c : subList) subscribedIds.add(c.prop);
        } else {
            for (PropCfg c : subList) {
                if (subscribeBatch(Collections.singletonList(c)) == 0) {
                    subscribedIds.add(c.prop);
                }
            }
        }
        return configs.size();
    }

    public void close() {
        IHwBinder s = service;
        CallbackStub cb = callback;
        if (s != null && cb != null) {
            for (int pid : subscribedIds) {
                try {
                    HwParcel req = new HwParcel();
                    req.writeInterfaceToken(IFACE_IVEHICLE);
                    req.writeStrongBinder(cb);
                    req.writeInt32(pid);
                    HwParcel rep = new HwParcel();
                    try {
                        s.transact(6, req, rep, 0);
                    } finally {
                        rep.release();
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        subscribedIds.clear();
        callback = null;
        service = null;
    }

    private List<PropCfg> getAllPropConfigs() throws RemoteException {
        HwParcel req = new HwParcel();
        req.writeInterfaceToken(IFACE_IVEHICLE);
        HwParcel rep = new HwParcel();
        try {
            service.transact(1, req, rep, 0);
            rep.verifySuccess();
            req.releaseTemporaryStorage();
            List<PropCfg> out = new ArrayList<>();
            HwBlob vec = rep.readBuffer(16L);
            int count = vec.getInt32(8L);
            HwBlob buf = rep.readEmbeddedBuffer((long) count * 72L, vec.handle(), 0L, true);
            for (int i = 0; i < count; i++) {
                long off = (long) i * 72L;
                PropCfg c = new PropCfg();
                c.prop = buf.getInt32(off);
                c.access = buf.getInt32(off + 4L);
                c.changeMode = buf.getInt32(off + 8L);
                int areaCnt = buf.getInt32(off + 24L);
                HwBlob areaBuf = rep.readEmbeddedBuffer((long) areaCnt * 40L, buf.handle(), off + 16L, true);
                if ((c.prop & AREA_MASK) == AREA_GLOBAL || areaCnt == 0) {
                    c.firstAreaId = 0;
                } else {
                    c.firstAreaId = areaBuf.getInt32(0L);
                }
                int cfgArrCnt = buf.getInt32(off + 40L);
                rep.readEmbeddedBuffer((long) cfgArrCnt * 4L, buf.handle(), off + 32L, true);
                String cfgStr = buf.getString(off + 48L);
                if (cfgStr == null) cfgStr = "";
                rep.readEmbeddedBuffer(cfgStr.getBytes(StandardCharsets.UTF_8).length + 1L, buf.handle(), off + 48L, false);
                c.minRate = buf.getFloat(off + 64L);
                c.maxRate = buf.getFloat(off + 68L);
                out.add(c);
            }
            return out;
        } finally {
            rep.release();
        }
    }

    private Object getOne(int prop, int areaId) throws RemoteException {
        HwParcel req = new HwParcel();
        req.writeInterfaceToken(IFACE_IVEHICLE);
        HwBlob blob = new HwBlob(104);
        blob.putInt64(0L, 0L);
        blob.putInt32(8L, areaId);
        blob.putInt32(12L, prop);
        blob.putInt32(16L, 0);
        long raw = 24L;
        for (int idx = 0; idx < 4; idx++) {
            long vo = raw + idx * 16L;
            blob.putInt32(vo + 8L, 0);
            blob.putBool(vo + 12L, false);
            blob.putBlob(vo, new HwBlob(0));
        }
        blob.putString(raw + 64L, "");
        req.writeBuffer(blob);

        HwParcel rep = new HwParcel();
        try {
            service.transact(3, req, rep, 0);
            rep.verifySuccess();
            req.releaseTemporaryStorage();
            int status = rep.readInt32();
            if (status != 0) return null;
            HwBlob vb = rep.readBuffer(104L);
            return decodePropValue(rep, vb, 0L);
        } finally {
            rep.release();
        }
    }

    private int subscribeBatch(List<PropCfg> cfgs) throws RemoteException {
        HwParcel req = new HwParcel();
        req.writeInterfaceToken(IFACE_IVEHICLE);
        req.writeStrongBinder(callback);

        HwBlob vec = new HwBlob(16);
        int n = cfgs.size();
        vec.putInt32(8L, n);
        vec.putBool(12L, false);
        HwBlob buf = new HwBlob(n * 12);
        for (int i = 0; i < n; i++) {
            PropCfg c = cfgs.get(i);
            float rate = 0.0f;
            if (c.changeMode == 2) {
                float mx = Math.max(c.minRate, c.maxRate);
                rate = Math.max(c.minRate, Math.min(5.0f, mx));
            }
            long off = (long) i * 12L;
            buf.putInt32(off, c.prop);
            buf.putFloat(off + 4L, rate);
            buf.putInt32(off + 8L, 1);
        }
        vec.putBlob(0L, buf);
        req.writeBuffer(vec);

        HwParcel rep = new HwParcel();
        try {
            service.transact(5, req, rep, 0);
            rep.verifySuccess();
            req.releaseTemporaryStorage();
            return rep.readInt32();
        } finally {
            rep.release();
        }
    }

    private static Object decodePropValue(HwParcel parcel, HwBlob blob, long off) {
        int prop = blob.getInt32(off + 12L);
        long raw = off + 24L;
        int t = prop & TYPE_MASK;

        int nI32 = blob.getInt32(raw + 8L);
        HwBlob bI32 = parcel.readEmbeddedBuffer((long) nI32 * 4L, blob.handle(), raw, true);
        int nFlt = blob.getInt32(raw + 24L);
        HwBlob bFlt = parcel.readEmbeddedBuffer((long) nFlt * 4L, blob.handle(), raw + 16L, true);
        int nI64 = blob.getInt32(raw + 40L);
        HwBlob bI64 = parcel.readEmbeddedBuffer((long) nI64 * 8L, blob.handle(), raw + 32L, true);
        int nByt = blob.getInt32(raw + 56L);
        HwBlob bByt = parcel.readEmbeddedBuffer((long) nByt, blob.handle(), raw + 48L, true);
        String str = blob.getString(raw + 64L);
        if (str == null) str = "";
        parcel.readEmbeddedBuffer(str.getBytes(StandardCharsets.UTF_8).length + 1L, blob.handle(), raw + 64L, false);

        switch (t) {
            case TYPE_STRING:
                return str;
            case TYPE_BOOLEAN:
                return nI32 > 0 ? (bI32.getInt32(0L) != 0) : Boolean.FALSE;
            case TYPE_INT32:
                return nI32 > 0 ? bI32.getInt32(0L) : 0;
            case TYPE_INT32_VEC: {
                List<Integer> l = new ArrayList<>(nI32);
                for (int i = 0; i < nI32; i++) l.add(bI32.getInt32((long) i * 4L));
                return l;
            }
            case TYPE_INT64:
                return nI64 > 0 ? bI64.getInt64(0L) : 0L;
            case TYPE_INT64_VEC: {
                List<Long> l = new ArrayList<>(nI64);
                for (int i = 0; i < nI64; i++) l.add(bI64.getInt64((long) i * 8L));
                return l;
            }
            case TYPE_FLOAT: {
                if (nFlt <= 0) return 0.0f;
                float f = bFlt.getFloat(0L);
                return (Float.isNaN(f) || Float.isInfinite(f)) ? 0.0f : f;
            }
            case TYPE_FLOAT_VEC: {
                List<Float> l = new ArrayList<>(nFlt);
                for (int i = 0; i < nFlt; i++) l.add(bFlt.getFloat((long) i * 4L));
                return l;
            }
            case TYPE_BYTES: {
                List<Integer> l = new ArrayList<>(nByt);
                for (int i = 0; i < nByt; i++) l.add(bByt.getInt8(i) & 0xff);
                return l;
            }
            default:
                return nI32 > 0 ? bI32.getInt32(0L) : str;
        }
    }

    private static final class CallbackStub extends HwBinder {
        private final Listener listener;

        CallbackStub(Listener listener) {
            this.listener = listener;
        }

        @Override
        public void onTransact(int code, HwParcel req, HwParcel rep, int flags) throws RemoteException {
            if (code == 1) {
                req.enforceInterface(IFACE_CALLBACK);
                HwBlob vec = req.readBuffer(16L);
                int count = vec.getInt32(8L);
                HwBlob buf = req.readEmbeddedBuffer((long) count * 104L, vec.handle(), 0L, true);
                for (int i = 0; i < count; i++) {
                    long off = (long) i * 104L;
                    int prop = buf.getInt32(off + 12L);
                    Object val = decodePropValue(req, buf, off);
                    if (val != null) {
                        listener.onPropertyValue(prop, val);
                    }
                }
                return;
            }
            if (code == 2 || code == 3) {
                req.enforceInterface(IFACE_CALLBACK);
                return;
            }
            if (code == 256067662) {
                req.enforceInterface(IFACE_IBASE);
                rep.writeStatus(0);
                rep.writeStringVector(new ArrayList<>(Arrays.asList(IFACE_CALLBACK, IFACE_IBASE)));
                rep.send();
            } else if (code == 256136003) {
                req.enforceInterface(IFACE_IBASE);
                rep.writeStatus(0);
                rep.writeString(IFACE_CALLBACK);
                rep.send();
            } else if (code == 256921159) {
                req.enforceInterface(IFACE_IBASE);
                rep.writeStatus(0);
                rep.send();
            } else if (code == 256398152) {
                req.enforceInterface(IFACE_IBASE);
                rep.writeStatus(0);
                HwBlob vec = new HwBlob(16);
                vec.putInt32(8L, 0);
                vec.putBool(12L, false);
                vec.putBlob(0L, new HwBlob(0));
                rep.writeBuffer(vec);
                rep.send();
            }
        }

        @Override
        public IHwInterface queryLocalInterface(String descriptor) {
            return null;
        }
    }
}
