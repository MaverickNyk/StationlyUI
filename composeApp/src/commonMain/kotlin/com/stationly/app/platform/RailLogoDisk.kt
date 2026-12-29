package com.stationly.app.platform

/**
 * A small on-device store for the train company logos and their list
 * (RailOperatorLogos), so the logos are there instantly and offline instead of
 * downloading again every time the app starts.
 */
expect object RailLogoDisk {
    fun read(name: String): ByteArray?
    fun write(name: String, bytes: ByteArray)
    /** Deletes every stored logo whose name does not start with [prefix] (an older version's). */
    fun keepOnly(prefix: String)

    /**
     * Hands the board's one-colour company lettering (each company's name in
     * its own letters, as the home board's company tabs draw it) to a home
     * screen widget that cannot read the app's own files: iOS, whose widget is
     * another process. [marks] is company code to the stored picture's name
     * and [RailLogoArt.letters][com.stationly.app.ui.summary.components.RailLogoArt.letters].
     * Nothing on Android, whose widget draws inside the app.
     */
    fun shareMarks(marks: Map<String, Pair<String, Float>>)
}
