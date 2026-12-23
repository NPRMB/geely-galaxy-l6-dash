package g733.dash;

import android.content.Context;
import android.util.Log;

import java.lang.reflect.Method;

/**
 * Strictly READ-ONLY reflection client for system /system/framework/ecarx.adaptapi.jar.
 * Reads OEM-calibrated Fuel %, EV Range, Fuel Range, Avg Fuel Consumption, IPK Speed,
 * Engine RPM, and exact 4-way Drive Mode (Smart / EV / Range / Sport).
 * NEVER calls setFunctionValue or any write API.
 */
public final class EcarxAdaptClient {

    private static final String TAG = "G733Adapt";

    // Verified from G733 /system/framework/ecarx.adaptapi.jar
    private static final int SENSOR_CAR_SPEED = 1048832;
    private static final int SENSOR_CAR_SPEED_IPK = 1055232;
    private static final int SENSOR_ODOMETER_FALLBACK = 1049088; // ISensor.SENSOR_TYPE_ODOMETER (0x100200)
    private static final int SENSOR_RPM = 1050880;
    private static final int SENSOR_ENDURANCE_TOTAL = 1050624;
    private static final int SENSOR_ENDURANCE_FUEL = 1054720;
    private static final int SENSOR_ENDURANCE_EV = 1054976;
    private static final int VSENSOR_FUEL_PCT = 4211968;
    private static final int VSENSOR_AVG_FUEL = 4194560;
    private static final int VSENSOR_AVG_ENERGY = 4195328;
    private static final int FUNC_DRIVE_MODE_SELECT = 570491136;
    private static final int TRIP_FUNC_RNG_50KM = 612373249;
    private static final int TRIP_FUNC_RNG_100KM = 612373250;
    private static final int TRIP_INFO_AVG_ARRAY = 20480;

    private final Context ctx;
    private final SignalModel model;
    private volatile boolean running;
    private Thread worker;

    public EcarxAdaptClient(Context ctx, SignalModel model) {
        this.ctx = ctx.getApplicationContext();
        this.model = model;
    }

    public synchronized void start() {
        if (running) return;
        running = true;
        worker = new Thread(this::runLoop, "g733-adapt-ro");
        worker.start();
    }

    public synchronized void stop() {
        running = false;
        Thread t = worker;
        worker = null;
        if (t != null) t.interrupt();
    }

    private void runLoop() {
        Object car = null;
        Object sensorMgr = null;
        Object carFunc = null;
        Object tripData = null;
        Method mGetSensorVal = null;
        Method mGetFuncVal = null;
        Method mGetLatestTrip = null;
        int sensorOdoId = resolveSensorConst("SENSOR_TYPE_ODOMETER", SENSOR_ODOMETER_FALLBACK);

        while (running) {
            try {
                if (car == null) {
                    Class<?> carCls = Class.forName("com.ecarx.xui.adaptapi.car.Car");
                    Method createM = carCls.getMethod("create", Context.class);
                    car = createM.invoke(null, ctx);
                    if (car != null) {
                        try {
                            Method connM = car.getClass().getMethod("connect");
                            connM.invoke(car);
                        } catch (Throwable ignored) {}
                        Thread.sleep(600);
                        sensorMgr = car.getClass().getMethod("getSensorManager").invoke(car);
                        carFunc = car.getClass().getMethod("getICarFunction").invoke(car);
                        if (sensorMgr != null) {
                            mGetSensorVal = sensorMgr.getClass().getMethod("getSensorLatestValue", int.class);
                        }
                        if (carFunc != null) {
                            mGetFuncVal = carFunc.getClass().getMethod("getFunctionValue", int.class);
                        }
                        try {
                            Object hevMgr = car.getClass().getMethod("getHevManager").invoke(car);
                            if (hevMgr != null) {
                                tripData = hevMgr.getClass().getMethod("getTripData").invoke(hevMgr);
                                if (tripData != null) {
                                    mGetLatestTrip = tripData.getClass().getMethod("getLatestTripInfo", int.class, int.class);
                                }
                            }
                        } catch (Throwable ignored) {}
                        model.adaptConnected = (sensorMgr != null || carFunc != null);
                        Log.i(TAG, "ECarX AdaptAPI connected (read-only): sensor=" + (sensorMgr != null)
                                + " func=" + (carFunc != null) + " trip=" + (tripData != null));
                    }
                }

                if (sensorMgr != null && mGetSensorVal != null) {
                    float fuelPct = readFloat(sensorMgr, mGetSensorVal, VSENSOR_FUEL_PCT);
                    if (fuelPct >= 0f && fuelPct <= 100f) model.adaptFuelPct = fuelPct;

                    float evKm = readFloat(sensorMgr, mGetSensorVal, SENSOR_ENDURANCE_EV);
                    if (evKm >= 0f && evKm < 2000f) model.adaptEvRangeKm = evKm;

                    float fuelKm = readFloat(sensorMgr, mGetSensorVal, SENSOR_ENDURANCE_FUEL);
                    if (fuelKm >= 0f && fuelKm < 3000f) model.adaptFuelRangeKm = fuelKm;

                    float totKm = readFloat(sensorMgr, mGetSensorVal, SENSOR_ENDURANCE_TOTAL);
                    if (totKm >= 0f && totKm < 4000f) model.adaptTotalRangeKm = totKm;

                    float avgFuel = readFloat(sensorMgr, mGetSensorVal, VSENSOR_AVG_FUEL);
                    if (avgFuel > 0f && avgFuel < 99f) model.adaptAvgFuelCons = avgFuel;

                    float avgElec = readFloat(sensorMgr, mGetSensorVal, VSENSOR_AVG_ENERGY);
                    if (avgElec > 0f && avgElec < 999f) model.adaptAvgElecCons = avgElec;

                    float ipkSpd = readFloat(sensorMgr, mGetSensorVal, SENSOR_CAR_SPEED_IPK);
                    if (ipkSpd >= 0f && ipkSpd < 350f) {
                        model.adaptSpeedKmh = ipkSpd;
                    } else {
                        float spd = readFloat(sensorMgr, mGetSensorVal, SENSOR_CAR_SPEED);
                        if (spd >= 0f && spd < 350f) model.adaptSpeedKmh = spd;
                    }

                    float odoKm = readFloat(sensorMgr, mGetSensorVal, sensorOdoId);
                    if (odoKm > 10f && odoKm < 2000000f) model.adaptOdoTotalKm = odoKm;

                    float rpm = readFloat(sensorMgr, mGetSensorVal, SENSOR_RPM);
                    if (rpm >= 0f && rpm < 12000f) model.adaptRpm = rpm;
                }

                if (carFunc != null && mGetFuncVal != null) {
                    Object dmObj = mGetFuncVal.invoke(carFunc, FUNC_DRIVE_MODE_SELECT);
                    if (dmObj instanceof Number) {
                        int v = ((Number) dmObj).intValue();
                        if (v > 0 && v != 255) {
                            model.adaptDriveModeRaw = v;
                        }
                    }
                    try {
                        Object r100 = mGetFuncVal.invoke(carFunc, TRIP_FUNC_RNG_100KM);
                        Object r50 = mGetFuncVal.invoke(carFunc, TRIP_FUNC_RNG_50KM);
                        if (r100 instanceof Number && ((Number) r100).intValue() == 1) {
                            model.adaptConsRangeMode = 100;
                        } else if (r50 instanceof Number && ((Number) r50).intValue() == 1) {
                            model.adaptConsRangeMode = 50;
                        }
                    } catch (Throwable ignored) {}
                }

                if (tripData != null && mGetLatestTrip != null) {
                    pollTripConsumption(tripData, mGetLatestTrip);
                }

                Thread.sleep(500);
            } catch (InterruptedException ie) {
                break;
            } catch (Throwable t) {
                Log.w(TAG, "AdaptAPI poll error: " + t.getMessage());
                car = null;
                sensorMgr = null;
                carFunc = null;
                model.adaptConnected = false;
                try { Thread.sleep(3000); } catch (InterruptedException ignored) { break; }
            }
        }
    }

    private void pollTripConsumption(Object tripData, Method mGetLatestTrip) {
        try {
            Object info = mGetLatestTrip.invoke(tripData, 0, TRIP_INFO_AVG_ARRAY);
            if (info == null) return;
            float e50 = readArrayMean(info, "getAverageConsumptionEn50km");
            float f50 = readArrayMean(info, "getAverageConsumptionOil50km");
            float e100 = readArrayMean(info, "getAverageConsumptionEn100km");
            float f100 = readArrayMean(info, "getAverageConsumptionOil100km");
            if (e50 > 0f) model.adaptElec50 = e50;
            if (f50 > 0f) model.adaptFuel50 = f50;
            if (e100 > 0f) model.adaptElec100 = e100;
            if (f100 > 0f) model.adaptFuel100 = f100;
        } catch (Throwable ignored) {}
    }

    private static float readArrayMean(Object obj, String methodName) {
        try {
            Method m = obj.getClass().getMethod(methodName);
            Object arr = m.invoke(obj);
            if (arr instanceof float[]) {
                float[] fa = (float[]) arr;
                double sum = 0; int cnt = 0;
                for (float v : fa) {
                    if (!Float.isNaN(v) && !Float.isInfinite(v) && v > 0.01f && v < 200f) {
                        sum += v; cnt++;
                    }
                }
                if (cnt > 0) return (float) (sum / cnt);
            }
        } catch (Throwable ignored) {}
        return -1f;
    }

    private static int resolveSensorConst(String fieldName, int fallback) {
        try {
            Class<?> cls = Class.forName("com.ecarx.xui.adaptapi.car.sensor.ISensor");
            return cls.getField(fieldName).getInt(null);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static float readFloat(Object mgr, Method m, int sensorId) {
        try {
            Object v = m.invoke(mgr, sensorId);
            if (v instanceof Number) {
                float f = ((Number) v).floatValue();
                if (!Float.isNaN(f) && !Float.isInfinite(f)) return f;
            }
        } catch (Throwable ignored) {}
        return -1f;
    }
}
