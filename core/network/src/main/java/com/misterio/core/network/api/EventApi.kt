package com.misterio.core.network.api

import com.misterio.core.network.dto.EventRequest
import com.misterio.core.network.dto.EventResponse
import com.misterio.core.network.dto.PagedResponse
import com.misterio.core.network.dto.UpdateEventRequest
import com.misterio.core.network.dto.VaccineEventResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.UUID

private const val prefix = "api/v1/children/{childId}/events"

interface EventApi {

    @GET(prefix)
    suspend fun getEvents(
        @Path("childId") childId: UUID,
        @Query("startDate") startDate: String? = null,
        @Query("endDate") endDate: String? = null,
        @Query("page") page: Int = 0,
        @Query("size") size: Int = 100
    ): Response<PagedResponse<EventResponse>>

    @GET("$prefix/vaccines")
    suspend fun getVaccineEventsFor(@Path("childId") childId: UUID): Response<List<VaccineEventResponse>>

    @GET("$prefix/{eventId}")
    suspend fun getEvent(
        @Path("childId") childId: UUID,
        @Path("eventId") eventId: UUID,
    ): Response<EventResponse>

    @POST(prefix)
    suspend fun createEvent(
        @Path("childId") childId: UUID,
        @Body event: EventRequest,
    ): Response<EventResponse>

    @POST("$prefix/batch")
    suspend fun createEvents(
        @Path("childId") childId: UUID,
        @Body events: List<EventRequest>,
    ): Response<List<EventResponse>>

    @PUT("$prefix/{eventId}")
    suspend fun updateEvent(
        @Path("childId") childId: UUID,
        @Path("eventId") eventId: UUID,
        @Body event: UpdateEventRequest,
    ): Response<EventResponse>

    @DELETE("$prefix/{eventId}")
    suspend fun deleteEvent(
        @Path("childId") childId: UUID,
        @Path("eventId") eventId: UUID,
    ): Response<Unit>

}
