package com.bananaflow.depthstudio

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Keeps the last crash: when the app closes because of an error, the error is written to a
 * file and shown at the next launch, so the user can copy it and send it to the developer.
 */
object CrashLog {
    private const val FILE = "last_crash.txt"

    fun install(context: Context) {
        val file = File(context.filesDir, FILE)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
                val version = runCatching {
                    context.packageManager.getPackageInfo(context.packageName, 0).versionName
                }.getOrNull()
                file.writeText(
                    "Depth Studio $version・Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})・" +
                        "${Build.MANUFACTURER} ${Build.MODEL}\n" +
                        "${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}・thread ${thread.name}\n\n" +
                        trace.take(12_000),
                )
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** The report of the last crash (once; the file is removed). */
    fun takeReport(context: Context): String? {
        val file = File(context.filesDir, FILE)
        if (!file.exists()) return null
        val text = runCatching { file.readText() }.getOrNull()
        file.delete()
        return text?.takeIf { it.isNotBlank() }
    }
}
