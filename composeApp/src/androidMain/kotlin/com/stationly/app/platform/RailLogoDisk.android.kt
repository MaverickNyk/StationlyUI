package com.stationly.app.platform

import java.io.File

actual object RailLogoDisk {
    private fun dir(): File =
        File(AndroidAppContext.context.filesDir, "rail_logos").apply { if (!exists()) mkdirs() }

    actual fun read(name: String): ByteArray? = runCatching {
        File(dir(), name).takeIf { it.exists() && it.length() > 0L }?.readBytes()
    }.getOrNull()

    actual fun write(name: String, bytes: ByteArray) {
        runCatching {
            val tmp = File(dir(), "$name.part")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(File(dir(), name))) tmp.delete()
        }
    }

    actual fun keepOnly(prefix: String) {
        runCatching {
            dir().listFiles()?.forEach { f ->
                if (f.name.endsWith(".png") && !f.name.startsWith(prefix)) f.delete()
            }
        }
    }

    /** The widget draws in this process, from [com.stationly.app.ui.summary.components.RailOperatorLogos]. */
    actual fun shareMarks(marks: Map<String, Pair<String, Float>>) {}
}
