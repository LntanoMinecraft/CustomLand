package com.lntano.customland.core.ai

import android.graphics.Bitmap
import android.util.Base64
import com.lntano.customland.core.ocr.ExtractionResult
import com.lntano.customland.core.ocr.PickupRuleParser
import com.lntano.customland.data.db.EngineType
import com.lntano.customland.data.db.RecordCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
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
    val durationMs: Long,
    val errorMessage: String? = null
)

data class ConnectivityTestOutcome(
    val success: Boolean,
    val latencyMs: Long,
    val message: String
)

/**
 * Unified OpenAI-compatible HTTP client backed by OkHttp.
 * Supports both direct multimodal vision inference and two-stage local-OCR + cloud-text refine.
 */
class CloudAiRecognizer {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    suspend fun recognizeVision(
        endpoint: String,
        apiKey: String,
        model: String,
        bitmap: Bitmap,
        customPrompt: String
    ): CloudRecognitionOutcome = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        if (!isValidEndpoint(endpoint)) {
            return@withContext CloudRecognitionOutcome(
                result = null,
                requestSummary = "invalid endpoint",
                rawResponse = "",
                durationMs = 0L,
                errorMessage = "Invalid HTTP/HTTPS endpoint URL"
            )
        }
        if (apiKey.isBlank() || model.isBlank()) {
            return@withContext CloudRecognitionOutcome(
                result = null,
                requestSummary = "missing credentials",
                rawResponse = "",
                durationMs = 0L,
                errorMessage = "API key or model name is not configured"
            )
        }

        val prompt = customPrompt.ifBlank { DEFAULT_SYSTEM_PROMPT }
        val base64Image = encodeBitmapJpeg(bitmap)

        val payload = buildJsonObject {
            put("model", model)
            put("temperature", 0.1)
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
                                put("url", "data:image/jpeg;base64,$base64Image")
                            }
                        }
                    }
                }
            }
        }.toString()

        val summary = "POST $endpoint | model=$model | mode=VISION_DIRECT | image=${base64Image.length} chars(b64)"
        executeAndParse(endpoint, apiKey, payload, summary, EngineType.CLOUD_VISION, start)
    }

    suspend fun recognizeFromOcrText(
        endpoint: String,
        apiKey: String,
        model: String,
        ocrText: String,
        customPrompt: String
    ): CloudRecognitionOutcome = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        if (!isValidEndpoint(endpoint)) {
            return@withContext CloudRecognitionOutcome(
                result = null,
                requestSummary = "invalid endpoint",
                rawResponse = "",
                durationMs = 0L,
                errorMessage = "Invalid HTTP/HTTPS endpoint URL"
            )
        }
        if (apiKey.isBlank() || model.isBlank()) {
            return@withContext CloudRecognitionOutcome(
                result = null,
                requestSummary = "missing credentials",
                rawResponse = "",
                durationMs = 0L,
                errorMessage = "API key or model name is not configured"
            )
        }

        val prompt = customPrompt.ifBlank { DEFAULT_SYSTEM_PROMPT }
        val payload = buildJsonObject {
            put("model", model)
            put("temperature", 0.1)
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

        val summary = "POST $endpoint | model=$model | mode=CLOUD_TEXT | ocrChars=${ocrText.length}"
        executeAndParse(endpoint, apiKey, payload, summary, EngineType.CLOUD_TEXT, start)
    }

    suspend fun testConnectivity(
        endpoint: String,
        apiKey: String,
        model: String
    ): ConnectivityTestOutcome = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        if (!isValidEndpoint(endpoint)) {
            return@withContext ConnectivityTestOutcome(false, 0L, "Invalid URL")
        }
        if (apiKey.isBlank() || model.isBlank()) {
            return@withContext ConnectivityTestOutcome(false, 0L, "Missing API Key or Model")
        }

        val payload = buildJsonObject {
            put("model", model)
            put("max_tokens", 8)
            putJsonArray("messages") {
                addJsonObject {
                    put("role", "user")
                    put("content", "ping")
                }
            }
        }.toString()

        runCatching {
            val request = Request.Builder()
                .url(endpoint)
                .header("Authorization", "Bearer $apiKey")
                .header("Content-Type", "application/json")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            client.newCall(request).execute().use { response ->
                val elapsed = System.currentTimeMillis() - start
                if (response.isSuccessful) {
                    ConnectivityTestOutcome(true, elapsed, "HTTP ${response.code}")
                } else {
                    val errBody = response.body?.string().orEmpty().take(180)
                    ConnectivityTestOutcome(false, elapsed, "HTTP ${response.code}: $errBody")
                }
            }
        }.getOrElse { ex ->
            val elapsed = System.currentTimeMillis() - start
            ConnectivityTestOutcome(false, elapsed, ex.message ?: ex.javaClass.simpleName)
        }
    }

    private fun executeAndParse(
        endpoint: String,
        apiKey: String,
        payload: String,
        summary: String,
        engineType: EngineType,
        startMs: Long
    ): CloudRecognitionOutcome {
        return runCatching {
            val request = Request.Builder()
                .url(endpoint)
                .header("Authorization", "Bearer $apiKey")
                .header("Content-Type", "application/json")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            client.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                val elapsed = System.currentTimeMillis() - startMs
                if (!response.isSuccessful) {
                    return CloudRecognitionOutcome(
                        result = null,
                        requestSummary = summary,
                        rawResponse = redactPotentialSecrets(rawBody, apiKey),
                        durationMs = elapsed,
                        errorMessage = "HTTP ${response.code}"
                    )
                }

                val content = extractAssistantContent(rawBody)
                val cleanedJson = stripMarkdownFences(content)
                val parsed = json.decodeFromString<CloudJsonSchema>(cleanedJson)
                val code = parsed.code.trim()
                if (code.isEmpty()) {
                    return CloudRecognitionOutcome(
                        result = null,
                        requestSummary = summary,
                        rawResponse = redactPotentialSecrets(cleanedJson, apiKey),
                        durationMs = elapsed,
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
                        code
                    )
                }

                val extraction = ExtractionResult(
                    category = category,
                    code = code,
                    merchant = parsed.merchant.trim().ifEmpty { "识别凭证" },
                    shortTitle = shortTitle,
                    detailInfo = parsed.detailInfo.trim(),
                    buttonText = parsed.buttonText.trim().ifEmpty { "已取件" },
                    confidence = parsed.confidence.coerceIn(0f, 1f),
                    engineUsed = engineType
                )

                CloudRecognitionOutcome(
                    result = extraction,
                    requestSummary = summary,
                    rawResponse = redactPotentialSecrets(cleanedJson, apiKey),
                    durationMs = elapsed
                )
            }
        }.getOrElse { ex ->
            val elapsed = System.currentTimeMillis() - startMs
            CloudRecognitionOutcome(
                result = null,
                requestSummary = summary,
                rawResponse = "",
                durationMs = elapsed,
                errorMessage = ex.message ?: ex.javaClass.simpleName
            )
        }
    }

    private fun extractAssistantContent(rawBody: String): String {
        val root = json.parseToJsonElement(rawBody).jsonObject
        val choices = root["choices"]?.jsonArray ?: error("Missing choices array")
        val first = choices.firstOrNull()?.jsonObject ?: error("Empty choices array")
        val message = first["message"]?.jsonObject ?: error("Missing message object")
        return message["content"]?.jsonPrimitive?.content ?: error("Missing content field")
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

    private fun encodeBitmapJpeg(bitmap: Bitmap): String {
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 82, stream)
        return Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
    }

    private fun isValidEndpoint(endpoint: String): Boolean {
        val trimmed = endpoint.trim()
        return trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("http://", ignoreCase = true)
    }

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

        fun redactPotentialSecrets(text: String, knownApiKey: String = ""): String {
            var result = text
            if (knownApiKey.length >= 6) {
                result = result.replace(knownApiKey, "***REDACTED***")
            }
            result = result.replace(Regex("""Bearer\s+[A-Za-z0-9._-]+"""), "Bearer ***REDACTED***")
            result = result.replace(Regex("""sk-[A-Za-z0-9_-]{8,}"""), "sk-***REDACTED***")
            return result
        }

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
