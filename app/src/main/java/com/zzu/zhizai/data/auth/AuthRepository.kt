package com.zzu.zhizai.data.auth

import com.zzu.zhizai.core.AppError
import com.zzu.zhizai.core.crypto.Crypto
import com.zzu.zhizai.data.ecard.EcardClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 校园统一身份认证与一卡通二级令牌管理中枢。
 */
class AuthRepository(
    private val store: TokenStore,
    private val cas: CasClient,
    private val ecard: EcardClient,
) {

    sealed interface LoginStep {
        data class Success(val account: String) : LoginStep
        data class NeedSms(val challenge: CasClient.MfaChallenge) : LoginStep
    }

    data class TokenStatus(
        val loggedIn: Boolean,
        val casExpiresAt: Long?,
        val lastLoginAt: Long,
        val ecardTokenAt: Long,
        val account: String?,
    )

    private val _statusFlow = MutableStateFlow(computeStatus())
    val statusFlow: StateFlow<TokenStatus> = _statusFlow.asStateFlow()

    fun currentCasToken(): String? {
        val token = store.casUserToken ?: return null
        val expiresAt = Crypto.jwtExpiresAtMillis(token) ?: return null
        val remaining = expiresAt - System.currentTimeMillis()
        return if (remaining > CasClient.TOKEN_SAFETY_WINDOW_MS) token else null
    }

    fun isLoggedIn(): Boolean = currentCasToken() != null

    fun casTokenExpiresAt(): Long? = store.casUserToken?.let { Crypto.jwtExpiresAtMillis(it) }

    fun requireCasToken(): String = currentCasToken() ?: throw AppError.ReLoginRequired()

    fun currentStatus(): TokenStatus = computeStatus()

    suspend fun beginLogin(account: String, password: String): LoginStep {
        val cleanAccount = account.trim()
        val detect = cas.detectMfa(cleanAccount, password)
        val challenge = detect.challenge
        if (challenge != null) {
            cas.sendSmsCode(challenge)
            return LoginStep.NeedSms(challenge)
        }
        return persist(cas.login(cleanAccount, password, mfaState = detect.state), cleanAccount)
    }

    suspend fun resendSmsCode(challenge: CasClient.MfaChallenge) {
        cas.sendSmsCode(challenge)
    }

    suspend fun submitSmsCode(
        account: String,
        password: String,
        challenge: CasClient.MfaChallenge,
        code: String,
    ): LoginStep.Success {
        val cleanAccount = account.trim()
        cas.verifySmsCode(challenge, code)
        val result = cas.login(cleanAccount, password, mfaState = challenge.state)
        return persist(result, cleanAccount)
    }

    private fun persist(result: CasClient.LoginResult, account: String): LoginStep.Success {
        store.casUserToken = result.userToken
        store.casRefreshToken = result.refreshToken
        store.lastLoginAt = System.currentTimeMillis()
        store.loggedInAccount = account
        store.ecardAccessToken = null
        store.ecardRefreshToken = null
        store.ecardTokenAt = 0L
        _statusFlow.value = computeStatus()
        return LoginStep.Success(account)
    }

    fun logout() {
        store.clearCampusTokens()
        _statusFlow.value = computeStatus()
    }

    /**
     * 获取有效的一卡通 accessToken（40 分钟内复用缓存，超时则用 CAS userToken 重新换取）。
     */
    suspend fun requireEcardAccessToken(): String {
        val cached = store.ecardAccessToken
        val age = System.currentTimeMillis() - store.ecardTokenAt
        if (!cached.isNullOrEmpty() && age in 0 until EcardClient.TOKEN_TTL_MS) return cached

        val userToken = requireCasToken()
        val tid = ecard.fetchTid(userToken)
        val tokens = ecard.fetchTokens(tid)
        val now = System.currentTimeMillis()
        store.ecardAccessToken = tokens.accessToken
        store.ecardRefreshToken = tokens.refreshToken
        store.ecardTokenAt = now
        _statusFlow.value = computeStatus()
        return tokens.accessToken
    }

    private fun computeStatus(): TokenStatus = TokenStatus(
        loggedIn = isLoggedIn(),
        casExpiresAt = casTokenExpiresAt(),
        lastLoginAt = store.lastLoginAt,
        ecardTokenAt = store.ecardTokenAt,
        account = store.loggedInAccount,
    )
}
