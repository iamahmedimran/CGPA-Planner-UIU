package com.ahmedimrankabir.cgpaplanner

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private data class TermEditor(val term: Trimester?)
private data class AttemptEditor(val term: Trimester, val attempt: CourseAttempt?)
private data class Deletion(val title: String, val message: String, val action: () -> Unit)

@Composable
fun RecordsScreen(data: PlannerData, enabled: Boolean, save: (PlannerData) -> Unit) {
    var termEditor by remember { mutableStateOf<TermEditor?>(null) }
    var attemptEditor by remember { mutableStateOf<AttemptEditor?>(null) }
    var deletion by remember { mutableStateOf<Deletion?>(null) }
    val counted = AcademicEngine.countedAttempts(data).map { it.id }.toSet()

    fun replaceTerm(term: Trimester) {
        val terms = if (data.trimesters.any { it.id == term.id })
            data.trimesters.map { if (it.id == term.id) term else it }
        else data.trimesters + term
        save(data.copy(trimesters = terms))
    }

    fun move(index: Int, offset: Int) {
        val newIndex = index + offset
        if (newIndex !in data.trimesters.indices) return
        val list = data.trimesters.toMutableList()
        list.add(newIndex, list.removeAt(index))
        save(data.copy(trimesters = list))
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Section("Academic records", "Keep trimesters in chronological order, oldest first. Retakes remain visible in history.")
            Spacer(Modifier.height(8.dp))
            Button(onClick = { termEditor = TermEditor(null) }, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text("+ Add trimester") }
        }
        if (data.trimesters.isEmpty()) item { Notice("No trimesters yet. Create a trimester and enter its courses.") }
        itemsIndexed(data.trimesters, key = { _, term -> term.id }) { index, term ->
            Panel {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(term.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleLarge)
                        Text("Trimester GPA: ${displayGpa(AcademicEngine.trimesterGpa(term).gpa)}", color = MaterialTheme.colorScheme.primary)
                    }
                    TextButton(onClick = { termEditor = TermEditor(term) }, enabled = enabled) { Text("Edit") }
                }
                Text("${creditText(AcademicEngine.trimesterGpa(term).gpaCredits)} GPA credits · ${term.attempts.size} courses", style = MaterialTheme.typography.bodySmall)
                if (term.attempts.isEmpty()) Text("No courses recorded.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                term.attempts.forEach { course ->
                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("${course.code} · ${course.title}", fontWeight = FontWeight.Medium)
                            Text("${creditText(course.credits)} credits · ${course.marks?.let { "$it marks · " }.orEmpty()}${when {
                                course.grade == Grade.I -> "Incomplete"
                                course.id in counted -> "Counts in CGPA"
                                else -> "History only"
                            }}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Surface(shape = MaterialTheme.shapes.small, color = if (course.grade == Grade.F) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer) {
                            Text(course.grade.label, Modifier.padding(horizontal = 12.dp, vertical = 8.dp), fontWeight = FontWeight.Bold)
                        }
                    }
                    Row {
                        TextButton(onClick = { attemptEditor = AttemptEditor(term, course) }, enabled = enabled) { Text("Edit") }
                        TextButton(onClick = {
                            deletion = Deletion("Delete course?", "Delete ${course.code} from ${term.name}? This changes calculated GPAs.") {
                                replaceTerm(term.copy(attempts = term.attempts.filterNot { it.id == course.id }))
                            }
                        }, enabled = enabled, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Delete") }
                    }
                }
                OutlinedButton(onClick = { attemptEditor = AttemptEditor(term, null) }, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text("+ Add course") }
                Row {
                    TextButton(onClick = { move(index, -1) }, enabled = enabled && index > 0) { Text("↑ Earlier") }
                    TextButton(onClick = { move(index, 1) }, enabled = enabled && index < data.trimesters.lastIndex) { Text("↓ Later") }
                    TextButton(onClick = {
                        deletion = Deletion("Delete trimester?", "All ${term.attempts.size} course attempts in ${term.name} will be removed.") {
                            save(data.copy(trimesters = data.trimesters.filterNot { it.id == term.id }))
                        }
                    }, enabled = enabled, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Delete") }
                }
            }
        }
    }

    termEditor?.let { editor ->
        TrimesterDialog(editor.term, { termEditor = null }, ::replaceTerm)
    }
    attemptEditor?.let { editor ->
        CourseDialog(editor.attempt, data.curriculum,
            editor.term.attempts.filterNot { it.id == editor.attempt?.id }.map { codeKey(it.code) }.toSet(),
            { attemptEditor = null }) { course ->
            val attempts = if (editor.attempt == null) editor.term.attempts + course
                else editor.term.attempts.map { if (it.id == course.id) course else it }
            replaceTerm(editor.term.copy(attempts = attempts))
        }
    }
    deletion?.let { pending ->
        ConfirmDialog(pending.title, pending.message, "Delete", { deletion = null }, pending.action)
    }
}
