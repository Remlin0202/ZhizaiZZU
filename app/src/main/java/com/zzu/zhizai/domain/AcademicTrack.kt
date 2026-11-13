package com.zzu.zhizai.domain

/**
 * 学籍层次 —— 决定本科教务是否接受当前 CAS 令牌。
 */
enum class AcademicTrack {
    UNDERGRAD,
    NOT_UNDERGRAD,
    UNKNOWN,
    ;

    companion object {
        fun fromUndergradProbe(httpStatus: Int, identity: String? = null, account: String? = null): AcademicTrack = when {
            httpStatus in 200..299 -> UNDERGRAD
            httpStatus == 401 || httpStatus == 403 -> NOT_UNDERGRAD
            else -> UNKNOWN
        }
    }
}
