package com.zzu.zhizai.core

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.Stable
import com.zzu.zhizai.core.agent.AgentEngine
import com.zzu.zhizai.core.agent.LlmClient
import com.zzu.zhizai.core.agent.LlmProtocol
import com.zzu.zhizai.core.crypto.Crypto
import com.zzu.zhizai.core.net.HttpClients
import com.zzu.zhizai.core.plugin.AlarmPlugin
import com.zzu.zhizai.core.plugin.CampusRadarPlugin
import com.zzu.zhizai.core.plugin.DormElectricityPlugin
import com.zzu.zhizai.core.plugin.DynamicPluginRepository
import com.zzu.zhizai.core.plugin.EmptyRoomPlugin
import com.zzu.zhizai.core.plugin.PluginCreatorPlugin
import com.zzu.zhizai.core.plugin.PluginRegistry
import com.zzu.zhizai.core.plugin.SchedulePlugin
import com.zzu.zhizai.core.plugin.TodoPlugin
import com.zzu.zhizai.data.auth.AuthRepository
import com.zzu.zhizai.data.auth.CasClient
import com.zzu.zhizai.data.auth.TokenStore
import com.zzu.zhizai.data.db.AppDatabase
import com.zzu.zhizai.data.dida.DidaClient
import com.zzu.zhizai.data.dida.DidaSyncRepository
import com.zzu.zhizai.data.eas.CourseRepository
import com.zzu.zhizai.data.eas.EasClient
import com.zzu.zhizai.data.eas.UndergradIdentityProbe
import com.zzu.zhizai.data.ecard.EcardClient
import com.zzu.zhizai.data.ecard.ElectricityRepository
import com.zzu.zhizai.data.model.TodoItem
import com.zzu.zhizai.data.model.UserProfile
import com.zzu.zhizai.data.news.CampusNewsScraper
import com.zzu.zhizai.data.news.NewsRepository
import com.zzu.zhizai.data.prefs.AppPrefsStore
import com.zzu.zhizai.data.room.RoomCatalog
import com.zzu.zhizai.widget.WidgetUpdater
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * 全局依赖容器 (轻量级显式依赖注入)
 */
@Stable
class AppGraph(private val context: Context) {

    val json: Json by lazy {
        Json {
            ignoreUnknownKeys = true
            isLenient = true
            // 校园接口常把"没有值"写成显式 null；没有这一项时，
            // 非空字段收到 null 会让整个响应反序列化失败（课表 500 条一起崩）。
            coerceInputValues = true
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

    // 滴答清单 Open API v1 客户端与双向同步仓库
    val didaClient: DidaClient by lazy { DidaClient(HttpClients.web, json) }
    val didaSyncRepo: DidaSyncRepository by lazy {
        DidaSyncRepository(
            didaClient = didaClient,
            todoDao = todoDao,
            tokenStore = tokenStore,
            prefsStore = prefsStore,
            onWidgetsChanged = { notifyWidgetsUpdated() },
        )
    }

    // DSH 创造模式动态插件仓库
    val dynamicPluginRepo: DynamicPluginRepository by lazy {
        DynamicPluginRepository(
            storageDir = File(context.filesDir, "dynamic_plugins"),
            httpClient = HttpClients.web,
            contextProvider = {
                val p = userProfile.value
                val today = LocalDate.now()
                mapOf(
                    "today" to today.toString(),
                    "weekday" to ScheduleText.weekdayName(today.dayOfWeek.value),
                    "week" to courseRepo.currentTeachingWeek(today).toString(),
                    "campus" to p.campus,
                    "major" to p.major,
                    "grade" to p.grade,
                )
            },
        )
    }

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
            protocol = LlmProtocol.fromId(prefsStore.llmProtocol),
        )
    }

    fun updateLlmConfig(
        baseUrl: String,
        apiKey: String,
        model: String,
        protocol: LlmProtocol = LlmProtocol.fromId(prefsStore.llmProtocol),
        providerId: String = prefsStore.llmProviderId,
        customMode: Boolean = prefsStore.llmCustomMode,
        customName: String = prefsStore.llmCustomName,
        modelCatalog: List<String> = prefsStore.llmModelCatalog,
    ) {
        prefsStore.llmBaseUrl = baseUrl
        prefsStore.llmModel = model
        prefsStore.llmProtocol = protocol.id
        prefsStore.llmProviderId = providerId
        prefsStore.llmCustomMode = customMode
        prefsStore.llmCustomName = customName
        prefsStore.llmModelCatalog = modelCatalog
        tokenStore.llmApiKey = apiKey
        llmClient.updateConfig(prefsStore.llmBaseUrl, apiKey, prefsStore.llmModel, protocol)
    }

    /** 学籍候选接口本次进程内只探测一次，避免每次同步都重复请求、反复覆盖剪贴板。 */
    @Volatile
    private var enrollmentProbeDone = false

    /**
     * 登录后一键同步教务课表 + 一卡通电费与校园卡余额
     */
    suspend fun syncCampusAll(): String {
        val parts = mutableListOf<String>()
        val eleResult = runCatching { electricityRepo.syncAll() }
        eleResult.onSuccess { ele ->
            parts += "电费已同步（照明 ${ele.lightingMeter.remainingKwh} 度）"
        }.onFailure { err ->
            parts += "电费同步异常：${err.diagnosticText()}"
        }

        val courseResult = runCatching { courseRepo.syncFromEas() }
        courseResult.onSuccess { res ->
            parts += "课表已同步（${res.semesterName} · ${res.sessionCount} 条排课）"
        }.onFailure { err ->
            parts += "课表同步异常：${err.diagnosticText()}"
        }

        // 学院 / 专业只在本地为空时才从教务补齐，绝不覆盖用户手填的值。
        runCatching { enrichProfileFromEas() }
            .getOrNull()
            ?.let { parts += "已从教务补全学院专业：$it" }

        notifyWidgetsUpdated()
        return parts.joinToString("\n")
    }

    /**
     * 从本科教务 user-info 补全姓名 / 学院 / 专业 / 年级。
     *
     * 这几个字段以前是本地写死的默认值（"计算机与人工智能学院 / 软件工程"），
     * 于是任何用户都会在「我的」页看到别人的专业——等于凭空编造事实。
     * 现在默认值清空，这里尽力用教务真实数据填回来；填不上就保持空白，
     * 「我的」页会提示"学院专业待完善"，由用户自己补。
     */
    private suspend fun enrichProfileFromEas(): String? {
        val token = authRepo.currentCasToken() ?: return null
        val profile = prefsStore.loadUserProfile()
        if (profile.college.isNotBlank() && profile.major.isNotBlank()) return null

        // ① 先看令牌自带的声明。校园网关会把学号/姓名（个别版本还带单位）写进 JWT，
        //    读它不花网络请求，是教务接口不返回学院专业时唯一还有线索的地方。
        val claims = Crypto.jwtPayload(token)
            ?.let { UndergradIdentityProbe.parseFields(it) }

        // ② 再看教务 user-info。学校自己的移动端「我的」页也只取这个接口
        //    （前端里 My.myinfo = /api/v1/portal/home/user-info），
        //    实测只有 identity / account / 头像 / 邮箱 / 图书 / 一卡通，没有学院专业。
        val info = runCatching { UndergradIdentityProbe.probe(token, HttpClients.eas) }.getOrNull()

        fun pick(a: String?, b: String?): String? =
            a?.takeIf { it.isNotBlank() } ?: b?.takeIf { it.isNotBlank() }

        var name = pick(info?.name, claims?.name)
        var college = pick(info?.college, claims?.college)
        var major = pick(info?.major, claims?.major)
        var grade = pick(info?.grade, claims?.grade)
        val account = info?.account?.takeIf { it.isNotBlank() }
            ?: authRepo.currentStatus().account.orEmpty()

        Log.w("AppGraph", "教务身份信息：name=$name college=$college major=$major grade=$grade")

        // ③ 学院/专业还缺，就再试一组候选学籍接口（全部失败也不影响同步）。
        //    每次运行只探一次，避免每次同步都重复请求并把用户的剪贴板顶掉。
        val report = StringBuilder()
        var probedNow = false
        if ((college == null || major == null) && !enrollmentProbeDone) {
            enrollmentProbeDone = true
            probedNow = true
            val hits = runCatching { UndergradIdentityProbe.probeCandidates(token, HttpClients.eas) }
                .getOrDefault(emptyList())
            report.append("user-info: ${info?.status ?: 0}\n")
            hits.forEach { hit ->
                report.append("${hit.status} ${hit.url}")
                if (hit.snippet.isNotBlank() && hit.status == 200) report.append(" | ${hit.snippet}")
                report.append('\n')
                if (hit.status == 200) {
                    college = college ?: hit.fields.college
                    major = major ?: hit.fields.major
                    name = name ?: hit.fields.name
                    grade = grade ?: hit.fields.grade
                }
            }
            Log.w("AppGraph", "学籍接口探测：\n$report")
        }

        if (college == null && major == null && name == null && grade == null) {
            // 一个字段都没抓到：把原始响应和探测结果留在剪贴板，用户一句话就能反馈，不用抓包。
            if (probedNow) {
                val raw = info?.raw?.trim().orEmpty()
                if (raw.isNotEmpty()) {
                    Log.w("AppGraph", "教务身份响应未含学院专业：${raw.take(400)}")
                }
                copyToClipboard(
                    "智在郑大学籍诊断",
                    buildString {
                        append("user-info 原文：\n").append(raw.take(900)).append("\n\n候选接口：\n")
                        append(report.toString().take(900))
                    },
                )
            }
            return null
        }
        prefsStore.saveUserProfile(
            profile.copy(
                name = profile.name.ifBlank { name.orEmpty() },
                college = profile.college.ifBlank { college.orEmpty() },
                major = profile.major.ifBlank { major.orEmpty() },
                grade = profile.grade.ifBlank { grade.orEmpty() },
                studentId = profile.studentId.ifBlank { account },
            ),
        )
        return listOfNotNull(college, major).joinToString(" / ").takeIf { it.isNotBlank() }
    }

    private fun copyToClipboard(label: String, text: String): Boolean = runCatching {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        manager.setPrimaryClip(ClipData.newPlainText(label, text))
        true
    }.getOrDefault(false)

    /**
     * 把异常原文整理成可直接粘贴的诊断文本，并复制到剪贴板。
     *
     * UI 上的提示会被省略号截断，而接口类错误的关键信息（kotlinx 给出的 JSON path、
     * 期望类型、顶层字段名）恰好在字符串后半段，截断后就完全没法定位了。
     * 复制一份完整原文，用户能直接把整段发给开发者，不用抓包。
     */
    private fun Throwable.diagnosticText(): String {
        val raw = localizedMessage ?: return "未知错误"
        val copied = copyToClipboard("智在郑大同步诊断", raw)
        Log.w("AppGraph", "同步失败诊断：$raw")
        return if (copied) "$raw（完整诊断已复制到剪贴板）" else raw
    }

    suspend fun logoutCampus() {
        authRepo.logout()
        notifyWidgetsUpdated()
    }

    fun notifyWidgetsUpdated() {
        WidgetUpdater.requestUpdateAll(context)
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
                        override suspend fun insertTodo(item: TodoItem): Long = didaSyncRepo.addTodo(item)

                        override suspend fun getActiveTodos(): List<TodoItem> = todoDao.getActiveTodos()

                        override suspend fun markComplete(todoId: Long) = didaSyncRepo.markCompleteById(todoId)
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
            register(PluginCreatorPlugin(dynamicPluginRepo, this))
            dynamicPluginRepo.loadAllIntoRegistry(this)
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
