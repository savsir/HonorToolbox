package com.savsir.honortoolbox.features.wallpaper

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.IBinder
import android.os.Process
import android.util.Log
import androidx.annotation.StringRes
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.str
import org.lsposed.hiddenapibypass.HiddenApiBypass
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuBinderWrapper
import rikka.shizuku.SystemServiceHelper
import java.lang.reflect.Method

/** Which screen(s) a live wallpaper is bound to. */
enum class Target(@StringRes private val labelRes: Int) {
    BOTH(R.string.wallpaper_both), LOCK(R.string.wallpaper_lock), HOME(R.string.wallpaper_home);

    val label: String get() = str(labelRes)
}

/**
 * Binds any live wallpaper service to the lock screen, the home screen or both, through Shizuku.
 *
 * Why this exists: Honor/MagicOS never offers a third-party live wallpaper for the lock screen in
 * its picker, but its keyguard *does* render one once the service is bound as the lock component.
 * Binding a component for a specific screen needs `SET_WALLPAPER_COMPONENT`, a system-signature
 * permission a normal app cannot hold — but the ADB shell holds it, and Shizuku lets the app call
 * system services with that shell identity.
 *
 * Everything here is reflection because `IWallpaperManager` is hidden and the exact signature
 * differs across Android versions and OEM builds. The call is routed through [ShizukuBinderWrapper]
 * so the system sees the shell uid.
 */
object ShizukuWallpaperBinder {

    private const val TAG = "HtbWallpaper"
    sealed interface Result {
        data object Success : Result
        data object ShizukuUnavailable : Result
        data object PermissionDenied : Result
        /** [detail] is the full stack trace, for the diagnostics report. */
        data class Failed(val reason: String, val kind: FailureKind, val detail: String = "") : Result
    }

    /** Coarse cause of a failed bind, to show the user something more useful than an exception. */
    enum class FailureKind {
        /** The system refused the shell identity (the ROM restricts the call). */
        SECURITY,
        /** No setWallpaperComponent* signature this app understands on this build. */
        UNSUPPORTED,
        /** The system rejected the component itself (e.g. not a valid wallpaper service). */
        REJECTED,
        OTHER
    }

    internal fun isShizukuRunning(): Boolean =
        runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    internal fun isPermissionGranted(): Boolean {
        ShizukuManager.refresh()
        return ShizukuManager.status.value.isReady
    }

    /** Binds [component] to the [target] screen(s). Blocking IPC — call off the main thread. */
    fun apply(context: Context, component: ComponentName, target: Target): Result {
        if (!isShizukuRunning()) return Result.ShizukuUnavailable
        if (!isPermissionGranted()) return Result.PermissionDenied

        val service = SystemServiceHelper.getSystemService(Context.WALLPAPER_SERVICE)
            ?: return Result.Failed("wallpaper service handle is null", FailureKind.OTHER)
        val binder: IBinder = ShizukuBinderWrapper(service)

        return runCatching {
            exemptHiddenApis()
            val iwm = asInterface(binder)
            val pkg = shellPackage(context)
            val user = currentUserId()
            when (target) {
                Target.LOCK -> invokeSetComponent(iwm, component, pkg, WallpaperManager.FLAG_LOCK, user)
                Target.HOME -> invokeSetComponent(iwm, component, pkg, WallpaperManager.FLAG_SYSTEM, user)
                Target.BOTH -> {
                    // One call with both flags lets a single engine serve both screens, so the
                    // animation continues seamlessly from lock to home. Some builds reject the
                    // combined flag; then bind each screen on its own.
                    val both = WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK
                    val combined = runCatching { invokeSetComponent(iwm, component, pkg, both, user) }
                    if (combined.isFailure) {
                        Log.i(TAG, "combined flag rejected, binding screens separately", combined.exceptionOrNull())
                        invokeSetComponent(iwm, component, pkg, WallpaperManager.FLAG_SYSTEM, user)
                        invokeSetComponent(iwm, component, pkg, WallpaperManager.FLAG_LOCK, user)
                    }
                }
            }
            Result.Success
        }.getOrElse { t ->
            Log.w(TAG, "could not bind wallpaper via Shizuku", t)
            Result.Failed(
                reason = t.cause?.message ?: t.message ?: t.javaClass.simpleName,
                kind = classify(t),
                detail = t.stackTraceToString().take(MAX_DETAIL_CHARS)
            )
        }
    }

    /** Live wallpapers currently bound to each screen. */
    data class Current(val lock: ComponentName?, val home: ComponentName?, val lockKnown: Boolean)

    /**
     * Reads which live wallpaper each screen shows. The lock screen can only be read on API 34+;
     * below that [Current.lockKnown] is false and [Current.lock] is null.
     */
    fun current(context: Context): Current {
        val wm = WallpaperManager.getInstance(context)
        val home = runCatching { wm.wallpaperInfo?.component }.getOrNull()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return Current(lock = null, home = home, lockKnown = false)
        }
        val lockRead = runCatching { wm.getWallpaperInfo(WallpaperManager.FLAG_LOCK) }
        // No separate lock wallpaper means the lock screen mirrors the home screen
        val lock = lockRead.getOrNull()?.component ?: if (lockRead.isSuccess && !hasSeparateLock(wm)) home else null
        return Current(lock = lock, home = home, lockKnown = lockRead.isSuccess)
    }

    private fun hasSeparateLock(wm: WallpaperManager): Boolean =
        runCatching { wm.getWallpaperId(WallpaperManager.FLAG_LOCK) >= 0 }.getOrDefault(false)

    /** Removes the lock-screen wallpaper so the lock screen follows the home screen again. */
    fun clearLock(context: Context): Boolean = runCatching {
        WallpaperManager.getInstance(context).clear(WallpaperManager.FLAG_LOCK)
        true
    }.getOrElse {
        Log.w(TAG, "could not clear lock wallpaper", it)
        false
    }

    private fun classify(t: Throwable): FailureKind {
        val chain = generateSequence(t) { it.cause }.take(8).toList()
        return when {
            chain.any { it is SecurityException } -> FailureKind.SECURITY
            chain.any {
                it is NoSuchMethodException || it is ClassNotFoundException ||
                    it is NoSuchMethodError || it is NoClassDefFoundError
            } -> FailureKind.UNSUPPORTED
            chain.any { it is IllegalArgumentException } -> FailureKind.REJECTED
            else -> FailureKind.OTHER
        }
    }

    /**
     * Every setWallpaperComponent* signature on this build's IWallpaperManager, usable ones marked
     * with a check. For bug reports from ROMs whose signature this app does not know yet.
     */
    fun describeSetComponentMethods(): List<String> = runCatching {
        exemptHiddenApis()
        val cls = Class.forName("android.app.IWallpaperManager")
        val usable = setComponentCandidates(cls).map { it.first }.toSet()
        cls.methods
            .filter { it.name.startsWith("setWallpaperComponent") }
            .map { m ->
                val mark = if (m in usable) "✓" else "✗"
                "$mark ${m.name}(${m.parameterTypes.joinToString { it.simpleName }})"
            }
            .sorted()
    }.getOrElse { listOf("unavailable: ${it.javaClass.simpleName}: ${it.message}") }

    // --- reflection plumbing ------------------------------------------------

    @Volatile
    private var hiddenApisExempted = false

    /** Lifts the hidden-API restriction for the wallpaper AIDL, which some ROMs enforce strictly. */
    internal fun exemptHiddenApis() {
        if (hiddenApisExempted || Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        hiddenApisExempted = runCatching {
            HiddenApiBypass.addHiddenApiExemptions("Landroid/app/IWallpaperManager", "Landroid/app/wallpaper/")
        }.getOrDefault(false)
    }

    internal fun asInterface(binder: IBinder): Any {
        val stub = Class.forName("android.app.IWallpaperManager\$Stub")
        val asInterface = stub.getMethod("asInterface", IBinder::class.java)
        return asInterface.invoke(null, binder)
            ?: error("IWallpaperManager.asInterface returned null")
    }

    /**
     * Finds and calls the best matching setWallpaperComponent* method. Only signatures that take a
     * `which` flag are used; the older `setWallpaperComponent(ComponentName, String, int userId)`
     * always sets the home screen, so falling back to it would silently change the wrong screen.
     *  - setWallpaperComponentChecked(WallpaperDescription, String pkg, int which, int userId)  [A16+]
     *  - setWallpaperComponentChecked(ComponentName, String pkg, int which, int userId)
     *  - setWallpaperComponent(ComponentName, String pkg, int which, int userId)
     */
    private fun invokeSetComponent(
        iwm: Any,
        component: ComponentName,
        callingPackage: String,
        which: Int,
        userId: Int
    ) {
        var lastError: Throwable? = null
        for ((m, kind) in setComponentCandidates(iwm.javaClass)) {
            val first: Any = when (kind) {
                FirstArg.COMPONENT -> component
                FirstArg.DESCRIPTION -> buildDescription(component) ?: continue
            }
            try {
                m.invoke(iwm, first, callingPackage, which, userId)
                return
            } catch (t: Throwable) {
                lastError = t.cause ?: t
            }
        }
        throw lastError ?: NoSuchMethodException("no usable setWallpaperComponent* on IWallpaperManager")
    }

    /** What the first parameter of a usable setWallpaperComponent* signature is. */
    internal enum class FirstArg { COMPONENT, DESCRIPTION }

    /**
     * The setWallpaperComponent* methods of [cls] whose signature is one of those documented on
     * [invokeSetComponent], the Checked variants first.
     */
    internal fun setComponentCandidates(cls: Class<*>): List<Pair<Method, FirstArg>> =
        cls.methods
            .filter { it.name == "setWallpaperComponentChecked" || it.name == "setWallpaperComponent" }
            .mapNotNull { m -> firstArgKind(m.parameterTypes)?.let { m to it } }
            .sortedByDescending { it.first.name == "setWallpaperComponentChecked" }

    /** (ComponentName|WallpaperDescription, String, int which, int userId), or null for anything else. */
    internal fun firstArgKind(types: Array<Class<*>>): FirstArg? {
        if (types.size != 4) return null
        val intType = Int::class.javaPrimitiveType
        if (types[1] != String::class.java || types[2] != intType || types[3] != intType) return null
        return when {
            types[0] == ComponentName::class.java -> FirstArg.COMPONENT
            types[0].name == WALLPAPER_DESCRIPTION -> FirstArg.DESCRIPTION
            else -> null
        }
    }

    private fun buildDescription(component: ComponentName): Any? = runCatching {
        val builderClass = Class.forName("android.app.wallpaper.WallpaperDescription\$Builder")
        val builder = builderClass.getConstructor().newInstance()
        builderClass.getMethod("setComponent", ComponentName::class.java).invoke(builder, component)
        builderClass.getMethod("build").invoke(builder)
    }.getOrNull()

    /** A package name that belongs to the uid Shizuku runs as (shell or root), for the caller check. */
    internal fun shellPackage(context: Context): String {
        val uid = runCatching { Shizuku.getUid() }.getOrDefault(SHELL_UID)
        val fromPm = runCatching {
            context.packageManager.getPackagesForUid(uid)?.firstOrNull()
        }.getOrNull()
        return fromPm ?: if (uid == ROOT_UID) "android" else SHELL_PACKAGE
    }

    /** Same as the hidden UserHandle.myUserId(), without reflection. */
    internal fun currentUserId(): Int = Process.myUid() / PER_USER_RANGE

    private const val WALLPAPER_DESCRIPTION = "android.app.wallpaper.WallpaperDescription"
    private const val MAX_DETAIL_CHARS = 4_000
    private const val PER_USER_RANGE = 100_000
    private const val SHELL_UID = 2000
    private const val ROOT_UID = 0
    private const val SHELL_PACKAGE = "com.android.shell"
}
