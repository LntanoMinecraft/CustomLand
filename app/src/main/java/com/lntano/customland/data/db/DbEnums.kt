package com.lntano.customland.data.db

import androidx.annotation.DrawableRes
import com.lntano.customland.R
import kotlinx.serialization.Serializable

@Serializable
enum class RecordCategory {
    EXPRESS,
    FOOD,
    QUEUE,
    TICKET,
    OTHER
}

@Serializable
enum class IconType(@param:DrawableRes val drawableRes: Int) {
    PACKAGE(R.drawable.ic_package),
    RECEIPT(R.drawable.ic_receipt),
    MILK_TEA(R.drawable.ic_milk_tea),
    COFFEE(R.drawable.ic_coffee),
    BURGER(R.drawable.ic_burger),
    FRIED_CHICKEN(R.drawable.ic_fried_chicken),
    RICE_BOWL(R.drawable.ic_rice_bowl),
    NOODLES(R.drawable.ic_noodles),
    PIZZA(R.drawable.ic_pizza),
    DESSERT(R.drawable.ic_dessert),
    CAKE(R.drawable.ic_cake),
    FRUIT(R.drawable.ic_fruit),
    TAKEOUT_BAG(R.drawable.ic_takeout_bag),
    SHOPPING_BAG(R.drawable.ic_shopping_bag);

    companion object {
        private val PACKAGE_KEYWORDS = listOf(
            "快递", "驿站", "菜鸟", "丰巢", "兔喜", "妈妈驿站", "顺丰", "圆通",
            "中通", "申通", "韵达", "极兔", "京东", "邮政", "ems", "快递柜",
            "取件码", "取件", "提货码", "取货码", "自提柜", "速递易", "熊猫快收", "货架"
        )

        private val MILK_TEA_KEYWORDS = listOf(
            "奶茶", "果茶", "霸王茶姬", "蜜雪", "喜茶", "茶百道", "古茗",
            "一点点", "沪上阿姨", "coco", "奈雪", "茶颜悦色", "书亦", "柠季",
            "益禾堂", "柠檬茶", "波霸", "杨枝甘露"
        )

        private val COFFEE_KEYWORDS = listOf(
            "咖啡", "瑞幸", "星巴克", "库迪", "manner", "luckin", "starbucks",
            "seesaw", "tims", "m stand", "拿铁", "美式", "生椰", "espresso", "coffee"
        )

        private val FRIED_CHICKEN_KEYWORDS = listOf(
            "肯德基", "kfc", "炸鸡", "华莱士", "塔斯汀", "鸡排",
            "德克士", "炸串", "脆皮鸡", "鸡块"
        )

        private val BURGER_KEYWORDS = listOf(
            "麦当劳", "汉堡王", "汉堡", "赛百味", "mcdonald", "burger", "牛排", "西餐", "三明治"
        )

        private val PIZZA_KEYWORDS = listOf(
            "披萨", "必胜客", "达美乐", "尊宝", "比萨", "pizza"
        )

        private val NOODLES_EXACT_KEYWORDS = listOf(
            "螺蛳粉", "拉面", "米线", "牛肉面", "面条", "拌面", "热干面",
            "酸辣粉", "米粉", "肠粉", "面馆", "捞面", "乌冬", "小面", "渔粉"
        )

        private val NOODLES_BROAD_NOISE = listOf(
            "面包", "对面", "前面", "后面", "里面", "外面", "上面", "下面",
            "表面", "封面", "页面", "界面", "画面", "门面", "粉色", "粉红", "粉丝"
        )

        private val RICE_BOWL_KEYWORDS = listOf(
            "米饭", "盖饭", "便当", "快餐", "黄焖鸡", "盖浇饭", "简餐",
            "老乡鸡", "乡村基", "大米先生", "吉野家", "永和大王", "煲仔饭",
            "烤肉饭", "木桶饭", "盒饭", "轻食"
        )

        private val DESSERT_KEYWORDS = listOf(
            "甜品", "冰淇淋", "雪糕", "dq", "哈根达斯", "满记", "鲜芋仙",
            "双皮奶", "芋泥", "糖水", "冰沙"
        )

        private val CAKE_KEYWORDS = listOf(
            "蛋糕", "面包", "烘焙", "好利来", "鲍师傅", "泸溪河", "巴黎贝甜",
            "味多美", "85度c", "吐司", "可颂"
        )

        private val FRUIT_KEYWORDS = listOf(
            "水果", "百果园", "鲜丰", "果切", "切果", "榴莲", "草莓", "车厘子", "西瓜"
        )

        private val SHOPPING_BAG_KEYWORDS = listOf(
            "超市", "便利店", "盒马", "山姆", "罗森", "711", "7-11", "商超",
            "沃尔玛", "永辉", "大润发", "全家", "屈臣氏", "名创优品",
            "叮咚买菜", "美团买菜", "小象超市"
        )

        /**
         * Unified smart icon resolver used at both extraction time and UI/notification display time.
         * 1. Accepts any explicit non-RECEIPT enum value from rawIconType.
         * 2. Otherwise infers from merchant + detailInfo keywords (preventing old/default RECEIPT rows from overriding real scenes).
         * 3. Falls back to category defaults (EXPRESS -> PACKAGE, FOOD -> TAKEOUT_BAG, others -> RECEIPT).
         */
        fun resolve(
            rawIconType: String?,
            category: RecordCategory = RecordCategory.OTHER,
            merchant: String = "",
            detailInfo: String = ""
        ): IconType {
            val normalized = rawIconType
                ?.trim()
                ?.uppercase()
                ?.replace('-', '_')
                ?.replace(' ', '_')
            if (!normalized.isNullOrEmpty()) {
                val explicit = entries.firstOrNull { it.name == normalized }
                if (explicit != null && explicit != RECEIPT) {
                    return explicit
                }
            }

            val combined = "$merchant $detailInfo".trim()
            if (combined.isNotEmpty()) {
                fun matches(keywords: List<String>): Boolean =
                    keywords.any { combined.contains(it, ignoreCase = true) }

                when {
                    matches(PACKAGE_KEYWORDS) -> return PACKAGE
                    matches(MILK_TEA_KEYWORDS) -> return MILK_TEA
                    matches(COFFEE_KEYWORDS) -> return COFFEE
                    matches(FRIED_CHICKEN_KEYWORDS) -> return FRIED_CHICKEN
                    matches(BURGER_KEYWORDS) -> return BURGER
                    matches(PIZZA_KEYWORDS) -> return PIZZA
                    matches(CAKE_KEYWORDS) -> return CAKE
                    matches(NOODLES_EXACT_KEYWORDS) -> return NOODLES
                    matches(RICE_BOWL_KEYWORDS) -> return RICE_BOWL
                    matches(DESSERT_KEYWORDS) -> return DESSERT
                    matches(FRUIT_KEYWORDS) -> return FRUIT
                    matches(SHOPPING_BAG_KEYWORDS) -> return SHOPPING_BAG
                    else -> {
                        var cleanedForNoodles = combined
                        NOODLES_BROAD_NOISE.forEach { noise ->
                            cleanedForNoodles = cleanedForNoodles.replace(noise, "")
                        }
                        if (cleanedForNoodles.contains("面") || cleanedForNoodles.contains("粉")) {
                            return NOODLES
                        }
                    }
                }
            }

            return when (category) {
                RecordCategory.EXPRESS -> PACKAGE
                RecordCategory.FOOD -> TAKEOUT_BAG
                RecordCategory.QUEUE, RecordCategory.TICKET, RecordCategory.OTHER -> RECEIPT
            }
        }

        fun fromName(raw: String?, fallbackCategory: RecordCategory? = null): IconType =
            resolve(
                rawIconType = raw,
                category = fallbackCategory ?: RecordCategory.OTHER
            )
    }
}

@Serializable
enum class RecordStatus {
    ACTIVE,
    PICKED_UP,
    ARCHIVED
}

@Serializable
enum class SourceType {
    SCREENSHOT,
    NOTIFICATION,
    SHARE,
    PICKER
}

@Serializable
enum class EngineType {
    LOCAL_OCR,
    LOCAL_NOTIFICATION,
    CLOUD_VISION,
    CLOUD_TEXT
}

@Serializable
enum class LogCategory {
    APP_RUNTIME,
    PERMISSION_SETTINGS,
    CLOUD_API
}

@Serializable
enum class LogLevel {
    DEBUG,
    INFO,
    WARN,
    ERROR
}
