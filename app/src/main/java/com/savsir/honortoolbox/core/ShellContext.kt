package com.savsir.honortoolbox.core

import android.annotation.SuppressLint
import android.content.Context

/** What an app's start does and a bare app_process lacks, then a context as the shell's package. */
@SuppressLint("PrivateApi", "BlockedPrivateApi", "DiscouragedPrivateApi")
fun createShellContext(): Context {
    // Newer Android versions only; without it system services can't be reached there
    runCatching {
        val memory = Class.forName("com.android.internal.os.ApplicationSharedMemory")
        memory.getMethod("setInstance", memory).invoke(null, memory.getMethod("create").invoke(null))
    }
    val activityThread = Class.forName("android.app.ActivityThread")
    val instance = activityThread.getMethod("systemMain").invoke(null)
    runCatching {
        activityThread.getDeclaredMethod("initializeMainlineModules").apply { isAccessible = true }.invoke(null)
    }
    val system = activityThread.getMethod("getSystemContext").invoke(instance) as Context
    return system.createPackageContext("com.android.shell", 0)
}
