package com.ahmedimrankabir.cgpaplanner

import kotlin.math.max
import kotlin.math.min

data class GpaSummary(val gradePoints: Double, val gpaCredits: Double, val earnedCredits: Double) {
    val gpa: Double? get() = if (gpaCredits > 0) gradePoints / gpaCredits else null
}

data class TargetResult(val requiredAverage: Double, val reachable: Boolean, val maximumCgpa: Double)

data class Suggestion(val code: String, val title: String, val credits: Double, val reason: String, val possibleGain: Double)
data class SuggestionPlan(val suggestions: List<Suggestion>, val effectiveLimit: Double, val lighterLoad: Boolean, val totalCredits: Double)

object AcademicEngine {
    // Trimester list order is chronological; an incomplete attempt never replaces a completed grade.
    fun countedAttempts(data: PlannerData): List<CourseAttempt> {
        val grouped = linkedMapOf<String, CourseAttempt>()
        data.trimesters.flatMap { it.attempts }.filter { it.grade.points != null }.forEach { attempt ->
            val key = codeKey(attempt.code)
            val previous = grouped[key]
            if (previous == null || data.settings.retakePolicy == RetakePolicy.LATEST ||
                attempt.grade.points!! >= previous.grade.points!!
            ) grouped[key] = attempt
        }
        return grouped.values.toList()
    }

    fun summarize(attempts: List<CourseAttempt>): GpaSummary {
        val completed = attempts.filter { it.grade.points != null }
        return GpaSummary(
            completed.sumOf { it.credits * it.grade.points!! },
            completed.sumOf { it.credits },
            completed.filter { it.grade.passed }.sumOf { it.credits }
        )
    }

    fun trimesterGpa(trimester: Trimester): GpaSummary = summarize(trimester.attempts)
    fun cgpa(data: PlannerData): GpaSummary = summarize(countedAttempts(data))
    fun passedCodes(data: PlannerData): Set<String> = countedAttempts(data).filter { it.grade.passed }.map { codeKey(it.code) }.toSet()
    fun prerequisitesPassed(course: CurriculumCourse, passed: Set<String>): Boolean =
        course.prerequisites.all { codeKey(it) in passed }

    fun target(data: PlannerData, target: Double, newCredits: Double): TargetResult {
        require(target.isFinite() && target in 0.0..4.0) { "Target must be between 0 and 4." }
        Validation.credits(newCredits, "Planned new credits", 1000.0)
        val current = cgpa(data)
        val required = (target * (current.gpaCredits + newCredits) - current.gradePoints) / newCredits
        val maximum = (current.gradePoints + 4.0 * newCredits) / (current.gpaCredits + newCredits)
        return TargetResult(required, required <= 4.0, maximum)
    }

    fun simulate(data: PlannerData, expected: List<CourseAttempt>): GpaSummary {
        val changed = data.copy(trimesters = data.trimesters + Trimester(name = "What-if", attempts = expected))
        Validation.data(changed)
        return cgpa(changed)
    }

    fun suggestions(data: PlannerData): SuggestionPlan {
        val current = cgpa(data)
        val belowMinimum = current.gpa?.let { it < MIN_DEGREE_CGPA } ?: false
        val belowGoal = current.gpa?.let { it < data.profile.targetCgpa || belowMinimum } ?: false
        // A conservative local planning heuristic, not an official UIU credit restriction.
        val limit = if (belowMinimum) min(data.settings.creditLimit, 9.0) else data.settings.creditLimit
        val counted = countedAttempts(data).associateBy { codeKey(it.code) }
        val passed = passedCodes(data)
        val pending = data.trimesters.flatMap { it.attempts }.associateBy { codeKey(it.code) }
            .filterValues { it.grade == Grade.I }.keys
        val curriculum = data.curriculum.associateBy { codeKey(it.code) }
        data class Candidate(val suggestion: Suggestion, val priority: Int, val unlocks: Int, val trimester: Int)
        val candidates = mutableListOf<Candidate>()

        fun retakeGain(code: String, credits: Double): Double {
            val old = current.gpa ?: return 0.0
            val previous = counted[codeKey(code)]
            // Replacing the selected attempt with an A using this proposed credit value.
            val pts = current.gradePoints - (previous?.let { it.credits * it.grade.points!! } ?: 0.0) + credits * 4.0
            val den = current.gpaCredits - (previous?.credits ?: 0.0) + credits
            return if (den > 0) max(0.0, pts / den - old) else 0.0
        }

        fun countUnlocked(key: String): Int = data.curriculum.count { later ->
            val laterKey = codeKey(later.code)
            laterKey !in passed && laterKey !in pending && laterKey != key &&
                !prerequisitesPassed(later, passed) && prerequisitesPassed(later, passed + key)
        }

        if (curriculum.isEmpty()) {
            counted.values.forEach { prior ->
                if (codeKey(prior.code) in pending) return@forEach
                val gain = retakeGain(prior.code, prior.credits)
                if (prior.grade == Grade.F || (belowGoal && prior.grade != Grade.A && gain > 1e-10)) {
                    candidates += Candidate(
                        Suggestion(prior.code, prior.title, prior.credits,
                            if (prior.grade == Grade.F) "Failed course; retake to earn credit. Prerequisites not available."
                            else "Potential CGPA improvement; prerequisites not available.", gain),
                        if (prior.grade == Grade.F) 0 else 1, 0, Int.MAX_VALUE
                    )
                }
            }
        } else {
            curriculum.forEach { (key, course) ->
                if (key in pending || !prerequisitesPassed(course, passed)) return@forEach
                val previous = counted[key]
                val gain = if (previous != null) retakeGain(course.code, course.credits) else 0.0
                val unlocks = countUnlocked(key)
                val recommended = course.recommendedTrimester ?: Int.MAX_VALUE
                val candidate = when {
                    course.core && previous?.grade == Grade.F ->
                        Candidate(Suggestion(course.code, course.title, course.credits, "Failed core course; prioritize earning credit.", gain), 0, unlocks, recommended)
                    previous != null && previous.grade != Grade.A && belowGoal && gain > 1e-10 ->
                        Candidate(Suggestion(course.code, course.title, course.credits, "Retake: potential CGPA gain +${fmt(gain)} if graded A.", gain), 1, unlocks, recommended)
                    key in passed -> null
                    unlocks > 0 -> Candidate(Suggestion(course.code, course.title, course.credits, "Passing this course would unlock $unlocks additional eligible course(s).", gain), 2, unlocks, recommended)
                    else -> Candidate(Suggestion(course.code, course.title, course.credits,
                        if (recommended == Int.MAX_VALUE) "Remaining course; prerequisites passed."
                        else "Recommended trimester $recommended; prerequisites passed.", gain), 3, 0, recommended)
                }
                candidate?.let(candidates::add)
            }
        }
        val ordered = candidates.sortedWith(compareBy<Candidate> { it.priority }
            .thenByDescending { if (it.priority == 1) it.suggestion.possibleGain else 0.0 }
            .thenByDescending { if (it.priority == 2) it.unlocks else 0 }
            .thenBy { it.trimester }
            .thenBy { codeKey(it.suggestion.code) })
        var total = 0.0
        val selected = ordered.mapNotNull {
            if (total + it.suggestion.credits <= limit + 1e-9) {
                total += it.suggestion.credits
                it.suggestion
            } else null
        }
        return SuggestionPlan(selected, limit, belowMinimum, total)
    }
}
