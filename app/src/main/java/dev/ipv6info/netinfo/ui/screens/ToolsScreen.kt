package dev.ipv6info.netinfo.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.ipv6info.netinfo.data.Diagnostics
import dev.ipv6info.netinfo.data.ProbeResult
import dev.ipv6info.netinfo.ui.ToolsState
import dev.ipv6info.netinfo.ui.components.Badge
import dev.ipv6info.netinfo.ui.components.SectionCard
import dev.ipv6info.netinfo.ui.components.colorFor

@Composable
fun ToolsScreen(
    state: ToolsState,
    contentPadding: PaddingValues,
    onHostChange: (String) -> Unit,
    onAllowExternal: (Boolean) -> Unit,
    onRun: (String, suspend Diagnostics.() -> ProbeResult) -> Unit,
) {
    LazyColumn(
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(horizontal = 16.dp),
    ) {
        item {
            Text(
                "These probes send packets. Nothing here runs until you press a button.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        item {
            ProbeCard(
                title = "Source address selection",
                description = "Asks the kernel which local address it would use for each destination, " +
                    "by connecting an unbound UDP socket. No packet leaves the device.",
                slotKey = "source",
                state = state,
                onRun = onRun,
                probe = { sourceAddressSelection() },
            )
        }

        item {
            ProbeCard(
                title = "NAT64 / DNS64 discovery",
                description = "Resolves ipv4only.arpa (RFC 7050). A synthesised AAAA answer proves DNS64 " +
                    "is in the path and reveals the NAT64 prefix.",
                slotKey = "nat64",
                state = state,
                onRun = onRun,
                probe = { detectNat64() },
            )
        }

        item {
            SectionCard("Dual-stack reachability", subtitle = "resolve, then connect on both families") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = state.host,
                        onValueChange = onHostChange,
                        label = { Text("Host") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val host = state.host.trim()
                    RunRow(
                        slotKey = "dual",
                        state = state,
                        enabled = host.isNotEmpty(),
                        onRun = { onRun("dual") { dualStackCheck(host) } },
                    )
                    ResultBlock(state, "dual")
                }
            }
        }

        item {
            SectionCard(
                "External address",
                subtitle = "leaves your network — off by default",
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = state.allowExternal, onCheckedChange = onAllowExternal)
                        Text(
                            "  Allow contacting api.ipify.org to learn the address the Internet sees. " +
                                "This tells a third party your IP.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    for ((url, label) in Diagnostics.EXTERNAL_ENDPOINTS) {
                        val key = "ext-$url"
                        Column {
                            Text(label, style = MaterialTheme.typography.titleSmall)
                            RunRow(
                                slotKey = key,
                                state = state,
                                enabled = state.allowExternal,
                                onRun = { onRun(key) { externalAddress(url) } },
                            )
                            ResultBlock(state, key)
                        }
                    }
                }
            }
        }

        item { Text("", modifier = Modifier.padding(bottom = 16.dp)) }
    }
}

@Composable
private fun ProbeCard(
    title: String,
    description: String,
    slotKey: String,
    state: ToolsState,
    onRun: (String, suspend Diagnostics.() -> ProbeResult) -> Unit,
    probe: suspend Diagnostics.() -> ProbeResult,
) {
    SectionCard(title) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            RunRow(slotKey, state, enabled = true, onRun = { onRun(slotKey, probe) })
            ResultBlock(state, slotKey)
        }
    }
}

@Composable
private fun RunRow(slotKey: String, state: ToolsState, enabled: Boolean, onRun: () -> Unit) {
    val slot = state.probes[slotKey]
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(onClick = onRun, enabled = enabled && slot?.running != true) {
            Text(if (slot?.result == null) "Run" else "Run again")
        }
        if (slot?.running == true) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        }
    }
}

@Composable
private fun ResultBlock(state: ToolsState, slotKey: String) {
    val result = state.probes[slotKey]?.result ?: return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Badge(result.level.name, colorFor(result.level))
            Text(result.title, style = MaterialTheme.typography.titleSmall)
        }
        Text(result.summary, style = MaterialTheme.typography.bodySmall)
        for (line in result.lines) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    line.label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(0.9f),
                )
                Text(
                    line.value,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = colorFor(line.level),
                    modifier = Modifier.weight(1.1f),
                )
            }
        }
    }
}
