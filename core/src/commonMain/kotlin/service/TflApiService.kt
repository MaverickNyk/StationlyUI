package com.stationly.core.service

import com.stationly.core.model.*
import com.stationly.core.platform.Platform
import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.request.*

/**
 * TFL API Service Interface
 * 
 * Base URL: https://api.stationly.co.uk/api/v1
 */
interface TflApiService {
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
    
    override suspend fun getPredictions(naptanId: String): PredictionsPayload {
        return client.get("$baseUrl/stations/predictions/$naptanId").body()
    }

    override suspend fun getStationNotices(ids: List<String>): StationNotices {
        return client.get("$baseUrl/stations/status") {
            parameter("ids", ids.joinToString(","))
        }.body()
    }
}

object TflApiServiceFactory {
    fun create(): TflApiService = NetworkModule.tflApi
}