package com.example.ffridge

import java.util.Locale

/**
 * 智能存放位置推荐结果。
 * [occupancy] 和 [location.capacity] 都以“食材种类数”为单位。
 */
data class LocationRecommendation(
    val location: StorageLocationEntity,
    val zone: StorageZone,
    val reason: String,
    val occupancy: Int,
    val isFull: Boolean
)

/**
 * 根据食材名称推断适合存放的分区，再结合各位置当前占用和容量给出推荐。
 *
 * 这是本地规则算法，不依赖网络：
 * 1. 先按食材名称匹配“冷冻食品 / 饮料调味品 / 乳制品蛋类 / 果蔬 / 肉海鲜 / 熟食豆制品”规则；
 * 2. 在对应分区中选择还有空余容量的位置，优先选占用率更低的位置；
 * 3. 如果所有位置都满了，仍然给出推荐，但标记 isFull 让界面提醒用户。
 */
object LocationAdvisor {

    private data class FoodRule(
        val zone: StorageZone,
        val reason: String,
        val keywords: List<String>
    )

    private val rules: List<FoodRule> = listOf(
        FoodRule(
            StorageZone.FREEZER,
            "冷冻食品适合放在冷冻室",
            listOf(
                "冰淇淋", "雪糕", "冰棒", "冰棍", "冰块", "速冻", "冷冻食品", "速冻食品",
                "冷冻水饺", "冷冻汤圆", "速冻饺子", "速冻汤圆", "水饺", "汤圆", "馄饨",
                "ice cream", "frozen", "ice pop", "popsicle"
            )
        ),
        FoodRule(
            StorageZone.DOOR,
            "饮料和调味品适合放在冰箱门架",
            listOf(
                "饮料", "果汁", "橙汁", "苹果汁", "柠檬汁", "葡萄汁", "可乐", "汽水",
                "啤酒", "红酒", "白葡萄酒", "葡萄酒", "酱油", "醋", "番茄酱", "沙拉酱",
                "蛋黄酱", "芥末", "果酱", "蚝油", "辣酱", "花生酱", "芝麻酱", "鸡精",
                "soda", "juice", "ketchup", "sauce", "salad dressing", "dressing",
                "mayonnaise", "mustard", "jam", "jelly", "oyster sauce", "hot sauce",
                "wine", "beer", "soy sauce", "vinegar", "peanut butter", "barbecue sauce",
                "tomato sauce", "tomato paste"
            )
        ),
        FoodRule(
            StorageZone.FRIDGE,
            "乳制品和蛋类需要冷藏保存",
            listOf(
                "牛奶", "酸奶", "酸牛奶", "奶酪", "芝士", "黄油", "奶油", "奶粉", "炼乳",
                "鸡蛋", "鸭蛋", "鹅蛋", "鹌鹑蛋", "蛋类", "蛋液", "蛋清", "蛋黄",
                "milk", "yogurt", "cheese", "butter", "cream", "egg", "eggs", "dairy",
                "kefir", "buttermilk"
            )
        ),
        FoodRule(
            StorageZone.CRISPER,
            "水果和蔬菜适合放在果蔬区",
            listOf(
                "水果", "蔬菜", "苹果", "香蕉", "草莓", "葡萄", "蓝莓", "树莓", "樱桃", "车厘子",
                "西瓜", "哈密瓜", "甜瓜", "橙子", "橘子", "柑橘", "柠檬", "菠萝", "火龙果",
                "猕猴桃", "奇异果", "桃子", "桃", "梨", "李子", "芒果", "木瓜", "牛油果", "鳄梨",
                "石榴", "椰子", "杨梅", "荔枝", "龙眼", "榴莲", "山竹", "百香果", "柿子", "杏",
                "无花果", "番茄", "西红柿", "黄瓜", "胡萝卜", "白萝卜", "萝卜", "白菜", "卷心菜",
                "包菜", "生菜", "菠菜", "青菜", "油菜", "西兰花", "菜花", "花椰菜", "茄子",
                "青椒", "辣椒", "彩椒", "西葫芦", "洋葱", "大蒜", "蒜", "姜", "生姜", "芹菜",
                "豆芽", "蘑菇", "香菇", "金针菇", "豌豆", "青豆", "毛豆", "南瓜", "玉米",
                "土豆", "马铃薯", "红薯", "地瓜", "山药", "莲藕", "冬瓜", "丝瓜",
                "apple", "banana", "orange", "citrus", "grape", "grapes", "strawberry",
                "strawberries", "blueberry", "blueberries", "raspberry", "raspberries",
                "cherry", "cherries", "watermelon", "cantaloupe", "honeydew", "pineapple",
                "pitaya", "kiwi", "peach", "peaches", "pear", "plum", "mango", "papaya",
                "avocado", "pomegranate", "coconut", "fruit", "fruits", "vegetable",
                "vegetables", "tomato", "tomatoes", "cucumber", "cucumbers", "carrot",
                "carrots", "cabbage", "lettuce", "spinach", "greens", "broccoli",
                "cauliflower", "eggplant", "pepper", "peppers", "zucchini", "onion",
                "onions", "garlic", "ginger", "celery", "bean sprouts", "mushroom",
                "mushrooms", "peas", "edamame", "corn", "potato", "potatoes", "yam", "yams",
                "pumpkin", "radish", "radishes", "leek", "leeks", "artichoke", "asparagus",
                "beet", "beets", "bok choy", "brussels sprouts", "cherry tomatoes"
            )
        ),
        FoodRule(
            StorageZone.FREEZER,
            "肉类和海鲜建议冷冻保存",
            listOf(
                "牛肉", "猪肉", "鸡肉", "羊肉", "鸭肉", "鱼肉", "鱼", "虾", "螃蟹", "蟹",
                "海鲜", "贝类", "火腿", "培根", "香肠", "腊肠", "牛排", "猪排", "鸡胸肉",
                "鸡腿", "鸡翅", "鸡爪", "鸭", "鹅", "兔肉", "牛", "猪", "羊", "肉", "排骨",
                "五花肉", "里脊", "鸡", "肉馅",
                "beef", "pork", "chicken", "lamb", "fish", "shrimp", "crab", "seafood",
                "meat", "ham", "bacon", "sausage", "turkey", "duck", "tuna", "salmon",
                "scallop", "squid", "lobster", "clam", "clams", "mussel", "mussels",
                "oyster", "oysters", "poultry", "steak", "steaks", "minced meat",
                "ground meat", "ribs"
            )
        ),
        FoodRule(
            StorageZone.FRIDGE,
            "熟食和豆制品需要冷藏，并尽快食用",
            listOf(
                "剩菜", "剩饭", "熟食", "外卖", "便当", "寿司", "三明治", "凉菜",
                "豆腐", "豆浆", "豆干", "腐竹", "豆制品", "鸭血", "猪血",
                "leftovers", "tofu", "soy milk", "cooked", "deli", "sandwich", "sushi"
            )
        )
    )

    fun recommend(
        foodName: String,
        locations: List<StorageLocationEntity>,
        foods: List<FoodEntity>,
        excludeFoodId: Int? = null
    ): LocationRecommendation? {
        if (locations.isEmpty()) return null

        val rule = matchRule(foodName)
        val targetZone = rule?.zone ?: StorageZone.FRIDGE
        val reason = rule?.reason ?: "未识别到特殊存放要求，默认建议冷藏"

        val zoneLocations = locations.filter { it.zoneEnum() == targetZone }
        val usingFallback = zoneLocations.isEmpty()
        val candidates = if (!usingFallback) {
            zoneLocations
        } else {
            locations.filter { it.zoneEnum() == StorageZone.FRIDGE }.ifEmpty { locations }
        }

        val available = candidates.filter {
            occupancy(it, foods, excludeFoodId) < it.capacity.coerceAtLeast(1)
        }
        val chosen = (available.ifEmpty { candidates }).minWithOrNull(
            compareBy<StorageLocationEntity>(
                {
                    occupancy(it, foods, excludeFoodId).toDouble() /
                        it.capacity.coerceAtLeast(1)
                },
                { it.sortOrder },
                { it.name }
            )
        ) ?: return null

        val used = occupancy(chosen, foods, excludeFoodId)
        val finalReason = if (usingFallback) {
            "$reason；没有${targetZone.label}位置，已改为${chosen.name}"
        } else {
            reason
        }

        return LocationRecommendation(
            location = chosen,
            zone = chosen.zoneEnum(),
            reason = finalReason,
            occupancy = used,
            isFull = used >= chosen.capacity.coerceAtLeast(1)
        )
    }

    private fun occupancy(
        location: StorageLocationEntity,
        foods: List<FoodEntity>,
        excludeFoodId: Int?
    ): Int = foods.count { it.location == location.name && it.id != excludeFoodId }

    private fun matchRule(foodName: String): FoodRule? {
        val input = foodName.trim()
        if (input.isEmpty()) return null
        val lower = input.lowercase(Locale.ROOT)

        return rules.firstOrNull { rule ->
            rule.keywords.any { keyword -> matches(input, lower, keyword) }
        }
    }

    private fun matches(original: String, lower: String, keyword: String): Boolean {
        val keywordLower = keyword.lowercase(Locale.ROOT)

        // 中文按子串匹配；英文按单词边界匹配，避免 egg 匹配到 eggplant。
        return if (keywordLower.any { it.code > 0x2E80 }) {
            original.contains(keyword)
        } else {
            Regex("(?<![a-z])" + Regex.escape(keywordLower) + "(?![a-z])")
                .containsMatchIn(lower)
        }
    }
}
