package com.ahmedimrankabir.cgpaplanner

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.io.FileNotFoundException

object PlannerJson {
    private val json = Json { prettyPrint = true; encodeDefaults = true; ignoreUnknownKeys = false }
    fun encode(data: PlannerData): ByteArray {
        val bytes = json.encodeToString(Validation.data(data)).toByteArray(Charsets.UTF_8)
        require(bytes.size <= MAX_DOCUMENT_BYTES) { "Data exceeds the 8 MiB storage limit." }
        return bytes
    }
    fun decode(bytes: ByteArray): PlannerData {
        require(bytes.size <= MAX_DOCUMENT_BYTES) { "File exceeds the 8 MiB limit." }
        // Require an explicit version rather than interpreting unrelated JSON as an empty backup.
        val root = json.parseToJsonElement(bytes.toString(Charsets.UTF_8))
        require(root is kotlinx.serialization.json.JsonObject &&
            root.keys.containsAll(listOf("schemaVersion", "profile", "settings", "trimesters", "curriculum"))) {
            "Not a CGPA Planner backup."
        }
        return Validation.data(json.decodeFromString<PlannerData>(bytes.toString(Charsets.UTF_8)))
    }
}

fun InputStream.readLimited(): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    var total = 0
    while (true) {
        val read = read(buffer)
        if (read < 0) break
        total += read
        require(total <= MAX_DOCUMENT_BYTES) { "File exceeds the 8 MiB limit." }
        output.write(buffer, 0, read)
    }
    return output.toByteArray()
}

class PlannerStore(private val context: Context) {
    private val file = File(context.filesDir, "planner.json")
    private val atomic = AtomicFile(file)

    @Synchronized
    fun load(): PlannerData {
        return try {
            atomic.openRead().use { PlannerJson.decode(it.readLimited()) }
        } catch (e: FileNotFoundException) {
            if (file.exists() || File(file.path + ".bak").exists() || File(file.path + ".new").exists()) throw e
            PlannerData()
        }
    }

    @Synchronized
    fun save(data: PlannerData) {
        val bytes = PlannerJson.encode(data)
        val stream = atomic.startWrite()
        try {
            stream.write(bytes)
            stream.flush()
            stream.fd.sync()
            atomic.finishWrite(stream)
        } catch (e: Exception) {
            atomic.failWrite(stream)
            throw e
        }
        // AtomicFile may log filesystem failures rather than throw; confirm committed bytes.
        check(atomic.openRead().use { it.readLimited() }.contentEquals(bytes)) { "Atomic write could not be verified." }
    }

    fun readUri(uri: Uri): ByteArray =
        (context.contentResolver.openInputStream(uri) ?: error("Cannot open selected file.")).use { it.readLimited() }

    fun writeUri(uri: Uri, bytes: ByteArray) {
        (context.contentResolver.openOutputStream(uri, "wt") ?: error("Cannot write selected file.")).use { it.write(bytes) }
    }

    fun exportPdf(uri: Uri, data: PlannerData) {
        (context.contentResolver.openOutputStream(uri, "wt") ?: error("Cannot write selected PDF.")).use {
            PdfReport.write(data, it)
        }
    }
}

object PdfReport {
    fun write(data: PlannerData, output: OutputStream) {
        val document = PdfDocument()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(31, 55, 56); textSize = 11f }
        val margin = 42f
        val width = 595
        val height = 842
        var pageNo = 0
        var page: PdfDocument.Page? = null
        var y = 0f

        fun closePage() {
            page?.let {
                paint.textSize = 9f
                paint.typeface = Typeface.DEFAULT
                it.canvas.drawText("Unofficial planning report  |  Page $pageNo", margin, height - 25f, paint)
                document.finishPage(it)
                page = null
            }
        }

        fun startPage() {
            closePage()
            pageNo++
            page = document.startPage(PdfDocument.PageInfo.Builder(width, height, pageNo).create())
            paint.textSize = 14f
            paint.typeface = Typeface.DEFAULT_BOLD
            page!!.canvas.drawText(APP_NAME, margin, 38f, paint)
            y = 66f
        }

        fun line(text: String, bold: Boolean = false) {
            if (page == null) startPage()
            var remaining = text
            do {
                if (y > height - 58f) startPage()
                paint.textSize = if (bold) 12f else 10.5f
                paint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                val count = paint.breakText(remaining, true, width - 2 * margin, null).coerceAtLeast(1).coerceAtMost(remaining.length)
                val split = if (count < remaining.length) remaining.take(count).lastIndexOf(' ').takeIf { it > 0 } ?: count else count
                page!!.canvas.drawText(remaining.take(split), margin, y, paint)
                y += 16f
                remaining = remaining.drop(split).trimStart()
            } while (remaining.isNotEmpty())
        }

        try {
            startPage()
            val summary = AcademicEngine.cgpa(data)
            val selected = AcademicEngine.countedAttempts(data).map { it.id }.toSet()
            line("Academic summary", true)
            line("Name: ${data.profile.name.ifBlank { "Not set" }}")
            line("Student ID: ${data.profile.studentId.ifBlank { "Not set" }}")
            line("Program: ${data.profile.program.ifBlank { "Not set" }}")
            line("CGPA: ${displayGpa(summary.gpa)}  |  Target: ${fmt(data.profile.targetCgpa)}")
            line("GPA credits: ${creditText(summary.gpaCredits)}  |  Grade points: ${fmt(summary.gradePoints)}")
            line("Earned credits: ${creditText(summary.earnedCredits)}  |  Required: ${if (data.profile.requiredCredits > 0) creditText(data.profile.requiredCredits) else "Not set"}")
            if (data.profile.requiredCredits > 0) {
                line("Remaining credits: ${creditText(kotlin.math.max(0.0, data.profile.requiredCredits - summary.earnedCredits))}")
            }
            line("Retake policy: ${data.settings.retakePolicy.label}")
            line("Minimum CGPA requirement: 2.00")
            y += 8f
            line("Course history", true)
            if (data.trimesters.isEmpty()) line("No trimesters recorded.")
            data.trimesters.forEach { term ->
                y += 6f
                line("${term.name}  |  GPA: ${displayGpa(AcademicEngine.trimesterGpa(term).gpa)}", true)
                if (term.attempts.isEmpty()) line("No courses.")
                term.attempts.forEach { course ->
                    val state = when {
                        course.grade == Grade.I -> "incomplete"
                        course.id in selected -> "counts in CGPA"
                        else -> "history only"
                    }
                    line("${course.code} — ${course.title} | ${creditText(course.credits)} cr | ${course.grade.label}${course.marks?.let { " ($it)" } ?: ""} | $state")
                }
            }
            y += 8f
            line("Disclaimer", true)
            line(DISCLAIMER)
            closePage()
            document.writeTo(output)
        } finally {
            closePage()
            document.close()
        }
    }
}
