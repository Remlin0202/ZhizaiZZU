package com.zzu.zhizai

import com.zzu.zhizai.core.net.HttpClients
import com.zzu.zhizai.data.ecard.EcardClient
import com.zzu.zhizai.domain.EnergySample
import com.zzu.zhizai.domain.EnergyStats
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class EnergyStatsAndCardBalanceTest {

    @Test
    fun `daily usage ignores recharge spikes and calculates days left`() {
        val zone = ZoneId.of("Asia/Shanghai")
        val day1 = LocalDate.of(2026, 11, 10)
        val day2 = LocalDate.of(2026, 11, 11)
        val t1 = day1.atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        val t2 = day1.atTime(21, 0).atZone(zone).toInstant().toEpochMilli()
        val t3 = day2.atTime(9, 0).atZone(zone).toInstant().toEpochMilli() // recharge +50
        val t4 = day2.atTime(21, 0).atZone(zone).toInstant().toEpochMilli()

        val samples = listOf(
            EnergySample(t1, 20.0),
            EnergySample(t2, 16.0), // used 4.0 on day1
            EnergySample(t3, 66.0), // recharged +50 -> usage 0
            EnergySample(t4, 60.0), // used 6.0 on day2
        )

        val daily = EnergyStats.daily(samples, zone)
        assertEquals(4.0, daily[day1]!!, 0.001)
        assertEquals(6.0, daily[day2]!!, 0.001)

        val avg = EnergyStats.recentDailyAverage(samples, days = 7, today = day2, zone = zone)
        assertEquals(5.0, avg, 0.001)
        assertEquals(12.0, EnergyStats.daysLeft(60.0, avg)!!, 0.001)
        assertEquals(0.0, EnergyStats.daysLeft(-3.5, avg)!!, 0.001) // overdraft clamps to 0 days
        assertNull(EnergyStats.daysLeft(10.0, 0.0))
    }

    @Test
    fun `ecard parses campus card balance prioritizing index 1 and parses room id`() {
        val client = EcardClient(HttpClients.ecard, Json { ignoreUnknownKeys = true })
        val json = """
            {
              "code": 0,
              "data": [
                {"cardNo": "000", "amount": 0},
                {"cardNo": "123", "amount": 86.45}
              ]
            }
        """.trimIndent()
        assertEquals(86.45, client.parseCardBalance(json), 0.001)

        val parsed = EcardClient.parseRoomId("99-16--32-8101")
        assertEquals("99", parsed.area)
        assertEquals("16", parsed.building)
        assertEquals("32", parsed.level)
        assertEquals("99-16--32-8101", parsed.room)
    }
}
