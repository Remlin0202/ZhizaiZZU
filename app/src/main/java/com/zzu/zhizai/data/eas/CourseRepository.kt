package com.zzu.zhizai.data.eas

import com.zzu.zhizai.data.model.Course

/**
 * 课表数据仓储
 * 提供教务系统解析与本地日程查询
 */
class CourseRepository {

    // 预置郑州大学示范排课数据（涵盖主校区计软院大二/大三典型课表）
    private val sampleCourses = listOf(
        Course(
            id = "c1",
            name = "软件工程导论",
            teacher = "张教授",
            location = "主校区 北一 203",
            dayOfWeek = 1, // 周一
            startSection = 1,
            endSection = 2,
            startWeek = 1,
            endWeek = 16
        ),
        Course(
            id = "c2",
            name = "数据结构与算法",
            teacher = "李副教授",
            location = "主校区 南四 305",
            dayOfWeek = 1, // 周一
            startSection = 5,
            endSection = 6,
            startWeek = 1,
            endWeek = 18
        ),
        Course(
            id = "c3",
            name = "操作系统",
            teacher = "王教授",
            location = "主校区 一教 101",
            dayOfWeek = 2, // 周二
            startSection = 1, // 早八 08:00
            endSection = 2,
            startWeek = 1,
            endWeek = 18
        ),
        Course(
            id = "c4",
            name = "人工智能原理与应用",
            teacher = "赵研究员",
            location = "主校区 北二 402",
            dayOfWeek = 2, // 周二
            startSection = 7,
            endSection = 8,
            startWeek = 1,
            endWeek = 16
        ),
        Course(
            id = "c5",
            name = "计算机网络",
            teacher = "孙教授",
            location = "主校区 北一 108",
            dayOfWeek = 3, // 周三
            startSection = 3, // 10:10 上课
            endSection = 4,
            startWeek = 1,
            endWeek = 16
        ),
        Course(
            id = "c6",
            name = "移动应用开发 (Android)",
            teacher = "钱老师",
            location = "主校区 软件楼 实验室3",
            dayOfWeek = 4, // 周四
            startSection = 5,
            endSection = 7,
            startWeek = 1,
            endWeek = 16
        ),
        Course(
            id = "c7",
            name = "数据库系统概论",
            teacher = "周副教授",
            location = "主校区 南四 201",
            dayOfWeek = 5, // 周五
            startSection = 3,
            endSection = 4,
            startWeek = 1,
            endWeek = 16
        )
    )

    suspend fun getCoursesForDay(week: Int, dayOfWeek: Int): List<Course> {
        return sampleCourses.filter { it.isToday(dayOfWeek, week) }
    }

    suspend fun getAllCourses(): List<Course> = sampleCourses
}
