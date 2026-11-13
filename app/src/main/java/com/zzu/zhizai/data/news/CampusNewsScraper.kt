package com.zzu.zhizai.data.news

import com.zzu.zhizai.core.AppError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.io.IOException

/**
 * 郑州大学公开通知公告抓取与解析器：
 *  1. 学生工作网通知公告 (https://www5.zzu.edu.cn/student/tzgg.htm) —— 高优先学生事务源
 *  2. 郑州大学官网通知公告 (https://www.zzu.edu.cn/index/tzgg.htm) —— 校级全校公告源
 *
 * 两站均基于 Visual SiteBuilder 9 (博达站群) UTF-8 HTML 渲染，支持公网直接抓取并自动拼接相对路径。
 */
class CampusNewsScraper(
    private val client: OkHttpClient,
) {

    data class RawListItem(
        val id: String,
        val title: String,
        val url: String,
        val publishDate: String,
        val defaultDepartment: String,
        val isStudentChannel: Boolean,
    )

    data class ArticleDetail(
        val department: String?,
        val contentSnippet: String,
        val fullText: String,
    )

    data class ParsedPage(
        val items: List<RawListItem>,
        val nextPageUrl: String?,
    )

    suspend fun fetchStudentNotices(maxPages: Int = 2): List<RawListItem> {
        val collected = mutableListOf<RawListItem>()
        var nextUrl: String? = URL_STUDENT_NOTICE_HOME
        var page = 0
        while (nextUrl != null && page < maxPages) {
            val html = fetchHtml(nextUrl)
            val parsed = parseStudentListHtml(nextUrl, html)
            collected += parsed.items
            nextUrl = parsed.nextPageUrl
            page++
        }
        return collected.distinctBy { it.url }
    }

    suspend fun fetchUniversityNotices(maxPages: Int = 1): List<RawListItem> {
        val collected = mutableListOf<RawListItem>()
        var nextUrl: String? = URL_ZZU_NOTICE_HOME
        var page = 0
        while (nextUrl != null && page < maxPages) {
            val html = fetchHtml(nextUrl)
            val parsed = parseUniversityListHtml(nextUrl, html)
            collected += parsed.items
            nextUrl = parsed.nextPageUrl
            page++
        }
        return collected.distinctBy { it.url }
    }

    suspend fun fetchArticleDetail(url: String, defaultDepartment: String): ArticleDetail {
        val html = fetchHtml(url)
        return parseDetailHtml(html, defaultDepartment)
    }

    private suspend fun fetchHtml(url: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).get().build()
        val response = try {
            client.newCall(request).execute()
        } catch (e: IOException) {
            throw AppError.Network("无法连接学校官网（$url）：${e.localizedMessage}", e)
        }
        response.use {
            if (!it.isSuccessful) {
                throw AppError.Server(it.code, "官网返回 HTTP ${it.code}：$url")
            }
            val bytes = it.body?.bytes() ?: return@use ""
            val contentType = it.header("Content-Type").orEmpty()
            val charset = when {
                contentType.contains("gbk", ignoreCase = true) ||
                    contentType.contains("gb2312", ignoreCase = true) -> charset("GB18030")
                else -> Charsets.UTF_8
            }
            val decoded = String(bytes, charset)
            // 二次检测 HTML meta charset
            if (charset == Charsets.UTF_8 &&
                Regex("charset=['\"]?gb(?:2312|k)", RegexOption.IGNORE_CASE).containsMatchIn(decoded.take(2048))
            ) {
                String(bytes, charset("GB18030"))
            } else {
                decoded
            }
        }
    }

    companion object {
        const val URL_ZZU_NOTICE_HOME = "https://www.zzu.edu.cn/index/tzgg.htm"
        const val URL_STUDENT_NOTICE_HOME = "https://www5.zzu.edu.cn/student/tzgg.htm"

        /**
         * 解析学生工作网通知公告列表页
         */
        fun parseStudentListHtml(pageUrl: String, html: String): ParsedPage {
            val base = pageUrl.toHttpUrl()
            val doc = Jsoup.parse(html, pageUrl)
            val anchors = doc.select("div.part-list ul li a[href]")
                .ifEmpty { doc.select("li[id^=line_u] a[href]") }

            val items = anchors.mapNotNull { a ->
                val rawHref = a.attr("href").trim()
                if (rawHref.isEmpty() || !rawHref.contains("info/")) return@mapNotNull null
                val resolvedUrl = base.resolve(rawHref)?.toString() ?: return@mapNotNull null

                val title = a.selectFirst("span")?.text()?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?: a.attr("title").trim().takeIf { it.isNotEmpty() }
                    ?: a.text().trim()
                if (title.isEmpty()) return@mapNotNull null

                val rawDate = a.selectFirst("em")?.text()?.trim().orEmpty()
                val date = normalizeDate(rawDate.ifEmpty { a.text() })
                RawListItem(
                    id = stableId("student", resolvedUrl),
                    title = title,
                    url = resolvedUrl,
                    publishDate = date,
                    defaultDepartment = "学生工作网",
                    isStudentChannel = true,
                )
            }

            val nextHref = doc.select("a:matchesOwn(^下页$)").firstOrNull()?.attr("href")?.trim()
            val nextUrl = nextHref?.takeIf { it.isNotEmpty() }?.let { base.resolve(it)?.toString() }
            return ParsedPage(items = items, nextPageUrl = nextUrl)
        }

        /**
         * 解析郑州大学官网主页通知公告列表页
         */
        fun parseUniversityListHtml(pageUrl: String, html: String): ParsedPage {
            val base = pageUrl.toHttpUrl()
            val doc = Jsoup.parse(html, pageUrl)
            val anchors = doc.select("ul.notice-box li.notice-item a.notice-link[href]")
                .ifEmpty { doc.select("ul.notice-box a[href]") }

            val items = anchors.mapNotNull { a ->
                val rawHref = a.attr("href").trim()
                if (rawHref.isEmpty() || !rawHref.contains("info/")) return@mapNotNull null
                val resolvedUrl = base.resolve(rawHref)?.toString() ?: return@mapNotNull null

                val title = a.selectFirst(".notice-link-text")?.text()?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?: a.text().trim()
                if (title.isEmpty()) return@mapNotNull null

                val rawDate = a.selectFirst(".notice-link-time")?.text()?.trim().orEmpty()
                val date = normalizeDate(rawDate.ifEmpty { a.text() })
                RawListItem(
                    id = stableId("zzu", resolvedUrl),
                    title = title,
                    url = resolvedUrl,
                    publishDate = date,
                    defaultDepartment = "郑州大学官网",
                    isStudentChannel = false,
                )
            }

            val nextHref = doc.select("a:matchesOwn(^下页$)").firstOrNull()?.attr("href")?.trim()
            val nextUrl = nextHref?.takeIf { it.isNotEmpty() }?.let { base.resolve(it)?.toString() }
            return ParsedPage(items = items, nextPageUrl = nextUrl)
        }

        /**
         * 解析详情页正文、真实来源科室/学院
         */
        fun parseDetailHtml(html: String, defaultDepartment: String): ArticleDetail {
            val doc = Jsoup.parse(html)
            doc.select("script, style").remove()

            val headerText = doc.select(".notice-detail-info, .detail-title, .article-info, form").text()
            val deptMatch = Regex("信息来源[：:]\\s*([^\\s点击|]+(?:\\s*/\\s*[^\\s点击|]+)*)").find(headerText)
            val parsedDept = deptMatch?.groupValues?.get(1)?.trim()
                ?.takeIf { it.isNotEmpty() && !it.startsWith("点击") }
                ?: defaultDepartment

            val contentEl = doc.selectFirst("#vsb_content .v_news_content")
                ?: doc.selectFirst("#vsb_content_4 .v_news_content")
                ?: doc.selectFirst(".v_news_content")
                ?: doc.selectFirst("#vsb_content")

            val paragraphs = contentEl?.select("p, tr, div.vsbcontent_img, li")
                ?.map { el -> cleanSpaces(el.text()) }
                ?.filter { it.isNotEmpty() }
                .orEmpty()

            val rawBody = when {
                paragraphs.isNotEmpty() -> paragraphs.distinct().joinToString("\n")
                contentEl != null -> cleanSpaces(contentEl.text())
                else -> ""
            }
            val fullText = rawBody.take(2500)
            val snippet = rawBody.replace('\n', ' ').let { text ->
                if (text.length > 260) text.take(260) + "…" else text
            }
            return ArticleDetail(
                department = parsedDept,
                contentSnippet = snippet,
                fullText = fullText,
            )
        }

        fun normalizeDate(raw: String): String {
            val m1 = Regex("(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})").find(raw)
            if (m1 != null) {
                return "%04d-%02d-%02d".format(
                    m1.groupValues[1].toInt(),
                    m1.groupValues[2].toInt(),
                    m1.groupValues[3].toInt(),
                )
            }
            val m2 = Regex("(\\d{4})年(\\d{1,2})月(\\d{1,2})日").find(raw)
            if (m2 != null) {
                return "%04d-%02d-%02d".format(
                    m2.groupValues[1].toInt(),
                    m2.groupValues[2].toInt(),
                    m2.groupValues[3].toInt(),
                )
            }
            return ""
        }

        private fun stableId(prefix: String, url: String): String {
            val match = Regex("/info/(\\d+/\\d+)").find(url)
            if (match != null) {
                return "${prefix}_${match.groupValues[1].replace('/', '_')}"
            }
            return "${prefix}_${url.hashCode().toUInt()}"
        }

        private fun cleanSpaces(s: String): String =
            s.replace('\u00A0', ' ')
                .replace(Regex("\\s+"), " ")
                .trim()
    }
}
