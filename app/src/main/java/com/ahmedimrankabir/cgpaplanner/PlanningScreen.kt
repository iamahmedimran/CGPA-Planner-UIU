package com.ahmedimrankabir.cgpaplanner

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

@Composable
fun PlanningScreen(data: PlannerData, expected: List<CourseAttempt>, enabled: Boolean, setExpected: (List<CourseAttempt>) -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab) {
            listOf("Target", "What-if", "Suggestions").forEachIndexed { index, title ->
                Tab(selected = tab == index, onClick = { tab = index }, text = { Text(title) })
            }
        }
        Box(Modifier.weight(1f)) {
            when (tab) {
                0 -> TargetScreen(data)
                1 -> WhatIfScreen(data, expected, enabled, setExpected)
                else -> SuggestionsScreen(data)
            }
        }
    }
}

@Composable
private fun TargetScreen(data: PlannerData) {
    var target by rememberSaveable(data.profile.targetCgpa) { mutableStateOf(data.profile.targetCgpa.toString()) }
    var credits by rememberSaveable { mutableStateOf("") }
    val current = AcademicEngine.cgpa(data)
    val result = if (target.isNotBlank() && credits.isNotBlank()) runCatching {
        AcademicEngine.target(data, parseNumber(target, "Target"), parseNumber(credits, "Planned credits"))
    } else null
    PageColumn {
        Section("Target CGPA", "Calculate the average GPA needed across planned new credits, not retakes.")
        Panel {
            Text("Current CGPA: ${displayGpa(current.gpa)}", style = MaterialTheme.typography.titleLarge)
            Text("${creditText(current.gpaCredits)} GPA credits · ${fmt(current.gradePoints)} total grade points")
            Field("Target CGPA (0–4)", target, { target = it }, KeyboardType.Decimal)
            Field("Planned new credits", credits, { credits = it }, KeyboardType.Decimal)
        }
        if (result == null) Notice("Enter a target and positive number of new credits.")
        else result.fold(onSuccess = {
            Panel {
                Text("Required average GPA", style = MaterialTheme.typography.titleMedium)
                Text(fmt(it.requiredAverage), style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.SemiBold,
                    color = if (it.reachable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                when {
                    !it.reachable -> Notice("Not reachable with these credits: maximum GPA is 4.00. Maximum possible CGPA: ${fmt(it.maximumCgpa)}.", true)
                    it.requiredAverage <= 0.0 -> Notice("Mathematically reachable even at 0.00 average, but failed courses do not earn credit.")
                    else -> Notice("Mathematically reachable. Required average is at most 4.00; grades and credit combinations may limit actual outcomes.")
                }
                Text("Maximum possible CGPA: ${fmt(it.maximumCgpa)}")
            }
        }, onFailure = { Notice(it.message ?: "Invalid inputs.", true) })
        Text("Formula: [Target × (current GPA credits + planned credits) − current grade points] ÷ planned credits", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun WhatIfScreen(data: PlannerData, expected: List<CourseAttempt>, enabled: Boolean, setExpected: (List<CourseAttempt>) -> Unit) {
    var editing by remember { mutableStateOf<CourseAttempt?>(null) }
    var showDialog by remember { mutableStateOf(false) }
    val templates = (data.curriculum + data.trimesters.flatMap { term ->
        term.attempts.map { CurriculumCourse(it.code, it.title, it.credits) }
    }).distinctBy { codeKey(it.code) }
    val prior = AcademicEngine.cgpa(data)
    val result = remember(data, expected) { runCatching { AcademicEngine.simulate(data, expected) } }
    val historyKeys = data.trimesters.flatMap { it.attempts }.map { codeKey(it.code) }.toSet()
    PageColumn {
        Section("What-if simulator", "Test expected grades for new courses or existing course codes. Saved records will not change.")
        Panel {
            Text("Projected CGPA", style = MaterialTheme.typography.labelLarge)
            Text(displayGpa(result.getOrNull()?.gpa), style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            Text("Current: ${displayGpa(prior.gpa)} · Policy: ${data.settings.retakePolicy.label}")
            result.getOrNull()?.let { projected ->
                val change = if (prior.gpa != null && projected.gpa != null) projected.gpa!! - prior.gpa!! else null
                change?.let { Text("Change: ${if (it >= 0) "+" else ""}${fmt(it)}") }
                Text("Projected earned credits: ${creditText(projected.earnedCredits)}")
            }
            result.exceptionOrNull()?.let { Notice(it.message ?: "Invalid scenario.", true) }
        }
        Button(onClick = { editing = null; showDialog = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text("+ Add expected course or retake") }
        if (expected.isEmpty()) Notice("No hypothetical courses. Add a course to see the projected result.")
        expected.forEach { attempt ->
            Panel {
                Text("${attempt.code} · ${attempt.title}", fontWeight = FontWeight.SemiBold)
                Text("${creditText(attempt.credits)} credits · ${attempt.grade.label} · ${if (codeKey(attempt.code) in historyKeys) "Retake" else "New course"}")
                Row {
                    TextButton(onClick = { editing = attempt; showDialog = true }, enabled = enabled) { Text("Edit") }
                    TextButton(onClick = { setExpected(expected.filterNot { it.id == attempt.id }) }, enabled = enabled) { Text("Remove") }
                }
            }
        }
        if (expected.isNotEmpty()) OutlinedButton(onClick = { setExpected(emptyList()) }, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text("Clear scenario") }
        Text("Scenario entries are temporary, modeled as one new trimester, and excluded from backups and exports.", style = MaterialTheme.typography.bodySmall)
    }
    if (showDialog) CourseDialog(editing, templates, expected.filterNot { it.id == editing?.id }.map { codeKey(it.code) }.toSet(),
        onDismiss = { showDialog = false }) { attempt ->
        setExpected(if (editing == null) expected + attempt else expected.map { if (it.id == attempt.id) attempt else it })
    }
}

@Composable
private fun SuggestionsScreen(data: PlannerData) {
    val plan = remember(data) { AcademicEngine.suggestions(data) }
    PageColumn {
        Section("Suggested courses", "Recommendations are estimates based only on saved grades and your own curriculum.")
        Panel {
            Text("${creditText(plan.totalCredits)} / ${creditText(plan.effectiveLimit)} credits", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            LinearProgressIndicator(progress = { (plan.totalCredits / plan.effectiveLimit).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
            if (plan.lighterLoad) Notice("CGPA below 2.00. A lighter planning load of at most 9 credits is applied (or your lower limit). This is not official UIU policy.", true)
            else Text("Credit limit from your profile settings.")
        }
        if (data.curriculum.isEmpty()) Notice("No curriculum loaded. Only retakes can be suggested; prerequisites cannot be verified. Check them with your advisor.")
        else Text("Courses with unpassed prerequisites are excluded. Core failures, beneficial retakes, unlocking courses and recommended trimester determine priority.", style = MaterialTheme.typography.bodyMedium)
        if (plan.suggestions.isEmpty()) Notice("No eligible courses fit the current rules and credit limit.")
        plan.suggestions.forEach { suggestion ->
            Panel {
                Text("${suggestion.code} · ${suggestion.title}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("${creditText(suggestion.credits)} credits")
                Text(suggestion.reason, color = MaterialTheme.colorScheme.primary)
                if (suggestion.possibleGain > 0 && !suggestion.reason.contains("potential CGPA gain")) {
                    Text("Potential CGPA gain with an A: +${fmt(suggestion.possibleGain)}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Text("Individual CGPA gains assume an A and are not additive. Prerequisites must already be passed; this plan does not assume concurrent completion. Resolve incomplete grades before registering a retake.", style = MaterialTheme.typography.bodySmall)
    }
}
