package com.ahmedimrankabir.cgpaplanner

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.max

@Composable
fun Dashboard(data: PlannerData, goRecords: () -> Unit) {
    val summary = AcademicEngine.cgpa(data)
    val gpa = summary.gpa
    val earned = summary.earnedCredits
    val required = data.profile.requiredCredits
    val last = data.trimesters.lastOrNull()
    val lastGpa = last?.let { AcademicEngine.trimesterGpa(it).gpa }
    PageColumn {
        Section(if (data.profile.name.isBlank()) "Academic overview" else "Hello, ${data.profile.name}", data.profile.program.takeIf { it.isNotBlank() })
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text("Cumulative GPA", color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text(displayGpa(gpa), style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                LinearProgressIndicator(progress = { ((gpa ?: 0.0) / 4).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                Text("Target ${fmt(data.profile.targetCgpa)} / 4.00 · ${data.settings.retakePolicy.label}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Metric("Latest trimester GPA", displayGpa(lastGpa), Modifier.weight(1f))
            Metric("GPA credits", creditText(summary.gpaCredits), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Metric("Earned credits", creditText(earned), Modifier.weight(1f))
            Metric("Remaining credits", if (required > 0) creditText(max(0.0, required - earned)) else "Not set", Modifier.weight(1f))
        }
        if (required > 0) {
            Panel {
                Text("Credit progress", fontWeight = FontWeight.Medium)
                LinearProgressIndicator(progress = { (earned / required).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                Text("${creditText(earned)} / ${creditText(required)} required credits")
            }
        }
        if (gpa == null) Notice("Add completed course grades to calculate CGPA. Incomplete grades are excluded.")
        else if (gpa < MIN_DEGREE_CGPA) Notice("Below the 2.00 minimum degree CGPA. Review a lighter course load and retakes.", true)
        else Notice("Meets the minimum 2.00 CGPA criterion. Official graduation requirements may include other conditions.")
        Panel {
            Text("Trimester GPA trend", fontWeight = FontWeight.SemiBold)
            if (data.trimesters.none { AcademicEngine.trimesterGpa(it).gpa != null }) {
                Text("The trend appears after you record a completed grade.")
            } else {
                TrendChart(data.trimesters)
            }
        }
        if (data.trimesters.isEmpty()) Button(onClick = goRecords, modifier = Modifier.fillMaxWidth()) { Text("Add your first trimester") }
    }
}

@Composable
private fun Metric(label: String, value: String, modifier: Modifier) {
    OutlinedCard(modifier) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun TrendChart(trimesters: List<Trimester>) {
    val values = trimesters.map { AcademicEngine.trimesterGpa(it).gpa }
    val color = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val description = trimesters.zip(values).joinToString("; ") { (term, gpa) -> "${term.name}: ${displayGpa(gpa)}" }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.height(170.dp), verticalArrangement = Arrangement.SpaceBetween) {
            for (i in 4 downTo 0) Text(i.toString(), style = MaterialTheme.typography.labelSmall)
        }
        Spacer(Modifier.width(10.dp))
        Canvas(Modifier.weight(1f).height(170.dp).semantics { contentDescription = "Trimester GPA chart. $description" }) {
            val pad = 8.dp.toPx()
            val w = (size.width - 2 * pad).coerceAtLeast(1f)
            val h = (size.height - 2 * pad).coerceAtLeast(1f)
            for (i in 0..4) {
                val y = pad + h * i / 4f
                drawLine(grid, Offset(pad, y), Offset(pad + w, y), strokeWidth = 1.dp.toPx())
            }
            var previous: Offset? = null
            values.forEachIndexed { i, gpa ->
                if (gpa == null) previous = null else {
                    val x = if (values.size == 1) pad + w / 2 else pad + w * i / (values.size - 1)
                    val point = Offset(x, pad + h * (1f - (gpa / 4).toFloat()))
                    previous?.let { drawLine(color, it, point, 3.dp.toPx(), StrokeCap.Round) }
                    drawCircle(color, 4.dp.toPx(), point)
                    previous = point
                }
            }
        }
    }
    trimesters.zip(values).forEachIndexed { i, (term, gpa) ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("${i + 1}. ${term.name}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text(displayGpa(gpa), fontWeight = FontWeight.Medium)
        }
    }
}
