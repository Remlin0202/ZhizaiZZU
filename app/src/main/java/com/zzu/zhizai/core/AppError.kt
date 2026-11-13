package com.zzu.zhizai.core

/**
 * 统一的校园接口异常类型
 */
sealed class AppError(message: String, cause: Throwable? = null) : Exception(message, cause) {

    /** 需要用户重新登录（令牌失效或未登录） */
    class ReLoginRequired(message: String = "校园账号尚未登录或登录已过期，请先登录统一身份认证") : AppError(message)

    /** 网络不可达 / 超时 */
    class Network(message: String, cause: Throwable? = null) : AppError(message)

    /** 接口返回结构异常 */
    class Parse(message: String, cause: Throwable? = null) : AppError(message)

    /** 服务端明确返回业务错误 */
    class Server(val code: Int, message: String) : AppError(message)

    /** 学号或密码错误 */
    class BadCredentials(message: String = "学号或密码错误") : AppError(message)

    /** 零信任安全网关（nox.zzu.edu.cn）要求先在浏览器完成一次认证 */
    class ZeroTrustAuthRequired(message: String) : AppError(message)
}
