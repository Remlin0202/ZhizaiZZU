package com.zzu.zhizai.data.ecard

import com.zzu.zhizai.data.model.DormElectricity
import com.zzu.zhizai.data.model.MeterInfo

/**
 * 宿舍电费数据仓储
 * 封装郑州大学照明与空调双表计数据接口
 */
class ElectricityRepository {

    // 默认提供松园宿舍样例数据，可后续接入一卡通圈存实时读取
    private var currentElectricity = DormElectricity(
        campus = "主校区",
        buildingName = "松园 5 号楼",
        roomName = "302 室",
        lightingMeter = MeterInfo(
            meterType = "照明",
            balanceYuan = 18.50,
            dailyUsageKwh = 3.2,
            estimatedDays = 9.5
        ),
        airConditioningMeter = MeterInfo(
            meterType = "空调",
            balanceYuan = 8.20, // 低于 10 元，触发预警
            dailyUsageKwh = 5.6,
            estimatedDays = 2.4
        )
    )

    suspend fun getDormElectricity(): DormElectricity {
        return currentElectricity
    }

    suspend fun updateDormRoom(campus: String, building: String, room: String) {
        currentElectricity = currentElectricity.copy(
            campus = campus,
            buildingName = building,
            roomName = room
        )
    }
}
