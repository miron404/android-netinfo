package dev.ipv6info.netinfo.ui

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.ipv6info.netinfo.data.Diagnostics
import dev.ipv6info.netinfo.data.Level
import dev.ipv6info.netinfo.data.NetworkRepository
import dev.ipv6info.netinfo.data.ProbeResult
import dev.ipv6info.netinfo.data.Snapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ProbeSlot(val running: Boolean = false, val result: ProbeResult? = null)

data class ToolsState(
    val allowExternal: Boolean = false,
    val host: String = "ipv6.google.com",
    val probes: Map<String, ProbeSlot> = emptyMap(),
)

class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val repository = NetworkRepository(app)
    private val diagnostics = Diagnostics(app)
    private val connectivity = ContextCompat.getSystemService(app, ConnectivityManager::class.java)

    private val _snapshot = MutableStateFlow<Snapshot?>(null)
    val snapshot: StateFlow<Snapshot?> = _snapshot.asStateFlow()

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    private val _tools = MutableStateFlow(ToolsState())
    val tools: StateFlow<ToolsState> = _tools.asStateFlow()

    /** Subscription id to narrow the view to, or null for every SIM at once. */
    private val _simFilter = MutableStateFlow<Int?>(null)
    val simFilter: StateFlow<Int?> = _simFilter.asStateFlow()

    fun setSimFilter(subscriptionId: Int?) {
        _simFilter.value = subscriptionId
    }

    private var refreshJob: Job? = null

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = scheduleRefresh()
        override fun onLost(network: Network) = scheduleRefresh()
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = scheduleRefresh()
        override fun onLinkPropertiesChanged(network: Network, lp: android.net.LinkProperties) = scheduleRefresh()
    }

    init {
        refresh()
        runCatching {
            connectivity?.registerNetworkCallback(
                NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build(),
                callback,
            )
        }
    }

    override fun onCleared() {
        runCatching { connectivity?.unregisterNetworkCallback(callback) }
        super.onCleared()
    }

    /**
     * Coalesces the burst of callbacks Android fires while a link is coming up. A VPN in
     * particular rewrites its route table repeatedly, and re-capturing on each of those
     * would rebuild the whole UI mid-scroll.
     */
    private fun scheduleRefresh() {
        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch {
            delay(REFRESH_DEBOUNCE_MS)
            refresh()
        }
    }

    /** Set while a capture is running and another request arrived; drives one more pass. */
    private var recapture = false

    fun refresh() {
        // A capture does real I/O, and onResume, the permission callback and the network
        // callback can all land at once. Coalesce instead of piling up or dropping requests.
        if (_refreshing.value) {
            recapture = true
            return
        }
        viewModelScope.launch {
            _refreshing.value = true
            do {
                recapture = false
                val captured = withContext(Dispatchers.IO) { repository.capture() }
                _simFilter.value = resolveSimFilter(_simFilter.value, captured)
                _snapshot.value = captured
            } while (recapture)
            _refreshing.value = false
        }
    }

    /**
     * There is no "all SIMs" view, so a subscription must always be selected once one is
     * known. Keep the current choice when it still exists, otherwise fall back to the SIM
     * carrying mobile data.
     */
    private fun resolveSimFilter(current: Int?, snapshot: Snapshot): Int? {
        val sims = snapshot.sims
        if (sims.isEmpty()) return null
        if (current != null && sims.any { it.subscriptionId == current }) return current
        return snapshot.telephony?.defaultDataSubscriptionId
            ?.takeIf { id -> sims.any { it.subscriptionId == id } }
            ?: sims.first().subscriptionId
    }

    // ---- tools ---------------------------------------------------------------------------

    fun setAllowExternal(allow: Boolean) = _tools.update { it.copy(allowExternal = allow) }

    fun setHost(host: String) = _tools.update { it.copy(host = host) }

    fun runProbe(key: String, block: suspend Diagnostics.() -> ProbeResult) {
        if (_tools.value.probes[key]?.running == true) return
        _tools.update { it.copy(probes = it.probes + (key to ProbeSlot(running = true))) }
        viewModelScope.launch {
            val result = runCatching { diagnostics.block() }.getOrElse {
                ProbeResult(key, it.message ?: it::class.java.simpleName, Level.ERROR)
            }
            _tools.update { state -> state.copy(probes = state.probes + (key to ProbeSlot(false, result))) }
        }
    }

    fun clearProbe(key: String) = _tools.update { it.copy(probes = it.probes - key) }

    private companion object {
        const val REFRESH_DEBOUNCE_MS = 750L
    }
}
