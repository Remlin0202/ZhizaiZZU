package com.zzu.zhizai.core.net

import android.util.Log
import com.zzu.zhizai.BuildConfig
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * 校园系统专用 OkHttpClient 工厂
 * 每个子系统独立实例 + 最小请求间隔限流 + 禁止自动重定向（便于提取一卡通 tid 与检测零信任网关 302）
 */
object HttpClients {

    private const val UA_DEFAULT = "okhttp/3.12.1"

    private class HeaderInterceptor : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            val builder = request.newBuilder()
            if (request.header("User-Agent") == null) {
                builder.header("User-Agent", UA_DEFAULT)
            }
            if (request.header("Accept") == null) {
                builder.header("Accept", "application/json, text/plain, */*")
            }
            return chain.proceed(builder.build())
        }
    }

    private class RateLimitInterceptor(private val minIntervalMs: Long) : Interceptor {
        private val lastCallAt = ConcurrentHashMap<String, Long>()

        override fun intercept(chain: Interceptor.Chain): Response {
            val host = chain.request().url.host
            synchronized(lastCallAt) {
                val now = System.currentTimeMillis()
                val last = lastCallAt[host] ?: 0L
                val wait = minIntervalMs - (now - last)
                if (wait > 0) Thread.sleep(wait)
                lastCallAt[host] = System.currentTimeMillis()
            }
            return chain.proceed(chain.request())
        }
    }

    private class SafeLogInterceptor : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            val response = try {
                chain.proceed(request)
            } catch (e: Exception) {
                Log.w("ZhizaiNet", "${request.method} ${request.url.encodedPath} failed: ${e.javaClass.simpleName}")
                throw e
            }
            Log.d("ZhizaiNet", "${request.method} ${request.url.encodedPath} -> ${response.code}")
            return response
        }
    }

    private fun builder(minIntervalMs: Long = 300L) = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .addInterceptor(HeaderInterceptor())
        .addInterceptor(RateLimitInterceptor(minIntervalMs))
        .apply { if (BuildConfig.DEBUG) addInterceptor(SafeLogInterceptor()) }

    val cas: OkHttpClient by lazy {
        builder().followRedirects(false).build()
    }

    val eas: OkHttpClient by lazy {
        builder().followRedirects(false).build()
    }

    val ecard: OkHttpClient by lazy {
        builder().followRedirects(false).build()
    }

    /** 公开官网新闻资讯抓取客户端（允许自动跟随重定向，150ms 节流） */
    val web: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
            .addInterceptor { chain ->
                val req = chain.request().newBuilder()
                    .header(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120.0.0.0 Mobile Safari/537.36",
                    )
                    .build()
                chain.proceed(req)
            }
            .addInterceptor(RateLimitInterceptor(150L))
            .apply { if (BuildConfig.DEBUG) addInterceptor(SafeLogInterceptor()) }
            .build()
    }
}
