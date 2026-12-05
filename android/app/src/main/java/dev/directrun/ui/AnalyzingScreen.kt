package dev.directrun.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.directrun.AppViewModel

@Composable
fun AnalyzingScreen(
    viewModel: AppViewModel,
    onCancel: () -> Unit,
) {
    OverlayScaffold(
        title = "Inspecting",
        subtitle = viewModel.analyzingName ?: "Preparing the selected file",
        onBack = onCancel,
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item {
                CircularProgressIndicator(
                    modifier = Modifier.size(56.dp),
                    strokeWidth = 5.dp,
                )
            }
            item {
                Text(
                    viewModel.analyzingName ?: "Reading file descriptor",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            item {
                Text(
                    "The parser reads headers, sections and the static import " +
                        "directory through a read-only descriptor.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }

            item {
                SectionCard(
                    title = "What is happening",
                    icon = Icons.Rounded.Security,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    StepLine(Icons.Rounded.FolderOpen, "Open the document read-only")
                    StepLine(Icons.Rounded.Description, "Validate the PE header and optional header")
                    StepLine(Icons.Rounded.Memory, "Read sections and imported symbols")
                    StepLine(Icons.Rounded.CheckCircle, "Produce a local JSON report")
                }
            }

            item {
                InfoBanner(
                    title = "No execution",
                    message = "No process is created, no Windows code is loaded, and no " +
                        "compatibility score is guessed. The selected bytes are not uploaded.",
                    tone = Tone.INFO,
                    icon = Icons.Rounded.Lock,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            item {
                Button(
                    onClick = onCancel,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Cancel inspection")
                }
            }
        }
    }
}

@Composable
private fun StepLine(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(vertical = 5.dp),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}
