package com.zzu.zhizai.data.auth

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.util.UUID

/**
 * 加密凭据与安全配置存储（EncryptedSharedPreferences: secure_prefs）。
 *
 * 合规底线：只存令牌，绝不持久化明文密码；不进系统云备份（见 backup_rules.xml）。
 */
class TokenStore(context: Context) {

    private val prefs: SharedPreferences by lazy {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            FILE_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    var casUserToken: String?
        get() = prefs.getString(KEY_CAS_USER, null)
        set(value) = prefs.edit().putString(KEY_CAS_USER, value).apply()

    var casRefreshToken: String?
        get() = prefs.getString(KEY_CAS_REFRESH, null)
        set(value) = prefs.edit().putString(KEY_CAS_REFRESH, value).apply()

    var ecardAccessToken: String?
        get() = prefs.getString(KEY_ECARD_ACCESS, null)
        set(value) = prefs.edit().putString(KEY_ECARD_ACCESS, value).apply()

    var ecardRefreshToken: String?
        get() = prefs.getString(KEY_ECARD_REFRESH, null)
        set(value) = prefs.edit().putString(KEY_ECARD_REFRESH, value).apply()

    var ecardTokenAt: Long
        get() = prefs.getLong(KEY_ECARD_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_ECARD_AT, value).apply()

    var lastLoginAt: Long
        get() = prefs.getLong(KEY_LAST_LOGIN, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_LOGIN, value).apply()

    var loggedInAccount: String?
        get() = prefs.getString(KEY_LOGGED_IN_ACCOUNT, null)
        set(value) = prefs.edit().putString(KEY_LOGGED_IN_ACCOUNT, value).apply()

    /** 每台设备首次安装生成的稳定 UUID，用作 CAS 登录 deviceId */
    val deviceId: String
        get() {
            val existing = prefs.getString(KEY_DEVICE_ID, null)
            if (!existing.isNullOrBlank()) return existing
            val generated = UUID.randomUUID().toString()
            prefs.edit().putString(KEY_DEVICE_ID, generated).apply()
            return generated
        }

    /** 用户自行填写的大模型 API Key，同样加密落盘 */
    var llmApiKey: String
        get() = prefs.getString(KEY_LLM_API_KEY, null).orEmpty()
        set(value) = prefs.edit().putString(KEY_LLM_API_KEY, value.trim()).apply()

    /** 滴答清单 / TickTick Access Token（或个人 API 口令），硬件加密存储 */
    var didaAccessToken: String
        get() = prefs.getString(KEY_DIDA_ACCESS_TOKEN, null).orEmpty()
        set(value) = prefs.edit().putString(KEY_DIDA_ACCESS_TOKEN, value.trim()).apply()

    /** 滴答清单 OAuth2 Client Secret（仅 OAuth 授权登录模式使用） */
    var didaClientSecret: String
        get() = prefs.getString(KEY_DIDA_CLIENT_SECRET, null).orEmpty()
        set(value) = prefs.edit().putString(KEY_DIDA_CLIENT_SECRET, value.trim()).apply()

    /** 仅退出校园统一认证登录，保留大模型配置与设备 ID */
    fun clearCampusTokens() {
        prefs.edit()
            .remove(KEY_CAS_USER)
            .remove(KEY_CAS_REFRESH)
            .remove(KEY_ECARD_ACCESS)
            .remove(KEY_ECARD_REFRESH)
            .remove(KEY_ECARD_AT)
            .remove(KEY_LAST_LOGIN)
            .remove(KEY_LOGGED_IN_ACCOUNT)
            .apply()
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val FILE_NAME = "secure_prefs"
        private const val KEY_CAS_USER = "cas_user_token"
        private const val KEY_CAS_REFRESH = "cas_refresh_token"
        private const val KEY_ECARD_ACCESS = "ecard_access_token"
        private const val KEY_ECARD_REFRESH = "ecard_refresh_token"
        private const val KEY_ECARD_AT = "ecard_token_at"
        private const val KEY_LAST_LOGIN = "last_login_at"
        private const val KEY_LOGGED_IN_ACCOUNT = "logged_in_account"
        private const val KEY_DEVICE_ID = "device_uuid"
        private const val KEY_LLM_API_KEY = "llm_api_key"
        private const val KEY_DIDA_ACCESS_TOKEN = "dida_access_token"
        private const val KEY_DIDA_CLIENT_SECRET = "dida_client_secret"
    }
}
