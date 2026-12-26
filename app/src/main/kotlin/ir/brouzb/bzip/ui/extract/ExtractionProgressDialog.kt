package ir.brouzb.bzip.ui.extract

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ir.brouzb.bzip.ui.common.FormatUtils
import ir.brouzb.bzip.ui.viewer.ExtractionProgressState

@Composable
fun ExtractionProgressDialog(
    progress: ExtractionProgressState,
    onCancel: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { /* Keep modal during active I/O; user taps Cancel */ },
        title = { Text("Extracting…", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = progress.destinationDisplay,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(14.dp))
                if (progress.totalBytes > 0L) {
                    val fraction = (progress.completedBytes.toFloat() / progress.totalBytes.toFloat())
                        .coerceIn(0f, 1f)
                    val percent = (fraction * 100f).toInt()
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "${FormatUtils.formatBytes(progress.completedBytes)} / ${FormatUtils.formatBytes(progress.totalBytes)}  ($percent%)",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    if (progress.completedBytes > 0L) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = FormatUtils.formatBytes(progress.completedBytes),
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onCancel) {
                Text("Cancel", color = MaterialTheme.colorScheme.error)
            }
        }
    )
}