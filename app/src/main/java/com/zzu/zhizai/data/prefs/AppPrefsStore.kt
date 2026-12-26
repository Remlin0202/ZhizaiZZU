package com.zzu.zhizai.data.prefs

import android.content.Context
import android.content.SharedPreferences
import com.zzu.zhizai.core.agent.LlmProtocol
import com.zzu.zhizai.core.agent.LlmProviderCatalog
import com.zzu.zhizai.data.model.UserProfile
import com.zzu.zhizai.data.news.NewsSortMode
import com.zzu.zhizai.ui.components.DockLayoutMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class UiPrefs(
    val dynamicColorEnabled: Boolean = true,
    val dockLayout: DockLayoutMode = DockLayoutMode.BOTTOM_CENTER,
    val orbTopSafeMode: Boolean = false,
    val adaptiveAlarmEnabled: Boolean = true,
    val disabledPluginIds: Set<String> = emptySet(),
    val onboardingCompleted: Boolean = false,
    val newsSortMode: NewsSortMode = NewsSortMode.MATCH_SCORE,
    val predictiveBackEnabled: Boolean = true,
)

/**
 * 非敏感应用设置与校园元数据持久化（SharedPreferences: zhizai_prefs）。
 */
class AppPrefsStore(context: Context) {

    data class SemesterMeta(
        val id: Int,
        val name: String,
        val startDateIso: String?,
        val weekStartOnSunday: Boolean,
        val weekIndices: List<Int>,
    )

    private val prefs: SharedPreferences =
        context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    private val _profileFlow = MutableStateFlow(loadUserProfile())
    val profileFlow: StateFlow<UserProfile> = _profileFlow.asStateFlow()

    private val _uiPrefsFlow = MutableStateFlow(loadUiPrefs())
    val uiPrefsFlow: StateFlow<UiPrefs> = _uiPrefsFlow.asStateFlow()

    fun setDynamicColorEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_UI_DYNAMIC_COLOR, enabled).apply()
        _uiPrefsFlow.value = _uiPrefsFlow.value.copy(dynamicColorEnabled = enabled)
    }

    fun setDockLayout(mode: DockLayoutMode) {
        prefs.edit()
            .putString(KEY_UI_DOCK_LAYOUT, mode.name)
            .putBoolean(KEY_UI_DOCK_RIGHT, mode == DockLayoutMode.BOTTOM_RIGHT)
            .apply()
        _uiPrefsFlow.value = _uiPrefsFlow.value.copy(dockLayout = mode)
    }

    fun setOrbTopSafeMode(topSafe: Boolean) {
        prefs.edit().putBoolean(KEY_UI_ORB_TOP_SAFE, topSafe).apply()
        _uiPrefsFlow.value = _uiPrefsFlow.value.copy(orbTopSafeMode = topSafe)
    }

    fun setAdaptiveAlarmEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_UI_ADAPTIVE_ALARM, enabled).apply()
        _uiPrefsFlow.value = _uiPrefsFlow.value.copy(adaptiveAlarmEnabled = enabled)
    }

    fun setPluginEnabled(pluginId: String, enabled: Boolean) {
        val next = _uiPrefsFlow.value.disabledPluginIds.toMutableSet()
        if (enabled) next.remove(pluginId) else next.add(pluginId)
        val immutable = next.toSet()
        prefs.edit().putStringSet(KEY_UI_DISABLED_PLUGINS, immutable).apply()
        _uiPrefsFlow.value = _uiPrefsFlow.value.copy(disabledPluginIds = immutable)
    }

    fun setOnboardingCompleted(completed: Boolean) {
        prefs.edit().putBoolean(KEY_UI_ONBOARDING_COMPLETED, completed).apply()
        _uiPrefsFlow.value = _uiPrefsFlow.value.copy(onboardingCompleted = completed)
    }

    fun setNewsSortMode(mode: NewsSortMode) {
        prefs.edit().putString(KEY_UI_NEWS_SORT, mode.name).apply()
        _uiPrefsFlow.value = _uiPrefsFlow.value.copy(newsSortMode = mode)
    }

    fun setPredictiveBackEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_UI_PREDICTIVE_BACK, enabled).apply()
        _uiPrefsFlow.value = _uiPrefsFlow.value.copy(predictiveBackEnabled = enabled)
    }

    private fun loadUiPrefs(): UiPrefs {
        val savedLayoutName = prefs.getString(KEY_UI_DOCK_LAYOUT, null)
        val legacyRight = prefs.getBoolean(KEY_UI_DOCK_RIGHT, false)
        val dockLayout = savedLayoutName
            ?.let { name -> DockLayoutMode.entries.firstOrNull { it.name == name } }
            ?: if (legacyRight) DockLayoutMode.BOTTOM_RIGHT else DockLayoutMode.BOTTOM_CENTER
        val newsSortMode = prefs.getString(KEY_UI_NEWS_SORT, null)
            ?.let { name -> NewsSortMode.entries.firstOrNull { it.name == name } }
            ?: NewsSortMode.MATCH_SCORE
        return UiPrefs(
            dynamicColorEnabled = prefs.getBoolean(KEY_UI_DYNAMIC_COLOR, true),
            dockLayout = dockLayout,
            orbTopSafeMode = prefs.getBoolean(KEY_UI_ORB_TOP_SAFE, false),
            adaptiveAlarmEnabled = prefs.getBoolean(KEY_UI_ADAPTIVE_ALARM, true),
            disabledPluginIds = prefs.getStringSet(KEY_UI_DISABLED_PLUGINS, emptySet()).orEmpty().toSet(),
            onboardingCompleted = prefs.getBoolean(KEY_UI_ONBOARDING_COMPLETED, false),
            newsSortMode = newsSortMode,
            predictiveBackEnabled = prefs.getBoolean(KEY_UI_PREDICTIVE_BACK, true),
        )
    }

    var llmBaseUrl: String
        get() = prefs.getString(KEY_LLM_BASE_URL, DEFAULT_LLM_BASE_URL) ?: DEFAULT_LLM_BASE_URL
        set(value) = prefs.edit().putString(KEY_LLM_BASE_URL, value.trim().ifEmpty { DEFAULT_LLM_BASE_URL }).apply()

    var llmModel: String
        get() = prefs.getString(KEY_LLM_MODEL, DEFAULT_LLM_MODEL) ?: DEFAULT_LLM_MODEL
        set(value) = prefs.edit().putString(KEY_LLM_MODEL, value.trim().ifEmpty { DEFAULT_LLM_MODEL }).apply()

    var llmProviderId: String
        get() = prefs.getString(KEY_LLM_PROVIDER_ID, LlmProviderCatalog.defaultProvider().id)
            ?: LlmProviderCatalog.defaultProvider().id
        set(value) = prefs.edit().putString(KEY_LLM_PROVIDER_ID, value.trim().ifEmpty { LlmProviderCatalog.defaultProvider().id }).apply()

    var llmProtocol: String
        get() = prefs.getString(KEY_LLM_PROTOCOL, LlmProtocol.OPENAI_CHAT.id) ?: LlmProtocol.OPENAI_CHAT.id
        set(value) = prefs.edit().putString(KEY_LLM_PROTOCOL, LlmProtocol.fromId(value).id).apply()

    var llmCustomMode: Boolean
        get() = prefs.getBoolean(KEY_LLM_CUSTOM_MODE, false)
        set(value) = prefs.edit().putBoolean(KEY_LLM_CUSTOM_MODE, value).apply()

    var llmCustomName: String
        get() = prefs.getString(KEY_LLM_CUSTOM_NAME, "") ?: ""
        set(value) = prefs.edit().putString(KEY_LLM_CUSTOM_NAME, value.trim()).apply()

    var llmModelCatalog: List<String>
        get() = prefs.getString(KEY_LLM_MODEL_CATALOG, "")
            .orEmpty()
            .split("\n")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        set(value) = prefs.edit()
            .putString(KEY_LLM_MODEL_CATALOG, value.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("\n"))
            .apply()

    var lightRoomId: String?
        get() = prefs.getString(KEY_LIGHT_ROOM_ID, null)?.takeIf { it.isNotBlank() }
        set(value) = prefs.edit().putString(KEY_LIGHT_ROOM_ID, value).apply()

    var lightRoomLabel: String?
        get() = prefs.getString(KEY_LIGHT_ROOM_LABEL, null)?.takeIf { it.isNotBlank() }
        set(value) = prefs.edit().putString(KEY_LIGHT_ROOM_LABEL, value).apply()

    var acRoomId: String?
        get() = prefs.getString(KEY_AC_ROOM_ID, null)?.takeIf { it.isNotBlank() }
        set(value) = prefs.edit().putString(KEY_AC_ROOM_ID, value).apply()

    var acRoomLabel: String?
        get() = prefs.getString(KEY_AC_ROOM_LABEL, null)?.takeIf { it.isNotBlank() }
        set(value) = prefs.edit().putString(KEY_AC_ROOM_LABEL, value).apply()

    var cardBalanceYuan: Double?
        get() = if (prefs.contains(KEY_CARD_BALANCE)) {
            java.lang.Double.longBitsToDouble(prefs.getLong(KEY_CARD_BALANCE, 0L))
        } else {
            null
        }
        set(value) {
            val edit = prefs.edit()
            if (value == null) edit.remove(KEY_CARD_BALANCE)
            else edit.putLong(KEY_CARD_BALANCE, java.lang.Double.doubleToRawLongBits(value))
            edit.apply()
        }

    var cardBalanceAt: Long
        get() = prefs.getLong(KEY_CARD_BALANCE_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_CARD_BALANCE_AT, value).apply()

    var lastScheduleSyncAt: Long
        get() = prefs.getLong(KEY_LAST_SCHEDULE_SYNC, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_SCHEDULE_SYNC, value).apply()

    var lastElectricitySyncAt: Long
        get() = prefs.getLong(KEY_LAST_ELECTRICITY_SYNC, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_ELECTRICITY_SYNC, value).apply()

    var lastNewsSyncAt: Long
        get() = prefs.getLong(KEY_LAST_NEWS_SYNC, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_NEWS_SYNC, value).apply()

    var alarmSummaryText: String?
        get() = prefs.getString(KEY_ALARM_SUMMARY, null)?.takeIf { it.isNotBlank() }
        set(value) = prefs.edit().putString(KEY_ALARM_SUMMARY, value).apply()

    var alarmTriggerAtMillis: Long
        get() = prefs.getLong(KEY_ALARM_TRIGGER_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_ALARM_TRIGGER_AT, value).apply()

    var didaHost: String
        get() = prefs.getString(KEY_DIDA_HOST, DEFAULT_DIDA_HOST)?.takeIf { it.isNotBlank() } ?: DEFAULT_DIDA_HOST
        set(value) = prefs.edit().putString(KEY_DIDA_HOST, value.trim().ifEmpty { DEFAULT_DIDA_HOST }).apply()

    var didaClientId: String
        get() = prefs.getString(KEY_DIDA_CLIENT_ID, "") ?: ""
        set(value) = prefs.edit().putString(KEY_DIDA_CLIENT_ID, value.trim()).apply()

    var didaRedirectUri: String
        get() = prefs.getString(KEY_DIDA_REDIRECT_URI, DEFAULT_DIDA_REDIRECT_URI)?.takeIf { it.isNotBlank() }
            ?: DEFAULT_DIDA_REDIRECT_URI
        set(value) = prefs.edit().putString(KEY_DIDA_REDIRECT_URI, value.trim().ifEmpty { DEFAULT_DIDA_REDIRECT_URI }).apply()

    var didaTargetProjectId: String
        get() = prefs.getString(KEY_DIDA_PROJECT_ID, "") ?: ""
        set(value) = prefs.edit().putString(KEY_DIDA_PROJECT_ID, value.trim()).apply()

    var didaTargetProjectName: String
        get() = prefs.getString(KEY_DIDA_PROJECT_NAME, "") ?: ""
        set(value) = prefs.edit().putString(KEY_DIDA_PROJECT_NAME, value.trim()).apply()

    var lastDidaSyncAt: Long
        get() = prefs.getLong(KEY_LAST_DIDA_SYNC, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_DIDA_SYNC, value).apply()

    fun saveSemesterMeta(meta: SemesterMeta) {
        prefs.edit()
            .putInt(KEY_SEMESTER_ID, meta.id)
            .putString(KEY_SEMESTER_NAME, meta.name)
            .putString(KEY_SEMESTER_START, meta.startDateIso)
            .putBoolean(KEY_SEMESTER_SUNDAY, meta.weekStartOnSunday)
            .putString(KEY_SEMESTER_WEEKS, meta.weekIndices.joinToString(","))
            .apply()
    }

    fun loadSemesterMeta(): SemesterMeta? {
        if (!prefs.contains(KEY_SEMESTER_ID)) return null
        val id = prefs.getInt(KEY_SEMESTER_ID, 0)
        if (id == 0) return null
        val name = prefs.getString(KEY_SEMESTER_NAME, "") ?: ""
        val start = prefs.getString(KEY_SEMESTER_START, null)
        val sunday = prefs.getBoolean(KEY_SEMESTER_SUNDAY, false)
        val weeks = prefs.getString(KEY_SEMESTER_WEEKS, "")
            .orEmpty()
            .split(",")
            .mapNotNull { it.trim().toIntOrNull() }
        return SemesterMeta(
            id = id,
            name = name,
            startDateIso = start,
            weekStartOnSunday = sunday,
            weekIndices = weeks,
        )
    }

    fun saveUserProfile(profile: UserProfile) {
        prefs.edit()
            .putString(KEY_PROFILE_STUDENT_ID, profile.studentId)
            .putString(KEY_PROFILE_NAME, profile.name)
            .putString(KEY_PROFILE_CAMPUS, profile.campus)
            .putString(KEY_PROFILE_MAJOR, profile.major)
            .putString(KEY_PROFILE_GRADE, profile.grade)
            .putString(KEY_PROFILE_TAGS, profile.interestTags.joinToString("\n"))
            .putInt(KEY_PROFILE_PREP, profile.morningPrepMinutes)
            .putInt(KEY_PROFILE_COMMUTE, profile.commuteMinutes)
            .putString(KEY_PROFILE_BUILDING, profile.dormBuilding)
            .putString(KEY_PROFILE_ROOM, profile.dormRoom)
            .apply()
        _profileFlow.value = profile
    }

    fun loadUserProfile(): UserProfile {
        val default = UserProfile()
        val tagsRaw = prefs.getString(KEY_PROFILE_TAGS, null)
        val tags = if (tagsRaw == null) default.interestTags
        else tagsRaw.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
        return UserProfile(
            studentId = prefs.getString(KEY_PROFILE_STUDENT_ID, default.studentId) ?: default.studentId,
            name = prefs.getString(KEY_PROFILE_NAME, default.name) ?: default.name,
            campus = prefs.getString(KEY_PROFILE_CAMPUS, default.campus) ?: default.campus,
            major = prefs.getString(KEY_PROFILE_MAJOR, default.major) ?: default.major,
            grade = prefs.getString(KEY_PROFILE_GRADE, default.grade) ?: default.grade,
            interestTags = tags,
            morningPrepMinutes = prefs.getInt(KEY_PROFILE_PREP, default.morningPrepMinutes),
            commuteMinutes = prefs.getInt(KEY_PROFILE_COMMUTE, default.commuteMinutes),
            dormBuilding = prefs.getString(KEY_PROFILE_BUILDING, default.dormBuilding) ?: default.dormBuilding,
            dormRoom = prefs.getString(KEY_PROFILE_ROOM, default.dormRoom) ?: default.dormRoom,
        )
    }

    companion object {
        private const val FILE_NAME = "zhizai_prefs"

        const val DEFAULT_LLM_BASE_URL = "https://api.deepseek.com/v1"
        const val DEFAULT_LLM_MODEL = "deepseek-chat"
        const val DEFAULT_DIDA_HOST = "dida365.com"
        const val DEFAULT_DIDA_REDIRECT_URI = "zhizaizzu://dida/callback"

        private const val KEY_LLM_BASE_URL = "llm_base_url"
        private const val KEY_LLM_MODEL = "llm_model"
        private const val KEY_LLM_PROVIDER_ID = "llm_provider_id"
        private const val KEY_LLM_PROTOCOL = "llm_protocol"
        private const val KEY_LLM_CUSTOM_MODE = "llm_custom_mode"
        private const val KEY_LLM_CUSTOM_NAME = "llm_custom_name"
        private const val KEY_LLM_MODEL_CATALOG = "llm_model_catalog"
        private const val KEY_LIGHT_ROOM_ID = "light_room_id"
        private const val KEY_LIGHT_ROOM_LABEL = "light_room_label"
        private const val KEY_AC_ROOM_ID = "ac_room_id"
        private const val KEY_AC_ROOM_LABEL = "ac_room_label"
        private const val KEY_CARD_BALANCE = "card_balance_yuan"
        private const val KEY_CARD_BALANCE_AT = "card_balance_at"
        private const val KEY_LAST_SCHEDULE_SYNC = "last_schedule_sync"
        private const val KEY_LAST_ELECTRICITY_SYNC = "last_electricity_sync"
        private const val KEY_LAST_NEWS_SYNC = "last_news_sync"
        private const val KEY_ALARM_SUMMARY = "alarm_summary"
        private const val KEY_ALARM_TRIGGER_AT = "alarm_trigger_at"

        private const val KEY_SEMESTER_ID = "semester_id"
        private const val KEY_SEMESTER_NAME = "semester_name"
        private const val KEY_SEMESTER_START = "semester_start_iso"
        private const val KEY_SEMESTER_SUNDAY = "semester_week_sunday"
        private const val KEY_SEMESTER_WEEKS = "semester_weeks"

        private const val KEY_PROFILE_STUDENT_ID = "profile_student_id"
        private const val KEY_PROFILE_NAME = "profile_name"
        private const val KEY_PROFILE_CAMPUS = "profile_campus"
        private const val KEY_PROFILE_MAJOR = "profile_major"
        private const val KEY_PROFILE_GRADE = "profile_grade"
        private const val KEY_PROFILE_TAGS = "profile_tags"
        private const val KEY_PROFILE_PREP = "profile_prep"
        private const val KEY_PROFILE_COMMUTE = "profile_commute"
        private const val KEY_PROFILE_BUILDING = "profile_building"
        private const val KEY_PROFILE_ROOM = "profile_room"

        private const val KEY_UI_DYNAMIC_COLOR = "ui_dynamic_color"
        private const val KEY_UI_DOCK_LAYOUT = "ui_dock_layout"
        private const val KEY_UI_DOCK_RIGHT = "ui_dock_right"
        private const val KEY_UI_ORB_TOP_SAFE = "ui_orb_top_safe"
        private const val KEY_UI_ADAPTIVE_ALARM = "ui_adaptive_alarm"
        private const val KEY_UI_DISABLED_PLUGINS = "ui_disabled_plugins"
        private const val KEY_UI_ONBOARDING_COMPLETED = "ui_onboarding_completed"
        private const val KEY_UI_NEWS_SORT = "ui_news_sort"
        private const val KEY_UI_PREDICTIVE_BACK = "ui_predictive_back"
        private const val KEY_DIDA_HOST = "dida_host"
        private const val KEY_DIDA_CLIENT_ID = "dida_client_id"
        private const val KEY_DIDA_REDIRECT_URI = "dida_redirect_uri"
        private const val KEY_DIDA_PROJECT_ID = "dida_project_id"
        private const val KEY_DIDA_PROJECT_NAME = "dida_project_name"
        private const val KEY_LAST_DIDA_SYNC = "last_dida_sync"
    }
}
