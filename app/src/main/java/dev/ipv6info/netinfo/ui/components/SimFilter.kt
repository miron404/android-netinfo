package dev.ipv6info.netinfo.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ipv6info.netinfo.data.SimInfo

/**
 * Shown only on multi-SIM devices. Each SIM keeps its own set of PDNs — often an IMS bearer
 * on the SIM that is *not* carrying data — so without a filter the two sets look like one
 * confusing pile of addresses.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SimFilterRow(
    sims: List<SimInfo>,
    selected: Int?,
    onSelect: (Int?) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (sims.size < 2) return
    FlowRow(
        modifier = modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        FilterChip(
            selected = selected == null,
            onClick = { onSelect(null) },
            label = { Text("All") },
        )
        for (sim in sims) {
            FilterChip(
                selected = selected == sim.subscriptionId,
                onClick = { onSelect(sim.subscriptionId) },
                label = {
                    Text(sim.label + if (sim.isDefaultData) " · data" else "")
                },
            )
        }
    }
    Text(
        "Wi-Fi and other non-cellular networks are never hidden by this filter.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp),
    )
}
