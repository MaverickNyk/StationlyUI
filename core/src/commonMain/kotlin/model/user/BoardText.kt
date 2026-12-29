package com.stationly.core.model.user

/**
 * What the home screen's departure boards are set in: one choice for every
 * board, TfL and National Rail alike (owner, 2026-12-21).
 *
 * [CLASSIC] until the user says otherwise, so an update never changes the look
 * of a board nobody asked to change. [wire] is how it is stored and served
 * (`board.text`).
 */
enum class BoardText(val label: String, val wire: String) {
    /** The phone's own lettering, in the board's amber. What every board has always had. */
    CLASSIC("Classic", "classic"),

    /** Drawn lamp by lamp, as the signs on a platform are. */
    DOTS("Dot matrix", "dots");

    companion object {
        fun of(wire: String?): BoardText? = entries.firstOrNull { it.wire == wire?.trim()?.lowercase() }
    }
}
