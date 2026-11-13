package com.zzu.zhizai.data.eas

import com.zzu.zhizai.domain.AcademicTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 通过本科教务 user-info 接口区分"令牌过期"与"研究生等非本科身份被拒"。
 */
object UndergradIdentityProbe {

    private const val URL = "https://jwxt.zzu.edu.cn/eams-door/api/v1/portal/home/user-info"
    private val json = Json { ignoreUnknownKeys = true }

    data class Result(
        val status: Int,
        val track: AcademicTrack,
        val identity: String?,
        val account: String?,
    )

    suspend fun probe(token: String, client: OkHttpClient): Result = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(URL)
            .header("Authorization", token)
            .get()
            .build()
        val (status, body) = try {
            client.newCall(request).execute().use { r -> r.code to r.body?.string().orEmpty() }
        } catch (_: Throwable) {
            0 to ""
        }
        val identity = extract(body, listOf("identity", "defaultIdentity"))
        val account = extract(body, listOf("account"))
        Result(
            status = status,
            track = AcademicTrack.fromUndergradProbe(status, identity, account),
            identity = identity,
            account = account,
        )
    }

    private fun extract(body: String, keys: List<String>): String? = runCatching {
        val root = json.parseToJsonElement(body)
        var found: String? = null
        fun walk(e: JsonElement) {
            when (e) {
                is JsonObject -> e.forEach { (k, v) ->
                    if (k in keys && v is JsonPrimitive) found = found ?: v.content
                    walk(v)
                }
                is JsonArray -> e.forEach { walk(it) }
                else -> Unit
            }
        }
        walk(root)
        found
    }.getOrNull()
}
