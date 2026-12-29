import com.stationly.app.ui.dream.BoardDemand
import com.stationly.app.ui.dream.BoardLinePlan
import com.stationly.app.ui.dream.designer.Distance
import com.stationly.app.ui.dream.designer.DreamFit
import com.stationly.app.ui.dream.designer.DreamLayoutDef
import com.stationly.app.ui.dream.designer.DreamLayouts
import com.stationly.app.ui.dream.designer.ScreenShape
import com.stationly.app.ui.dream.designer.SpaceKind
import com.stationly.app.ui.dream.designer.SpaceRect
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The screensaver's layout maths on every kind of screen the owner named
 * (2026-12-05: "phones, tablets, fold, unfold, small font, big font"), done
 * the way [com.stationly.app.ui.dream.designer.DreamGrid] does it: edges,
 * spaces, one text size, lines shared out by need, rows packed. Nothing may
 * spill off the screen or overlap, and every board keeps at least a name and
 * a train.
 */
class DreamScreenSweepTest {

    private val screens = mapOf(
        "small phone" to (360f to 740f),
        "phone" to (411f to 891f),
        "phone sideways" to (891f to 411f),
        "fold outer" to (412f to 915f),
        "fold inner" to (840f to 880f),
        "fold inner sideways" to (880f to 840f),
        "tablet" to (800f to 1280f),
        "tablet sideways" to (1280f to 800f),
        "large tablet" to (1024f to 1366f),
        "large tablet sideways" to (1366f to 1024f),
        "small tablet" to (600f to 960f),
        "small tablet sideways" to (960f to 600f),
    )
    private val fonts = listOf(0.85f, 1f, 1.3f, 1.6f, 2f)

    private fun layouts(): List<DreamLayoutDef> =
        DreamLayouts.all + listOf(listOf(1, 2), listOf(2, 2), listOf(3, 3), listOf(1, 1, 1), listOf(2, 1)).map { DreamLayouts.custom(it) }

    /** A board's line and strip sizes as [com.stationly.app.ui.dream.DreamBoard] works them out, near enough. */
    private fun demandFor(need: Int, textScale: Float, fontScale: Float): BoardDemand {
        val line = 14f * textScale * fontScale * 1.18f
        return BoardDemand(need = need, lineDp = line + 2f, chromeDp = line * 2.6f + 12f - 2f)
    }

    @Test
    fun everyLayoutOnEveryScreenAndFont_staysOnScreenAndApart() {
        val problems = mutableListOf<String>()
        for ((name, size) in screens) for (font in fonts) for (layout in layouts()) for (distance in Distance.entries) {
            val (sw, sh) = size
            if (!DreamFit.fits(layout, sw, sh, distance, font)) continue
            val ex = DreamFit.edgeDp(sw); val ey = DreamFit.edgeYDp(sh)
            val w = sw - 2 * ex; val h = sh - 2 * ey
            val form = layout.formFor(ScreenShape.of(w, h))
            val gap = DreamFit.gapDp(distance)
            val rects = DreamFit.rects(form, w, h, gap)
            val boards = rects.indices.filter { layout.defaults.getOrElse(it) { SpaceKind.BOARD } == SpaceKind.BOARD }
            if (boards.isEmpty()) continue
            val textScale = boards.minOf { DreamFit.boardTextScale(rects[it], distance, font) }
            // Stations of every size: Earl's Court (12), a bus stop (6), a closed one (3).
            val needs = listOf(12, 6, 3)
            val demands = boards.withIndex().associate { (k, i) -> i to demandFor(needs[k % needs.size], textScale, font) }
            val rowOf = boards.associateWith { i -> rects[i].let { (it.y * 10).roundToInt() to (it.h * 10).roundToInt() } }
            val alloc = DreamFit.shareLines(rowOf, demands)
            val natural = rects.indices.map { i -> alloc[i]?.second }
            val packed = DreamFit.pack(form, rects, natural, h, gap)
            val tag = "$name font $font ${layout.id} ${layout.defaults.size} ${distance.name}"
            for (i in rects.indices) {
                val r = packed[i]
                if (r.y < -0.5f || r.y + r.h > h + 0.5f) problems += "$tag: space $i off screen ($r in $h)"
                alloc[i]?.let { (lines, tall) ->
                    if (lines < 1) problems += "$tag: board $i has no lines"
                    if (tall > r.h + 0.5f) problems += "$tag: board $i (${tall}dp) taller than its row (${r.h}dp)"
                }
            }
            for (a in rects.indices) for (b in rects.indices) if (a < b && overlap(packed[a], packed[b])) problems += "$tag: spaces $a and $b overlap"
            // Side by side, the same lines.
            boards.groupBy { rowOf[it] }.values.forEach { row ->
                if (row.map { alloc[it]?.first }.distinct().size > 1) problems += "$tag: a row's boards differ"
            }
        }
        assertTrue(problems.isEmpty(), problems.take(25).joinToString("\n") + "\n(${problems.size} in all)")
    }

    @Test
    fun aBoardOnAnyPhoneShowsANameAndTwoTrainsAtLeast() {
        for ((name, size) in screens) for (font in listOf(1f, 1.3f)) {
            val (sw, sh) = size
            val layout = DreamLayouts.all.first { it.id == DreamLayouts.CLOCK_AND_BOARD }
            val form = layout.formFor(ScreenShape.of(sw, sh))
            val rects = DreamFit.rects(form, sw, sh, 14f)
            val i = layout.defaults.indexOf(SpaceKind.BOARD)
            val ts = DreamFit.boardTextScale(rects[i], Distance.ARM, font)
            val alloc = DreamFit.shareLines(mapOf(i to (0 to 0)).mapValues { (rects[i].y * 10).roundToInt() to (rects[i].h * 10).roundToInt() }, mapOf(i to demandFor(6, ts, font)))
            assertTrue(alloc.getValue(i).first >= 1 + BoardLinePlan.PER_PLATFORM, "$name font $font: ${alloc.getValue(i)}")
        }
    }

    @Test
    fun aBigBoardIsAsTallAsTheTwoBesideIt() {
        // One big, two small, on its side: St Pancras (a few trains) big, Farringdon and Bicester small.
        val layout = DreamLayouts.byId("big_two_small")
        for ((name, size) in screens) for (font in fonts) {
            val (sw, sh) = size
            if (sw <= sh || !DreamFit.fits(layout, sw, sh, Distance.ARM, font)) continue
            val ex = DreamFit.edgeDp(sw); val ey = DreamFit.edgeYDp(sh)
            val w = sw - 2 * ex; val h = sh - 2 * ey
            val gap = DreamFit.gapDp(Distance.ARM)
            val rects = DreamFit.rects(layout.formFor(ScreenShape.of(w, h)), w, h, gap)
            val ts = rects.indices.minOf { DreamFit.boardTextScale(rects[it], Distance.ARM, font) }
            val needs = listOf(4, 14, 8)
            val demands = rects.indices.associateWith { demandFor(needs[it], ts, font) }
            val alloc = DreamFit.shareLines(rects.indices.associateWith { i -> rects[i].let { (it.y * 10).roundToInt() to (it.h * 10).roundToInt() } }, demands)
            val line = demands.getValue(0).lineDp
            val stack = alloc.getValue(1).second + gap + alloc.getValue(2).second
            val big = alloc.getValue(0).second
            assertTrue(big <= stack + 0.5f && stack - big < line + 1.5f, "$name font $font: big $big beside $stack (a line is $line)")
        }
    }

    private fun overlap(a: SpaceRect, b: SpaceRect): Boolean =
        a.x < b.x + b.w - 0.5f && b.x < a.x + a.w - 0.5f && a.y < b.y + b.h - 0.5f && b.y < a.y + a.h - 0.5f
}
