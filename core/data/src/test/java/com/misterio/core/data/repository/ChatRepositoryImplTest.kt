package com.misterio.core.data.repository

import com.misterio.core.database.dao.ChatDao
import com.misterio.core.database.entity.ChatMessageEntity
import com.misterio.core.domain.model.ChatStreamEvent
import com.misterio.core.domain.model.DomainError
import com.misterio.core.network.api.ChatApi
import com.misterio.core.network.dto.ChatMessageResponse
import com.misterio.core.network.dto.PagedResponse
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Response
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class ChatRepositoryImplTest {

    private val chatApi: ChatApi = mockk(relaxed = true)
    private val chatDao: ChatDao = mockk(relaxed = true)
    private val okHttpClient: OkHttpClient = mockk(relaxed = true)
    private val eventSourceFactory: EventSource.Factory = mockk()
    private val eventSource: EventSource = mockk(relaxed = true)

    private lateinit var repository: ChatRepositoryImpl

    private val childId = UUID.randomUUID()

    @Before
    fun setUp() {
        mockkStatic(EventSources::class)
        every { EventSources.createFactory(any()) } returns eventSourceFactory
        repository = ChatRepositoryImpl(chatApi, chatDao, okHttpClient)
    }

    @After
    fun tearDown() {
        unmockkStatic(EventSources::class)
    }

    @Test
    fun `getChatMessages maps entities to domain models`() = runTest {
        val msgId = UUID.randomUUID()
        val entity = ChatMessageEntity(
            id = msgId,
            childId = childId,
            userText = "Hello",
            aiText = "Hi",
            createdAt = "2026-12-17T10:00:00Z",
            isStreaming = false,
            urgencyLevel = "ROUTINE",
            verifiedSources = listOf("WHO")
        )
        every { chatDao.getMessagesForChild(childId) } returns flowOf(listOf(entity))

        val messages = repository.getChatMessages(childId).first()

        assertEquals(1, messages.size)
        assertEquals(msgId, messages.first().id)
        assertEquals("Hello", messages.first().userText)
        assertEquals(listOf("WHO"), messages.first().verifiedSources)
    }

    @Test
    fun `syncChatHistory inserts mapped messages into dao`() = runTest {
        val dto = ChatMessageResponse(
            id = UUID.randomUUID(),
            childId = childId,
            userText = "Q",
            aiText = "A",
            createdAt = "2026-12-17T10:00:00Z",
            urgencyLevel = "URGENT_RED_FLAG",
            verifiedSources = listOf("WHO 2024")
        )
        val page = PagedResponse(
            content = listOf(dto),
            pageNumber = 0,
            pageSize = 20,
            totalElements = 1,
            totalPages = 1,
            last = true
        )
        coEvery { chatApi.getChatHistory(childId) } returns Response.success(page)

        val result = repository.syncChatHistory(childId)

        assertTrue(result.isSuccess)
        coVerify { chatDao.insertMessages(match { it.size == 1 && it.first().id == dto.id }) }
    }

    @Test
    fun `startChatStream emits chunks then closes`() = runTest {
        val listenerSlot = slot<EventSourceListener>()
        every { eventSourceFactory.newEventSource(any(), capture(listenerSlot)) } returns eventSource

        val collected = mutableListOf<ChatStreamEvent>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            repository.startChatStream(UUID.randomUUID(), childId, "Fever?").toList(collected)
        }

        val listener = listenerSlot.captured
        listener.onEvent(eventSource, id = "1", type = "chunk", data = "Hello ")
        listener.onEvent(eventSource, id = "2", type = "chunk", data = "Seek care.")
        listener.onClosed(eventSource)
        job.join()

        assertEquals(2, collected.size)
        assertEquals("Hello ", (collected[0] as ChatStreamEvent.Chunk).text)
        assertEquals("Seek care.", (collected[1] as ChatStreamEvent.Chunk).text)
    }

    @Test
    fun `startChatStream maps HTTP 401 failure to AuthenticationError`() = runTest {
        val listenerSlot = slot<EventSourceListener>()
        every { eventSourceFactory.newEventSource(any(), capture(listenerSlot)) } returns eventSource

        val httpResponse = okhttp3.Response.Builder()
            .request(Request.Builder().url("https://example.com/chat").build())
            .protocol(Protocol.HTTP_1_1)
            .code(401)
            .message("Unauthorized")
            .build()

        var caughtError: Throwable? = null
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            try {
                repository.startChatStream(UUID.randomUUID(), childId, "Hi").collect {}
            } catch (e: Throwable) {
                caughtError = e
            }
        }

        listenerSlot.captured.onFailure(eventSource, null, httpResponse)
        job.join()

        assertTrue(caughtError is DomainError.AuthenticationError)
    }
}
