package com.stationly.app.ui.summary.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stationly.core.service.NetworkModule
import com.stationly.core.util.RailOperatorBadge
import com.stationly.core.util.RailOperators
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ColorFilter
import com.stationly.app.platform.RailLogoDisk
import com.stationly.core.model.RailOperatorDto
import com.stationly.core.model.RailOperatorsResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.Json
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.decodeToImageBitmap

/**
 * One company's logo, and whether it can also be drawn as a one-colour outline
 * (the amber silhouette on the dark board): only when its background is
 * transparent and it has no white detail, which an outline would fill in.
 * GBR Northern, on its own grey box, cannot; it shows its name instead.
 */
data class RailLogoArt(
    val bitmap: ImageBitmap,
    val outline: Boolean,
    /** A one-line wordmark that reads at row size (server-set); otherwise rows and chips show the name. */
    val compact: Boolean = false,
    /** The same mark for the board, which draws it in one colour (EMR without its lilac shadow). */
    val board: ImageBitmap = bitmap,
    /** How much of [board]'s height its letters take: LNER's N hangs below the rest, GWR's W stands above it. */
    val letters: Float = 1f,
    /** The picture for the small company plates: Northern's wordmark without "GBR", TransPennine's star (2026-12-27). */
    val plate: ImageBitmap = bitmap,
) {
    /** Drawn as the company's mark in amber on the board; otherwise its name is. */
    val onBoard: Boolean get() = outline && compact

    /**
     * A roundel (Elizabeth line, London Overground) and not a wordmark: its
     * own letters are too small to read on a plate, so the name goes beside it.
     */
    val roundel: Boolean get() = plate.width < plate.height * 1.5f

    /**
     * How tall to draw [board] where words of size [type] would stand (any unit;
     * the answer is in the same one), so that every company's letters come out
     * the height of those words' capitals. Sized by the picture's height
     * instead, EMR shouted beside a eurostar too small to read.
     */
    fun heightFor(type: Float): Float = minOf(type * LETTERS / letters.coerceIn(0.3f, 1f), type * MOST)

    private companion object {
        /** Wordmarks are heavier than type, so a touch under its capitals would look level; this is a touch over, to stay readable. */
        const val LETTERS = 0.8f
        /** What hangs outside the letters may leave the line by this much. */
        const val MOST = 1.3f
    }
}

/**
 * Train company logos, served by the backend (GET /api/v1/rail/operators) so
 * Android, iOS and the web show the same marks and a new one needs no release.
 *
 * The list and the logos are kept on the device (RailLogoDisk), so they show
 * at once and offline; the live list is checked once per app run, and only
 * logos this device does not hold for its version are downloaded, all at once.
 * Until a logo is there, or where we hold none, the company's name stands in.
 */
object RailOperatorLogos {
    private val _logos = MutableStateFlow<Map<String, RailLogoArt>>(emptyMap())
    val logos: StateFlow<Map<String, RailLogoArt>> = _logos
    private val lock = Mutex()
    /** Every logo of the live list is in hand; until then each rail board that appears tries the missing ones again. */
    private var complete = false
    /**
     * Each company's entry the logo on show came from. A changed entry (a new
     * version, or a field an older app saved the list without: 2026-12-27, the
     * Fold kept Northern's old picture after an upgrade because the version
     * matched) fetches that company's pictures again; until they arrive, the old ones stay.
     */
    private var shown: Map<String, Pair<String, RailOperatorDto>> = emptyMap()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private const val LIST = "operators.json"
    /** Train company codes are two letters ("GN"); a little room either side. */
    private val SAFE_CODE = Regex("[A-Za-z0-9]{1,6}")

    private fun prefix(version: String) = "v${version.filter { it.isLetterOrDigit() }}_"

    private suspend fun heldList(): RailOperatorsResponse? = withContext(Dispatchers.Default) {
        RailLogoDisk.read(LIST)?.let { runCatching { json.decodeFromString<RailOperatorsResponse>(it.decodeToString()) }.getOrNull() }
    }

    /**
     * Only what this device already holds, and never the network: for the
     * Android widget, which draws with no screen open. Never waits on [lock], so
     * a slow download in the app never holds up a widget's redraw; but takes it
     * when free, so it cannot overwrite a newer list that [ensureLoaded] is
     * applying (PR #126 review). When the app holds the lock it has already put
     * the held logos up itself, before going to the network.
     */
    suspend fun loadHeld() {
        if (_logos.value.isNotEmpty() || !lock.tryLock()) return
        try {
            if (_logos.value.isEmpty()) heldList()?.let { apply(it, download = false) }
        } finally {
            lock.unlock()
        }
    }

    @OptIn(ExperimentalResourceApi::class)
    suspend fun ensureLoaded() = lock.withLock {
        if (complete) return@withLock
        // What this device already holds: instant, and offline.
        val held = heldList()
        if (held != null && _logos.value.isEmpty()) apply(held, download = false)
        // National Rail switched off: the backend would only say so, and the
        // board would ask again on every screen (PR #126 review). The held
        // logos are enough; the list is fetched once rail is back.
        if (com.stationly.core.repository.RailStation.isPaused()) return@withLock
        val live = try { NetworkModule.tflApi.getRailOperators() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
        if (live == null || live.operators.isEmpty()) return@withLock // try again next time a rail board shows
        if (live != held) {
            withContext(Dispatchers.Default) {
                RailLogoDisk.write(LIST, json.encodeToString(RailOperatorsResponse.serializer(), live).encodeToByteArray())
                RailLogoDisk.keepOnly(prefix(live.version))
            }
        }
        complete = apply(live, download = true)
    }

    /** Shows what can be shown; true when every logo in [list] is now in hand. */
    @OptIn(ExperimentalResourceApi::class)
    private suspend fun apply(served: RailOperatorsResponse, download: Boolean): Boolean {
        // A company code becomes part of a file name on this device (and, on
        // iOS, in the App Group the widget reads), so only plain letters and
        // digits are taken; anything else is left out rather than trusted.
        val list = served.copy(operators = served.operators.filter { SAFE_CODE.matches(it.code) })
        RailOperators.remote = list.operators.mapNotNull { o ->
            RailOperators.parseColor(o.color)?.let { o.code.uppercase() to (o.name to it) }
        }.toMap()
        // The flags can change without the picture changing: refresh them on
        // the logos already in hand.
        val served = list.operators.associateBy { it.code.uppercase() }
        _logos.update { held -> held.mapValues { (code, art) -> served[code]?.let { art.copy(compact = it.compact, letters = it.boardLetters) } ?: art } }
        // Four at a time, each tried twice: twenty at once lost four on a
        // phone on 5G (2026-12-15), which then showed names until a restart.
        val gate = Semaphore(4)
        // [fresh]: the address changed within one version, so the copy on disk is the old picture.
        suspend fun picture(name: String, url: String, fresh: Boolean = false): ImageBitmap? {
            val file = "${prefix(list.version)}$name.png"
            val bytes = (if (fresh) null else RailLogoDisk.read(file)) ?: if (download) gate.withPermit {
                var got: ByteArray? = null
                for (attempt in 0 until 2) {
                    got = NetworkModule.tflApi.getBytes(url)
                    if (got != null) break
                    delay(700)
                }
                got?.also { RailLogoDisk.write(file, it) }
            } ?: (if (fresh) RailLogoDisk.read(file) else null) else null
            return bytes?.let { runCatching { it.decodeToImageBitmap() }.getOrNull() }
        }
        val results = coroutineScope {
            list.operators.mapNotNull { o ->
                // A company with only a plate picture (Island Line: SWR's arrow) uses it as its logo too.
                val url = o.logoUrl ?: o.plateLogoUrl ?: return@mapNotNull null
                val code = o.code.uppercase()
                if (shown[code] == (list.version to o) && code in _logos.value) return@mapNotNull null
                val before = shown[code]?.takeIf { it.first == list.version }?.second
                async(Dispatchers.Default) {
                    val logo = picture(code, url, before != null && (before.logoUrl ?: before.plateLogoUrl) != url) ?: return@async false
                    val board = o.boardLogoUrl?.let { picture("$code-board", it, before != null && before.boardLogoUrl != it) ?: return@async false } ?: logo
                    val plate = o.plateLogoUrl?.takeIf { o.logoUrl != null }?.let { picture("$code-plate", it, before != null && before.plateLogoUrl != it) ?: return@async false } ?: logo
                    val art = runCatching { art(logo, board, o.compact).copy(letters = o.boardLetters, plate = plate) }.getOrNull() ?: return@async false
                    _logos.update { it + (code to art) }
                    code
                }
            }.awaitAll()
        }
        // Only what arrived (or was already right) counts as shown: a failed one is tried again.
        val failed = results.filterIsInstance<Boolean>().size
        val arrived = results.filterIsInstance<String>().toSet()
        shown = list.operators.mapNotNull { o ->
            val code = o.code.uppercase()
            val entry = list.version to o
            if (code in arrived || shown[code] == entry) code to entry else null
        }.toMap()
        // The lettering the board draws, for the iOS widget too (nothing on Android).
        val files = list.operators.associate { o ->
            val code = o.code.uppercase()
            code to "${prefix(list.version)}$code${if (o.boardLogoUrl != null) "-board" else ""}.png"
        }
        val marks = _logos.value.filterValues { it.onBoard }
            .mapNotNull { (code, art) -> files[code]?.let { code to (it to art.letters) } }.toMap()
        withContext(Dispatchers.Default) { RailLogoDisk.shareMarks(marks) }
        return failed == 0
    }

    private fun art(logo: ImageBitmap, bmp: ImageBitmap, compact: Boolean): RailLogoArt {
        val w = bmp.width
        val h = bmp.height
        if (w <= 0 || h <= 0) return RailLogoArt(logo, outline = false, compact = compact)
        val px = IntArray(w * h)
        bmp.readPixels(px)
        fun alpha(p: Int) = (p ushr 24) and 0xFF
        val solidCorners = listOf(px[0], px[w - 1], px[(h - 1) * w], px[h * w - 1]).count { alpha(it) > 200 }
        var opaque = 0
        var white = 0
        var i = 0
        while (i < px.size) {
            val p = px[i]
            if (alpha(p) > 128) {
                opaque++
                if (((p shr 16) and 0xFF) > 225 && ((p shr 8) and 0xFF) > 225 && (p and 0xFF) > 225) white++
            }
            i += 2
        }
        // Any real white inside the mark is detail an outline would fill in:
        // Southern's white SOUTHERN on its green bar is 4 % of the logo, and
        // as an outline the word was gone. Plain wordmarks have none.
        return RailLogoArt(logo, outline = solidCorners < 2 && opaque > 0 && white * 100 / opaque < 2, compact = compact, board = bmp)
    }
}

/** Starts the one-off logo load. Call from any rail surface. */
@Composable
internal fun LoadRailOperatorLogos() {
    LaunchedEffect(Unit) { RailOperatorLogos.ensureLoaded() }
}

/**
 * The company's logo on a white [plate] (its own colours need light behind
 * them; false where there is white behind it already), sized to [height] and
 * never wider than [maxWidth]. Nothing where we hold no logo: the caller says
 * the name.
 */
@Composable
internal fun OperatorMark(badge: RailOperatorBadge, height: Dp, maxWidth: Dp, plate: Boolean = true, forPlate: Boolean = false) {
    val logos by RailOperatorLogos.logos.collectAsState()
    val art = logos[badge.code] ?: return
    val logo = if (forPlate) art.plate else art.bitmap
    val pad = (height.value * 0.16f).dp
    val inner = height - pad * 2
    val w = (inner.value * logo.width / logo.height.coerceAtLeast(1)).dp.coerceAtMost(maxWidth)
    Box(
        Modifier.height(height)
            .then(if (plate) Modifier.background(Color.White, RoundedCornerShape(height / 4)).padding(horizontal = pad + 2.dp) else Modifier)
            .padding(vertical = pad),
        contentAlignment = Alignment.Center,
    ) {
        Image(logo, contentDescription = badge.name, contentScale = ContentScale.Fit, modifier = Modifier.height(inner).width(w))
    }
}

/**
 * The company's mark in the one colour of the words around it, at the size of
 * words of [type] (RailLogoArt.heightFor), never wider than [maxWidth]. A mark
 * taller than its letters may stand out of the line by a touch.
 */
@Composable
internal fun BoardMark(art: RailLogoArt, name: String, type: TextUnit, maxWidth: Dp, tint: Color) {
    val logo = art.board
    val tall = art.heightFor(with(LocalDensity.current) { type.toDp().value }).dp
    val ratio = logo.width.toFloat() / logo.height.coerceAtLeast(1)
    val width = (tall * ratio).coerceAtMost(maxWidth)
    Image(
        logo, contentDescription = name, contentScale = ContentScale.Fit,
        colorFilter = ColorFilter.tint(tint, BlendMode.SrcIn),
        modifier = Modifier.width(width).requiredHeight(width / ratio),
    )
}

/**
 * The company as the board draws it: its mark in amber on black, or its name
 * where the mark does not outline or read small. For surfaces outside the
 * board (station settings) that want to show exactly what the board shows.
 */
@Composable
internal fun RailNameplate(badge: RailOperatorBadge, height: Dp = 28.dp) {
    val logos by RailOperatorLogos.logos.collectAsState()
    val art = logos[badge.code]
    Box(
        Modifier.height(height).background(Color(0xFF0C0C0C), RoundedCornerShape(8.dp)).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (art != null && art.onBoard) {
            BoardMark(art, badge.name, type = 13.sp, maxWidth = 90.dp, tint = Color(0xFFFFC819))
        } else {
            androidx.compose.material3.Text(
                badge.name, color = Color(0xFFFFC819), fontSize = 12.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, maxLines = 1,
            )
        }
    }
}
