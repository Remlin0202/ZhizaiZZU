package com.zzu.zhizai.core

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.widget.Toast
import com.zzu.zhizai.core.agent.AgentEngine
import com.zzu.zhizai.core.agent.LlmClient
import com.zzu.zhizai.core.plugin.AlarmPlugin
import com.zzu.zhizai.core.plugin.CampusRadarPlugin
import com.zzu.zhizai.core.plugin.DormElectricityPlugin
import com.zzu.zhizai.core.plugin.PluginRegistry
import com.zzu.zhizai.core.plugin.SchedulePlugin
import com.zzu.zhizai.core.plugin.TodoPlugin
import com.zzu.zhizai.data.db.AppDatabase
import com.zzu.zhizai.data.eas.CourseRepository
import com.zzu.zhizai.data.ecard.ElectricityRepository
import com.zzu.zhizai.data.model.TodoItem
import com.zzu.zhizai.data.model.UserProfile
import com.zzu.zhizai.data.news.NewsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 全局依赖容器 (轻量级显式依赖注入，极致启动速度)
 */
class AppGraph(private val context: Context) {

    // 本地持久化数据库
    val database: AppDatabase by lazy { AppDatabase.getInstance(context) }
    val todoDao by lazy { database.todoDao() }
    val newsDao by lazy { database.campusNewsDao() }

    // 数据仓储层
    val courseRepo by lazy { CourseRepository() }
    val electricityRepo by lazy { ElectricityRepository() }
    val newsRepo by lazy { NewsRepository(newsDao) }

    // 用户个性化画像（支持动态修改）
    private val _userProfile = MutableStateFlow(
        UserProfile(
            studentId = "20240101001",
            name = "郑小智",
            college = "计算机与人工智能学院",
            major = "软件工程",
            grade = "2024级",
            campus = "主校区",
            dormBuilding = "松园 5 号楼",
            dormRoom = "302 室",
            interestTags = listOf("AI智能体", "学科竞赛", "保研政策", "大创项目")
        )
    )
    val userProfile = _userProfile.asStateFlow()

    fun updateProfile(newProfile: UserProfile) {
        _userProfile.value = newProfile
    }

    // 大模型直连客户端（默认预设 DeepSeek 配置，用户可随时在设置中替换为自己的 API Key）
    val llmClient by lazy {
        LlmClient(
            baseUrl = "https://api.deepseek.com/v1",
            apiKey = "", // 留给用户在 App 设置界面填入，保证绝对隐私
            model = "deepseek-chat"
        )
    }

    // 插件注册中心 (基于 ohmypi 规范)
    val pluginRegistry by lazy {
        PluginRegistry().apply {
            registerAll(
                SchedulePlugin(
                    courseProvider = { week, day -> courseRepo.getCoursesForDay(week, day) }
                ),
                AlarmPlugin(
                    courseProvider = { week, day -> courseRepo.getCoursesForDay(week, day) },
                    userProfileProvider = { userProfile.value },
                    systemAlarmSetter = { hour, minute, message ->
                        setSystemAlarm(hour, minute, message)
                    }
                ),
                TodoPlugin(
                    todoDaoProvider = object : TodoPlugin.TodoOperations {
                        override suspend fun insertTodo(item: TodoItem): Long = todoDao.insertTodo(item)
                        override suspend fun getActiveTodos(): List<TodoItem> = todoDao.getActiveTodos()
                        override suspend fun markComplete(todoId: Long) = todoDao.markCompleted(todoId)
                    }
                ),
                DormElectricityPlugin(
                    electricityProvider = { electricityRepo.getDormElectricity() }
                ),
                CampusRadarPlugin(
                    newsProvider = { tag -> newsRepo.getNews(tag) },
                    userProfileProvider = { userProfile.value }
                )
            )
        }
    }

    // 端侧智能体核心大脑
    val agentEngine by lazy {
        AgentEngine(
            llmClient = llmClient,
            pluginRegistry = pluginRegistry,
            userProfileProvider = { userProfile.value }
        )
    }

    /**
     * 调用 Android 官方原生系统时钟接口设置闹钟
     */
    private fun setSystemAlarm(hour: Int, minute: Int, message: String): Boolean {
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
