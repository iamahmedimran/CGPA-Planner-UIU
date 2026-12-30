package com.ahmedimrankabir.cgpaplanner

import kotlinx.serialization.Serializable
import java.util.Locale
import java.util.UUID

const val APP_NAME = "CGPA Planner for UIU Students"
const val DISCLAIMER = "This is an unofficial planning tool. Results and suggestions are estimates based on data you enter. Official grades, CGPA and course requirements are those issued by United International University. Consult your academic advisor before registration."
const val MIN_DEGREE_CGPA = 2.0
const val MAX_DOCUMENT_BYTES = 8 * 1024 * 1024

fun newId(): String = UUID.randomUUID().toString()
fun codeKey(code: String): String = code.trim().uppercase(Locale.ROOT).replace(Regex("\\s+"), "")
fun fmt(value: Double): String = String.format(Locale.ROOT, "%.2f", value)
fun displayGpa(value: Double?): String = value?.let(::fmt) ?: "—"
fun creditText(value: Double): String = if (value % 1.0 == 0.0) value.toLong().toString() else fmt(value)

@Serializable
enum class Grade(val label: String, val points: Double?, val minimumMark: Int?) {
    A("A", 4.00, 90),
    A_MINUS("A-", 3.67, 86),
    B_PLUS("B+", 3.33, 82),
    B("B", 3.00, 78),
    B_MINUS("B-", 2.67, 74),
    C_PLUS("C+", 2.33, 70),
    C("C", 2.00, 66),
    C_MINUS("C-", 1.67, 62),
    D_PLUS("D+", 1.33, 58),
    D("D", 1.00, 55),
    F("F", 0.00, 0),
    I("I", null, null);

    val passed: Boolean get() = (points ?: -1.0) >= 1.0

    companion object {
        fun fromMarks(marks: Int): Grade {
            require(marks in 0..100) { "Marks must be an integer from 0 to 100." }
            return entries.first { it.minimumMark != null && marks >= it.minimumMark }
        }
    }
}

@Serializable
enum class RetakePolicy(val label: String) {
    BEST("Best completed grade"), LATEST("Latest completed grade")
}

@Serializable
data class StudentProfile(
    val name: String = "",
    val studentId: String = "",
    val program: String = "",
    val requiredCredits: Double = 0.0,
    val targetCgpa: Double = 3.0
)

@Serializable
data class PlannerSettings(
    val retakePolicy: RetakePolicy = RetakePolicy.BEST,
    val creditLimit: Double = 15.0
)

@Serializable
data class CourseAttempt(
    val id: String = newId(),
    val code: String,
    val title: String,
    val credits: Double,
    val grade: Grade,
    val marks: Int? = null
)

@Serializable
data class Trimester(
    val id: String = newId(),
    val name: String,
    val attempts: List<CourseAttempt> = emptyList()
)

@Serializable
data class CurriculumCourse(
    val code: String,
    val title: String,
    val credits: Double,
    val prerequisites: List<String> = emptyList(),
    val core: Boolean = true,
    val recommendedTrimester: Int? = null
)

@Serializable
data class PlannerData(
    val schemaVersion: Int = 1,
    val profile: StudentProfile = StudentProfile(),
    val settings: PlannerSettings = PlannerSettings(),
    val trimesters: List<Trimester> = emptyList(),
    val curriculum: List<CurriculumCourse> = emptyList()
)

object Validation {
    private fun text(value: String, field: String, required: Boolean = true, max: Int = 200) {
        require(!required || value.isNotBlank()) { "$field is required." }
        require(value.length <= max) { "$field must be at most $max characters." }
        require(value.none { it.isISOControl() }) { "$field contains unsupported control characters." }
    }

    fun credits(value: Double, field: String = "Credits", max: Double = 30.0) {
        require(value.isFinite() && value > 0 && value <= max) {
            "$field must be greater than 0 and at most ${creditText(max)}."
        }
    }

    fun profile(profile: StudentProfile) {
        text(profile.name, "Name", false)
        text(profile.studentId, "Student ID", false)
        text(profile.program, "Program", false)
        require(profile.requiredCredits.isFinite() && profile.requiredCredits in 0.0..1000.0) {
            "Required credits must be between 0 and 1000 (0 = not set)."
        }
        require(profile.targetCgpa.isFinite() && profile.targetCgpa in 0.0..4.0) {
            "Target CGPA must be between 0 and 4."
        }
    }

    fun attempt(attempt: CourseAttempt) {
        text(attempt.id, "Attempt ID", max = 100)
        text(attempt.code, "Course code", max = 40)
        text(attempt.title, "Course title")
        credits(attempt.credits)
        attempt.marks?.let {
            require(Grade.fromMarks(it) == attempt.grade) { "Marks and letter grade do not match." }
        }
    }

    fun curriculum(course: CurriculumCourse) {
        text(course.code, "Course code", max = 40)
        text(course.title, "Course title")
        credits(course.credits)
        course.prerequisites.forEach { text(it, "Prerequisite code", max = 40) }
        val keys = course.prerequisites.map(::codeKey)
        require(keys.distinct().size == keys.size) { "Duplicate prerequisites for ${course.code}." }
        require(codeKey(course.code) !in keys) { "A course cannot require itself." }
        course.recommendedTrimester?.let { require(it in 1..100) { "Recommended trimester must be from 1 to 100." } }
    }

    fun data(data: PlannerData): PlannerData {
        require(data.schemaVersion == 1) { "Unsupported backup schema version." }
        profile(data.profile)
        credits(data.settings.creditLimit, "Credit limit", 60.0)
        require(data.trimesters.map { it.id }.distinct().size == data.trimesters.size) { "Duplicate trimester ID." }
        val allIds = mutableSetOf<String>()
        data.trimesters.forEach { trimester ->
            text(trimester.id, "Trimester ID", max = 100)
            text(trimester.name, "Trimester name", max = 80)
            require(trimester.attempts.map { codeKey(it.code) }.distinct().size == trimester.attempts.size) {
                "A course may appear only once in a trimester. Use a later trimester for a retake."
            }
            trimester.attempts.forEach {
                attempt(it)
                require(allIds.add(it.id)) { "Duplicate attempt ID." }
            }
        }
        data.curriculum.forEach(::curriculum)
        val indexed = data.curriculum.associateBy { codeKey(it.code) }
        require(indexed.size == data.curriculum.size) { "Duplicate curriculum course code." }
        // Unknown prerequisite codes are allowed, but are never treated as passed automatically.
        // Iterative topological check avoids stack overflow on long prerequisite chains.
        val incoming = indexed.keys.associateWith { 0 }.toMutableMap()
        val dependents = mutableMapOf<String, MutableList<String>>()
        indexed.forEach { (key, course) ->
            course.prerequisites.map(::codeKey).filter { it in indexed }.forEach { prerequisite ->
                incoming[key] = incoming.getValue(key) + 1
                dependents.getOrPut(prerequisite) { mutableListOf() }.add(key)
            }
        }
        val ready = ArrayDeque(incoming.filterValues { it == 0 }.keys)
        var processed = 0
        while (ready.isNotEmpty()) {
            val key = ready.removeFirst()
            processed++
            dependents[key].orEmpty().forEach { dependent ->
                val remaining = incoming.getValue(dependent) - 1
                incoming[dependent] = remaining
                if (remaining == 0) ready.addLast(dependent)
            }
        }
        require(processed == indexed.size) { "Curriculum contains a circular prerequisite." }
        return data
    }
}
