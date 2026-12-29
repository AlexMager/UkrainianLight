package com.example.ukrainianlight.data.remote

import com.example.ukrainianlight.data.model.AddressAutocompleteSuggestion
import com.example.ukrainianlight.data.model.CityDirectory
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap

/**
 * Всеукраинский сервис автодополнения улиц и домов на базе OpenStreetMap Nominatim (`countrycodes=ua`).
 * Работает бесплатно и без API-ключей для всех областей и городов Украины (Львов, Харьков, Полтава, Одесса, Винница и др.),
 * где у регионального облэнерго нет открытого JSON-справочника улиц.
 */
class OsmAddressAutocompleteService(
    private val httpClient: OkHttpClient = HybridScheduleDataSource.defaultHttpClient()
) {

    private val lenientJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val cache = ConcurrentHashMap<String, List<AddressAutocompleteSuggestion>>()

    fun suggestAddresses(
        cityName: String,
        rawQuery: String,
        limit: Int = 8
    ): List<AddressAutocompleteSuggestion> {
        val cleanCity = cityName.trim()
        val cleanQuery = rawQuery.trim()
        if (cleanCity.isBlank() || cleanQuery.length < 2) return emptyList()

        val cityOpt = CityDirectory.resolveCity(cleanCity)
        val cityUk = cityOpt?.nameUk ?: cleanCity
        val cacheKey = "${cityUk.lowercase()}|${cleanQuery.lowercase()}"
        cache[cacheKey]?.let { return it }

        val fullSearchQuery = "$cleanQuery, $cityUk"
        val url = "https://nominatim.openstreetmap.org/search".toHttpUrlOrNull()
            ?.newBuilder()
            ?.addQueryParameter("format", "jsonv2")
            ?.addQueryParameter("countrycodes", "ua")
            ?.addQueryParameter("addressdetails", "1")
            ?.addQueryParameter("limit", "12")
            ?.addQueryParameter("accept-language", "uk,ru")
            ?.addQueryParameter("q", fullSearchQuery)
            ?.build()
            ?.toString()
            ?: return emptyList()

        val request = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/json")
            .header("User-Agent", OSM_USER_AGENT)
            .build()

        val body = runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                response.body.string()
            }
        }.getOrNull() ?: return emptyList()

        val suggestions = parseNominatimSuggestions(
            rawJson = body,
            expectedCityName = cleanCity,
            expectedCityUk = cityUk,
            userQuery = cleanQuery,
            limit = limit
        )
        if (suggestions.isNotEmpty()) {
            cache[cacheKey] = suggestions
        }
        return suggestions
    }

    internal fun parseNominatimSuggestions(
        rawJson: String,
        expectedCityName: String,
        expectedCityUk: String,
        userQuery: String,
        limit: Int = 8
    ): List<AddressAutocompleteSuggestion> {
        val arr = runCatching { lenientJson.parseToJsonElement(rawJson) }.getOrNull() as? JsonArray
            ?: return emptyList()

        val results = LinkedHashMap<String, AddressAutocompleteSuggestion>()
        val queryHasDigits = userQuery.any { it.isDigit() }
        val requestedHouseMatch = Regex("""(?:,\s*|\s+)(\d+[а-яіїєґa-z]*(?:/\d+[а-яіїєґa-z]*)?)\s*$""", RegexOption.IGNORE_CASE)
            .find(userQuery)
            ?.groupValues
            ?.getOrNull(1)

        val normExpectedRu = expectedCityName.trim().lowercase().replace("’", "'")
        val normExpectedUk = expectedCityUk.trim().lowercase().replace("’", "'")

        for (elem in arr) {
            val obj = elem as? JsonObject ?: continue
            val addr = obj["address"] as? JsonObject ?: continue

            val placeCity = listOf("city", "town", "village", "municipality", "hamlet")
                .firstNotNullOfOrNull { key -> (addr[key] as? JsonPrimitive)?.content?.trim() }
                .orEmpty()

            if (placeCity.isNotBlank()) {
                val normPlace = placeCity.lowercase().replace("’", "'")
                if (!normPlace.contains(normExpectedUk) &&
                    !normPlace.contains(normExpectedRu) &&
                    !normExpectedUk.contains(normPlace) &&
                    !normExpectedRu.contains(normPlace)
                ) {
                    continue
                }
            }

            val road = listOf("road", "pedestrian", "residential", "living_street", "footway", "square")
                .firstNotNullOfOrNull { key -> (addr[key] as? JsonPrimitive)?.content?.trim() }
                ?: (obj["name"] as? JsonPrimitive)?.content?.trim()?.takeIf {
                    val category = (obj["category"] as? JsonPrimitive)?.content.orEmpty()
                    category == "highway" || category == "place"
                }
                ?: continue

            if (road.isBlank()) continue

            val osmHouse = (addr["house_number"] as? JsonPrimitive)?.content?.trim()
            val effectiveHouse = when {
                !osmHouse.isNullOrBlank() -> osmHouse
                queryHasDigits && !requestedHouseMatch.isNullOrBlank() -> requestedHouseMatch
                else -> null
            }

            if (!effectiveHouse.isNullOrBlank()) {
                val formatted = "$road, $effectiveHouse"
                val key = formatted.lowercase()
                if (!results.containsKey(key)) {
                    results[key] = AddressAutocompleteSuggestion(
                        displayText = formatted,
                        insertText = formatted,
                        subtitle = "г. $expectedCityName",
                        isCompleteWithHouse = true,
                        matchedProvider = null
                    )
                }
            } else {
                val key = road.lowercase()
                if (!results.containsKey(key)) {
                    results[key] = AddressAutocompleteSuggestion(
                        displayText = road,
                        insertText = "$road, ",
                        subtitle = "г. $expectedCityName • выберите улицу и укажите дом",
                        isCompleteWithHouse = false,
                        matchedProvider = null
                    )
                }
            }

            if (results.size >= limit) break
        }

        return results.values.toList()
    }

    companion object {
        private const val OSM_USER_AGENT = "UkrainianLightAndroid/1.0 (Android Outage Schedule Clock)"
    }
}
