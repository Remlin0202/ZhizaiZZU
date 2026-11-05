package com.zzu.zhizai.data.model

import kotlinx.serialization.Serializable

@Serializable
data class MeterInfo(
    val meterType: String,      // "照明" 或 "空调"
    val balanceYuan: Double,    // 余额 (元)
    val dailyUsageKwh: Double,  // 近日日均用电 (度)
    val estimatedDays: Double   // 预估可用天数
)

@Serializable
data class DormElectricity(
    val campus: String = "主校区",
    val buildingName: String = "",
    val roomName: String = "",
    val lightingMeter: MeterInfo = MeterInfo("照明", 0.0, 0.0, 0.0),
    val airConditioningMeter: MeterInfo = MeterInfo("空调", 0.0, 0.0, 0.0),
    val updateTimeMillis: Long = System.currentTimeMillis()
) {
    fun isLowBalance(thresholdYuan: Double = 10.0): Boolean {
        return lightingMeter.balanceYuan < thresholdYuan || airConditioningMeter.balanceYuan < thresholdYuan
    }
}
