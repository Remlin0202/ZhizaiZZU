package com.zzu.zhizai.core

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.widget.Toast
import com.zzu.zhizai.core.agent.AgentEngine
import com.zzu.zhizai.core.agent.LlmClient
import com.zzu.zhizai.core.net.HttpClients
import com.zzu.zhizai.core.plugin.AlarmPlugin
import com.zzu.zhizai.core.plugin.CampusRadarPlugin
import com.zzu.zhizai.core.plugin.DormElectricityPlugin
import com.zzu.zhizai.core.plugin.EmptyRoomPlugin
import com.zzu.zhizai.core.plugin.PluginRegistry
import com.zzu.zhizai.core.plugin.SchedulePlugin
import com.zzu.zhizai.core.plugin.TodoPlugin
import com.zzu.zhizai.data.auth.AuthRepository
import com.zzu.zhizai.data.auth.CasClient
import com.zzu.zhizai.data.auth.TokenStore
import com.zzu.zhizai.data.db.AppDatabase
import com.zzu.zhizai.data.eas.CourseRepository
import com.zzu.zhizai.data.eas.EasClient
import com.zzu.zhizai.data.ecard.EcardClient
import com.zzu.zhizai.data.ecard.ElectricityRepository
import com.zzu.zhizai.data.model.TodoItem
import com.zzu.zhizai.data.model.UserProfile
import com.zzu.zhizai.data.news.CampusNewsScraper
import com.zzu.zhizai.data.news.NewsRepository
import com.zzu.zhizai.data.prefs.AppPrefsStore
import com.zzu.zhizai.data.room.RoomCatalog
import com.zzu.zhizai.widget.UnifiedTimelineWidget
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import java.util.concurrent.TimeUnit

/**
 * 全局依赖容器 (轻量级显式依赖注入)
 */
class AppGraph(private val context: Context) {

    val json: Json by lazy {
        Json {
            ignoreUnknownKeys = true
            isLenient = true
            encodeDefaults = true
        }
    }

    // 持久化与加密存储
    val tokenStore: TokenStore by lazy { TokenStore(context) }
    val prefsStore: AppPrefsStore by lazy { AppPrefsStore(context) }

    // 本地 Room 数据库
    val database: AppDatabase by lazy { AppDatabase.getInstance(context) }
    val todoDao by lazy { database.todoDao() }
    val newsDao by lazy { database.campusNewsDao() }
    val courseSessionDao by lazy { database.courseSessionDao() }
    val periodDao by lazy { database.periodDao() }
    val energyReadingDao by lazy { database.energyReadingDao() }
    val cardTransactionDao by lazy { database.cardTransactionDao() }

    // 网络客户端与离线目录
    val casClient: CasClient by lazy { CasClient(HttpClients.cas, json, tokenStore.deviceId) }
    val easClient: EasClient by lazy { EasClient(HttpClients.eas, json) }
    val ecardClient: EcardClient by lazy { EcardClient(HttpClients.ecard, json) }
    val campusNewsScraper: CampusNewsScraper by lazy { CampusNewsScraper(HttpClients.web) }
    val roomCatalog: RoomCatalog by lazy { RoomCatalog(context) }

    // 认证与数据仓储层
    val authRepo: AuthRepository by lazy { AuthRepository(tokenStore, casClient, ecardClient) }

    val courseRepo: CourseRepository by lazy {
        CourseRepository(
            authRepo = authRepo,
            easClient = easClient,
            sessionDao = courseSessionDao,
            periodDao = periodDao,
            prefsStore = prefsStore,
        )
    }

    val electricityRepo: ElectricityRepository by lazy {
        ElectricityRepository(
            authRepo = authRepo,
            ecardClient = ecardClient,
            roomCatalog = roomCatalog,
            readingDao = energyReadingDao,
            txDao = cardTransactionDao,
            prefsStore = prefsStore,
        )
    }

    val newsRepo by lazy {
        NewsRepository(
            newsDao = newsDao,
            scraper = campusNewsScraper,
            llmClient = llmClient,
            userProfileProvider = { userProfile.value },
            prefsStore = prefsStore,
        )
    }

    // 用户个性化画像（持久化在 AppPrefsStore）
    val userProfile: StateFlow<UserProfile> get() = prefsStore.profileFlow

    fun updateProfile(newProfile: UserProfile) {
        prefsStore.saveUserProfile(newProfile)
    }

    // 大模型直连客户端（从持久化恢复配置）
    val llmClient: LlmClient by lazy {
        LlmClient(
            baseUrl = prefsStore.llmBaseUrl,
            apiKey = tokenStore.llmApiKey,
            model = prefsStore.llmModel,
        )
    }

    fun updateLlmConfig(baseUrl: String, apiKey: String, model: String) {
        prefsStore.llmBaseUrl = baseUrl
        prefsStore.llmModel = model
        tokenStore.llmApiKey = apiKey
        llmClient.updateConfig(prefsStore.llmBaseUrl, apiKey, prefsStore.llmModel)
    }

    /**
     * 登录后一键同步教务课表 + 一卡通电费与校园卡余额
     */
    suspend fun syncCampusAll(): String {
        val parts = mutableListOf<String>()
        val eleResult = runCatching { electricityRepo.syncAll() }
        eleResult.onSuccess { ele ->
            parts += "电费已同步（照明 ${ele.lightingMeter.remainingKwh} 度）"
        }.onFailure { err ->
            parts += "电费同步异常：${err.localizedMessage ?: "未知错误"}"
        }

        val courseResult = runCatching { courseRepo.syncFromEas() }
        courseResult.onSuccess { res ->
            parts += "课表已同步（${res.semesterName} · ${res.sessionCount} 条排课）"
        }.onFailure { err ->
            parts += "课表同步异常：${err.localizedMessage ?: "未知错误"}"
        }

        notifyWidgetsUpdated()
        return parts.joinToString("\n")
    }

    suspend fun logoutCampus() {
        authRepo.logout()
        notifyWidgetsUpdated()
    }

    fun notifyWidgetsUpdated() {
        UnifiedTimelineWidget.requestUpdate(context)
    }

    // 插件注册中心（接入用户在「智友插件中心」的实时开关状态）
    val pluginRegistry: PluginRegistry by lazy {
        PluginRegistry(
            isDisabledPredicate = { id -> id in prefsStore.uiPrefsFlow.value.disabledPluginIds },
        ).apply {
            registerAll(
                SchedulePlugin(
                    currentWeekProvider = { courseRepo.currentTeachingWeek() },
                    courseProvider = { week, day -> courseRepo.getCoursesForDay(week, day) },
                ),
                EmptyRoomPlugin(
                    courseRepo = courseRepo,
                ),
                AlarmPlugin(
                    currentWeekProvider = { date -> courseRepo.currentTeachingWeek(date) },
                    courseProvider = { week, day -> courseRepo.getCoursesForDay(week, day) },
                    sectionTimeProvider = { section -> courseRepo.getSectionTime(section) },
                    userProfileProvider = { userProfile.value },
                    systemAlarmSetter = { hour, minute, message ->
                        setSystemAlarm(hour, minute, message)
                    },
                    alarmRecorder = { summary, triggerAt ->
                        prefsStore.alarmSummaryText = summary
                        prefsStore.alarmTriggerAtMillis = triggerAt
                    },
                ),
                TodoPlugin(
                    todoDaoProvider = object : TodoPlugin.TodoOperations {
                        override suspend fun insertTodo(item: TodoItem): Long {
                            val id = todoDao.insertTodo(item)
                            notifyWidgetsUpdated()
                            return id
                        }

                        override suspend fun getActiveTodos(): List<TodoItem> = todoDao.getActiveTodos()

                        override suspend fun markComplete(todoId: Long) {
                            todoDao.markCompleted(todoId)
                            notifyWidgetsUpdated()
                        }
                    },
                ),
                DormElectricityPlugin(
                    electricityProvider = {
                        val isStale = (System.currentTimeMillis() - prefsStore.lastElectricitySyncAt) >
                            TimeUnit.MINUTES.toMillis(15)
                        if (authRepo.isLoggedIn() && isStale && !prefsStore.lightRoomId.isNullOrBlank()) {
                            runCatching { electricityRepo.syncAll() }.getOrElse { electricityRepo.getDormElectricity() }
                        } else {
                            electricityRepo.getDormElectricity()
                        }
                    },
                ),
                CampusRadarPlugin(
                    newsProvider = { tag -> newsRepo.getNews(tag) },
                    newsSyncTrigger = { force ->
                        val age = System.currentTimeMillis() - prefsStore.lastNewsSyncAt
                        if (force || prefsStore.lastNewsSyncAt == 0L || age > TimeUnit.HOURS.toMillis(4)) {
                            newsRepo.syncLatestNews()
                        }
                    },
                    userProfileProvider = { userProfile.value },
                ),
            )
        }
    }

    // 端侧智能体核心大脑
    val agentEngine: AgentEngine by lazy {
        AgentEngine(
            llmClient = llmClient,
            pluginRegistry = pluginRegistry,
            userProfileProvider = { userProfile.value },
            currentWeekProvider = { courseRepo.currentTeachingWeek() },
            isLoggedInProvider = { authRepo.isLoggedIn() },
        )
    }

    /**
     * 调用 Android 原生系统时钟设置闹钟
     */
    fun setSystemAlarm(hour: Int, minute: Int, message: String): Boolean {
        return try {
            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour)
                putExtra(AlarmClock.EXTRA_MINUTES, minute)
                putExtra(AlarmClock.EXTRA_MESSAGE, message)
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent)
                true
            } else {
                Toast.makeText(context, "未找到系统闹钟应用", Toast.LENGTH_SHORT).show()
                false
            }
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    companion object {
        @Volatile
        private var INSTANCE: AppGraph? = null

        fun get(context: Context): AppGraph {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AppGraph(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
