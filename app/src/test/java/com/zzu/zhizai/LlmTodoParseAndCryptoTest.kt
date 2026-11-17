package com.zzu.zhizai

import com.zzu.zhizai.core.agent.LlmClient
import com.zzu.zhizai.core.agent.LlmProtocol
import com.zzu.zhizai.core.agent.LlmProviderCatalog
import com.zzu.zhizai.core.crypto.Crypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPublicKey
import java.util.Base64
import javax.crypto.Cipher

class LlmTodoParseAndCryptoTest {

    @Test
    fun `parses fenced json todo draft from multimodal response`() {
        val raw = """
            ```json
            {
              "title": "提交操作系统实验报告",
              "deadlineText": "周日 22:00",
              "category": "课程作业",
              "content": "PDF命名学号-姓名提交至学习通"
            }
            ```
        """.trimIndent()

        val draft = LlmClient.parseTodoDraftFromResponse(raw)
        assertNotNull(draft)
        assertEquals("提交操作系统实验报告", draft!!.title)
        assertEquals("周日 22:00", draft.deadlineText)
        assertEquals("课程作业", draft.category)
        assertEquals("PDF命名学号-姓名提交至学习通", draft.content)

        assertNull(LlmClient.parseTodoDraftFromResponse("不是有效的JSON输出"))
    }

    @Test
    fun `crypto rsa roundtrip and jwt exp extraction`() {
        val gen = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }
        val kp = gen.generateKeyPair()
        val pem = ("-----BEGIN PUBLIC KEY-----\n" +
            Base64.getEncoder().encodeToString(kp.public.encoded) +
            "\n-----END PUBLIC KEY-----").toByteArray(Charsets.UTF_8)

        val parsedKey: RSAPublicKey = Crypto.parseRsaPublicKey(pem)
        val encrypted = Crypto.encryptAndEncode("zzu_secret_123", parsedKey)
        assertTrue(encrypted.startsWith("__RSA__"))

        val cipherBytes = Base64.getDecoder().decode(encrypted.removePrefix("__RSA__"))
        val dec = Cipher.getInstance("RSA/ECB/PKCS1Padding").apply {
            init(Cipher.DECRYPT_MODE, kp.private)
        }.doFinal(cipherBytes)
        assertEquals("zzu_secret_123", String(dec, Charsets.UTF_8))

        val payloadB64 = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("""{"sub":"20240101","exp":1800000000}""".toByteArray(Charsets.UTF_8))
        val fakeJwt = "eyJhbGciOiJSUzI1NiJ9.$payloadB64.sig"
        assertEquals(1800000000L * 1000L, Crypto.jwtExpiresAtMillis(fakeJwt))
    }

    @Test
    fun `provider catalog defaults to deepseek and avoids legacy 4o mini`() {
        val defaultProvider = LlmProviderCatalog.defaultProvider()
        assertEquals("deepseek", defaultProvider.id)
        assertEquals("deepseek-chat", defaultProvider.defaultModel)
        assertTrue(defaultProvider.recommendedModels.contains("deepseek-reasoner"))

        val openai = LlmProviderCatalog.findById("openai")
        assertNotNull(openai)
        assertTrue(openai!!.recommendedModels.contains("gpt-5-mini"))
        assertTrue(openai.recommendedModels.none { it.contains("4o-mini") })

        assertEquals(LlmProtocol.ANTHROPIC_MESSAGES, LlmProtocol.fromId("anthropic-messages"))
        assertEquals(LlmProtocol.GOOGLE_GEMINI, LlmProtocol.fromId("google-gemini"))
        assertEquals(LlmProtocol.OPENAI_CHAT, LlmProtocol.fromId("unknown"))
    }

    @Test
    fun `parses models list across openai anthropic and gemini protocols`() {
        val openAiJson = """{"object":"list","data":[{"id":"deepseek-chat"},{"id":"deepseek-reasoner"},{"id":"deepseek-chat"}]}"""
        assertEquals(
            listOf("deepseek-chat", "deepseek-reasoner"),
            LlmClient.parseModelsResponse(openAiJson, LlmProtocol.OPENAI_CHAT),
        )

        val anthropicJson = """{"data":[{"id":"claude-sonnet-4-5"},{"id":"claude-haiku-4-5"}]}"""
        assertEquals(
            listOf("claude-sonnet-4-5", "claude-haiku-4-5"),
            LlmClient.parseModelsResponse(anthropicJson, LlmProtocol.ANTHROPIC_MESSAGES),
        )

        val geminiJson = """
            {"models":[
              {"name":"models/gemini-2.5-flash","supportedGenerationMethods":["generateContent"]},
              {"name":"models/embedding-001","supportedGenerationMethods":["embedContent"]}
            ]}
        """.trimIndent()
        assertEquals(
            listOf("gemini-2.5-flash"),
            LlmClient.parseModelsResponse(geminiJson, LlmProtocol.GOOGLE_GEMINI),
        )
    }
}
