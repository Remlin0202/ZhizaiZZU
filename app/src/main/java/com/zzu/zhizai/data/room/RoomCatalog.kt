package com.zzu.zhizai.data.room

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

const val AC_RULE_PREFIX8 = "prefix8"
const val AC_RULE_OFFSET = "offset"
const val AC_RULE_SUFFIX = "suffix"
const val AC_RULE_NONE = "none"
const val SINGLE_METER_AREA = "106"

@Serializable
data class RoomBuilding(
    val name: String,
    val area: Int,
    val building: Int,
    val lightUnit: Int = 0,
    val acUnit: Int = 0,
    val light: List<String> = emptyList(),
    val ac: List<String> = emptyList(),
    val acRule: String = AC_RULE_PREFIX8,
    val acOffset: Int = 0,
    val acPerRoom: Int = 1,
    val acOverride: Map<String, List<String>> = emptyMap(),
) {
    val roomNumbers: List<String> get() = if (light.isNotEmpty()) light else ac
    val roomCount: Int get() = roomNumbers.size
    private val acIndex: Set<String> by lazy { ac.toSet() }

    val shortName: String
        get() {
            val m = Regex("""^([柳荷菊松]园)(\d+)""").find(name) ?: return name
            return m.groupValues[1].take(1) + m.groupValues[2]
        }

    fun shortLabel(room: String): String = "$shortName-$room"

    fun lightRoomId(room: String): String? =
        if (lightUnit > 0) "$area-$building--$lightUnit-$room" else null

    fun acRoomNumbersFor(room: String): List<String> {
        if (acUnit <= 0) return emptyList()
        acOverride[room]?.let { return it }
        return when (acRule) {
            AC_RULE_PREFIX8 -> listOf("8$room").filter { it in acIndex }
            AC_RULE_OFFSET -> room.toIntOrNull()
                ?.plus(acOffset)
                ?.toString()
                ?.let { listOf(it) }
                ?.filter { it in acIndex }
                .orEmpty()
            AC_RULE_SUFFIX -> (1..4).map { room + it }.filter { it in acIndex }
            else -> emptyList()
        }
    }

    fun acRoomNumberFor(room: String): String? = acRoomNumbersFor(room).firstOrNull()

    fun acRuleIsExact(): Boolean = acRule != AC_RULE_NONE

    fun acRoomIds(room: String): List<String> {
        if (acUnit <= 0) return emptyList()
        return acRoomNumbersFor(room).map { "$area-$building--$acUnit-$it" }
    }

    fun acRoomId(room: String): String? = acRoomIds(room).firstOrNull()
}

@Serializable
data class RoomCampus(
    val code: String = "",
    val name: String = "",
    val buildings: List<RoomBuilding> = emptyList(),
) {
    val roomCount: Int get() = buildings.sumOf { it.roomCount }
}

@Serializable
data class RoomCatalogData(
    val campuses: List<RoomCampus> = emptyList(),
) {
    val buildings: List<RoomBuilding> get() = campuses.flatMap { it.buildings }

    fun campusOf(code: String?): RoomCampus? =
        code?.let { c -> campuses.firstOrNull { it.code == c } }

    fun findBuilding(name: String?): RoomBuilding? =
        name?.let { n -> buildings.firstOrNull { it.name == n } }

    fun locate(roomId: String?): LocatedRoom? {
        val parts = decodeRoomId(roomId) ?: return null
        for (campus in campuses) {
            val building = campus.buildings.firstOrNull {
                it.area == parts.area && it.building == parts.building
            } ?: continue
            val room = when {
                building.lightUnit > 0 && parts.unit == building.lightUnit -> parts.room
                building.acUnit > 0 && parts.unit == building.acUnit ->
                    parts.room.removePrefix("8").takeIf { it in building.light } ?: parts.room
                else -> continue
            }
            return LocatedRoom(campus, building, room)
        }
        return null
    }
}

data class LocatedRoom(val campus: RoomCampus, val building: RoomBuilding, val room: String)

data class RoomIdParts(val area: Int, val building: Int, val unit: Int, val room: String) {
    val id: String get() = "$area-$building--$unit-$room"
}

fun decodeRoomId(raw: String?): RoomIdParts? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return null
    val m = Regex("""^(\d+)-(\d+)--(\d+)-(.+)$""").find(text) ?: return null
    return RoomIdParts(
        area = m.groupValues[1].toIntOrNull() ?: return null,
        building = m.groupValues[2].toIntOrNull() ?: return null,
        unit = m.groupValues[3].toIntOrNull() ?: return null,
        room = m.groupValues[4],
    )
}

fun isSingleMeterRoom(roomId: String?): Boolean =
    decodeRoomId(roomId)?.area?.toString() == SINGLE_METER_AREA

/**
 * 郑州大学宿舍房间离线规则目录（解析 assets/rooms.json）。
 */
class RoomCatalog(private val context: Context) {

    private var cached: RoomCatalogData? = null

    suspend fun load(): RoomCatalogData = cached ?: withContext(Dispatchers.IO) {
        val text = context.assets.open(ASSET).bufferedReader().use { it.readText() }
        val parsed = parse(text)
        cached = parsed
        parsed
    }

    suspend fun labelForRoom(roomId: String?): String? {
        if (roomId.isNullOrBlank()) return null
        val data = runCatching { load() }.getOrNull() ?: return null
        val hit = data.locate(roomId) ?: return null
        val label = hit.building.shortLabel(hit.room)
        return if (hit.campus.code == MAIN_CAMPUS_CODE) label else "${hit.campus.name} $label"
    }

    companion object {
        const val ASSET = "rooms.json"
        const val MAIN_CAMPUS_CODE = "99"
        private val JSON = Json { ignoreUnknownKeys = true }

        fun parse(jsonText: String): RoomCatalogData = JSON.decodeFromString<RoomCatalogData>(jsonText)
    }
}
