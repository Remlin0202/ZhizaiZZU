package com.zzu.zhizai.data.news

import com.zzu.zhizai.core.agent.LlmClient
import com.zzu.zhizai.data.db.CampusNewsDao
import com.zzu.zhizai.data.model.CampusNews
import com.zzu.zhizai.data.model.UserProfile
import com.zzu.zhizai.data.prefs.AppPrefsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * 郑州大学官网资讯与学生工作网公告仓储（真实抓取 + 本地画像打分 + AI 精读 + 转待办）。
 */
class NewsRepository(
    private val newsDao: CampusNewsDao,
    private val scraper: CampusNewsScraper,
    private val llmClient: LlmClient,
    private val userProfileProvider: () -> UserProfile,
    private val prefsStore: AppPrefsStore,
) {

    data class SyncResult(
        val totalCount: Int,
        val studentCount: Int,
        val universityCount: Int,
    )

    private val seedIds = listOf("news_01", "news_02", "news_03", "news_04", "news_05")

    private val seedNews = listOf(
        CampusNews(
            id = "news_01",
            title = "关于举办郑州大学首届AI智能体创新应用大赛的通知",
            sourceDepartment = "学生工作网",
            publishDate = "2026-10-16",
            url = "https://www5.zzu.edu.cn/student/info/1003/13120.htm",
            contentSnippet = "鼓励广大学生运用大模型和AI智能体技术解决真实问题，提升创新实践能力，发掘具有创新性、实用性和推广价值的智能体应用项目。",
            matchScore = 98,
            aiSummary = "演示数据：点击右上角刷新按钮即可实时抓取学生工作网与郑大官网最新公告。",
            isRecommended = true,
            tag = "竞赛",
        ),
        CampusNews(
            id = "news_02",
            title = "关于开展2026年国家奖学金与国家励志奖学金评定工作的通知",
            sourceDepartment = "学生事务管理科",
            publishDate = "2026-10-12",
            url = "https://www5.zzu.edu.cn/student/tzgg.htm",
            contentSnippet = "奖励特别优秀的学生，激励广大学生勤奋学习、勇于创新、全面发展。",
            matchScore = 85,
            aiSummary = "",
            isRecommended = true,
            tag = "奖助",
        ),
    )

    fun observeAllNews(): Flow<List<CampusNews>> = newsDao.getAllNewsFlow()

    suspend fun getNews(tag: String?): List<CampusNews> = withContext(Dispatchers.IO) {
        val cached = newsDao.getNewsByTag(tag)
        if (cached.isNotEmpty()) return@withContext cached
        if (newsDao.getAllOnce().isEmpty()) {
            newsDao.insertAll(seedNews)
            return@withContext newsDao.getNewsByTag(tag)
        }
        emptyList()
    }

    /**
     * 从公开的「学生工作网通知公告」与「郑州大学官网通知公告」实时抓取最新公告、正文并按画像打分入库
     */
    suspend fun syncLatestNews(): SyncResult = withContext(Dispatchers.IO) {
        val profile = userProfileProvider()

        val (studentItems, universityItems) = coroutineScope {
            val studentDeferred = async {
                runCatching { scraper.fetchStudentNotices(maxPages = 2) }.getOrNull()
            }
            val uniDeferred = async {
                runCatching { scraper.fetchUniversityNotices(maxPages = 1) }.getOrNull()
            }
            studentDeferred.await() to uniDeferred.await()
        }

        if (studentItems == null && universityItems == null) {
            throw IllegalStateException("无法连接郑大官网或学生工作网，请检查网络连接后重试")
        }

        val combined = buildList {
            studentItems?.let { addAll(it) }
            universityItems?.let { addAll(it) }
        }
        if (combined.isEmpty()) {
            throw IllegalStateException("未从官网页面解析到公告列表，页面结构可能已调整")
        }

        // 若同一标题同时出现在学工网与主站，优先保留学工网源
        val uniqueItems = combined
            .sortedWith(compareByDescending<CampusNewsScraper.RawListItem> { it.isStudentChannel }.thenByDescending { it.publishDate })
            .distinctBy { it.title.replace(Regex("\\s+"), "") }

        val existingById = newsDao.getAllOnce().associateBy { it.id }

        // 对新发现或尚未抓过正文的最新前 16 条公告并发补抓详情与发布部门
        val needDetailIds = uniqueItems
            .filter { item -> existingById[item.id]?.contentSnippet.isNullOrBlank() }
            .take(16)
            .map { it.id }
            .toSet()

        val detailSemaphore = Semaphore(4)
        val detailsById: Map<String, CampusNewsScraper.ArticleDetail?> = coroutineScope {
            uniqueItems.filter { it.id in needDetailIds }.map { item ->
                async {
                    detailSemaphore.withPermit {
                        item.id to runCatching {
                            scraper.fetchArticleDetail(item.url, item.defaultDepartment)
                        }.getOrNull()
                    }
                }
            }.awaitAll().toMap()
        }

        val scoredEntities = uniqueItems.map { item ->
            val old = existingById[item.id]
            val detail = detailsById[item.id]
            val department = detail?.department?.takeIf { it.isNotBlank() }
                ?: old?.sourceDepartment?.takeIf { it.isNotBlank() }
                ?: item.defaultDepartment
            val snippet = detail?.contentSnippet?.takeIf { it.isNotBlank() }
                ?: old?.contentSnippet.orEmpty()
            val tag = NewsScorer.classifyTag(item.title, snippet)
            val score = NewsScorer.scoreMatch(
                title = item.title,
                snippet = snippet,
                department = department,
                publishDate = item.publishDate,
                tag = tag,
                isStudentChannel = item.isStudentChannel,
                profile = profile,
            )
            CampusNews(
                id = item.id,
                title = item.title,
                sourceDepartment = department,
                publishDate = item.publishDate,
                url = item.url,
                contentSnippet = snippet,
                matchScore = score,
                aiSummary = old?.aiSummary.orEmpty(),
                isRecommended = score >= 82,
                tag = tag,
            )
        }

        newsDao.deleteByIds(seedIds)
        newsDao.insertAll(scoredEntities)
        prefsStore.lastNewsSyncAt = System.currentTimeMillis()

        SyncResult(
            totalCount = scoredEntities.size,
            studentCount = studentItems?.size ?: 0,
            universityCount = universityItems?.size ?: 0,
        )
    }

    /**
     * 按当前用户画像重算本地已入库文章的匹配分
     */
    suspend fun rescoreAllByProfile() = withContext(Dispatchers.IO) {
        val profile = userProfileProvider()
        val all = newsDao.getAllOnce()
        if (all.isEmpty()) return@withContext
        val updated = all.map { n ->
            val tag = NewsScorer.classifyTag(n.title, n.contentSnippet)
            val score = NewsScorer.scoreMatch(
                title = n.title,
                snippet = n.contentSnippet,
                department = n.sourceDepartment,
                publishDate = n.publishDate,
                tag = tag,
                isStudentChannel = n.id.startsWith("student_"),
                profile = profile,
            )
            n.copy(tag = tag, matchScore = score, isRecommended = score >= 82)
        }
        newsDao.insertAll(updated)
    }

    /**
     * 调用大模型为单条官网通知提炼干货 AI 摘要，并回写本地缓存
     */
    suspend fun summarizeWithAi(newsId: String): Result<String> = withContext(Dispatchers.IO) {
        val news = newsDao.getById(newsId)
            ?: return@withContext Result.failure(IllegalArgumentException("未找到该公告记录"))
        val bodyText = fetchFullTextOrSnippet(news)
        val result = llmClient.summarizeCampusNews(
            title = news.title,
            department = news.sourceDepartment,
            bodyText = bodyText,
        )
        result.onSuccess { summary ->
            newsDao.updateAiSummary(newsId, summary)
        }
        result
    }

    /**
     * 从官网通知正文抽取出结构化待办草稿（未配 API Key 时自动退回本地正则提取）
     */
    suspend fun extractTodoDraft(newsId: String): Pair<LlmClient.ParsedTodoDraft, String?> = withContext(Dispatchers.IO) {
        val news = newsDao.getById(newsId)
            ?: return@withContext LlmClient.ParsedTodoDraft("查看校内通知", "近期", "日常", "") to "未找到公告"
        val bodyText = fetchFullTextOrSnippet(news)
        if (!llmClient.isConfigured()) {
            return@withContext NewsScorer.heuristicTodoDraft(news, bodyText) to
                "尚未配置大模型 API Key，已使用本地智能规则预填"
        }
        val aiResult = llmClient.analyzeNewsTextToTodoStructured(news.title, news.url, bodyText)
        aiResult.fold(
            onSuccess = { draft -> draft to null },
            onFailure = { err ->
                NewsScorer.heuristicTodoDraft(news, bodyText) to
                    "AI 提取异常（${err.localizedMessage}），已改用本地规则预填"
            },
        )
    }

    private suspend fun fetchFullTextOrSnippet(news: CampusNews): String {
        val fetched = runCatching {
            scraper.fetchArticleDetail(news.url, news.sourceDepartment)
        }.getOrNull()
        if (fetched != null && fetched.fullText.isNotBlank()) {
            if (news.contentSnippet.isBlank() && fetched.contentSnippet.isNotBlank()) {
                newsDao.insertAll(
                    listOf(
                        news.copy(
                            sourceDepartment = fetched.department ?: news.sourceDepartment,
                            contentSnippet = fetched.contentSnippet,
                        ),
                    ),
                )
            }
            return fetched.fullText
        }
        return news.contentSnippet.ifBlank { news.title }
    }
}
