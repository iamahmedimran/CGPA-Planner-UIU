package com.ahmedimrankabir.cgpaplanner

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun CurriculumScreen(data: PlannerData, enabled: Boolean, save: (PlannerData) -> Unit, pickCsv: () -> Unit) {
    var editor by remember { mutableStateOf<CurriculumCourse?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<CurriculumCourse?>(null) }
    var confirmImport by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    val passed = AcademicEngine.passedCodes(data)
    val displayed = data.curriculum.filter { it.code.contains(search, true) || it.title.contains(search, true) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Section("Curriculum manager", "${data.curriculum.size} courses · Enter or import your official program list. No UIU curriculum is preloaded.")
            Spacer(Modifier.height(10.dp))
            Button(onClick = { editor = null; showEditor = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text("+ Add curriculum course") }
            OutlinedButton(onClick = { confirmImport = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text("Import curriculum CSV") }
            Text("CSV columns: code, title, credits, prerequisites, core/elective, recommended trimester. Separate prerequisites with semicolons.", style = MaterialTheme.typography.bodySmall)
            if (data.curriculum.isNotEmpty()) Field("Search course code or title", search, { search = it })
        }
        if (displayed.isEmpty()) item { Notice(if (data.curriculum.isEmpty()) "No curriculum loaded." else "No matching courses.") }
        items(displayed, key = { codeKey(it.code) }) { course ->
            Panel {
                Text("${course.code} · ${course.title}", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                Text("${creditText(course.credits)} credits · ${if (course.core) "Core" else "Elective"} · Trimester ${course.recommendedTrimester ?: "—"}")
                Text("Prerequisites: ${course.prerequisites.joinToString("; ").ifBlank { "None entered" }}", style = MaterialTheme.typography.bodyMedium)
                val status = when {
                    codeKey(course.code) in passed -> "Passed"
                    AcademicEngine.prerequisitesPassed(course, passed) -> "Prerequisites satisfied"
                    else -> "Prerequisites not yet satisfied"
                }
                Text(status, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
                Row {
                    TextButton(onClick = { editor = course; showEditor = true }, enabled = enabled) { Text("Edit") }
                    TextButton(onClick = { deleting = course }, enabled = enabled, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Delete") }
                }
            }
        }
    }
    if (showEditor) CurriculumDialog(editor, data.curriculum.filterNot { codeKey(it.code) == editor?.let { x -> codeKey(x.code) } }, { showEditor = false }) { course ->
        val old = editor
        val courses = if (old == null) data.curriculum + course else data.curriculum.map { if (codeKey(it.code) == codeKey(old.code)) course else it }
        save(data.copy(curriculum = courses))
    }
    deleting?.let { course ->
        ConfirmDialog("Delete curriculum course?", "Remove ${course.code} from the curriculum? Academic records are unchanged. Other courses that require this code remain blocked until the prerequisite is passed.", "Delete", { deleting = null }) {
            save(data.copy(curriculum = data.curriculum.filterNot { codeKey(it.code) == codeKey(course.code) }))
        }
    }
    if (confirmImport) ConfirmDialog("Import curriculum CSV?", "A valid CSV replaces the current curriculum only. Academic records and grades will remain unchanged.", "Choose CSV", { confirmImport = false }, pickCsv)
}
