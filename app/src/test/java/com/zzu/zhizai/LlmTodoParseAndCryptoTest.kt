package com.zzu.zhizai

import com.zzu.zhizai.core.agent.LlmClient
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
}
