package com.aethergui.app.core

import java.io.File
import java.io.FileOutputStream

/**
 * Crash-safe text persistence for the JSON stores (profiles, subscriptions,
 * health verdicts, usage counters).
 *
 * The old stores wrote straight over their file with writeText(): a process
 * kill, battery pull or disk-full mid-write left a truncated document, and
 * the next start decoded it as "empty" - every saved config silently gone.
 * Now the new document lands in `<name>.tmp`, is flushed to disk, the
 * previous good document is copied to `<name>.bak`, and only then is the
 * temp file renamed over the target (rename is atomic on the same
 * filesystem). Readers try the main file first and fall back to the backup,
 * so one torn write can never empty a store.
 */
object AtomicFile {

    fun backupOf(file: File): File = File(file.parentFile, file.name + ".bak")

    private fun tempOf(file: File): File = File(file.parentFile, file.name + ".tmp")

    /** Writes [text] to [file] atomically, keeping the previous content as
     *  `<name>.bak`. Returns false when nothing could be written; the old
     *  file is left untouched in that case. */
    @Synchronized
    fun write(file: File, text: String): Boolean = runCatching {
        file.parentFile?.mkdirs()
        val tmp = tempOf(file)
        FileOutputStream(tmp).use { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
            out.flush()
            runCatching { out.channel.force(true) }
        }
        if (file.exists() && file.length() > 0) {
            runCatching { file.copyTo(backupOf(file), overwrite = true) }
        }
        if (!tmp.renameTo(file)) {
            // Some filesystems refuse rename-over; fall back to a copy, the
            // backup above still guards the previous document.
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
        true
    }.getOrDefault(false)

    /** Binary twin of [write] for encrypted blobs (emergency vault). */
    @Synchronized
    fun writeBytes(file: File, bytes: ByteArray): Boolean = runCatching {
        file.parentFile?.mkdirs()
        val tmp = tempOf(file)
        FileOutputStream(tmp).use { out ->
            out.write(bytes)
            out.flush()
            runCatching { out.channel.force(true) }
        }
        if (file.exists() && file.length() > 0) {
            runCatching { file.copyTo(backupOf(file), overwrite = true) }
        }
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
        true
    }.getOrDefault(false)

    /** Candidate documents for reading: main file first, then the backup.
     *  Blank/missing entries are skipped. */
    fun readCandidates(file: File): List<String> =
        listOf(file, backupOf(file)).mapNotNull { candidate ->
            runCatching {
                if (candidate.exists()) candidate.readText().takeIf { it.isNotBlank() } else null
            }.getOrNull()
        }

    /** Decodes the first candidate [decode] accepts; null when none do. */
    fun <T> readDecoded(file: File, decode: (String) -> T): T? {
        for (candidate in readCandidates(file)) {
            runCatching { return decode(candidate) }
        }
        return null
    }
}
