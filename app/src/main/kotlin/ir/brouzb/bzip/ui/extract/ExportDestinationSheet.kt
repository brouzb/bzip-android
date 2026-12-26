package ir.brouzb.bzip.ui.extract

import android.os.Environment
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ir.brouzb.bzip.ui.common.TonalIconBadge
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportDestinationSheet(
    archiveFile: File,
    scopeLabel: String,
    lastExportDir: String,
    allowAdjacentExport: Boolean,
    onExtractHere: (File) -> Unit,
    onExtractToNamedFolder: (File) -> Unit,
    onChooseFolderInStorage: () -> Unit,
    onDismiss: () -> Unit
) {
    val storageRootPath = remember { Environment.getExternalStorageDirectory().absolutePath }
    val adjacentDir = remember(archiveFile) { ExtractionTargetHelper.adjacentDirectory(archiveFile) }
    val namedFolder = remember(archiveFile) { ExtractionTargetHelper.namedSiblingDirectory(archiveFile) }
    val cleanName = remember(archiveFile) { ExtractionTargetHelper.cleanFolderName(archiveFile) }
    val lastDirDisplay = remember(lastExportDir, storageRootPath) {
        ExtractionTargetHelper.displayPath(File(lastExportDir), storageRootPath)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)) {
                Text(
                    text = "Export destination",
                    style = MaterialTheme.typography.titleLarge
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = scopeLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (allowAdjacentExport && namedFolder != null) {
                ExportOptionCard(
                    icon = Icons.Rounded.CreateNewFolder,
                    title = "Extract to \"$cleanName/\"",
                    subtitle = ExtractionTargetHelper.displayPath(namedFolder, storageRootPath),
                    highlighted = true,
                    onClick = { onExtractToNamedFolder(namedFolder) }
                )
            }

            if (allowAdjacentExport && adjacentDir != null) {
                ExportOptionCard(
                    icon = Icons.Rounded.FolderOpen,
                    title = "Extract next to archive",
                    subtitle = ExtractionTargetHelper.displayPath(adjacentDir, storageRootPath),
                    highlighted = false,
                    onClick = { onExtractHere(adjacentDir) }
                )
            }

            ExportOptionCard(
                icon = Icons.Rounded.DriveFileMove,
                title = "Choose folder in storage…",
                subtitle = "Last saved: $lastDirDisplay",
                highlighted = !allowAdjacentExport,
                onClick = onChooseFolderInStorage
            )
        }
    }
}

@Composable
private fun ExportOptionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    val cardColor = if (highlighted) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    Surface(
        color = cardColor,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            TonalIconBadge(
                icon = icon,
                containerColor = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = if (highlighted) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}