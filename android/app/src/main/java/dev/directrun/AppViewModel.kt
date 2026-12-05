package dev.directrun

import android.app.Application
import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.directrun.core.pe.AnalysisOutcome
import dev.directrun.core.pe.PeAnalyzer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Screen {
    data object Home : Screen
    data object Analyzing : Screen
    data object Result : Screen
    data object Device : Screen
}

data class AnalysisView(
    val name: String,
    val sizeBytes: Long,
    val outcome: AnalysisOutcome,
)

private data class FileMetadata(val name: String, val sizeBytes: Long)

class AppViewModel(application: Application) : AndroidViewModel(application) {
    var screen by mutableStateOf<Screen>(Screen.Home)
        private set
    var current by mutableStateOf<AnalysisView?>(null)
        private set
    var pendingName by mutableStateOf<String?>(null)
        private set
    var recent by mutableStateOf<List<AnalysisView>>(emptyList())
        private set

    private var analysisJob: Job? = null

    fun navigateHome() {
        analysisJob?.cancel()
        screen = Screen.Home
    }

    fun openDeviceReport() {
        screen = Screen.Device
    }

    fun openRecent(view: AnalysisView) {
        current = view
        screen = Screen.Result
    }

    fun cancelAnalysis() {
        analysisJob?.cancel()
        screen = Screen.Home
    }

    fun analyze(uri: Uri) {
        analysisJob?.cancel()
        analysisJob = viewModelScope.launch {
            screen = Screen.Analyzing
            pendingName = null

            val resolver = getApplication<Application>().contentResolver
            val metadata = withContext(Dispatchers.IO) { readMetadata(resolver, uri) }
            if (!isActive) return@launch
            pendingName = metadata.name

            val outcome = withContext(Dispatchers.IO) {
                runCatching { openAndAnalyze(resolver, uri) }
                    .getOrElse { error ->
                        AnalysisOutcome.Failure(error.message ?: "Analysis failed.")
                    }
            }
            if (!isActive) return@launch

            val view = AnalysisView(metadata.name, metadata.sizeBytes, outcome)
            current = view
            recent = (listOf(view) + recent.filterNot {
                it.name == view.name && it.sizeBytes == view.sizeBytes
            }).take(MAX_RECENT)
            screen = Screen.Result
        }
    }

    private fun openAndAnalyze(resolver: ContentResolver, uri: Uri): AnalysisOutcome {
        val descriptor = resolver.openFileDescriptor(uri, "r")
            ?: return AnalysisOutcome.Failure("Could not open the selected file.")
        return descriptor.use { PeAnalyzer.analyze(it.fd) }
    }

    private fun readMetadata(resolver: ContentResolver, uri: Uri): FileMetadata {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "Selected file"
        var size = -1L
        runCatching {
            resolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIndex >= 0 && !cursor.isNull(nameIndex)) {
                        name = cursor.getString(nameIndex)
                    }
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                        size = cursor.getLong(sizeIndex)
                    }
                }
            }
        }
        return FileMetadata(name, size)
    }

    private companion object {
        const val MAX_RECENT = 10
    }
}
