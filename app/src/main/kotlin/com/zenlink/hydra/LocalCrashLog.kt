package com.zenlink.hydra

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.Process
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.system.exitProcess

/** File-backed report storage. Kept free of Android dependencies so the persistence is unit-testable. */
internal object CrashReportStorage {
    const val MAX_REPORT_CHARS = 96_000

    fun write(target: File, report: String): Boolean {
        return try {
            val parent = target.parentFile ?: return false
            if (!parent.exists() && !parent.mkdirs()) return false

            val temporary = File(parent, "${target.name}.tmp")
            FileOutputStream(temporary).use { output ->
                output.write(report.take(MAX_REPORT_CHARS).toByteArray(Charsets.UTF_8))
                output.fd.sync()
            }
            try {
                Files.move(
                    temporary.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun read(target: File): String? = try {
        if (!target.isFile) null else target.bufferedReader().use { it.readText().take(MAX_REPORT_CHARS) }
    } catch (_: Exception) {
        null
    }

    fun clear(target: File): Boolean {
        val temporary = File(target.parentFile, "${target.name}.tmp")
        val reportRemoved = !target.exists() || target.delete()
        val temporaryRemoved = !temporary.exists() || temporary.delete()
        return reportRemoved && temporaryRemoved
    }
}

/** Plain formatting helpers used by both the uncaught-exception handler and tests. */
internal object CrashReportFormatter {
    fun uncaughtException(
        timestamp: String,
        appVersion: String,
        packageName: String,
        device: String,
        androidVersion: String,
        threadName: String,
        throwable: Throwable,
    ): String {
        val stack = StringWriter().also { throwable.printStackTrace(PrintWriter(it)) }.toString()
        val header = header(timestamp, appVersion, packageName, device, androidVersion) +
            "Source: uncaught Java/Kotlin exception\nThread: $threadName\n\n"
        return limit(header, stack)
    }

    fun previousProcessExit(
        timestamp: String,
        appVersion: String,
        packageName: String,
        device: String,
        androidVersion: String,
        reason: String,
        description: String?,
        systemTrace: String?,
    ): String {
        val header = header(timestamp, appVersion, packageName, device, androidVersion) +
            "Source: Android previous-process diagnostics\nExit reason: $reason\n" +
            (description?.takeIf(String::isNotBlank)?.let { "Description: $it\n" } ?: "") + "\n"
        val trace = systemTrace?.takeIf(String::isNotBlank)
            ?: "Android did not provide a system trace for this process exit.\n"
        return limit(header, trace)
    }

    private fun header(
        timestamp: String,
        appVersion: String,
        packageName: String,
        device: String,
        androidVersion: String,
    ) = buildString {
        appendLine("HYDRA local crash report")
        appendLine("Occurred: $timestamp")
        appendLine("App version: $appVersion")
        appendLine("Package: $packageName")
        appendLine("Device: $device")
        appendLine("Android: $androidVersion")
    }

    private fun limit(header: String, body: String): String {
        val remaining = CrashReportStorage.MAX_REPORT_CHARS - header.length
        if (body.length <= remaining) return header + body
        val marker = "\n[Report truncated at ${CrashReportStorage.MAX_REPORT_CHARS} characters]\n"
        return header + body.take((remaining - marker.length).coerceAtLeast(0)) + marker
    }
}

/** Installs at Application startup and stores diagnostics only in app-private internal storage. */
internal object LocalCrashLog {
    private const val REPORT_FILE = "hydra-last-crash.txt"
    private const val PREFERENCES = "hydra-local-crash-diagnostics"
    private const val LAST_CAPTURED_EXIT = "last_captured_exit_timestamp"
    private const val MAX_TRACE_BYTES = 64 * 1024
    private val handlerInstalled = AtomicBoolean(false)

    fun install(application: Application) {
        if (!handlerInstalled.compareAndSet(false, true)) return
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val report = CrashReportFormatter.uncaughtException(
                    timestamp = timestamp(System.currentTimeMillis()),
                    appVersion = appVersion(application),
                    packageName = application.packageName,
                    device = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
                    androidVersion = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                    threadName = thread.name,
                    throwable = throwable,
                )
                CrashReportStorage.write(reportFile(application), report)
            }

            if (previousHandler != null) {
                previousHandler.uncaughtException(thread, throwable)
            } else {
                Process.killProcess(Process.myPid())
                exitProcess(10)
            }
        }
    }

    /** Captures native crashes/ANRs from Android's exit history when the Java handler did not run. */
    fun capturePreviousProcessExit(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val activityManager = context.getSystemService(ActivityManager::class.java) ?: return
        val exitInfo = runCatching {
            activityManager.getHistoricalProcessExitReasons(context.packageName, 0, 10)
                .filter(::isReportableExit)
                .maxByOrNull(ApplicationExitInfo::getTimestamp)
        }.getOrNull() ?: return

        val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        if (exitInfo.timestamp <= preferences.getLong(LAST_CAPTURED_EXIT, 0L)) return

        val saved = if (read(context) == null) {
            val trace = readTrace(exitInfo)
            val report = CrashReportFormatter.previousProcessExit(
                timestamp = timestamp(exitInfo.timestamp),
                appVersion = appVersion(context),
                packageName = context.packageName,
                device = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
                androidVersion = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                reason = reasonName(exitInfo.reason),
                description = exitInfo.description,
                systemTrace = trace,
            )
            CrashReportStorage.write(reportFile(context), report)
        } else {
            true
        }

        if (saved) {
            preferences.edit().putLong(LAST_CAPTURED_EXIT, exitInfo.timestamp).apply()
        }
    }

    fun read(context: Context): String? = CrashReportStorage.read(reportFile(context))

    fun clear(context: Context): Boolean = CrashReportStorage.clear(reportFile(context))

    private fun reportFile(context: Context) = File(context.filesDir, REPORT_FILE)

    @Suppress("DEPRECATION")
    private fun appVersion(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "unknown"
    }.getOrDefault("unknown")

    private fun isReportableExit(info: ApplicationExitInfo): Boolean =
        info.reason == ApplicationExitInfo.REASON_CRASH ||
            info.reason == ApplicationExitInfo.REASON_CRASH_NATIVE ||
            info.reason == ApplicationExitInfo.REASON_ANR ||
            info.reason == ApplicationExitInfo.REASON_INITIALIZATION_FAILURE

    private fun reasonName(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_CRASH -> "Java/Kotlin crash"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "Native crash"
        ApplicationExitInfo.REASON_ANR -> "Application not responding (ANR)"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "Application initialization failure"
        else -> "Other process exit ($reason)"
    }

    private fun readTrace(info: ApplicationExitInfo): String? = runCatching {
        val input = info.traceInputStream ?: return@runCatching null
        input.use { stream ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(4 * 1024)
            var total = 0
            while (total < MAX_TRACE_BYTES) {
                val count = stream.read(buffer, 0, minOf(buffer.size, MAX_TRACE_BYTES - total))
                if (count <= 0) break
                output.write(buffer, 0, count)
                total += count
            }
            output.toString(Charsets.UTF_8.name())
        }
    }.getOrNull()

    private fun timestamp(time: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US).format(Date(time))
}
