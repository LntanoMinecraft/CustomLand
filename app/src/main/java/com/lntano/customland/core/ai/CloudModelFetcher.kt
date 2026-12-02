package com.lntano.customland.core.ai

import com.lntano.customland.core.log.AppLogger
import com.lntano.customland.core.log.LogSanitizer
import com.lntano.customland.data.db.LogLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

enum class ModelFetchErrorCode {
    INVALID_ENDPOINT,
    MISSING_API_KEY,
    HTTP_ERROR,
    EMPTY_OR_UNSUPPORTED,
    NETWORK_ERROR
}

data class ModelFetchOutcome(
    val success: Boolean,
    val models: List<String> = emptyList(),
    val modelsUrl: String? = null,
    val httpStatus: Int? = null,
    val durationMs: Long = 0L,
    val fromCache: Boolean = false,
    val errorCode: ModelFetchErrorCode? = null,
    val errorDetail: String? = null
)

/**
 * Fetches available cloud model IDs via GET /models derived from the configured completion endpoint.
 * Shares the OkHttp connection pool with [CloudAiRecognizer], caches results per normalized base URL,
 * supports multi-format responses (OpenAI data[], Ollama/Gemini models[], top-level array), and logs
 * sanitized telemetry under CLOUD_API.
 */
class CloudModelFetcher(baseClient: OkHttpClient) {

    private val client: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val cache = ConcurrentHashMap<String, List<String>>()

    fun getCachedModels(endpoint: String): List<String>? {
        val url = deriveModelsUrl(endpoint) ?: return null
        return cache[url]
    }

    suspend fun fetchModels(
        endpoint: String,
        apiKey: String,
        forceRefresh: Boolean = false
    ): ModelFetchOutcome = withContext(Dispatchers.IO) {
        val modelsUrl = deriveModelsUrl(endpoint)
        if (modelsUrl == null) {
            AppLogger.cloudApi(
                title = "获取模型列表失败",
                summary = "接口地址无效：$endpoint",
                level = LogLevel.WARN,
                detailPayload = "Input Endpoint: $endpoint"
            )
            return@withContext ModelFetchOutcome(
                success = false,
                errorCode = ModelFetchErrorCode.INVALID_ENDPOINT,
                errorDetail = "Invalid HTTP/HTTPS endpoint URL"
            )
        }

        if (!forceRefresh) {
            val cached = cache[modelsUrl]
            if (!cached.isNullOrEmpty()) {
                return@withContext ModelFetchOutcome(
                    success = true,
                    models = cached,
                    modelsUrl = modelsUrl,
                    fromCache = true
                )
            }
        }

        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            AppLogger.cloudApi(
                title = "获取模型列表跳过",
                summary = "未填写 API Key · $modelsUrl",
                level = LogLevel.WARN,
                detailPayload = "Derived URL: $modelsUrl"
            )
            return@withContext ModelFetchOutcome(
                success = false,
                modelsUrl = modelsUrl,
                errorCode = ModelFetchErrorCode.MISSING_API_KEY,
                errorDetail = "API Key is empty"
            )
        }

        val start = System.currentTimeMillis()
        runCatching {
            val request = Request.Builder()
                .url(modelsUrl)
                .header("Authorization", "Bearer $cleanKey")
                .header("Accept", "application/json")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                val elapsed = System.currentTimeMillis() - start
                val code = response.code
                val rawBody = response.body?.string().orEmpty()
                val sanitizedHeader = LogSanitizer.sanitize("Authorization: Bearer $cleanKey", cleanKey)
                val sanitizedBody = LogSanitizer.sanitize(rawBody, cleanKey)

                if (!response.isSuccessful) {
                    val snippet = sanitizedBody.replace('\n', ' ').trim().take(160)
                    AppLogger.cloudApi(
                        title = "获取模型列表失败",
                        summary = "HTTP $code · $modelsUrl · ${elapsed}ms",
                        level = LogLevel.ERROR,
                        detailPayload = buildString {
                            appendLine("GET $modelsUrl")
                            appendLine(sanitizedHeader)
                            appendLine("HTTP Status: $code")
                            appendLine("Latency: $elapsed ms")
                            if (sanitizedBody.isNotBlank()) {
                                appendLine("\n--- Response ---")
                                appendLine(sanitizedBody.take(2500))
                            }
                        },
                        durationMs = elapsed,
                        httpStatus = code
                    )
                    return@withContext ModelFetchOutcome(
                        success = false,
                        modelsUrl = modelsUrl,
                        httpStatus = code,
                        durationMs = elapsed,
                        errorCode = ModelFetchErrorCode.HTTP_ERROR,
                        errorDetail = if (snippet.isNotBlank()) "HTTP $code: $snippet" else "HTTP $code"
                    )
                }

                val models = parseModelsResponse(rawBody, modelsUrl)
                if (models.isEmpty()) {
                    AppLogger.cloudApi(
                        title = "模型列表为空",
                        summary = "HTTP $code · 未解析出可用模型 · ${elapsed}ms",
                        level = LogLevel.WARN,
                        detailPayload = buildString {
                            appendLine("GET $modelsUrl")
                            appendLine(sanitizedHeader)
                            appendLine("HTTP Status: $code")
                            appendLine("Parsed Models: 0")
                            if (sanitizedBody.isNotBlank()) {
                                appendLine("\n--- Response ---")
                                appendLine(sanitizedBody.take(2500))
                            }
                        },
                        durationMs = elapsed,
                        httpStatus = code
                    )
                    return@withContext ModelFetchOutcome(
                        success = false,
                        modelsUrl = modelsUrl,
                        httpStatus = code,
                        durationMs = elapsed,
                        errorCode = ModelFetchErrorCode.EMPTY_OR_UNSUPPORTED,
                        errorDetail = "No models returned by endpoint"
                    )
                }

                cache[modelsUrl] = models
                AppLogger.cloudApi(
                    title = "获取模型列表成功",
                    summary = "共 ${models.size} 个模型 · HTTP $code · ${elapsed}ms",
                    level = LogLevel.INFO,
                    detailPayload = buildString {
                        appendLine("GET $modelsUrl")
                        appendLine(sanitizedHeader)
                        appendLine("HTTP Status: $code")
                        appendLine("Model Count: ${models.size}")
                        appendLine("Latency: $elapsed ms")
                        appendLine("\n--- Models (first 30) ---")
                        appendLine(models.take(30).joinToString("\n"))
                    },
                    durationMs = elapsed,
                    httpStatus = code
                )

                ModelFetchOutcome(
                    success = true,
                    models = models,
                    modelsUrl = modelsUrl,
                    httpStatus = code,
                    durationMs = elapsed,
                    fromCache = false
                )
            }
        }.getOrElse { ex ->
            val elapsed = System.currentTimeMillis() - start
            val errMsg = ex.message ?: ex.javaClass.simpleName
            AppLogger.cloudApi(
                title = "获取模型列表异常",
                summary = "$errMsg · ${elapsed}ms",
                level = LogLevel.ERROR,
                detailPayload = buildString {
                    appendLine("GET $modelsUrl")
                    appendLine("Latency: $elapsed ms")
                    appendLine("\n--- Exception ---")
                    appendLine(LogSanitizer.sanitize(ex.stackTraceToString(), cleanKey))
                },
                durationMs = elapsed
            )
            ModelFetchOutcome(
                success = false,
                modelsUrl = modelsUrl,
                durationMs = elapsed,
                errorCode = ModelFetchErrorCode.NETWORK_ERROR,
                errorDetail = errMsg
            )
        }
    }

    companion object {
        private val lenientJson = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        /**
         * Derives the /models endpoint from a chat/completions or base API URL.
         * Strips trailing /chat/completions, /completions, and duplicate trailing slashes before appending /models.
         */
        fun deriveModelsUrl(endpoint: String): String? {
            val trimmed = endpoint.trim()
            if (trimmed.isEmpty()) return null
            if (!trimmed.startsWith("https://", ignoreCase = true) &&
                !trimmed.startsWith("http://", ignoreCase = true)
            ) {
                return null
            }

            // Strip query string and fragment if present
            val withoutQuery = trimmed.substringBefore('?').substringBefore('#')
            var base = withoutQuery.trimEnd('/')
            val lower = base.lowercase()

            when {
                lower.endsWith("/chat/completions") -> {
                    base = base.dropLast("/chat/completions".length).trimEnd('/')
                }

                lower.endsWith("/completions") -> {
                    base = base.dropLast("/completions".length).trimEnd('/')
                }

                lower.endsWith("/models") -> {
                    return base
                }
            }

            // Ensure there is still a valid host after scheme (e.g. not bare "https://")
            val schemeEnd = base.indexOf("://")
            if (schemeEnd < 0 || base.substring(schemeEnd + 3).isBlank()) return null

            return "$base/models"
        }

        /**
         * Parses OpenAI `{ "data": [{ "id": ... }] }`, Ollama/Gemini `{ "models": [{ "name": ... }] }`,
         * and top-level JSON array formats into a deduplicated, normalized, alphabetically sorted list.
         */
        fun parseModelsResponse(rawBody: String, modelsUrl: String = ""): List<String> {
            val text = rawBody.trim()
            if (text.isEmpty()) return emptyList()

            val root = runCatching { lenientJson.parseToJsonElement(text) }.getOrNull() ?: return emptyList()
            val items: JsonArray = when (root) {
                is JsonObject -> {
                    (root["data"] as? JsonArray)
                        ?: (root["models"] as? JsonArray)
                        ?: return emptyList()
                }

                is JsonArray -> root
                else -> return emptyList()
            }

            val isGeminiEndpoint = modelsUrl.contains("generativelanguage.googleapis.com", ignoreCase = true)

            return items
                .mapNotNull { extractModelId(it) }
                .map { rawId ->
                    val cleaned = rawId.trim()
                    if (isGeminiEndpoint && cleaned.startsWith("models/", ignoreCase = true)) {
                        cleaned.substring(7)
                    } else {
                        cleaned
                    }
                }
                .filter { it.isNotBlank() }
                .distinct()
                .sortedBy { it.lowercase() }
        }

        private fun extractModelId(element: JsonElement): String? {
            return when (element) {
                is JsonPrimitive -> element.contentOrNull
                is JsonObject -> {
                    (element["id"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                        ?: (element["name"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                        ?: (element["model"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                }

                else -> null
            }
        }
    }
}
