package g733.dash;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Isolated catalog of the 24 G733 (Galaxy L6) body & comfort control interfaces.
 *
 * SAFETY LOCK:
 * - CONTROL_ENABLED is hardcoded to false and NO UI buttons or HTTP write endpoints are exposed.
 * - Strictly excludes powertrain, braking, steering, and ADAS ECUs.
 * - Safety-sensitive body items (trunk, mirrors, windows, sunroof) carry requiresPark=true.
 */
public final class BodyControlCatalog {

    /** Master kill-switch: keep false until UI/interlock is explicitly designed and enabled. */
    public static final boolean CONTROL_ENABLED = false;

    public enum Domain {
        HIDL_VHAL,
        ECARX_VENDOR
    }

    public static final class Entry {
        public final String key;
        public final String label;
        public final Domain domain;
        public final int readId;
        public final int writeId;
        public final String writeName;
        public final int minVal;
        public final int maxVal;
        public final boolean requiresPark;

        Entry(String key, String label, Domain domain, int readId, int writeId,
              String writeName, int minVal, int maxVal, boolean requiresPark) {
            this.key = key;
            this.label = label;
            this.domain = domain;
            this.readId = readId;
            this.writeId = writeId;
            this.writeName = writeName;
            this.minVal = minVal;
            this.maxVal = maxVal;
            this.requiresPark = requiresPark;
        }
    }

    private static final Map<String, Entry> ENTRIES;

    static {
        Map<String, Entry> m = new LinkedHashMap<>();
        // 1-4: Four power windows (ECarX vendor domain)
        add(m, "win_fl", "左前车窗", Domain.ECARX_VENDOR, 0x214078EE, 0x21407577, "WinOpenDrvrReq", 0, 100, true);
        add(m, "win_fr", "右前车窗", Domain.ECARX_VENDOR, 0x214078EF, 0x21407578, "WinOpenPassReq", 0, 100, true);
        add(m, "win_rl", "左后车窗", Domain.ECARX_VENDOR, 0x214078F0, 0x21407579, "WinOpenReLeReq", 0, 100, true);
        add(m, "win_rr", "右后车窗", Domain.ECARX_VENDOR, 0x214078F1, 0x2140757A, "WinOpenReRiReq", 0, 100, true);
        // 5-8: Four interior reading lights (HIDL)
        add(m, "read_fl", "左前阅读灯", Domain.HIDL_VHAL, 0x2140303F, 0x21403039, "HU_READLIOPENREQFRONTLEFT", 0, 2, false);
        add(m, "read_fr", "右前阅读灯", Domain.HIDL_VHAL, 0x21403040, 0x2140303A, "HU_READLIOPENREQFRONTRIGHT", 0, 2, false);
        add(m, "read_rl", "左后阅读灯", Domain.HIDL_VHAL, 0x21403041, 0x2140303B, "HU_READLIOPENREQSECONDROWLEFT", 0, 2, false);
        add(m, "read_rr", "右后阅读灯", Domain.HIDL_VHAL, 0x21403042, 0x2140303C, "HU_READLIOPENREQSECONDROWRIGHT", 0, 2, false);
        // 9-12: Cluster state, trunk, sunroof, sunshade
        add(m, "dim_state", "仪表显隐通知", Domain.ECARX_VENDOR, 0x21708B2B, 0x21408639, "cbnotifdimshowhide", 0, 3, false);
        add(m, "trunk", "后备箱开启", Domain.HIDL_VHAL, 0x21402004, 0x2140301B, "HU_TRUNKOPENHMIREQ", 0, 1, true);
        add(m, "sunroof", "天窗开度", Domain.HIDL_VHAL, 0x2140300D, 0x2140300B, "HU_SUNROOFOPENPOSNREQ", 0, 26, true);
        add(m, "sunshade", "遮阳帘开度", Domain.HIDL_VHAL, 0x21403010, 0x2140300E, "HU_SUNCURTOPENPOSNREQ", 0, 26, true);
        // 13-20: HVAC & mirror fold (ECarX vendor domain)
        add(m, "hvac_temp_l", "主驾空调温度", Domain.ECARX_VENDOR, 0x2170899E, 0x2140850A, "cbcllefttemp", 1, 27, false);
        add(m, "hvac_temp_r", "副驾空调温度", Domain.ECARX_VENDOR, 0x2170899F, 0x2140850B, "cbclrighttemp", 1, 27, false);
        add(m, "hvac_recirc", "空调内外循环", Domain.ECARX_VENDOR, 0x21708998, 0x21408504, "cbclrcirc", 0, 1, false);
        add(m, "hvac_fan", "空调风速", Domain.ECARX_VENDOR, 0x2170899D, 0x21408509, "cbclfanlevel", 0, 9, false);
        add(m, "mirror_fold", "后视镜折叠", Domain.ECARX_VENDOR, 0x21708CDB, 0x21408750, "cbrearmirrfoldsetting", 0, 1, true);
        add(m, "hvac_mode", "空调吹风模式", Domain.ECARX_VENDOR, 0x21708999, 0x21408505, "cbclmodefrstleft", 0, 6, false);
        add(m, "defrost_f", "前除霜", Domain.ECARX_VENDOR, 0x217089A0, 0x2140850C, "cbclmaxdefrost", 0, 1, false);
        add(m, "defrost_r", "后除霜", Domain.ECARX_VENDOR, 0x217089A4, 0x2140850E, "cbclreardefrost", 0, 1, false);
        // 21-24: Front seat ventilation & heating (ECarX vendor domain)
        add(m, "seat_vent_l", "主驾座椅通风", Domain.ECARX_VENDOR, 0x217089DE, 0x21408536, "cbscvfirstlelvl", 0, 3, false);
        add(m, "seat_vent_r", "副驾座椅通风", Domain.ECARX_VENDOR, 0x217089DF, 0x21408537, "cbscvfirstrilvl", 0, 3, false);
        add(m, "seat_heat_l", "主驾座椅加热", Domain.ECARX_VENDOR, 0x217089D2, 0x2140852E, "cbschfirstlelvl", 0, 3, false);
        add(m, "seat_heat_r", "副驾座椅加热", Domain.ECARX_VENDOR, 0x217089D3, 0x2140852F, "cbschfirstrilvl", 0, 3, false);
        ENTRIES = Collections.unmodifiableMap(m);
    }

    private static void add(Map<String, Entry> m, String key, String label, Domain domain,
                            int readId, int writeId, String writeName, int minVal, int maxVal, boolean requiresPark) {
        m.put(key, new Entry(key, label, domain, readId, writeId, writeName, minVal, maxVal, requiresPark));
    }

    public static Map<String, Entry> all() {
        return ENTRIES;
    }

    public static Entry get(String key) {
        return ENTRIES.get(key);
    }

    public static boolean canExecute(Entry e, SignalModel model) {
        if (!CONTROL_ENABLED || e == null || model == null) return false;
        if (e.requiresPark) {
            return false;
        }
        return true;
    }

    private BodyControlCatalog() {}
}
