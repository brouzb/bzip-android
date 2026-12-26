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
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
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

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            if (allowAdjacentExport && namedFolder != null) {
                ExportOptionRow(
                    icon = Icons.Outlined.CreateNewFolder,
                    title = "Extract to \"$cleanName/\"",
                    subtitle = ExtractionTargetHelper.displayPath(namedFolder, storageRootPath),
                    highlighted = true,
                    onClick = { onExtractToNamedFolder(namedFolder) }
                )
                HorizontalDivider(
                    modifier = Modifier.padding(start = 68.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                )
            }

            if (allowAdjacentExport && adjacentDir != null) {
                ExportOptionRow(
                    icon = Icons.Outlined.FolderOpen,
                    title = "Extract next to archive",
                    subtitle = ExtractionTargetHelper.displayPath(adjacentDir, storageRootPath),
                    highlighted = false,
                    onClick = { onExtractHere(adjacentDir) }
                )
                HorizontalDivider(
                    modifier = Modifier.padding(start = 68.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                )
            }

            ExportOptionRow(
                icon = Icons.Outlined.DriveFileMove,
                title = "Choose folder in storage…",
                subtitle = "Opens at last saved: $lastDirDisplay",
                highlighted = !allowAdjacentExport,
                onClick = onChooseFolderInStorage
            )
        }
    }
}

@Composable
private fun ExportOptionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Surface(
            color = if (highlighted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.size(40.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(8.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}