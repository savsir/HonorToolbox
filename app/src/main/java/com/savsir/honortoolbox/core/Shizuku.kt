package com.savsir.honortoolbox.core

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

/** Where Shizuku stands for this app, from "not installed" to "ready to run shell commands". */
enum class ShizukuStatus {
    NOT_INSTALLED,
    /** Installed but its service is not running (MagicOS kills it on every reboot). */
    NOT_RUNNING,
    /** Shizuku older than v11 uses a permission model this app does not support. */
    OUTDATED,
    PERMISSION_NEEDED,
    READY;

    val isReady: Boolean get() = this == READY
}

/**
 * Tracks the Shizuku binder and permission and exposes the result as a [StateFlow], so every screen
 * can show a "start Shizuku" hint instead of failing commands one by one.
 */
object ShizukuManager {

    const val PACKAGE = "moe.shizuku.privileged.api"
    const val DOWNLOAD_URL = "https://shizuku.rikka.app/download/"
    private const val PERMISSION_REQUEST_CODE = 7341

    private lateinit var appContext: Context

    /** Path of this app's base APK, used as the classpath of helper processes run with app_process. */
    val apkPath: String get() = appContext.applicationInfo.sourceDir
    private val _status = MutableStateFlow(ShizukuStatus.NOT_RUNNING)
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    private val binderReceived = Shizuku.OnBinderReceivedListener { refresh() }
    private val binderDead = Shizuku.OnBinderDeadListener { refresh() }
    private val permissionResult = Shizuku.OnRequestPermissionResultListener { _, _ -> refresh() }

    fun init(context: Context) {
        appContext = context.applicationContext
        Shizuku.addBinderReceivedListenerSticky(binderReceived)
        Shizuku.addBinderDeadListener(binderDead)
        Shizuku.addRequestPermissionResultListener(permissionResult)
        refresh()
    }

    fun refresh() {
        _status.value = compute()
    }

    private fun compute(): ShizukuStatus {
        val running = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!running) return if (isInstalled()) ShizukuStatus.NOT_RUNNING else ShizukuStatus.NOT_INSTALLED
        if (runCatching { Shizuku.isPreV11() }.getOrDefault(true)) return ShizukuStatus.OUTDATED
        val granted = runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        return if (granted) ShizukuStatus.READY else ShizukuStatus.PERMISSION_NEEDED
    }

    fun isInstalled(): Boolean = runCatching {
        appContext.packageManager.getPackageInfo(PACKAGE, 0)
        true
    }.getOrDefault(false)

    fun requestPermission() {
        runCatching { Shizuku.requestPermission(PERMISSION_REQUEST_CODE) }
    }

    /** "shell" or "root", depending on how the Shizuku service was started. */
    fun serviceUid(): Int? = runCatching { Shizuku.getUid() }.getOrNull()

    fun serviceVersion(): Int? = runCatching { Shizuku.getVersion() }.getOrNull()

    fun launchIntent(): Intent? = appContext.packageManager.getLaunchIntentForPackage(PACKAGE)

    /**
     * Waits until the binder reaches this process. In a freshly started process (a Quick Settings
     * tile, for example) it arrives asynchronously through ShizukuProvider.
     */
    suspend fun awaitReady(timeoutMs: Long = 3_000): Boolean {
        refresh()
        if (status.value.isReady) return true
        if (runCatching { Shizuku.pingBinder() }.getOrDefault(false)) return false
        val received = CompletableDeferred<Unit>()
        val listener = Shizuku.OnBinderReceivedListener { received.complete(Unit) }
        Shizuku.addBinderReceivedListener(listener)
        try {
            if (!runCatching { Shizuku.pingBinder() }.getOrDefault(false)) {
                withTimeoutOrNull(timeoutMs) { received.await() }
            }
        } finally {
            Shizuku.removeBinderReceivedListener(listener)
        }
        refresh()
        return status.value.isReady
    }
}
