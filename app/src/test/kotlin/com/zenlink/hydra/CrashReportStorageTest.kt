package com.zenlink.hydra

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashReportStorageTest {
    @Test
    fun writesReplacesAndClearsReport() {
        val directory = Files.createTempDirectory("hydra-crash-test").toFile()
        try {
            val file = File(directory, "last-crash.txt")
            assertTrue(CrashReportStorage.write(file, "first report"))
            assertEquals("first report", CrashReportStorage.read(file))

            assertTrue(CrashReportStorage.write(file, "replacement report"))
            assertEquals("replacement report", CrashReportStorage.read(file))

            assertTrue(CrashReportStorage.clear(file))
            assertFalse(file.exists())
            assertEquals(null, CrashReportStorage.read(file))
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun reportStorageEnforcesMaximumSize() {
        val directory = Files.createTempDirectory("hydra-crash-size-test").toFile()
        try {
            val file = File(directory, "last-crash.txt")
            val report = "x".repeat(CrashReportStorage.MAX_REPORT_CHARS + 100)

            assertTrue(CrashReportStorage.write(file, report))
            assertEquals(CrashReportStorage.MAX_REPORT_CHARS, CrashReportStorage.read(file)?.length)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun uncaughtExceptionReportIncludesDeviceAndStackDetails() {
        val report = CrashReportFormatter.uncaughtException(
            timestamp = "2026-12-08 12:00:00 CET",
            appVersion = "0.1.0-debug",
            packageName = "com.zenlink.hydra.debug",
            device = "Example Phone",
            androidVersion = "16 (API 36)",
            threadName = "main",
            throwable = IllegalStateException("database startup failure"),
        )

        assertTrue(report.contains("HYDRA local crash report"))
        assertTrue(report.contains("Example Phone"))
        assertTrue(report.contains("IllegalStateException: database startup failure"))
        assertTrue(report.contains("Thread: main"))
    }

    @Test
    fun previousProcessReportNotesWhenNoSystemTraceIsAvailable() {
        val report = CrashReportFormatter.previousProcessExit(
            timestamp = "2026-12-08 12:00:00 CET",
            appVersion = "0.1.0-debug",
            packageName = "com.zenlink.hydra.debug",
            device = "Example Phone",
            androidVersion = "16 (API 36)",
            reason = "Native crash",
            description = null,
            systemTrace = null,
        )

        assertTrue(report.contains("Exit reason: Native crash"))
        assertTrue(report.contains("Android did not provide a system trace"))
    }
}
