package com.ahmedimrankabir.cgpaplanner

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PlannerViewModel(app: Application) : AndroidViewModel(app) {
    private val store = PlannerStore(app)
    var data by mutableStateOf(PlannerData())
        private set
    var busy by mutableStateOf(true)
        private set
    var loadError by mutableStateOf<String?>(null)
        private set
    var notice by mutableStateOf<String?>(null)
        private set
    // Session-only simulation. It is never persisted or included in exports.
    var expected by mutableStateOf<List<CourseAttempt>>(emptyList())
        private set

    init { load() }

    fun clearNotice() { notice = null }

    fun load() {
        busy = true
        viewModelScope.launch {
            try {
                data = withContext(Dispatchers.IO) { store.load() }
                loadError = null
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                loadError = "Could not read saved records. Retry or restore a valid backup. Existing data has not been reset. ${e.message ?: ""}"
            } finally { busy = false }
        }
    }

    private fun task(success: String, allowWhenLoadFailed: Boolean = false, block: suspend () -> Unit) {
        if (busy) return
        if (loadError != null && !allowWhenLoadFailed) {
            notice = "Restore a valid backup or retry loading before making changes."
            return
        }
        busy = true
        viewModelScope.launch {
            // Gives the current dialog callback time to return, then does actual I/O off main.
            try { block(); notice = success }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { notice = "Operation failed: ${e.message ?: e.javaClass.simpleName}" }
            finally { busy = false }
        }
    }

    fun save(next: PlannerData) {
        task("Saved on this device.") {
            withContext(Dispatchers.IO) { store.save(next) }
            data = next
        }
    }

    fun setExpected(attempts: List<CourseAttempt>) {
        try {
            AcademicEngine.simulate(data, attempts)
            expected = attempts
        } catch (e: Exception) { notice = e.message ?: "Invalid scenario." }
    }

    fun restore(uri: Uri) {
        task("Backup restored.", allowWhenLoadFailed = true) {
            val restored = withContext(Dispatchers.IO) {
                val parsed = PlannerJson.decode(store.readUri(uri))
                store.save(parsed)
                parsed
            }
            data = restored
            expected = emptyList()
            loadError = null
        }
    }

    fun importCurriculum(uri: Uri) {
        val snapshot = data
        task("Curriculum replaced with CSV courses.") {
            val updated = withContext(Dispatchers.IO) {
                val courses = Csv.importCurriculum(store.readUri(uri).toString(Charsets.UTF_8))
                snapshot.copy(curriculum = courses).also { store.save(it) }
            }
            data = updated
        }
    }

    fun backup(uri: Uri) {
        val snapshot = data
        task("Backup saved.") { withContext(Dispatchers.IO) { store.writeUri(uri, PlannerJson.encode(snapshot)) } }
    }

    fun exportCsv(uri: Uri) {
        val snapshot = data
        task("CSV exported.") { withContext(Dispatchers.IO) { store.writeUri(uri, Csv.exportRecords(snapshot).toByteArray(Charsets.UTF_8)) } }
    }

    fun exportPdf(uri: Uri) {
        val snapshot = data
        task("PDF exported.") { withContext(Dispatchers.IO) { store.exportPdf(uri, snapshot) } }
    }
}
