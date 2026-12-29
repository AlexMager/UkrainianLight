package com.example.ukrainianlight.data.remote

import com.example.ukrainianlight.data.model.AddressAutocompleteSuggestion
import com.example.ukrainianlight.data.model.AddressProviderQueueMatch
import com.example.ukrainianlight.data.model.CityDirectory
import com.example.ukrainianlight.data.model.CityQueuesDiscovery
import com.example.ukrainianlight.data.model.DailyOutageSchedule
import com.example.ukrainianlight.data.model.PowerProvider
import com.example.ukrainianlight.data.model.ScheduleProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

sealed interface HybridFetchResult {
    data class Success(
        val schedule: DailyOutageSchedule,
        val nextDaySchedule: DailyOutageSchedule? = null,
        val resolvedQueue: String? = null,
        val resolvedProvider: PowerProvider? = null
    ) : HybridFetchResult

    data class Failure(val errorMessage: String) : HybridFetchResult
}

private data class ParsedTodayAndNextDay(
    val today: DailyOutageSchedule,
    val nextDay: DailyOutageSchedule?
)

/**
 * Гибридный сетевой клиент получения полных суточных графиков отключений (00:00–24:00, п. 3.2 ТЗ)
 * с поддержкой общего всеукраинского справочника облэнерго по всем областям Украины:
 * - При выборе города определяет обслуживающие его облэнерго (ДТЭК, ЦЭК или региональное облэнерго области)
 *   и проверяет актуальный список очередей по сети.
 * - Автоматически определяет поставщика и точную очередь по адресу (улица + дом), где доступен адресный API.
 * - Уровень 1 (JSON API): публичный JSON API `planned-outages` / JSON-эндпоинты операторов.
 * - Уровень 2 (HTML-парсер): официальные страницы ГПВ всех региональных облэнерго, ЦЭК и ДТЭК.
 */
class HybridScheduleDataSource(
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val yasnoService: YasnoScheduleService = YasnoScheduleService(httpClient),
    private val osmAutocompleteService: OsmAddressAutocompleteService = OsmAddressAutocompleteService(httpClient)
) {

    private val cityDiscoveryCache = ConcurrentHashMap<String, CityQueuesDiscovery>()

    /**
     * Определяет доступных в выбранном городе операторов (из общего справочника облэнерго по областям
     * или путём проверки живой базы населённых пунктов) и загружает актуальные очереди каждого оператора.
     */
    suspend fun discoverCityQueues(city: String): CityQueuesDiscovery = withContext(Dispatchers.IO) {
        val cleanCity = city.trim()
        val resolvedOpt = CityDirectory.resolveCity(cleanCity)
        val canonicalCity = resolvedOpt?.displayName ?: cleanCity
        val cacheKey = canonicalCity.lowercase()

        cityDiscoveryCache[cacheKey]?.let { cached ->
            if (cached.isLiveFromNetwork) return@withContext cached
        }

        val directoryProviders = CityDirectory.providersForCity(canonicalCity)

        coroutineScope {
            if (directoryProviders.isNotEmpty()) {
                val probeResults = directoryProviders.map { provider ->
                    async { provider to probeProviderQueuesForCity(provider, canonicalCity, forceServed = true) }
                }.awaitAll()

                var anyLive = false
                val queuesMap = LinkedHashMap<PowerProvider, List<String>>()
                for ((provider, probe) in probeResults) {
                    val (_, liveQueues) = probe
                    if (!liveQueues.isNullOrEmpty()) {
                        anyLive = true
                        queuesMap[provider] = liveQueues
                    } else {
                        queuesMap[provider] = PowerProvider.queuesForCityFallback(provider, canonicalCity)
                    }
                }

                CityQueuesDiscovery(
                    city = canonicalCity,
                    availableProviders = directoryProviders,
                    queuesByProvider = queuesMap,
                    isLiveFromNetwork = anyLive
                ).also { discovery ->
                    if (discovery.isLiveFromNetwork) {
                        cityDiscoveryCache[cacheKey] = discovery
                    }
                }
            } else {
                // Произвольный населённый пункт не из списка крупных городов:
                // 1) проверяем живую адресную базу ДТЭК и ЦЭК;
                // 2) если посёлок относится к другой области — открываем выбор из полного справочника облэнерго Украины.
                val dtekDeferred = async { probeProviderQueuesForCity(PowerProvider.DTEK, canonicalCity, forceServed = false) }
                val cekDeferred = async { probeProviderQueuesForCity(PowerProvider.CEK, canonicalCity, forceServed = false) }

                val (dtekServed, dtekLiveQueues) = dtekDeferred.await()
                val (cekServed, cekLiveQueues) = cekDeferred.await()

                val matchedLiveProviders = buildList {
                    if (dtekServed) add(PowerProvider.DTEK)
                    if (cekServed) add(PowerProvider.CEK)
                }

                if (matchedLiveProviders.isNotEmpty()) {
                    var anyLive = false
                    val queuesMap = LinkedHashMap<PowerProvider, List<String>>()
                    for (provider in matchedLiveProviders) {
                        val live = if (provider == PowerProvider.DTEK) dtekLiveQueues else cekLiveQueues
                        if (!live.isNullOrEmpty()) {
                            anyLive = true
                            queuesMap[provider] = live
                        } else {
                            queuesMap[provider] = PowerProvider.queuesForCityFallback(provider, canonicalCity)
                        }
                    }
                    CityQueuesDiscovery(
                        city = canonicalCity,
                        availableProviders = matchedLiveProviders,
                        queuesByProvider = queuesMap,
                        isLiveFromNetwork = anyLive
                    )
                } else {
                    val allProviders = PowerProvider.entries.toList()
                    CityQueuesDiscovery(
                        city = canonicalCity,
                        availableProviders = allProviders,
                        queuesByProvider = allProviders.associateWith { p ->
                            PowerProvider.queuesForCityFallback(p, canonicalCity)
                        },
                        isLiveFromNetwork = false
                    )
                }
            }
        }
    }

    private fun probeProviderQueuesForCity(
        provider: PowerProvider,
        cityName: String,
        forceServed: Boolean
    ): Pair<Boolean, List<String>?> {
        val served = if (forceServed) {
            true
        } else {
            runCatching { yasnoService.isCityServedByProvider(provider, cityName) }.getOrDefault(false)
        }
        if (!served) return false to null

        // 1. Живой JSON API (60 очередей для Киева, 18 для ДТЭК Днепр, 12 для ЦЭК)
        val apiQueues = runCatching {
            yasnoService.fetchLiveQueuesForCityProvider(provider, cityName)
        }.getOrNull()
        if (!apiQueues.isNullOrEmpty()) {
            return true to apiQueues
        }

        // 2. HTML-парсер официальной страницы регионального облэнерго
        val htmlQueues = runCatching {
            fetchQueuesFromOfficialHtmlPage(provider, cityName)
        }.getOrNull()
        if (!htmlQueues.isNullOrEmpty()) {
            return true to htmlQueues
        }

        return true to null
    }

    private fun fetchQueuesFromOfficialHtmlPage(
        provider: PowerProvider,
        cityName: String
    ): List<String>? {
        val urlsToTry = listOf(
            CityDirectory.officialUrlFor(provider, cityName),
            CityDirectory.apiEndpointFor(provider, cityName)
        ).distinct()

        for (url in urlsToTry) {
            val queues = runCatching {
                val request = Request.Builder()
                    .url(url)
                    .get()
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "uk-UA,uk;q=0.9,ru;q=0.8,en;q=0.7")
                    .header("User-Agent", BROWSER_USER_AGENT)
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val html = response.body.string()
                    if (html.isBlank()) return@use null
                    ProviderScheduleParsers.extractAvailableQueuesFromHtml(html)
                        .takeIf { it.isNotEmpty() }
                }
            }.getOrNull()
            if (!queues.isNullOrEmpty()) return queues
        }
        return null
    }

    /**
     * Гибридное автодополнение улицы и номера дома:
     * 1) Приоритетно ищет улицы и реальные номера домов напрямую в базах операторов ДТЭК и ЦЭК
     *    (для Киева, Днепра и всей Днепропетровской обл. — со 100% совпадением с базой очередей);
     * 2) Для всех остальных областей Украины (или если запрос ещё не найден в базе оператора)
     *    возвращает подсказки улиц и домов через OpenStreetMap Nominatim (`countrycodes=ua`).
     */
    suspend fun suggestAddresses(
        city: String,
        query: String,
        candidateProviders: List<PowerProvider>
    ): List<AddressAutocompleteSuggestion> = withContext(Dispatchers.IO) {
        val cleanCity = city.trim()
        val cleanQuery = query.trimStart()
        if (cleanCity.isBlank() || cleanQuery.length < 2) return@withContext emptyList()

        val effectiveProviders = candidateProviders.ifEmpty {
            CityDirectory.providersForCity(cleanCity).ifEmpty { PowerProvider.entries }
        }

        val operatorSuggestions = runCatching {
            yasnoService.suggestAddresses(
                cityName = cleanCity,
                rawQuery = cleanQuery,
                candidateProviders = effectiveProviders
            )
        }.getOrDefault(emptyList())

        if (operatorSuggestions.isNotEmpty()) {
            return@withContext operatorSuggestions
        }

        runCatching {
            osmAutocompleteService.suggestAddresses(
                cityName = cleanCity,
                rawQuery = cleanQuery
            )
        }.getOrDefault(emptyList())
    }

    /**
     * Определяет по улице и номеру дома сразу И поставщика, И очередь (там, где у оператора открыт адресный API).
     */
    suspend fun detectProviderAndQueueByAddress(
        city: String,
        address: String,
        preferredProvider: PowerProvider,
        candidateProviders: List<PowerProvider> = PowerProvider.entries
    ): AddressProviderQueueMatch? = withContext(Dispatchers.IO) {
        val orderedCandidates = buildList {
            if (preferredProvider in candidateProviders) add(preferredProvider)
            candidateProviders.forEach { if (it !in this) add(it) }
        }
        for (candidate in orderedCandidates) {
            if (!yasnoService.isCityServedByProvider(candidate, city)) continue
            val resolvedQueue = yasnoService.resolveQueueForAddress(
                cityName = city,
                rawAddress = address,
                provider = candidate
            )
            if (!resolvedQueue.isNullOrBlank()) {
                return@withContext AddressProviderQueueMatch(
                    provider = candidate,
                    queue = resolvedQueue
                )
            }
        }
        null
    }

    suspend fun fetchSchedule(profile: ScheduleProfile): HybridFetchResult = withContext(Dispatchers.IO) {
        val autoMatch = if (!profile.manualQueueOverride && profile.address.isNotBlank()) {
            val cityCandidates = CityDirectory.providersForCity(profile.city).ifEmpty { PowerProvider.entries }
            runCatching {
                detectProviderAndQueueByAddress(
                    city = profile.city,
                    address = profile.address,
                    preferredProvider = profile.provider,
                    candidateProviders = cityCandidates
                )
            }.getOrNull()
        } else {
            null
        }

        val effectiveProfile = if (autoMatch != null &&
            (autoMatch.queue != profile.queue || autoMatch.provider != profile.provider)
        ) {
            profile.copy(
                provider = autoMatch.provider,
                queue = autoMatch.queue
            )
        } else {
            profile
        }

        val rawResult = when (effectiveProfile.provider) {
            PowerProvider.DTEK -> fetchDtekFullDaySchedule(effectiveProfile, autoMatch?.queue)
            PowerProvider.CEK -> fetchCekFullDaySchedule(effectiveProfile, autoMatch?.queue)
            else -> fetchRegionalOblenergoSchedule(effectiveProfile, autoMatch?.queue)
        }
        if (rawResult is HybridFetchResult.Success && autoMatch != null) {
            rawResult.copy(resolvedProvider = autoMatch.provider)
        } else {
            rawResult
        }
    }

    private fun fetchDtekFullDaySchedule(
        profile: ScheduleProfile,
        resolvedQueue: String?
    ): HybridFetchResult {
        val errors = mutableListOf<String>()

        // Уровень 1A: Официальный публичный JSON API полных суток (00:00–24:00 + предзагрузка следующего дня tomorrow!)
        try {
            val target = yasnoService.resolveTarget(PowerProvider.DTEK, profile.city)
            if (target != null) {
                val json = yasnoService.fetchPlannedOutagesJson(target)
                if (!json.isNullOrBlank()) {
                    ProviderScheduleParsers.parseApiJson(json, profile)?.let { schedule ->
                        val nextDay = ProviderScheduleParsers.parseNextDayApiJson(json, profile)
                        return HybridFetchResult.Success(
                            schedule = schedule,
                            nextDaySchedule = nextDay,
                            resolvedQueue = resolvedQueue
                        )
                    }
                }
            }
        } catch (e: Exception) {
            errors.add("JSON API: ${e.localizedMessage ?: e.javaClass.simpleName}")
        }

        // Уровень 1B: Региональный AJAX endpoint ДТЭК
        try {
            fetchFromRegionalDtekAjax(profile)?.let { parsed ->
                return HybridFetchResult.Success(
                    schedule = parsed.today,
                    nextDaySchedule = parsed.nextDay,
                    resolvedQueue = resolvedQueue
                )
            }
        } catch (e: Exception) {
            errors.add("AJAX API: ${e.localizedMessage ?: e.javaClass.simpleName}")
        }

        // Уровень 2: Резервный HTML-парсер официальной региональной страницы ДТЭК
        try {
            fetchFromOfficialHtmlPage(profile)?.let { parsed ->
                return HybridFetchResult.Success(
                    schedule = parsed.today,
                    nextDaySchedule = parsed.nextDay,
                    resolvedQueue = resolvedQueue
                )
            }
            errors.add("HTML-страница ДТЭК не вернула расписание для очереди ${profile.queue}")
        } catch (e: Exception) {
            errors.add("HTML-парсер: ${e.localizedMessage ?: e.javaClass.simpleName}")
        }

        return HybridFetchResult.Failure(errors.joinToString("; "))
    }

    private fun fetchCekFullDaySchedule(
        profile: ScheduleProfile,
        resolvedQueue: String?
    ): HybridFetchResult {
        val errors = mutableListOf<String>()

        try {
            fetchFromOfficialHtmlPage(profile)?.let { parsed ->
                return HybridFetchResult.Success(
                    schedule = parsed.today,
                    nextDaySchedule = parsed.nextDay,
                    resolvedQueue = resolvedQueue
                )
            }
            errors.add("HTML cek.dp.ua не содержит очереди ${profile.queue}")
        } catch (e: Exception) {
            errors.add("HTML ЦЭК: ${e.localizedMessage ?: e.javaClass.simpleName}")
        }

        try {
            val target = yasnoService.resolveTarget(PowerProvider.CEK, profile.city)
            if (target != null) {
                val json = yasnoService.fetchPlannedOutagesJson(target)
                if (!json.isNullOrBlank()) {
                    ProviderScheduleParsers.parseApiJson(json, profile)?.let { schedule ->
                        val nextDay = ProviderScheduleParsers.parseNextDayApiJson(json, profile)
                        return HybridFetchResult.Success(
                            schedule = schedule,
                            nextDaySchedule = nextDay,
                            resolvedQueue = resolvedQueue
                        )
                    }
                }
            }
        } catch (e: Exception) {
            errors.add("JSON API ЦЭК: ${e.localizedMessage ?: e.javaClass.simpleName}")
        }

        return HybridFetchResult.Failure(errors.joinToString("; "))
    }

    /**
     * Загрузка суточного графика ГПВ с официальных ресурсов регионального облэнерго выбранной области
     * (поддерживает как встроенный JSON / API-ответ, так и HTML-таблицы и текстовые сводки по подчередям 1.1–6.2).
     */
    private fun fetchRegionalOblenergoSchedule(
        profile: ScheduleProfile,
        resolvedQueue: String?
    ): HybridFetchResult {
        val errors = mutableListOf<String>()
        val urlsToTry = listOf(
            CityDirectory.officialUrlFor(profile.provider, profile.city),
            CityDirectory.apiEndpointFor(profile.provider, profile.city)
        ).distinct()

        for (url in urlsToTry) {
            try {
                fetchFromUrlJsonOrHtml(profile, url)?.let { parsed ->
                    return HybridFetchResult.Success(
                        schedule = parsed.today,
                        nextDaySchedule = parsed.nextDay,
                        resolvedQueue = resolvedQueue
                    )
                }
            } catch (e: Exception) {
                errors.add("${profile.provider.shortLabel} ($url): ${e.localizedMessage ?: e.javaClass.simpleName}")
            }
        }

        if (errors.isEmpty()) {
            errors.add("${profile.provider.shortLabel}: расписание для очереди ${profile.queue} на странице оператора не опубликовано")
        }
        return HybridFetchResult.Failure(errors.joinToString("; "))
    }

    private fun fetchFromUrlJsonOrHtml(
        profile: ScheduleProfile,
        url: String
    ): ParsedTodayAndNextDay? {
        val request = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/json,text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "uk-UA,uk;q=0.9,ru;q=0.8,en;q=0.7")
            .header("User-Agent", BROWSER_USER_AGENT)
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}")
            }
            val payload = response.body.string()
            if (payload.isBlank()) return null
            val trimmed = payload.trimStart()
            if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
                ProviderScheduleParsers.parseApiJson(payload, profile)?.let { today ->
                    val nextDay = ProviderScheduleParsers.parseNextDayApiJson(payload, profile)
                    return ParsedTodayAndNextDay(today = today, nextDay = nextDay)
                }
            }
            val todayHtml = ProviderScheduleParsers.parseHtml(payload, profile) ?: return null
            val nextDayHtml = ProviderScheduleParsers.parseNextDayHtml(payload, profile)
            return ParsedTodayAndNextDay(today = todayHtml, nextDay = nextDayHtml)
        }
    }

    private fun fetchFromRegionalDtekAjax(profile: ScheduleProfile): ParsedTodayAndNextDay? {
        val cityUk = CityDirectory.resolveCity(profile.city)?.nameUk ?: profile.city
        val apiEndpoint = CityDirectory.apiEndpointFor(profile.provider, profile.city)
        val body = FormBody.Builder()
            .add("method", "getHomeNum")
            .add("city", cityUk)
            .add("street", profile.address)
            .add("queue", profile.queue)
            .build()

        val request = Request.Builder()
            .url(apiEndpoint)
            .post(body)
            .header("Accept", "application/json, text/javascript, */*; q=0.01")
            .header("X-Requested-With", "XMLHttpRequest")
            .header("User-Agent", BROWSER_USER_AGENT)
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}")
            }
            val payload = response.body.string()
            if (payload.isBlank()) return null
            val today = ProviderScheduleParsers.parseApiJson(payload, profile) ?: return null
            val nextDay = ProviderScheduleParsers.parseNextDayApiJson(payload, profile)
            return ParsedTodayAndNextDay(today = today, nextDay = nextDay)
        }
    }

    private fun fetchFromOfficialHtmlPage(profile: ScheduleProfile): ParsedTodayAndNextDay? {
        val officialUrl = CityDirectory.officialUrlFor(
            provider = profile.provider,
            cityName = profile.city
        )
        return fetchFromUrlJsonOrHtml(profile, officialUrl)
    }

    companion object {
        private const val BROWSER_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36"

        fun defaultHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .callTimeout(20, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
        }
    }
}
