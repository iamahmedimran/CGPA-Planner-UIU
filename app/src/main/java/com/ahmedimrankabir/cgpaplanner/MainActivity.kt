package com.ahmedimrankabir.cgpaplanner

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { PlannerTheme { PlannerApp() } }
    }
}

private val Light = lightColorScheme(
    primary = Color(0xFF006B60), onPrimary = Color.White,
    primaryContainer = Color(0xFFB9F2E2), onPrimaryContainer = Color(0xFF00201B),
    secondary = Color(0xFF45645E), tertiary = Color(0xFF97550C),
    background = Color(0xFFF7FAF8), surface = Color(0xFFF7FAF8),
    surfaceVariant = Color(0xFFDBE7E3), onSurface = Color(0xFF172521),
    onSurfaceVariant = Color(0xFF40514C)
)
private val Dark = darkColorScheme(
    primary = Color(0xFF93D8CA), primaryContainer = Color(0xFF005047),
    secondary = Color(0xFFA9CCC4), tertiary = Color(0xFFFFB96C)
)

@Composable
fun PlannerTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}

private enum class Destination(val label: String, val glyph: String) {
    HOME("Home", "⌂"), RECORDS("Records", "▤"), PLAN("Plan", "◎"),
    COURSES("Courses", "▦"), PROFILE("Profile", "●")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlannerApp(vm: PlannerViewModel = viewModel()) {
    var destination by rememberSaveable { mutableStateOf(Destination.HOME.name) }
    val selected = Destination.valueOf(destination)
    var confirmRecovery by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let(vm::backup) }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::restore) }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { it?.let(vm::exportCsv) }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { it?.let(vm::exportPdf) }
    val importCsv = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::importCurriculum) }
    LaunchedEffect(vm.notice) {
        vm.notice?.let {
            snackbar.showSnackbar(it, duration = SnackbarDuration.Long)
            vm.clearNotice()
        }
    }
    if (confirmRecovery) ConfirmDialog("Restore backup?", "A valid backup will replace the unreadable local records. Continue only if you have selected the backup you want to keep.", "Choose backup", { confirmRecovery = false }) {
        restore.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
    }
    Scaffold(
        topBar = {
            TopAppBar(title = {
                Column {
                    Text("CGPA Planner", fontWeight = FontWeight.Bold)
                    Text("For UIU Students", style = MaterialTheme.typography.labelMedium)
                }
            }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface))
        },
        bottomBar = {
            NavigationBar {
                Destination.entries.forEach { dest ->
                    NavigationBarItem(
                        selected = selected == dest,
                        onClick = { destination = dest.name },
                        icon = { Text(dest.glyph, style = MaterialTheme.typography.titleLarge) },
                        label = { Text(dest.label) }
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            vm.loadError?.let { error ->
                ElevatedCard(Modifier.fillMaxWidth().padding(12.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(error, color = MaterialTheme.colorScheme.error)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = vm::load, enabled = !vm.busy) { Text("Retry") }
                            OutlinedButton(onClick = { confirmRecovery = true }, enabled = !vm.busy) { Text("Restore backup") }
                        }
                    }
                }
            }
            if (vm.loadError == null) {
                val canEdit = !vm.busy
                Box(Modifier.weight(1f)) {
                    when (selected) {
                        Destination.HOME -> Dashboard(vm.data, goRecords = { destination = Destination.RECORDS.name })
                        Destination.RECORDS -> RecordsScreen(vm.data, canEdit, vm::save)
                        Destination.PLAN -> PlanningScreen(vm.data, vm.expected, canEdit, vm::setExpected)
                        Destination.COURSES -> CurriculumScreen(vm.data, canEdit, vm::save) {
                            importCsv.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/vnd.ms-excel", "application/octet-stream"))
                        }
                        Destination.PROFILE -> ProfileScreen(
                            vm.data, canEdit, vm::save,
                            backup = { backup.launch("cgpa-planner-backup.json") },
                            restore = { restore.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                            csv = { csv.launch("cgpa-course-history.csv") },
                            pdf = { pdf.launch("cgpa-academic-report.pdf") }
                        )
                    }
                }
            }
        }
    }
}
