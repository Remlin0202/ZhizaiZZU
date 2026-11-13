package com.zzu.zhizai.core.crypto

import java.security.KeyFactory
import java.security.interfaces.RSAPublicKey
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher

/**
 * 郑州大学 CAS 统一认证密码学工具
 * - 固定采用 RSA/ECB/PKCS1Padding + Base64 + `__RSA__` 前缀
 * - 使用 java.util.Base64 (minSdk 31 原生支持且可直接运行 JVM 单元测试)
 */
object Crypto {

    private const val RSA_PREFIX = "__RSA__"
    private const val TRANSFORMATION = "RSA/ECB/PKCS1Padding"

    /** 解析 CAS 下发的 PEM 公钥 */
    fun parseRsaPublicKey(pem: ByteArray): RSAPublicKey {
        val text = String(pem, Charsets.UTF_8)
        val base64 = text
            .replace("-----BEGIN PUBLIC KEY-----", "")
            .replace("-----END PUBLIC KEY-----", "")
            .replace("-----BEGIN RSA PUBLIC KEY-----", "")
            .replace("-----END RSA PUBLIC KEY-----", "")
            .replace(Regex("\\s"), "")
        val der = Base64.getDecoder().decode(base64)
        val spec = X509EncodedKeySpec(der)
        return KeyFactory.getInstance("RSA").generatePublic(spec) as RSAPublicKey
    }

    /** RSA 加密并附带 `__RSA__` 前缀 */
    fun encryptAndEncode(plain: String, publicKey: RSAPublicKey): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, publicKey)
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return RSA_PREFIX + Base64.getEncoder().encodeToString(encrypted)
    }

    /** 从 JWT 中提取 exp 过期时间戳（毫秒），仅用于端侧判断是否提前刷新 */
    fun jwtExpiresAtMillis(jwt: String): Long? {
        return try {
            val parts = jwt.split('.')
            if (parts.size < 2) return null
            val decoder = Base64.getUrlDecoder()
            val payload = String(decoder.decode(parts[1]), Charsets.UTF_8)
            val match = Regex("\"exp\"\\s*:\\s*(\\d+)").find(payload) ?: return null
            match.groupValues[1].toLong() * 1000L
        } catch (_: Exception) {
            null
        }
    }
}
