package com.zzu.zhizai

import com.zzu.zhizai.data.model.CampusNews
import com.zzu.zhizai.data.model.UserProfile
import com.zzu.zhizai.data.news.CampusNewsScraper
import com.zzu.zhizai.data.news.NewsScorer
import com.zzu.zhizai.data.news.NewsSortMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CampusNewsScraperTest {

    @Test
    fun `parses zzu student notice list and next page link accurately`() {
        val page1Html = """
            <html><body>
              <div class="part-list lb-part-list">
                <ul>
                  <li id="line_u7_0">
                    <a href="info/1003/13216.htm">
                      <i></i>
                      <span>关于开展2025-2026学年郑州大学大学生标兵评选活动的通知</span>
                      <img src="img/new.png" class="new">
                      <em>2026年11月12日</em>
                    </a>
                  </li>
                </ul>
                <div><a href="tzgg/392.htm" class="Next">下页</a></div>
              </div>
            </body></html>
        """.trimIndent()

        val page1 = CampusNewsScraper.parseStudentListHtml(
            pageUrl = "https://www5.zzu.edu.cn/student/tzgg.htm",
            html = page1Html,
        )
        assertEquals(1, page1.items.size)
        assertEquals("https://www5.zzu.edu.cn/student/info/1003/13216.htm", page1.items[0].url)
        assertEquals("2026-11-12", page1.items[0].publishDate)
        assertEquals("student_1003_13216", page1.items[0].id)
        assertEquals("https://www5.zzu.edu.cn/student/tzgg/392.htm", page1.nextPageUrl)

        val page3Html = """
            <html><body>
              <div class="part-list lb-part-list">
                <ul>
                  <li id="line_u7_0">
                    <a href="../info/1003/13120.htm">
                      <span>关于举办郑州大学首届AI智能体创新应用大赛的通知</span>
                      <em>2026年10月16日</em>
                    </a>
                  </li>
                </ul>
                <div><a href="390.htm" class="Next">下页</a></div>
              </div>
            </body></html>
        """.trimIndent()

        val page3 = CampusNewsScraper.parseStudentListHtml(
            pageUrl = "https://www5.zzu.edu.cn/student/tzgg/391.htm",
            html = page3Html,
        )
        assertEquals(1, page3.items.size)
        assertEquals("https://www5.zzu.edu.cn/student/info/1003/13120.htm", page3.items[0].url)
        assertEquals("https://www5.zzu.edu.cn/student/tzgg/390.htm", page3.nextPageUrl)
    }

    @Test
    fun `parses zzu main university notice list and detail body`() {
        val listHtml = """
            <html><body>
              <ul class="notice-box">
                <li class="notice-item">
                  <a class="notice-link" href="../info/1442/89408.htm">
                    <div class="notice-link-text">郑州大学物理学院关于举办第十届科普开放日活动的公告</div>
                    <div class="notice-link-time">2026-11-13</div>
                  </a>
                </li>
              </ul>
            </body></html>
        """.trimIndent()

        val listPage = CampusNewsScraper.parseUniversityListHtml(
            pageUrl = "https://www.zzu.edu.cn/index/tzgg.htm",
            html = listHtml,
        )
        assertEquals(1, listPage.items.size)
        assertEquals("https://www.zzu.edu.cn/info/1442/89408.htm", listPage.items[0].url)
        assertEquals("2026-11-13", listPage.items[0].publishDate)
        assertEquals("zzu_1442_89408", listPage.items[0].id)

        val detailHtml = """
            <html><body>
              <div class="detail-title">
                <h1>关于开展2025-2026学年郑州大学大学生标兵评选活动的通知</h1>
                <p><span>日期：2026年11月12日</span><span>信息来源：学生事务管理科 </span></p>
              </div>
              <div id="vsb_content"><div class="v_news_content">
                <p>各学院：</p>
                <p>请于2026年11月20日 17:00前将材料交至主校区综合管理中心209。</p>
              </div></div>
            </body></html>
        """.trimIndent()

        val detail = CampusNewsScraper.parseDetailHtml(detailHtml, "学生工作网")
        assertEquals("学生事务管理科", detail.department)
        assertTrue(detail.contentSnippet.contains("11月20日"))

        val profile = UserProfile(
            college = "计算机与人工智能学院",
            major = "软件工程",
            interestTags = listOf("AI智能体", "学科竞赛"),
        )
        val tag = NewsScorer.classifyTag("关于举办郑州大学首届AI智能体创新应用大赛的通知")
        assertEquals("竞赛", tag)
        val score = NewsScorer.scoreMatch(
            title = "关于举办郑州大学首届AI智能体创新应用大赛的通知",
            snippet = "鼓励计算机学生参赛",
            department = "学生工作网",
            publishDate = "2026-11-12",
            tag = tag,
            isStudentChannel = true,
            profile = profile,
            today = LocalDate.of(2026, 11, 13),
        )
        assertTrue(score >= 85)

        val draft = NewsScorer.heuristicTodoDraft(
            news = CampusNews(
                id = "student_1003_13216",
                title = "关于开展2025-2026学年郑州大学大学生标兵评选活动的通知",
                sourceDepartment = "学生事务管理科",
                publishDate = "2026-11-12",
                url = "https://www5.zzu.edu.cn/student/info/1003/13216.htm",
                tag = "奖助",
            ),
            fullText = detail.fullText,
        )
        assertEquals("2026年11月20日 17:00", draft.deadlineText)
    }

    @Test
    fun `sorts campus news by match score or latest publish date accurately`() {
        val sample = listOf(
            CampusNews(
                id = "a",
                title = "高匹配旧通知",
                sourceDepartment = "教务处",
                publishDate = "2026-10-05",
                url = "https://example.com/a",
                matchScore = 96,
            ),
            CampusNews(
                id = "b",
                title = "最新低分日常",
                sourceDepartment = "校办",
                publishDate = "2026年11月22日",
                url = "https://example.com/b",
                matchScore = 62,
            ),
            CampusNews(
                id = "c",
                title = "次新同分高匹配",
                sourceDepartment = "学工网",
                publishDate = "2026/11/5",
                url = "https://example.com/c",
                matchScore = 96,
            ),
            CampusNews(
                id = "d",
                title = "最新同日次高分",
                sourceDepartment = "学工网",
                publishDate = "2026-11-22",
                url = "https://example.com/d",
                matchScore = 88,
            ),
            CampusNews(
                id = "e",
                title = "无日期兜底公告",
                sourceDepartment = "综合",
                publishDate = "",
                url = "https://example.com/e",
                matchScore = 70,
            ),
        )

        val byMatch = NewsScorer.sortNews(sample, NewsSortMode.MATCH_SCORE).map { it.id }
        assertEquals(listOf("c", "a", "d", "e", "b"), byMatch)

        val byTime = NewsScorer.sortNews(sample, NewsSortMode.TIME_DESC).map { it.id }
        assertEquals(listOf("d", "b", "c", "a", "e"), byTime)
    }
}
