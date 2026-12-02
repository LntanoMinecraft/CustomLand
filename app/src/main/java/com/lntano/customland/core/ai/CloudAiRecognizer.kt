package com.lntano.customland.core.ai

import android.graphics.Bitmap
import android.util.Base64
import com.lntano.customland.core.log.AppLogger
import com.lntano.customland.core.log.LogSanitizer
import com.lntano.customland.core.ocr.ExtractionResult
import com.lntano.customland.core.ocr.PickupRuleParser
import com.lntano.customland.core.ocr.RuleConfig
import com.lntano.customland.data.db.EngineType
import com.lntano.customland.data.db.IconType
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
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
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
        .connectTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(70, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val probeClient: OkHttpClient = httpClient.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val client: OkHttpClient
        get() = httpClient

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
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

        val visionTextPrompt = buildString {
            appendLine(prompt)
            appendLine()
            append("请提取图中的核心取件码/取餐码/票务凭证，必填与场景对应的 iconType（不可省略），仅输出合法纯 JSON 对象。")
        }

        fun buildPayload(includeThinking: Boolean): String = buildJsonObject {
            put("model", model)
            put("temperature", 0.1)
            if (includeThinking) {
                injectThinkingParameters(endpoint, thinkingEffort)
            }
            putJsonArray("messages") {
                addJsonObject {
                    put("role", "user")
                    putJsonArray("content") {
                        addJsonObject {
                            put("type", "text")
                            put("text", visionTextPrompt)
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
                    put("content", "以下是屏幕 OCR 原文，请提取核心凭证并必填准确的 iconType 枚举值，仅输出合法纯 JSON 对象：\n\n$ocrText")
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

            executeRawCall(endpoint, apiKey, currentPayload, probeClient).let { (ok, code, body) ->
                isSuccessful = ok
                responseCode = code
                responseBody = body
            }

            if (!isSuccessful && responseCode == 400 && hasThinkingParam) {
                retried = true
                currentPayload = buildPingPayload(false)
                executeRawCall(endpoint, apiKey, currentPayload, probeClient).let { (ok, code, body) ->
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
            val errMsg = formatNetworkError(ex)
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

            val extraction = parseCloudJsonToExtraction(cleanedJson, engineType)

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

            if (extraction == null) {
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

            AppLogger.cloudApi(
                title = "云端识别成功",
                summary = "$model · 命中 ${extraction.code} · ${extraction.iconType} · HTTP $code · $elapsed ms",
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
            val errMsg = formatNetworkError(ex)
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

    private fun formatNetworkError(ex: Throwable): String {
        val isTimeout = ex is SocketTimeoutException ||
            ex.cause is SocketTimeoutException ||
            (ex is InterruptedIOException && ex.message?.contains("timeout", ignoreCase = true) == true)
        return if (isTimeout) {
            TIMEOUT_USER_HINT
        } else {
            ex.message ?: ex.javaClass.simpleName
        }
    }

    private fun executeRawCall(
        endpoint: String,
        apiKey: String,
        payload: String,
        targetClient: OkHttpClient = client
    ): Triple<Boolean, Int, String> {
        val request = Request.Builder()
            .url(endpoint)
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        targetClient.newCall(request).execute().use { response ->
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

    /**
     * Parses both v2 JSON (category/iconType/code/merchant/detailInfo) and legacy v1 CustomLand JSON
     * (title/content/info/iconType), resolving iconType through unified IconType.resolve(...).
     */
    internal fun parseCloudJsonToExtraction(
        rawContent: String,
        engineType: EngineType
    ): ExtractionResult? {
        val cleaned = stripMarkdownFences(rawContent)
        val parsed = json.decodeFromString<CloudJsonSchema>(cleaned)

        val rawCode = parsed.code.orEmpty().trim()
        val legacyTitle = parsed.title.orEmpty().trim()
        val legacyContent = parsed.content.orEmpty().trim()
        val legacyInfo = parsed.info.orEmpty().trim()
        val legacyCombined = listOf(legacyTitle, legacyContent, legacyInfo)
            .filter { it.isNotBlank() }
            .joinToString("\n")
        val legacyRuleMatch = if (rawCode.isEmpty() && legacyCombined.isNotBlank()) {
            PickupRuleParser.parse(legacyCombined, RuleConfig(), engineType)
        } else {
            null
        }

        val extractedCode = rawCode.ifEmpty {
            extractLegacyCode(legacyTitle, legacyContent, legacyInfo, legacyRuleMatch)
        }
        if (extractedCode.isEmpty()) {
            return null
        }

        val merchant = parsed.merchant.orEmpty().trim().ifEmpty {
            inferLegacyMerchant(legacyTitle, legacyContent, extractedCode, legacyRuleMatch)
        }

        val detailInfo = parsed.detailInfo.orEmpty().trim().ifEmpty {
            inferLegacyDetail(legacyTitle, legacyContent, legacyInfo, merchant, extractedCode)
        }

        val rawIconType = parsed.iconType.orEmpty().trim().ifEmpty {
            parsed.icon.orEmpty().trim()
        }

        val explicitCategory = parsed.category.orEmpty().trim().uppercase()
            .takeIf { it.isNotEmpty() }
            ?.let { cat -> runCatching { RecordCategory.valueOf(cat) }.getOrNull() }

        val category = explicitCategory
            ?: legacyRuleMatch?.category
            ?: inferCategoryFromContext(rawIconType, merchant, "$detailInfo $legacyCombined")

        val resolvedIconType = IconType.resolve(
            rawIconType = rawIconType,
            category = category,
            merchant = merchant,
            detailInfo = listOf(detailInfo, parsed.shortTitle.orEmpty(), legacyTitle, legacyContent, legacyInfo)
                .filter { it.isNotBlank() }
                .joinToString(" ")
        )

        val shortTitle = parsed.shortTitle.orEmpty().trim().take(12).ifEmpty {
            extractedCode.take(12)
        }

        val defaultButton = when (category) {
            RecordCategory.FOOD -> "已取餐"
            RecordCategory.QUEUE -> "已入座"
            RecordCategory.TICKET -> "已核销"
            else -> "已取件"
        }
        val buttonText = parsed.buttonText.orEmpty().trim().ifEmpty { defaultButton }

        return ExtractionResult(
            category = category,
            code = extractedCode,
            merchant = merchant,
            shortTitle = shortTitle,
            detailInfo = detailInfo,
            buttonText = buttonText,
            confidence = (parsed.confidence ?: 0.9f).coerceIn(0f, 1f),
            engineUsed = engineType,
            iconType = resolvedIconType.name
        )
    }

    private fun extractLegacyCode(
        title: String,
        content: String,
        info: String,
        ruleMatch: ExtractionResult?
    ): String {
        if (ruleMatch != null && ruleMatch.code.isNotBlank()) {
            return ruleMatch.code.trim()
        }
        val prefixRegex = Regex("""^(?:取件码|取餐码|取餐号|取饮码|餐号|提货码|取货码|排队号|排号|检票口|登机口|取票码|核销码)[:：\s#]*""")
        val candidates = listOf(content, title, info)
            .map { it.replace(prefixRegex, "").trim() }
            .filter { it.isNotBlank() }
        candidates.firstOrNull { it.length <= 16 && it.any(Char::isDigit) }?.let { return it }
        return candidates.firstOrNull { it.length <= 20 }.orEmpty()
    }

    private fun inferLegacyMerchant(
        title: String,
        content: String,
        extractedCode: String,
        ruleMatch: ExtractionResult?
    ): String {
        fun cleanCandidate(candidate: String): String? {
            if (candidate.isBlank()) return null
            if (candidate.equals(extractedCode, ignoreCase = true)) return null
            val stripped = candidate.replace(extractedCode, "", ignoreCase = true)
                .replace(Regex("""(?:取件码|取餐码|取餐号|取饮码|餐号|提货码|取货码|排队号|检票口|登机口)[:：\s·-]*"""), "")
                .trim(' ', '·', '-', ':', '：', '#', '【', '】')
            return stripped.takeIf { it.length >= 2 }
        }
        cleanCandidate(title)?.let { return it }
        cleanCandidate(content)?.let { return it }
        ruleMatch?.merchant?.takeIf { it.isNotBlank() }?.let { return it }
        return "识别凭证"
    }

    private fun inferLegacyDetail(
        title: String,
        content: String,
        info: String,
        merchant: String,
        extractedCode: String
    ): String {
        if (info.isNotBlank()) return info
        val extras = listOf(content, title)
            .filter { it.isNotBlank() && !it.equals(merchant, ignoreCase = true) && !it.equals(extractedCode, ignoreCase = true) }
        return extras.joinToString(" · ")
    }

    private fun inferCategoryFromContext(
        rawIconType: String,
        merchant: String,
        detail: String
    ): RecordCategory {
        val inferredIcon = IconType.resolve(rawIconType, RecordCategory.OTHER, merchant, detail)
        return when (inferredIcon) {
            IconType.PACKAGE -> RecordCategory.EXPRESS
            IconType.MILK_TEA, IconType.COFFEE, IconType.BURGER, IconType.FRIED_CHICKEN,
            IconType.RICE_BOWL, IconType.NOODLES, IconType.PIZZA, IconType.DESSERT,
            IconType.CAKE, IconType.FRUIT, IconType.TAKEOUT_BAG -> RecordCategory.FOOD
            else -> {
                val combined = "$merchant $detail"
                when {
                    listOf("排队", "排号", "等位", "叫号", "桌号").any { combined.contains(it) } -> RecordCategory.QUEUE
                    listOf("检票", "登机", "车票", "高铁", "火车", "航班", "座位").any { combined.contains(it) } -> RecordCategory.TICKET
                    else -> RecordCategory.OTHER
                }
            }
        }
    }

    private data class EncodedImage(val base64: String, val sizeKb: Int)
    private data class AssistantMessageFields(val content: String, val reasoningContent: String?)

    @Serializable
    private data class CloudJsonSchema(
        val category: String? = null,
        val iconType: String? = null,
        val icon: String? = null,
        val code: String? = null,
        val merchant: String? = null,
        val shortTitle: String? = null,
        val detailInfo: String? = null,
        val buttonText: String? = null,
        val confidence: Float? = null,
        // Backward compatibility with legacy CustomLand prompt schema
        val title: String? = null,
        val content: String? = null,
        val info: String? = null
    )

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val TIMEOUT_USER_HINT = "请求超时（请检查网络/分流或改用本地 OCR + 文本模式）"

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
若画面中没有有效凭证（或仅为登录/银行验证码），请返回 {"code":""}。

JSON Schema（iconType 为必填项，必须从以下 14 个枚举值中精确选择一个）：
{
  "category": "EXPRESS | FOOD | QUEUE | TICKET | OTHER",
  "iconType": "PACKAGE | RECEIPT | MILK_TEA | COFFEE | BURGER | FRIED_CHICKEN | RICE_BOWL | NOODLES | PIZZA | DESSERT | CAKE | FRUIT | TAKEOUT_BAG | SHOPPING_BAG",
  "code": "纯核心凭证字符，不含前缀词与空格（如 3-2-4018、A0159、B12）",
  "merchant": "精简品牌或驿站名（2-8字，去除分店括号与冗长后缀）",
  "shortTitle": "简短标题（直接填纯凭证 code）",
  "detailInfo": "简短补充信息（地址/快递公司/商品/检票口，不超过40字）",
  "buttonText": "已取件 或 已取餐 或 已核销",
  "confidence": 0.95
}

iconType 14 种场景枚举说明（必填）：
- PACKAGE：快递包裹 / 菜鸟驿站 / 丰巢 / 兔喜 / 快递柜 / 取件码
- MILK_TEA：奶茶 / 果茶（霸王茶姬 / 蜜雪冰城 / 喜茶 / 茶百道 / 古茗 / 一点点 / 沪上阿姨 / CoCo 等）
- COFFEE：咖啡（瑞幸 / 星巴克 / 库迪 / Manner 等）
- FRIED_CHICKEN：炸鸡 / 小食（肯德基 / KFC / 华莱士 / 塔斯汀 / 鸡排 等）
- BURGER：汉堡 / 西餐（麦当劳 / 汉堡王 / 赛百味 等）
- RICE_BOWL：米饭 / 盖饭 / 便当 / 快餐 / 黄焖鸡
- NOODLES：面条 / 米粉 / 螺蛳粉 / 拉面 / 米线
- PIZZA：披萨（必胜客 / 达美乐 等）
- DESSERT：甜品 / 冰淇淋 / 雪糕 / DQ
- CAKE：蛋糕 / 面包 / 烘焙 / 好利来
- FRUIT：水果 / 百果园 / 鲜丰
- TAKEOUT_BAG：通用外卖（无法细分具体品类的外卖订单）
- SHOPPING_BAG：商超购物（超市 / 便利店 / 盒马 / 山姆 / 罗森 / 711）
- RECEIPT：仅用于车票 / 检票口 / 登机口 / 排队叫号小票或无法归类的其他凭证

示例 1（肯德基取餐码）：
输入：「肯德基(万达广场店) 请凭取餐码 A026 取餐 黄金脆皮鸡套餐 制作完成」
输出：{"category":"FOOD","iconType":"FRIED_CHICKEN","code":"A026","merchant":"肯德基","shortTitle":"A026","detailInfo":"黄金脆皮鸡套餐 制作完成","buttonText":"已取餐","confidence":0.98}

示例 2（丰巢快递柜）：
输入：「【丰巢】您的顺丰包裹已存入阳光小区东门3号丰巢快递柜，凭取件码 829145 领取」
输出：{"category":"EXPRESS","iconType":"PACKAGE","code":"829145","merchant":"丰巢快递柜","shortTitle":"829145","detailInfo":"顺丰包裹 · 阳光小区东门3号柜","buttonText":"已取件","confidence":0.98}
        """.trimIndent()
    }
}
