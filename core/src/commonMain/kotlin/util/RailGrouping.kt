package com.stationly.core.util

/**
 * One direction of a National Rail board: "To London Marylebone" and its trains.
 *
 * [title] is null for the single, ungrouped list.
 *
 * @param rest the trains no direction covers, last on the board: "Other trains"
 *   ([RailGrouping.OTHER]), or "To Brussels Midi" where they all end at one
 *   place. Odds and ends either way: no lead train, and its last train is not
 *   the last of a way.
 */
data class RailGroup(
    val title: String?,
    val rows: List<RailRow>,
    val rest: Boolean = false,
)

/**
 * Splits a rail board by direction of travel, only when the split is clear.
 *
 * ## Why direction, and why not platform
 * [RailBoard] keeps one list and refuses platform blocks: platforms are
 * announced late, so trains would jump between blocks. Direction does not
 * move. Two trains go the same way when they share a stop after this station,
 * and those stops are fixed hours before the train leaves.
 *
 * ## A heading is true of every train under it
 * "To Oxford" is for trains that all end there; "Towards Oxford" for trains
 * that all go that way, some ending short of it or going on ([nameOf]). Until
 * 2026-12-17 half of them was enough, and Farringdon had the Shenfield trains
 * under "To Abbey Wood".
 *
 *  - Bicester Village: To London Marylebone, To Oxford.
 *  - Farringdon, the Elizabeth line: To Abbey Wood and Shenfield (the line
 *    forks), Towards London Paddington (Reading and Heathrow lie beyond it).
 *    At Paddington itself: To Heathrow Airport and Reading.
 *  - Woking: To London Waterloo, and the rest as "Other trains".
 *  - St Pancras, Eurostar: To Paris Nord, and the one Brussels train as To
 *    Brussels Midi, not "Other trains": the rest is named when it all ends at
 *    one place.
 *  - Clapham Junction, Reading, Waterloo: no few names cover them. One list, as
 *    on the station's own screens.
 *
 * Section order is by the place named, not by first departure, so sections do
 * not swap places every time a train leaves. Pure: no clock, no storage.
 */
object RailGrouping {
    const val OTHER = "Other trains"
    const val TO = "To "
    const val TOWARDS = "Towards "
    const val AND = " and "

    /** Below this many trains a board is short enough to read as one list. */
    private const val MIN_TRAINS = 4

    /** Two directions must cover this share of the board between them, three a little more. */
    private const val TWO_WAY_SHARE = 0.8
    private const val THREE_WAY_SHARE = 0.9

    /**
     * One direction must cover this share to have a section of its own. Well
     * under a half on purpose: on the way into a terminus about half the trains
     * go there, so at a half the section came and went with every train.
     */
    private const val ONE_WAY_SHARE = 0.35

    /** "Heathrow Airport T5" is Heathrow Airport to a heading; a train's own row keeps the terminal. */
    private val AIRPORT_TERMINAL = Regex("( Airport) T\\d$")

    fun groups(rows: List<RailRow>): List<RailGroup> {
        val single = listOf(RailGroup(null, rows))
        if (rows.size < MIN_TRAINS) return single
        val clusters = clusters(rows).sortedByDescending { it.size }
        // All one way (a terminus), or nothing to say about the main way.
        if (clusters.size < 2) return single
        val names = clusters.take(3).map { nameOf(it, clusters) }

        for ((ways, share) in listOf(3 to THREE_WAY_SHARE, 2 to TWO_WAY_SHARE)) {
            if (clusters.size < ways) continue
            val main = clusters.take(ways)
            // Three ways need three trains each: six trains under three headings is more heading than board.
            if (main.any { it.size < ways } || names.take(ways).any { it == null }) continue
            if (main.sumOf { it.size } < share * rows.size) continue
            return assemble(names.take(ways).filterNotNull().zip(main), clusters.drop(ways).flatten(), rows)
        }
        val (name, way) = names[0] to clusters[0]
        if (name != null && !name.shared && name.places.size == 1 && way.size >= 3 && way.size >= ONE_WAY_SHARE * rows.size) {
            return assemble(listOf(name to way), clusters.drop(1).flatten(), rows)
        }
        return single
    }

    /** @param shared named after a stop on the way, where its trains end in too many places to say. */
    private data class Name(val places: List<String>, val allEnd: Boolean, val shared: Boolean = false) {
        val title: String get() = (if (allEnd) TO else TOWARDS) + places.joinToString(AND)
    }

    /**
     * Sections in order of the places they name, each keeping the board's own
     * (timetable) order, and the rest last: last always, so it stays put when
     * its name changes.
     */
    private fun assemble(main: List<Pair<Name, List<RailRow>>>, rest: List<RailRow>, all: List<RailRow>): List<RailGroup> {
        val order = all.withIndex().associate { it.value.key to it.index }
        fun sorted(r: List<RailRow>) = r.sortedBy { order[it.key] ?: Int.MAX_VALUE }
        val out = main.sortedBy { it.first.places.first() }.map { (name, r) -> RailGroup(name.title, sorted(r)) }
        if (rest.isEmpty()) return out
        // One place for all of it, and not one a section already names ("Towards
        // London Paddington" beside "To London Paddington" would read as two ways).
        val place = rest.flatMap { endsOf(it) }.map { it.place }.distinct().singleOrNull()
            ?.takeIf { p -> main.none { p in it.first.places } }
        return out + RailGroup(place?.let { TO + it } ?: OTHER, sorted(rest), rest = true)
    }

    /** Where [row] ends, an airport's terminals as the one airport. */
    private fun endsOf(row: RailRow): List<RailEnd> =
        row.ends.ifEmpty { listOf(RailEnd("", RailOneLine.placeAndRoute(row.destination).first)) }
            .map { it.copy(place = it.place.replace(AIRPORT_TERMINAL, "$1")) }

    /**
     * What to call the way [cluster] goes, or null where nothing short is true
     * of all its trains. In order:
     *
     *  1. Where most of them end, if every other one calls there too: "To
     *     London Waterloo", "Towards London Paddington".
     *  2. The far ends of the line: every place a train here ends that no other
     *     goes on from. One or two can be said: "Towards Brighton" (some stop
     *     at Three Bridges), "To Abbey Wood and Shenfield".
     *  3. More ends than that: the last stop they all make, "Towards London
     *     Blackfriars". Only where this way has platforms of its own, so that it
     *     is a direction the station itself knows; at a terminus the same rule
     *     named a section after whichever trains happened to be fast.
     */
    private fun nameOf(cluster: List<RailRow>, all: List<List<RailRow>>): Name? {
        val ends = cluster.map(::endsOf)
        /** Each place and its stations: an airport's terminals are one place to be going to. */
        val places = ends.flatten().groupBy({ it.place }, { it.id }).mapValues { (_, ids) -> ids.filter { it.isNotEmpty() }.toSet() }
        fun endsAt(i: Int, place: String) = ends[i].any { it.place == place }
        fun reaches(i: Int, place: String) = cluster[i].callsAt.any { it in places.getValue(place) }

        val most = ends.flatten().groupingBy { it.place }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).first().key
        if (cluster.indices.all { endsAt(it, most) || reaches(it, most) }) {
            return Name(listOf(most), allEnd = cluster.indices.all { endsAt(it, most) })
        }

        val far = places.keys.filter { p -> cluster.indices.none { i -> !endsAt(i, p) && reaches(i, p) } }
        if (far.size in 1..2) return Name(far.sorted(), allEnd = cluster.indices.all { i -> far.any { endsAt(i, it) } })

        val own = cluster.mapNotNull { it.platform.ifBlank { null } }.toSet()
        if (own.isEmpty() || all.any { other -> other !== cluster && other.any { it.platform in own } }) return null
        val known = cluster.filter { it.callsAt.isNotEmpty() }
        if (known.size < 2) return null
        val shared = known.drop(1).fold(known[0].callsAt.toSet()) { left, row -> left intersect row.callsAt.toSet() }
        val last = known[0].callsAt.lastOrNull { it in shared } ?: return null
        val name = known.firstNotNullOfOrNull { row -> row.stops.firstOrNull { it.id == last }?.name }
            ?: places.entries.firstOrNull { last in it.value }?.key ?: return null
        return Name(listOf(name), allEnd = false, shared = true)
    }

    /**
     * Trains that share any later stop, joined transitively (union-find). A row
     * with no calling points joins whoever runs to the same destination, else
     * stands alone.
     */
    internal fun clusters(rows: List<RailRow>): List<List<RailRow>> {
        val parent = IntArray(rows.size) { it }
        fun find(i: Int): Int {
            var x = i
            while (parent[x] != x) { parent[x] = parent[parent[x]]; x = parent[x] }
            return x
        }
        fun union(i: Int, j: Int) { parent[find(i)] = find(j) }

        val byStop = HashMap<String, Int>()
        val byDestination = HashMap<String, Int>()
        rows.forEachIndexed { i, row ->
            row.callsAt.forEach { stop -> byStop[stop]?.let { union(i, it) } ?: run { byStop[stop] = i } }
            byDestination[row.destination]?.let { union(i, it) } ?: run { byDestination[row.destination] = i }
        }
        return rows.indices.groupBy { find(it) }.values.map { ids -> ids.map { rows[it] } }
    }
}
