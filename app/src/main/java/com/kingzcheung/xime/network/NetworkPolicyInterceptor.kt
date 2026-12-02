package com.kingzcheung.xime.network

import java.io.IOException
import okhttp3.Interceptor
import okhttp3.Response

/** A policy refusal is permanent for this operation, so callers must not try another mirror. */
class NetworkDisabledException(cause: SecurityException? = null) :
    IOException("当前版本未启用网络功能或缺少联网权限", cause)

/**
 * Install with addInterceptor, not addNetworkInterceptor: DNS and connection setup happen before
 * network interceptors. OkHttp may report a non-IOException to onFailure and then rethrow it on its
 * dispatcher thread; translate permission failures while they are still inside the request chain.
 */
class NetworkPolicyInterceptor(private val networkAllowed: () -> Boolean) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        try {
            if (!networkAllowed()) throw NetworkDisabledException()
            return chain.proceed(chain.request())
        } catch (error: SecurityException) {
            throw NetworkDisabledException(error)
        }
    }
}
