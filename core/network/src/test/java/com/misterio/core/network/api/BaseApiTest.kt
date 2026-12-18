package com.misterio.core.network.api

import com.misterio.core.network.serialization.NetworkJson
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

abstract class BaseApiTest<T : Any> {

    protected lateinit var mockWebServer: MockWebServer
    protected lateinit var api: T

    abstract fun createApi(retrofit: Retrofit): T

    @Before
    fun setup() {
        mockWebServer = MockWebServer()
        mockWebServer.start()

        val retrofit = Retrofit.Builder()
            .baseUrl(mockWebServer.url("/"))
            .addConverterFactory(NetworkJson.json.asConverterFactory("application/json".toMediaType()))
            .build()

        api = createApi(retrofit)
    }

    @After
    fun tearDown() {
        mockWebServer.shutdown()
    }

    protected fun enqueueResponse(body: String, code: Int = 200) {
        mockWebServer.enqueue(
            MockResponse()
                .setBody(body)
                .setResponseCode(code)
        )
    }
}
