package dev.ipv6info.netinfo.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.ipv6info.netinfo.data.AddressEntry
import dev.ipv6info.netinfo.ip.AddressFlags
import dev.ipv6info.netinfo.ip.Confidence
import dev.ipv6info.netinfo.ip.Stability

/** One address, summarised: the text, what kind of address it is, and whether it will last. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddressCard(
    entry: AddressEntry,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val analysis = entry.analysis
    Card(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
    ) {
        Column(Modifier.padding(start = 14.dp, end = 6.dp, top = 14.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val full = "${entry.text}/${entry.prefixLength}" +
                if (entry.scopeId != 0) "%${entry.scopeId}" else ""
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = full,
                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace),
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                CopyButton(entry.text, "address", size = 30.dp)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Badge(classLabel(analysis.addressClass), colorFor(analysis.addressClass))
                if (entry.isV6 && analysis.stability != Stability.NOT_APPLICABLE) {
                    Badge(
                        stabilityLabel(analysis.stability) +
                            when (analysis.stabilityConfidence) {
                                Confidence.AUTHORITATIVE -> ""
                                Confidence.LIKELY -> " ?"
                                Confidence.GUESS -> " ??"
                            },
                        colorFor(analysis.stability),
                    )
                }
                entry.flags?.let { f ->
                    if (f and AddressFlags.DEPRECATED != 0) Badge("DEPRECATED", LocalWarn())
                    if (f and AddressFlags.TENTATIVE != 0) Badge("TENTATIVE", LocalWarn())
                    if (f and AddressFlags.DADFAILED != 0) Badge("DAD FAILED", LocalBad())
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Text(
                    analysis.allocation.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    analysis.allocation.prefix,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun LocalWarn() = dev.ipv6info.netinfo.ui.theme.LocalStatusColors.current.warn

@Composable
private fun LocalBad() = dev.ipv6info.netinfo.ui.theme.LocalStatusColors.current.bad
