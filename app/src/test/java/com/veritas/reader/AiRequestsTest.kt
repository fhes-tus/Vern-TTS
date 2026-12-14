package com.veritas.reader

import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AiRequestsTest {
    private val format = AiJsonFormat(JSONObject().put("type", "ARRAY"), """[{"front": "x", "back": "y"}]""")
    private fun profile(provider: AiProvider) =
        AiStudyProfile.create(provider, if (provider == AiProvider.CUSTOM) "local" else "", "https://example.org/chat", "test-key")

    @Test fun everyProviderIsToldTheExactReplyFormat() {
        AiProvider.entries.forEach { provider ->
            val request = buildAiRequest(profile(provider), "Make cards.\n| a | b |", format)
            val body = JSONObject(request.body)
            assertFalse("$provider leaks its key into the body", request.body.contains("test-key"))
            assertTrue("$provider", request.headers.values.any { "test-key" in it })
            if (provider == AiProvider.GEMINI) {
                assertEquals("ARRAY", body.getJSONObject("generationConfig").getJSONObject("response_schema").getString("type"))
            } else {
                val prompt = body.getJSONArray("messages").getJSONObject(0).getString("content")
                assertTrue("$provider", format.example in prompt)
                assertTrue("$provider changes table rows", "| a | b |" in prompt)
            }
            assertEquals(provider != AiProvider.CUSTOM, request.streamed)
        }
        assertThrows(AiException::class.java) {
            buildAiRequest(AiStudyProfile.create(AiProvider.OPENAI, "", "", ""), "Hi")
        }
    }

    @Test fun providerErrorsBecomeReasonsAReaderCanActOn() {
        assertEquals(AiProblem.KEY_REJECTED, aiProblemForStatus(401, ""))
        assertEquals(AiProblem.KEY_REJECTED, aiProblemForStatus(400, "API key not valid. Please pass a valid API key."))
        assertEquals(AiProblem.OUT_OF_CREDIT, aiProblemForStatus(429, """{"error":{"code":"insufficient_quota"}}"""))
        assertEquals(AiProblem.LIMIT, aiProblemForStatus(429, "slow down"))
        assertEquals(AiProblem.MODEL_MISSING, aiProblemForStatus(404, ""))
        assertEquals(AiProblem.TOO_LONG, aiProblemForStatus(400, "maximum context length is 8192 tokens"))
        assertEquals(AiProblem.PROVIDER_DOWN, aiProblemForStatus(529, ""))
        assertEquals(AiProblem.BAD_REQUEST, aiProblemForStatus(400, "nope"))
    }

    @Test fun onlyUnstartedWorkIsTriedAgain() = runBlocking {
        suspend fun attemptsFor(problem: AiProblem, started: Boolean = false): Int {
            var attempts = 0
            runCatching { retryAi<Unit>(firstDelayMs = 1, maxDelayMs = 2, started = { started }) { attempts++; throw AiException(problem) } }
            return attempts
        }
        assertEquals(3, attemptsFor(AiProblem.LIMIT))
        assertEquals(3, attemptsFor(AiProblem.OFFLINE))
        assertEquals("A timed-out request may already be paid for", 1, attemptsFor(AiProblem.TIMED_OUT))
        assertEquals(1, attemptsFor(AiProblem.KEY_REJECTED))
        assertEquals("Never repeat once text has arrived", 1, attemptsFor(AiProblem.PROVIDER_DOWN, started = true))
        var calls = 0
        assertEquals("done", retryAi(firstDelayMs = 1) { if (++calls < 2) throw AiException(AiProblem.LIMIT) else "done" })
    }

    @Test fun readsAStreamFromARealConnection() = server({ socket ->
        socket.reply("200 OK", "data: {\"choices\":[{\"delta\":{\"content\":\"Hel\"}}]}\n\n" +
            "data: {\"choices\":[{\"delta\":{\"content\":\"lo\"},\"finish_reason\":\"stop\"}]}\n\n")
    }) { url, _ ->
        val text = StringBuilder()
        postAi(request(url), AiProvider.OPENAI) { text.append(it) }
        assertEquals("Hello", text.toString())
    }

    @Test fun reportsHttpErrorsWithoutTheProvidersText() = server({ it.reply("429 Too Many Requests", "account acct_123", "Retry-After: 7") }) { url, _ ->
        val failure = runCatching { postAi(request(url), AiProvider.OPENAI) {} }.exceptionOrNull() as AiException
        assertEquals(AiProblem.LIMIT, failure.problem)
        assertEquals(7L, failure.retryAfterSeconds)
        assertFalse(failure.message.orEmpty().contains("acct_123"))
    }

    @Test fun silenceTimesOutOnceAndIsNotSentAgain() {
        val release = CountDownLatch(1)
        server({ release.await(5, TimeUnit.SECONDS) }) { url, requests ->
            val failure = runCatching {
                retryAi(firstDelayMs = 1) { postAi(request(url), AiProvider.OPENAI, readTimeoutMs = 200) {} }
            }.exceptionOrNull() as AiException
            assertEquals(AiProblem.TIMED_OUT, failure.problem)
            assertEquals(1, requests.get())
            release.countDown()
        }
    }

    @Test fun stoppingClosesTheConnectionAtOnce() {
        val arrived = CountDownLatch(1)
        val closed = CountDownLatch(1)
        server({ socket ->
            socket.readRequest()
            arrived.countDown()
            // Blocks until the client hangs up.
            if (runCatching { socket.getInputStream().read() }.getOrDefault(-1) == -1) closed.countDown()
        }) { url, requests ->
            val job = launch(Dispatchers.Default) { retryAi { postAi(request(url), AiProvider.OPENAI) {} } }
            assertTrue(arrived.await(5, TimeUnit.SECONDS))
            withTimeout(5_000) { job.cancelAndJoin() }
            assertTrue("The provider must see the connection close", closed.await(5, TimeUnit.SECONDS))
            assertEquals(1, requests.get())
        }
    }

    @Test fun cardsAndQuestionsAreCheckedBeforeTheyAreShown() {
        val source = "[Page 3]\nStoics valued calm."
        val cards = usableFlashcards(
            AiResultParser.parseFlashcards("""[{"front":"Who valued calm?","back":"Stoics","page":3},
                {"front":"who valued calm?","back":"Again","page":3},{"front":"Made up","back":"Yes","page":99}]"""), source, 8)
        assertEquals(listOf(3, null), cards.map { it.page })
        assertEquals("Stoics\n\nPage 3", cards.first().withPage { "Page $it" }.back)
        assertNull(cards.first().withPage { "Page $it" }.page)

        val quiz = usableQuestions(
            AiResultParser.parseQuiz("""[{"question":"Who?","options":["A) Stoics","B) Cynics"],"answer":"A","explanation":"Said so.","page":3}]"""), source, 5)
        assertEquals(listOf("Stoics", "Cynics"), quiz.single().options)
        assertEquals("Stoics", quiz.single().answer)
        assertTrue(quiz.single().isPlayable)
        assertEquals(AiProblem.UNUSABLE, assertThrows(AiException::class.java) { usableFlashcards(emptyList(), source, 8) }.problem)
    }

    @Test fun sourceMarksPagesAndSamplesLongBooks() {
        val short = studySource(listOf(ReaderSentence(0, "One.", 4), ReaderSentence(1, "Two.", 4), ReaderSentence(2, "Three.", 5)))
        assertEquals("[Page 4]\nOne. Two.\n\n[Page 5]\nThree.", short)
        assertEquals(setOf(4, 5), pagesInSource(short))
        val book = (0 until 6_000).map { ReaderSentence(it, "Sentence number $it ends here.", it / 20 + 1) }
        val sampled = studySource(book)
        assertTrue("${sampled.length}", sampled.length <= AI_STUDY_EXCERPT_LIMIT)
        val pages = pagesInSource(sampled)
        assertTrue(1 in pages)
        assertTrue("Reaches the end: ${pages.max()}", pages.max() >= 299)
        (0 until 3).forEach { third -> assertTrue("third $third", pages.any { (it - 1) / 100 == third }) }
    }

    private fun request(url: String) = AiHttpRequest(url, mapOf("Content-Type" to "application/json"), "{}", streamed = true)

    private fun Socket.readRequest() {
        val input = getInputStream()
        val head = StringBuilder()
        while (!head.endsWith("\r\n\r\n")) head.append(input.read().also { if (it < 0) return }.toChar())
        val length = Regex("(?i)content-length: (\\d+)").find(head)?.groupValues?.get(1)?.toInt() ?: 0
        repeat(length) { input.read() }
    }

    private fun Socket.reply(status: String, body: String, vararg headers: String) {
        readRequest()
        val extra = headers.joinToString("") { "$it\r\n" }
        getOutputStream().apply {
            write("HTTP/1.1 $status\r\nContent-Type: text/event-stream\r\n${extra}Connection: close\r\n\r\n$body".toByteArray())
            flush()
        }
    }

    private fun server(handle: (Socket) -> Unit, test: suspend kotlinx.coroutines.CoroutineScope.(String, AtomicInteger) -> Unit) {
        val requests = AtomicInteger()
        ServerSocket(0, 10, InetAddress.getLoopbackAddress()).use { server ->
            thread(isDaemon = true) {
                while (!server.isClosed) {
                    val socket = runCatching { server.accept() }.getOrNull() ?: break
                    requests.incrementAndGet()
                    thread(isDaemon = true) { socket.use { runCatching { handle(it) } } }
                }
            }
            runBlocking { test("http://127.0.0.1:${server.localPort}/", requests) }
        }
    }
}
