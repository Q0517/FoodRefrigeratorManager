package com.example.ffridge

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.ceil
import kotlin.math.floor

/**
 * 查询结果。
 * [date] 不为 null 时，是已经按参考保质期算出的到期日期（yyyy-MM-dd）。
 */
data class ShelfLifeQueryResult(
    val date: String?,
    val message: String
)

/**
 * 联网查询食材参考保质期。
 *
 * 数据来源：美国农业部 FSIS FoodKeeper（公共领域数据）。
 * 数据加载顺序：内存缓存 -> 7 天内的本地缓存 -> 联网下载（多个镜像）-> 旧缓存 -> 安装包内置数据。
 * 即使设备没有网络，也能使用安装包中的 FoodKeeper 数据完成查询。
 */
class ShelfLifeRepository(context: Context) {

    private val appContext = context.applicationContext
    private val cacheFile = File(appContext.filesDir, CACHE_FILE_NAME)
    private val mutex = Mutex()

    @Volatile
    private var cachedDataset: Dataset? = null

    suspend fun query(foodName: String, location: String): ShelfLifeQueryResult =
        withContext(Dispatchers.IO) {
            val input = foodName.trim()
            if (input.isEmpty()) {
                return@withContext ShelfLifeQueryResult(null, "请先输入食材名称")
            }

            val english = FoodNameTranslator.toEnglish(input)
            if (english.containsHan()) {
                return@withContext ShelfLifeQueryResult(
                    null,
                    "暂未收录“$input”的中文名称，请换一个更常见的名称（如：鸡蛋、牛奶、苹果），或直接输入英文（如 Eggs）"
                )
            }

            val dataset = try {
                loadDataset()
            } catch (e: Exception) {
                Log.w(TAG, "加载保质期数据失败", e)
                return@withContext ShelfLifeQueryResult(
                    null,
                    "无法加载保质期数据，请检查网络后重试"
                )
            }

            val tokens = EnglishMatcher.tokenize(english)
            if (tokens.isEmpty()) {
                return@withContext ShelfLifeQueryResult(null, "请输入有效的食材名称")
            }

            val storage = if (location == "冷冻室") Storage.FREEZER else Storage.FRIDGE
            val matches = dataset.items.withIndex()
                .mapNotNull { indexed ->
                    val item = indexed.value
                    EnglishMatcher.score(
                        item.name, item.subtitle, item.keywords, tokens
                    )?.let { score ->
                        Match(item, score, indexed.index)
                    }
                }
                .sortedWith(compareBy<Match>({ it.score }, { it.index }))

            if (matches.isEmpty()) {
                return@withContext ShelfLifeQueryResult(
                    null,
                    "暂未查到“$input”的参考保质期（按英文“$english”匹配）。请尝试更具体的名称，或手动填写日期"
                )
            }

            // 只考虑相关度最高的那一组结果，避免 "Tomatoes" 退而匹配到 "Sun dried tomatoes"。
            val topScore = matches.first().score
            val topMatches = matches.filter { it.score == topScore }

            for (match in topMatches) {
                val resolved = resolve(match.item, storage) ?: continue
                return@withContext buildResult(match.item, resolved, dataset)
            }

            val fallback = buildOtherStorageMessage(topMatches, storage, input, location)
            ShelfLifeQueryResult(null, fallback)
        }

    private suspend fun loadDataset(): Dataset {
        cachedDataset?.let { return it }
        return mutex.withLock {
            cachedDataset?.let { return@withLock it }

            val loaded = readFreshCache()
                ?: downloadDataset()
                ?: readStaleCache()
                ?: readAsset()
                ?: throw IOException("没有可用的 FoodKeeper 数据")

            cachedDataset = loaded
            loaded
        }
    }

    private fun readFreshCache(): Dataset? {
        if (!cacheFile.isFile) return null
        val age = System.currentTimeMillis() - cacheFile.lastModified()
        if (age > CACHE_MAX_AGE_MS) return null
        return parseFile(cacheFile)?.let { Dataset(it, "联网缓存") }
    }

    private fun readStaleCache(): Dataset? {
        if (!cacheFile.isFile) return null
        return parseFile(cacheFile)?.let { Dataset(it, "旧缓存") }
    }

    private fun readAsset(): Dataset? {
        return try {
            val text = appContext.assets.open(ASSET_FILE_NAME)
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
            parseFoodKeeper(text)?.let { Dataset(it, "内置数据") }
        } catch (e: Exception) {
            Log.w(TAG, "读取内置保质期数据失败", e)
            null
        }
    }

    private fun parseFile(file: File): List<FoodItem>? {
        return try {
            parseFoodKeeper(file.readText(Charsets.UTF_8))
        } catch (e: Exception) {
            Log.w(TAG, "解析缓存文件失败", e)
            null
        }
    }

    /**
     * 依次尝试多个数据源。设置了总时间预算，避免所有镜像都不可用时让用户等太久。
     */
    private fun downloadDataset(): Dataset? {
        val deadline = System.currentTimeMillis() + NETWORK_BUDGET_MS
        for (url in DATA_URLS) {
            val remaining = deadline - System.currentTimeMillis()
            if (remaining < 1500) break

            val connection = try {
                (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = minOf(CONNECT_TIMEOUT_MS.toLong(), remaining)
                        .toInt().coerceAtLeast(1000)
                    readTimeout = minOf(READ_TIMEOUT_MS.toLong(), remaining)
                        .toInt().coerceAtLeast(1000)
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", USER_AGENT)
                    setRequestProperty("Accept", "application/json, text/plain, */*")
                }
            } catch (e: Exception) {
                Log.w(TAG, "打开连接失败: $url", e)
                continue
            }

            try {
                val code = connection.responseCode
                if (code !in 200..299) {
                    Log.w(TAG, "下载失败 HTTP $code: $url")
                    continue
                }

                val jsonText = connection.inputStream
                    .bufferedReader(Charsets.UTF_8)
                    .use { it.readText() }
                val items = try {
                    parseFoodKeeper(jsonText)
                } catch (e: Exception) {
                    Log.w(TAG, "解析下载数据失败: $url", e)
                    null
                }

                if (items != null) {
                    try {
                        cacheFile.writeText(jsonText, Charsets.UTF_8)
                    } catch (e: Exception) {
                        Log.w(TAG, "写入缓存失败", e)
                    }
                    return Dataset(items, "联网更新")
                }
            } catch (e: Exception) {
                Log.w(TAG, "下载失败: $url", e)
            } finally {
                connection.disconnect()
            }
        }
        return null
    }

    /**
     * FoodKeeper 的 Product 工作表每行是一个数组，数组中每个元素是只有一个键的对象，
     * 例如 [{"ID":1},{"Name":"Butter"},{"Refrigerate_Min":60},...]。
     * 这里把一行合并成一个 JSONObject，再读取需要的字段。
     */
    private fun parseFoodKeeper(jsonText: String): List<FoodItem>? {
        val root = JSONObject(jsonText)
        val sheets = root.optJSONArray("sheets") ?: return null

        var productSheet: JSONObject? = null
        for (i in 0 until sheets.length()) {
            val sheet = sheets.optJSONObject(i) ?: continue
            if (sheet.optString("name") == "Product") {
                productSheet = sheet
                break
            }
        }

        val rows = productSheet?.optJSONArray("data") ?: return null
        if (rows.length() < 10) return null

        val items = ArrayList<FoodItem>(rows.length())
        for (i in 0 until rows.length()) {
            val row = rows.optJSONArray(i) ?: continue
            val merged = JSONObject()
            for (j in 0 until row.length()) {
                val cell = row.optJSONObject(j) ?: continue
                val keys = cell.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    merged.put(key, cell.opt(key))
                }
            }

            val name = merged.text("Name")
            if (name.isBlank()) continue

            items.add(
                FoodItem(
                    name = name,
                    subtitle = merged.text("Name_subtitle"),
                    keywords = merged.text("Keywords"),
                    refrigerate = merged.readInfo(
                        "Refrigerate_Min", "Refrigerate_Max",
                        "Refrigerate_Metric", "Refrigerate_tips"
                    ),
                    dopRefrigerate = merged.readInfo(
                        "DOP_Refrigerate_Min", "DOP_Refrigerate_Max",
                        "DOP_Refrigerate_Metric", "DOP_Refrigerate_tips"
                    ),
                    afterOpeningRefrigerate = merged.readInfo(
                        "Refrigerate_After_Opening_Min", "Refrigerate_After_Opening_Max",
                        "Refrigerate_After_Opening_Metric", "Refrigerate_After_Opening_tips"
                    ),
                    freeze = merged.readInfo(
                        "Freeze_Min", "Freeze_Max",
                        "Freeze_Metric", "Freeze_Tips"
                    ),
                    dopFreeze = merged.readInfo(
                        "DOP_Freeze_Min", "DOP_Freeze_Max",
                        "DOP_Freeze_Metric", "DOP_Freeze_Tips"
                    ),
                    pantry = merged.readInfo(
                        "Pantry_Min", "Pantry_Max",
                        "Pantry_Metric", "Pantry_tips"
                    ),
                    dopPantry = merged.readInfo(
                        "DOP_Pantry_Min", "DOP_Pantry_Max",
                        "DOP_Pantry_Metric", "DOP_Pantry_tips"
                    )
                )
            )
        }

        return items.ifEmpty { null }
    }

    private fun resolve(item: FoodItem, storage: Storage): Resolved? {
        val candidates = when (storage) {
            Storage.FRIDGE -> listOf(
                Candidate("冷藏", item.refrigerate),
                Candidate("购买后冷藏", item.dopRefrigerate),
                Candidate("开封后冷藏", item.afterOpeningRefrigerate)
            )

            Storage.FREEZER -> listOf(
                Candidate("冷冻", item.freeze),
                Candidate("购买后冷冻", item.dopFreeze)
            )
        }.filter { it.info.hasAnyValue() }

        if (candidates.isEmpty()) return null

        // 同一食材可能有多个参考值（如“开封后冷藏”比“购买后冷藏”更短），取最保守的一个。
        val numeric: List<Pair<Candidate, IntRange>> = candidates.mapNotNull { candidate ->
            candidate.info.daysRange()?.let { range -> candidate to range }
        }
        if (numeric.isNotEmpty()) {
            val chosen = numeric.minWithOrNull(
                compareBy<Pair<Candidate, IntRange>> { it.second.first }
                    .thenBy { it.second.last }
            ) ?: return null
            return Resolved(chosen.first.label, chosen.first.info, chosen.second)
        }

        // 没有具体天数时，返回“请按包装日期为准”“不建议冷冻”等说明。
        val withMetric = candidates.firstOrNull { !it.info.metric.isNullOrBlank() }
        if (withMetric != null) {
            return Resolved(withMetric.label, withMetric.info, null)
        }
        val withTips = candidates.firstOrNull { !it.info.tips.isNullOrBlank() }
        return withTips?.let { Resolved(it.label, it.info, null) }
    }

    private fun buildResult(
        item: FoodItem,
        resolved: Resolved,
        dataset: Dataset
    ): ShelfLifeQueryResult {
        val sourceText = when (dataset.source) {
            "联网更新" -> "USDA FoodKeeper（联网获取）"
            "联网缓存" -> "USDA FoodKeeper（本地缓存）"
            "旧缓存" -> "USDA FoodKeeper（旧缓存）"
            else -> "USDA FoodKeeper（内置数据）"
        }
        val displayName = item.displayName()

        val range = resolved.daysRange
        if (range != null) {
            val minDays = range.first
            val expiry = expiryDate(minDays)
            val amount = formatAmount(resolved.info)
            val monthNote =
                if (resolved.info.metric.equals("Months", ignoreCase = true)) {
                    "（1个月按30天估算）"
                } else {
                    ""
                }
            val message =
                "✅ 已填入到期日 $expiry（${limitLength(displayName, 60)}，${resolved.label} $amount$monthNote，取较保守的 $minDays 天）\n" +
                    "来源：$sourceText · 仅供参考"
            return ShelfLifeQueryResult(expiry, message)
        }

        val metric = resolved.info.metric?.trim().orEmpty()
        val tips = resolved.info.tips?.trim().orEmpty()
        val detail = buildString {
            append(limitLength(displayName, 60))
            append("：")
            append(
                if (metric.isNotBlank()) {
                    metricMeaning(metric)
                } else {
                    "未提供具体天数"
                }
            )
            if (tips.isNotBlank()) {
                append("\n提示：")
                append(limitLength(tips, 120))
            }
        }
        val message = "⚠️ $detail\n" +
            "请手动填写保质期 · 来源：$sourceText"
        return ShelfLifeQueryResult(null, message)
    }

    private fun buildOtherStorageMessage(
        topMatches: List<Match>,
        storage: Storage,
        input: String,
        location: String
    ): String {
        val otherCandidates: List<Pair<String, (FoodItem) -> ShelfInfo>> =
            when (storage) {
                Storage.FRIDGE -> listOf(
                    "常温" to { item -> item.pantry },
                    "购买后常温" to { item -> item.dopPantry }
                )

                Storage.FREEZER -> listOf(
                    "冷藏" to { item -> item.refrigerate },
                    "购买后冷藏" to { item -> item.dopRefrigerate },
                    "开封后冷藏" to { item -> item.afterOpeningRefrigerate }
                )
            }

        for (match in topMatches) {
            for ((label, infoProvider) in otherCandidates) {
                val info = infoProvider(match.item)
                if (!info.hasAnyValue()) continue

                val range = info.daysRange()
                val detail = when {
                    range != null -> {
                        val approx = if (range.first == range.last) {
                            "约 ${range.first} 天"
                        } else {
                            "约 ${range.first}–${range.last} 天"
                        }
                        "${formatAmount(info)}（$approx）"
                    }

                    !info.metric.isNullOrBlank() && !info.tips.isNullOrBlank() -> {
                        "${metricMeaning(info.metric)}；提示：${limitLength(info.tips, 200)}"
                    }

                    !info.metric.isNullOrBlank() -> metricMeaning(info.metric)
                    else -> "提示：${limitLength(info.tips.orEmpty(), 200)}"
                }
                return "USDA FoodKeeper 未提供${location}的参考值。\n" +
                    "${limitLength(match.item.displayName(), 60)} · $label：$detail\n" +
                    "请手动填写保质期"
            }
        }

        return "USDA FoodKeeper 中没有“$input”在${location}的参考保质期，请手动填写"
    }

    private fun formatAmount(info: ShelfInfo): String {
        val metric = info.metric?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val unit = when (metric) {
            "days" -> "天"
            "weeks" -> "周"
            "months" -> "个月"
            "years" -> "年"
            else -> metric
        }
        val low = info.min?.takeIf { it > 0.0 }
        val high = info.max?.takeIf { it > 0.0 }
        return when {
            low != null && high != null && low != high -> "${formatNumber(low)}–${formatNumber(high)} $unit"
            low != null -> "${formatNumber(low)} $unit"
            high != null -> "${formatNumber(high)} $unit"
            else -> ""
        }
    }

    private fun formatNumber(value: Double): String {
        return if (value == floor(value)) {
            value.toInt().toString()
        } else {
            String.format(Locale.US, "%.1f", value)
        }
    }

    private fun metricMeaning(raw: String): String {
        val metric = raw.trim()
        return when {
            metric.equals("Package use-by date", ignoreCase = true) -> "请以包装上标注的保质期为准"
            metric.equals("Not Recommended", ignoreCase = true) -> "不建议在该位置存放"
            metric.equals("When Ripe", ignoreCase = true) -> "成熟后再存放"
            metric.equals("Indefinitely", ignoreCase = true) -> "可长期保存"
            else -> metric
        }
    }

    private fun expiryDate(days: Int): String {
        // 与 FoodDateUtils.kt 中 getRemainingDays() 的日期计算保持一致，统一使用 UTC 日期。
        val utc = TimeZone.getTimeZone("UTC")
        val calendar = Calendar.getInstance(utc)
        calendar.add(Calendar.DAY_OF_YEAR, days)
        val format = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA)
        format.timeZone = utc
        return format.format(calendar.time)
    }

    private fun limitLength(text: String, maxLength: Int): String {
        return if (text.length <= maxLength) text else text.take(maxLength) + "…"
    }

    private fun JSONObject.text(key: String): String {
        if (!has(key) || isNull(key)) return ""
        val value = opt(key)?.toString() ?: return ""
        return if (value == "null") "" else value.trim()
    }

    private fun JSONObject.number(key: String): Double? {
        if (!has(key) || isNull(key)) return null
        return when (val value = opt(key)) {
            is Number -> value.toDouble()
            is String -> value.toDoubleOrNull()
            else -> null
        }
    }

    private fun JSONObject.readInfo(
        minKey: String,
        maxKey: String,
        metricKey: String,
        tipsKey: String
    ): ShelfInfo {
        return ShelfInfo(
            min = number(minKey),
            max = number(maxKey),
            metric = text(metricKey).ifBlank { null },
            tips = text(tipsKey).ifBlank { null }
        )
    }

    private data class Dataset(
        val items: List<FoodItem>,
        val source: String
    )

    private data class FoodItem(
        val name: String,
        val subtitle: String,
        val keywords: String,
        val refrigerate: ShelfInfo,
        val dopRefrigerate: ShelfInfo,
        val afterOpeningRefrigerate: ShelfInfo,
        val freeze: ShelfInfo,
        val dopFreeze: ShelfInfo,
        val pantry: ShelfInfo,
        val dopPantry: ShelfInfo
    ) {
        fun displayName(): String =
            if (subtitle.isBlank()) name else "$name（$subtitle）"
    }

    private data class ShelfInfo(
        val min: Double?,
        val max: Double?,
        val metric: String?,
        val tips: String?
    ) {
        fun hasAnyValue(): Boolean =
            min != null || max != null || !metric.isNullOrBlank() || !tips.isNullOrBlank()

        fun daysRange(): IntRange? {
            val factor = when (metric?.trim()?.lowercase(Locale.ROOT)) {
                "days" -> 1.0
                "weeks" -> 7.0
                "months" -> 30.0
                "years" -> 365.0
                else -> return null
            }
            val lowValue = min?.takeIf { it > 0.0 } ?: max?.takeIf { it > 0.0 } ?: return null
            val highValue = max?.takeIf { it > 0.0 } ?: lowValue
            val low = floor(lowValue * factor).toInt().coerceAtLeast(1)
            val high = ceil(highValue * factor).toInt().coerceAtLeast(low)
            return low..high
        }
    }

    private data class Candidate(
        val label: String,
        val info: ShelfInfo
    )

    private data class Resolved(
        val label: String,
        val info: ShelfInfo,
        val daysRange: IntRange?
    )

    private data class Match(
        val item: FoodItem,
        val score: Int,
        val index: Int
    )

    private enum class Storage {
        FRIDGE,
        FREEZER
    }

    private companion object {
        const val TAG = "ShelfLife"
        const val ASSET_FILE_NAME = "foodkeeper.json"
        const val CACHE_FILE_NAME = "foodkeeper_cache.json"
        const val CACHE_MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000
        const val NETWORK_BUDGET_MS = 20_000L
        const val CONNECT_TIMEOUT_MS = 6_000
        const val READ_TIMEOUT_MS = 12_000
        const val USER_AGENT = "Mozilla/5.0 (Linux; Android 13) FoodFridge/1.0"

        // GitLab 上的 FoodKeeper 镜像通常可以直接访问；USDA 官网在部分网络环境下会返回 403，所以放在后面。
        val DATA_URLS = listOf(
            "https://gitlab.com/LibreFoodPantry/common-services/archive/FoodKeeper-API/-/raw/master/foodkeeper.json",
            "https://gitlab.com/api/v4/projects/13746322/repository/files/foodkeeper.json/raw?ref=master",
            "https://www.fsis.usda.gov/shared/data/EN/foodkeeper.json",
            "https://www.foodsafety.gov/sites/default/files/foodkeeper_data_url_en.json"
        )
    }
}

/**
 * 英文查找：严格按“单词”匹配，避免 tea 匹配到 steaks、honey 匹配到 honeydew。
 */
private object EnglishMatcher {

    private val nonWord = Regex("[^\\p{L}\\p{N}]+")

    fun tokenize(text: String): List<String> =
        text.lowercase(Locale.ROOT).split(nonWord).filter { it.isNotBlank() }

    private fun pluralMatch(word: String, token: String): Boolean {
        if (word == token) return true

        fun endsWithPlural(a: String, b: String): Boolean {
            if (a.endsWith("es") && a.length > 2 && a.substring(0, a.length - 2) == b) {
                return true
            }
            if (a.endsWith("s") && a.length > 1 && a.substring(0, a.length - 1) == b) {
                return true
            }
            return false
        }

        return endsWithPlural(word, token) || endsWithPlural(token, word)
    }

    fun score(
        name: String,
        subtitle: String,
        keywords: String,
        queryTokens: List<String>
    ): Int? {
        val nameWords = tokenize(name)
        val subtitleWords = tokenize(subtitle)
        val keywordWords = tokenize(keywords)
        val haystackWords = (nameWords + subtitleWords + keywordWords).toSet()

        if (!queryTokens.all { token ->
                haystackWords.any { word -> pluralMatch(word, token) }
            }
        ) {
            return null
        }

        val joined = queryTokens.joinToString(" ")
        val nameLower = name.lowercase(Locale.ROOT)
        val keywordsLower = keywords.lowercase(Locale.ROOT)
        val haystackLower =
            "$name $subtitle $keywords".lowercase(Locale.ROOT)

        return when {
            nameWords == queryTokens -> 0
            nameLower.startsWith(joined) -> 1
            joined in nameLower -> 2
            joined in keywordsLower -> 3
            joined in haystackLower -> 4
            else -> 5
        }
    }
}

/**
 * 中文食材名 -> FoodKeeper 中的英文名称/关键词。
 * 只覆盖常见食材；英文名称可以直接输入。
 */
private object FoodNameTranslator {

    private val aliases: Map<String, String> = mapOf(
        "鸡蛋" to "Eggs in shell",
        "生鸡蛋" to "Eggs in shell",
        "水煮蛋" to "Eggs hard boiled",
        "熟鸡蛋" to "Eggs hard boiled",
        "蛋清" to "Eggs raw whites",
        "蛋黄" to "Eggs raw whites",
        "牛奶" to "Milk",
        "鲜奶" to "Milk",
        "纯牛奶" to "Milk",
        "酸奶" to "Yogurt",
        "酸牛奶" to "Yogurt",
        "黄油" to "Butter",
        "芝士" to "Cheese",
        "奶酪" to "Cheese",
        "干酪" to "Cheese",
        "奶油" to "Cream",
        "酸奶油" to "Sour cream",
        "奶油奶酪" to "Cream cheese",
        "奶粉" to "Powdered milk",
        "炼乳" to "Milk canned condensed",
        "鸡肉" to "Chicken",
        "鸡胸肉" to "Chicken parts breast",
        "鸡胸" to "Chicken parts breast",
        "鸡腿" to "Chicken parts legs",
        "鸡翅" to "Chicken parts",
        "鸡" to "Chicken",
        "鸡块" to "Chicken nuggets",
        "鸡米花" to "Chicken nuggets",
        "火鸡" to "Turkey",
        "鸭肉" to "Duckling",
        "鸭" to "Duckling",
        "牛肉" to "Beef",
        "牛排" to "Beef steaks",
        "牛肉馅" to "Beef ground",
        "牛绞肉" to "Beef ground",
        "牛" to "Beef",
        "猪肉" to "Pork",
        "猪排" to "Pork chops",
        "猪肉馅" to "Pork ground",
        "猪绞肉" to "Pork ground",
        "猪" to "Pork",
        "羊肉" to "Lamb",
        "羊" to "Lamb",
        "火腿" to "Ham",
        "火腿肠" to "Sausage",
        "培根" to "Bacon",
        "香肠" to "Sausage",
        "腊肠" to "Sausage",
        "热狗" to "Hot dogs",
        "午餐肉" to "Luncheon meat",
        "鱼" to "Fish raw",
        "鱼肉" to "Fish raw",
        "三文鱼" to "Fatty fish",
        "金枪鱼" to "Tuna",
        "虾" to "Shrimp shellfish",
        "虾仁" to "Shrimp shellfish",
        "螃蟹" to "Crab meat",
        "蟹肉" to "Crab meat",
        "蟹腿" to "Crab legs",
        "扇贝" to "Scallops",
        "蛤蜊" to "Fresh clams, mussels, oysters",
        "鱿鱼" to "Squid",
        "龙虾" to "Fresh whole lobster",
        "面包" to "Commercial bread products",
        "吐司" to "Commercial bread products",
        "全麦面包" to "Whole wheat bread",
        "自制面包" to "Bread",
        "蛋糕" to "Commercial cakes and muffins",
        "芝士蛋糕" to "Cheesecake",
        "饼干" to "Crackers",
        "曲奇" to "Cookies",
        "披萨" to "Pizza",
        "米饭" to "Cooked rice",
        "剩饭" to "Cooked rice",
        "大米" to "Rice",
        "面条" to "Pasta",
        "意大利面" to "Pasta",
        "熟面条" to "Cooked pasta",
        "燕麦" to "Oats",
        "玉米" to "Corn on the cob",
        "土豆" to "Potatoes",
        "马铃薯" to "Potatoes",
        "红薯" to "Yams/sweet potatoes",
        "地瓜" to "Yams/sweet potatoes",
        "番茄" to "Tomatoes",
        "西红柿" to "Tomatoes",
        "黄瓜" to "Cucumbers",
        "胡萝卜" to "Carrots, parsnips",
        "白萝卜" to "Radishes",
        "萝卜" to "Radishes",
        "白菜" to "Cabbage",
        "卷心菜" to "Cabbage",
        "包菜" to "Cabbage",
        "生菜" to "Lettuce",
        "菠菜" to "Greens",
        "青菜" to "Greens",
        "蔬菜" to "Vegetables",
        "西兰花" to "Broccoli",
        "菜花" to "Cauliflower",
        "花椰菜" to "Cauliflower",
        "茄子" to "Eggplant",
        "青椒" to "Peppers",
        "辣椒" to "Peppers",
        "彩椒" to "Peppers",
        "西葫芦" to "Zucchini",
        "洋葱" to "Onions",
        "大蒜" to "Garlic",
        "蒜" to "Garlic",
        "姜" to "Ginger root",
        "生姜" to "Ginger root",
        "芹菜" to "Celery",
        "豆芽" to "Bean sprouts",
        "蘑菇" to "Mushrooms",
        "香菇" to "Mushrooms",
        "豆腐" to "Tofu",
        "豆浆" to "Soy milk",
        "豌豆" to "Peas",
        "青豆" to "Peas",
        "毛豆" to "Edamame",
        "南瓜" to "Pumpkins",
        "苹果" to "Apples",
        "香蕉" to "Bananas",
        "橙子" to "Citrus fruit",
        "橙" to "Citrus fruit",
        "橘子" to "Citrus fruit",
        "柑橘" to "Citrus fruit",
        "柠檬" to "Citrus fruit",
        "葡萄" to "Grapes",
        "草莓" to "Strawberries",
        "蓝莓" to "Blueberries",
        "树莓" to "Raspberries",
        "樱桃" to "Cherries",
        "车厘子" to "Cherries",
        "西瓜" to "Watermelon",
        "哈密瓜" to "Cantaloupe",
        "甜瓜" to "Honeydew",
        "菠萝" to "Pineapple",
        "火龙果" to "Pitaya",
        "猕猴桃" to "Kiwi fruit",
        "奇异果" to "Kiwi fruit",
        "桃子" to "Peaches",
        "桃" to "Peaches",
        "梨" to "Peaches",
        "李子" to "Peaches",
        "芒果" to "mango",
        "木瓜" to "Papaya",
        "牛油果" to "Avocados",
        "鳄梨" to "Avocados",
        "石榴" to "Pomegranate",
        "椰子" to "Coconuts",
        "水果" to "Fruits",
        "海鲜" to "Seafood",
        "肉类" to "Meats",
        "熟食" to "Leftovers",
        "坚果" to "Nuts",
        "果汁" to "Fruit Juice",
        "橙汁" to "Orange juice",
        "苹果汁" to "Apple juice",
        "可乐" to "Soda",
        "汽水" to "Soda",
        "茶" to "Tea",
        "咖啡" to "Coffee",
        "红酒" to "Red wine",
        "白葡萄酒" to "White wine",
        "番茄酱" to "Tomato sauce",
        "酱油" to "Soy sauce",
        "醋" to "Vinegar",
        "蛋黄酱" to "Mayonnaise",
        "沙拉酱" to "Salad dressing",
        "芥末" to "Mustard",
        "花生酱" to "Peanut butter",
        "果酱" to "Jams, jellies, and preserves",
        "蜂蜜" to "Honey",
        "蚝油" to "Oyster sauce",
        "辣酱" to "Hot sauce",
        "泡菜" to "Kimchi",
        "咸菜" to "Pickles",
        "榨菜" to "Pickles",
        "剩菜" to "Leftovers",
        "杏仁" to "Almonds",
        "核桃" to "Walnuts",
        "腰果" to "Cashews",
        "花生" to "Peanuts",
        "开心果" to "Pistachios",
        "松子" to "Pine nuts",
        "瓜子" to "Sunflower seeds",
        "南瓜子" to "Pumpkin seeds",
        "面粉" to "Flour",
        "全麦面粉" to "Whole wheat flour",
        "小米" to "Millet",
        "藜麦" to "Quinoa",
        "大麦" to "Barley",
        "红豆" to "Beans",
        "绿豆" to "Beans",
        "黑豆" to "Beans",
        "豆子" to "Beans",
        "扁豆" to "Lentils",
        "饮用水" to "Water"
    )

    // 多字名称包含匹配，例如“鸡胸肉”没查到精确名称时，可以退而匹配“鸡胸肉”中的“鸡胸”。
    private val hintKeys: List<String> =
        aliases.keys.filter { it.length >= 2 }.sortedByDescending { it.length }

    // 单字只对肉类/水产/蛋做保守回退，避免“奶茶”被“茶”误匹配。
    private val singleCharHints: Map<String, String> = mapOf(
        "鸡" to "Chicken",
        "牛" to "Beef",
        "猪" to "Pork",
        "羊" to "Lamb",
        "鸭" to "Duckling",
        "鱼" to "Fish raw",
        "虾" to "Shrimp shellfish",
        "蟹" to "Crab meat",
        "蛋" to "Eggs in shell"
    )

    fun toEnglish(input: String): String {
        val normalized = input.trim()

        aliases[normalized]?.let { return it }

        if (!normalized.containsHan()) {
            return when (normalized.lowercase(Locale.ROOT)) {
                "fish" -> "Fish raw"
                "bread" -> "Commercial bread products"
                else -> normalized
            }
        }

        // 允许用户输入“鸡 蛋”“牛 奶”这类中间带空格的中文名称。
        val compact = normalized.filterNot { it.isWhitespace() }
        aliases[compact]?.let { return it }

        hintKeys.firstOrNull { compact.contains(it) }?.let { return aliases.getValue(it) }

        singleCharHints.entries.firstOrNull { compact.contains(it.key) }
            ?.let { return it.value }

        return normalized
    }
}

private fun String.containsHan(): Boolean =
    any { it.code in 0x4E00..0x9FFF }
