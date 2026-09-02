package com.readaloud.app

import android.app.Application
import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CrashReporter {
    private const val TAG = "ReadAloudCrash"
    private const val CRASH_FILE = "last_crash.txt"
    private const val BREADCRUMB_FILE = "tts_breadcrumb.txt"
    private const val MAX_BREADCRUMBS = 40

    fun install(app: Application) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            writeJavaCrash(app, thread, throwable)
            if (previous != null) {
                previous.uncaughtException(thread, throwable)
            } else {
                android.os.Process.killProcess(android.os.Process.myPid())
            }
        }
    }

    fun breadcrumb(context: Context, event: String) {
        val line = "${timestamp()} $event"
        Log.i(TAG, line)
        runCatching {
            val file = File(context.applicationContext.filesDir, BREADCRUMB_FILE)
            val lines = if (file.exists()) file.readLines().toMutableList() else mutableListOf()
            lines.add(line)
            val trimmed = if (lines.size > MAX_BREADCRUMBS) {
                lines.takeLast(MAX_BREADCRUMBS)
            } else {
                lines
            }
            file.writeText(trimmed.joinToString("\n") + "\n")
        }
    }

    fun clearBreadcrumbs(context: Context) {
        runCatching { File(context.applicationContext.filesDir, BREADCRUMB_FILE).delete() }
    }

    fun consumePending(context: Context): String? {
        val dir = context.applicationContext.filesDir
        val crashFile = File(dir, CRASH_FILE)
        val crumbFile = File(dir, BREADCRUMB_FILE)
        val crash = crashFile.takeIf { it.exists() }?.readText()?.trim().orEmpty()
        val crumbs = crumbFile.takeIf { it.exists() }?.readText()?.trim().orEmpty()
        crashFile.delete()
        crumbFile.delete()

        return when {
            crash.isNotEmpty() -> crash
            crumbs.contains("speak.chunk") -> buildString {
                appendLine("Read Aloud suspected native/process kill")
                appendLine(deviceHeader())
                appendLine()
                appendLine("No Java exception. Process died while a TTS breadcrumb was open.")
                appendLine("Usually a native TextToSpeech crash.")
                appendLine()
                appendLine("Last breadcrumbs:")
                appendLine(crumbs)
            }
            else -> null
        }
    }

    private fun writeJavaCrash(context: Context, thread: Thread, throwable: Throwable) {
        val report = buildString {
            appendLine("Read Aloud Java crash")
            appendLine(deviceHeader())
            appendLine("thread: ${thread.name}")
            appendLine("time: ${timestamp()}")
            appendLine()
            appendLine(stackTraceOf(throwable))
            appendLine()
            appendLine("Last breadcrumbs:")
            val crumbs = runCatching {
                File(context.filesDir, BREADCRUMB_FILE).takeIf { it.exists() }?.readText()
            }.getOrNull()
            appendLine(crumbs?.trim().orEmpty().ifEmpty { "(none)" })
        }
        Log.e(TAG, report, throwable)
        runCatching {
            File(context.filesDir, CRASH_FILE).writeText(report)
        }
    }

    private fun deviceHeader(): String = buildString {
        appendLine("device: ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("sdk: ${Build.VERSION.SDK_INT} (${Build.VERSION.RELEASE})")
        appendLine("fingerprint: ${Build.FINGERPRINT}")
    }

    private fun stackTraceOf(throwable: Throwable): String {
        val writer = StringWriter()
        throwable.printStackTrace(PrintWriter(writer))
        return writer.toString()
    }

    private fun timestamp(): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
}
