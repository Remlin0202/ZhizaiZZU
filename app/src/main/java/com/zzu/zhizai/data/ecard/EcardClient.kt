package com.zzu.zhizai.data.ecard

import com.zzu.zhizai.core.AppError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/**
 * 郑州大学一卡通（校园卡余额、宿舍电费、绑定房间与在线房间树、消费流水）客户端。
 */
class EcardClient(
    private val client: OkHttpClient,
    private val json: Json,
) {

    @Serializable
    private data class TokenEnvelope(
        val resultData: TokenDto? = null,
        val success: Boolean? = null,
        val message: String? = null,
    )

    @Serializable
    private data class TokenDto(val accessToken: String? = null, val refreshToken: String? = null)

    @Serializable
    private data class AccountEnvelope(
        val resultData: AccountDto? = null,
        val success: Boolean? = null,
        val message: String? = null,
    )

    @Serializable
    private data class AccountDto(val templateList: List<TemplateDto> = emptyList())

    @Serializable
    internal data class ConfigBody(val utilityType: String = UTILITY_TYPE_ELECTRIC)

    @Serializable
    private data class ConfigEnvelope(
        val success: Boolean = false,
        val message: String? = null,
        val resultData: ConfigData? = null,
    )

    @Serializable
    private data class ConfigData(val location: EcardLocation? = null)

    @Serializable
    data class EcardLocation(
        val area: String = "",
        val areaName: String = "",
        val building: String = "",
        val buildingName: String = "",
        val level: String = "",
        val levelName: String = "",
        val room: String = "",
        val roomName: String = "",
    ) {
        val shortName: String
            get() = listOf(areaName, buildingName, roomName.ifBlank { room })
                .filter { it.isNotBlank() }
                .joinToString(" ")
                .ifBlank { room }

        val isAcMeter: Boolean get() = levelName.contains("空调")
    }

    @Serializable
    data class LocationNode(val id: String = "", val name: String = "")

    @Serializable
    data class LocationLevel(
        val locationType: String = "",
        val nextLocationType: String? = null,
        val end: Boolean = false,
        val nodes: List<LocationNode> = emptyList(),
    )

    @Serializable
    data class LocationScope(
        val bigArea: String = "",
        val area: String = "",
        val building: String = "",
        val unit: String = "",
        val level: String = "",
        val room: String = "",
        val subArea: String = "",
    ) {
        fun with(type: String, id: String): LocationScope = when (type.lowercase()) {
            "bigarea" -> copy(bigArea = id)
            "area" -> copy(area = id)
            "building" -> copy(building = id)
            "unit" -> copy(unit = id)
            "level" -> copy(level = id)
            "room" -> copy(room = id)
            "subarea" -> copy(subArea = id)
            else -> this
        }
    }

    @Serializable
    internal data class LocationQueryBody(
        val utilityType: String = UTILITY_TYPE_ELECTRIC,
        val locationType: String,
        val bigArea: String = "",
        val area: String = "",
        val building: String = "",
        val unit: String = "",
        val level: String = "",
        val room: String = "",
        val subArea: String = "",
    )

    @Serializable
    internal data class LocationLevelDto(
        val locationType: String = "",
        val locationList: List<LocationNode> = emptyList(),
        val nextLocationType: String? = null,
        val end: Boolean = false,
    ) {
        internal fun toLevel(fallbackType: String): LocationLevel {
            val type = locationType.ifBlank { fallbackType }
            return LocationLevel(
                locationType = if (type.equals("subarea", ignoreCase = true)) "subArea" else type,
                nextLocationType = nextLocationType?.takeIf { it.isNotBlank() },
                end = end,
                nodes = locationList,
            )
        }
    }

    @Serializable
    internal data class LocationEnvelope(
        val success: Boolean = false,
        val message: String? = null,
        val resultData: LocationLevelDto? = null,
    )

    @Serializable
    private data class TemplateDto(
        val code: String? = null,
        val name: String? = null,
        val value: JsonPrimitive? = null,
    )

    @Serializable
    private data class TidBody(val tid: String)

    @Serializable
    internal data class EnergyQueryBody(
        val utilityType: String = UTILITY_TYPE_ELECTRIC,
        val bigArea: String = "",
        val area: String,
        val building: String,
        val unit: String = "",
        val level: String,
        val room: String,
        val subArea: String = "",
    )

    @Serializable
    internal data class ListEnvelope<T>(
        val success: Boolean = false,
        val message: String? = null,
        val resultData: List<T>? = null,
        val code: String? = null,
    )

    @Serializable
    data class TradeRecordDto(
        val summary: String = "",
        val merchantName: String = "",
        val date: String = "",
        val amt: String = "0",
        val isRefund: String = "0",
        val operation: Boolean = false,
        val journo: String = "",
    )

    @Serializable
    private data class TradeListBody(
        val pageSize: String,
        val pageNo: Int,
        val tradeType: String,
        val fromDate: String,
        val toDate: String,
    )

    data class Tokens(val accessToken: String, val refreshToken: String)
    data class ParsedRoom(val area: String, val building: String, val level: String, val room: String)

    /** 用 CAS userToken 从 302 Location 中提取 tid */
    suspend fun fetchTid(userToken: String): String = withContext(Dispatchers.IO) {
        val url = TID_URL.toHttpUrl().newBuilder()
            .addQueryParameter("host", "11")
            .addQueryParameter("org", "2")
            .addQueryParameter("token", userToken)
            .build()
        val response = try {
            client.newCall(Request.Builder().url(url).get().build()).execute()
        } catch (e: IOException) {
            throw AppError.Network("无法连接一卡通服务", e)
        }
        response.use {
            val location = it.header("Location")
                ?: throw AppError.Parse("一卡通登录未返回重定向（HTTP ${it.code}），可能令牌已失效")
            val resolved = it.request.url.resolve(location)
            val tid = resolved?.queryParameter("tid")
                ?: Regex("[?&]tid=([^&\\s]+)").find(location)?.groupValues?.get(1)
            if (tid.isNullOrBlank()) {
                throw AppError.Parse("一卡通重定向地址缺少 tid 参数")
            }
            tid
        }
    }

    suspend fun fetchTokens(tid: String): Tokens = withContext(Dispatchers.IO) {
        val payload = json.encodeToString(TidBody.serializer(), TidBody(tid))
        val response = try {
            client.newCall(
                Request.Builder().url(TOKEN_URL).post(payload.toRequestBody(JSON_MEDIA)).build(),
            ).execute()
        } catch (e: IOException) {
            throw AppError.Network("无法连接一卡通服务", e)
        }
        val (status, text) = response.use { it.code to it.body?.string().orEmpty() }
        if (status !in 200..299) {
            throw AppError.Server(status, "一卡通换取令牌失败（HTTP $status）")
        }
        val env = try {
            json.decodeFromString<TokenEnvelope>(text)
        } catch (e: Exception) {
            throw AppError.Parse("一卡通令牌响应无法解析（顶层字段：${topLevelKeys(text)}）", e)
        }
        val dto = env.resultData
        val access = dto?.accessToken
        val refresh = dto?.refreshToken
        if (access.isNullOrEmpty() || refresh.isNullOrEmpty()) {
            throw AppError.Parse("一卡通令牌响应缺少 accessToken/refreshToken")
        }
        Tokens(access, refresh)
    }

    /** 查询指定房间 ID 的剩余电量（单位：度 / kWh，可为负值代表欠费） */
    suspend fun queryRemainingKwh(accessToken: String, roomId: String): Double = withContext(Dispatchers.IO) {
        val parsed = parseRoomId(roomId)
        val payload = json.encodeToString(
            EnergyQueryBody.serializer(),
            EnergyQueryBody(
                area = parsed.area,
                building = parsed.building,
                level = parsed.level,
                room = parsed.room,
            ),
        )
        val response = try {
            client.newCall(
                Request.Builder()
                    .url(ACCOUNT_URL)
                    .header("Authorization", accessToken)
                    .post(payload.toRequestBody(JSON_MEDIA))
                    .build(),
            ).execute()
        } catch (e: IOException) {
            throw AppError.Network("无法连接一卡通服务", e)
        }
        val text = response.use {
            if (!it.isSuccessful) throw AppError.Server(it.code, "电量查询失败（HTTP ${it.code}）")
            it.body?.string().orEmpty()
        }
        val env = try {
            json.decodeFromString<AccountEnvelope>(text)
        } catch (e: Exception) {
            throw AppError.Parse("电量响应无法解析", e)
        }
        val templates = env.resultData?.templateList.orEmpty()
        val template = templates.firstOrNull { it.code == "quantity" }
            ?: throw AppError.Parse("电量响应缺少 quantity 字段")
        template.value?.content?.toDoubleOrNull()
            ?: throw AppError.Parse("quantity 不是数字：${template.value?.content}")
    }

    /** 读取账号当前绑定的房间 */
    suspend fun fetchBoundLocation(accessToken: String): EcardLocation = withContext(Dispatchers.IO) {
        val payload = json.encodeToString(ConfigBody.serializer(), ConfigBody())
        val response = try {
            client.newCall(
                Request.Builder()
                    .url(CONFIG_URL)
                    .header("Authorization", accessToken)
                    .post(payload.toRequestBody(JSON_MEDIA))
                    .build(),
            ).execute()
        } catch (e: IOException) {
            throw AppError.Network("无法连接一卡通服务", e)
        }
        val text = response.use {
            if (!it.isSuccessful) throw AppError.Server(it.code, "读取绑定房间失败（HTTP ${it.code}）")
            it.body?.string().orEmpty()
        }
        val env = try {
            json.decodeFromString<ConfigEnvelope>(text)
        } catch (e: Exception) {
            throw AppError.Parse("一卡通配置响应无法解析", e)
        }
        env.resultData?.location?.takeIf { it.room.isNotBlank() }
            ?: throw AppError.Parse("该账号尚未在校园电费页绑定默认宿舍，请手动选择或填房间号")
    }

    /** 在线房间树逐级查询（覆盖亿达公寓等静态表外楼栋） */
    suspend fun fetchLocationLevel(
        accessToken: String,
        locationType: String,
        scope: LocationScope = LocationScope(),
    ): LocationLevel = withContext(Dispatchers.IO) {
        val payload = json.encodeToString(
            LocationQueryBody.serializer(),
            LocationQueryBody(
                locationType = locationType,
                bigArea = scope.bigArea,
                area = scope.area,
                building = scope.building,
                unit = scope.unit,
                level = scope.level,
                room = scope.room,
                subArea = scope.subArea,
            ),
        )
        val response = try {
            client.newCall(
                Request.Builder()
                    .url(LOCATION_URL)
                    .header("Authorization", accessToken)
                    .post(payload.toRequestBody(JSON_MEDIA))
                    .build(),
            ).execute()
        } catch (e: IOException) {
            throw AppError.Network("无法连接一卡通服务", e)
        }
        val text = response.use {
            if (!it.isSuccessful) throw AppError.Server(it.code, "房间树查询失败（HTTP ${it.code}）")
            it.body?.string().orEmpty()
        }
        val env = try {
            json.decodeFromString<LocationEnvelope>(text)
        } catch (e: Exception) {
            throw AppError.Parse("房间树响应无法解析", e)
        }
        val data = env.resultData
        if (data == null || !env.success) {
            throw AppError.Parse("房间树查询失败：${env.message ?: "服务端未返回成功"}")
        }
        data.toLevel(locationType)
    }

    /** 查询最近一卡通交易流水 */
    suspend fun fetchTradeList(
        accessToken: String,
        tradeType: String = TRADE_TYPE_ALL,
        fromDate: String,
        toDate: String,
        pageNo: Int = 0,
        pageSize: Int = 50,
    ): List<TradeRecordDto> = withContext(Dispatchers.IO) {
        val payload = json.encodeToString(
            TradeListBody.serializer(),
            TradeListBody(
                pageSize = pageSize.toString(),
                pageNo = pageNo,
                tradeType = tradeType,
                fromDate = fromDate,
                toDate = toDate,
            ),
        )
        val response = try {
            client.newCall(
                Request.Builder()
                    .url("$BASE/server/user/tradeList")
                    .header("Authorization", accessToken)
                    .post(payload.toRequestBody(JSON_MEDIA))
                    .build(),
            ).execute()
        } catch (e: IOException) {
            throw AppError.Network("无法连接一卡通服务", e)
        }
        val text = response.use {
            if (!it.isSuccessful) throw AppError.Server(it.code, "查询消费流水失败（HTTP ${it.code}）")
            it.body?.string().orEmpty()
        }
        val env = try {
            json.decodeFromString<ListEnvelope<TradeRecordDto>>(text)
        } catch (e: Exception) {
            throw AppError.Parse("消费流水响应无法解析", e)
        }
        if (!env.success) {
            throw AppError.Parse("消费流水查询失败：${env.message ?: "未知原因"}")
        }
        env.resultData.orEmpty()
    }

    /** 查询校园卡余额（使用 info.s.zzu.edu.cn + CAS userToken） */
    suspend fun fetchCardBalance(userToken: String): Double = withContext(Dispatchers.IO) {
        val response = try {
            client.newCall(
                Request.Builder().url(BALANCE_URL).header("X-Id-Token", userToken).get().build(),
            ).execute()
        } catch (e: IOException) {
            throw AppError.Network("无法连接校园卡服务", e)
        }
        val text = response.use {
            if (!it.isSuccessful) throw AppError.Server(it.code, "查询校园卡余额失败（HTTP ${it.code}）")
            it.body?.string().orEmpty()
        }
        parseCardBalance(text)
    }

    /** 从余额响应数组提取真实余额（优先下标 1，避免下标 0 的占位 0 值） */
    internal fun parseCardBalance(text: String): Double {
        val root = try {
            json.parseToJsonElement(text) as? JsonObject
        } catch (_: Exception) {
            null
        } ?: throw AppError.Parse("校园卡余额响应不是 JSON")
        val data = root["data"] as? JsonArray
            ?: throw AppError.Parse("校园卡余额响应缺少 data 字段")
        val candidates = data.mapIndexedNotNull { index, element ->
            val obj = element as? JsonObject ?: return@mapIndexedNotNull null
            val amount = obj["amount"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
            amount?.let { index to it }
        }
        return candidates.firstOrNull { it.first == 1 }?.second
            ?: candidates.lastOrNull()?.second
            ?: throw AppError.Parse("校园卡余额响应里没有可解析的 amount")
    }

    private fun topLevelKeys(jsonText: String): String = try {
        (json.parseToJsonElement(jsonText) as? JsonObject)?.keys?.joinToString(",") ?: "非对象"
    } catch (_: Exception) {
        "无法解析"
    }

    companion object {
        const val UTILITY_TYPE_ELECTRIC = "electric"
        private const val BASE = "https://ecard.v.zzu.edu.cn"
        private const val TID_URL = "$BASE/server/auth/host/open"
        private const val TOKEN_URL = "$BASE/server/auth/getToken"
        private const val ACCOUNT_URL = "$BASE/server/utilities/account"
        private const val CONFIG_URL = "$BASE/server/utilities/config"
        private const val LOCATION_URL = "$BASE/server/utilities/location"
        private const val BALANCE_URL =
            "https://info.s.zzu.edu.cn/portal-api/v1/thrid-adapter/get-person-info-card-list"

        const val TRADE_TYPE_ALL = "1,2,3"
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
        const val TOKEN_TTL_MS: Long = 40 * 60 * 1000L

        fun parseRoomId(roomId: String): ParsedRoom {
            val parts = roomId.split("--")
            if (parts.size != 2) throw AppError.Parse("房间号格式不正确：$roomId（应为 area-building--level-room）")
            val left = parts[0].split("-")
            val right = parts[1].split("-")
            if (left.size != 2 || right.size != 2) {
                throw AppError.Parse("房间号格式不正确：$roomId")
            }
            return ParsedRoom(area = left[0], building = left[1], level = right[0], room = roomId)
        }
    }
}
