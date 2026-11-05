package com.zzu.zhizai.data.news

import com.zzu.zhizai.data.db.CampusNewsDao
import com.zzu.zhizai.data.model.CampusNews

/**
 * 校园官网与公告数据仓储
 * 存储学校教务处、学工部发布的赛事与通知，提供基于画像的匹配
 */
class NewsRepository(
    private val newsDao: CampusNewsDao
) {
    private val seedNews = listOf(
        CampusNews(
            id = "news_01",
            title = "关于举办郑州大学首届AI智能体创新应用大赛的通知",
            sourceDepartment = "学生处 / 研究生院 / 科研院 / 信息化办",
            publishDate = "2026-10-16",
            url = "https://www5.zzu.edu.cn/student/info/1003/13120.htm",
            contentSnippet = "鼓励广大学生运用大模型和AI智能体技术解决真实问题，提升创新实践能力，发掘具有创新性、实用性和推广价值的智能体应用项目。",
            matchScore = 98,
            aiSummary = "全校AI智能体大赛火热报名中！不限技术路线，奖项丰厚，支持校内落地与科技园孵化，申报截止11月4日。",
            isRecommended = true,
            tag = "竞赛"
        ),
        CampusNews(
            id = "news_02",
            title = "关于开展2026年国家奖学金与国家励志奖学金评定工作的通知",
            sourceDepartment = "学生事务管理科",
            publishDate = "2026-10-12",
            url = "https://www5.zzu.edu.cn/student/info/1003/13105.htm",
            contentSnippet = "奖励特别优秀的学生，激励广大学生勤奋学习、勇于创新、全面发展。",
            matchScore = 85,
            aiSummary = "2026国奖评选启动，综合测评排名前10%学生可准备申报书及科研成果佐证材料向学院递交。",
            isRecommended = true,
            tag = "奖助"
        ),
        CampusNews(
            id = "news_03",
            title = "学术讲座预告：大模型前沿架构与端侧智能体轻量化部署演进",
            sourceDepartment = "计算机与人工智能学院",
            publishDate = "2026-10-22",
            url = "https://ci.zzu.edu.cn/info/1010/2401.htm",
            contentSnippet = "特邀业内顶级专家分享端侧 Agent 系统调度、模型微调与端侧内存优化实战。",
            matchScore = 92,
            aiSummary = "周四下午 15:00 计软学院报告厅，主讲大模型端侧轻量化部署与实时 Agent 调度框架，建议到场聆听。",
            isRecommended = true,
            tag = "讲座"
        ),
        CampusNews(
            id = "news_04",
            title = "2027届优秀应届本科毕业生免试攻读研究生推荐办法预公示",
            sourceDepartment = "教务处 / 研究生院",
            publishDate = "2026-09-28",
            url = "https://jw.zzu.edu.cn/info/1025/1892.htm",
            contentSnippet = "公示推免学分绩点核算标准、学科竞赛加分认定细则与综合素质考评要求。",
            matchScore = 88,
            aiSummary = "保研政策细则更新，明确了国家级 A 类竞赛与校级重大科技创新的加分权重，建议收藏对照自查。",
            isRecommended = true,
            tag = "保研"
        ),
        CampusNews(
            id = "news_05",
            title = "关于做好近期秋季降温防寒及宿舍用电安全检查的温馨提示",
            sourceDepartment = "后勤保障部",
            publishDate = "2026-10-20",
            url = "https://hq.zzu.edu.cn/info/1015/3321.htm",
            contentSnippet = "郑州市气温骤降，请各楼栋同学及时关闭门窗，规范使用空调，严禁私拉违章大功率电器。",
            matchScore = 75,
            aiSummary = "郑州近期降温，提醒宿舍开空调注意电费余额，严禁使用违章发热电器。",
            isRecommended = false,
            tag = "日常"
        )
    )

    suspend fun getNews(tag: String?): List<CampusNews> {
        val cached = newsDao.getNewsByTag(tag)
        if (cached.isNotEmpty()) return cached

        // 首次初始化种子数据
        newsDao.insertAll(seedNews)
        return newsDao.getNewsByTag(tag)
    }
}
