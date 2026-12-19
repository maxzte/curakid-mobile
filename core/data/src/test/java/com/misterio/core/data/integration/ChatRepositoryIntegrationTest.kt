package com.misterio.core.data.integration

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.misterio.core.data.repository.ChatRepositoryImpl
import com.misterio.core.database.AppDatabase
import com.misterio.core.database.dao.ChatDao
import com.misterio.core.database.dao.ChildDao
import com.misterio.core.database.entity.ChildEntity
import com.misterio.core.domain.model.ChatMessage
import com.misterio.core.domain.model.ChatStreamEvent
import com.misterio.core.domain.model.DomainError
import com.misterio.core.network.api.ChatApi
import com.misterio.core.network.serialization.NetworkJson
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.time.LocalDate
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChatRepositoryIntegrationTest {

    private lateinit var mockWebServer: MockWebServer
    private lateinit var db: AppDatabase
    private lateinit var childDao: ChildDao
    private lateinit var chatDao: ChatDao
    private lateinit var chatRepository: ChatRepositoryImpl

    @Before
    fun setUp() {
        mockWebServer = MockWebServer()
        mockWebServer.start()

        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
        childDao = db.childDao()
        chatDao = db.chatDao()

        val mockUrl = mockWebServer.url("/")
        val sseClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val rewrittenUrl = chain.request().url.newBuilder()
                    .scheme(mockUrl.scheme)
                    .host(mockUrl.host)
                    .port(mockUrl.port)
                    .build()
                chain.proceed(chain.request().newBuilder().url(rewrittenUrl).build())
            }
            .build()

        val retrofit = Retrofit.Builder()
            .baseUrl(mockUrl)
            .addConverterFactory(NetworkJson.json.asConverterFactory("application/json".toMediaType()))
            .build()

        chatRepository = ChatRepositoryImpl(
            chatApi = retrofit.create(ChatApi::class.java),
            chatDao = chatDao,
            okHttpClient = sseClient
        )
    }

    @After
    fun tearDown() {
        db.close()
        mockWebServer.shutdown()
    }

    @Test
    fun syncChatHistory_fetchesFromServerAndPersistsOrderedMessagesInRoom() = runTest {
        val childId = UUID.randomUUID()
        seedChild(childId)
        val msg1 = UUID.randomUUID()
        val msg2 = UUID.randomUUID()
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "content": [
                    {
                      "id": "$msg1",
                      "childId": "$childId",
                      "userText": "Hello",
                      "aiText": "Hi! How can I help?",
                      "createdAt": "2026-10-01T10:00:00Z",
                      "urgencyLevel": "ROUTINE",
                      "verifiedSources": ["WHO"]
                    },
                    {
                      "id": "$msg2",
                      "childId": "$childId",
                      "userText": "Fever 38.2",
                      "aiText": "Monitor hydration and consult a pediatrician.",
                      "createdAt": "2026-10-01T10:05:00Z",
                      "urgencyLevel": "MODERATE",
                      "verifiedSources": []
                    }
                  ],
                  "pageNumber": 0,
                  "pageSize": 20,
                  "totalElements": 2,
                  "totalPages": 1,
                  "last": true
                }
                """.trimIndent()
            )
        )

        val result = chatRepository.syncChatHistory(childId)
        assertTrue(result.isSuccess)

        val request = mockWebServer.takeRequest()
        assertEquals("GET", request.method)
        assertTrue(request.path?.startsWith("/api/v1/chat/history/$childId") == true)

        val messages = chatRepository.getChatMessages(childId).first()
        assertEquals(2, messages.size)
        assertTrue(messages.any { it.id == msg1 && it.userText == "Hello" && it.verifiedSources == listOf("WHO") })
        assertTrue(messages.any { it.id == msg2 && it.urgencyLevel == "MODERATE" })
    }

    @Test
    fun saveMessage_persistsToChatDaoAndEmitsViaFlow() = runTest {
        val childId = UUID.randomUUID()
        seedChild(childId)
        val message = ChatMessage(
            id = UUID.randomUUID(),
            childId = childId,
            userText = "Local question",
            aiText = "",
            createdAt = "2026-10-01T12:00:00Z",
            isStreaming = true,
            urgencyLevel = "ROUTINE",
            verifiedSources = emptyList()
        )

        chatRepository.saveMessage(message)

        val stored = chatRepository.getChatMessages(childId).first()
        assertEquals(1, stored.size)
        assertEquals("Local question", stored.first().userText)
        assertTrue(stored.first().isStreaming)
    }

    @Test
    fun startChatStream_streamsSseMetadataAndChunksAndCompletes() = runTest {
        val sseBody = buildString {
            append("event: metadata\n")
            append("""data: {"urgencyLevel":"LOW","intent":"GENERAL","statusMessage":"ok","verifiedSources":["CDC"],"suggestedPrompts":["More?"]}""")
            append("\n\n")
            append("data: First chunk \n\n")
            append("data: Second chunk\n\n")
        }
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", "text/event-stream")
                .setBody(sseBody)
        )

        val events = chatRepository.startChatStream(
            id = UUID.randomUUID(),
            childId = UUID.randomUUID(),
            text = "What about sleep?"
        ).toList()

        val request = mockWebServer.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/chat/stream", request.path)

        assertTrue(events.any { it is ChatStreamEvent.Metadata && it.verifiedSources == listOf("CDC") })
        val chunks = events.filterIsInstance<ChatStreamEvent.Chunk>().map { it.text }
        assertEquals(2, chunks.size)
        assertTrue(chunks[0].startsWith("First chunk"))
        assertEquals("Second chunk", chunks[1])
    }

    @Test
    fun startChatStream_http500_closesFlowWithServerError() = runTest {
        mockWebServer.enqueue(MockResponse().setResponseCode(500).setBody("Internal error"))

        var caught: Throwable? = null
        try {
            chatRepository.startChatStream(
                id = UUID.randomUUID(),
                childId = UUID.randomUUID(),
                text = "Trigger 500"
            ).toList()
        } catch (e: Throwable) {
            caught = e
        }

        assertTrue("Expected DomainError.ServerError, got: $caught", caught is DomainError.ServerError)
    }

    @Test
    fun startChatStream_malformedSseMetadata_ignoresMalformedAndEmitsFollowingChunks() = runTest {
        val sseBody = buildString {
            append("event: metadata\n")
            append("data: {broken\n\n")
            append("data: Valid chunk\n\n")
        }
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", "text/event-stream")
                .setBody(sseBody)
        )

        val events = chatRepository.startChatStream(
            id = UUID.randomUUID(),
            childId = UUID.randomUUID(),
            text = "Malformed metadata"
        ).toList()

        val chunks = events.filterIsInstance<ChatStreamEvent.Chunk>().map { it.text }
        assertEquals(listOf("Valid chunk"), chunks)
    }

    private suspend fun seedChild(childId: UUID) {
        childDao.insertChild(
            ChildEntity(
                id = childId,
                name = "ChatChild",
                birthDate = LocalDate.of(2024, 2, 1),
                gender = "FEMALE",
                isPremature = false,
                gestationalWeeks = null,
                allergies = emptyList(),
                chronicDiseases = emptyList(),
                pastDiseases = emptyList(),
                specialFeatures = emptyList(),
                isSynced = true
            )
        )
    }
}
