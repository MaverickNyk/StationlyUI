package com.stationly.core.service

import com.stationly.core.model.*
import com.stationly.core.platform.Platform
import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.request.*
import io.ktor.http.isSuccess
import io.ktor.client.statement.readRawBytes

/**
 * TFL API Service Interface
 * 
 * Base URL: https://api.stationly.co.uk/api/v1
 */
interface TflApiService {
    /**
     * The train companies (names, colours, logo URLs).
     *
     * NOT defaulted, for the reason [getStationNotices] gives: it used to return
     * an empty list by default, iOS's `StreamBackedTflApiService` never passed
     * it on, and no iPhone ever showed a train company's logo (2026-12-21).
     */
    suspend fun getRailOperators(): RailOperatorsResponse

    /** A public asset (a logo PNG), or null on any failure. Not defaulted, as above. */
    suspend fun getBytes(url: String): ByteArray?

    /**
     * Every train company that serves a National Rail station, as codes, not
     * only those on its board now (the station's "Companies" choice). Empty on
     * any failure. Not defaulted, as above.
     */
    suspend fun getRailStationOperators(naptanId: String): List<String>

    /**
     * Where a National Rail station's trains go directly (the "Where are you
     * going?" step). Null on any failure, so the step falls back to the board.
     * Not defaulted, as above.
     */
    suspend fun getRailStationReach(naptanId: String): RailStationReachResponse?

    /**
     * Every National Rail station's place (`GET /stations/rail-index`), for the
     * home banner's nearby stations, which the phone works out itself so its
     * location is never sent. [etag] is the copy held: [RailIndexFetch.unchanged]
     * when it is still current. Null when it could not be fetched.
     */
    suspend fun getRailIndex(etag: String?): RailIndexFetch? = null

    suspend fun getModes(): List<TransportMode>
    suspend fun getLines(mode: String): List<LineInfo>
    suspend fun searchStations(searchKey: String): List<StationBrief>
    suspend fun getRoute(lineId: String): LineRouteResponse
    suspend fun getLineStatuses(lineId: String?, mode: String? = null): List<LineStatus>
    suspend fun getPredictions(naptanId: String): PredictionsPayload

    /**
     * Closures at these stops.
     *
     * NOT defaulted, on purpose. It used to return an empty answer by default
     * "for test doubles", and iOS's `StreamBackedTflApiService` wraps this
     * interface delegate-by-hand and never passed it on, so on every iPhone every
     * closure request quietly answered "nothing" and the store saved `[]`, while
     * Android, which uses [TflApiServiceImpl] directly, showed them (found on a
     * device, 2026-11-30, I12-13). Abstract, a wrapper that forgets it does not compile.
     */
    suspend fun getStationNotices(ids: List<String>): StationNotices
}

/**
 * Ktor-based implementation of TflApiService
 */
class TflApiServiceImpl(private val client: HttpClient) : TflApiService {
    
    private val baseUrl = Platform.getBaseUrl() + "/api/v1"
    
    override suspend fun getModes(): List<TransportMode> {
        return client.get("$baseUrl/modes").body()
    }
    
    override suspend fun getLines(mode: String): List<LineInfo> {
        return client.get("$baseUrl/lines/mode/$mode").body()
    }
    
    override suspend fun searchStations(searchKey: String): List<StationBrief> {
        return client.get("$baseUrl/stations/search") {
            parameter("searchKey", searchKey)
        }.body()
    }
    
    override suspend fun getRoute(lineId: String): LineRouteResponse {
        return client.get("$baseUrl/lines/$lineId/route").body()
    }
    
    override suspend fun getLineStatuses(lineId: String?, mode: String?): List<LineStatus> {
        return client.get("$baseUrl/lines/status") {
            lineId?.let { parameter("lineId", it) }
            mode?.let { parameter("mode", it) }
        }.body()
    }
    
    /**
     * Throws on anything but 2xx.
     *
     * The client runs with `expectSuccess = false`, so without this check a 503
     * body (`{"error":"Upstream unavailable",…}`) decoded into an EMPTY
     * [PredictionsPayload] (every field defaulted) and was synced as a real,
     * empty board: "0:00 ago" over a TfL board's stale rows, "No departures"
     * stamped "as of now" on a rail board. Found on a staging rail board
     * (backend docs/national-rail/PROJECT_PLAN.md, Phase 5 findings). A throw is
     * what `DepartureRepository.refreshBoards` already treats as "failed: keep
     * the cached rows, stamp nothing".
     */
    override suspend fun getPredictions(naptanId: String): PredictionsPayload {
        val response = client.get("$baseUrl/stations/predictions/$naptanId")
        if (!response.status.isSuccess()) throw PredictionsUnavailableException(naptanId, response.status.value)
        return response.body()
    }

    override suspend fun getRailOperators(): RailOperatorsResponse {
        val response = client.get("$baseUrl/rail/operators")
        if (!response.status.isSuccess()) return RailOperatorsResponse()
        return response.body()
    }

    override suspend fun getRailStationOperators(naptanId: String): List<String> = try {
        val response = client.get("$baseUrl/stations/operators/$naptanId")
        if (response.status.isSuccess()) response.body<RailStationOperatorsResponse>().operators else emptyList()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        emptyList()
    }

    override suspend fun getRailStationReach(naptanId: String): RailStationReachResponse? = try {
        val response = client.get("$baseUrl/stations/reach/$naptanId")
        if (response.status.isSuccess()) response.body<RailStationReachResponse>() else null
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    override suspend fun getRailIndex(etag: String?): RailIndexFetch? = try {
        val response = client.get("$baseUrl/stations/rail-index") {
            if (!etag.isNullOrBlank()) headers.append(io.ktor.http.HttpHeaders.IfNoneMatch, etag)
        }
        when {
            response.status == io.ktor.http.HttpStatusCode.NotModified -> RailIndexFetch(body = null, etag = etag, unchanged = true)
            response.status.isSuccess() -> RailIndexFetch(
                body = response.body<String>(),
                etag = response.headers[io.ktor.http.HttpHeaders.ETag],
                unchanged = false,
            )
            else -> null
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    override suspend fun getBytes(url: String): ByteArray? = runCatching {
        // A link the server sent: only fetched from our own server, because
        // this client puts the app key on every request (see [isOwnServer]).
        if (!isOwnServer(url, Platform.getBaseUrl())) return@runCatching null
        val response = client.get(url)
        if (response.status.isSuccess()) response.readRawBytes() else null
    }.getOrNull()

    override suspend fun getStationNotices(ids: List<String>): StationNotices {
        return client.get("$baseUrl/stations/status") {
            parameter("ids", ids.joinToString(","))
        }.body()
    }
}

object TflApiServiceFactory {
    fun create(): TflApiService = NetworkModule.tflApi
}
/** The backend answered a predictions request with a non-2xx status: no board, not an empty board. */
class PredictionsUnavailableException(val naptanId: String, val status: Int) :
    Exception("predictions for $naptanId: HTTP $status")
