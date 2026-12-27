package com.stationly.app.ui.selection

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DirectionsBoat
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stationly.app.platform.ModeIconStore
import com.stationly.core.config.SduiConfig
import com.stationly.core.model.sdui.SduiDropdownOption
import com.stationly.app.ui.summary.components.OperatorMark
import com.stationly.app.ui.summary.components.RailLogoArt
import com.stationly.app.ui.summary.components.RailOperatorLogos
import com.stationly.core.util.RailOperatorBadge
import com.stationly.core.util.RailOperators

/**
 * What a National Rail station row can say beyond its name and code (owner,
 * 2026-12-25: "make those cards more helpful ... other connections ... if it's
 * an airport station we show airport icons"): the TfL services at the same
 * place as their own roundels, an airport or a ferry port as a mark, and the
 * train companies that call there. Pure rules here; drawing in [StationMarks].
 */
object RailRowMarks {

    /** Marks the app can draw; anything else the server sends is ignored, so a new one never breaks an old app. */
    val KNOWN_BADGES = listOf("airport", "ferry")

    /** A TfL service the operators line already names: its roundel would say it twice. */
    private val NAMED_BY = mapOf("elizabeth-line" to "XR", "overground" to "LO")

    /**
     * The roundels to draw: [alsoHere] whose icon is on this phone ([hasIcon]).
     * Returns null when one of them has no icon yet, so the row keeps its words
     * ("Also here: ...") rather than leave a service out.
     */
    fun connections(alsoHere: List<String>?, hasIcon: (String) -> Boolean): List<String>? {
        // Always the same order, the Tube first (product and design review,
        // 2026-12-25), whatever order the backend lists them in.
        val modes = alsoHere.orEmpty().distinct().sortedBy { ROUNDEL_ORDER.indexOf(it).let { i -> if (i < 0) ROUNDEL_ORDER.size else i } }
        return if (modes.all(hasIcon)) modes else null
    }

    private val ROUNDEL_ORDER = listOf("tube", "elizabeth-line", "overground", "dlr", "tram")

    fun badges(option: SduiDropdownOption): List<String> = option.badges.orEmpty().filter { it in KNOWN_BADGES }.distinct()

    /**
     * The companies to show under a station, A to Z by name: each once (Lumo
     * has two codes), none whose roundel already stands beside the name
     * ([shownAsIcon]), none we cannot name ([known]), so a code the app has
     * never heard of never shows as two bare letters.
     */
    fun operatorBadges(
        codes: List<String>?,
        shownAsIcon: List<String>,
        known: (String) -> Boolean = RailOperators::known,
        badgeOf: (String) -> RailOperatorBadge? = { RailOperators.badge(it, null) },
    ): List<RailOperatorBadge> {
        val hidden = shownAsIcon.mapNotNull { NAMED_BY[it] }.toSet()
        return codes.orEmpty().map { it.trim().uppercase() }.filter { it.isNotEmpty() && it !in hidden && known(it) }
            .distinct().mapNotNull(badgeOf).distinctBy { it.name }.sortedBy { it.name.lowercase() }
    }

    /**
     * Plates in the order they are drawn: logos that read alone first, then a
     * roundel with its name, then names, each A to Z as given. A line that
     * opens on pictures, and the ones dropped for room are names, not logos.
     */
    fun <T> logosFirst(badges: List<T>, kind: (T) -> PlateKind): List<T> = badges.sortedBy { kind(it).ordinal }

    /**
     * How many plates of [widths] fit in [max] with [gap] between them, and,
     * when not all do, room after them for the "+N" of the rest
     * ([moreWidth] of that N). At least one: a line never shows only "+N".
     */
    fun platesThatFit(widths: List<Int>, max: Int, gap: Int, moreWidth: (Int) -> Int): Int {
        fun widthOf(n: Int) = widths.take(n).sum() + gap * (n - 1).coerceAtLeast(0)
        if (widths.isEmpty() || widthOf(widths.size) <= max) return widths.size
        for (n in widths.size - 1 downTo 1) {
            if (widthOf(n) + gap + moreWidth(widths.size - n) <= max) return n
        }
        return 1
    }

    /**
     * How often trains go to a station next to the busiest place trains from
     * here go (the backend's weight, 0 to 1): 3 more, 2 some, 1 fewer, null
     * unknown. Relative on purpose: the busiest destination of a junction may
     * take a fifth of its trains, so no word here claims "most trains".
     */
    fun level(weight: Float?): Int? = when {
        weight == null || weight <= 0f -> null
        weight >= 0.75f -> 3
        weight >= 0.35f -> 2
        else -> 1
    }

    /**
     * [level] in words, under a destination's name (served: `rail.dest.level.N`).
     * Words and not a three-bar mark, which read as phone signal (owner,
     * 2026-12-25: "what's this network thing ... that looks confusing").
     */
    fun levelWords(level: Int?): String? = when (level) {
        null -> null
        3 -> SduiConfig.text("rail.dest.level.3", "Lots of trains")
        2 -> SduiConfig.text("rail.dest.level.2", "Some trains")
        else -> SduiConfig.text("rail.dest.level.1", "Fewer trains")
    }

    /** The spoken words for the marks, e.g. "Also here: Tube, Elizabeth line. Airport." */
    fun spoken(connections: List<String>, badges: List<String>): String {
        val parts = mutableListOf<String>()
        RailSelection.alsoHere(connections)?.let { parts += it }
        badges.forEach { b ->
            parts += when (b) {
                "airport" -> SduiConfig.text("rail.station.badge.airport", "Airport")
                else -> SduiConfig.text("rail.station.badge.ferry", "Ferry port")
            }
        }
        return parts.joinToString(". ")
    }

    /** A company's name from its code: the served list, then the built-in one. */
    fun operatorName(code: String): String? = RailOperators.badge(code, null)?.name
}

/** What a company's plate shows, by its logo: the logo alone, a roundel with the name, or the name. */
enum class PlateKind { LOGO, ROUNDEL, NAME }

/** The same rule station settings' plates follow. */
internal fun plateKind(art: RailLogoArt?): PlateKind = when {
    art != null && art.compact -> PlateKind.LOGO
    art != null && art.roundel -> PlateKind.ROUNDEL
    else -> PlateKind.NAME
}

/** How tall a company's plate stands under a station's name; OperatorMark pads its logo a touch inside. */
internal val ROW_PLATE = 22.dp
private val ROW_PLATE_GAP = 6.dp

/**
 * The companies whose trains call at a rail station, under its name, as their
 * own logos (owner, 2026-12-25: "list out train company icons instead"), each
 * on a small white plate, as logos need light behind them in either theme.
 * The rule is station settings' plates': a one-line wordmark alone; a roundel
 * with the name beside it; a two-line logo, a smudge this small, or none held,
 * by its name. One line: as many as fit, then "+2". Said once, in words, to a
 * screen reader, every company named.
 */
@Composable
internal fun OperatorPlates(badges: List<RailOperatorBadge>, modifier: Modifier = Modifier) {
    if (badges.isEmpty()) return
    val logos by RailOperatorLogos.logos.collectAsState()
    val ordered = remember(badges, logos) { RailRowMarks.logosFirst(badges) { plateKind(logos[it.code]) } }
    val spoken = remember(badges) { badges.joinToString(", ") { it.name } }
    SubcomposeLayout(modifier.clearAndSetSemantics { contentDescription = spoken }) { constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val gap = ROW_PLATE_GAP.roundToPx()
        val plates = subcompose("plates") { ordered.forEach { RowOperatorPlate(it, logos[it.code]) } }.map { it.measure(loose) }
        val labels = HashMap<Int, Placeable>()
        fun more(n: Int): Placeable = labels.getOrPut(n) { subcompose("more$n") { MoreOperators(n) }.first().measure(loose) }
        val count = if (constraints.hasBoundedWidth) {
            RailRowMarks.platesThatFit(plates.map { it.width }, constraints.maxWidth, gap) { more(it).width }
        } else plates.size
        val label = if (count < plates.size) more(plates.size - count) else null
        val shown = plates.take(count)
        val height = maxOf(shown.maxOfOrNull { it.height } ?: 0, label?.height ?: 0)
        val width = shown.sumOf { it.width } + gap * (shown.size - 1).coerceAtLeast(0) + (label?.let { gap + it.width } ?: 0)
        layout(width.coerceAtMost(constraints.maxWidth), height) {
            var x = 0
            shown.forEach { p ->
                p.place(x, (height - p.height) / 2)
                x += p.width + gap
            }
            label?.place(x, (height - label.height) / 2)
        }
    }
}

/** One company on its plate, as [OperatorPlates] says. */
@Composable
private fun RowOperatorPlate(badge: RailOperatorBadge, art: RailLogoArt?) {
    val shape = RoundedCornerShape(5.dp)
    Row(
        Modifier
            .heightIn(min = ROW_PLATE)
            .clip(shape)
            .background(Color.White)
            // Edged as station settings' plates are: on a light card a white plate
            // would have no edge; on a dark one the white is its own.
            .border(0.75.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f), shape)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (plateKind(art)) {
            PlateKind.LOGO -> OperatorMark(badge, height = ROW_PLATE, maxWidth = 80.dp, plate = false, forPlate = true)
            PlateKind.ROUNDEL -> {
                OperatorMark(badge, height = ROW_PLATE, maxWidth = 18.dp, plate = false, forPlate = true)
                Spacer(Modifier.width(4.dp))
                PlateName(badge.name)
            }
            PlateKind.NAME -> PlateName(badge.name)
        }
    }
}

/** A company's name on its plate, where its logo would not read: dark on the white, in either theme. */
@Composable
private fun PlateName(name: String) =
    Text(name, color = Color(0xFF1B1B1B), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)

/** "+2": the companies there was no room for, in the row's quiet colour. */
@Composable
private fun MoreOperators(n: Int) =
    Text("+$n", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)

/** Sizes of the marks beside a station's name; [stationMarksWidth] adds them up. */
internal const val ROUNDEL_DP = 18f
internal const val BADGE_DP = 16f
internal const val MARK_GAP_DP = 4f

/** How wide [StationMarks] draws, in dp, for a placeholder that keeps them with the name. */
internal fun stationMarksWidth(connections: Int, badges: Int): Float =
    connections * ROUNDEL_DP + badges * BADGE_DP + (connections + badges - 1).coerceAtLeast(0) * MARK_GAP_DP

/**
 * The marks beside a rail station's name: TfL roundels (the backend's own
 * icons, as the boards use), then an aeroplane for an airport and a boat for a
 * ferry port, in the row's quiet colour. Said once, in words, to a screen reader.
 */
@Composable
internal fun StationMarks(connections: List<String>, badges: List<String>, modifier: Modifier = Modifier) {
    if (connections.isEmpty() && badges.isEmpty()) return
    val spoken = remember(connections, badges) { RailRowMarks.spoken(connections, badges) }
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier.semantics { contentDescription = spoken },
        horizontalArrangement = Arrangement.spacedBy(MARK_GAP_DP.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        connections.forEach { mode ->
            val icon = remember(mode) { ModeIconStore.cachedIconBitmap(mode) }
            if (icon != null) Image(icon, contentDescription = null, modifier = Modifier.size(ROUNDEL_DP.dp))
        }
        badges.forEach { b ->
            Icon(
                if (b == "airport") Icons.Rounded.Flight else Icons.Rounded.DirectionsBoat,
                contentDescription = null, tint = quiet, modifier = Modifier.size(BADGE_DP.dp),
            )
        }
    }
}
