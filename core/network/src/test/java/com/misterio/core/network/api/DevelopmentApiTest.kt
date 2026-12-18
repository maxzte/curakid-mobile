package com.misterio.core.network.api

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Retrofit

class DevelopmentApiTest : BaseApiTest<DevelopmentApi>() {

    override fun createApi(retrofit: Retrofit): DevelopmentApi = retrofit.create(DevelopmentApi::class.java)

    @Test
    fun `getLifePeriods sends correct request`() = runTest {
        val periodId = java.util.UUID.randomUUID()
        enqueueResponse("""
            [
                {
                    "id": "$periodId",
                    "code": "MONTH_1",
                    "label": "Month 1",
                    "description": {
                        "title": "First month",
                        "subtitle": "Early adaptation",
                        "milestones": {"movement": "Reflexes", "speech": "Crying", "cognition": "Focuses on faces"},
                        "tips": ["Tummy time"]
                    },
                    "minMonths": 0,
                    "maxMonths": 1,
                    "questions": []
                }
            ]
        """.trimIndent())

        val response = api.getLifePeriods()
        val request = mockWebServer.takeRequest()

        assertEquals("/api/v1/development/life-periods", request.path)
        assertEquals("GET", request.method)
        assertTrue(response.isSuccessful)
        assertEquals("MONTH_1", response.body()?.get(0)?.code)
    }
}
