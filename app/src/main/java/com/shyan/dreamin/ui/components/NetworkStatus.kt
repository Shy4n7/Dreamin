package com.shyan.dreamin.ui.components

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

/** True when the default network can reach the internet. */
fun Context.isOnlineNow(): Boolean {
    val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
    return try {
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    } catch (_: SecurityException) {
        true // Without the permission we can't tell, so don't claim to be offline.
    }
}

/**
 * Whether the app is online. Going offline is reported after [offlineDelayMs], so a quick
 * switch between Wi-Fi and mobile data doesn't flash the offline bar; coming back is immediate.
 */
@Composable
fun rememberIsOnline(offlineDelayMs: Long = 2_000L): State<Boolean> {
    val context = LocalContext.current.applicationContext
    return produceState(initialValue = true, context) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return@produceState
        callbackFlow {
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { trySend(context.isOnlineNow()) }
                override fun onLost(network: Network) { trySend(context.isOnlineNow()) }
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    trySend(context.isOnlineNow())
                }
            }
            trySend(context.isOnlineNow())
            val registered = try {
                cm.registerDefaultNetworkCallback(callback); true
            } catch (_: Exception) { false }
            awaitClose { if (registered) runCatching { cm.unregisterNetworkCallback(callback) } }
        }.distinctUntilChanged().collectLatest { online ->
            if (!online) delay(offlineDelayMs)
            value = online
        }
    }
}
