package g733.dash;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe G733 vehicle signal state model & JSON serializer.
 * 100% read-only model derived from verified G733 OEM VHAL dictionary.
 */
public final class SignalModel {

    // Core VHAL Property IDs verified on G733
    public static final int PROP_ENGINE_RPM        = 0x21401DA3;
    public static final int PROP_ENGINE_STATE      = 0x21401DCA;
    public static final int PROP_GEAR_LEVER        = 0x21401A01;
    public static final int PROP_GEAR_ACTUAL       = 0x21401A02;
    public static final int PROP_GEAR_PT_ACT       = 0x21403204;
    public static final int PROP_POWER_FLOW        = 0x21401DA4;
    public static final int PROP_POWER_PERCENT     = 0x21401D9F;
    public static final int PROP_TOTAL_DRIVE_PWR   = 0x21401DDB;
    public static final int PROP_REGEN_LEVEL       = 0x21401DA7;
    public static final int PROP_SPEED_CLUSTER     = 0x21401B54;
    public static final int PROP_SPEED_AOSP        = 0x11600207;
    public static final int PROP_ACCEL_PEDAL       = 0x21601DC8;
    public static final int PROP_BRAKE_PEDAL       = 0x21403196;
    public static final int PROP_STEER_ANGLE       = 0x21401CEF;
    public static final int PROP_SOC_PRECISE       = 0x21401A79;
    public static final int PROP_HV_VOLTAGE        = 0x21401DB9;
    public static final int PROP_HV_CURRENT        = 0x21601DBA;
    public static final int PROP_HV_CONV_PWR       = 0x21403238;
    public static final int PROP_ODO_TOTAL         = 0x214031CD;
    public static final int PROP_ODO_EV            = 0x214031CE;
    public static final int PROP_ODO_ENG           = 0x214031CF;
    public static final int PROP_OIL_HEALTH        = 0x214031D1;
    public static final int PROP_OIL_DAYS          = 0x214031D0;
    public static final int PROP_AMBIENT_TEMP      = 0x21401B52;
    public static final int PROP_CABIN_TEMP        = 0x21603157;
    public static final int PROP_TPMS_FL_P         = 0x21601C14;
    public static final int PROP_TPMS_FL_T         = 0x21401C15;
    public static final int PROP_TPMS_FR_P         = 0x21601C1C;
    public static final int PROP_TPMS_FR_T         = 0x21401C1D;
    public static final int PROP_TPMS_RL_P         = 0x21601C18;
    public static final int PROP_TPMS_RL_T         = 0x21401C19;
    public static final int PROP_TPMS_RR_P         = 0x21601C20;
    public static final int PROP_TPMS_RR_T         = 0x21401C21;

    // Cluster & Telltale VHAL Property IDs verified from G733 dictionary (read-only)
    public static final int PROP_FUEL_CAPACITY     = 0x11600104;
    public static final int PROP_FUEL_LEVEL        = 0x11600307;
    public static final int PROP_FUEL_LEVEL_LOW    = 0x11200405;
    public static final int PROP_RANGE_REMAINING   = 0x11600308;
    public static final int PROP_RANGE_EXTD        = 0x21401D45;
    public static final int PROP_RANGE_BEV         = 0x21401D46;
    public static final int PROP_DRIVE_MODE_ACT    = 0x21401DB5;
    // Real-car calibrated G733/L7/L6 OEM VHAL IDs (read-only)
    public static final int PROP_G733_EV_RANGE     = 561025079;
    public static final int PROP_G733_FUEL_PCT     = 561024448;
    public static final int PROP_G733_FUEL_RANGE   = 561024549;
    public static final int PROP_G733_DRIVE_MODE   = 561023639;
    public static final int PROP_CONS_RANGE_SETTING = 0x21403243; // HU_EGYAVGCNSDSTSG (0=50km, 1=100km)

    // Verified G733 OEM ADAS / ACC / ICC / LKA / TSR / 11-Object SR Properties (100% read-only)
    public static final int PROP_ADAS_LAT_INDCR    = 0x21401AC2; // ASYALATINDCR (0/1=off, 2=standby, 3=active)
    public static final int PROP_ADAS_LGT_INDCR    = 0x21401AC3; // ASYALGTINDCR (0/1=off, 2=standby, 3=active, 4=override)
    public static final int PROP_ADAS_DRV_TYP      = 0x21401AC5; // ASYAUTDRVCTRLTYP (1=ACC, 2=ICC/G-Pilot)
    public static final int PROP_ADAS_EMG_LANE     = 0x21401AC6; // ASYEMGYLANEWARN
    public static final int PROP_ADAS_CRS_STS      = 0x21401AC9; // CRSCTRLRSTS
    public static final int PROP_ADAS_LKA_STS      = 0x21401AEC; // ASYLANEKEEPAIDSTS
    public static final int PROP_ADAS_SET_SPD      = 0x21401B9E; // DISPSPDSETFORLGTCTRL (km/h)
    public static final int PROP_ADAS_TIME_GAP     = 0x21401B9F; // DISPTSLLNFOFORLGTCTRL (1..3)
    public static final int PROP_ADAS_ROAD_CRVT    = 0x21401B18; // ASYROADCRVT (128 = straight)
    public static final int PROP_ADAS_LANE_LE_A    = 0x21401ADE; // ASYLINELEPAHPRMA ((raw-3000)*0.01m)
    public static final int PROP_ADAS_LANE_RI_A    = 0x21401AFB; // ASYLINERIPAHPRMA ((raw-3000)*0.01m)
    public static final int PROP_ADAS_LANE_LE_T    = 0x21401AEA; // ASYLINELETYP
    public static final int PROP_ADAS_LANE_LE_C    = 0x21401AEB; // ASYLINELECOLOR
    public static final int PROP_ADAS_LANE_RI_T    = 0x21401B03; // ASYLINERITYP
    public static final int PROP_ADAS_LANE_RI_C    = 0x21401B04; // ASYLINERICOLOR
    public static final int PROP_ADAS_TSR_CAM      = 0x21401AD4; // SPDLIMCAMFIRST
    public static final int PROP_ADAS_TSR_FIRST    = 0x21401A27; // SPDLIMFIRST
    public static final int PROP_ADAS_BSD_L        = 0x21401A19; // LCMAINDCNLE
    public static final int PROP_ADAS_BSD_R        = 0x21401A1A; // LCMAINDCNRI
    public static final int PROP_ADAS_OBJ1_TYP     = 0x21401B6F; // + i*2 for OBJ 1..11 TYP
    public static final int PROP_ADAS_OBJ1_LAT     = 0x21401B70; // + i*2 for OBJ 1..11 DSTLAT ((raw-250)*0.1m)
    public static final int PROP_ADAS_OBJ1_LGT     = 0x21401BA9; // + i*3 for OBJ 1..11 DSTLGT (raw-30 m)
    public static final int PROP_ADAS_OBJ1_HD      = 0x21401BAA; // + i*3 for OBJ 1..11 HDDIR (raw*0.1 deg)
    public static final int PROP_ADAS_OBJ1_COL     = 0x21401BAB; // + i*3 for OBJ 1..11 COLOR
    public static final int PROP_POS_LIGHT         = 0x21401A5B;
    public static final int PROP_LOW_BEAM          = 0x21401BA6;
    public static final int PROP_HIGH_BEAM         = 0x21401A5D;
    public static final int PROP_FOG_LIGHT         = 0x11400E02;
    public static final int PROP_TURN_SIGNAL       = 0x11400408;
    public static final int PROP_TURN_L_APA        = 0x21401664; // APA_EXTRLTGSTSTURNINDRLE (0/1 live verified)
    public static final int PROP_TURN_R_APA        = 0x21401665; // APA_EXTRLTGSTSTURNINDRRI (0/1 live verified)
    public static final int PROP_TURN_LCM          = 0x21402009; // LCM_INDCRDISP (0=off, 1=L, 2=R)
    public static final int PROP_HAZARD_LIGHT      = 0x11400E03;
    public static final int PROP_PARKING_BRAKE     = 0x11200402;
    public static final int PROP_EPB_LAMP          = 0x21402008;
    public static final int PROP_AUTO_HOLD         = 0x21401A67;
    public static final int PROP_DOOR_PASS         = 0x21401A11;
    public static final int PROP_DOOR_DRVR         = 0x21401A12;
    public static final int PROP_TPMS_FL_WARN      = 0x21401BF6;
    public static final int PROP_TPMS_FR_WARN      = 0x21401BF7;
    public static final int PROP_TPMS_RL_WARN      = 0x21401BF8;
    public static final int PROP_TPMS_RR_WARN      = 0x21401BF9;

    // Additional live-verified G733 read-only HIDL properties (VHAL key, radars, DOW, body)
    public static final int PROP_HW_KEY_INPUT      = 0x11410A10; // INT32_VEC [action(0=DOWN,1=UP), keyCode, display]
    public static final int PROP_DOW_LEFT          = 0x21401A1B; // CLUSTER_CHIME_LETTCLV (0=off,1=warn,3=crit)
    public static final int PROP_DOW_RIGHT         = 0x21401A1C; // CLUSTER_CHIME_RITTCLV
    public static final int PROP_RADAR_FL_OUT      = 0x21401655; // APA_OUTDSNSRDSTOFFRNTLEBLK1 (cm)
    public static final int PROP_RADAR_FR_OUT      = 0x2140165A; // APA_OUTDSNSRDSTOFFRNTRIBLK1 (cm)
    public static final int PROP_RADAR_RL_OUT      = 0x2140164D; // APA_OUTDSNSRDSTOFRELEBLK1 (cm)
    public static final int PROP_RADAR_RL_IN       = 0x2140164F; // APA_INSDSNSRDSTOFRELEBLK1 (cm)
    public static final int PROP_RADAR_RR_IN       = 0x21401651; // APA_INSDSNSRDSTOFRERIBLK1 (cm)
    public static final int PROP_RADAR_RR_OUT      = 0x21401653; // APA_OUTDSNSRDSTOFRERIBLK1 (cm)
    public static final int PROP_APA_INDCR         = 0x21401666; // APA_INDCRSTS (0=off,1=L,2=R,3=hazard)
    public static final int PROP_TRUNK_STS         = 0x21402004; // LCM_TRSTS (1=open, 0/2=closed)
    public static final int PROP_REAR_FOG_HU       = 0x21403195; // HU_EXTRLTGSTSREFOG (1=on)
    public static final int PROP_MIRROR_DRVR       = 0x21403015; // HU_MIRRFOLDSTSATDRVR (1=open, 4=folded)
    public static final int PROP_MIRROR_PASS       = 0x21403016; // HU_MIRRFOLDSTSATPASS (1=open, 4=folded)
    public static final int PROP_PASS_SEAT         = 0x2140315C; // HU_PASSSEATSTS (2=occupied)
    public static final int PROP_DRVR_BELT         = 0x21403207; // HU_BLTLOCKSTATDRVRBLTLOCKST1
    public static final int PROP_DOOR_RL           = 0x21402001; // LCM_DOORLERESTS (1=open, 2=closed)
    public static final int PROP_DOOR_RR           = 0x21402002; // LCM_DOORRIRESTS (1=open, 2=closed)
    public static final int PROP_CHRG_STS          = 0x21401A75; // CLUSTER_WARNING_CHRGNORDISCHRGNSTSFB
    public static final int PROP_CHRG_TIME_EST     = 0x21401C0F; // CLUSTER_WARNING_HVBATTCHRGNTIESTIMD (min)
    public static final int PROP_CHRG_LID_AC       = 0x21402005; // LCM_CHRGLIDACSTS
    public static final int PROP_CHRG_LID_DC       = 0x21402006; // LCM_CHRGLIDDCORACDCSTS
    public static final int PROP_SUNROOF_POS       = 0x2140300D; // HU_SUNROOFPOSNSTS (1..26)
    public static final int PROP_SUNSHADE_POS      = 0x21403010; // HU_SUNCURTPOSNSTS (1..26)
    public static final int PROP_READ_LI_FL        = 0x2140303F; // HU_READLISTSFIRSTROWLE (1=on, 2=off)
    public static final int PROP_READ_LI_FR        = 0x21403040; // HU_READLISTSFIRSTROWRI
    public static final int PROP_READ_LI_RL        = 0x21403041; // HU_READLISTSSECONDROWLE
    public static final int PROP_READ_LI_RR        = 0x21403042; // HU_READLISTSSECONDROWRI
    public static final int PROP_ALARM_STS         = 0x21402014; // LCM_ALRMSTSALRMST

    public interface HwKeyListener {
        void onVhalHwKey(int action, int keyCode);
    }

    private volatile HwKeyListener hwKeyListener;

    private final ConcurrentHashMap<Integer, Object> raw = new ConcurrentHashMap<>();

    public volatile boolean connected = false;
    public volatile String mode = "初始化中...";
    public volatile String lastError = "";
    public volatile int configCount = 0;
    public volatile long eventCount = 0;
    public volatile String httpUrl = "http://127.0.0.1:8765";
    public volatile boolean overlayEnabled = false;
    public volatile boolean clusterEnabled = false;
    public volatile String displaySummary = "";
    public volatile String activeThemeId = ThemeManager.BUILTIN_GEELY_3DIAL;
    public volatile String leftSlot = "tpms_flow";
    public volatile boolean nightAutoDim = true;
    public volatile boolean blindSpotEnabled = false;
    public volatile boolean bsLeftTurn = true;
    public volatile boolean bsRightTurn = true;
    public volatile boolean bsHazard = false;
    public volatile boolean bsReverse = false;
    public volatile int bsDelaySec = 2;

    // Read-only ECarX AdaptAPI calibrated values (-1 = unavailable)
    public volatile boolean adaptConnected = false;
    public volatile float adaptFuelPct = -1f;
    public volatile float adaptEvRangeKm = -1f;
    public volatile float adaptFuelRangeKm = -1f;
    public volatile float adaptTotalRangeKm = -1f;
    public volatile float adaptAvgFuelCons = -1f;
    public volatile float adaptAvgElecCons = -1f;
    public volatile float adaptElec50 = -1f;
    public volatile float adaptFuel50 = -1f;
    public volatile float adaptElec100 = -1f;
    public volatile float adaptFuel100 = -1f;
    public volatile int adaptConsRangeMode = 0; // 50 or 100 from ITripData
    public volatile float adaptSpeedKmh = -1f;
    public volatile float adaptRpm = -1f;
    public volatile float adaptOdoTotalKm = -1f;
    public volatile int adaptDriveModeRaw = -1;
    // Steering wheel key learning status (10s hold to learn, 3s hold to toggle)
    public volatile boolean keyLearnActive = false;
    public volatile int keyLearnHoldMs = 0;
    public volatile int keyLearnCode = 0;
    public volatile String keyLearnStatus = "";
    // Read-only MediaSession & live lyrics state
    public volatile String mediaTitle = "";
    public volatile String mediaArtist = "";
    public volatile String mediaAlbum = "";
    public volatile String mediaSource = "车机媒体";
    public volatile String mediaLyric = "";
    public volatile String mediaArtB64 = "";
    public volatile boolean mediaPlaying = false;
    public volatile long mediaPosMs = 0L;
    public volatile long mediaDurMs = 0L;
    // Reserved read-only QNX FDBus telemetry extension (-1 = unavailable)
    public volatile float qnxInstFuelCons = -1f;
    public volatile float qnxInstElecCons = -1f;
    // Read-only Amap Auto/Minimap TBT navigation & optional left-wing PIP frame
    public volatile boolean navActive = false;
    public volatile int navIcon = 0;
    public volatile int navSegRemainM = 0;
    public volatile int navRouteRemainM = 0;
    public volatile int navRouteRemainSec = 0;
    public volatile int navLimitSpd = 0;
    public volatile String navRoadName = "";
    public volatile String navNextRoad = "";
    public volatile String navPipB64 = "";

    public void setHwKeyListener(HwKeyListener l) {
        this.hwKeyListener = l;
    }

    public void updateRaw(int propId, Object val) {
        if (val != null) {
            raw.put(propId, val);
            eventCount++;
            if (propId == PROP_HW_KEY_INPUT && hwKeyListener != null && val instanceof List) {
                List<?> vec = (List<?>) val;
                if (vec.size() >= 2 && vec.get(0) instanceof Number && vec.get(1) instanceof Number) {
                    int action = ((Number) vec.get(0)).intValue();
                    int keyCode = ((Number) vec.get(1)).intValue();
                    hwKeyListener.onVhalHwKey(action, keyCode);
                }
            }
        }
    }

    public int getRawCount() {
        return raw.size();
    }

    private double num(int propId, double def) {
        Object v = raw.get(propId);
        if (v instanceof Number) {
            double d = ((Number) v).doubleValue();
            if (!Double.isNaN(d) && !Double.isInfinite(d)) return d;
        }
        return def;
    }

    private int intVal(int propId, int def) {
        Object v = raw.get(propId);
        if (v instanceof Number) return ((Number) v).intValue();
        return def;
    }

    private boolean boolVal(int propId, boolean def) {
        Object v = raw.get(propId);
        if (v instanceof Boolean) return (Boolean) v;
        if (v instanceof Number) return ((Number) v).intValue() != 0;
        return def;
    }

    public String buildSnapshotJson(boolean includeAllRaw) {
        Map<String, Object> root = new LinkedHashMap<>();

        Map<String, Object> st = new LinkedHashMap<>();
        st.put("connected", connected);
        st.put("mode", mode);
        st.put("httpUrl", httpUrl);
        st.put("overlayEnabled", overlayEnabled);
        st.put("clusterEnabled", clusterEnabled);
        st.put("activeThemeId", activeThemeId);
        st.put("summary", "模式: " + mode
                + "\nVHAL 配置数: " + configCount + " | 已缓存: " + raw.size() + " | 推送事件: " + eventCount
                + (displaySummary.isEmpty() ? "" : "\n" + displaySummary)
                + (lastError.isEmpty() ? "" : "\n备注: " + lastError));
        root.put("status", st);
        root.put("leftSlot", leftSlot);
        Map<String, Object> clusterCfg = new LinkedHashMap<>();
        clusterCfg.put("nightAutoDim", nightAutoDim);
        clusterCfg.put("blindSpotEnabled", blindSpotEnabled);
        clusterCfg.put("bsLeftTurn", bsLeftTurn);
        clusterCfg.put("bsRightTurn", bsRightTurn);
        clusterCfg.put("bsHazard", bsHazard);
        clusterCfg.put("bsReverse", bsReverse);
        clusterCfg.put("bsDelaySec", bsDelaySec);
        root.put("clusterCfg", clusterCfg);

        Map<String, Object> core = new LinkedHashMap<>();
        // Verified on 11-min real Galaxy L6 drive:
        // - 0x21401DA3 (CLUSTER_POWERFLOW_ENGSPDDISPD) = RPM * 2 (idle gen 2597 -> 1299 RPM, direct 4246 -> 2123 RPM)
        // - AdaptAPI SENSOR_TYPE_RPM stayed 0 on G733, so only use adaptRpm when > 0
        int vhalRpm = (int) Math.round(num(PROP_ENGINE_RPM, 0.0) * 0.5);
        int rpm = adaptRpm > 1f ? Math.round(adaptRpm) : vhalRpm;
        int lever = intVal(PROP_GEAR_LEVER, 0);
        int actual = intVal(PROP_GEAR_ACTUAL, 0);
        int ptAct = intVal(PROP_GEAR_PT_ACT, 0);

        String leverStr = lever == 0 ? "P" : lever == 1 ? "R" : lever == 2 ? "N" : lever == 3 ? "D" : lever == 4 ? "M" : "--";
        String actualStr = (actual >= 1 && actual <= 10) ? String.valueOf(actual) : (actual == 14 ? "N" : actual == 15 ? "R" : "--");
        String gearDisplay = leverStr;
        if (lever == 3 || lever == 4) {
            // Verified live: 0x21403204 (HU_PTGEARACT) reports real 3DHT physical gear D1/D2/D3
            int g = (ptAct >= 1 && ptAct <= 6) ? ptAct : ((actual >= 1 && actual <= 6) ? actual : 0);
            if (g > 0) gearDisplay = (lever == 4 ? "M" : "D") + g;
        }

        // Verified on 11-min real drive:
        // - AdaptAPI SENSOR_TYPE_CAR_SPEED_FROM_IPK returns m/s -> * 3.6 = exact km/h
        // - 0x21401B54 (VEHSPDLGTA) = km/h * 66.67 -> * 0.015 = exact km/h
        double spdAosp = num(PROP_SPEED_AOSP, 0.0) * 3.6;
        double spdCluster = num(PROP_SPEED_CLUSTER, 0.0) * 0.015;
        double speedKmh = adaptSpeedKmh >= 0f ? (adaptSpeedKmh * 3.6) : (spdCluster > 0.1 ? spdCluster : spdAosp);

        core.put("engineRpm", rpm);
        core.put("engineState", intVal(PROP_ENGINE_STATE, 0));
        core.put("gearLever", leverStr);
        core.put("gearActual", actualStr);
        core.put("gearPtAct", ptAct);
        core.put("gearDisplay", gearDisplay);
        core.put("powerFlowMode", intVal(PROP_POWER_FLOW, 7));
        core.put("powerPercent", round1(num(PROP_POWER_PERCENT, 0.0) * 0.1));
        core.put("totalDrivePower", round1(num(PROP_TOTAL_DRIVE_PWR, 1000.0) - 1000.0));
        core.put("regenLevel", intVal(PROP_REGEN_LEVEL, 0));
        core.put("speedRaw", round1(spdCluster));
        core.put("speedKmh", round1(speedKmh));
        // Verified live: accelPedal raw 0..10000 -> *0.01%; brakePedal raw multiples of 256 -> /64%
        core.put("accelPedal", round1(Math.min(100.0, num(PROP_ACCEL_PEDAL, 0.0) * 0.01)));
        core.put("brakePedal", round1(Math.min(100.0, num(PROP_BRAKE_PEDAL, 0.0) / 64.0)));
        core.put("steerAngle", round1(num(PROP_STEER_ANGLE, 0.0) * 0.1));
        core.put("soc", round1(num(PROP_SOC_PRECISE, 0.0) * 0.1));
        core.put("hvVoltage", round1(num(PROP_HV_VOLTAGE, 0.0) * 0.25));
        core.put("hvCurrent", round1((num(PROP_HV_CURRENT, 16384.0) - 16384.0) * 0.05));
        core.put("hvConvPower", round1(num(PROP_HV_CONV_PWR, 0.0) * 0.1));
        double odoTrip = round1(num(PROP_ODO_TOTAL, 0.0) * 0.1);
        double odoReal = adaptOdoTotalKm > 10f ? round1(adaptOdoTotalKm) : odoTrip;
        core.put("odoTotal", odoReal);
        core.put("odoTrip", odoTrip);
        core.put("odoEv", round1(num(PROP_ODO_EV, 0.0) * 0.1));
        core.put("odoEngine", round1(num(PROP_ODO_ENG, 0.0) * 0.1));
        core.put("oilHealth", intVal(PROP_OIL_HEALTH, 0));
        core.put("oilDays", intVal(PROP_OIL_DAYS, 0));
        core.put("ambientTemp", round1(num(PROP_AMBIENT_TEMP, 750.0) * 0.1 - 75.0));
        core.put("cabinTemp", round1(num(PROP_CABIN_TEMP, 500.0) * 0.1 - 50.0));
        core.put("tpmsFlP", round1(num(PROP_TPMS_FL_P, 0.0) * 1.3725));
        core.put("tpmsFlT", intVal(PROP_TPMS_FL_T, 50) - 50);
        core.put("tpmsFrP", round1(num(PROP_TPMS_FR_P, 0.0) * 1.3725));
        core.put("tpmsFrT", intVal(PROP_TPMS_FR_T, 50) - 50);
        core.put("tpmsRlP", round1(num(PROP_TPMS_RL_P, 0.0) * 1.3725));
        core.put("tpmsRlT", intVal(PROP_TPMS_RL_T, 50) - 50);
        core.put("tpmsRrP", round1(num(PROP_TPMS_RR_P, 0.0) * 1.3725));
        core.put("tpmsRrT", intVal(PROP_TPMS_RR_T, 50) - 50);

        // Fuel, Range, Drive Mode (prefer calibrated read-only ECarX AdaptAPI values)
        double fuelCap = num(PROP_FUEL_CAPACITY, 60000.0);
        if (fuelCap <= 0.0) fuelCap = 60000.0;
        double fuelMl = num(PROP_FUEL_LEVEL, 0.0);
        double fuelPct = adaptFuelPct >= 0f
                ? Math.max(0.0, Math.min(100.0, adaptFuelPct))
                : (raw.containsKey(PROP_G733_FUEL_PCT)
                    ? Math.max(0.0, Math.min(100.0, num(PROP_G733_FUEL_PCT, 0.0)))
                    : Math.max(0.0, Math.min(100.0, (fuelMl / fuelCap) * 100.0)));
        int rangeRemKm = (int) Math.round(num(PROP_RANGE_REMAINING, 0.0) / 1000.0);
        int rangeBevKm = adaptEvRangeKm >= 0f
                ? Math.round(adaptEvRangeKm)
                : (raw.containsKey(PROP_G733_EV_RANGE)
                    ? (int) Math.round(num(PROP_G733_EV_RANGE, 0.0))
                    : intVal(PROP_RANGE_BEV, 0));
        int rangeExtdKm = adaptFuelRangeKm >= 0f
                ? Math.round(adaptFuelRangeKm)
                : (raw.containsKey(PROP_G733_FUEL_RANGE)
                    ? (int) Math.round(num(PROP_G733_FUEL_RANGE, 0.0))
                    : intVal(PROP_RANGE_EXTD, 0));
        int evRangeKm = rangeBevKm > 0 ? rangeBevKm : rangeRemKm;
        int fuelRangeKm = rangeExtdKm > 0 ? rangeExtdKm : 0;
        int totalRangeKm = adaptTotalRangeKm > 0f ? Math.round(adaptTotalRangeKm) : (evRangeKm + fuelRangeKm);

        int ptMod = adaptDriveModeRaw > 0
                ? adaptDriveModeRaw
                : (raw.containsKey(PROP_G733_DRIVE_MODE)
                    ? intVal(PROP_G733_DRIVE_MODE, 0)
                    : intVal(PROP_DRIVE_MODE_ACT, 0));
        String driveMode = mapDriveMode(ptMod);

        int powerFlow = intVal(PROP_POWER_FLOW, 7);
        boolean ready = powerFlow != 0;
        int turnSig = intVal(PROP_TURN_SIGNAL, 0);
        int turnLcm = intVal(PROP_TURN_LCM, 0);
        int apaInd = intVal(PROP_APA_INDCR, 0);
        boolean hazard = intVal(PROP_HAZARD_LIGHT, 0) == 2 || apaInd == 3;
        boolean turnLeft = hazard || (turnSig & 2) != 0 || intVal(PROP_TURN_L_APA, 0) == 1 || turnLcm == 1 || apaInd == 1;
        boolean turnRight = hazard || (turnSig & 1) != 0 || intVal(PROP_TURN_R_APA, 0) == 1 || turnLcm == 2 || apaInd == 2;
        boolean posLight = intVal(PROP_POS_LIGHT, 0) == 1;
        boolean lowBeam = intVal(PROP_LOW_BEAM, 0) == 1;
        boolean highBeam = intVal(PROP_HIGH_BEAM, 0) == 1;
        boolean rearFog = intVal(PROP_FOG_LIGHT, 0) == 2 || intVal(PROP_REAR_FOG_HU, 0) == 1;
        boolean epbOn = boolVal(PROP_PARKING_BRAKE, false)
                || (raw.containsKey(PROP_EPB_LAMP) && intVal(PROP_EPB_LAMP, 1) == 0);
        boolean autoHoldOn = intVal(PROP_AUTO_HOLD, 0) >= 2;
        boolean trunkOpen = intVal(PROP_TRUNK_STS, 0) == 1;
        boolean doorFl = intVal(PROP_DOOR_DRVR, 2) == 1;
        boolean doorFr = intVal(PROP_DOOR_PASS, 2) == 1;
        boolean doorRl = intVal(PROP_DOOR_RL, 2) == 1;
        boolean doorRr = intVal(PROP_DOOR_RR, 2) == 1;
        boolean doorOpen = doorFl || doorFr || doorRl || doorRr || trunkOpen;
        boolean mirrorFolded = intVal(PROP_MIRROR_DRVR, 1) == 4 || intVal(PROP_MIRROR_PASS, 1) == 4;
        boolean passSeatOcc = intVal(PROP_PASS_SEAT, 0) == 2;
        int drvrBelt = intVal(PROP_DRVR_BELT, 0);
        int chrgSts = intVal(PROP_CHRG_STS, 0);
        int chrgTimeEst = intVal(PROP_CHRG_TIME_EST, 0);
        boolean chrgLidAc = intVal(PROP_CHRG_LID_AC, 0) == 1;
        boolean chrgLidDc = intVal(PROP_CHRG_LID_DC, 0) == 1;
        int sunroofPos = intVal(PROP_SUNROOF_POS, 0);
        int sunshadePos = intVal(PROP_SUNSHADE_POS, 0);
        boolean readLiFl = intVal(PROP_READ_LI_FL, 2) == 1;
        boolean readLiFr = intVal(PROP_READ_LI_FR, 2) == 1;
        boolean readLiRl = intVal(PROP_READ_LI_RL, 2) == 1;
        boolean readLiRr = intVal(PROP_READ_LI_RR, 2) == 1;
        int alarmSts = intVal(PROP_ALARM_STS, 0);
        boolean tpmsWarn = intVal(PROP_TPMS_FL_WARN, 0) > 0 || intVal(PROP_TPMS_FR_WARN, 0) > 0
                || intVal(PROP_TPMS_RL_WARN, 0) > 0 || intVal(PROP_TPMS_RR_WARN, 0) > 0;
        boolean fuelLow = boolVal(PROP_FUEL_LEVEL_LOW, false) || (fuelMl > 0 && fuelPct < 12.0);

        core.put("fuelPct", round1(fuelPct));
        core.put("evRangeKm", evRangeKm);
        core.put("fuelRangeKm", fuelRangeKm);
        core.put("totalRangeKm", totalRangeKm);
        core.put("driveMode", driveMode);
        core.put("driveModeRaw", ptMod);
        // Auto-follow OEM 50km / 100km consumption range switch (HU_EGYAVGCNSDSTSG 0=50km, 1=100km)
        int huConsMode = intVal(PROP_CONS_RANGE_SETTING, 0);
        boolean is100km = (adaptConsRangeMode == 100) || (adaptConsRangeMode == 0 && huConsMode == 1);
        String consRangeLabel = is100km ? "近100km" : "近50km";
        double elecOut = is100km
                ? (adaptElec100 > 0f ? adaptElec100 : (adaptAvgElecCons > 0f ? (adaptAvgElecCons > 60f ? adaptAvgElecCons * 0.1 : adaptAvgElecCons) : -1.0))
                : (adaptElec50 > 0f ? adaptElec50 : (adaptAvgElecCons > 0f ? (adaptAvgElecCons > 60f ? adaptAvgElecCons * 0.1 : adaptAvgElecCons) : -1.0));
        double fuelOut = is100km
                ? (adaptFuel100 > 0f ? adaptFuel100 : (adaptAvgFuelCons > 0f ? adaptAvgFuelCons * 0.1 : -1.0))
                : (adaptFuel50 > 0f ? adaptFuel50 : (adaptAvgFuelCons > 0f ? adaptAvgFuelCons * 0.1 : -1.0));
        core.put("consRangeLabel", consRangeLabel);
        core.put("avgElecCons", elecOut > 0.0 ? round1(elecOut) : null);
        core.put("avgFuelCons", fuelOut > 0.0 ? round1(fuelOut) : null);
        core.put("keyLearnActive", keyLearnActive);
        core.put("keyLearnHoldMs", keyLearnHoldMs);
        core.put("keyLearnCode", keyLearnCode);
        core.put("keyLearnStatus", keyLearnStatus);
        core.put("adaptConnected", adaptConnected);
        core.put("ready", ready);
        core.put("turnLeft", turnLeft);
        core.put("turnRight", turnRight);
        core.put("posLight", posLight);
        core.put("lowBeam", lowBeam);
        core.put("highBeam", highBeam);
        core.put("rearFog", rearFog);
        core.put("epbOn", epbOn);
        core.put("autoHoldOn", autoHoldOn);
        core.put("doorOpen", doorOpen);
        core.put("doorFl", doorFl);
        core.put("doorFr", doorFr);
        core.put("doorRl", doorRl);
        core.put("doorRr", doorRr);
        core.put("trunkOpen", trunkOpen);
        core.put("mirrorFolded", mirrorFolded);
        core.put("passSeatOcc", passSeatOcc);
        core.put("drvrBelt", drvrBelt);
        core.put("chrgSts", chrgSts);
        core.put("chrgTimeEst", chrgTimeEst);
        core.put("chrgLidOpen", chrgLidAc || chrgLidDc);
        core.put("sunroofPos", sunroofPos);
        core.put("sunshadePos", sunshadePos);
        core.put("readLiMask", (readLiFl ? 1 : 0) | (readLiFr ? 2 : 0) | (readLiRl ? 4 : 0) | (readLiRr ? 8 : 0));
        core.put("alarmSts", alarmSts);
        core.put("tpmsWarn", tpmsWarn);
        core.put("fuelLow", fuelLow);
        if (qnxInstFuelCons >= 0f) core.put("instFuelCons", round1(qnxInstFuelCons));
        if (qnxInstElecCons >= 0f) core.put("instElecCons", round1(qnxInstElecCons));
        root.put("core", core);

        // Verified G733 OEM ADAS / ACC / ICC / 11-Object SR Telemetry (100% read-only)
        Map<String, Object> adas = new LinkedHashMap<>();
        int lgtInd = intVal(PROP_ADAS_LGT_INDCR, 1);
        int latInd = intVal(PROP_ADAS_LAT_INDCR, 1);
        int crsSts = intVal(PROP_ADAS_CRS_STS, 1);
        int drvTyp = intVal(PROP_ADAS_DRV_TYP, 0);
        int setSpdRaw = intVal(PROP_ADAS_SET_SPD, 0);
        // Verified on 11-min real drive: 0x21401B9E raw * 0.1125 = exact km/h (266->30, 355->40, 453->51)
        int setSpd = setSpdRaw > 0 ? (int) Math.round(setSpdRaw * 0.1125) : 0;
        int timeGap = intVal(PROP_ADAS_TIME_GAP, 0);
        int tsrSpd = intVal(PROP_ADAS_TSR_CAM, 0);
        if (tsrSpd <= 0) tsrSpd = intVal(PROP_ADAS_TSR_FIRST, 0);

        // Verified on real Galaxy L6 drive:
        // latInd==6 -> ICC/G-Pilot active; lgtInd==2 (with setSpd>0) -> ACC/ICC active; lgtInd==3 -> standby/override
        String adasState = "off";
        if (lgtInd == 4) {
            adasState = "override";
        } else if (latInd == 6 || latInd == 3) {
            adasState = "icc";
        } else if (lgtInd == 2 && setSpd > 0) {
            adasState = (drvTyp == 2) ? "icc" : "acc";
        } else if (lgtInd == 3 || latInd == 2 || crsSts == 2 || setSpd > 0) {
            adasState = "standby";
        }

        double laneLeM = round1((num(PROP_ADAS_LANE_LE_A, 3185.0) - 3000.0) * 0.01);
        double laneRiM = round1((num(PROP_ADAS_LANE_RI_A, 2815.0) - 3000.0) * 0.01);
        int roadCrvt = intVal(PROP_ADAS_ROAD_CRVT, 128) - 128;

        adas.put("state", adasState);
        adas.put("lgtInd", lgtInd);
        adas.put("latInd", latInd);
        adas.put("crsSts", crsSts);
        adas.put("drvTyp", drvTyp);
        adas.put("setSpeed", setSpd);
        adas.put("timeGap", timeGap);
        adas.put("tsrSpeed", tsrSpd);
        adas.put("lkaSts", intVal(PROP_ADAS_LKA_STS, 0));
        adas.put("emgLane", intVal(PROP_ADAS_EMG_LANE, 0));
        adas.put("roadCrvt", roadCrvt);
        adas.put("laneLeM", laneLeM);
        adas.put("laneRiM", laneRiM);
        adas.put("laneLeTyp", intVal(PROP_ADAS_LANE_LE_T, 0));
        adas.put("laneLeCol", intVal(PROP_ADAS_LANE_LE_C, 0));
        adas.put("laneRiTyp", intVal(PROP_ADAS_LANE_RI_T, 0));
        adas.put("laneRiCol", intVal(PROP_ADAS_LANE_RI_C, 0));
        adas.put("bsdLeft", intVal(PROP_ADAS_BSD_L, 0));
        adas.put("bsdRight", intVal(PROP_ADAS_BSD_R, 0));
        adas.put("dowLeft", intVal(PROP_DOW_LEFT, 0));
        adas.put("dowRight", intVal(PROP_DOW_RIGHT, 0));
        Map<String, Object> radar = new LinkedHashMap<>();
        radar.put("fl", intVal(PROP_RADAR_FL_OUT, 255));
        radar.put("fr", intVal(PROP_RADAR_FR_OUT, 255));
        radar.put("rlo", intVal(PROP_RADAR_RL_OUT, 255));
        radar.put("rli", intVal(PROP_RADAR_RL_IN, 255));
        radar.put("rri", intVal(PROP_RADAR_RR_IN, 255));
        radar.put("rro", intVal(PROP_RADAR_RR_OUT, 255));
        adas.put("radar", radar);

        java.util.ArrayList<Map<String, Object>> objs = new java.util.ArrayList<>();
        for (int i = 0; i < 11; i++) {
            int typ = intVal(PROP_ADAS_OBJ1_TYP + i * 2, 0);
            if (typ <= 0) continue;
            double latM = round1((num(PROP_ADAS_OBJ1_LAT + i * 2, 250.0) - 250.0) * 0.1);
            int lgtM = intVal(PROP_ADAS_OBJ1_LGT + i * 3, 30) - 30;
            double hdDeg = round1(num(PROP_ADAS_OBJ1_HD + i * 3, 0.0) * 0.1);
            int col = intVal(PROP_ADAS_OBJ1_COL + i * 3, 0);
            // Filter out far-behind or implausible noise
            if (lgtM < -12 || lgtM > 140 || Math.abs(latM) > 12.0) continue;
            Map<String, Object> o = new LinkedHashMap<>();
            o.put("id", i + 1);
            o.put("t", typ);
            o.put("x", latM);
            o.put("y", lgtM);
            o.put("h", hdDeg);
            o.put("c", col);
            objs.add(o);
        }
        adas.put("objs", objs);
        root.put("adas", adas);

        Map<String, Object> media = new LinkedHashMap<>();
        media.put("title", mediaTitle);
        media.put("artist", mediaArtist);
        media.put("album", mediaAlbum);
        media.put("source", mediaSource);
        media.put("lyric", mediaLyric);
        media.put("art", mediaArtB64);
        media.put("playing", mediaPlaying);
        media.put("posMs", mediaPosMs);
        media.put("durMs", mediaDurMs);
        root.put("media", media);

        Map<String, Object> nav = new LinkedHashMap<>();
        nav.put("active", navActive);
        nav.put("icon", navIcon);
        nav.put("segRemainM", navSegRemainM);
        nav.put("routeRemainM", navRouteRemainM);
        nav.put("routeRemainSec", navRouteRemainSec);
        nav.put("limitSpd", navLimitSpd);
        nav.put("road", navRoadName);
        nav.put("nextRoad", navNextRoad);
        nav.put("pip", navPipB64);
        root.put("nav", nav);

        if (includeAllRaw) {
            Map<String, Object> rawMap = new LinkedHashMap<>();
            for (Map.Entry<Integer, Object> e : raw.entrySet()) {
                rawMap.put(hex(e.getKey()), e.getValue());
            }
            root.put("raw", rawMap);
        }

        return toJson(root);
    }

    private static String mapDriveMode(int v) {
        // 100% live-verified on Geely Galaxy L6 (all 4 modes locked!):
        // 570491158 = 智能 (smart) | 570491138 = 纯电 (ev) | 570491137 = 增程 (range) | 570491139 = 性能 (sport)
        if (v == 570491138) return "ev";
        if (v == 570491137) return "range";
        if (v == 570491139) return "sport";
        if (v == 570491158) return "smart";
        if (v == 1) return "ev";
        if (v == 3) return "sport";
        return "smart";
    }

    private static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    public static String hex(int propId) {
        return String.format(Locale.ROOT, "0x%08X", propId);
    }

    public static String toJson(Object obj) {
        StringBuilder sb = new StringBuilder(4096);
        appendJson(sb, obj);
        return sb.toString();
    }

    private static void appendJson(StringBuilder sb, Object obj) {
        if (obj == null) {
            sb.append("null");
        } else if (obj instanceof Boolean || obj instanceof Integer || obj instanceof Long) {
            sb.append(obj.toString());
        } else if (obj instanceof Float) {
            float f = (Float) obj;
            if (Float.isNaN(f) || Float.isInfinite(f)) sb.append("null");
            else sb.append(f);
        } else if (obj instanceof Double) {
            double d = (Double) obj;
            if (Double.isNaN(d) || Double.isInfinite(d)) sb.append("null");
            else sb.append(d);
        } else if (obj instanceof String) {
            appendStr(sb, (String) obj);
        } else if (obj instanceof Map) {
            sb.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> e : ((Map<?, ?>) obj).entrySet()) {
                if (!first) sb.append(',');
                first = false;
                appendStr(sb, String.valueOf(e.getKey()));
                sb.append(':');
                appendJson(sb, e.getValue());
            }
            sb.append('}');
        } else if (obj instanceof List) {
            sb.append('[');
            boolean first = true;
            for (Object it : (List<?>) obj) {
                if (!first) sb.append(',');
                first = false;
                appendJson(sb, it);
            }
            sb.append(']');
        } else {
            appendStr(sb, String.valueOf(obj));
        }
    }

    private static void appendStr(StringBuilder sb, String s) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) sb.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    else sb.append(c);
            }
        }
        sb.append('"');
    }
}
