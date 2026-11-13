package com.zzu.zhizai.data.model

import com.zzu.zhizai.domain.EnergyStats

/**
 * 单路电表状态（照明或空调，剩余电量单位均为 度 / kWh，可为负代表欠费）
 */
data class MeterInfo(
    val meterType: String,
    val remainingKwh: Double,
    val dailyUsageKwh: Double,
    val estimatedDays: Int, // < 0 表示采样不足，暂无法推算
)

/**
 * 宿舍电费与校园卡概览信息
 */
data class DormElectricity(
    val campus: String,
    val buildingName: String,
    val roomName: String,
    val lightingMeter: MeterInfo = MeterInfo("照明", 0.0, 0.0, -1),
    val airConditioningMeter: MeterInfo = MeterInfo("空调", 0.0, 0.0, -1),
    val cardBalanceYuan: Double? = null,
    val hasBoundRooms: Boolean = false,
    val isSampleData: Boolean = true,
    val isSingleMeter: Boolean = false,
    val updateTimeMillis: Long = System.currentTimeMillis(),
) {
    fun isLowBalance(thresholdKwh: Double = EnergyStats.LOW_KWH): Boolean {
        val lightLow = lightingMeter.remainingKwh < thresholdKwh
        val acLow = !isSingleMeter && airConditioningMeter.remainingKwh < thresholdKwh
        return lightLow || acLow
    }
}
