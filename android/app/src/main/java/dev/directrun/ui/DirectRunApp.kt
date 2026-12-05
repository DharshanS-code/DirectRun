package dev.directrun.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.directrun.AppViewModel
import dev.directrun.Overlay
import dev.directrun.Tab

@Composable
fun DirectRunApp(viewModel: AppViewModel = viewModel()) {
    val executablePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.analyze(uri)
    }
    val packagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.installPackage(uri)
    }
    val exportDocument = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val request = viewModel.exportRequest
        if (uri == null) {
            request?.let { viewModel.consumeExport(it.id) }
        } else {
            viewModel.saveExport(uri)
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel.message?.id) {
        val message = viewModel.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message.text)
        viewModel.dismissMessage(message.id)
    }
    LaunchedEffect(viewModel.exportRequest?.id) {
        viewModel.exportRequest?.let { exportDocument.launch(it.fileName) }
    }

    BackHandler(
        enabled = viewModel.overlay != null || viewModel.tab != Tab.HOME,
        onBack = viewModel::back,
    )

    viewModel.packageNotice?.let { notice ->
        AlertDialog(
            onDismissRequest = viewModel::dismissPackageNotice,
            containerColor = Dusk.Paper2,
            titleContentColor = Dusk.Ink,
            textContentColor = Dusk.Ink2,
            icon = if (notice.isError) {
                {
                    Icon(
                        Icons.Rounded.Error,
                        contentDescription = null,
                        tint = Dusk.DuskRose,
                    )
                }
            } else {
                null
            },
            title = { Text(notice.title) },
            text = {
                Column(verticalArrangement = androidx.compose.foundation.layout
                    .Arrangement.spacedBy(6.dp)) {
                    notice.details.forEach { detail ->
                        Text(
                            detail,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::dismissPackageNotice) {
                    Text("OK", color = Dusk.Accent)
                }
            },
        )
    }

    viewModel.busy?.let { busy ->
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false,
            ),
        ) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = Dusk.Paper2,
                border = BorderStroke(1.dp, Dusk.Rule),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 32.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(36.dp),
                        color = Dusk.Accent,
                        trackColor = Dusk.Paper3,
                        strokeWidth = 3.dp,
                    )
                    Spacer(Modifier.size(16.dp))
                    Text(
                        busy.label,
                        style = MaterialTheme.typography.titleSmall,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }

    Scaffold(
        containerColor = Dusk.Paper,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = Dusk.Paper3,
                    contentColor = Dusk.Ink,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        },
        bottomBar = {
            if (viewModel.overlay == null) {
                DuskBottomBar(
                    selected = viewModel.tab,
                    onSelect = viewModel::selectTab,
                )
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            when (val overlay = viewModel.overlay) {
                null -> when (viewModel.tab) {
                    Tab.HOME -> HomeScreen(
                        viewModel = viewModel,
                        onPickExecutable = { executablePicker.launch(arrayOf("*/*")) },
                    )

                    Tab.LIBRARY -> LibraryScreen(
                        viewModel = viewModel,
                        onPickExecutable = { executablePicker.launch(arrayOf("*/*")) },
                    )

                    Tab.RUNTIME -> RuntimeScreen(
                        viewModel = viewModel,
                        onPickPackage = { packagePicker.launch(arrayOf("*/*")) },
                    )

                    Tab.SETTINGS -> SettingsScreen(
                        viewModel = viewModel,
                        onAddExecutable = { executablePicker.launch(arrayOf("*/*")) },
                    )
                }

                Overlay.Analyzing -> AnalyzingScreen(
                    viewModel = viewModel,
                    onCancel = viewModel::cancelAnalysis,
                )

                Overlay.Analysis -> AnalysisScreen(
                    viewModel = viewModel,
                    onBack = viewModel::dismissOverlay,
                )

                Overlay.Preflight -> RunPreflightScreen(
                    viewModel = viewModel,
                    onBack = viewModel::dismissOverlay,
                )

                Overlay.Device -> DeviceScreen(
                    viewModel = viewModel,
                    onBack = viewModel::dismissOverlay,
                )
            }
        }
    }
}

@Composable
private fun DuskBottomBar(
    selected: Tab,
    onSelect: (Tab) -> Unit,
) {
    Surface(color = Dusk.Paper) {
        Column(Modifier.fillMaxWidth()) {
            HorizontalDivider(thickness = Dp.Hairline, color = Dusk.Rule)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
            ) {
                BottomTab.entries.forEach { entry ->
                    val active = entry.tab == selected
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 56.dp)
                            .selectable(
                                selected = active,
                                onClick = { onSelect(entry.tab) },
                                role = Role.Tab,
                            )
                            .padding(top = 9.dp, bottom = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            entry.icon,
                            contentDescription = null,
                            tint = if (active) Dusk.Accent else Dusk.Muted,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.size(4.dp))
                        Text(
                            entry.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (active) Dusk.Ink else Dusk.Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.size(4.dp))
                        Box(
                            Modifier
                                .size(width = 16.dp, height = 2.dp)
                                .background(if (active) Dusk.Accent else Dusk.Paper)
                        )
                    }
                }
            }
        }
    }
}

private enum class BottomTab(
    val tab: Tab,
    val label: String,
    val icon: ImageVector,
) {
    Home(Tab.HOME, "Home", Icons.Rounded.Home),
    Library(Tab.LIBRARY, "Library", Icons.Rounded.Search),
    Runtime(Tab.RUNTIME, "Runtime", Icons.Rounded.Layers),
    Settings(Tab.SETTINGS, "Settings", Icons.Rounded.Settings),
}
