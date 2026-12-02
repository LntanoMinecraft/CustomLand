package com.lntano.customland.core.ocr

import com.lntano.customland.data.db.EngineType
import com.lntano.customland.data.db.IconType
import com.lntano.customland.data.db.RecordCategory

data class RuleConfig(
    val enableExpress: Boolean = true,
    val enableFood: Boolean = true,
    val enableQueueTicket: Boolean = true,
    val customRegexLines: String = ""
)

/**
 * Deterministic offline parser and confidence scorer for parcel pickup codes,
 * beverage/food pickup numbers, and queue/ticket vouchers.
 * Filters out banking/login SMS OTPs and phone/order numbers.
 */
object PickupRuleParser {

    private val OTP_EXCLUDE_KEYWORDS = listOf(
        "登录验证码", "动态密码", "短信验证码", "切勿泄露", "请勿泄露",
        "银行", "信用卡", "转账", "扣款", "余额", "支付密码", "找回密码",
        "注册验证码", "安全验证", "verification code", "one-time password", "otp"
    )

    private val EXPRESS_KEYWORDS = listOf(
        "取件码", "提货码", "取货码", "菜鸟", "丰巢", "兔喜", "妈妈驿站",
        "驿站", "快递柜", "货架", "凭码", "自提柜", "中邮速递易", "熊猫快收",
        "顺丰", "中通", "圆通", "韵达", "申通", "极兔", "京东快递", "邮政"
    )

    private val FOOD_KEYWORDS = listOf(
        "取餐码", "取餐号", "餐号", "取饮码", "凭号取餐", "请取餐",
        "制作中", "待取餐", "已出餐", "瑞幸", "霸王茶姬", "喜茶", "奈雪",
        "蜜雪冰城", "星巴克", "库迪", "古茗", "茶百道", "一点点",
        "麦当劳", "肯德基", "汉堡王", "塔斯汀", "必胜客", "美团外卖", "淘宝闪购", "饿了么"
    )

    private val QUEUE_TICKET_KEYWORDS = listOf(
        "排队号", "排号", "等位", "叫号", "桌号", "座位号", "检票口",
        "登机口", "候车室", "核销码", "入场码", "取票码", "车次", "航班"
    )

    private val KNOWN_EXPRESS_MERCHANTS = listOf(
        "菜鸟驿站", "菜鸟", "丰巢快递柜", "丰巢", "兔喜生活", "兔喜",
        "妈妈驿站", "中邮速递易", "速递易", "熊猫快收", "顺丰速运", "顺丰",
        "京东快递", "中通快递", "圆通速递", "韵达快递", "申通快递", "极兔速递"
    )

    private val KNOWN_FOOD_MERCHANTS = listOf(
        "瑞幸咖啡", "霸王茶姬", "喜茶", "奈雪的茶", "蜜雪冰城", "星巴克",
        "库迪咖啡", "古茗", "茶百道", "一点点", "麦当劳", "肯德基",
        "汉堡王", "塔斯汀", "必胜客", "美团外卖", "淘宝闪购", "饿了么"
    )

    private val ICON_COFFEE_KEYWORDS = listOf(
        "瑞幸", "星巴克", "库迪", "咖啡", "manner", "seesaw", "tims", "m stand",
        "luckin", "starbucks", "拿铁", "美式", "生椰", "espresso", "coffee"
    )

    private val ICON_MILK_TEA_KEYWORDS = listOf(
        "蜜雪", "霸王茶姬", "喜茶", "奈雪", "古茗", "茶百道", "一点点", "沪上阿姨",
        "茶颜悦色", "coco", "书亦", "柠季", "益禾堂", "奶茶", "果茶", "柠檬茶", "波霸", "杨枝甘露"
    )

    private val ICON_FRIED_CHICKEN_KEYWORDS = listOf(
        "肯德基", "kfc", "炸鸡", "华莱士", "德克士", "正新鸡排", "鸡排", "炸串", "小食", "烧烤", "卤味"
    )

    private val ICON_BURGER_KEYWORDS = listOf(
        "麦当劳", "汉堡王", "塔斯汀", "汉堡", "赛百味", "mcdonald", "burger", "牛排", "西餐", "三明治"
    )

    private val ICON_PIZZA_KEYWORDS = listOf(
        "必胜客", "达美乐", "尊宝", "披萨", "比萨", "pizza"
    )

    private val ICON_NOODLES_KEYWORDS = listOf(
        "拉面", "牛肉面", "面馆", "面条", "拌面", "热干面", "酸辣粉", "螺蛳粉",
        "米粉", "米线", "肠粉", "乌冬", "和府捞面", "陈香贵", "马记永", "五谷渔粉"
    )

    private val ICON_RICE_BOWL_KEYWORDS = listOf(
        "盖浇饭", "米饭", "简餐", "快餐", "老乡鸡", "乡村基", "大米先生", "吉野家",
        "永和大王", "煲仔饭", "黄焖鸡", "烤肉饭", "木桶饭", "便当", "盒饭", "轻食"
    )

    private val ICON_CAKE_KEYWORDS = listOf(
        "蛋糕", "面包", "烘焙", "好利来", "鲍师傅", "泸溪河", "巴黎贝甜", "味多美", "85度c", "吐司", "可颂"
    )

    private val ICON_DESSERT_KEYWORDS = listOf(
        "甜品", "冰淇淋", "雪糕", "哈根达斯", "dq", "满记", "鲜芋仙", "双皮奶", "芋泥", "糖水", "冰沙"
    )

    private val ICON_FRUIT_KEYWORDS = listOf(
        "水果", "百果园", "鲜丰", "果切", "切果", "榴莲", "草莓", "车厘子", "西瓜"
    )

    private val ICON_SHOPPING_KEYWORDS = listOf(
        "盒马", "山姆", "沃尔玛", "永辉", "大润发", "小象超市", "美团买菜", "叮咚买菜",
        "屈臣氏", "名创优品", "超市", "商超", "便利店", "罗森", "全家", "7-11", "购物"
    )

    private val ICON_TAKEOUT_KEYWORDS = listOf(
        "外卖", "美团外卖", "饿了么", "淘宝闪购", "京东秒送", "取餐", "出餐"
    )

    private val ICON_RECEIPT_KEYWORDS = listOf(
        "车票", "检票口", "登机口", "高铁", "火车", "航班", "候车室",
        "排队", "排号", "等位", "叫号", "桌号", "座位号", "取票码", "核销码", "入场码"
    )

    // Structured shelf-code: e.g. 1-2-3045, A1-02-108, 23-4-1502, B-104
    private val EXPRESS_SHELF_CODE_REGEX =
        Regex("""(?<![A-Za-z0-9-])([A-Za-z]?\d{1,3}(?:-[A-Za-z0-9]{1,4}){1,3})(?![A-Za-z0-9-])""")

    // Keyword-anchored express code (supports 6-8 digit cabinet codes)
    private val EXPRESS_ANCHORED_REGEX =
        Regex("""(?:取件码|提货码|取货码|凭码|开箱码|取件)[:：\s为是【\[]*([A-Za-z0-9]{1,3}(?:-[A-Za-z0-9]{1,5}){1,3}|[A-Za-z]?\d{5,8})""")

    // Food/drink anchored pickup code: e.g. 取餐码 A032 / 取餐号 #42 / 餐号 805
    private val FOOD_ANCHORED_REGEX =
        Regex("""(?:取餐码|取餐号|取饮码|餐号|取单号)[:：\s为是#【\[]*(#?[A-Za-z]{0,2}\d{2,5}[A-Za-z]?)""")

    // Standalone prominent beverage/food code near food keywords: e.g. A032, C18, #42
    private val FOOD_STANDALONE_CODE_REGEX =
        Regex("""(?<![A-Za-z0-9])([A-Za-z]\d{2,4}|#\d{1,4})(?![A-Za-z0-9])""")

    // Queue / ticket anchored pattern
    private val QUEUE_TICKET_ANCHORED_REGEX =
        Regex("""(?:排队号|排号|等位号|桌号|座位号|检票口|登机口|核销码|取票码)[:：\s为是【\[]*([A-Za-z0-9-]{2,12})""")

    // Phone number guard (11-digit China mobile) & long order IDs
    private val PHONE_REGEX = Regex("""^1[3-9]\d{9}$""")
    private val DATE_LIKE_REGEX = Regex("""^20[2-3]\d[-/.]\d{1,2}[-/.]\d{1,2}$""")
    private val TIME_LIKE_REGEX = Regex("""^\d{1,2}:\d{2}(:\d{2})?$""")

    fun parse(
        rawText: String,
        config: RuleConfig,
        engineType: EngineType = EngineType.LOCAL_OCR
    ): ExtractionResult? {
        val text = rawText.trim()
        if (text.length < 3) return null

        // Filter banking / login SMS OTPs unless explicitly containing parcel/food context
        val hasOtpNoise = OTP_EXCLUDE_KEYWORDS.any { text.contains(it, ignoreCase = true) }
        val hasPickupContext = EXPRESS_KEYWORDS.any { text.contains(it, ignoreCase = true) } ||
            FOOD_KEYWORDS.any { text.contains(it, ignoreCase = true) }
        if (hasOtpNoise && !hasPickupContext) {
            return null
        }

        // 1. User custom regexes take top priority when configured
        parseCustomRegex(text, config.customRegexLines, engineType)?.let { return it }

        val candidates = mutableListOf<ExtractionResult>()

        if (config.enableExpress) {
            parseExpress(text, engineType)?.let { candidates.add(it) }
        }
        if (config.enableFood) {
            parseFood(text, engineType)?.let { candidates.add(it) }
        }
        if (config.enableQueueTicket) {
            parseQueueOrTicket(text, engineType)?.let { candidates.add(it) }
        }

        return candidates.maxByOrNull { it.confidence }
    }

    /**
     * Infers the most fitting 3D scene IconType from raw text, merchant name, and record category.
     */
    fun inferIconType(
        text: String,
        merchant: String? = null,
        category: RecordCategory = RecordCategory.OTHER
    ): IconType {
        val combined = "${merchant.orEmpty()} $text"

        fun matchesAny(keywords: List<String>): Boolean =
            keywords.any { combined.contains(it, ignoreCase = true) }

        return when {
            category == RecordCategory.EXPRESS || matchesAny(EXPRESS_KEYWORDS) -> IconType.PACKAGE
            matchesAny(ICON_COFFEE_KEYWORDS) -> IconType.COFFEE
            matchesAny(ICON_MILK_TEA_KEYWORDS) -> IconType.MILK_TEA
            matchesAny(ICON_PIZZA_KEYWORDS) -> IconType.PIZZA
            matchesAny(ICON_FRIED_CHICKEN_KEYWORDS) -> IconType.FRIED_CHICKEN
            matchesAny(ICON_BURGER_KEYWORDS) -> IconType.BURGER
            matchesAny(ICON_NOODLES_KEYWORDS) -> IconType.NOODLES
            matchesAny(ICON_RICE_BOWL_KEYWORDS) -> IconType.RICE_BOWL
            matchesAny(ICON_CAKE_KEYWORDS) -> IconType.CAKE
            matchesAny(ICON_DESSERT_KEYWORDS) -> IconType.DESSERT
            matchesAny(ICON_FRUIT_KEYWORDS) -> IconType.FRUIT
            matchesAny(ICON_SHOPPING_KEYWORDS) -> IconType.SHOPPING_BAG
            matchesAny(ICON_RECEIPT_KEYWORDS) -> IconType.RECEIPT
            matchesAny(ICON_TAKEOUT_KEYWORDS) -> IconType.TAKEOUT_BAG
            category == RecordCategory.FOOD -> IconType.TAKEOUT_BAG
            else -> IconType.RECEIPT
        }
    }

    private fun parseCustomRegex(
        text: String,
        customLines: String,
        engineType: EngineType
    ): ExtractionResult? {
        val lines = customLines.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
        for (pattern in lines) {
            val regex = runCatching { Regex(pattern) }.getOrNull() ?: continue
            val match = regex.find(text) ?: continue
            val code = (match.groupValues.getOrNull(1)?.takeIf { it.isNotBlank() } ?: match.value)
                .trim()
            if (isValidCode(code)) {
                val merchant = extractMerchant(text) ?: "自定义规则"
                val iconType = inferIconType(text, merchant, RecordCategory.OTHER)
                return ExtractionResult(
                    category = RecordCategory.OTHER,
                    code = code,
                    merchant = merchant,
                    shortTitle = buildShortTitle("凭证", code),
                    detailInfo = extractDetailSnippet(text, code),
                    buttonText = "已取件",
                    confidence = 0.92f,
                    engineUsed = engineType,
                    iconType = iconType.name
                )
            }
        }
        return null
    }

    private fun parseExpress(text: String, engineType: EngineType): ExtractionResult? {
        val hasExpressKeyword = EXPRESS_KEYWORDS.any { text.contains(it, ignoreCase = true) }

        val anchored = EXPRESS_ANCHORED_REGEX.find(text)?.groupValues?.getOrNull(1)?.trim()
        if (anchored != null && isValidCode(anchored)) {
            val merchant = extractMerchant(text, KNOWN_EXPRESS_MERCHANTS) ?: "快递取件"
            val confidence = if (anchored.contains("-")) 0.96f else 0.90f
            return ExtractionResult(
                category = RecordCategory.EXPRESS,
                code = anchored,
                merchant = merchant,
                shortTitle = buildShortTitle("取件", anchored),
                detailInfo = extractDetailSnippet(text, anchored),
                buttonText = "已取件",
                confidence = confidence,
                engineUsed = engineType,
                iconType = inferIconType(text, merchant, RecordCategory.EXPRESS).name
            )
        }

        if (hasExpressKeyword) {
            val shelfMatch = EXPRESS_SHELF_CODE_REGEX.findAll(text)
                .map { it.groupValues[1].trim() }
                .firstOrNull { candidate ->
                    isValidCode(candidate) && !DATE_LIKE_REGEX.matches(candidate)
                }
            if (shelfMatch != null) {
                val merchant = extractMerchant(text, KNOWN_EXPRESS_MERCHANTS) ?: "快递驿站"
                return ExtractionResult(
                    category = RecordCategory.EXPRESS,
                    code = shelfMatch,
                    merchant = merchant,
                    shortTitle = buildShortTitle("取件", shelfMatch),
                    detailInfo = extractDetailSnippet(text, shelfMatch),
                    buttonText = "已取件",
                    confidence = 0.88f,
                    engineUsed = engineType,
                    iconType = inferIconType(text, merchant, RecordCategory.EXPRESS).name
                )
            }
        }
        return null
    }

    private fun parseFood(text: String, engineType: EngineType): ExtractionResult? {
        val hasFoodKeyword = FOOD_KEYWORDS.any { text.contains(it, ignoreCase = true) }

        val anchored = FOOD_ANCHORED_REGEX.find(text)?.groupValues?.getOrNull(1)?.trim()
        if (anchored != null && isValidCode(anchored)) {
            val merchant = extractMerchant(text, KNOWN_FOOD_MERCHANTS) ?: "餐饮取餐"
            return ExtractionResult(
                category = RecordCategory.FOOD,
                code = anchored,
                merchant = merchant,
                shortTitle = buildShortTitle("取餐", anchored),
                detailInfo = extractDetailSnippet(text, anchored),
                buttonText = "已取餐",
                confidence = 0.93f,
                engineUsed = engineType,
                iconType = inferIconType(text, merchant, RecordCategory.FOOD).name
            )
        }

        if (hasFoodKeyword) {
            val standalone = FOOD_STANDALONE_CODE_REGEX.findAll(text)
                .map { it.groupValues[1].trim() }
                .firstOrNull { isValidCode(it) }
            if (standalone != null) {
                val merchant = extractMerchant(text, KNOWN_FOOD_MERCHANTS) ?: "餐饮取餐"
                return ExtractionResult(
                    category = RecordCategory.FOOD,
                    code = standalone,
                    merchant = merchant,
                    shortTitle = buildShortTitle("取餐", standalone),
                    detailInfo = extractDetailSnippet(text, standalone),
                    buttonText = "已取餐",
                    confidence = 0.84f,
                    engineUsed = engineType,
                    iconType = inferIconType(text, merchant, RecordCategory.FOOD).name
                )
            }
        }
        return null
    }

    private fun parseQueueOrTicket(text: String, engineType: EngineType): ExtractionResult? {
        val hasKeyword = QUEUE_TICKET_KEYWORDS.any { text.contains(it, ignoreCase = true) }
        if (!hasKeyword) return null

        val match = QUEUE_TICKET_ANCHORED_REGEX.find(text) ?: return null
        val code = match.groupValues.getOrNull(1)?.trim() ?: return null
        if (!isValidCode(code)) return null

        val isQueue = listOf("排队", "排号", "等位", "叫号", "桌号").any { text.contains(it) }
        val category = if (isQueue) RecordCategory.QUEUE else RecordCategory.TICKET
        val prefix = if (isQueue) "排号" else "票务"
        val merchant = extractMerchant(text) ?: if (isQueue) "排队等位" else "出行票务"
        return ExtractionResult(
            category = category,
            code = code,
            merchant = merchant,
            shortTitle = buildShortTitle(prefix, code),
            detailInfo = extractDetailSnippet(text, code),
            buttonText = if (isQueue) "已入座" else "已核销",
            confidence = 0.85f,
            engineUsed = engineType,
            iconType = inferIconType(text, merchant, category).name
        )
    }

    private fun isValidCode(candidate: String): Boolean {
        if (candidate.length < 2 || candidate.length > 16) return false
        if (PHONE_REGEX.matches(candidate)) return false
        if (DATE_LIKE_REGEX.matches(candidate)) return false
        if (TIME_LIKE_REGEX.matches(candidate)) return false
        return candidate.any { it.isDigit() }
    }

    private fun extractMerchant(
        text: String,
        preferredList: List<String> = KNOWN_EXPRESS_MERCHANTS + KNOWN_FOOD_MERCHANTS
    ): String? {
        preferredList.firstOrNull { text.contains(it, ignoreCase = true) }?.let { return it }
        val bracketed = Regex("""[【\[]([^【\[\]】]{2,14})[】\]]""").find(text)
            ?.groupValues?.getOrNull(1)?.trim()
        if (!bracketed.isNullOrBlank()) return bracketed
        return null
    }

    private fun extractDetailSnippet(text: String, code: String): String {
        val lines = text.lineSequence()
            .map { it.trim() }
            .filter { it.length in 3..42 }
            .filterNot { it == code }
            .take(2)
            .toList()
        return lines.joinToString(" · ").take(64)
    }

    fun buildShortTitle(prefix: String, code: String): String {
        val combined = "$prefix $code"
        return if (combined.length <= 12) combined else code.take(12)
    }
}
