package com.zzu.zhizai.core.plugin

import com.zzu.zhizai.data.model.TodoItem
import com.zzu.zhizai.data.model.TodoSource
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * 智能待办插件 (TodoPlugin)
 * 支持自然语言创建待办、微信/QQ截图OCR解析落库、待办查询与状态切换
 */
class TodoPlugin(
    private val todoDaoProvider: TodoOperations
) : CampusPlugin {

    interface TodoOperations {
        suspend fun insertTodo(item: TodoItem): Long
        suspend fun getActiveTodos(): List<TodoItem>
        suspend fun markComplete(todoId: Long)
    }

    override val id: String = "manage_todo"
    override val name: String = "智能待办管家"
    override val description: String = "管理学生的个人待办清单。支持新增待办任务（提取任务名、截止时间Deadline、分类）、查询未完成任务、以及完成待办。"

    override val parameterSchema: JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            putJsonObject("action") {
                put("type", "string")
                put("description", "操作动作：'create' (新建待办), 'list' (查询未完成待办), 'complete' (标记完成)")
            }
            putJsonObject("title") {
                put("type", "string")
                put("description", "待办事项标题，例如：'提交马原小论文'、'电费充值'")
            }
            putJsonObject("deadlineText") {
                put("type", "string")
                put("description", "截止时间描述，例如：'本周五 23:59'、'明天中午 12:00'")
            }
            putJsonObject("category") {
                put("type", "string")
                put("description", "任务分类：'课程作业', '考试复习', '缴费充值', '竞赛活动', '日常'")
            }
            putJsonObject("todoId") {
                put("type", "integer")
                put("description", "当 action 为 'complete' 时的目标待办 ID")
            }
        }
        put("required", buildJsonArray {
            add(kotlinx.serialization.json.JsonPrimitive("action"))
        })
    }

    override suspend fun execute(arguments: Map<String, JsonElement>): PluginResult {
        val action = arguments["action"]?.jsonPrimitive?.content ?: "list"

        return when (action) {
            "create" -> {
                val title = arguments["title"]?.jsonPrimitive?.content ?: "未命名任务"
                val deadlineText = arguments["deadlineText"]?.jsonPrimitive?.content ?: ""
                val category = arguments["category"]?.jsonPrimitive?.content ?: "日常"

                val newItem = TodoItem(
                    title = title,
                    deadlineText = deadlineText,
                    category = category,
                    source = TodoSource.AGENT
                )
                val id = todoDaoProvider.insertTodo(newItem)

                PluginResult(
                    success = true,
                    textResult = "✅ 待办已成功创建！\n• 任务：$title\n• 截止时间：${if (deadlineText.isNotBlank()) deadlineText else "无明确限制"}\n• 分类：$category\n已自动同步至今日桌面全景时间轴小组件。",
                    uiPayload = newItem.copy(id = id)
                )
            }
            "complete" -> {
                val id = arguments["todoId"]?.jsonPrimitive?.content?.toLongOrNull()
                if (id == null) {
                    PluginResult(success = false, textResult = "请提供需要标记完成的 todoId")
                } else {
                    todoDaoProvider.markComplete(id)
                    PluginResult(success = true, textResult = "🎉 恭喜！待办 #$id 已完成，全景时间轴小组件已即时刷新。")
                }
            }
            "list" -> {
                val list = todoDaoProvider.getActiveTodos()
                if (list.isEmpty()) {
                    PluginResult(success = true, textResult = "当前没有未完成的待办任务，全天轻松无负担！", uiPayload = emptyList<TodoItem>())
                } else {
                    val sb = StringBuilder("📋 当前共有 ${list.size} 项进行中的待办：\n")
                    list.forEachIndexed { i, t ->
                        val dl = if (t.deadlineText.isNotBlank()) " (截止：${t.deadlineText})" else ""
                        sb.append("${i + 1}. [${t.category}] ${t.title}$dl\n")
                    }
                    PluginResult(success = true, textResult = sb.toString().trimEnd(), uiPayload = list)
                }
            }
            else -> PluginResult(success = false, textResult = "未知的待办操作动作: $action")
        }
    }

    override fun toToolDefinition(): JsonObject = buildJsonObject {
        put("type", "function")
        putJsonObject("function") {
            put("name", id)
            put("description", description)
            put("parameters", parameterSchema)
        }
    }
}
