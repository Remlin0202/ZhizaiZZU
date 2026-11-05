package com.zzu.zhizai.core.plugin

import com.zzu.zhizai.data.model.DormElectricity
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * 宿舍电费查询与预警插件 (DormElectricityPlugin)
 * 复用 ZZUPocket 逆向成熟的郑大六校区 59 栋楼电表规则
 */
class DormElectricityPlugin(
    private val electricityProvider: suspend () -> DormElectricity
) : CampusPlugin {

    override val id: String = "query_dorm_electricity"
    override val name: String = "宿舍电费管家"
    override val description: String = "查询郑州大学宿舍当前的照明电费与空调电费剩余金额、日均用电量和预估剩余天数，在余额不足时发出跳闸预警。"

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

        val isLow = electricity.isLowBalance(thresholdYuan = 10.0)

        val warningMsg = if (isLow) {
            "⚠️ 【低电量预警】：宿舍电费已低于 10 元安全线，为防跳闸请及时在圈存机充值！"
        } else {
            "💡 宿舍当前电量充足，运行良好。"
        }

        val text = """
            ⚡ 宿舍用电详情（${electricity.campus} ${electricity.buildingName} ${electricity.roomName}）：
            • 照明表计：剩余 ${light.balanceYuan} 元 | 日均消耗约 ${light.dailyUsageKwh} 度 | 预计可用 ${light.estimatedDays} 天
            • 空调表计：剩余 ${ac.balanceYuan} 元 | 日均消耗约 ${ac.dailyUsageKwh} 度 | 预计可用 ${ac.estimatedDays} 天
            $warningMsg
        """.trimIndent()

        return PluginResult(
            success = true,
            textResult = text,
            uiPayload = electricity
        )
    }

    override fun toToolDefinition(): JsonObject = buildJsonObject {
        put("type", "function")
        putJsonObject("function") {
            put("name", id)
            put("description", description)
            put("parameters", parameterSchema)
        }
    }
}
