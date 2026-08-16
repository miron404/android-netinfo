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

    /** Coalesces the burst of callbacks Android fires while a link is coming up. */
    private fun scheduleRefresh() {
        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch {
            delay(400)
            refresh()
        }
    }

    fun refresh() {
        viewModelScope.launch {
            _refreshing.value = true
            val captured = withContext(Dispatchers.IO) { repository.capture() }
            // A SIM that has gone away must not leave the UI filtered to nothing.
            if (_simFilter.value != null && captured.sims.none { it.subscriptionId == _simFilter.value }) {
                _simFilter.value = null
            }
            _snapshot.value = captured
            _refreshing.value = false
        }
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
}
