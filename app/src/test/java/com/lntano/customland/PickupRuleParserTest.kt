package com.lntano.customland

import com.lntano.customland.core.ocr.PickupRuleParser
import com.lntano.customland.core.ocr.RuleConfig
import com.lntano.customland.data.db.IconType
import com.lntano.customland.data.db.RecordCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PickupRuleParserTest {

    private val defaultConfig = RuleConfig()

    @Test
    fun parsesExpressShelfCode() {
        val text = "【菜鸟驿站】您的包裹已到达南门驿站，凭取件码 3-2-4018 领取。"
        val result = PickupRuleParser.parse(text, defaultConfig)
        assertNotNull(result)
        assertEquals(RecordCategory.EXPRESS, result!!.category)
        assertEquals("3-2-4018", result.code)
        assertEquals("菜鸟驿站", result.merchant)
        assertEquals(IconType.PACKAGE.name, result.iconType)
    }

    @Test
    fun parsesFoodPickupNumber() {
        val text = "瑞幸咖啡\n取餐码 A032\n生椰拿铁 制作中"
        val result = PickupRuleParser.parse(text, defaultConfig)
        assertNotNull(result)
        assertEquals(RecordCategory.FOOD, result!!.category)
        assertEquals("A032", result.code)
        assertEquals("瑞幸咖啡", result.merchant)
        assertEquals(IconType.COFFEE.name, result.iconType)
    }

    @Test
    fun infers3dCategoryIconsAcrossScenes() {
        assertEquals(IconType.MILK_TEA, PickupRuleParser.inferIconType("喜茶 多肉葡萄 取茶码 208", "喜茶", RecordCategory.FOOD))
        assertEquals(IconType.BURGER, PickupRuleParser.inferIconType("麦当劳 板烧鸡腿堡 取餐号 B15", "麦当劳", RecordCategory.FOOD))
        assertEquals(IconType.FRIED_CHICKEN, PickupRuleParser.inferIconType("肯德基 黄金脆皮鸡 鸡块", "肯德基", RecordCategory.FOOD))
        assertEquals(IconType.PIZZA, PickupRuleParser.inferIconType("必胜客 超级至尊披萨", "必胜客", RecordCategory.FOOD))
        assertEquals(IconType.NOODLES, PickupRuleParser.inferIconType("兰州牛肉面 取餐号 88", "兰州牛肉面", RecordCategory.FOOD))
        assertEquals(IconType.RECEIPT, PickupRuleParser.inferIconType("检票口 12A 座位 05车08A", "铁路12306", RecordCategory.TICKET))
    }

    @Test
    fun filtersBankLoginOtpSms() {
        val text = "【招商银行】您的登录验证码为 839201，5分钟内有效，切勿泄露他人。"
        val result = PickupRuleParser.parse(text, defaultConfig)
        assertNull(result)
    }

    @Test
    fun supportsCustomRegexRule() {
        val config = RuleConfig(customRegexLines = """柜号[:：]\s*([A-Z]\d{3})""")
        val result = PickupRuleParser.parse("自提通知 柜号：K808 请及时领取", config)
        assertNotNull(result)
        assertEquals("K808", result!!.code)
    }
}
