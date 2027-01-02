package com.example.data.remote

import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Process-wide singleton OkHttpClient base pool shared via `.newBuilder()` across
 * TMDB, AniList, TVmaze, MangaDex, Timeline Blueprints, Coil artwork, and Gemini recap clients.
 * Reuses HTTP/2 streams, dispatcher threads, sockets, and TLS session cache.
 */
object NovaHttpPool {
    val baseClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(ConnectionPool(10, 5, TimeUnit.MINUTES))
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    fun derive(
        connectTimeoutSec: Long = 8L,
        readTimeoutSec: Long = 10L,
        writeTimeoutSec: Long = 10L,
        retryOnConnectionFailure: Boolean = true
    ): OkHttpClient = baseClient.newBuilder()
        .connectTimeout(connectTimeoutSec, TimeUnit.SECONDS)
        .readTimeout(readTimeoutSec, TimeUnit.SECONDS)
        .writeTimeout(writeTimeoutSec, TimeUnit.SECONDS)
        .retryOnConnectionFailure(retryOnConnectionFailure)
        .build()
}
