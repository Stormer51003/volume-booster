package com.stormer.volumebooster

import android.app.Application
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

class CrashApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                File(filesDir, "last_crash.txt").writeText("Volume Booster crash:\n\n$sw")
            } catch (_: Exception) {}
            previous?.uncaughtException(thread, throwable)
        }
    }
}
