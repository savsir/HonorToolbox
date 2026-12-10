package com.savsir.honortoolbox.features.theme

import android.os.Build
import android.os.IBinder
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method

/**
 * Talks to the overlay service (`IOverlayManager.commit`) to register, enable and unregister
 * fabricated overlays. Runs inside [OverlayMain], i.e. in a process started through Shizuku with
 * the shell (or root) identity: a normal app cannot even look the overlay service up, SELinux
 * hides it, and `cmd overlay fabricate` refuses everyone but root.
 *
 * The service accepts the shell uid as long as the overlay is owned by one of its packages
 * ([OWNER]). Everything is reflection: FabricatedOverlay.Builder, OverlayManagerTransaction and
 * IOverlayManager are hidden, and their shape changed between Android 12, 13 and 14.
 */
internal object OverlayCore {

    /** The package that owns overlays fabricated with the shell (or root) identity. */
    const val OWNER = "com.android.shell"

    /** Fabricated overlays are registered for every user; enabling them is per user. */
    private const val USER_SYSTEM = 0
    private const val PKG = "android.content.om"

    /** TypedValue.TYPE_INT_COLOR_ARGB8. */
    private const val TYPE_INT_COLOR_ARGB8 = 0x1c

    private val INT = Int::class.javaPrimitiveType

    /** Registers overlay [name] on [target] with one colour [resource] set to [argb], then enables it. */
    fun fabricateColor(target: String, name: String, resource: String, argb: Int, config: String?) {
        exemptHiddenApis()
        val service = overlayService()
        val overlay = buildOverlay(name, target, resource, argb, config)
        val id = overlay.javaClass.getMethod("getIdentifier").invoke(overlay)!!
        // Two commits: some releases reject enabling an overlay registered in the same transaction.
        commit(service, transaction { register(it, overlay) })
        commit(service, transaction { setEnabled(it, id, true) })
    }

    /** Unregisters the fabricated overlay [id] (`owner:name`), which removes it for every user. */
    fun remove(id: String) {
        exemptHiddenApis()
        val service = overlayService()
        val identifier = Class.forName("$PKG.OverlayIdentifier")
            .getMethod("fromString", String::class.java).invoke(null, id)!!
        commit(service, transaction { tx ->
            tx.javaClass.methods
                .first { it.name == "unregisterFabricatedOverlay" && it.parameterTypes.size == 1 }
                .invoke(tx, identifier)
        })
    }

    /** "Type: message" of the root cause, without reflection wrappers. */
    fun describe(t: Throwable): String {
        val cause = generateSequence(t) { it.cause }.lastOrNull { it !is InvocationTargetException } ?: t
        return "${cause.javaClass.simpleName}: ${cause.message ?: ""}".trim()
    }

    // --- IOverlayManager ---------------------------------------------------------

    private fun overlayService(): Any {
        val binder = Class.forName("android.os.ServiceManager")
            .getMethod("getService", String::class.java).invoke(null, "overlay") as IBinder?
            ?: error("overlay servisi bulunamadı (uid ${android.os.Process.myUid()})")
        return Class.forName("$PKG.IOverlayManager\$Stub")
            .getMethod("asInterface", IBinder::class.java).invoke(null, binder)!!
    }

    private fun commit(service: Any, transaction: Any) {
        service.javaClass.methods
            .first { it.name == "commit" && it.parameterTypes.size == 1 }
            .invoke(service, transaction)
    }

    // --- FabricatedOverlay -----------------------------------------------------

    private fun buildOverlay(name: String, target: String, resource: String, argb: Int, config: String?): Any {
        // Android 12–14: hidden FabricatedOverlay.Builder(owningPackage, name, targetPackage).
        runCatching { Class.forName("$PKG.FabricatedOverlay\$Builder") }.getOrNull()?.let { builderClass ->
            val builder = builderClass.getConstructor(String::class.java, String::class.java, String::class.java)
                .newInstance(OWNER, name, target)
            setResourceValue(builder, resource, TYPE_INT_COLOR_ARGB8, argb, config)
            return builderClass.getMethod("build").invoke(builder)!!
        }
        // Android 14+ public API: FabricatedOverlay(name, target) plus the hidden owner setter.
        val overlayClass = Class.forName("$PKG.FabricatedOverlay")
        val overlay = overlayClass.getConstructor(String::class.java, String::class.java).newInstance(name, target)
        overlayClass.getMethod("setOwningPackage", String::class.java).invoke(overlay, OWNER)
        setResourceValue(overlay, resource, TYPE_INT_COLOR_ARGB8, argb, config)
        return overlay
    }

    /** Calls setResourceValue(name, type, value[, config]) on a FabricatedOverlay or its Builder. */
    private fun setResourceValue(receiver: Any, resource: String, type: Int, value: Int, config: String?) {
        val methods = receiver.javaClass.methods.filter { it.name == "setResourceValue" }
        val withConfig = methods.firstOrNull { it.paramsAre(String::class.java, INT, INT, String::class.java) }
        val plain = methods.firstOrNull { it.paramsAre(String::class.java, INT, INT) }
        when {
            withConfig != null -> withConfig.invoke(receiver, resource, type, value, config)
            config != null -> error("Bu Android sürümü açık/koyu temaya ayrı renk desteklemiyor")
            plain != null -> plain.invoke(receiver, resource, type, value)
            else -> error("setResourceValue bulunamadı")
        }
    }

    // --- OverlayManagerTransaction ---------------------------------------------

    /** Builds a transaction; [fill] receives the Builder (Android 12–14) or the transaction itself. */
    private fun transaction(fill: (Any) -> Unit): Any {
        val builderClass = runCatching { Class.forName("$PKG.OverlayManagerTransaction\$Builder") }.getOrNull()
        if (builderClass != null) {
            val builder = builderClass.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
            fill(builder)
            return builderClass.getMethod("build").invoke(builder)!!
        }
        val txClass = Class.forName("$PKG.OverlayManagerTransaction")
        val tx: Any = runCatching { txClass.getMethod("newInstance").invoke(null) }.getOrNull()
            ?: txClass.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
        fill(tx)
        return tx
    }

    private fun register(receiver: Any, overlay: Any) {
        receiver.javaClass.methods
            .first { it.name == "registerFabricatedOverlay" && it.parameterTypes.size == 1 }
            .invoke(receiver, overlay)
    }

    private fun setEnabled(receiver: Any, id: Any, enabled: Boolean) {
        val methods = receiver.javaClass.methods.filter { it.name == "setEnabled" }
        val withUser = methods.firstOrNull { it.parameterTypes.size == 3 && it.parameterTypes[2] == INT }
        if (withUser != null) withUser.invoke(receiver, id, enabled, USER_SYSTEM)
        else methods.first { it.parameterTypes.size == 2 }.invoke(receiver, id, enabled)
    }

    // --- plumbing ----------------------------------------------------------------

    @Volatile
    private var exempted = false

    private fun exemptHiddenApis() {
        if (exempted || Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        exempted = runCatching {
            HiddenApiBypass.addHiddenApiExemptions("Landroid/content/om/", "Landroid/os/ServiceManager")
        }.getOrDefault(false)
    }

    private fun Method.paramsAre(vararg types: Class<*>?): Boolean = parameterTypes.contentEquals(types)
}
