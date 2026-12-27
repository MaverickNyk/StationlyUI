package com.stationly.app.platform

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.writeToFile
import platform.posix.memcpy

/**
 * The train companies' logos on disk, as Android keeps them: the board shows
 * them at once, and offline, rather than names until every picture has
 * downloaded again on each launch (2026-12-21).
 *
 * In the app's Caches folder: the system may clear it, and the logos then
 * simply download again. The widget's copies of the board lettering go to the
 * App Group instead ([shareMarks]), as it cannot read this folder.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
actual object RailLogoDisk {
    private val dir: String? by lazy {
        val caches = NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true)
            .firstOrNull() as? String ?: return@lazy null
        "$caches/rail_logos".also {
            NSFileManager.defaultManager.createDirectoryAtPath(it, withIntermediateDirectories = true, attributes = null, error = null)
        }
    }

    actual fun read(name: String): ByteArray? = runCatching {
        val path = dir?.let { "$it/$name" } ?: return null
        val data = NSData.dataWithContentsOfFile(path) ?: return null
        val size = data.length.toInt()
        if (size == 0) return null
        ByteArray(size).also { out -> out.usePinned { memcpy(it.addressOf(0), data.bytes, data.length) } }
    }.getOrNull()

    actual fun write(name: String, bytes: ByteArray) {
        runCatching {
            val path = dir?.let { "$it/$name" } ?: return
            if (bytes.isEmpty()) return
            val data = bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }
            data.writeToFile(path, atomically = true)
        }
    }

    actual fun keepOnly(prefix: String) {
        runCatching {
            val d = dir ?: return
            val fm = NSFileManager.defaultManager
            fm.contentsOfDirectoryAtPath(d, error = null)?.forEach { entry ->
                val file = entry as? String ?: return@forEach
                if (file.endsWith(".png") && !file.startsWith(prefix)) fm.removeItemAtPath("$d/$file", error = null)
            }
        }
    }

    /**
     * The widget's own copies, in the App Group: `rail_marks/<CODE>.png` and
     * `rail_marks/marks.json` (`{"TL":{"letters":0.8}}`), read by the widget's
     * `RailMarkProvider`. Rewritten only when the set changes, which is once a
     * logo version, so an app run costs one small read.
     */
    actual fun shareMarks(marks: Map<String, Pair<String, Float>>) {
        runCatching {
            val from = dir ?: return
            val container = NSFileManager.defaultManager
                .containerURLForSecurityApplicationGroupIdentifier(com.stationly.core.platform.IosAppGroup.ID)
                ?.path ?: return
            val to = "$container/rail_marks"
            val fm = NSFileManager.defaultManager
            fm.createDirectoryAtPath(to, withIntermediateDirectories = true, attributes = null, error = null)
            // Only marks whose picture is on this phone: one listed without its file
            // would never be copied once it arrived, as the list would not change
            // (code review, 2026-12-27).
            val ready = marks.mapNotNull { (code, mark) -> read(mark.first)?.let { code to (mark to it) } }.toMap()
            val manifest = ready.entries.sortedBy { it.key }.joinToString(",", "{", "}") { (code, entry) ->
                val mark = entry.first
                "\"${code.filter { it.isLetterOrDigit() }}\":{\"letters\":${mark.second},\"file\":\"${mark.first.filter { it.isLetterOrDigit() || it in "._-" }}\"}"
            }
            val listPath = "$to/marks.json"
            val held = NSData.dataWithContentsOfFile(listPath)?.let { d ->
                ByteArray(d.length.toInt()).also { out -> if (out.isNotEmpty()) out.usePinned { memcpy(it.addressOf(0), d.bytes, d.length) } }.decodeToString()
            }
            if (held == manifest) return
            // Old copies first, so a company that lost its lettering does not keep a stale one.
            fm.contentsOfDirectoryAtPath(to, error = null)?.forEach { entry ->
                val file = entry as? String ?: return@forEach
                if (file.endsWith(".png")) fm.removeItemAtPath("$to/$file", error = null)
            }
            ready.forEach { (code, entry) ->
                val bytes = entry.second
                val data = bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }
                data.writeToFile("$to/${code.filter { it.isLetterOrDigit() }}.png", atomically = true)
            }
            val text = manifest.encodeToByteArray()
            text.usePinned { NSData.create(bytes = it.addressOf(0), length = text.size.toULong()) }
                .writeToFile(listPath, atomically = true)
        }
    }
}
