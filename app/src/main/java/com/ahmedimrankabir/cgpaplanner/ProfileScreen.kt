package com.ahmedimrankabir.cgpaplanner

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

@Composable
fun ProfileScreen(data: PlannerData, enabled: Boolean, save: (PlannerData) -> Unit,
                  backup: () -> Unit, restore: () -> Unit, csv: () -> Unit, pdf: () -> Unit) {
    var name by remember(data.profile) { mutableStateOf(data.profile.name) }
    var studentId by remember(data.profile) { mutableStateOf(data.profile.studentId) }
    var program by remember(data.profile) { mutableStateOf(data.profile.program) }
    var credits by remember(data.profile) { mutableStateOf(if (data.profile.requiredCredits == 0.0) "" else data.profile.requiredCredits.toString()) }
    var target by remember(data.profile) { mutableStateOf(data.profile.targetCgpa.toString()) }
    var policy by remember(data.settings) { mutableStateOf(data.settings.retakePolicy) }
    var limit by remember(data.settings) { mutableStateOf(data.settings.creditLimit.toString()) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmRestore by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    var showScale by remember { mutableStateOf(false) }
    PageColumn {
        Section("Profile & settings")
        Panel {
            Field("Student name", name, { name = it }, enabled = enabled)
            Field("Student ID", studentId, { studentId = it }, enabled = enabled)
            Field("Program", program, { program = it }, enabled = enabled)
            Field("Total required credits", credits, { credits = it }, KeyboardType.Decimal, enabled)
            Field("Target CGPA (0–4)", target, { target = it }, KeyboardType.Decimal, enabled)
            Choice("Retakes counted in CGPA", policy, RetakePolicy.entries, { policy = it }) { it.label }
            Field("Suggestion credit limit", limit, { limit = it }, KeyboardType.Decimal, enabled)
            Text("Incomplete attempts never replace a completed grade. Changing the policy recalculates CGPA and earned credits.")
            error?.let { Notice(it, true) }
            Button(onClick = {
                try {
                    val next = data.copy(
                        profile = StudentProfile(name.trim(), studentId.trim(), program.trim(),
                            if (credits.isBlank()) 0.0 else parseNumber(credits, "Required credits"), parseNumber(target, "Target CGPA")),
                        settings = PlannerSettings(policy, parseNumber(limit, "Credit limit"))
                    )
                    Validation.data(next)
                    error = null
                    save(next)
                } catch (e: Exception) { error = e.message }
            }, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text("Save profile & settings") }
        }
        Section("Data management", "Files are selected using Android's system file picker.")
        Panel {
            OutlinedButton(onClick = backup, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text("Create JSON backup") }
            OutlinedButton(onClick = { confirmRestore = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text("Restore JSON backup") }
            HorizontalDivider()
            OutlinedButton(onClick = pdf, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text("Export PDF report") }
            OutlinedButton(onClick = csv, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text("Export course history CSV") }
            Text("Exported files may contain your personal academic data. Keep them in a safe location.", style = MaterialTheme.typography.bodySmall)
        }
        Panel {
            TextButton(onClick = { showScale = true }, modifier = Modifier.fillMaxWidth()) { Text("View grading scale") }
            TextButton(onClick = { showAbout = true }, modifier = Modifier.fillMaxWidth()) { Text("About and disclaimer") }
        }
    }
    if (confirmRestore) ConfirmDialog("Restore backup?", "This replaces all existing records, profile, curriculum and settings only after the selected file has been validated. Back up current data first if you need it.", "Choose backup", { confirmRestore = false }, restore)
    if (showAbout) AlertDialog(
        onDismissRequest = { showAbout = false },
        title = { Text(APP_NAME) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScrollCompat(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Version 1.0.0", style = MaterialTheme.typography.labelMedium)
                Text("Developer", fontWeight = FontWeight.Bold)
                Text("Ahmed Imran Kabir, Assistant Professor, United International University.")
                Text("Email: iamahmedimrankabir@gmail.com")
                Text("Phone: +8801680085443")
                HorizontalDivider()
                Text(DISCLAIMER)
                Text("Offline • no login • no tracking", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = { showAbout = false }) { Text("Close") } }
    )
    if (showScale) AlertDialog(onDismissRequest = { showScale = false }, title = { Text("Grading scale") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScrollCompat(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Grade.entries.forEachIndexed { index, grade ->
                    val range = if (grade.minimumMark == null) "Incomplete" else {
                        val upper = if (index == 0) 100 else Grade.entries[index - 1].minimumMark!! - 1
                        "${grade.minimumMark}–$upper"
                    }
                    Row(Modifier.fillMaxWidth()) {
                        Text(range, Modifier.weight(1f))
                        Text(grade.label, Modifier.weight(0.6f))
                        Text(grade.points?.let(::fmt) ?: "Excluded", Modifier.weight(0.8f))
                    }
                }
                Text("D or higher earns credit. Minimum degree CGPA: 2.00.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = { showScale = false }) { Text("Close") } }
    )
}

@Composable
private fun Modifier.verticalScrollCompat(): Modifier = this.then(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()))
