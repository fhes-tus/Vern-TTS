package com.veritas.reader

import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Everything that can go wrong with a request, in terms a reader can act on. */
internal enum class AiProblem(val retryable: Boolean = false) {
    NO_KEY, KEY_REJECTED,
    LIMIT(retryable = true), OUT_OF_CREDIT,
    MODEL_MISSING, TOO_LONG, BAD_REQUEST, REFUSED, UNUSABLE,
    PROVIDER_DOWN(retryable = true), OFFLINE(retryable = true),
    /** Never sent again: the provider may already have done, and charged for, the work. */
    TIMED_OUT,
    DROPPED, CUT_SHORT, BUSY
}

/** [message] is for logs. Provider error text is never shown or logged: it can hold account details. */
internal class AiException(
    val problem: AiProblem,
    val retryAfterSeconds: Long? = null,
    cause: Throwable? = null
) : IllegalStateException("AI request failed: $problem", cause)

/** JSON a reply must follow. Gemini enforces [schema]; every other provider is shown [example]. */
internal class AiJsonFormat(val schema: JSONObject, val example: String)

internal class AiHttpRequest(
    val url: String,
    val headers: Map<String, String>,
    val body: String,
    /** Custom endpoints may not support streaming, so they answer in one piece. */
    val streamed: Boolean
)

private const val AI_MAX_REPLY_TOKENS = 8_192

internal fun buildAiRequest(profile: AiStudyProfile, prompt: String, format: AiJsonFormat? = null): AiHttpRequest {
    if (profile.apiKey.isBlank()) throw AiException(AiProblem.NO_KEY)
    val json = mapOf("Content-Type" to "application/json; charset=utf-8")
    val fullPrompt = if (format == null || profile.provider == AiProvider.GEMINI) prompt else
        "$prompt\n\nReply with only a JSON array in exactly this form, with no Markdown fences and no other text:\n${format.example}"
    val messages = JSONArray().put(JSONObject().put("role", "user").put("content", fullPrompt))
    return when (profile.provider) {
        AiProvider.GEMINI -> {
            val body = JSONObject().put(
                "contents",
                JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", fullPrompt))))
            )
            if (format != null) {
                body.put(
                    "generationConfig",
                    JSONObject().put("response_mime_type", "application/json").put("response_schema", format.schema)
                )
            }
            AiHttpRequest(
                "${AiProvider.GEMINI.defaultEndpoint}/${profile.model}:streamGenerateContent?alt=sse",
                json + ("x-goog-api-key" to profile.apiKey), body.toString(), streamed = true
            )
        }
        AiProvider.ANTHROPIC -> AiHttpRequest(
            profile.endpoint,
            json + mapOf("x-api-key" to profile.apiKey, "anthropic-version" to "2023-06-01"),
            JSONObject().put("model", profile.model).put("max_tokens", AI_MAX_REPLY_TOKENS)
                .put("messages", messages).put("stream", true).toString(),
            streamed = true
        )
        else -> {
            val streamed = profile.provider != AiProvider.CUSTOM
            val body = JSONObject().put("model", profile.model).put("messages", messages)
            if (streamed) body.put("stream", true) else body.put("temperature", 0.3)
            AiHttpRequest(profile.endpoint, json + ("Authorization" to "Bearer ${profile.apiKey}"), body.toString(), streamed)
        }
    }
}

internal fun aiProblemForStatus(status: Int, errorBody: String): AiProblem {
    val text = errorBody.lowercase()
    return when {
        status == 401 || status == 403 -> AiProblem.KEY_REJECTED
        // Gemini reports a bad key as a plain 400.
        status == 400 && ("api key" in text || "api_key" in text) -> AiProblem.KEY_REJECTED
        status == 402 || "insufficient_quota" in text || "credit balance" in text -> AiProblem.OUT_OF_CREDIT
        status == 429 -> AiProblem.LIMIT
        status == 404 -> AiProblem.MODEL_MISSING
        status == 413 || (status == 400 && ("too long" in text || "context length" in text || "context_length" in text ||
            "maximum context" in text || "token count" in text)) -> AiProblem.TOO_LONG
        status >= 500 -> AiProblem.PROVIDER_DOWN
        else -> AiProblem.BAD_REQUEST
    }
}

/**
 * Sends one request and reports text as it arrives. Cancelling the caller closes the
 * connection straight away, so a stopped request stops being generated and paid for.
 */
internal suspend fun postAi(
    request: AiHttpRequest,
    provider: AiProvider,
    connectTimeoutMs: Int = 20_000,
    /** Longest silence, not longest answer: each piece of a streamed reply starts it again. */
    readTimeoutMs: Int = if (request.streamed) 60_000 else 120_000,
    onText: suspend (String) -> Unit
): Unit = withContext(Dispatchers.IO) {
    coroutineScope {
        val connection = (URL(request.url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            requestMethod = "POST"
            request.headers.forEach(::setRequestProperty)
            setRequestProperty("Accept", if (request.streamed) "text/event-stream" else "application/json")
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            doOutput = true
        }
        // Blocking reads ignore cancellation; closing the socket from another thread ends them.
        val closer = launch(start = CoroutineStart.UNDISPATCHED) {
            try { awaitCancellation() } finally { connection.disconnect() }
        }
        try {
            connection.outputStream.use { it.write(request.body.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            if (status !in 200..299) {
                val errorBody = runCatching {
                    connection.errorStream?.bufferedReader()?.use { reader ->
                        val buffer = CharArray(8_000)
                        val count = reader.read(buffer)
                        if (count > 0) String(buffer, 0, count) else ""
                    }
                }.getOrNull().orEmpty()
                throw AiException(aiProblemForStatus(status, errorBody), connection.getHeaderField("Retry-After")?.toLongOrNull())
            }
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                if (request.streamed) readStudyStream(reader, provider, onText) else readWholeReply(reader.readText(), onText)
            }
        } catch (failure: IOException) {
            currentCoroutineContext().ensureActive()
            throw AiException(
                when (failure) {
                    is SocketTimeoutException -> AiProblem.TIMED_OUT
                    is UnknownHostException, is ConnectException, is NoRouteToHostException -> AiProblem.OFFLINE
                    else -> AiProblem.DROPPED
                },
                cause = failure
            )
        } finally {
            closer.cancel()
        }
    }
}

private suspend fun readWholeReply(reply: String, onText: suspend (String) -> Unit) {
    val choice = try {
        JSONObject(reply).optJSONArray("choices")?.optJSONObject(0)
    } catch (_: JSONException) { null } ?: throw AiException(AiProblem.UNUSABLE)
    val message = choice.optJSONObject("message")
    val text = if (message == null || message.isNull("content")) "" else message.optString("content")
    if (text.isNotEmpty()) onText(text)
    when (if (choice.isNull("finish_reason")) "" else choice.optString("finish_reason")) {
        "length" -> throw AiException(AiProblem.CUT_SHORT)
        "content_filter" -> throw AiException(AiProblem.REFUSED)
    }
}

/**
 * Tries again only when the provider cannot have started the work: it refused the request or
 * could not be reached. Nothing is repeated once any text has arrived.
 */
internal suspend fun <T> retryAi(
    attempts: Int = 3,
    firstDelayMs: Long = 1_000,
    maxDelayMs: Long = 8_000,
    started: () -> Boolean = { false },
    block: suspend () -> T
): T {
    var wait = firstDelayMs
    repeat(attempts - 1) {
        try {
            return block()
        } catch (failure: AiException) {
            if (!failure.problem.retryable || started()) throw failure
            delay((failure.retryAfterSeconds?.times(1_000) ?: wait).coerceIn(0, maxDelayMs))
            wait = (wait * 2).coerceAtMost(maxDelayMs)
        }
    }
    return block()
}

/** One whole request: build, send, retry safely, and collect the text. */
internal suspend fun askAi(
    profile: AiStudyProfile,
    prompt: String,
    format: AiJsonFormat? = null,
    onText: suspend (String) -> Unit = {}
): String {
    val request = buildAiRequest(profile, prompt, format)
    val answer = StringBuilder()
    retryAi(started = { answer.isNotEmpty() }) {
        postAi(request, profile.provider) { piece ->
            if (answer.length + piece.length > 120_000) throw AiException(AiProblem.CUT_SHORT)
            answer.append(piece)
            onText(piece)
        }
    }
    if (answer.isBlank()) throw AiException(AiProblem.UNUSABLE)
    return answer.toString()
}

/** A sentence that says what happened and what to do about it. */
internal fun aiProblemMessage(context: android.content.Context, failure: Throwable): String = context.getString(
    when ((failure as? AiException)?.problem) {
        AiProblem.NO_KEY -> R.string.ai_problem_no_key
        AiProblem.KEY_REJECTED -> R.string.ai_problem_key
        AiProblem.LIMIT -> R.string.ai_problem_limit
        AiProblem.OUT_OF_CREDIT -> R.string.ai_problem_credit
        AiProblem.MODEL_MISSING -> R.string.ai_problem_model
        AiProblem.TOO_LONG -> R.string.ai_problem_too_long
        AiProblem.REFUSED -> R.string.ai_problem_refused
        AiProblem.UNUSABLE -> R.string.ai_problem_unusable
        AiProblem.PROVIDER_DOWN -> R.string.ai_problem_provider_down
        AiProblem.OFFLINE -> R.string.ai_problem_offline
        AiProblem.TIMED_OUT -> R.string.ai_problem_timeout
        AiProblem.DROPPED -> R.string.ai_problem_dropped
        AiProblem.CUT_SHORT -> R.string.ai_problem_cut_short
        AiProblem.BUSY -> R.string.ai_problem_busy
        AiProblem.BAD_REQUEST, null -> R.string.ai_problem_other
    }
)
