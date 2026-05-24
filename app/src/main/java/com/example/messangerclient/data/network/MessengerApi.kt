package com.example.messangerclient.data.network

import retrofit2.http.GET

interface MessengerApi {
    @GET("health")
    suspend fun health(): HealthResponse
}

data class HealthResponse(
    val status: String,
)
