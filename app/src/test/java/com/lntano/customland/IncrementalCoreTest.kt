package com.lntano.customland

import com.lntano.customland.core.ai.CloudAiRecognizer.Companion.injectThinkingParameters
import com.lntano.customland.core.log.LogSanitizer
import com.lntano.customland.data.prefs.ThinkingEffort
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IncrementalCoreTest {

    @Test
    fun sanitizerMasksBearerSkAndJsonApiKeys() {
        val secret = "sk-proj-1234567890abcdef9999"
        val raw = """Authorization: Bearer $secret | {"api_key":"$secret"} | data:image/jpeg;base64,AAAA1234===="""
        val sanitized = LogSanitizer.sanitize(raw, knownApiKey = secret)

        assertFalse(sanitized.contains(secret))
        assertTrue(sanitized.contains("sk-p****9999"))
        assertTrue(sanitized.contains("[IMAGE_BASE64_OMITTED]"))
    }

    @Test
    fun thinkingEffortAutoInjectsNothing() {
        val obj = buildJsonObject {
            injectThinkingParameters("https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions", ThinkingEffort.AUTO)
        }
        assertTrue(obj.isEmpty())
    }

    @Test
    fun thinkingEffortDashScopeProtocol() {
        val offObj = buildJsonObject {
            injectThinkingParameters("https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions", ThinkingEffort.OFF)
        }
        assertEquals(false, offObj["enable_thinking"]?.jsonPrimitive?.boolean)
        assertNull(offObj["thinking_budget"])

        val medObj = buildJsonObject {
            injectThinkingParameters("https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions", ThinkingEffort.MEDIUM)
        }
        assertEquals(true, medObj["enable_thinking"]?.jsonPrimitive?.boolean)
        assertEquals(2048, medObj["thinking_budget"]?.jsonPrimitive?.int)

        val highObj = buildJsonObject {
            injectThinkingParameters("https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions", ThinkingEffort.HIGH)
        }
        assertEquals(4096, highObj["thinking_budget"]?.jsonPrimitive?.int)
    }

    @Test
    fun thinkingEffortZhipuProtocol() {
        val offObj = buildJsonObject {
            injectThinkingParameters("https://open.bigmodel.cn/api/paas/v4/chat/completions", ThinkingEffort.OFF)
        }
        assertEquals("disabled", offObj["thinking"]?.jsonObject?.get("type")?.jsonPrimitive?.content)

        val lowObj = buildJsonObject {
            injectThinkingParameters("https://open.bigmodel.cn/api/paas/v4/chat/completions", ThinkingEffort.LOW)
        }
        assertEquals("enabled", lowObj["thinking"]?.jsonObject?.get("type")?.jsonPrimitive?.content)
    }

    @Test
    fun thinkingEffortOpenAiCompatibleProtocol() {
        val offObj = buildJsonObject {
            injectThinkingParameters("https://generativelanguage.googleapis.com/v1beta/openai/chat/completions", ThinkingEffort.OFF)
        }
        assertEquals("none", offObj["reasoning_effort"]?.jsonPrimitive?.content)

        val highObj = buildJsonObject {
            injectThinkingParameters("https://api.deepseek.com/chat/completions", ThinkingEffort.HIGH)
        }
        assertEquals("high", highObj["reasoning_effort"]?.jsonPrimitive?.content)
    }

    @Test
    fun deriveModelsUrlHandlesAllEndpointForms() {
        assertEquals(
            "https://dashscope.aliyuncs.com/compatible-mode/v1/models",
            com.lntano.customland.core.ai.CloudModelFetcher.deriveModelsUrl(
                "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions"
            )
        )
        assertEquals(
            "https://api.deepseek.com/models",
            com.lntano.customland.core.ai.CloudModelFetcher.deriveModelsUrl(
                "https://api.deepseek.com/chat/completions/"
            )
        )
        assertEquals(
            "https://api.example.com/v1/models",
            com.lntano.customland.core.ai.CloudModelFetcher.deriveModelsUrl(
                "https://api.example.com/v1/completions///"
            )
        )
        assertEquals(
            "https://api.example.com/v1/models",
            com.lntano.customland.core.ai.CloudModelFetcher.deriveModelsUrl(
                "https://api.example.com/v1/models"
            )
        )
        assertEquals(
            "http://127.0.0.1:11434/v1/models",
            com.lntano.customland.core.ai.CloudModelFetcher.deriveModelsUrl(
                "http://127.0.0.1:11434/v1/"
            )
        )
        assertNull(com.lntano.customland.core.ai.CloudModelFetcher.deriveModelsUrl("ftp://bad.host/v1"))
        assertNull(com.lntano.customland.core.ai.CloudModelFetcher.deriveModelsUrl("   "))
    }

    @Test
    fun parseModelsResponseHandlesOpenAiRelayAndTopLevelArray() {
        val openAiJson = """{"object":"list","data":[{"id":"qwen-vl-max"},{"id":"qwen-plus"},{"id":"qwen-plus"}]}"""
        assertEquals(
            listOf("qwen-plus", "qwen-vl-max"),
            com.lntano.customland.core.ai.CloudModelFetcher.parseModelsResponse(
                openAiJson,
                "https://dashscope.aliyuncs.com/compatible-mode/v1/models"
            )
        )

        val geminiJson = """{"models":[{"name":"models/gemini-2.5-pro"},{"name":"models/gemini-2.5-flash"}]}"""
        assertEquals(
            listOf("gemini-2.5-flash", "gemini-2.5-pro"),
            com.lntano.customland.core.ai.CloudModelFetcher.parseModelsResponse(
                geminiJson,
                "https://generativelanguage.googleapis.com/v1beta/openai/models"
            )
        )

        val topLevelArray = """[{"id":"deepseek-reasoner"},"deepseek-chat"]"""
        assertEquals(
            listOf("deepseek-chat", "deepseek-reasoner"),
            com.lntano.customland.core.ai.CloudModelFetcher.parseModelsResponse(
                topLevelArray,
                "https://api.deepseek.com/models"
            )
        )
    }

    @Test
    fun capsuleCriticalTextUsesPureCodeAndCompressesOverlongCodes() {
        assertEquals("A032", com.lntano.customland.core.notification.LiveUpdateBuilder.formatCapsuleCriticalText(" A032 "))
        assertEquals("3-2-4018", com.lntano.customland.core.notification.LiveUpdateBuilder.formatCapsuleCriticalText("3-2-4018"))
        assertEquals("123456789", com.lntano.customland.core.notification.LiveUpdateBuilder.formatCapsuleCriticalText("12-345-6789"))
        assertEquals("56789012", com.lntano.customland.core.notification.LiveUpdateBuilder.formatCapsuleCriticalText("SF-1234-5678-9012"))
    }

    @Test
    fun iconTypeFromNameMapsAllEnumsAndFallbacks() {
        assertEquals(
            com.lntano.customland.data.db.IconType.MILK_TEA,
            com.lntano.customland.data.db.IconType.fromName("milk_tea")
        )
        assertEquals(
            com.lntano.customland.data.db.IconType.PACKAGE,
            com.lntano.customland.data.db.IconType.fromName("UNKNOWN", com.lntano.customland.data.db.RecordCategory.EXPRESS)
        )
        assertEquals(
            com.lntano.customland.data.db.IconType.TAKEOUT_BAG,
            com.lntano.customland.data.db.IconType.fromName(null, com.lntano.customland.data.db.RecordCategory.FOOD)
        )
        assertEquals(
            com.lntano.customland.data.db.IconType.RECEIPT,
            com.lntano.customland.data.db.IconType.fromName(null, com.lntano.customland.data.db.RecordCategory.TICKET)
        )
    }
}
