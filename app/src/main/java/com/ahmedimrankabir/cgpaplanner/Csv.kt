package com.ahmedimrankabir.cgpaplanner

import java.util.Locale

object Csv {
    // RFC 4180 quoting, CRLF/LF/CR, escaped double quotes and UTF-8 BOM.
    fun parse(input: String): List<List<String>> {
        val text = input.removePrefix("\uFEFF")
        val rows = mutableListOf<List<String>>()
        val row = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var closed = false
        var i = 0
        fun finishField() {
            row.add(field.toString())
            field.clear()
            closed = false
        }
        fun finishRow() {
            finishField()
            if (row.any { it.isNotBlank() }) rows.add(row.toList())
            row.clear()
        }
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' -> {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        field.append('"')
                        i++
                    } else { quoted = false; closed = true }
                }
                quoted -> field.append(c)
                c == ',' -> finishField()
                c == '\n' || c == '\r' -> {
                    finishRow()
                    if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                }
                c == '"' && field.isEmpty() && !closed -> quoted = true
                c == '"' || closed -> error("Malformed CSV near character ${i + 1}.")
                else -> field.append(c)
            }
            i++
        }
        require(!quoted) { "CSV contains an unclosed quoted field." }
        if (field.isNotEmpty() || row.isNotEmpty() || closed) finishRow()
        return rows
    }

    fun importCurriculum(input: String): List<CurriculumCourse> {
        val rows = parse(input)
        require(rows.isNotEmpty()) { "CSV is empty." }
        fun headerKey(s: String) = s.trim().lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }
        val header = rows.first().map(::headerKey)
        require(header.distinct().size == header.size) { "Duplicate CSV column name." }
        fun column(vararg aliases: String): Int {
            val index = header.indexOfFirst { it in aliases }
            require(index >= 0) { "Missing column: ${aliases.first()}." }
            return index
        }
        val code = column("code", "coursecode")
        val title = column("title", "coursetitle")
        val credits = column("credits", "credit")
        val prerequisites = column("prerequisites", "prerequisite")
        val type = column("coreelective", "type", "coursetype", "core")
        val recommended = column("recommendedtrimester", "trimester")
        val courses = rows.drop(1).mapIndexed { i, row ->
            try {
                require(row.size == header.size) { "Expected ${header.size} columns." }
                val rawType = row[type].trim().lowercase(Locale.ROOT)
                require(rawType in setOf("core", "elective")) { "Course type must be core or elective." }
                val rawTerm = row[recommended].trim()
                val course = CurriculumCourse(
                    code = row[code].trim(), title = row[title].trim(),
                    credits = row[credits].trim().toDoubleOrNull() ?: error("Invalid credits."),
                    prerequisites = splitPrerequisites(row[prerequisites]),
                    core = rawType == "core",
                    recommendedTrimester = if (rawTerm.isBlank()) null else rawTerm.toIntOrNull() ?: error("Invalid recommended trimester.")
                )
                Validation.curriculum(course)
                course
            } catch (e: Exception) {
                throw IllegalArgumentException("CSV data row ${i + 2}: ${e.message}", e)
            }
        }
        require(courses.isNotEmpty()) { "CSV has no course rows." }
        Validation.data(PlannerData(curriculum = courses))
        return courses
    }

    fun splitPrerequisites(raw: String): List<String> =
        raw.split(';', '|', ',').map { it.trim() }.filter { it.isNotEmpty() }

    private fun escape(value: String, spreadsheetSafe: Boolean): String {
        // Neutralize formula-like text before opening exported academic records in spreadsheets.
        val safe = if (spreadsheetSafe && value.trimStart().firstOrNull() in listOf('=', '+', '-', '@')) "'$value" else value
        return "\"" + safe.replace("\"", "\"\"") + "\""
    }

    fun exportRecords(data: PlannerData): String = buildString {
        val counted = AcademicEngine.countedAttempts(data).map { it.id }.toSet()
        append("trimester,code,title,credits,grade,marks,grade_point,counted_in_cgpa,earned_credit_counted\r\n")
        data.trimesters.forEach { term ->
            term.attempts.forEach { attempt ->
                val used = attempt.id in counted
                val fields = listOf(
                    term.name, attempt.code, attempt.title, attempt.credits.toString(),
                    attempt.grade.label, attempt.marks?.toString() ?: "",
                    attempt.grade.points?.let(::fmt) ?: "",
                    used.toString(), (used && attempt.grade.passed).toString()
                )
                append(fields.mapIndexed { i, v -> escape(v, i in 0..2) }.joinToString(","))
                append("\r\n")
            }
        }
    }
}
