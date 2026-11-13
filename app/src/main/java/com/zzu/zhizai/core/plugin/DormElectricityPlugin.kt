package com.zzu.zhizai.core.plugin

import com.zzu.zhizai.data.model.DormElectricity
import com.zzu.zhizai.domain.EnergyStats
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.util.Locale

/**
 * 宿舍电费与校园卡查询预警插件 (DormElectricityPlugin)
 * 实时读取一卡通真实电量（度 / kWh，支持欠费负值）与校园卡余额。
 */
class DormElectricityPlugin(
    private val electricityProvider: suspend () -> DormElectricity,
) : CampusPlugin {

    override val id: String = "query_dorm_electricity"
    override val name: String = "宿舍电费与校园卡管家"
    override val description: String =
        "查询郑州大学宿舍当前的照明电表与空调电表剩余电量（单位：度）、日均用电量、预估可用天数及校园卡余额，并在电量不足 10 度或欠费时预警。"

    override val parameterSchema: JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            putJsonObject("checkWarningOnly") {
                put("type", "boolean")
                put("description", "是否仅检测是否达到低电量预警阈值")
            }
        }
    }

    override suspend fun execute(arguments: Map<String, JsonElement>): PluginResult {
        val electricity = electricityProvider()
        val light = electricity.lightingMeter
        val ac = electricity.airConditioningMeter

        val isLow = electricity.isLowBalance(EnergyStats.LOW_KWH)
        val hasOverdraft = light.remainingKwh < 0.0 || (!electricity.isSingleMeter && ac.remainingKwh < 0.0)

        val warningMsg = when {
            hasOverdraft -> "🚨 【欠费断电告警】：检测到宿舍电表已欠费，请立即通过一卡通/支付宝充值！"
            isLow -> "⚠️ 【低电量预警】：宿舍电表剩余已低于 ${EnergyStats.LOW_KWH.toInt()} 度安全线，建议及时充电费！"
            else -> "💡 宿舍当前电量充足，运行良好。"
        }

        val lightDaysText = if (light.estimatedDays >= 0) "预计可用约 ${light.estimatedDays} 天" else "采样积累中"
        val acDaysText = if (ac.estimatedDays >= 0) "预计可用约 ${ac.estimatedDays} 天" else "采样积累中"
        val cardLine = electricity.cardBalanceYuan?.let {
            "\n💳 校园卡当前余额：${String.format(Locale.US, "%.2f", it)} 元"
        }.orEmpty()
        val dataTag = if (electricity.isSampleData) "（示例数据，登录后同步真实电表）" else "（实时同步）"

        val text = buildString {
            appendLine("⚡ 宿舍用电详情（${electricity.campus} ${electricity.buildingName} ${electricity.roomName}）$dataTag：")
            appendLine("• ${light.meterType}表计：剩余 ${formatKwh(light.remainingKwh)} 度 | 日均约 ${formatKwh(light.dailyUsageKwh)} 度 | $lightDaysText")
            if (!electricity.isSingleMeter) {
                appendLine("• ${ac.meterType}表计：剩余 ${formatKwh(ac.remainingKwh)} 度 | 日均约 ${formatKwh(ac.dailyUsageKwh)} 度 | $acDaysText")
            }
            if (cardLine.isNotEmpty()) appendLine(cardLine.trimStart('\n'))
            append(warningMsg)
        }.trim()

        return PluginResult(
            success = true,
            textResult = text,
            uiPayload = electricity,
        )
    }

    private fun formatKwh(v: Double): String = String.format(Locale.US, "%.2f", v)

    override fun toToolDefinition(): JsonObject = buildJsonObject {
        put("type", "function")
        putJsonObject("function") {
            put("name", id)
            put("description", description)
            put("parameters", parameterSchema)
        }
    }
}
