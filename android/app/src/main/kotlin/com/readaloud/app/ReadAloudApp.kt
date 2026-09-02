package com.readaloud.app

import android.app.Application

class ReadAloudApp : Application() {
    var pendingCrashReport: String? = null
        private set

    override fun onCreate() {
        super.onCreate()
        pendingCrashReport = CrashReporter.consumePending(this)
        CrashReporter.install(this)
    }

    fun clearPendingCrashReport() {
        pendingCrashReport = null
    }
}
