package com.ahmedimrankabir.cgpaplanner

import org.junit.Assert.*
import org.junit.Test

class CsvAndJsonTest {
    @Test fun parseQuotedFieldsAndBom() {
        val input = "\uFEFFcode,title,credits,prerequisites,core/elective,recommended trimester\r\n" +
            "TEST-A,\"A, with \"\"quotes\"\"\",3,,core,1\r\n" +
            "TEST-B,Example B,2.5,TEST-A,elective,2"
        val courses = Csv.importCurriculum(input)
        assertEquals("A, with \"quotes\"", courses[0].title)
        assertEquals(listOf("TEST-A"), courses[1].prerequisites)
        assertFalse(courses[1].core)
        assertEquals(2.5, courses[1].credits, 0.0)
    }

    @Test fun rejectMalformedCsvAndDuplicateCodes() {
        assertThrows(IllegalStateException::class.java) { Csv.parse("\"x\"bad") }
        assertThrows(IllegalArgumentException::class.java) { Csv.parse("\"unterminated") }
        val csv = "code,title,credits,prerequisites,core/elective,recommended trimester\n" +
            "TEST-A,Example,3,,core,1\ntest-a,Duplicate,3,,core,2"
        assertThrows(IllegalArgumentException::class.java) { Csv.importCurriculum(csv) }
    }

    @Test fun jsonRoundTripAndInvalidBackupRejected() {
        val original = PlannerData(profile = StudentProfile("Test", "ID", "Test Program", 120.0, 3.5),
            settings = PlannerSettings(RetakePolicy.LATEST, 12.0),
            trimesters = listOf(Trimester(name = "T1", attempts = listOf(
                CourseAttempt(code = "TEST-A", title = "Example", credits = 3.0, grade = Grade.A, marks = 90)
            ))))
        assertEquals(original, PlannerJson.decode(PlannerJson.encode(original)))
        assertThrows(IllegalArgumentException::class.java) { PlannerJson.decode("{}".toByteArray()) }
        assertThrows(IllegalArgumentException::class.java) { PlannerJson.encode(original.copy(schemaVersion = 2)) }
    }

    @Test fun csvExportRetainsAttemptHistory() {
        val first = CourseAttempt(code = "TEST-A", title = "=formula", credits = 3.0, grade = Grade.F)
        val second = first.copy(id = newId(), grade = Grade.A)
        val data = PlannerData(trimesters = listOf(Trimester(name = "T1", attempts = listOf(first)), Trimester(name = "T2", attempts = listOf(second))))
        val rows = Csv.parse(Csv.exportRecords(data))
        assertEquals(3, rows.size)
        assertEquals("'=formula", rows[1][2])
        assertEquals("false", rows[1][7])
        assertEquals("true", rows[2][7])
    }
}
