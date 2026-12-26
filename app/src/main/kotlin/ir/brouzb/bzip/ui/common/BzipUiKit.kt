package ir.brouzb.bzip.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

@Composable
fun TonalFileIconBadge(
    name: String,
    isDirectory: Boolean,
    muted: Boolean = false,
    modifier: Modifier = Modifier
) {
    val category = FormatUtils.categoryFor(name, isDirectory)
    val scheme = MaterialTheme.colorScheme
    val (container, content) = when (category) {
        FileVisualCategory.ARCHIVE -> scheme.primaryContainer to scheme.primary
        FileVisualCategory.FOLDER -> scheme.surfaceContainerHigh to scheme.primary
        FileVisualCategory.VIDEO -> scheme.tertiaryContainer to scheme.tertiary
        FileVisualCategory.IMAGE -> scheme.secondaryContainer to scheme.secondary
        FileVisualCategory.AUDIO -> scheme.secondaryContainer to scheme.secondary
        FileVisualCategory.DOCUMENT -> scheme.surfaceContainerHigh to scheme.onSurfaceVariant
    }

    TonalIconBadge(
        icon = FormatUtils.iconFor(name, isDirectory),
        containerColor = if (muted) scheme.surfaceContainer else container,
        contentColor = if (muted) scheme.onSurfaceVariant.copy(alpha = 0.6f) else content,
        modifier = modifier
    )
}

@Composable
fun TonalIconBadge(
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.size(42.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
fun PillSearchBar(
    query: String,
    placeholder: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    TextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(placeholder, color = MaterialTheme.colorScheme.onSurfaceVariant) },
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        trailingIcon = if (query.isNotEmpty()) {
            {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Clear")
                }
            }
        } else null,
        singleLine = true,
        shape = RoundedCornerShape(28.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent
        ),
        modifier = modifier.fillMaxWidth()
    )
}