package com.shyan.dreamin.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/** True when the phone has no Wi-Fi, mobile data or other way to the internet. */
fun Context.isOffline(): Boolean {
    val manager = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
    val network = manager.activeNetwork ?: return true
    val abilities = manager.getNetworkCapabilities(network) ?: return true
    return !abilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}

/** True on a connection that may cost money, which is mobile data or a phone's hotspot. */
fun Context.isOnMeteredNetwork(): Boolean =
    (getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager)?.isActiveNetworkMetered ?: false
