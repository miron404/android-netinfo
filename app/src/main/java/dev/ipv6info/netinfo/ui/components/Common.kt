package dev.ipv6info.netinfo.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.ipv6info.netinfo.R
import dev.ipv6info.netinfo.data.Level
import dev.ipv6info.netinfo.ip.AddressClass
import dev.ipv6info.netinfo.ip.Severity
import dev.ipv6info.netinfo.ip.Stability
import dev.ipv6info.netinfo.ui.theme.LocalStatusColors

/** Small icon button that puts [text] on the clipboard. */
@Composable
fun CopyButton(text: String, label: String = "value", size: Dp = 32.dp) {
    val context = LocalContext.current
    IconButton(
        onClick = { copyToClipboard(context, label, text) },
        modifier = Modifier.size(size),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_copy),
            contentDescription = "Copy $label",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(size * 0.55f),
        )
    }
}

@Composable
fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    /** When set, the header gets a button that copies the whole section. */
    copyText: String? = null,
    trailing: @Composable (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    if (subtitle != null) {
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                trailing?.invoke()
                if (copyText != null) CopyButton(copyText, title)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            content()
        }
    }
}

/** Label on the left, value on the right, monospace when it holds an address. */
@Composable
fun InfoRow(
    label: String,
    value: String?,
    mono: Boolean = false,
    valueColor: Color? = null,
    /** Adds a copy button; defaults on for monospace values, which are addresses. */
    copyable: Boolean = mono,
) {
    if (value == null) return
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            modifier = Modifier.width(112.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            value,
            modifier = Modifier.weight(1f),
            style = if (mono) {
                MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
            } else {
                MaterialTheme.typography.bodyMedium
            },
            color = valueColor ?: MaterialTheme.colorScheme.onSurface,
        )
        if (copyable && value.isNotBlank() && value != "—") {
            CopyButton(value, label, size = 28.dp)
        }
    }
}

@Composable
fun Badge(text: String, color: Color, modifier: Modifier = Modifier) {
    // Badges are by far the most numerous Text nodes on screen and nobody wants to select
    // one, so keep them out of the SelectionContainer's bookkeeping.
    DisableSelection {
        Text(
            text = text,
            modifier = modifier
                .background(color.copy(alpha = 0.14f), RoundedCornerShape(6.dp))
                .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp, vertical = 3.dp),
            color = color,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun colorFor(addressClass: AddressClass): Color {
    val s = LocalStatusColors.current
    return when (addressClass) {
        AddressClass.GLOBAL -> s.good
        AddressClass.PRIVATE -> s.accent
        AddressClass.LINK_LOCAL -> s.neutral
        AddressClass.LOOPBACK -> s.neutral
        AddressClass.MULTICAST -> s.accent
        AddressClass.TRANSITION -> s.warn
        AddressClass.SPECIAL -> s.warn
    }
}

@Composable
fun colorFor(stability: Stability): Color {
    val s = LocalStatusColors.current
    return when (stability) {
        Stability.STABLE -> s.good
        Stability.TEMPORARY -> s.accent
        Stability.MAC_DERIVED -> s.bad
        Stability.STATIC -> s.neutral
        Stability.UNKNOWN -> s.neutral
        Stability.NOT_APPLICABLE -> s.neutral
    }
}

@Composable
fun colorFor(level: Level): Color {
    val s = LocalStatusColors.current
    return when (level) {
        Level.OK -> s.good
        Level.INFO -> s.neutral
        Level.WARN -> s.warn
        Level.ERROR -> s.bad
    }
}

@Composable
fun colorFor(severity: Severity): Color {
    val s = LocalStatusColors.current
    return when (severity) {
        Severity.GOOD -> s.good
        Severity.INFO -> s.neutral
        Severity.WARN -> s.warn
        Severity.BAD -> s.bad
    }
}

fun stabilityLabel(stability: Stability): String = when (stability) {
    Stability.STABLE -> "STABLE"
    Stability.TEMPORARY -> "TEMPORARY"
    Stability.MAC_DERIVED -> "MAC-DERIVED"
    Stability.STATIC -> "STATIC"
    Stability.UNKNOWN -> "UNKNOWN"
    Stability.NOT_APPLICABLE -> "—"
}

fun classLabel(addressClass: AddressClass): String = when (addressClass) {
    AddressClass.GLOBAL -> "GLOBAL"
    AddressClass.PRIVATE -> "ULA/PRIVATE"
    AddressClass.LINK_LOCAL -> "LINK-LOCAL"
    AddressClass.LOOPBACK -> "LOOPBACK"
    AddressClass.MULTICAST -> "MULTICAST"
    AddressClass.TRANSITION -> "TRANSITION"
    AddressClass.SPECIAL -> "SPECIAL"
}

fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
}
