package com.savsir.honortoolbox.features.media

import android.annotation.SuppressLint
import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import java.io.File
import java.io.FileDescriptor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Command-line entry point run with the shell identity through Shizuku:
 *
 *     CLASSPATH=<this apk> app_process /system/bin com.savsir.honortoolbox.features.media.VolumeKeyMain \
 *         <settings file> <log file> <device>...
 *
 * While the screen is off and music plays it takes the volume key [devices] for itself
 * (`EVIOCGRAB`), so Android never sees those presses and the volume does not move while a key is
 * held. A short press is handed back to Android on release as an injected volume key (shell
 * commands that set the volume are ignored on MagicOS), so it changes the volume as usual; a press
 * held for the
 * long-press time skips the track at once (volume up: next, down: previous). When the screen is
 * on or nothing plays, the devices are let go and the keys work as usual. A grab ends by itself
 * when this process dies, as its file descriptors close.
 *
 * The settings file holds the long-press time (ms) and is read again with each state check, so a
 * change applies without a restart; once it is deleted (turned off, or the app removed) the
 * devices are let go and this process ends. It runs on its own, also after MagicOS ended the app.
 *
 * Output to the app can't go through Shizuku's stdout pipe (it holds small output back), so
 * decisions are appended to the log file instead. Never calls System.exit, like [com.savsir
 * .honortoolbox.features.theme.OverlayMain]. Kept by name in proguard-rules.pro.
 */
object VolumeKeyMain {

    private const val EVIOCGRAB = 0x40044590
    private const val EV_KEY = 1
    private const val KEY_VOLUMEDOWN = 114
    private const val KEY_VOLUMEUP = 115

    /** How often the screen and music state is checked while nothing is grabbed. */
    private const val STATE_POLL_MS = 500L

    private const val DEFAULT_LONG_PRESS_MS = 600L

    /**
     * A press held longer than this counts as over: its release got lost, and the keys must not
     * stay taken for good.
     */
    private const val LOST_RELEASE_MS = 10_000L

    /** State checks in a row without the settings file before this process ends (~3 s). */
    private const val GONE_CHECKS = 6

    private lateinit var log: File

    @JvmStatic
    fun main(args: Array<String>) {
        try {
            val config = File(args[0])
            log = File(args[1])
            val devices = args.drop(2)
            trace("helper started for $devices")
            run(config, devices)
            trace("settings file gone, helper ends")
        } catch (t: Throwable) {
            if (::log.isInitialized) trace("helper failed: $t @ ${t.stackTrace.take(4).joinToString(" < ")}")
        }
    }

    /** Long-press time from [config], or null once the file is gone. */
    private fun readLongPress(config: File): Long? {
        if (!config.exists()) return null
        return runCatching { config.readText().trim().toLong() }.getOrDefault(DEFAULT_LONG_PRESS_MS)
    }

    private fun run(config: File, devices: List<String>) {
        var longPressMs = readLongPress(config) ?: DEFAULT_LONG_PRESS_MS
        var missingChecks = 0
        val size = 24 // struct input_event on a 64-bit system: timeval (2 longs), u16, u16, s32
        val buf = ByteArray(size * 16)
        val bb = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN)
        var grabbed = emptyList<FileDescriptor>()
        var heldCode = 0
        var heldSince = 0L
        var fired = false
        var lastStateCheck = 0L
        var want = false

        while (true) {
            val now = System.currentTimeMillis()
            if (now - lastStateCheck >= STATE_POLL_MS) {
                lastStateCheck = now
                val ms = readLongPress(config)
                // The file can be out of sight for a moment through the shared storage layer:
                // end only once it has stayed gone for a while
                missingChecks = if (ms == null) missingChecks + 1 else 0
                if (missingChecks >= GONE_CHECKS) {
                    grabbed.forEach { runCatching { Os.close(it) } }
                    return
                }
                if (ms != null) longPressMs = ms
                want = !isInteractive() && isMusicActive()
            }
            if (heldCode != 0 && now - heldSince >= LOST_RELEASE_MS) {
                trace("${name(heldCode)} was never released")
                heldCode = 0
            }
            // Never let go in the middle of a press: its release would reach nobody
            if (want && grabbed.isEmpty()) {
                grabbed = devices.mapNotNull(::grab)
                if (grabbed.isNotEmpty()) trace("grabbed ${grabbed.size} device(s)")
            } else if (!want && grabbed.isNotEmpty() && heldCode == 0) {
                grabbed.forEach { runCatching { Os.close(it) } }
                grabbed = emptyList()
                trace("released the devices")
            }
            if (grabbed.isEmpty()) {
                Thread.sleep(STATE_POLL_MS)
                continue
            }

            // Wake up for input, for the long-press time running out, and for the next state check
            var timeout = STATE_POLL_MS
            if (heldCode != 0 && !fired) timeout = minOf(timeout, (heldSince + longPressMs - now).coerceAtLeast(0))
            val polls = grabbed.map { fd -> StructPollfd().apply { this.fd = fd; events = OsConstants.POLLIN.toShort() } }
            val ready = runCatching { Os.poll(polls.toTypedArray(), timeout.toInt()) }.getOrDefault(0)

            val broken = OsConstants.POLLERR or OsConstants.POLLHUP or OsConstants.POLLNVAL
            if (ready > 0 && polls.any { it.revents.toInt() and broken != 0 }) {
                trace("an input device went away")
                grabbed.forEach { runCatching { Os.close(it) } }
                grabbed = emptyList()
                heldCode = 0
                Thread.sleep(STATE_POLL_MS)
                continue
            }
            if (ready > 0) {
                for (p in polls) {
                    if (p.revents.toInt() and OsConstants.POLLIN == 0) continue
                    val n = runCatching { Os.read(p.fd, buf, 0, buf.size) }.getOrDefault(0)
                    var off = 0
                    while (off + size <= n) {
                        val type = bb.getShort(off + 16).toInt() and 0xFFFF
                        val code = bb.getShort(off + 18).toInt() and 0xFFFF
                        val value = bb.getInt(off + 20)
                        off += size
                        if (type != EV_KEY || (code != KEY_VOLUMEUP && code != KEY_VOLUMEDOWN)) continue
                        when (value) {
                            1 -> if (heldCode == 0) {
                                heldCode = code
                                heldSince = System.currentTimeMillis()
                                fired = false
                            }
                            0 -> if (code == heldCode) {
                                val held = System.currentTimeMillis() - heldSince
                                if (!fired) {
                                    trace("${name(code)} short press ($held ms): volume step")
                                    volumeStep(code == KEY_VOLUMEUP)
                                }
                                heldCode = 0
                            }
                        }
                    }
                }
            }
            if (heldCode != 0 && !fired && System.currentTimeMillis() - heldSince >= longPressMs) {
                fired = true
                val command = if (heldCode == KEY_VOLUMEUP) "next" else "previous"
                trace("${name(heldCode)} held: dispatch $command")
                shell("cmd media_session dispatch $command")
            }
        }
    }

    /**
     * Opens [dev] and takes it for this process alone, or null when that fails. The hidden-API
     * block lint warns about applies to apps; this runs in the shell's app_process, which has no
     * target SDK and may call it (tried on the device).
     */
    @SuppressLint("BlockedPrivateApi")
    private fun grab(dev: String): FileDescriptor? = runCatching {
        val fd = Os.open(dev, OsConstants.O_RDONLY or OsConstants.O_NONBLOCK, 0)
        // Os.ioctlInt (hidden) passes a pointer to an int; any non-null argument means "grab"
        Os::class.java.getDeclaredMethod("ioctlInt", FileDescriptor::class.java, Int::class.javaPrimitiveType)
            .invoke(null, fd, EVIOCGRAB)
        fd
    }.onFailure { trace("could not grab $dev: $it") }.getOrNull()

    private fun name(code: Int) = if (code == KEY_VOLUMEUP) "KEY_VOLUMEUP" else "KEY_VOLUMEDOWN"

    /** True while the screen is on (or its state can't be read, so the keys are left alone). */
    private fun isInteractive(): Boolean = runCatching {
        val binder = Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java)
            .invoke(null, "power")
        val pm = Class.forName("android.os.IPowerManager\$Stub").getMethod("asInterface", android.os.IBinder::class.java)
            .invoke(null, binder)
        pm.javaClass.getMethod("isInteractive").invoke(pm) as Boolean
    }.getOrDefault(true)

    /** True while the music stream plays. */
    private fun isMusicActive(): Boolean = runCatching {
        Class.forName("android.media.AudioSystem").getMethod("isStreamActive", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
            .invoke(null, 3, 0) as Boolean
    }.getOrDefault(false)

    /**
     * Gives a short press back to Android: injects a volume key press, which the system handles
     * like the real key (one volume step). Injected events don't come through the grabbed devices.
     * Falls back to `input keyevent` when the input manager can't be reached.
     */
    private fun volumeStep(up: Boolean) {
        val keyCode = if (up) android.view.KeyEvent.KEYCODE_VOLUME_UP else android.view.KeyEvent.KEYCODE_VOLUME_DOWN
        val injected = runCatching {
            val im = runCatching {
                Class.forName("android.hardware.input.InputManagerGlobal").getMethod("getInstance").invoke(null)
            }.getOrNull() ?: Class.forName("android.hardware.input.InputManager").getMethod("getInstance").invoke(null)
            val inject = im.javaClass.getMethod("injectInputEvent", android.view.InputEvent::class.java, Int::class.javaPrimitiveType)
            val now = android.os.SystemClock.uptimeMillis()
            for (action in intArrayOf(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.ACTION_UP)) {
                val event = android.view.KeyEvent(
                    now, now, action, keyCode, 0, 0, android.view.KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
                    android.view.KeyEvent.FLAG_FROM_SYSTEM, android.view.InputDevice.SOURCE_KEYBOARD,
                )
                check(inject.invoke(im, event, 0) as Boolean) { "injectInputEvent refused" }
            }
        }.onFailure { trace("inject failed: $it") }.isSuccess
        if (!injected) shell("input keyevent $keyCode")
    }

    /** Runs [command] in the background, so the key loop never waits for it. */
    private fun shell(command: String) {
        Thread {
            runCatching {
                val p = Runtime.getRuntime().exec(arrayOf("sh", "-c", command))
                p.waitFor()
                if (p.exitValue() != 0) trace("$command: exit ${p.exitValue()}")
            }.onFailure { trace("$command failed: $it") }
        }.start()
    }

    @Synchronized
    private fun trace(message: String) {
        runCatching {
            if (log.length() > 64 * 1024) log.delete()
            log.appendText("${SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(Date())} [helper] $message\n")
        }
    }
}
