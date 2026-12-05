package dev.directrun.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 32.dp,
                bottom = 28.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item {
                CircularProgressIndicator(
                    modifier = Modifier.size(48.dp),
                    color = Dusk.Accent,
                    trackColor = Dusk.Paper3,
                    strokeWidth = 3.dp,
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
                    color = Dusk.Muted,
                )
            }

            item {
                SectionCard(
                    title = "What is happening",
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    listOf(
                        "Open the document read-only.",
                        "Validate the PE header and optional header.",
                        "Read sections and imported symbols.",
                        "Produce a local JSON report.",
                    ).forEachIndexed { index, text ->
                        Row(
                            verticalAlignment = Alignment.Top,
                            modifier = Modifier.padding(vertical = 5.dp),
                        ) {
                            Text(
                                "${index + 1}.",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontFeatureSettings = TabularFigures,
                                ),
                                color = Dusk.Accent,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text,
                                style = MaterialTheme.typography.bodySmall,
                                color = Dusk.Ink2,
                            )
                        }
                    }
                }
            }

            item {
                InfoBanner(
                    title = "No execution",
                    message = "No process is created, no Windows code is loaded, and no " +
                        "compatibility score is guessed. The selected bytes are not uploaded.",
                    tone = Tone.INFO,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            item {
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text("Cancel inspection")
                }
            }
        }
    }
}
