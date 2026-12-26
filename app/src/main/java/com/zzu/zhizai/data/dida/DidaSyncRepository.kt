package com.zzu.zhizai.data.dida

import com.zzu.zhizai.data.auth.TokenStore
import com.zzu.zhizai.data.db.TodoDao
import com.zzu.zhizai.data.model.TodoItem
import com.zzu.zhizai.data.model.TodoSource
import com.zzu.zhizai.data.prefs.AppPrefsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class DidaSyncStatus(
    val connected: Boolean = false,
    val host: String = DidaClient.HOST_CN,
    val targetProjectId: String = "",
    val targetProjectName: String = "",
    val projects: List<DidaProject> = emptyList(),
    val lastSyncAt: Long = 0L,
    val isSyncing: Boolean = false,
    val lastMessage: String? = null,
)

/**
 * 滴答清单双向待办同步仓库：
 * - 本地 Room 始终作为唯一真源（离线秒开、小组件即时刷新）；
 * - 绑定滴答清单后，新增/完成/删除会尽力同步到云端，手动同步可拉取滴答清单任务并回推未同步本地待办。
 */
class DidaSyncRepository(
    private val didaClient: DidaClient,
    private val todoDao: TodoDao,
    private val tokenStore: TokenStore,
    private val prefsStore: AppPrefsStore,
    private val onWidgetsChanged: () -> Unit = {},
) {
    private val syncMutex = Mutex()

    private val _statusFlow = MutableStateFlow(
        DidaSyncStatus(
            connected = tokenStore.didaAccessToken.isNotBlank(),
            host = prefsStore.didaHost,
            targetProjectId = prefsStore.didaTargetProjectId,
            targetProjectName = prefsStore.didaTargetProjectName,
            lastSyncAt = prefsStore.lastDidaSyncAt,
        ),
    )
    val statusFlow: StateFlow<DidaSyncStatus> = _statusFlow.asStateFlow()

    fun isConnected(): Boolean = tokenStore.didaAccessToken.isNotBlank()

    suspend fun connectWithToken(
        host: String,
        accessToken: String,
    ): Result<String> {
        val cleanHost = DidaClient.normalizeHost(host)
        val cleanToken = accessToken.trim()
        if (cleanToken.isEmpty()) {
            return Result.failure(IllegalArgumentException("请填入有效的 API 口令 / Access Token"))
        }

        _statusFlow.value = _statusFlow.value.copy(isSyncing = true, lastMessage = null)
        val projectsRes = didaClient.getProjects(cleanHost, cleanToken)
        if (projectsRes.isFailure) {
            val msg = projectsRes.exceptionOrNull()?.localizedMessage ?: "连接滴答清单失败"
            _statusFlow.value = _statusFlow.value.copy(isSyncing = false, lastMessage = msg)
            return Result.failure(projectsRes.exceptionOrNull() ?: Exception(msg))
        }

        val openProjects = projectsRes.getOrThrow().filterNot { it.closed }
        prefsStore.didaHost = cleanHost
        tokenStore.didaAccessToken = cleanToken

        val validExistingProject = openProjects.firstOrNull { it.id == prefsStore.didaTargetProjectId }
        val targetId = validExistingProject?.id ?: ""
        val targetName = validExistingProject?.name ?: ""
        prefsStore.didaTargetProjectId = targetId
        prefsStore.didaTargetProjectName = targetName

        _statusFlow.value = _statusFlow.value.copy(
            connected = true,
            host = cleanHost,
            targetProjectId = targetId,
            targetProjectName = targetName,
            projects = openProjects,
            isSyncing = false,
            lastMessage = "已连接（发现 ${openProjects.size} 个清单）",
        )
        return syncNow()
    }

    suspend fun completeOAuthLogin(
        host: String,
        clientId: String,
        clientSecret: String,
        redirectUri: String,
        codeOrUrl: String,
    ): Result<String> {
        val code = DidaClient.extractCodeFromCallback(codeOrUrl)
            ?: return Result.failure(IllegalArgumentException("未能识别授权码 code，请确认粘贴了完整的回调链接或授权码"))

        val cleanHost = DidaClient.normalizeHost(host)
        val cleanRedirect = redirectUri.trim().ifEmpty { AppPrefsStore.DEFAULT_DIDA_REDIRECT_URI }

        _statusFlow.value = _statusFlow.value.copy(isSyncing = true, lastMessage = null)
        val tokenRes = didaClient.exchangeOAuthCode(
            host = cleanHost,
            clientId = clientId.trim(),
            clientSecret = clientSecret.trim(),
            code = code,
            redirectUri = cleanRedirect,
        )
        if (tokenRes.isFailure) {
            val msg = tokenRes.exceptionOrNull()?.localizedMessage ?: "OAuth 授权失败"
            _statusFlow.value = _statusFlow.value.copy(isSyncing = false, lastMessage = msg)
            return Result.failure(tokenRes.exceptionOrNull() ?: Exception(msg))
        }

        prefsStore.didaHost = cleanHost
        prefsStore.didaClientId = clientId.trim()
        prefsStore.didaRedirectUri = cleanRedirect
        tokenStore.didaClientSecret = clientSecret.trim()

        return connectWithToken(cleanHost, tokenRes.getOrThrow())
    }

    suspend fun completePendingOAuthCallback(code: String): Result<String> {
        val clientId = prefsStore.didaClientId
        val clientSecret = tokenStore.didaClientSecret
        if (clientId.isBlank() || clientSecret.isBlank()) {
            return Result.failure(IllegalStateException("尚未保存滴答清单 OAuth Client ID / Secret，请在滴答清单登录弹窗中填写后完成授权"))
        }
        return completeOAuthLogin(
            host = prefsStore.didaHost,
            clientId = clientId,
            clientSecret = clientSecret,
            redirectUri = prefsStore.didaRedirectUri,
            codeOrUrl = code,
        )
    }

    fun selectTargetProject(projectId: String, projectName: String) {
        prefsStore.didaTargetProjectId = projectId
        prefsStore.didaTargetProjectName = projectName
        _statusFlow.value = _statusFlow.value.copy(
            targetProjectId = projectId,
            targetProjectName = projectName,
        )
    }

    fun disconnect() {
        tokenStore.didaAccessToken = ""
        _statusFlow.value = _statusFlow.value.copy(
            connected = false,
            projects = emptyList(),
            isSyncing = false,
            lastMessage = "已断开滴答清单同步（本地待办仍保留）",
        )
    }

    suspend fun refreshProjects(): Result<List<DidaProject>> {
        val token = tokenStore.didaAccessToken
        if (token.isBlank()) return Result.failure(IllegalStateException("尚未连接滴答清单"))
        val res = didaClient.getProjects(prefsStore.didaHost, token)
        res.onSuccess { list ->
            val open = list.filterNot { it.closed }
            _statusFlow.value = _statusFlow.value.copy(projects = open)
        }
        return res
    }

    suspend fun syncNow(): Result<String> = syncMutex.withLock {
        val token = tokenStore.didaAccessToken
        val host = prefsStore.didaHost
        if (token.isBlank()) {
            return@withLock Result.failure(IllegalStateException("尚未连接滴答清单"))
        }

        _statusFlow.value = _statusFlow.value.copy(isSyncing = true, lastMessage = null)
        return@withLock runCatching {
            val allOpenProjects = didaClient.getProjects(host, token).getOrThrow().filterNot { it.closed }
            val projectMap = allOpenProjects.associateBy { it.id }
            val targetId = prefsStore.didaTargetProjectId.takeIf { it.isNotBlank() && it in projectMap }
            val projectsToPull = if (targetId != null) {
                listOfNotNull(projectMap[targetId])
            } else {
                allOpenProjects
            }

            // 1. 拉取远端任务并合并到本地 Room
            val remoteActiveIds = mutableSetOf<String>()
            var pulledUpserts = 0
            for (proj in projectsToPull) {
                val tasks = didaClient.getProjectTasks(host, token, proj.id).getOrNull() ?: continue
                for (task in tasks) {
                    val isDone = task.status == 2
                    if (!isDone) remoteActiveIds += task.id
                    val (dueMs, dueText) = DidaClient.parseDueDateToMillisAndText(task.dueDate)
                    val existing = todoDao.findByExternalId(task.id)
                    if (existing != null) {
                        val updated = existing.copy(
                            title = task.title,
                            content = task.content.ifBlank { task.desc },
                            deadlineMillis = dueMs,
                            deadlineText = dueText,
                            isCompleted = isDone,
                            externalProjectId = task.projectId,
                        )
                        if (updated != existing) {
                            todoDao.updateTodo(updated)
                            pulledUpserts++
                        }
                    } else if (!isDone) {
                        todoDao.insertTodo(
                            TodoItem(
                                title = task.title,
                                content = task.content.ifBlank { task.desc },
                                deadlineMillis = dueMs,
                                deadlineText = dueText,
                                isCompleted = false,
                                source = TodoSource.DIDA365,
                                category = proj.name.ifBlank { "滴答清单" },
                                externalId = task.id,
                                externalProjectId = task.projectId,
                            ),
                        )
                        pulledUpserts++
                    }
                }
            }

            // 2. 若本地已有绑定了目标清单集合内任务但远端未再返回（已在滴答端完成或删除），同步标记完成
            val pulledProjectIds = projectsToPull.map { it.id }.toSet()
            var markedDoneFromRemote = 0
            val localAll = todoDao.getAllTodos()
            for (local in localAll) {
                val extId = local.externalId ?: continue
                val extProj = local.externalProjectId ?: continue
                if (!local.isCompleted && extProj in pulledProjectIds && extId !in remoteActiveIds) {
                    todoDao.updateTodo(local.copy(isCompleted = true))
                    markedDoneFromRemote++
                }
            }

            // 3. 将本地新建且尚未绑定的未完成待办回推至滴答清单
            var pushedCount = 0
            val unsynced = todoDao.getUnsyncedActiveTodos()
            for (item in unsynced) {
                val dueIso = DidaClient.formatDeadlineToDidaIso(item.deadlineMillis, item.deadlineText)
                val created = didaClient.createTask(
                    host = host,
                    accessToken = token,
                    title = item.title,
                    content = item.content,
                    projectId = targetId,
                    dueDateIso = dueIso,
                ).getOrNull() ?: continue
                todoDao.updateTodo(
                    item.copy(
                        externalId = created.id,
                        externalProjectId = created.projectId,
                    ),
                )
                pushedCount++
            }

            val now = System.currentTimeMillis()
            prefsStore.lastDidaSyncAt = now
            onWidgetsChanged()

            val summary = "同步完成：拉取/更新 $pulledUpserts 项，回推 $pushedCount 项" +
                if (markedDoneFromRemote > 0) "，同步完成 $markedDoneFromRemote 项" else ""
            _statusFlow.value = _statusFlow.value.copy(
                connected = true,
                projects = allOpenProjects,
                lastSyncAt = now,
                isSyncing = false,
                lastMessage = summary,
            )
            summary
        }.onFailure { err ->
            val msg = err.localizedMessage ?: "滴答清单同步失败"
            _statusFlow.value = _statusFlow.value.copy(isSyncing = false, lastMessage = msg)
        }
    }

    /** 新增待办（本地立即落库并刷新小组件，已连接滴答清单则尽力回推） */
    suspend fun addTodo(item: TodoItem): Long {
        val localId = todoDao.insertTodo(item)
        onWidgetsChanged()

        val token = tokenStore.didaAccessToken
        if (token.isNotBlank() && item.externalId == null) {
            runCatching {
                val targetProjectId = prefsStore.didaTargetProjectId.takeIf { it.isNotBlank() }
                val dueIso = DidaClient.formatDeadlineToDidaIso(item.deadlineMillis, item.deadlineText)
                val created = didaClient.createTask(
                    host = prefsStore.didaHost,
                    accessToken = token,
                    title = item.title,
                    content = item.content,
                    projectId = targetProjectId,
                    dueDateIso = dueIso,
                ).getOrThrow()
                todoDao.updateTodo(
                    item.copy(
                        id = localId,
                        externalId = created.id,
                        externalProjectId = created.projectId,
                    ),
                )
            }
        }
        return localId
    }

    suspend fun toggleComplete(item: TodoItem, completed: Boolean) {
        todoDao.updateTodo(item.copy(isCompleted = completed))
        onWidgetsChanged()

        val token = tokenStore.didaAccessToken
        val extId = item.externalId
        val extProj = item.externalProjectId
        if (completed && token.isNotBlank() && !extId.isNullOrBlank() && !extProj.isNullOrBlank()) {
            runCatching {
                didaClient.completeTask(prefsStore.didaHost, token, extProj, extId)
            }
        }
    }

    suspend fun markCompleteById(todoId: Long) {
        val target = todoDao.getAllTodos().firstOrNull { it.id == todoId }
        if (target != null) {
            toggleComplete(target, true)
        } else {
            todoDao.markCompleted(todoId)
            onWidgetsChanged()
        }
    }

    suspend fun deleteTodo(item: TodoItem) {
        todoDao.deleteTodo(item.id)
        onWidgetsChanged()

        val token = tokenStore.didaAccessToken
        val extId = item.externalId
        val extProj = item.externalProjectId
        if (token.isNotBlank() && !extId.isNullOrBlank() && !extProj.isNullOrBlank()) {
            runCatching {
                didaClient.deleteTask(prefsStore.didaHost, token, extProj, extId)
            }
        }
    }
}
