package com.zzu.zhizai.data.ecard

import com.zzu.zhizai.core.AppError
import com.zzu.zhizai.data.auth.AuthRepository
import com.zzu.zhizai.data.db.CardTransactionDao
import com.zzu.zhizai.data.db.CardTransactionEntity
import com.zzu.zhizai.data.db.EnergyReadingDao
import com.zzu.zhizai.data.db.EnergyReadingEntity
import com.zzu.zhizai.data.model.DormElectricity
import com.zzu.zhizai.data.model.MeterInfo
import com.zzu.zhizai.data.prefs.AppPrefsStore
import com.zzu.zhizai.data.room.RoomBuilding
import com.zzu.zhizai.data.room.RoomCatalog
import com.zzu.zhizai.data.room.RoomCatalogData
import com.zzu.zhizai.data.room.isSingleMeterRoom
import com.zzu.zhizai.domain.EnergySample
import com.zzu.zhizai.domain.EnergyStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * 宿舍电费（度）与校园卡余额/消费仓储（真接口 + Room 本地采样差分统计）。
 */
class ElectricityRepository(
    private val authRepo: AuthRepository,
    private val ecardClient: EcardClient,
    private val roomCatalog: RoomCatalog,
    private val readingDao: EnergyReadingDao,
    private val txDao: CardTransactionDao,
    private val prefsStore: AppPrefsStore,
) {

    private val _electricityFlow = MutableStateFlow(sampleFallback())
    val electricityFlow: StateFlow<DormElectricity> = _electricityFlow.asStateFlow()

    suspend fun getDormElectricity(): DormElectricity = withContext(Dispatchers.IO) {
        val loaded = buildFromLocalCache()
        _electricityFlow.value = loaded
        loaded
    }

    /**
     * 从学校一卡通与校园信息门户同步真实电量、校园卡余额与最近流水。
     */
    suspend fun syncAll(): DormElectricity = withContext(Dispatchers.IO) {
        val userToken = authRepo.requireCasToken()
        val ecardToken = authRepo.requireEcardAccessToken()
        val now = System.currentTimeMillis()

        // 1. 校园卡余额 & 最近 30 天消费流水
        runCatching { ecardClient.fetchCardBalance(userToken) }.onSuccess { balance ->
            prefsStore.cardBalanceYuan = balance
            prefsStore.cardBalanceAt = now
        }
        runCatching {
            val today = LocalDate.now()
            val from = today.minusDays(29).toString()
            val to = today.toString()
            val list = ecardClient.fetchTradeList(
                accessToken = ecardToken,
                tradeType = EcardClient.TRADE_TYPE_ALL,
                fromDate = from,
                toDate = to,
            )
            val entities = list.filter { it.journo.isNotBlank() }.map { dto ->
                CardTransactionEntity(
                    journo = dto.journo,
                    summary = dto.summary,
                    merchantName = dto.merchantName,
                    dateText = dto.date,
                    ts = parseTradeTs(dto.date),
                    amount = dto.amt.toDoubleOrNull() ?: 0.0,
                    isRefund = dto.isRefund == "1",
                    fetchedAt = now,
                )
            }
            if (entities.isNotEmpty()) txDao.upsertAll(entities)
        }

        // 2. 若未绑定房间，尝试从学校账户自动读取绑定宿舍
        var lightId = prefsStore.lightRoomId
        var acId = prefsStore.acRoomId
        if (lightId.isNullOrBlank() && acId.isNullOrBlank()) {
            val bound = ecardClient.fetchBoundLocation(ecardToken)
            applyBoundLocation(bound)
            lightId = prefsStore.lightRoomId
            acId = prefsStore.acRoomId
        }

        if (lightId.isNullOrBlank() && acId.isNullOrBlank()) {
            throw AppError.Parse("请先在「我的 → 宿舍房间选择」绑定或选择你的寝室")
        }

        // 3. 查询照明表 & 空调表电量并记入采样库
        if (!lightId.isNullOrBlank()) {
            val lightKwh = ecardClient.queryRemainingKwh(ecardToken, lightId)
            recordSampleIfNeeded(lightId, "照明", lightKwh, now)
        }
        val singleMeter = isSingleMeterRoom(lightId)
        if (!singleMeter && !acId.isNullOrBlank()) {
            val acKwh = ecardClient.queryRemainingKwh(ecardToken, acId)
            recordSampleIfNeeded(acId, "空调", acKwh, now)
        }

        prefsStore.lastElectricitySyncAt = now
        val fresh = buildFromLocalCache()
        _electricityFlow.value = fresh
        fresh
    }

    /** 一键读取账号在学校端绑定的默认房间，并在规则明确时自动推算空调表 */
    suspend fun autoBindDefaultRoom(): EcardClient.EcardLocation {
        val ecardToken = authRepo.requireEcardAccessToken()
        val loc = ecardClient.fetchBoundLocation(ecardToken)
        applyBoundLocation(loc)
        _electricityFlow.value = buildFromLocalCache()
        return loc
    }

    suspend fun selectOfflineRoom(
        building: RoomBuilding,
        roomNumber: String,
        chosenAcRoomId: String? = null,
    ) {
        val lightId = building.lightRoomId(roomNumber)
        val acId = chosenAcRoomId ?: if (building.acRuleIsExact() && building.acPerRoom == 1) {
            building.acRoomId(roomNumber)
        } else {
            null
        }
        val shortLabel = roomCatalog.labelForRoom(lightId) ?: building.shortLabel(roomNumber)
        prefsStore.lightRoomId = lightId
        prefsStore.lightRoomLabel = shortLabel
        prefsStore.acRoomId = acId
        prefsStore.acRoomLabel = acId?.let { roomCatalog.labelForRoom(it) ?: shortLabel }

        val located = roomCatalog.load().locate(lightId)
        val currentProfile = prefsStore.loadUserProfile()
        prefsStore.saveUserProfile(
            currentProfile.copy(
                campus = located?.campus?.name ?: currentProfile.campus,
                dormBuilding = building.name,
                dormRoom = roomNumber,
            ),
        )
        _electricityFlow.value = buildFromLocalCache()
    }

    suspend fun setCustomRooms(
        lightRoomId: String?,
        lightLabel: String?,
        acRoomId: String?,
        acLabel: String?,
    ) {
        prefsStore.lightRoomId = lightRoomId?.trim()?.takeIf { it.isNotEmpty() }
        prefsStore.lightRoomLabel = lightLabel?.trim()?.takeIf { it.isNotEmpty() }
            ?: lightRoomId?.let { roomCatalog.labelForRoom(it) }
        prefsStore.acRoomId = acRoomId?.trim()?.takeIf { it.isNotEmpty() }
        prefsStore.acRoomLabel = acLabel?.trim()?.takeIf { it.isNotEmpty() }
            ?: acRoomId?.let { roomCatalog.labelForRoom(it) }
        _electricityFlow.value = buildFromLocalCache()
    }

    suspend fun fetchOnlineLocationLevel(
        locationType: String,
        scope: EcardClient.LocationScope = EcardClient.LocationScope(),
    ): EcardClient.LocationLevel {
        val ecardToken = authRepo.requireEcardAccessToken()
        return ecardClient.fetchLocationLevel(ecardToken, locationType, scope)
    }

    suspend fun loadRoomCatalog(): RoomCatalogData = roomCatalog.load()

    suspend fun recentTransactions(limit: Int = 20): List<CardTransactionEntity> =
        txDao.recent(limit)

    private suspend fun applyBoundLocation(loc: EcardClient.EcardLocation) {
        val catalog = runCatching { roomCatalog.load() }.getOrNull()
        val label = catalog?.locate(loc.room)?.let {
            val base = it.building.shortLabel(it.room)
            if (it.campus.code == RoomCatalog.MAIN_CAMPUS_CODE) base else "${it.campus.name} $base"
        } ?: loc.shortName

        if (loc.isAcMeter) {
            prefsStore.acRoomId = loc.room
            prefsStore.acRoomLabel = label
        } else {
            prefsStore.lightRoomId = loc.room
            prefsStore.lightRoomLabel = label
            // 若该楼空调映射规则确定且一房一表，自动推导空调房间 ID
            val located = catalog?.locate(loc.room)
            if (located != null && located.building.acRuleIsExact() && located.building.acPerRoom == 1) {
                val derivedAc = located.building.acRoomId(located.room)
                if (!derivedAc.isNullOrBlank()) {
                    prefsStore.acRoomId = derivedAc
                    prefsStore.acRoomLabel = label
                }
            }
        }
    }

    private suspend fun recordSampleIfNeeded(roomId: String, meterType: String, kwh: Double, now: Long) {
        val latest = readingDao.latestForRoom(roomId)
        val sameValueRecently = latest != null &&
            kotlin.math.abs(latest.remainingKwh - kwh) < 0.001 &&
            (now - latest.ts) < TimeUnit.MINUTES.toMillis(15)
        if (!sameValueRecently) {
            readingDao.insert(
                EnergyReadingEntity(
                    roomId = roomId,
                    meterType = meterType,
                    remainingKwh = kwh,
                    ts = now,
                ),
            )
        }
    }

    private suspend fun buildFromLocalCache(): DormElectricity {
        val lightId = prefsStore.lightRoomId
        val acId = prefsStore.acRoomId
        val hasBound = !lightId.isNullOrBlank() || !acId.isNullOrBlank()
        val profile = prefsStore.loadUserProfile()
        val cardBal = prefsStore.cardBalanceYuan

        if (!hasBound) {
            return sampleFallback().copy(cardBalanceYuan = cardBal)
        }

        val singleMeter = isSingleMeterRoom(lightId)
        val lightLatest = lightId?.let { readingDao.latestForRoom(it) }
        val acLatest = if (!singleMeter) acId?.let { readingDao.latestForRoom(it) } else null

        if (lightLatest == null && acLatest == null) {
            val labelParts = (prefsStore.lightRoomLabel ?: prefsStore.acRoomLabel ?: "${profile.dormBuilding} ${profile.dormRoom}")
            return DormElectricity(
                campus = profile.campus,
                buildingName = labelParts,
                roomName = "",
                lightingMeter = MeterInfo("照明", 0.0, 0.0, -1),
                airConditioningMeter = MeterInfo("空调", 0.0, 0.0, -1),
                cardBalanceYuan = cardBal,
                hasBoundRooms = true,
                isSampleData = true,
                isSingleMeter = singleMeter,
                updateTimeMillis = System.currentTimeMillis(),
            )
        }

        val sinceWindow = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(30)
        val lightSamples = lightId?.let { id ->
            readingDao.samplesSince(id, sinceWindow).map { EnergySample(it.ts, it.remainingKwh) }
        }.orEmpty()
        val acSamples = acId?.let { id ->
            readingDao.samplesSince(id, sinceWindow).map { EnergySample(it.ts, it.remainingKwh) }
        }.orEmpty()

        val lightKwh = lightLatest?.remainingKwh ?: 0.0
        val lightAvg = EnergyStats.recentDailyAverage(lightSamples)
        val lightDays = EnergyStats.daysLeft(lightKwh, lightAvg)?.roundToInt() ?: -1

        val acKwh = acLatest?.remainingKwh ?: 0.0
        val acAvg = EnergyStats.recentDailyAverage(acSamples)
        val acDays = EnergyStats.daysLeft(acKwh, acAvg)?.roundToInt() ?: -1

        val located = lightId?.let { runCatching { roomCatalog.load().locate(it) }.getOrNull() }
        val buildingLabel = located?.building?.name ?: prefsStore.lightRoomLabel ?: profile.dormBuilding
        val roomLabel = located?.room ?: if (prefsStore.lightRoomLabel != null) "" else profile.dormRoom

        return DormElectricity(
            campus = located?.campus?.name ?: profile.campus,
            buildingName = buildingLabel,
            roomName = roomLabel,
            lightingMeter = MeterInfo(
                meterType = if (singleMeter) "电量" else "照明",
                remainingKwh = round2(lightKwh),
                dailyUsageKwh = round2(lightAvg),
                estimatedDays = lightDays,
            ),
            airConditioningMeter = MeterInfo(
                meterType = "空调",
                remainingKwh = round2(acKwh),
                dailyUsageKwh = round2(acAvg),
                estimatedDays = acDays,
            ),
            cardBalanceYuan = cardBal,
            hasBoundRooms = true,
            isSampleData = false,
            isSingleMeter = singleMeter,
            updateTimeMillis = maxOf(lightLatest?.ts ?: 0L, acLatest?.ts ?: 0L),
        )
    }

    private fun parseTradeTs(dateText: String): Long = try {
        LocalDateTime.parse(dateText.trim(), TRADE_DATE_FMT)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
    } catch (_: Exception) {
        0L
    }

    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0

    private fun sampleFallback(): DormElectricity {
        val profile = prefsStore.loadUserProfile()
        return DormElectricity(
            campus = profile.campus,
            buildingName = profile.dormBuilding,
            roomName = profile.dormRoom,
            lightingMeter = MeterInfo("照明", 18.5, 1.4, 13),
            airConditioningMeter = MeterInfo("空调", 8.2, 2.5, 3),
            cardBalanceYuan = prefsStore.cardBalanceYuan,
            hasBoundRooms = false,
            isSampleData = true,
            isSingleMeter = false,
            updateTimeMillis = System.currentTimeMillis(),
        )
    }

    companion object {
        private val TRADE_DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    }
}
