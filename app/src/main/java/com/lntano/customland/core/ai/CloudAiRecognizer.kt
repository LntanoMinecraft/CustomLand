package com.lntano.customland.core.ai

import android.graphics.Bitmap
import android.util.Base64
import com.lntano.customland.core.log.AppLogger
import com.lntano.customland.core.log.LogSanitizer
import com.lntano.customland.core.ocr.ExtractionResult
import com.lntano.customland.core.ocr.PickupRuleParser
import com.lntano.customland.data.db.EngineType
import com.lntano.customland.data.db.LogLevel
import com.lntano.customland.data.db.RecordCategory
import com.lntano.customland.data.prefs.ThinkingEffort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

data class CloudRecognitionOutcome(
    val result: ExtractionResult?,
    val requestSummary: String,
    val rawResponse: String,
    val reasoningContent: String? = null,
    val durationMs: Long,
    val httpStatus: Int? = null,
    val fallbackRetried: Boolean = false,
    val errorMessage: String? = null
)

data class ConnectivityTestOutcome(
    val success: Boolean,
    val latencyMs: Long,
    val httpStatus: Int? = null,
    val message: String
)

/**
 * Unified OpenAI-compatible HTTP client backed by OkHttp.
 * Supports ThinkingEffort multi-provider protocol injection, HTTP 400 automatic retry fallback,
 * reasoning_content separation, and sanitized CLOUD_API logging.
 */
class CloudAiRecognizer {

    internal val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val client: OkHttpClient
        get() = httpClient

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    suspend fun recognizeVision(
        endpoint: String,
        apiKey: String,
        model: String,
        bitmap: Bitmap,
        thinkingEffort: ThinkingEffort,
        customPrompt: String
    ): CloudRecognitionOutcome = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        if (!isValidEndpoint(endpoint)) {
            return@withContext failValidation("Invalid HTTP/HTTPS endpoint URL", endpoint, model, thinkingEffort)
        }
        if (apiKey.isBlank() || model.isBlank()) {
            return@withContext failValidation("API key or model name is not configured", endpoint, model, thinkingEffort)
        }

        val prompt = customPrompt.ifBlank { DEFAULT_SYSTEM_PROMPT }
        val encoded = encodeBitmapJpeg(bitmap)
        val imageTag = "[IMAGE_BASE64_OMITTED, ${bitmap.width}x${bitmap.height}, ${encoded.sizeKb} KB]"

        fun buildPayload(includeThinking: Boolean): String = buildJsonObject {
            put("model", model)
            put("temperature", 0.1)
            if (includeThinking) {
                injectThinkingParameters(endpoint, thinkingEffort)
            }
            putJsonArray("messages") {
                addJsonObject {
                    put("role", "system")
                    put("content", prompt)
                }
                addJsonObject {
                    put("role", "user")
                    putJsonArray("content") {
                        addJsonObject {
                            put("type", "text")
                            put("text", "请提取图中的核心取件码/取餐码/票务凭证并仅输出纯JSON。")
                        }
                        addJsonObject {
                            put("type", "image_url")
                            putJsonObject("image_url") {
                                put("url", "data:image/jpeg;base64,${encoded.base64}")
                            }
                        }
                    }
                }
            }
        }.toString()

        val summary = "POST $endpoint | model=$model | mode=VISION_DIRECT | thinking=${thinkingEffort.name} | image=$imageTag"
        executeWithThinkingFallback(
            endpoint = endpoint,
            apiKey = apiKey,
            model = model,
            thinkingEffort = thinkingEffort,
            engineType = EngineType.CLOUD_VISION,
            summary = summary,
            payloadBuilder = ::buildPayload,
            startMs = start
        )
    }

    suspend fun recognizeFromOcrText(
        endpoint: String,
        apiKey: String,
        model: String,
        ocrText: String,
        thinkingEffort: ThinkingEffort,
        customPrompt: String
    ): CloudRecognitionOutcome = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        if (!isValidEndpoint(endpoint)) {
            return@withContext failValidation("Invalid HTTP/HTTPS endpoint URL", endpoint, model, thinkingEffort)
        }
        if (apiKey.isBlank() || model.isBlank()) {
            return@withContext failValidation("API key or model name is not configured", endpoint, model, thinkingEffort)
        }

        val prompt = customPrompt.ifBlank { DEFAULT_SYSTEM_PROMPT }

        fun buildPayload(includeThinking: Boolean): String = buildJsonObject {
            put("model", model)
            put("temperature", 0.1)
            if (includeThinking) {
                injectThinkingParameters(endpoint, thinkingEffort)
            }
            putJsonArray("messages") {
                addJsonObject {
                    put("role", "system")
                    put("content", prompt)
                }
                addJsonObject {
                    put("role", "user")
                    put("content", "以下是屏幕 OCR 原文，请提取核心凭证并仅输出纯JSON：\n\n$ocrText")
                }
            }
        }.toString()

        val summary = "POST $endpoint | model=$model | mode=CLOUD_TEXT | thinking=${thinkingEffort.name} | ocrChars=${ocrText.length}"
        executeWithThinkingFallback(
            endpoint = endpoint,
            apiKey = apiKey,
            model = model,
            thinkingEffort = thinkingEffort,
            engineType = EngineType.CLOUD_TEXT,
            summary = summary,
            payloadBuilder = ::buildPayload,
            startMs = start
        )
    }

    suspend fun testConnectivity(
        endpoint: String,
        apiKey: String,
        model: String,
        thinkingEffort: ThinkingEffort = ThinkingEffort.OFF
    ): ConnectivityTestOutcome = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        if (!isValidEndpoint(endpoint)) {
            AppLogger.cloudApi(
                title = "连通性测试失败",
                summary = "无效接口地址：$endpoint",
                level = LogLevel.ERROR
            )
            return@withContext ConnectivityTestOutcome(false, 0L, null, "Invalid URL")
        }
        if (apiKey.isBlank() || model.isBlank()) {
            AppLogger.cloudApi(
                title = "连通性测试失败",
                summary = "未填写 API Key 或模型名称",
                level = LogLevel.WARN
            )
            return@withContext ConnectivityTestOutcome(false, 0L, null, "Missing API Key or Model")
        }

        fun buildPingPayload(includeThinking: Boolean): String = buildJsonObject {
            put("model", model)
            put("max_tokens", 8)
            if (includeThinking) {
                injectThinkingParameters(endpoint, thinkingEffort)
            }
            putJsonArray("messages") {
                addJsonObject {
                    put("role", "user")
                    put("content", "ping")
                }
            }
        }.toString()

        var retried = false
        val hasThinkingParam = thinkingEffort != ThinkingEffort.AUTO
        var currentPayload = buildPingPayload(hasThinkingParam)

        runCatching {
            var responseCode: Int
            var responseBody: String
            var isSuccessful: Boolean

            executeRawCall(endpoint, apiKey, currentPayload).let { (ok, code, body) ->
                isSuccessful = ok
                responseCode = code
                responseBody = body
            }

            if (!isSuccessful && responseCode == 400 && hasThinkingParam) {
                retried = true
                currentPayload = buildPingPayload(false)
                executeRawCall(endpoint, apiKey, currentPayload).let { (ok, code, body) ->
                    isSuccessful = ok
                    responseCode = code
                    responseBody = body
                }
            }

            val elapsed = System.currentTimeMillis() - start
            val sanitizedBody = LogSanitizer.sanitize(responseBody, apiKey)
            val detail = buildString {
                appendLine("Endpoint: $endpoint")
                appendLine("Model: $model")
                appendLine("ThinkingEffort: ${thinkingEffort.name}")
                appendLine("HTTP 400 Fallback Retry: $retried")
                appendLine("HTTP Status: $responseCode")
                appendLine("Latency: $elapsed ms")
                if (sanitizedBody.isNotBlank()) {
                    appendLine("\n--- Response ---")
                    appendLine(sanitizedBody.take(2000))
                }
            }

            if (isSuccessful) {
                AppLogger.cloudApi(
                    title = "连通性测试成功",
                    summary = "$model · HTTP $responseCode · $elapsed ms${if (retried) "（已降级思考参数）" else ""}",
                    level = LogLevel.INFO,
                    detailPayload = detail,
                    durationMs = elapsed,
                    httpStatus = responseCode
                )
                ConnectivityTestOutcome(true, elapsed, responseCode, "HTTP $responseCode")
            } else {
                val snippet = sanitizedBody.take(180)
                AppLogger.cloudApi(
                    title = "连通性测试失败",
                    summary = "$model · HTTP $responseCode · $elapsed ms",
                    level = LogLevel.ERROR,
                    detailPayload = detail,
                    durationMs = elapsed,
                    httpStatus = responseCode
                )
                ConnectivityTestOutcome(false, elapsed, responseCode, "HTTP $responseCode: $snippet")
            }
        }.getOrElse { ex ->
            val elapsed = System.currentTimeMillis() - start
            val errMsg = ex.message ?: ex.javaClass.simpleName
            AppLogger.cloudApi(
                title = "连通性测试异常",
                summary = "$model · $errMsg",
                level = LogLevel.ERROR,
                detailPayload = "Endpoint: $endpoint\nModel: $model\nException:\n${ex.stackTraceToString()}",
                durationMs = elapsed
            )
            ConnectivityTestOutcome(false, elapsed, null, errMsg)
        }
    }

    private fun executeWithThinkingFallback(
        endpoint: String,
        apiKey: String,
        model: String,
        thinkingEffort: ThinkingEffort,
        engineType: EngineType,
        summary: String,
        payloadBuilder: (includeThinking: Boolean) -> String,
        startMs: Long
    ): CloudRecognitionOutcome {
        val injectThinking = thinkingEffort != ThinkingEffort.AUTO
        var fallbackRetried = false

        return runCatching {
            var (isOk, code, rawBody) = executeRawCall(endpoint, apiKey, payloadBuilder(injectThinking))

            // HTTP 400 auto-fallback: strip thinking fields and retry once silently
            if (!isOk && code == 400 && injectThinking) {
                fallbackRetried = true
                AppLogger.cloudApi(
                    title = "思考参数不兼容，自动降级重试",
                    summary = "$model · HTTP 400 -> 剥离 ${thinkingEffort.name} 参数重试",
                    level = LogLevel.WARN,
                    detailPayload = "$summary\n\nInitial HTTP 400 Response:\n${LogSanitizer.sanitize(rawBody, apiKey)}",
                    httpStatus = 400
                )
                val retryRes = executeRawCall(endpoint, apiKey, payloadBuilder(false))
                isOk = retryRes.first
                code = retryRes.second
                rawBody = retryRes.third
            }

            val elapsed = System.currentTimeMillis() - startMs
            val sanitizedRaw = LogSanitizer.sanitize(rawBody, apiKey)

            if (!isOk) {
                AppLogger.cloudApi(
                    title = "云端识别请求失败",
                    summary = "$model · HTTP $code · $elapsed ms${if (fallbackRetried) " · 已降级重试" else ""}",
                    level = LogLevel.ERROR,
                    detailPayload = buildString {
                        appendLine(summary)
                        appendLine("Fallback Retried: $fallbackRetried")
                        appendLine("HTTP Status: $code")
                        appendLine("\n--- Response ---")
                        appendLine(sanitizedRaw.take(3000))
                    },
                    durationMs = elapsed,
                    httpStatus = code
                )
                return CloudRecognitionOutcome(
                    result = null,
                    requestSummary = summary,
                    rawResponse = sanitizedRaw,
                    durationMs = elapsed,
                    httpStatus = code,
                    fallbackRetried = fallbackRetried,
                    errorMessage = "HTTP $code"
                )
            }

            val messageFields = extractAssistantMessage(rawBody)
            val cleanedJson = stripMarkdownFences(messageFields.content)
            val sanitizedContent = LogSanitizer.sanitize(cleanedJson, apiKey)
            val sanitizedReasoning = LogSanitizer.sanitizeNullable(messageFields.reasoningContent, apiKey)

            val parsed = json.decodeFromString<CloudJsonSchema>(cleanedJson)
            val extractedCode = parsed.code.trim()

            val detailDump = buildString {
                appendLine(summary)
                appendLine("Fallback Retried: $fallbackRetried")
                appendLine("HTTP Status: $code")
                appendLine("Duration: $elapsed ms")
                appendLine("\n--- Content ---")
                appendLine(sanitizedContent)
                if (!sanitizedReasoning.isNullOrBlank()) {
                    appendLine("\n--- Reasoning Content ---")
                    appendLine(sanitizedReasoning)
                }
            }

            if (extractedCode.isEmpty()) {
                AppLogger.cloudApi(
                    title = "云端未识别到凭证",
                    summary = "$model · HTTP $code · $elapsed ms",
                    level = LogLevel.WARN,
                    detailPayload = detailDump,
                    durationMs = elapsed,
                    httpStatus = code
                )
                return CloudRecognitionOutcome(
                    result = null,
                    requestSummary = summary,
                    rawResponse = sanitizedContent,
                    reasoningContent = sanitizedReasoning,
                    durationMs = elapsed,
                    httpStatus = code,
                    fallbackRetried = fallbackRetried,
                    errorMessage = "Model returned empty pickup code"
                )
            }

            val category = runCatching {
                RecordCategory.valueOf(parsed.category.trim().uppercase())
            }.getOrDefault(RecordCategory.OTHER)

            val shortTitle = parsed.shortTitle.trim().take(12).ifEmpty {
                PickupRuleParser.buildShortTitle(
                    when (category) {
                        RecordCategory.EXPRESS -> "取件"
                        RecordCategory.FOOD -> "取餐"
                        RecordCategory.QUEUE -> "排号"
                        RecordCategory.TICKET -> "票务"
                        RecordCategory.OTHER -> "凭证"
                    },
                    extractedCode
                )
            }

            val extraction = ExtractionResult(
                category = category,
                code = extractedCode,
                merchant = parsed.merchant.trim().ifEmpty { "识别凭证" },
                shortTitle = shortTitle,
                detailInfo = parsed.detailInfo.trim(),
                buttonText = parsed.buttonText.trim().ifEmpty { "已取件" },
                confidence = parsed.confidence.coerceIn(0f, 1f),
                engineUsed = engineType
            )

            AppLogger.cloudApi(
                title = "云端识别成功",
                summary = "$model · 命中 $extractedCode · HTTP $code · $elapsed ms",
                level = LogLevel.INFO,
                detailPayload = detailDump,
                durationMs = elapsed,
                httpStatus = code
            )

            CloudRecognitionOutcome(
                result = extraction,
                requestSummary = summary,
                rawResponse = sanitizedContent,
                reasoningContent = sanitizedReasoning,
                durationMs = elapsed,
                httpStatus = code,
                fallbackRetried = fallbackRetried
            )
        }.getOrElse { ex ->
            val elapsed = System.currentTimeMillis() - startMs
            val errMsg = ex.message ?: ex.javaClass.simpleName
            AppLogger.cloudApi(
                title = "云端识别异常",
                summary = "$model · $errMsg",
                level = LogLevel.ERROR,
                detailPayload = "$summary\n\nException:\n${ex.stackTraceToString()}",
                durationMs = elapsed
            )
            CloudRecognitionOutcome(
                result = null,
                requestSummary = summary,
                rawResponse = "",
                durationMs = elapsed,
                fallbackRetried = fallbackRetried,
                errorMessage = errMsg
            )
        }
    }

    private fun executeRawCall(
        endpoint: String,
        apiKey: String,
        payload: String
    ): Triple<Boolean, Int, String> {
        val request = Request.Builder()
            .url(endpoint)
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            return Triple(response.isSuccessful, response.code, body)
        }
    }

    private fun failValidation(
        message: String,
        endpoint: String,
        model: String,
        effort: ThinkingEffort
    ): CloudRecognitionOutcome {
        AppLogger.cloudApi(
            title = "云端配置校验未通过",
            summary = message,
            level = LogLevel.WARN,
            detailPayload = "Endpoint: $endpoint\nModel: $model\nThinkingEffort: ${effort.name}"
        )
        return CloudRecognitionOutcome(
            result = null,
            requestSummary = message,
            rawResponse = "",
            durationMs = 0L,
            errorMessage = message
        )
    }

    private fun extractAssistantMessage(rawBody: String): AssistantMessageFields {
        val root = json.parseToJsonElement(rawBody).jsonObject
        val choices = root["choices"]?.jsonArray ?: error("Missing choices array")
        val first = choices.firstOrNull()?.jsonObject ?: error("Empty choices array")
        val message = first["message"]?.jsonObject ?: error("Missing message object")
        val content = message["content"]?.jsonPrimitive?.content ?: error("Missing content field")
        val reasoning = message["reasoning_content"]?.let { element ->
            runCatching { element.jsonPrimitive.content }.getOrNull()
        }?.takeIf { it.isNotBlank() }
        return AssistantMessageFields(content = content, reasoningContent = reasoning)
    }

    private fun stripMarkdownFences(raw: String): String {
        var text = raw.trim()
        val fenceRegex = Regex("""```(?:json)?\s*([\s\S]*?)```""", RegexOption.IGNORE_CASE)
        fenceRegex.find(text)?.let { match ->
            text = match.groupValues[1].trim()
        }
        val firstBrace = text.indexOf('{')
        val lastBrace = text.lastIndexOf('}')
        if (firstBrace >= 0 && lastBrace > firstBrace) {
            text = text.substring(firstBrace, lastBrace + 1)
        }
        return text
    }

    private fun encodeBitmapJpeg(bitmap: Bitmap): EncodedImage {
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 82, stream)
        val bytes = stream.toByteArray()
        val kb = (bytes.size / 1024).coerceAtLeast(1)
        return EncodedImage(
            base64 = Base64.encodeToString(bytes, Base64.NO_WRAP),
            sizeKb = kb
        )
    }

    private fun isValidEndpoint(endpoint: String): Boolean {
        val trimmed = endpoint.trim()
        return trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("http://", ignoreCase = true)
    }

    private data class EncodedImage(val base64: String, val sizeKb: Int)
    private data class AssistantMessageFields(val content: String, val reasoningContent: String?)

    @Serializable
    private data class CloudJsonSchema(
        val category: String = "OTHER",
        val code: String = "",
        val merchant: String = "",
        val shortTitle: String = "",
        val detailInfo: String = "",
        val buttonText: String = "已取件",
        val confidence: Float = 0.9f
    )

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        /**
         * Injects provider-specific thinking / reasoning fields when effort != AUTO.
         * Visible internally for unit tests.
         */
        internal fun JsonObjectBuilder.injectThinkingParameters(
            endpoint: String,
            effort: ThinkingEffort
        ) {
            if (effort == ThinkingEffort.AUTO) return
            val lower = endpoint.lowercase()
            when {
                lower.contains("dashscope.aliyuncs.com") -> {
                    if (effort == ThinkingEffort.OFF) {
                        put("enable_thinking", false)
                    } else {
                        put("enable_thinking", true)
                        val budget = when (effort) {
                            ThinkingEffort.LOW -> 512
                            ThinkingEffort.MEDIUM -> 2048
                            ThinkingEffort.HIGH -> 4096
                            else -> 512
                        }
                        put("thinking_budget", budget)
                    }
                }

                lower.contains("bigmodel.cn") -> {
                    putJsonObject("thinking") {
                        put("type", if (effort == ThinkingEffort.OFF) "disabled" else "enabled")
                    }
                }

                else -> {
                    val value = when (effort) {
                        ThinkingEffort.OFF -> "none"
                        ThinkingEffort.LOW -> "low"
                        ThinkingEffort.MEDIUM -> "medium"
                        ThinkingEffort.HIGH -> "high"
                        ThinkingEffort.AUTO -> return
                    }
                    put("reasoning_effort", value)
                }
            }
        }

        fun redactPotentialSecrets(text: String, knownApiKey: String = ""): String =
            LogSanitizer.sanitize(text, knownApiKey)

        val DEFAULT_SYSTEM_PROMPT: String = """
你是一个提取快递取件码、外卖/饮品取餐码、排队号和票务凭证的结构化解析器。
只输出合法纯 JSON 对象，严禁输出任何 Markdown 代码块或解释性文字。
若画面中没有有效凭证，请返回 {"code":""}。

JSON Schema:
{
  "category": "EXPRESS | FOOD | QUEUE | TICKET | OTHER",
  "code": "核心凭证字符，不含前缀词（如 3-2-4018 或 A032）",
  "merchant": "驿站、品牌或平台名（如 菜鸟驿站、瑞幸咖啡）",
  "shortTitle": "状态栏胶囊短标题，不超过12字符（如 取件 3-2-4018）",
  "detailInfo": "简短补充信息（地址/快递公司/商品/桌号，不超过40字）",
  "buttonText": "已取件 或 已取餐 或 已核销",
  "confidence": 0.95
}
        """.trimIndent()
    }
}
