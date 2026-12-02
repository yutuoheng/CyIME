package com.kingzcheung.xime.network

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import com.kingzcheung.xime.BuildConfig

/** The offline edition stays offline even if a merged manifest accidentally grants INTERNET. */
object AppNetworkPolicy {
    fun isAllowed(context: Context): Boolean = isAllowed(
        offline = BuildConfig.BUILD_TYPE == "offline",
        hasInternetPermission = context.checkSelfPermission(Manifest.permission.INTERNET) ==
            PackageManager.PERMISSION_GRANTED,
    )

    internal fun isAllowed(offline: Boolean, hasInternetPermission: Boolean): Boolean =
        !offline && hasInternetPermission

    fun requireAllowed(context: Context) {
        if (!isAllowed(context)) throw NetworkDisabledException()
    }
}
