package ir.brouzb.bzip.ui.viewer

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ir.brouzb.bzip.ui.common.BreadcrumbSegment
import ir.brouzb.bzip.ui.common.FormatUtils
import ir.brouzb.bzip.ui.common.ViewerRow

@Composable
fun VaultSolvingBanner(checked: Int, total: Int, onStop: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (total > 0) "Unlocking with Vault ($checked / $total)..." else "Checking Password Vault...",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(onClick = onStop) { Text("Stop") }
            }
            if (total > 0) {
                LinearProgressIndicator(
                    progress = { (checked.toFloat() / total.toFloat()).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
fun ArchiveBreadcrumbs(
    crumbs: List<BreadcrumbSegment>,
    onNavigate: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        crumbs.forEachIndexed { idx, seg ->
            if (idx > 0) {
                Text(" / ", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                text = seg.label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (idx == crumbs.lastIndex) FontWeight.SemiBold else FontWeight.Normal,
                color = if (idx == crumbs.lastIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clickable { onNavigate(seg.path) }
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ArchiveEntryRow(
    row: ViewerRow,
    selectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onExtractThis: () -> Unit,
    onOpenDirect: () -> Unit,
    onOpenWithChooser: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val isDir = row is ViewerRow.FolderRow
    val isEncrypted = when (row) {
        is ViewerRow.FolderRow -> row.isEncrypted
        is ViewerRow.FileRow -> row.entry.isEncrypted
    }
    val rowBg = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f) else Color.Transparent

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (selectionMode) {
            Icon(
                imageVector = if (isSelected) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                contentDescription = if (isSelected) "Selected" else "Not selected",
                modifier = Modifier.size(24.dp),
                tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Icon(
                imageVector = FormatUtils.iconFor(row.displayName, isDir),
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = if (isDir) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = row.displayName,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val subtitle = when (row) {
                is ViewerRow.FolderRow -> "${row.directChildCount} items"
                is ViewerRow.FileRow -> buildString {
                    append(FormatUtils.formatBytes(row.entry.sizeBytes))
                    val date = FormatUtils.formatDate(row.entry.modifiedEpochMillis)
                    if (date.isNotEmpty()) append("  •  $date")
                    if (row.entry.compressionMethod.isNotEmpty()) append("  •  ${row.entry.compressionMethod}")
                }
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (isEncrypted) {
            Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = "Encrypted",
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (!selectionMode) {
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "Item options")
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    if (!isDir) {
                        DropdownMenuItem(
                            text = { Text("Open") },
                            onClick = {
                                menuExpanded = false
                                onOpenDirect()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Open With…") },
                            onClick = {
                                menuExpanded = false
                                onOpenWithChooser()
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(if (isDir) "Extract this folder…" else "Extract this file…") },
                        onClick = {
                            menuExpanded = false
                            onExtractThis()
                        }
                    )
                }
            }
        }
    }
}