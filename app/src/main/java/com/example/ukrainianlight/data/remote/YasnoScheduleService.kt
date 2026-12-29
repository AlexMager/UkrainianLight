package com.example.ukrainianlight.data.remote

import com.example.ukrainianlight.data.model.AddressAutocompleteSuggestion
import com.example.ukrainianlight.data.model.CityDirectory
import com.example.ukrainianlight.data.model.DtekRegion
import com.example.ukrainianlight.data.model.PowerProvider
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap

/**
 * Клиент официального публичного API графиков и адресного справочника (YASNO / ДТЭК / ЦЭК):
 * `https://app.yasno.ua/api/blackout-service/public/shutdowns/...`
 *
 * Решает сразу две критические задачи:
 * 1) Загружает **полный суточный график 00:00–24:00** (`0..1440` минут, включая все уже прошедшие утренние и дневные
 *    отключения текущих суток) без блокировок Imperva/Cloudflare WAF.
 * 2) Автоматически определяет точную очередь/группу по введённому городу, улице и номеру дома
 *    (включая обновлённую 18-групповую сетку ДТЭК Днепр `1.1 .. 18.1`, например `Василя Барки 31 -> 17.1`,
 *    и сетку ЦЭК `Марганцевская 13 -> 1.1`).
 */
class YasnoScheduleService(
    private val httpClient: OkHttpClient = HybridScheduleDataSource.defaultHttpClient()
) {

    data class RegionDsoTarget(
        val regionId: Int,
        val dsoId: Int,
        val hasCities: Boolean
    )

    data class ParsedStreetAndHouse(
        val streetRaw: String,
        val houseNumber: String,
        val searchStems: List<String>
    )

    private data class IdValueEntry(val id: Int, val value: String)

    private val lenientJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private data class CachedPayload(val json: String, val timestampMs: Long)

    private val citiesCache = ConcurrentHashMap<String, List<IdValueEntry>>()
    private val resolvedQueueCache = ConcurrentHashMap<String, String>()
    private val plannedOutagesCache = ConcurrentHashMap<String, CachedPayload>()

    fun resolveTarget(provider: PowerProvider, cityName: String): RegionDsoTarget? {
        val cityOption = CityDirectory.resolveCity(cityName)
        val oblastEntry = if (cityOption == null) CityDirectory.resolveOblastByText(cityName) else null
        return when (provider) {
            PowerProvider.CEK -> {
                val allowedProviders = cityOption?.providers ?: oblastEntry?.providers
                if (allowedProviders != null && PowerProvider.CEK !in allowedProviders) null
                else RegionDsoTarget(regionId = 3, dsoId = 303, hasCities = true)
            }
            PowerProvider.DTEK -> {
                val allowedProviders = cityOption?.providers ?: oblastEntry?.providers
                if (allowedProviders != null && PowerProvider.DTEK !in allowedProviders) {
                    null
                } else {
                    when (cityOption?.dtekRegion ?: oblastEntry?.dtekRegion ?: DtekRegion.DNIPRO) {
                        DtekRegion.DNIPRO -> RegionDsoTarget(regionId = 3, dsoId = 301, hasCities = true)
                        DtekRegion.KYIV_CITY -> RegionDsoTarget(regionId = 25, dsoId = 902, hasCities = false)
                        DtekRegion.KYIV_REGION,
                        DtekRegion.ODESA,
                        DtekRegion.DONETSK -> null
                    }
                }
            }
            else -> null
        }
    }

    fun fetchPlannedOutagesJson(target: RegionDsoTarget, allowShortCache: Boolean = false): String? {
        val cacheKey = "${target.regionId}_${target.dsoId}"
        val now = System.currentTimeMillis()
        if (allowShortCache) {
            plannedOutagesCache[cacheKey]?.let { cached ->
                if (now - cached.timestampMs <= 60_000L) {
                    return cached.json
                }
            }
        }
        val url = "$BASE_URL/regions/${target.regionId}/dsos/${target.dsoId}/planned-outages"
        val fresh = executeGet(url)
        if (!fresh.isNullOrBlank()) {
            plannedOutagesCache[cacheKey] = CachedPayload(fresh, now)
        }
        return fresh
    }

    /**
     * Проверяет, обслуживается ли указанный город данным оператором:
     * - Для всех городов/областей из всеукраинского справочника [CityDirectory] мгновенно возвращает точное соответствие облэнерго;
     * - Для произвольных сёл/посёлков без указания области дополнительно проверяет живую базу адресов ДТЭК (dsoId=301) и ЦЭК (dsoId=303).
     */
    fun isCityServedByProvider(provider: PowerProvider, cityName: String): Boolean {
        val clean = cityName.trim()
        if (clean.isEmpty()) return false
        val directoryProviders = CityDirectory.providersForCity(clean)
        if (directoryProviders.isNotEmpty()) {
            return provider in directoryProviders
        }
        return when (provider) {
            PowerProvider.CEK -> {
                runCatching {
                    findCityId(RegionDsoTarget(regionId = 3, dsoId = 303, hasCities = true), clean) != null
                }.getOrDefault(false)
            }
            PowerProvider.DTEK -> {
                runCatching {
                    findCityId(RegionDsoTarget(regionId = 3, dsoId = 301, hasCities = true), clean) != null
                }.getOrDefault(false)
            }
            else -> false
        }
    }

    fun fetchLiveQueuesForCityProvider(
        provider: PowerProvider,
        cityName: String
    ): List<String>? {
        if (!isCityServedByProvider(provider, cityName)) return emptyList()
        val target = resolveTarget(provider, cityName) ?: return null
        val json = fetchPlannedOutagesJson(target, allowShortCache = true) ?: return null
        val queues = ProviderScheduleParsers.extractAvailableQueuesFromJson(json)
        return queues.takeIf { it.isNotEmpty() }
    }

    /**
     * Живое автодополнение улицы и номера дома напрямую из официальных справочников ДТЭК и ЦЭК:
     * 1) Пока пользователь вводит название улицы (даже по-русски, например «Василя», «Марганц», «Крещат») —
     *    возвращает список улиц оператора;
     * 2) После выбора улицы («вул. Марганцівська, ») или начала ввода номера дома («вул. Марганцівська, 1») —
     *    возвращает реальные номера домов по этой улице из базы оператора.
     */
    fun suggestAddresses(
        cityName: String,
        rawQuery: String,
        candidateProviders: List<PowerProvider>,
        limit: Int = 8
    ): List<AddressAutocompleteSuggestion> {
        val trimmed = rawQuery.trimStart()
        if (cityName.isBlank() || trimmed.length < 2) return emptyList()

        val activeTargets = candidateProviders
            .distinct()
            .filter { it == PowerProvider.DTEK || it == PowerProvider.CEK }
            .mapNotNull { provider ->
                if (!isCityServedByProvider(provider, cityName)) return@mapNotNull null
                val target = resolveTarget(provider, cityName) ?: return@mapNotNull null
                val cityId = if (target.hasCities) {
                    findCityId(target, cityName) ?: return@mapNotNull null
                } else {
                    null
                }
                Triple(provider, target, cityId)
            }

        if (activeTargets.isEmpty()) return emptyList()

        val (streetInput, housePrefix, isHousePhase) = splitAddressQueryForAutocomplete(rawQuery)
        if (streetInput.length < 2) return emptyList()

        if (!isHousePhase) {
            // Фаза 1: подсказки названий улиц
            val stems = extractStreetSearchStems(streetInput)
            if (stems.isEmpty()) return emptyList()

            data class StreetAgg(
                val displayStreet: String,
                val providers: MutableSet<PowerProvider>
            )
            val aggregated = LinkedHashMap<String, StreetAgg>()

            for ((provider, target, cityId) in activeTargets) {
                val foundForProvider = queryStreetsForTarget(target, cityId, stems)
                for (entry in foundForProvider) {
                    val normKey = entry.value.trim().lowercase().replace("’", "'")
                    val existing = aggregated[normKey]
                    if (existing == null) {
                        aggregated[normKey] = StreetAgg(entry.value.trim(), linkedSetOf(provider))
                    } else {
                        existing.providers.add(provider)
                    }
                }
            }

            return aggregated.values
                .sortedWith(
                    compareByDescending<StreetAgg> { !it.displayStreet.startsWith("ріг ", ignoreCase = true) }
                        .thenBy { it.displayStreet.length }
                )
                .take(limit)
                .map { agg ->
                    val provLabel = agg.providers.joinToString(" / ") { it.shortLabel }
                    val singleProv = agg.providers.singleOrNull()
                    AddressAutocompleteSuggestion(
                        displayText = agg.displayStreet,
                        insertText = "${agg.displayStreet}, ",
                        subtitle = "$provLabel • выберите улицу, затем номер дома",
                        isCompleteWithHouse = false,
                        matchedProvider = singleProv
                    )
                }
        } else {
            // Фаза 2: подсказки реальных номеров домов по выбранной улице
            val stems = extractStreetSearchStems(streetInput)
            if (stems.isEmpty()) return emptyList()
            val syntheticParsed = ParsedStreetAndHouse(
                streetRaw = streetInput,
                houseNumber = housePrefix.ifBlank { "1" },
                searchStems = stems
            )

            data class HouseAgg(
                val fullDisplay: String,
                val houseValue: String,
                val providers: MutableSet<PowerProvider>
            )
            val houseMap = LinkedHashMap<String, HouseAgg>()
            val digitsQuery = Regex("""^\d+""").find(housePrefix)?.value ?: housePrefix

            for ((provider, target, cityId) in activeTargets) {
                val streetEntry = findBestMatchingStreet(target, cityId, syntheticParsed) ?: continue
                val houses = queryHousesForStreet(target, cityId, streetEntry.id, digitsQuery)
                for (house in houses) {
                    if (housePrefix.isNotBlank()) {
                        val normHouse = normalizeHouseToken(house.value)
                        val normPref = normalizeHouseToken(housePrefix)
                        if (!normHouse.startsWith(normPref)) continue
                    }
                    val formatted = "${streetEntry.value.trim()}, ${house.value.trim()}"
                    val key = "${streetEntry.value.trim().lowercase()}|${normalizeHouseToken(house.value)}"
                    val existing = houseMap[key]
                    if (existing == null) {
                        houseMap[key] = HouseAgg(formatted, house.value.trim(), linkedSetOf(provider))
                    } else {
                        existing.providers.add(provider)
                    }
                }
            }

            return houseMap.values
                .sortedWith(
                    compareBy<HouseAgg> {
                        if (housePrefix.isNotBlank() &&
                            normalizeHouseToken(it.houseValue) == normalizeHouseToken(housePrefix)
                        ) 0 else 1
                    }.thenBy {
                        Regex("""^\d+""").find(it.houseValue)?.value?.toIntOrNull() ?: Int.MAX_VALUE
                    }.thenBy { it.houseValue.lowercase() }
                )
                .take(limit)
                .map { agg ->
                    val provLabel = agg.providers.joinToString(" / ") { it.shortLabel }
                    val singleProv = agg.providers.singleOrNull()
                    AddressAutocompleteSuggestion(
                        displayText = agg.fullDisplay,
                        insertText = agg.fullDisplay,
                        subtitle = "$provLabel • выбрать дом для автоопределения черги",
                        isCompleteWithHouse = true,
                        matchedProvider = singleProv
                    )
                }
        }
    }

    private fun queryStreetsForTarget(
        target: RegionDsoTarget,
        cityId: Int?,
        stems: List<String>
    ): List<IdValueEntry> {
        val found = LinkedHashMap<Int, IdValueEntry>()
        for (stem in stems) {
            for (variant in generateUkrainianQueryVariants(stem)) {
                val url = "$BASE_URL/addresses/v2/streets".toHttpUrlOrNull()
                    ?.newBuilder()
                    ?.addQueryParameter("regionId", target.regionId.toString())
                    ?.apply {
                        if (cityId != null) addQueryParameter("cityId", cityId.toString())
                    }
                    ?.addQueryParameter("dsoId", target.dsoId.toString())
                    ?.addQueryParameter("query", variant)
                    ?.build()
                    ?.toString()
                    ?: continue

                val response = executeGet(url) ?: continue
                for (entry in parseIdValueList(response)) {
                    found[entry.id] = entry
                }
                if (found.isNotEmpty()) break
            }
            if (found.isNotEmpty()) break
        }
        return found.values.toList()
    }

    private fun queryHousesForStreet(
        target: RegionDsoTarget,
        cityId: Int?,
        streetId: Int,
        digitsQuery: String
    ): List<IdValueEntry> {
        val queriesToTry = if (digitsQuery.isNotBlank()) {
            listOf(digitsQuery)
        } else {
            listOf("", "1", "2")
        }
        val collected = LinkedHashMap<Int, IdValueEntry>()
        for (q in queriesToTry) {
            val url = "$BASE_URL/addresses/v2/houses".toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("regionId", target.regionId.toString())
                ?.apply {
                    if (cityId != null) addQueryParameter("cityId", cityId.toString())
                }
                ?.addQueryParameter("streetId", streetId.toString())
                ?.addQueryParameter("dsoId", target.dsoId.toString())
                ?.addQueryParameter("query", q)
                ?.build()
                ?.toString()
                ?: continue
            val body = executeGet(url) ?: continue
            val parsed = parseIdValueList(body)
            for (item in parsed) {
                collected[item.id] = item
            }
            if (q.isEmpty() && collected.isNotEmpty()) break
        }
        return collected.values.toList()
    }

    /**
     * Определяет точную очередь/группу отключения (`"17.1"`, `"1.1"` и т.д.) по городу, улице и номеру дома.
     * Возвращает `null`, если адрес не указан или точное совпадение дома не найдено.
     */
    fun resolveQueueForAddress(
        cityName: String,
        rawAddress: String,
        provider: PowerProvider
    ): String? {
        val parsed = parseStreetAndHouse(rawAddress) ?: return null
        val target = resolveTarget(provider, cityName) ?: return null

        val cacheKey = "${provider.name}|${cityName.trim().lowercase()}|${parsed.streetRaw.lowercase()}|${normalizeHouseToken(parsed.houseNumber)}"
        resolvedQueueCache[cacheKey]?.let { return it }

        return runCatching {
            val cityId: Int? = if (target.hasCities) {
                findCityId(target, cityName) ?: return null
            } else {
                null
            }

            val streetEntry = findBestMatchingStreet(target, cityId, parsed) ?: return null
            val houseEntry = findExactMatchingHouse(target, cityId, streetEntry.id, parsed.houseNumber) ?: return null

            val groupUrl = "$BASE_URL/addresses/v2/group".toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("regionId", target.regionId.toString())
                ?.apply {
                    if (cityId != null) addQueryParameter("cityId", cityId.toString())
                }
                ?.addQueryParameter("streetId", streetEntry.id.toString())
                ?.addQueryParameter("houseId", houseEntry.id.toString())
                ?.addQueryParameter("dsoId", target.dsoId.toString())
                ?.build()
                ?.toString()
                ?: return null

            val groupJson = executeGet(groupUrl) ?: return null
            val obj = lenientJson.parseToJsonElement(groupJson) as? JsonObject ?: return null
            val group = (obj["group"] as? JsonPrimitive)?.content?.toIntOrNull() ?: return null
            val subgroup = (obj["subgroup"] as? JsonPrimitive)?.content?.toIntOrNull() ?: 1
            val resolved = "$group.$subgroup"
            resolvedQueueCache[cacheKey] = resolved
            resolved
        }.getOrNull()
    }

    private fun findCityId(target: RegionDsoTarget, cityName: String): Int? {
        val cacheKey = "${target.regionId}_${target.dsoId}"
        val cities = citiesCache.getOrPut(cacheKey) {
            val url = "$BASE_URL/addresses/v2/cities?regionId=${target.regionId}&dsoId=${target.dsoId}"
            val body = executeGet(url) ?: return null
            parseIdValueList(body)
        }
        if (cities.isEmpty()) return null

        val cityOption = CityDirectory.resolveCity(cityName)
        val targetUk = (cityOption?.nameUk ?: cityName).trim().lowercase()
        val targetRu = (cityOption?.displayName ?: cityName).trim().lowercase()

        fun stripCityPrefix(raw: String): String {
            return raw.lowercase()
                .replace("’", "'")
                .replace(Regex("""^(?:м\.|місто|г\.|смт\.?|с-ще|с\.|сел\.?)\s*"""), "")
                .trim()
        }

        val normUk = targetUk.replace("’", "'")
        val normRu = targetRu.replace("’", "'")

        // 1. Точное совпадение названия города ("м. Дніпро" / "Дніпро")
        cities.firstOrNull { entry ->
            val clean = stripCityPrefix(entry.value)
            val isCity = entry.value.trim().startsWith("м.", ignoreCase = true) ||
                !entry.value.trim().startsWith("с.", ignoreCase = true)
            isCity && (clean == normUk || clean == normRu)
        }?.let { return it.id }

        // 2. Любое точное совпадение без префикса
        return cities.firstOrNull { entry ->
            val clean = stripCityPrefix(entry.value)
            clean == normUk || clean == normRu
        }?.id
    }

    private fun findBestMatchingStreet(
        target: RegionDsoTarget,
        cityId: Int?,
        parsed: ParsedStreetAndHouse
    ): IdValueEntry? {
        val candidatesById = LinkedHashMap<Int, IdValueEntry>()

        // Пробуем поисковые основы от наиболее длинной и специфичной
        for (stem in parsed.searchStems) {
            for (variant in generateUkrainianQueryVariants(stem)) {
                val url = "$BASE_URL/addresses/v2/streets".toHttpUrlOrNull()
                    ?.newBuilder()
                    ?.addQueryParameter("regionId", target.regionId.toString())
                    ?.apply {
                        if (cityId != null) addQueryParameter("cityId", cityId.toString())
                    }
                    ?.addQueryParameter("dsoId", target.dsoId.toString())
                    ?.addQueryParameter("query", variant)
                    ?.build()
                    ?.toString()
                    ?: continue

                val response = executeGet(url) ?: continue
                for (entry in parseIdValueList(response)) {
                    candidatesById[entry.id] = entry
                }
                if (candidatesById.isNotEmpty()) break
            }
            if (candidatesById.size in 1..5) break
        }

        if (candidatesById.isEmpty()) return null
        if (candidatesById.size == 1) return candidatesById.values.first()

        val lowerRaw = parsed.streetRaw.lowercase()
        val wantsAvenue = lowerRaw.contains("просп") || Regex("""\bпр\.?\b""").containsMatchIn(lowerRaw)
        val wantsLane = lowerRaw.contains("пров") || lowerRaw.contains("переул") || Regex("""\bпер\.?\b""").containsMatchIn(lowerRaw)

        return candidatesById.values.maxByOrNull { candidate ->
            val candLower = candidate.value.lowercase().replace("’", "'")
            var score = 0
            for (stem in parsed.searchStems) {
                val variants = generateUkrainianQueryVariants(stem)
                if (variants.any { v -> candLower.contains(v.lowercase()) }) {
                    score += 10
                }
            }
            // Не перекрёсток ("ріг вул. ..."), если пользователь явно не искал угол
            if (!candLower.startsWith("ріг ")) score += 4
            if (wantsAvenue && candLower.contains("просп")) score += 5
            if (wantsLane && candLower.contains("пров")) score += 5
            if (!wantsAvenue && !wantsLane && candLower.startsWith("вул")) score += 3
            score
        }
    }

    private fun findExactMatchingHouse(
        target: RegionDsoTarget,
        cityId: Int?,
        streetId: Int,
        houseNumber: String
    ): IdValueEntry? {
        val leadingDigits = Regex("""^\d+""").find(houseNumber.trim())?.value ?: houseNumber.trim()
        val url = "$BASE_URL/addresses/v2/houses".toHttpUrlOrNull()
            ?.newBuilder()
            ?.addQueryParameter("regionId", target.regionId.toString())
            ?.apply {
                if (cityId != null) addQueryParameter("cityId", cityId.toString())
            }
            ?.addQueryParameter("streetId", streetId.toString())
            ?.addQueryParameter("dsoId", target.dsoId.toString())
            ?.addQueryParameter("query", leadingDigits)
            ?.build()
            ?.toString()
            ?: return null

        val body = executeGet(url) ?: return null
        val houses = parseIdValueList(body)
        val targetNorm = normalizeHouseToken(houseNumber)

        return houses.firstOrNull { normalizeHouseToken(it.value) == targetNorm }
    }

    private fun parseIdValueList(rawJson: String): List<IdValueEntry> {
        val arr = runCatching { lenientJson.parseToJsonElement(rawJson) }.getOrNull() as? JsonArray
            ?: return emptyList()
        return arr.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val id = (obj["id"] as? JsonPrimitive)?.content?.toIntOrNull() ?: return@mapNotNull null
            val value = (obj["value"] as? JsonPrimitive)?.content?.trim() ?: return@mapNotNull null
            IdValueEntry(id = id, value = value)
        }
    }

    private fun executeGet(url: String): String? {
        val request = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val text = response.body.string()
            return text.takeIf { it.isNotBlank() }
        }
    }

    companion object {
        private const val BASE_URL = "https://app.yasno.ua/api/blackout-service/public/shutdowns"
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36"

        private val streetStopWords = setOf(
            "вул", "вулиця", "улица", "ул",
            "просп", "проспект", "пр",
            "пров", "провулок", "переулок", "пер",
            "бульв", "бульвар", "б-р", "бул",
            "пл", "площа", "площадь",
            "наб", "набережна", "набережная",
            "шосе", "шоссе",
            "дом", "буд", "будинок", "д"
        )

        private val ruToUkRootReplacements = mapOf(
            "крещат" to "хрещат",
            "рабоч" to "робоч",
            "побед" to "перемог",
            "независимост" to "незалежност",
            "героев" to "героїв",
            "строител" to "будівельник",
            "железнодорож" to "залізнич",
            "звездн" to "зорян",
            "южн" to "південн",
            "северн" to "північн",
            "восточн" to "східн",
            "западн" to "західн"
        )

        /**
         * Разбирает строку адреса вида `"Василя барки 31"`, `"улица Марганцевская дом 13"`,
         * `"пр. Яворницкого, 50А, кв. 10"` на название улицы, номер дома и поисковые основы.
         */
        fun parseStreetAndHouse(rawAddress: String): ParsedStreetAndHouse? {
            // Отбрасываем квартиру / офис в конце, если пользователь их указал
            val withoutApt = rawAddress.trim()
                .replace(Regex("""[,\s]+(?:кв|квартира|оф|офіс|офис)\.?[\s№#-]*\d+[а-яіїєґa-z]*\s*$""", RegexOption.IGNORE_CASE), "")
                .trim()
            if (withoutApt.isBlank()) return null

            val houseMatch = Regex(
                """(?:[,\s]+(?:буд\.?|будинок|дом|д\.?|№)\s*|[,\s]+)(\d+\s*[а-яіїєґa-z]?(?:\s*/\s*\d+[а-яіїєґa-z]?)?)\s*$""",
                RegexOption.IGNORE_CASE
            ).find(withoutApt) ?: return null

            val houseNumber = houseMatch.groupValues[1].replace(" ", "")
            val streetPart = withoutApt.substring(0, houseMatch.range.first).trim().trim(',', '.')
            if (streetPart.isBlank()) return null

            val tokens = streetPart
                .split(Regex("""[\s,.;:"]+"""))
                .map { it.trim().lowercase().replace("’", "'") }
                .filter { it.length >= 3 && it !in streetStopWords }

            if (tokens.isEmpty()) return null

            val stems = tokens
                .map { buildInvariantStem(it) }
                .filter { it.length >= 3 }
                .distinct()
                .sortedByDescending { it.length }

            if (stems.isEmpty()) return null

            return ParsedStreetAndHouse(
                streetRaw = streetPart,
                houseNumber = houseNumber,
                searchStems = stems
            )
        }

        /**
         * Разделяет текущий ввод в поле «3. Адрес» на фазу поиска улицы и фазу выбора номера дома.
         * Возвращает Triple(streetPart, housePrefix, isHousePhase).
         */
        internal fun splitAddressQueryForAutocomplete(rawInput: String): Triple<String, String, Boolean> {
            val clean = rawInput.trimStart()
            if (clean.isBlank()) return Triple("", "", false)

            // Если уже стоит запятая после улицы ("вул. Марганцівська, " или "вул. Марганцівська, 13")
            val commaIdx = clean.indexOf(',')
            if (commaIdx >= 2) {
                val street = clean.substring(0, commaIdx).trim()
                val afterComma = clean.substring(commaIdx + 1)
                    .trim()
                    .replace(Regex("""^(?:буд\.?|будинок|дом|д\.?|№)\s*""", RegexOption.IGNORE_CASE), "")
                    .trim()
                return Triple(street, afterComma, true)
            }

            // Если пользователь ввёл улицу и через пробел номер дома ("Василя Барки 31" или "Марганцевская дом 1")
            val houseAtEnd = Regex(
                """^(.*?)(?:\s+(?:буд\.?|будинок|дом|д\.?|№)\s*|\s+)(\d+[а-яіїєґa-z]*(?:/\d+[а-яіїєґa-z]*)?)\s*$""",
                RegexOption.IGNORE_CASE
            ).find(clean)
            if (houseAtEnd != null) {
                val street = houseAtEnd.groupValues[1].trim()
                val house = houseAtEnd.groupValues[2].trim()
                if (street.length >= 2) {
                    return Triple(street, house, true)
                }
            }

            return Triple(clean.trim(), "", false)
        }

        internal fun extractStreetSearchStems(streetInput: String): List<String> {
            val tokens = streetInput
                .split(Regex("""[\s,.;:"]+"""))
                .map { it.trim().lowercase().replace("’", "'") }
                .filter { it.length >= 2 && it !in streetStopWords }

            return tokens
                .map { if (it.length >= 4) buildInvariantStem(it) else it }
                .filter { it.length >= 2 }
                .distinct()
                .sortedByDescending { it.length }
        }

        private fun buildInvariantStem(word: String): String {
            var w = word
            for ((ruRoot, ukRoot) in ruToUkRootReplacements) {
                if (w.startsWith(ruRoot)) {
                    w = ukRoot + w.removePrefix(ruRoot)
                    break
                }
            }
            val endings = listOf(
                "цкого", "цького", "ского", "ського",
                "ская", "ська", "ской", "ській",
                "ого", "ому", "ая", "яя", "ий", "ій", "ый", "ої"
            )
            for (ending in endings) {
                if (w.endsWith(ending) && w.length - ending.length >= 4) {
                    return w.dropLast(ending.length)
                }
            }
            return w
        }

        internal fun generateUkrainianQueryVariants(stem: String): List<String> {
            val variants = LinkedHashSet<String>()
            variants.add(stem)
            // Русские "и" / "е" / "ъ" часто соответствуют украинским "і" / "и" / "є" / "'"
            variants.add(stem.replace('и', 'і'))
            variants.add(stem.replace('ы', 'и'))
            variants.add(stem.replace('е', 'є'))
            variants.add(stem.replace('и', 'і').replace('е', 'є'))
            if (stem.length >= 6) {
                val shortPrefix = stem.take(5)
                variants.add(shortPrefix)
                variants.add(shortPrefix.replace('и', 'і'))
            }
            return variants.toList()
        }

        internal fun normalizeHouseToken(raw: String): String {
            return raw.trim()
                .lowercase()
                .replace(" ", "")
                .replace("-", "")
                .replace('a', 'а')
                .replace('b', 'б')
                .replace('v', 'в')
                .replace('g', 'г')
                .replace('d', 'д')
        }
    }
}
