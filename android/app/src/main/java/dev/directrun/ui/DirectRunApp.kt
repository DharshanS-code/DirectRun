package dev.directrun.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.style.TextAlign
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
            icon = if (notice.isError) {
                {
                    Icon(
                        Icons.Rounded.Error,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            } else {
                null
            },
            title = { Text(notice.title) },
            text = {
                Column {
                    notice.details.forEach { detail ->
                        Text(
                            "• $detail",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(vertical = 2.dp),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::dismissPackageNotice) { Text("OK") }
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
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp,
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 32.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(40.dp))
                    androidx.compose.foundation.layout.Spacer(Modifier.size(16.dp))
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
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (viewModel.overlay == null) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    BottomTab.entries.forEach { entry ->
                        NavigationBarItem(
                            selected = viewModel.tab == entry.tab,
                            onClick = { viewModel.selectTab(entry.tab) },
                            icon = {
                                Icon(entry.icon, contentDescription = entry.label)
                            },
                            label = { Text(entry.label) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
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

private enum class BottomTab(
    val tab: Tab,
    val label: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
) {
    Home(Tab.HOME, "Home", Icons.Rounded.Home),
    Library(Tab.LIBRARY, "Library", Icons.Rounded.Search),
    Runtime(Tab.RUNTIME, "Runtime", Icons.Rounded.Layers),
    Settings(Tab.SETTINGS, "Settings", Icons.Rounded.Settings),
}
