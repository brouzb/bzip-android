package ir.brouzb.bzip.ui.compress

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import ir.brouzb.bzip.engine.OutputArchiveFormat

data class CreateArchiveRequest(
    val baseName: String,
    val format: OutputArchiveFormat,
    val password: String,
    val savePasswordToVault: Boolean
)

@Composable
fun CreateArchiveDialog(
    itemCount: Int,
    suggestedBaseName: String,
    onConfirm: (CreateArchiveRequest) -> Unit,
    onDismiss: () -> Unit
) {
    var baseName by remember(suggestedBaseName) { mutableStateOf(suggestedBaseName) }
    var format by remember { mutableStateOf(OutputArchiveFormat.ZIP) }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(true) }
    var saveToVault by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Compress", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = if (itemCount == 1) "1 selected item" else "$itemCount selected items",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = baseName,
                    onValueChange = { baseName = it },
                    label = { Text("Archive name") },
                    suffix = {
                        Text(
                            ".${format.extension}",
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = format == OutputArchiveFormat.ZIP,
                        onClick = { format = OutputArchiveFormat.ZIP },
                        label = { Text("ZIP (Recommended)") }
                    )
                    FilterChip(
                        selected = format == OutputArchiveFormat.SEVEN_Z,
                        onClick = { format = OutputArchiveFormat.SEVEN_Z },
                        label = { Text("7Z") }
                    )
                }

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password (optional, AES-256)") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                                contentDescription = if (showPassword) "Hide password" else "Show password"
                            )
                        }
                    },
                    supportingText = if (password.isNotEmpty()) {
                        {
                            val note = if (format == OutputArchiveFormat.SEVEN_Z) {
                                "AES-256 with encrypted filenames"
                            } else {
                                "WinZip AES-256 + UTF-8 filenames"
                            }
                            Text(note)
                        }
                    } else null,
                    modifier = Modifier.fillMaxWidth()
                )

                if (password.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = saveToVault, onCheckedChange = { saveToVault = it })
                        Text("Save password to Vault", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(
                        CreateArchiveRequest(
                            baseName = baseName.trim(),
                            format = format,
                            password = password,
                            savePasswordToVault = saveToVault
                        )
                    )
                },
                enabled = baseName.isNotBlank()
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}