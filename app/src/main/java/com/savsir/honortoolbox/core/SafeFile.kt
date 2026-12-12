package com.savsir.honortoolbox.core

import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException

/**
 * Whole-file reads and writes on top of [AtomicFile]: a write cut off by a crash, a kill or a full
 * disk leaves the previous file in place instead of a half-written one.
 */
object SafeFile {

    /** Replaces [file] with [text], or throws and leaves the old file untouched. */
    fun write(file: File, text: String) {
        file.parentFile?.mkdirs()
        val atomic = AtomicFile(file)
        val out = atomic.startWrite()
        try {
            out.write(text.toByteArray())
            atomic.finishWrite(out)
        } catch (e: Throwable) {
            atomic.failWrite(out)
            throw e
        }
    }

    /** The text of [file], or null when it does not exist. Rolls back a write that was cut off. */
    fun read(file: File): String? = try {
        AtomicFile(file).readFully().decodeToString()
    } catch (_: FileNotFoundException) {
        null
    }

    /** Deletes [file] and any backup [AtomicFile] keeps beside it. */
    fun delete(file: File) = AtomicFile(file).delete()
}
