package com.zzu.zhizai

import com.zzu.zhizai.core.plugin.CustomPluginSpec
import com.zzu.zhizai.core.plugin.DynamicPluginRepository
import com.zzu.zhizai.core.plugin.PluginCreatorPlugin
import com.zzu.zhizai.core.plugin.PluginRegistry
import com.zzu.zhizai.core.plugin.SafeFormulaEvaluator
import com.zzu.zhizai.core.plugin.extractJsonPath
import com.zzu.zhizai.core.plugin.isSafeExternalUrl
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.time.LocalDate

class DynamicPluginEngineTest {

    @Test
    fun `SafeFormulaEvaluator handles precedence functions variables and days_until`() {
        val today = LocalDate.of(2026, 12, 26)
        assertEquals(14.0, SafeFormulaEvaluator.evaluate("2 + 3 * 4"), 0.0001)
        assertEquals(20.0, SafeFormulaEvaluator.evaluate("(2 + 3) * 4"), 0.0001)
        assertEquals(8.0, SafeFormulaEvaluator.evaluate("2 ^ 3"), 0.0001)
        assertEquals(3.14, SafeFormulaEvaluator.evaluate("round(3.14159, 2)"), 0.0001)
        assertEquals(5.0, SafeFormulaEvaluator.evaluate("sqrt(9) + min(2, 5)"), 0.0001)
        assertEquals(
            4.0,
            SafeFormulaEvaluator.evaluate("(score - 50) / 10", numericVars = mapOf("score" to 90.0)),
            0.0001,
        )
        assertEquals(
            6.0,
            SafeFormulaEvaluator.evaluate(
                "days_until(target)",
                stringVars = mapOf("target" to "2027-01-01"),
                today = today,
            ),
            0.0001,
        )

        val bad = runCatching { SafeFormulaEvaluator.evaluate("1 / 0") }
        assertTrue(bad.isFailure)
        val unknownFn = runCatching { SafeFormulaEvaluator.evaluate("exec('rm')") }
        assertTrue(unknownFn.isFailure)
    }

    @Test
    fun `isSafeExternalUrl blocks local private and non-http schemes`() {
        assertTrue(isSafeExternalUrl("https://api.example.com/v1/item?q={{word}}"))
        assertTrue(isSafeExternalUrl("http://www5.zzu.edu.cn/student/"))
        assertFalse(isSafeExternalUrl("http://example.com/data"))
        assertFalse(isSafeExternalUrl("https://localhost:8080/secret"))
        assertFalse(isSafeExternalUrl("https://127.0.0.1/admin"))
        assertFalse(isSafeExternalUrl("https://192.168.1.1/status"))
        assertFalse(isSafeExternalUrl("https://169.254.169.254/latest/meta-data"))
        assertFalse(isSafeExternalUrl("file:///etc/passwd"))
    }

    @Test
    fun `extractJsonPath reads nested objects and array items`() {
        val elem = Json.parseToJsonElement("""{"data":{"items":[{"title":"郑大通知"},{"title":"第二条"}]}}""")
        assertEquals("郑大通知", extractJsonPath(elem, "data.items[0].title"))
        assertEquals("第二条", extractJsonPath(elem, "$.data.items[1].title"))
        assertEquals("", extractJsonPath(elem, "data.items[9].title"))
    }

    @Test
    fun `PluginCreatorPlugin creates persists dispatches reloads and deletes custom plugins`() = runBlocking {
        val tempDir = Files.createTempDirectory("zhizai_dyn_plugins_test").toFile()
        try {
            val registry = PluginRegistry()
            val repo = DynamicPluginRepository(tempDir)
            val creator = PluginCreatorPlugin(repo, registry)
            registry.register(creator)

            // 1. Create a formula plugin via PluginCreatorPlugin
            val createFormula = creator.execute(
                mapOf(
                    "action" to JsonPrimitive("create"),
                    "id" to JsonPrimitive("gpa_calc"),
                    "name" to JsonPrimitive("郑大绩点计算器"),
                    "description" to JsonPrimitive("根据百分制成绩计算单科绩点"),
                    "kind" to JsonPrimitive("FORMULA_CALC"),
                    "parametersJson" to JsonPrimitive("""[{"name":"score","type":"number","description":"成绩","required":true}]"""),
                    "formulaExpression" to JsonPrimitive("max(0, (score - 50) / 10)"),
                    "resultTemplate" to JsonPrimitive("成绩 {{score}} 对应绩点：{{result}}"),
                ),
            )
            assertTrue(createFormula.success)
            assertTrue(createFormula.uiPayload is CustomPluginSpec)
            assertNotNull(registry.getPlugin("custom_gpa_calc"))

            // 2. Immediately dispatch the newly hot-registered plugin
            val calcResult = registry.dispatchToolCall(
                "custom_gpa_calc",
                mapOf("score" to JsonPrimitive(88)),
            )
            assertTrue(calcResult.success)
            assertEquals("成绩 88 对应绩点：3.80", calcResult.textResult)

            // 3. Create a persistent note/check-in plugin
            val createNote = creator.execute(
                mapOf(
                    "action" to JsonPrimitive("create"),
                    "id" to JsonPrimitive("custom_study_log"),
                    "name" to JsonPrimitive("每日学习打卡"),
                    "description" to JsonPrimitive("记录每日学习打卡"),
                    "kind" to JsonPrimitive("LOCAL_NOTE_KV"),
                ),
            )
            assertTrue(createNote.success)
            val addRes = registry.dispatchToolCall(
                "custom_study_log",
                mapOf(
                    "action" to JsonPrimitive("add"),
                    "content" to JsonPrimitive("刷完两套高数真题"),
                ),
            )
            assertTrue(addRes.success)

            // 4. Reload into a brand-new repository & registry from disk
            val reloadedRegistry = PluginRegistry()
            val reloadedRepo = DynamicPluginRepository(tempDir)
            reloadedRepo.loadAllIntoRegistry(reloadedRegistry)
            assertNotNull(reloadedRegistry.getPlugin("custom_gpa_calc"))
            assertNotNull(reloadedRegistry.getPlugin("custom_study_log"))
            val listRes = reloadedRegistry.dispatchToolCall(
                "custom_study_log",
                mapOf("action" to JsonPrimitive("list")),
            )
            assertTrue(listRes.textResult.contains("刷完两套高数真题"))

            // 5. Delete via creator and confirm removed
            val delRes = creator.execute(
                mapOf(
                    "action" to JsonPrimitive("delete"),
                    "id" to JsonPrimitive("custom_gpa_calc"),
                ),
            )
            assertTrue(delRes.success)
            assertNull(registry.getPlugin("custom_gpa_calc"))
            assertFalse(repo.isCustomPlugin("custom_gpa_calc"))
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
