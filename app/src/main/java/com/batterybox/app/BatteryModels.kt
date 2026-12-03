package com.batterybox.app

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.abs

data class BatterySnapshot(
    val level: Int = 0,
    val voltageMv: Int = 0,
    val tempC: Float = 0f,
    val currentMa: Double = 0.0,
    val chargeCounterMah: Double = -1.0,
    val status: Int = BatteryManager.BATTERY_STATUS_UNKNOWN,
    val plugged: Int = 0,
    val timestampMs: Long = System.currentTimeMillis()
) {
    val isCharging: Boolean
        get() = status == BatteryManager.BATTERY_STATUS_CHARGING

    val isFull: Boolean
        get() = status == BatteryManager.BATTERY_STATUS_FULL

    val isPlugged: Boolean
        get() = plugged != 0

    val voltageV: Double
        get() = voltageMv / 1000.0

    val powerWatts: Double
        get() = voltageV * (abs(currentMa) / 1000.0)

    fun statusLabel(): String = when (status) {
        BatteryManager.BATTERY_STATUS_CHARGING -> "Đang sạc"
        BatteryManager.BATTERY_STATUS_FULL -> "Đã đầy"
        BatteryManager.BATTERY_STATUS_DISCHARGING -> "Đang xả"
        BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Không sạc"
        else -> "Không rõ"
    }

    fun pluggedLabel(): String = when (plugged) {
        BatteryManager.BATTERY_PLUGGED_AC -> "Củ sạc AC"
        BatteryManager.BATTERY_PLUGGED_USB -> "Cổng USB"
        BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Không dây"
        else -> "Dùng pin"
    }
}

data class ActiveChargeSession(
    val startTimeMs: Long,
    val startLevel: Int,
    var endLevel: Int,
    val startChargeCounterMah: Double,
    var endChargeCounterMah: Double,
    var integratedMah: Double = 0.0,
    var maxTempC: Float = 0f,
    var sampleCount: Int = 0
) {
    val deltaPercent: Int
        get() = endLevel - startLevel

    val deltaCounterMah: Double
        get() = if (startChargeCounterMah > 0.0 && endChargeCounterMah > startChargeCounterMah) {
            endChargeCounterMah - startChargeCounterMah
        } else {
            -1.0
        }

    fun bestMeasuredMah(): Pair<Double, String> {
        val cc = deltaCounterMah
        return if (cc >= 30.0) {
            cc to "ChargeCounter"
        } else {
            integratedMah to "Tích phân dòng"
        }
    }

    fun estimatedFullMah(): Double? {
        if (deltaPercent < 5) return null
        val (mah, _) = bestMeasuredMah()
        if (mah <= 20.0) return null
        return mah * (100.0 / deltaPercent.toDouble())
    }

    fun isReliable(): Boolean = deltaPercent >= 20 && maxTempC < 45f
}

data class ChargeHistoryRecord(
    val timestampMs: Long,
    val startLevel: Int,
    val endLevel: Int,
    val measuredMah: Double,
    val estimatedFullMah: Double,
    val designMah: Int,
    val method: String,
    val maxTempC: Float,
    val reliable: Boolean
) {
    val healthPercent: Double
        get() = ((estimatedFullMah / designMah.toDouble()) * 100.0).coerceIn(5.0, 120.0)

    val wearPercent: Double
        get() = (100.0 - healthPercent).coerceIn(0.0, 95.0)

    fun toJson(): JSONObject = JSONObject().apply {
        put("ts", timestampMs)
        put("start", startLevel)
        put("end", endLevel)
        put("mah", measuredMah)
        put("estFull", estimatedFullMah)
        put("design", designMah)
        put("method", method)
        put("maxTemp", maxTempC.toDouble())
        put("reliable", reliable)
    }

    companion object {
        fun fromJson(obj: JSONObject): ChargeHistoryRecord = ChargeHistoryRecord(
            timestampMs = obj.optLong("ts", 0L),
            startLevel = obj.optInt("start", 0),
            endLevel = obj.optInt("end", 0),
            measuredMah = obj.optDouble("mah", 0.0),
            estimatedFullMah = obj.optDouble("estFull", 0.0),
            designMah = obj.optInt("design", 4325),
            method = obj.optString("method", "Unknown"),
            maxTempC = obj.optDouble("maxTemp", 0.0).toFloat(),
            reliable = obj.optBoolean("reliable", false)
        )
    }
}

object BatteryReader {

    fun readSnapshot(context: Context): BatterySnapshot {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager

        val rawLevel = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val rawScale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val level = if (rawLevel >= 0 && rawScale > 0) (rawLevel * 100) / rawScale else 0

        val voltageMv = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val tempTenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
            ?: BatteryManager.BATTERY_STATUS_UNKNOWN
        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0

        val rawCurrent = try {
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: Int.MIN_VALUE
        } catch (_: Throwable) {
            Int.MIN_VALUE
        }

        val currentMa = if (rawCurrent == Int.MIN_VALUE || rawCurrent == 0) {
            0.0
        } else {
            // Chuẩn Android là µA; một số kernel cũ trả mA trực tiếp
            if (abs(rawCurrent.toLong()) > 15_000L) rawCurrent / 1000.0 else rawCurrent.toDouble()
        }

        val rawCounter = try {
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER) ?: Int.MIN_VALUE
        } catch (_: Throwable) {
            Int.MIN_VALUE
        }

        val chargeCounterMah = if (rawCounter == Int.MIN_VALUE || rawCounter <= 0) {
            -1.0
        } else {
            if (rawCounter > 50_000) rawCounter / 1000.0 else rawCounter.toDouble()
        }

        return BatterySnapshot(
            level = level,
            voltageMv = voltageMv,
            tempC = tempTenths / 10f,
            currentMa = currentMa,
            chargeCounterMah = chargeCounterMah,
            status = status,
            plugged = plugged,
            timestampMs = System.currentTimeMillis()
        )
    }

    fun detectDesignCapacityMah(context: Context): Int {
        // 1. Thử đọc từ PowerProfile của hệ thống
        try {
            val clazz = Class.forName("com.android.internal.os.PowerProfile")
            val ctor = clazz.getConstructor(Context::class.java)
            val profile = ctor.newInstance(context)
            val method = clazz.getMethod("getBatteryCapacity")
            val cap = (method.invoke(profile) as? Double)?.toInt() ?: 0
            if (cap in 500..20_000) return cap
        } catch (_: Throwable) {
        }

        // 2. Thử đọc sysfs nếu ROM mở quyền đọc
        val paths = listOf(
            "/sys/class/power_supply/battery/charge_full_design",
            "/sys/class/power_supply/bms/charge_full_design"
        )
        for (path in paths) {
            try {
                val raw = File(path).readText().trim().toLong()
                val mah = if (raw > 100_000L) (raw / 1000L).toInt() else raw.toInt()
                if (mah in 500..20_000) return mah
            } catch (_: Throwable) {
            }
        }

        // 3. Mặc định Nexus 7 (2013)
        return 4325
    }
}

object BatteryStore {
    private const val PREF_NAME = "batterybox_prefs"
    private const val KEY_DESIGN_MAH = "design_mah"
    private const val KEY_HISTORY = "charge_history"

    fun getDesignCapacityMah(context: Context): Int {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        if (!prefs.contains(KEY_DESIGN_MAH)) {
            val detected = BatteryReader.detectDesignCapacityMah(context)
            prefs.edit().putInt(KEY_DESIGN_MAH, detected).apply()
            return detected
        }
        return prefs.getInt(KEY_DESIGN_MAH, 4325)
    }

    fun setDesignCapacityMah(context: Context, mah: Int) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_DESIGN_MAH, mah.coerceIn(500, 30_000))
            .apply()
    }

    fun loadHistory(context: Context): List<ChargeHistoryRecord> {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_HISTORY, "[]") ?: "[]"
        val list = mutableListOf<ChargeHistoryRecord>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                list.add(ChargeHistoryRecord.fromJson(arr.getJSONObject(i)))
            }
        } catch (_: Throwable) {
        }
        return list
    }

    fun addRecord(context: Context, record: ChargeHistoryRecord) {
        val current = loadHistory(context).toMutableList()
        current.add(0, record)
        val trimmed = current.take(40)
        val arr = JSONArray()
        trimmed.forEach { arr.put(it.toJson()) }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_HISTORY, arr.toString())
            .apply()
    }

    fun clearHistory(context: Context) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_HISTORY)
            .apply()
    }

    fun computeWeightedEstimatedFullMah(records: List<ChargeHistoryRecord>): Double? {
        if (records.isEmpty()) return null
        val reliable = records.filter { it.reliable }
        val pool = if (reliable.isNotEmpty()) reliable else records
        var weightedSum = 0.0
        var totalWeight = 0.0
        for (r in pool) {
            val delta = (r.endLevel - r.startLevel).coerceAtLeast(1).toDouble()
            weightedSum += r.estimatedFullMah * delta
            totalWeight += delta
        }
        return if (totalWeight > 0.0) weightedSum / totalWeight else null
    }
}
