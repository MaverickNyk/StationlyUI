package com.stationly.core.util

/**
 * A train company: its name and its colour, by the two-letter code Darwin sends.
 *
 * The code is for matching, never for showing: a rider does not know that "TL"
 * is Thameslink (owner, 2026-12-15). A surface shows the company's logo
 * (RailOperatorLogos) or its [name]. Colours are approximations of each
 * company's livery, not official brand values.
 *
 * An unknown code (a new franchise) still gets an entry, named as the feed names
 * it and in neutral grey, so a company missing from this table is not lost.
 */
data class RailOperatorBadge(val code: String, val name: String, val argb: Long) {
    /** Dark text on light liveries (Merseyrail yellow), white otherwise. */
    val darkText: Boolean get() {
        val r = (argb shr 16 and 0xFF) / 255.0
        val g = (argb shr 8 and 0xFF) / 255.0
        val b = (argb and 0xFF) / 255.0
        return 0.299 * r + 0.587 * g + 0.114 * b > 0.62
    }
}

object RailOperators {
    private const val UNKNOWN = 0xFF6B7280L

    private val TABLE: Map<String, Pair<String, Long>> = mapOf(
        "AW" to ("Transport for Wales" to 0xFFE30613L),
        "CC" to ("c2c" to 0xFFB7007CL),
        "CH" to ("Chiltern Railways" to 0xFF0094D8L),
        "CS" to ("Caledonian Sleeper" to 0xFF1D2E35L),
        "EM" to ("East Midlands Railway" to 0xFF4C2F48L),
        "ES" to ("Eurostar" to 0xFF0A1E5AL),
        "GC" to ("Grand Central" to 0xFF1D1D1BL),
        "GN" to ("Great Northern" to 0xFF0B2D72L),
        "GR" to ("LNER" to 0xFFCE0E2DL),
        "GW" to ("GWR" to 0xFF0A493EL),
        "GX" to ("Gatwick Express" to 0xFFD6001CL),
        "HT" to ("Hull Trains" to 0xFFDE005CL),
        "HX" to ("Heathrow Express" to 0xFF532E63L),
        "IL" to ("Island Line" to 0xFF1E73BEL),
        "LD" to ("Lumo" to 0xFF2B6EF2L),
        // Lumo's Stirling service: same brand, its own code (backend
        // railOperators.data.ts, PR #126 review).
        "LF" to ("Lumo" to 0xFF2B6EF2L),
        "LE" to ("Greater Anglia" to 0xFFD70428L),
        "LM" to ("West Midlands Trains" to 0xFFFF8300L),
        "LO" to ("London Overground" to 0xFFEE7C0EL),
        "ME" to ("Merseyrail" to 0xFFFFD100L),
        "NT" to ("Northern" to 0xFF262262L),
        "SE" to ("Southeastern" to 0xFF1E88E5L),
        "SN" to ("Southern" to 0xFF5E9B2EL),
        "SR" to ("ScotRail" to 0xFF1C4074L),
        "SW" to ("South Western Railway" to 0xFF24398CL),
        "TL" to ("Thameslink" to 0xFFE9438DL),
        "TP" to ("TransPennine Express" to 0xFF0989C8L),
        "VT" to ("Avanti West Coast" to 0xFF004354L),
        "XC" to ("CrossCountry" to 0xFF660F21L),
        "XR" to ("Elizabeth line" to 0xFF6950A1L),
    )

    /**
     * Names and colours from the backend (GET /rail/operators), which win over
     * the table above: a rebrand or a new company is a server change. The
     * table stays as the offline answer.
     */
    var remote: Map<String, Pair<String, Long>> = emptyMap()

    /** "#1D3E89" → 0xFF1D3E89, or null when it is not a colour. */
    fun parseColor(hex: String): Long? =
        hex.trim().removePrefix("#").takeIf { it.length == 6 }?.toLongOrNull(16)?.let { 0xFF000000L or it }

    /** Whether [code] is a company we can name (the served list or the table). */
    fun known(code: String?): Boolean {
        val c = code?.trim()?.uppercase()?.takeIf { it.isNotEmpty() } ?: return false
        return remote[c] != null || TABLE[c] != null
    }

    /** The badge for a row, or null when the feed named no company at all. */
    fun badge(code: String?, name: String?): RailOperatorBadge? {
        val c = code?.trim()?.uppercase()?.takeIf { it.isNotEmpty() } ?: return null
        val known = remote[c] ?: TABLE[c]
        return RailOperatorBadge(c, known?.first ?: name?.takeIf { it.isNotBlank() } ?: c, known?.second ?: UNKNOWN)
    }

    /**
     * Every company on [rows], busiest first, for the board's company chips and
     * the widget's and screensaver's pages.
     *
     * Busiest by the QUARTER of the board each runs, then by name. By the count
     * itself, two companies running about as many trains swapped places every
     * few minutes as trains left (Farringdon, 2026-12-18: Thameslink 17 to 19,
     * the Elizabeth line 18 to 21), and a tab moved under the finger. A clearly
     * busier company still comes first: Thameslink's 28 of St Pancras's 40.
     */
    fun companies(rows: List<RailRow>): List<RailOperatorBadge> {
        val byCode = rows.mapNotNull { r -> r.operatorCode?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }?.let { it to r.operator } }
            .groupBy({ it.first }, { it.second })
        val total = byCode.values.sumOf { it.size }.coerceAtLeast(1)
        fun quarters(n: Int) = (n * 4 + total / 2) / total
        return byCode.mapNotNull { (code, names) -> badge(code, names.first())?.let { it to names.size } }
            .sortedWith(compareByDescending<Pair<RailOperatorBadge, Int>> { quarters(it.second) }.thenBy { it.first.name }.thenBy { it.first.code })
            .map { it.first }
    }

    /**
     * [companies] in the order their codes were first [seen]; one not seen yet
     * goes last. For a board on screen: the tabs keep their places while it is.
     */
    fun inOrderSeen(companies: List<RailOperatorBadge>, seen: List<String>): List<RailOperatorBadge> =
        companies.sortedBy { c -> seen.indexOf(c.code).takeIf { it >= 0 } ?: Int.MAX_VALUE }

    /**
     * The rows a station's "Trains to show" setting lets through
     * ([com.stationly.core.model.user.BoardConfig.railCompanies]); an empty
     * pick lets every row through.
     */
    fun picked(rows: List<RailRow>, codes: Collection<String>): List<RailRow> {
        if (codes.isEmpty()) return rows
        val set = codes.map { it.trim().uppercase() }.toSet()
        return rows.filter { it.operatorCode?.trim()?.uppercase() in set }
    }

    /** The one company running every train in [rows], or null when there are several (or none). */
    fun soleOperator(rows: List<RailRow>): RailOperatorBadge? {
        val codes = rows.mapNotNull { it.operatorCode?.trim()?.uppercase()?.takeIf { c -> c.isNotEmpty() } }.distinct()
        if (codes.size != 1 || rows.any { it.operatorCode.isNullOrBlank() }) return null
        return badge(codes.single(), rows.first { !it.operatorCode.isNullOrBlank() }.operator)
    }
}
