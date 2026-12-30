package com.ahmedimrankabir.cgpaplanner

import org.junit.Assert.*
import org.junit.Test

class AcademicEngineTest {
    private fun attempt(code: String, credits: Double, grade: Grade) =
        CourseAttempt(code = code, title = "Test course $code", credits = credits, grade = grade)

    private fun term(name: String, vararg courses: CourseAttempt) = Trimester(name = name, attempts = courses.toList())
    private fun data(vararg terms: Trimester) = PlannerData(trimesters = terms.toList())
    private val epsilon = 1e-9

    @Test fun allMarkBoundaries() {
        val boundaries = listOf(90 to Grade.A, 86 to Grade.A_MINUS, 82 to Grade.B_PLUS,
            78 to Grade.B, 74 to Grade.B_MINUS, 70 to Grade.C_PLUS, 66 to Grade.C,
            62 to Grade.C_MINUS, 58 to Grade.D_PLUS, 55 to Grade.D, 0 to Grade.F)
        for (marks in 0..100) {
            assertEquals(boundaries.first { marks >= it.first }.second, Grade.fromMarks(marks))
        }
        assertThrows(IllegalArgumentException::class.java) { Grade.fromMarks(-1) }
        assertThrows(IllegalArgumentException::class.java) { Grade.fromMarks(101) }
    }

    @Test fun exactGradePointsAndPassThreshold() {
        assertEquals(listOf(4.0,3.67,3.33,3.0,2.67,2.33,2.0,1.67,1.33,1.0,0.0,null),
            Grade.entries.map { it.points })
        assertTrue(Grade.D.passed)
        assertFalse(Grade.F.passed)
        assertFalse(Grade.I.passed)
    }

    @Test fun weightedTrimesterGpaIncludesFailedCredits() {
        val summary = AcademicEngine.trimesterGpa(term("T1",
            attempt("TEST-A", 3.0, Grade.A), attempt("TEST-B", 1.5, Grade.B_PLUS),
            attempt("TEST-C", 3.0, Grade.F)))
        assertEquals(16.995, summary.gradePoints, epsilon)
        assertEquals(7.5, summary.gpaCredits, epsilon)
        assertEquals(4.5, summary.earnedCredits, epsilon)
        assertEquals(16.995 / 7.5, summary.gpa!!, epsilon)
    }

    @Test fun cgpaWeightedAcrossTrimesters() {
        val record = data(term("T1", attempt("TEST-A", 3.0, Grade.A)),
            term("T2", attempt("TEST-B", 1.0, Grade.C)))
        val result = AcademicEngine.cgpa(record)
        assertEquals(3.5, result.gpa!!, epsilon)
        assertEquals(4.0, result.earnedCredits, epsilon)
    }

    @Test fun retakeBestCountsOnceButTermHistoryUnchanged() {
        val original = term("T1", attempt("test a", 3.0, Grade.F), attempt("OTHER", 3.0, Grade.B))
        val retake = term("T2", attempt("TESTA", 3.0, Grade.A))
        val record = data(original, retake)
        assertEquals(3, record.trimesters.sumOf { it.attempts.size })
        assertEquals(1.5, AcademicEngine.trimesterGpa(original).gpa!!, epsilon)
        assertEquals(4.0, AcademicEngine.trimesterGpa(retake).gpa!!, epsilon)
        val summary = AcademicEngine.cgpa(record)
        assertEquals(3.5, summary.gpa!!, epsilon)
        assertEquals(6.0, summary.gpaCredits, epsilon)
        assertEquals(6.0, summary.earnedCredits, epsilon)
    }

    @Test fun latestAttemptCanLowerGpaAndEarnedCredits() {
        val record = data(term("T1", attempt("TEST-A", 3.0, Grade.A)),
            term("T2", attempt("TEST-A", 3.0, Grade.F)))
        assertEquals(4.0, AcademicEngine.cgpa(record).gpa!!, epsilon)
        val latest = record.copy(settings = PlannerSettings(retakePolicy = RetakePolicy.LATEST))
        assertEquals(0.0, AcademicEngine.cgpa(latest).gpa!!, epsilon)
        assertEquals(0.0, AcademicEngine.cgpa(latest).earnedCredits, epsilon)
        assertFalse("TEST-A" in AcademicEngine.passedCodes(latest))
    }

    @Test fun incompleteExcludedAndDoesNotReplacePriorGrade() {
        val record = data(term("T1", attempt("TEST-A", 3.0, Grade.B)),
            term("T2", attempt("TEST-A", 3.0, Grade.I), attempt("TEST-B", 3.0, Grade.I)))
            .copy(settings = PlannerSettings(retakePolicy = RetakePolicy.LATEST))
        assertEquals(3.0, AcademicEngine.cgpa(record).gpa!!, epsilon)
        assertEquals(3.0, AcademicEngine.cgpa(record).gpaCredits, epsilon)
        assertNull(AcademicEngine.trimesterGpa(record.trimesters.last()).gpa)
        assertFalse("TEST-B" in AcademicEngine.passedCodes(record))
    }

    @Test fun emptyAndZeroCreditRecords() {
        assertNull(AcademicEngine.cgpa(PlannerData()).gpa)
        assertEquals(0.0, AcademicEngine.cgpa(PlannerData()).gpaCredits, epsilon)
        assertThrows(IllegalArgumentException::class.java) {
            Validation.attempt(attempt("TEST-A", 0.0, Grade.A))
        }
    }

    @Test fun targetFormulaAndUnreachableCase() {
        val record = data(term("T1", attempt("TEST-A", 12.0, Grade.B)))
        val feasible = AcademicEngine.target(record, 3.5, 12.0)
        assertEquals(4.0, feasible.requiredAverage, epsilon)
        assertTrue(feasible.reachable)
        val impossible = AcademicEngine.target(record, 4.0, 12.0)
        assertEquals(5.0, impossible.requiredAverage, epsilon)
        assertEquals(3.5, impossible.maximumCgpa, epsilon)
        assertFalse(impossible.reachable)
        assertThrows(IllegalArgumentException::class.java) { AcademicEngine.target(record, 3.5, 0.0) }
    }

    @Test fun targetWithNoHistory() {
        val result = AcademicEngine.target(PlannerData(), 3.25, 9.0)
        assertEquals(3.25, result.requiredAverage, epsilon)
        assertTrue(result.reachable)
    }

    @Test fun whatIfDoesNotMutateRecords() {
        val record = data(term("T1", attempt("TEST-A", 3.0, Grade.D)))
        val forecast = AcademicEngine.simulate(record, listOf(attempt("TEST-A", 3.0, Grade.A), attempt("TEST-B", 3.0, Grade.B)))
        assertEquals(3.5, forecast.gpa!!, epsilon)
        assertEquals(1.0, AcademicEngine.cgpa(record).gpa!!, epsilon)
        assertEquals(1, record.trimesters.size)
    }

    @Test fun prerequisitesRequireEveryPassedCourse() {
        val course = CurriculumCourse("TEST-C", "Synthetic example", 3.0, listOf("test a", "TEST-B"))
        val record = data(term("T1", attempt("TESTA", 3.0, Grade.D), attempt("TEST-B", 3.0, Grade.F)))
        assertFalse(AcademicEngine.prerequisitesPassed(course, AcademicEngine.passedCodes(record)))
        val fixed = record.copy(trimesters = record.trimesters + term("T2", attempt("TEST-B", 3.0, Grade.C)))
        assertTrue(AcademicEngine.prerequisitesPassed(course, AcademicEngine.passedCodes(fixed)))
    }

    @Test fun suggestionsPrioritizeFailedCoreThenRetakesAndRespectLimit() {
        val record = data(term("T1", attempt("TEST-F", 3.0, Grade.F),
            attempt("TEST-D", 3.0, Grade.D), attempt("TEST-B", 3.0, Grade.B)))
            .copy(curriculum = listOf(
                CurriculumCourse("TEST-F", "Failed core", 3.0),
                CurriculumCourse("TEST-D", "Passed low", 3.0),
                CurriculumCourse("TEST-B", "Passed", 3.0),
                CurriculumCourse("TEST-X", "Blocked", 3.0, listOf("TEST-F")),
                CurriculumCourse("TEST-Y", "New", 3.0)
            ))
        val plan = AcademicEngine.suggestions(record)
        assertTrue(plan.lighterLoad)
        assertEquals(9.0, plan.effectiveLimit, epsilon)
        assertEquals(listOf("TEST-F", "TEST-D", "TEST-B"), plan.suggestions.map { it.code })
        assertTrue(plan.totalCredits <= plan.effectiveLimit)
        assertFalse(plan.suggestions.any { it.code == "TEST-X" })
    }

    @Test fun courseUnlockPriorityBeforeRecommendedTrimester() {
        val record = PlannerData(settings = PlannerSettings(creditLimit = 3.0), curriculum = listOf(
            CurriculumCourse("TEST-1", "Early", 3.0, recommendedTrimester = 1),
            CurriculumCourse("TEST-2", "Unlocker", 3.0, recommendedTrimester = 2),
            CurriculumCourse("TEST-3", "Later A", 3.0, listOf("TEST-2")),
            CurriculumCourse("TEST-4", "Later B", 3.0, listOf("TEST-2"))
        ))
        assertEquals(listOf("TEST-2"), AcademicEngine.suggestions(record).suggestions.map { it.code })
    }

    @Test fun noCurriculumReturnsOnlyRetakes() {
        val record = data(term("T1", attempt("TEST-A", 3.0, Grade.F), attempt("TEST-B", 3.0, Grade.I)))
        assertEquals(listOf("TEST-A"), AcademicEngine.suggestions(record).suggestions.map { it.code })
    }

    @Test fun validateDuplicateAndCircularCurriculum() {
        assertThrows(IllegalArgumentException::class.java) {
            Validation.data(data(term("T1", attempt("TEST-A", 3.0, Grade.A), attempt("test-a", 3.0, Grade.B))))
        }
        assertThrows(IllegalArgumentException::class.java) {
            Validation.data(PlannerData(curriculum = listOf(
                CurriculumCourse("TEST-A", "A", 3.0, listOf("TEST-B")),
                CurriculumCourse("TEST-B", "B", 3.0, listOf("TEST-A"))
            )))
        }
    }
}
