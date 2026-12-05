package dev.directrun.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.directrun.AppViewModel
import dev.directrun.Screen

@Composable
fun DirectRunApp(viewModel: AppViewModel = viewModel()) {
    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri?.let(viewModel::analyze)
    }
    val launchImport = { picker.launch(arrayOf("*/*")) }

    when (viewModel.screen) {
        Screen.Home -> HomeScreen(
            recent = viewModel.recent,
            onImport = launchImport,
            onDevice = viewModel::openDeviceReport,
            onOpenRecent = viewModel::openRecent,
        )

        Screen.Analyzing -> AnalyzingScreen(
            fileName = viewModel.pendingName,
            onCancel = viewModel::cancelAnalysis,
        )

        Screen.Result -> {
            val current = viewModel.current
            if (current != null) {
                AnalysisScreen(
                    view = current,
                    onBack = viewModel::navigateHome,
                    onImportAnother = launchImport,
                )
            } else {
                HomeScreen(
                    recent = viewModel.recent,
                    onImport = launchImport,
                    onDevice = viewModel::openDeviceReport,
                    onOpenRecent = viewModel::openRecent,
                )
            }
        }

        Screen.Device -> DeviceScreen(onBack = viewModel::navigateHome)
    }
}
