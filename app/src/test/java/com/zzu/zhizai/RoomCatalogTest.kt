package com.zzu.zhizai

import com.zzu.zhizai.data.room.RoomCatalog
import com.zzu.zhizai.data.room.decodeRoomId
import com.zzu.zhizai.data.room.isSingleMeterRoom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomCatalogTest {

    @Test
    fun `parses rooms catalog rules and locates rooms correctly`() {
        val sampleJson = """
            {
              "campuses": [
                {
                  "code": "99",
                  "name": "主校区",
                  "buildings": [
                    {
                      "name": "柳园20号楼",
                      "area": 99,
                      "building": 16,
                      "lightUnit": 31,
                      "acUnit": 32,
                      "light": ["101", "102"],
                      "ac": ["8101", "8102"],
                      "acRule": "prefix8",
                      "acPerRoom": 1
                    },
                    {
                      "name": "荷园2号楼",
                      "area": 99,
                      "building": 5,
                      "lightUnit": 31,
                      "acUnit": 32,
                      "light": ["205"],
                      "ac": ["2051", "2052", "2053"],
                      "acRule": "suffix",
                      "acPerRoom": 3
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val data = RoomCatalog.parse(sampleJson)
        val liu20 = data.findBuilding("柳园20号楼")!!
        assertEquals("柳20-101", liu20.shortLabel("101"))
        assertEquals("99-16--31-101", liu20.lightRoomId("101"))
        assertEquals("99-16--32-8101", liu20.acRoomId("101"))

        val locatedFromAc = data.locate("99-16--32-8101")
        assertNotNull(locatedFromAc)
        assertEquals("101", locatedFromAc!!.room)

        val he2 = data.findBuilding("荷园2号楼")!!
        assertEquals(3, he2.acRoomIds("205").size)
        assertEquals("99-5--32-2051", he2.acRoomIds("205")[0])
    }

    @Test
    fun `detects yida area 106 as single meter room`() {
        val parts = decodeRoomId("106-3--10-405")
        assertNotNull(parts)
        assertEquals(106, parts!!.area)
        assertTrue(isSingleMeterRoom("106-3--10-405"))
        assertFalse(isSingleMeterRoom("99-16--31-101"))
    }
}
