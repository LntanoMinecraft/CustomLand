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

    @Test
    fun iconTypeResolveOverridesDefaultReceiptUsingKeywordsAndCategory() {
        val resolve = com.lntano.customland.data.db.IconType::resolve
        val cat = com.lntano.customland.data.db.RecordCategory.OTHER

        // Explicit non-RECEIPT enum wins immediately
        assertEquals(
            com.lntano.customland.data.db.IconType.COFFEE,
            resolve("COFFEE", cat, "自定义", "")
        )

        // Default RECEIPT from migrated rows still re-infers accurately from merchant + detailInfo
        assertEquals(
            com.lntano.customland.data.db.IconType.PACKAGE,
            resolve("RECEIPT", cat, "丰巢快递柜", "东门3号柜")
        )
        assertEquals(
            com.lntano.customland.data.db.IconType.MILK_TEA,
            resolve("RECEIPT", com.lntano.customland.data.db.RecordCategory.FOOD, "霸王茶姬", "伯牙绝弦")
        )
        assertEquals(
            com.lntano.customland.data.db.IconType.FRIED_CHICKEN,
            resolve("RECEIPT", com.lntano.customland.data.db.RecordCategory.FOOD, "塔斯汀", "中国汉堡")
        )
        assertEquals(
            com.lntano.customland.data.db.IconType.BURGER,
            resolve("RECEIPT", com.lntano.customland.data.db.RecordCategory.FOOD, "麦当劳", "双层吉士堡")
        )
        assertEquals(
            com.lntano.customland.data.db.IconType.CAKE,
            resolve("RECEIPT", com.lntano.customland.data.db.RecordCategory.FOOD, "好利来", "全麦面包")
        )
        assertEquals(
            com.lntano.customland.data.db.IconType.NOODLES,
            resolve("RECEIPT", com.lntano.customland.data.db.RecordCategory.FOOD, "重庆小面", "微辣")
        )
        assertEquals(
            com.lntano.customland.data.db.IconType.RICE_BOWL,
            resolve("RECEIPT", com.lntano.customland.data.db.RecordCategory.FOOD, "黄焖鸡", "米饭一份")
        )
        assertEquals(
            com.lntano.customland.data.db.IconType.DESSERT,
            resolve("RECEIPT", com.lntano.customland.data.db.RecordCategory.FOOD, "DQ", "暴风雪冰淇淋")
        )
        assertEquals(
            com.lntano.customland.data.db.IconType.FRUIT,
            resolve("RECEIPT", com.lntano.customland.data.db.RecordCategory.FOOD, "百果园", "果切")
        )
        assertEquals(
            com.lntano.customland.data.db.IconType.SHOPPING_BAG,
            resolve("RECEIPT", cat, "盒马", "超市自提")
        )

        // Spatial word "对面" does not falsely trigger NOODLES
        assertEquals(
            com.lntano.customland.data.db.IconType.RECEIPT,
            resolve("RECEIPT", com.lntano.customland.data.db.RecordCategory.TICKET, "北京南站", "检票口14A 对面候车")
        )

        // Category fallback when no keyword matches
        assertEquals(
            com.lntano.customland.data.db.IconType.PACKAGE,
            resolve("RECEIPT", com.lntano.customland.data.db.RecordCategory.EXPRESS, "物业前台", "代收件")
        )
        assertEquals(
            com.lntano.customland.data.db.IconType.TAKEOUT_BAG,
            resolve("RECEIPT", com.lntano.customland.data.db.RecordCategory.FOOD, "美团商户", "请凭号领取")
        )
    }

    @Test
    fun cloudJsonParserSupportsV2AndLegacyFieldsWithIconResolution() {
        val recognizer = com.lntano.customland.core.ai.CloudAiRecognizer()

        // v2 JSON where model returned default RECEIPT on a parcel -> auto-corrected to PACKAGE
        val v2Parcel = recognizer.parseCloudJsonToExtraction(
            """{"category":"EXPRESS","iconType":"RECEIPT","code":"19-5-5726","merchant":"菜鸟驿站","detailInfo":"顺丰包裹"}""",
            com.lntano.customland.data.db.EngineType.CLOUD_VISION
        )
        assertEquals("19-5-5726", v2Parcel?.code)
        assertEquals(com.lntano.customland.data.db.IconType.PACKAGE.name, v2Parcel?.iconType)

        // Legacy CustomLand JSON (title/content/info/iconType)
        val legacyKfc = recognizer.parseCloudJsonToExtraction(
            """{"title":"肯德基","content":"取餐码 A026","info":"黄金脆皮鸡套餐","iconType":"FRIED_CHICKEN"}""",
            com.lntano.customland.data.db.EngineType.CLOUD_VISION
        )
        assertEquals("A026", legacyKfc?.code)
        assertEquals("肯德基", legacyKfc?.merchant)
        assertEquals("黄金脆皮鸡套餐", legacyKfc?.detailInfo)
        assertEquals(com.lntano.customland.data.db.IconType.FRIED_CHICKEN.name, legacyKfc?.iconType)
        assertEquals(com.lntano.customland.data.db.RecordCategory.FOOD, legacyKfc?.category)

        // Legacy JSON without iconType -> inferred to PACKAGE
        val legacyParcel = recognizer.parseCloudJsonToExtraction(
            """{"title":"丰巢快递柜","content":"829145","info":"东门3号柜"}""",
            com.lntano.customland.data.db.EngineType.CLOUD_TEXT
        )
        assertEquals("829145", legacyParcel?.code)
        assertEquals("丰巢快递柜", legacyParcel?.merchant)
        assertEquals("东门3号柜", legacyParcel?.detailInfo)
        assertEquals(com.lntano.customland.data.db.IconType.PACKAGE.name, legacyParcel?.iconType)
        assertEquals(com.lntano.customland.data.db.RecordCategory.EXPRESS, legacyParcel?.category)

        // Empty code returns null
        assertNull(
            recognizer.parseCloudJsonToExtraction(
                """{"code":""}""",
                com.lntano.customland.data.db.EngineType.CLOUD_VISION
            )
        )
    }
}
