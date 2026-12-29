package com.example.ukrainianlight.data.model

import kotlinx.serialization.Serializable
import java.util.Calendar
import java.util.UUID

/**
 * Единый справочник операторов системы распределения (облэнерго Украины + ДТЭК + ЦЭК).
 * Имена элементов `DTEK` и `CEK` сохранены неизменными для обратной совместимости с сохранёнными профилями DataStore.
 */
@Serializable
enum class PowerProvider(
    val shortLabel: String,
    val displayName: String,
    val officialUrl: String,
    val apiEndpoint: String
) {
    DTEK(
        shortLabel = "ДТЭК",
        displayName = "ДТЭК Электросети",
        officialUrl = "https://www.dtek-dnem.com.ua/ua/shutdowns",
        apiEndpoint = "https://www.dtek-dnem.com.ua/ua/ajax"
    ),
    CEK(
        shortLabel = "ЦЭК",
        displayName = "ЦЭК (Центральная энергетическая компания)",
        officialUrl = "https://cek.dp.ua/index.php/cpojivaham/vidkliuchennia.html",
        apiEndpoint = "https://cek.dp.ua/api/shutdowns"
    ),
    VINNYTSIA_OE(
        shortLabel = "Винницаоблэнерго",
        displayName = "АО «Винницаоблэнерго»",
        officialUrl = "https://www.voe.com.ua/disconnection/detailed",
        apiEndpoint = "https://www.voe.com.ua/disconnection/detailed"
    ),
    VOLYN_OE(
        shortLabel = "Волыньоблэнерго",
        displayName = "ЧАО «Волыньоблэнерго»",
        officialUrl = "https://energy.volyn.ua/spozhyvacham/perervy-u-elektropostachanni/hrafik-vidkliuchen/",
        apiEndpoint = "https://energy.volyn.ua/spozhyvacham/perervy-u-elektropostachanni/hrafik-vidkliuchen/"
    ),
    ZHYTOMYR_OE(
        shortLabel = "Житомироблэнерго",
        displayName = "АО «Житомироблэнерго»",
        officialUrl = "https://www.ztoe.com.ua/unhooking-search.php",
        apiEndpoint = "https://www.ztoe.com.ua/unhooking-search.php"
    ),
    ZAKARPATTIA_OE(
        shortLabel = "Закарпатьеоблэнерго",
        displayName = "ЧАО «Закарпатьеоблэнерго»",
        officialUrl = "https://zakarpat.energy/customers/break-in-electricity-supply/schedule/",
        apiEndpoint = "https://zakarpat.energy/customers/break-in-electricity-supply/schedule/"
    ),
    ZAPORIZHZHIA_OE(
        shortLabel = "Запорожьеоблэнерго",
        displayName = "ПАО «Запорожьеоблэнерго»",
        officialUrl = "https://www.zoe.com.ua/outage/",
        apiEndpoint = "https://www.zoe.com.ua/outage/"
    ),
    PRYKARPATTIA_OE(
        shortLabel = "Прикарпатьеоблэнерго",
        displayName = "АО «Прикарпатьеоблэнерго»",
        officialUrl = "https://svitlo.oe.if.ua/",
        apiEndpoint = "https://www.oe.if.ua/uk/shutdowns_table"
    ),
    KIROVOHRAD_OE(
        shortLabel = "Кировоградоблэнерго",
        displayName = "ЧАО «Кировоградоблэнерго»",
        officialUrl = "https://kiroe.com.ua/electricity-blackout",
        apiEndpoint = "https://kiroe.com.ua/electricity-blackout"
    ),
    LUHANSK_OE(
        shortLabel = "Луганское ЭО",
        displayName = "ООО «Луганское энергетическое объединение»",
        officialUrl = "https://www.leo.energy/",
        apiEndpoint = "https://www.leo.energy/"
    ),
    LVIV_OE(
        shortLabel = "Львовоблэнерго",
        displayName = "ЧАО «Львовоблэнерго»",
        officialUrl = "https://poweron.loe.lviv.ua/",
        apiEndpoint = "https://loe.lviv.ua/ua/grafiki_vidkluchen"
    ),
    MYKOLAIV_OE(
        shortLabel = "Николаевоблэнерго",
        displayName = "АО «Николаевоблэнерго»",
        officialUrl = "https://off.energy.mk.ua/",
        apiEndpoint = "https://www.energy.mk.ua/grafik-pogodinnogo-vidklyuchennya/"
    ),
    POLTAVA_OE(
        shortLabel = "Полтаваоблэнерго",
        displayName = "АО «Полтаваоблэнерго»",
        officialUrl = "https://www.poe.pl.ua/disconnection/hrafik-pohodynnoho-vidkliuchennia-elektroenerhii/",
        apiEndpoint = "https://www.poe.pl.ua/disconnection/power-outages/"
    ),
    RIVNE_OE(
        shortLabel = "Ровнооблэнерго",
        displayName = "ЧАО «Ровнооблэнерго»",
        officialUrl = "https://www.roe.vsei.ua/disconnections",
        apiEndpoint = "https://www.roe.vsei.ua/disconnections"
    ),
    SUMY_OE(
        shortLabel = "Сумыоблэнерго",
        displayName = "АО «Сумыоблэнерго»",
        officialUrl = "https://www.soe.com.ua/spozhivacham/vidklyuchennya",
        apiEndpoint = "https://www.soe.com.ua/spozhivacham/vidklyuchennya"
    ),
    TERNOPIL_OE(
        shortLabel = "Тернопольоблэнерго",
        displayName = "АО «Тернопольоблэнерго»",
        officialUrl = "https://www.toe.com.ua/news/71",
        apiEndpoint = "https://www.toe.com.ua/"
    ),
    KHARKIV_OE(
        shortLabel = "Харьковоблэнерго",
        displayName = "АО «Харьковоблэнерго»",
        officialUrl = "https://www.oblenergo.kharkov.ua/uk/gaoinfo",
        apiEndpoint = "https://www.oblenergo.kharkov.ua/uk/gaoinfo"
    ),
    KHERSON_OE(
        shortLabel = "Херсоноблэнерго",
        displayName = "АО «Херсоноблэнерго»",
        officialUrl = "https://ksoe.com.ua/disconnection/hourly/",
        apiEndpoint = "https://ksoe.com.ua/"
    ),
    KHMELNYTSKYI_OE(
        shortLabel = "Хмельницкоблэнерго",
        displayName = "АО «Хмельницкоблэнерго»",
        officialUrl = "https://hoe.com.ua/page/pogodinni-vidklyuchennya",
        apiEndpoint = "https://hoe.com.ua/shutdown/events"
    ),
    CHERKASY_OE(
        shortLabel = "Черкассыоблэнерго",
        displayName = "ПАО «Черкассыоблэнерго»",
        officialUrl = "https://cherkasyoblenergo.com/off",
        apiEndpoint = "https://cherkasyoblenergo.com/static/perelik-gpv"
    ),
    CHERNIVTSI_OE(
        shortLabel = "Черновцыоблэнерго",
        displayName = "АО «Черновцыоблэнерго»",
        officialUrl = "https://oblenergo.cv.ua/shutdowns/",
        apiEndpoint = "https://oblenergo.cv.ua/shutdowns/"
    ),
    CHERNIHIV_OE(
        shortLabel = "Черниговоблэнерго",
        displayName = "АО «Черниговоблэнерго»",
        officialUrl = "https://chernihivoblenergo.com.ua/blackouts",
        apiEndpoint = "https://chernihivoblenergo.com.ua/blackouts"
    );

    companion object {
        /** Единая всеукраинская сетка ГПВ Укрэнерго: 6 очередей по 2 подчереди (1.1 – 6.2). */
        val supportedQueues = listOf(
            "1.1", "1.2",
            "2.1", "2.2",
            "3.1", "3.2",
            "4.1", "4.2",
            "5.1", "5.2",
            "6.1", "6.2"
        )

        val dtekExtendedQueues = supportedQueues + listOf(
            "7.1", "8.1", "9.1", "10.1", "11.1", "12.1",
            "13.1", "14.1", "15.1", "16.1", "17.1", "18.1"
        )

        val dtekKyivQueues = (1..60).map { "$it.1" }

        fun sortQueueKeys(queues: Collection<String>): List<String> {
            return queues
                .map { it.trim().replace(',', '.') }
                .filter { it.matches(Regex("""^\d{1,2}\.\d{1,2}$""")) }
                .distinct()
                .sortedWith(
                    compareBy<String>(
                        { it.substringBefore('.').toIntOrNull() ?: Int.MAX_VALUE },
                        { it.substringAfter('.').toIntOrNull() ?: Int.MAX_VALUE }
                    )
                )
        }

        fun queuesForCityFallback(
            provider: PowerProvider,
            cityName: String,
            currentQueue: String? = null
        ): List<String> {
            val cityOpt = CityDirectory.resolveCity(cityName)
            val oblastOpt = if (cityOpt == null) CityDirectory.resolveOblastByText(cityName) else null
            val dtekReg = cityOpt?.dtekRegion ?: oblastOpt?.dtekRegion
            val base = when (provider) {
                DTEK -> when (dtekReg) {
                    DtekRegion.KYIV_CITY -> dtekKyivQueues
                    DtekRegion.KYIV_REGION,
                    DtekRegion.ODESA,
                    DtekRegion.DONETSK -> supportedQueues
                    DtekRegion.DNIPRO,
                    null -> dtekExtendedQueues
                }
                else -> supportedQueues
            }
            return if (!currentQueue.isNullOrBlank() && currentQueue !in base) {
                sortQueueKeys(base + currentQueue)
            } else {
                base
            }
        }

        fun queuesFor(provider: PowerProvider, currentQueue: String? = null): List<String> {
            val base = when (provider) {
                DTEK -> dtekExtendedQueues
                else -> supportedQueues
            }
            return if (!currentQueue.isNullOrBlank() && currentQueue !in base) {
                sortQueueKeys(base + currentQueue)
            } else {
                base
            }
        }
    }
}

/**
 * Результат динамической проверки доступных поставщиков (облэнерго) и актуальных очередей для выбранного города.
 */
data class CityQueuesDiscovery(
    val city: String,
    val availableProviders: List<PowerProvider>,
    val queuesByProvider: Map<PowerProvider, List<String>>,
    val isLiveFromNetwork: Boolean
)

/**
 * Результат автоопределения поставщика и очереди по конкретному адресу (улице и дому).
 */
data class AddressProviderQueueMatch(
    val provider: PowerProvider,
    val queue: String
)

/**
 * Подсказка автодополнения адреса (название улицы или полный адрес «улица, номер дома»).
 */
data class AddressAutocompleteSuggestion(
    val displayText: String,
    val insertText: String,
    val subtitle: String = "",
    val isCompleteWithHouse: Boolean = false,
    val matchedProvider: PowerProvider? = null
)

/**
 * Состояние электроснабжения в 30-минутном интервале суток (48 слотов = 24 часа).
 */
@Serializable
enum class PowerState {
    /** Свет есть — тёплое жёлтое ламповое свечение */
    ON,
    /** Отключение света — тёмный неактивный сектор */
    OFF
}

/**
 * Источник полученных данных графика (гибридная архитектура п. 3.2 ТЗ).
 */
@Serializable
enum class DataSourceLevel(val label: String) {
    API_PRIMARY("API провайдера (Уровень 1)"),
    HTML_FALLBACK("HTML-парсер (Уровень 2)"),
    LOCAL_CACHE("Локальный кэш"),
    DEMO_PRESET("Базовый график очереди")
}

/**
 * Сущность отслеживаемого графика (п. 3.1 ТЗ):
 * 1. Название (пользовательское имя для заголовка строго над циферблатом)
 * 2. Город
 * 3. Адрес
 * 4. Поставщик (облэнерго области / ДТЭК / ЦЭК)
 * 5. Очередь / Черга
 */
@Serializable
data class ScheduleProfile(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val city: String = "",
    val address: String = "",
    val provider: PowerProvider = PowerProvider.DTEK,
    val queue: String = "",
    /** Если `false`, при указании точного адреса (улица + дом) очередь определяется автоматически по базе оператора. */
    val manualQueueOverride: Boolean = false
)

/**
 * Суточный график отключений (48 получасовых слотов: индекс 0 = 00:00..00:30, ..., 47 = 23:30..24:00).
 */
@Serializable
data class DailyOutageSchedule(
    val profileId: String,
    val dateIso: String,
    val halfHourSlots: List<PowerState>,
    val updatedAtEpochMillis: Long,
    val sourceLevel: DataSourceLevel,
    val statusNote: String = "",
    /** Индекс первого получасового слота (0..48), с которого действует полученное обновление (0 = с 00:00). */
    val effectiveFromSlot: Int = 0,
    /** Признак того, что источник явно покрывает полные сутки 00:00–24:00 (включая уже прошедшие часы). */
    val hasExplicitFullDayCoverage: Boolean = true
) {
    init {
        require(halfHourSlots.size == 48) {
            "DailyOutageSchedule requires 48 half-hour slots, got ${halfHourSlots.size}"
        }
    }

    /** Состояние для конкретного часа (0..23) и половины часа (0 или 1). */
    fun stateAt(hour24: Int, secondHalf: Boolean = false): PowerState {
        val index = ((hour24.coerceIn(0, 23)) * 2 + if (secondHalf) 1 else 0).coerceIn(0, 47)
        return halfHourSlots[index]
    }

    /**
     * Формирует полный 24-часовой снимок (48 получасовых секторов: `00:00..24:00`) для 24-часового аналогового циферблата:
     * - Индекс `0` (`00:00..00:30`) начинается строго сверху на отметке `00` (`-90°`),
     * - Индекс `12` (`06:00..06:30`) — справа на отметке `6` (`0°`),
     * - Индекс `24` (`12:00..12:30`) — снизу на отметке `12` (`+90°`),
     * - Индекс `36` (`18:00..18:30`) — слева на отметке `18` (`+180°`).
     */
    fun toDialSnapshot(
        now: Calendar = Calendar.getInstance(),
        nextDaySchedule: DailyOutageSchedule? = null
    ): DialSnapshot {
        val currentHour24 = now.get(Calendar.HOUR_OF_DAY)
        val currentMinute = now.get(Calendar.MINUTE)
        val currentSlot48 = (currentHour24 * 2 + if (currentMinute >= 30) 1 else 0).coerceIn(0, 47)

        val currentState = halfHourSlots[currentSlot48]
        val minutesIntoCurrentHalfHour = currentMinute % 30

        // 1) Ищем ближайшую смену состояния строго до конца текущих суток (до 24:00),
        // не зацикливаясь обратно на утренние слоты этого же дня!
        var changeSlotToday = -1
        for (slot in (currentSlot48 + 1)..47) {
            if (halfHourSlots[slot] != currentState) {
                changeSlotToday = slot
                break
            }
        }

        val slotsUntilChange: Int
        val nextTransitionTimeLabel: String?
        val isNextTransitionTomorrow: Boolean

        if (changeSlotToday != -1) {
            slotsUntilChange = changeSlotToday - currentSlot48
            val h = changeSlotToday / 2
            val m = if (changeSlotToday % 2 == 1) 30 else 0
            nextTransitionTimeLabel = "%02d:%02d".format(h, m)
            isNextTransitionTomorrow = false
        } else if (nextDaySchedule != null && nextDaySchedule.halfHourSlots.size == 48) {
            // 2) Если до 24:00 изменений нет, но уже предзагружен реальный график на завтра — смотрим в него
            var changeSlotTomorrow = -1
            for (slot in 0..47) {
                if (nextDaySchedule.halfHourSlots[slot] != currentState) {
                    changeSlotTomorrow = slot
                    break
                }
            }
            if (changeSlotTomorrow != -1) {
                slotsUntilChange = (48 - currentSlot48) + changeSlotTomorrow
                val h = changeSlotTomorrow / 2
                val m = if (changeSlotTomorrow % 2 == 1) 30 else 0
                nextTransitionTimeLabel = "%02d:%02d".format(h, m)
                isNextTransitionTomorrow = true
            } else {
                slotsUntilChange = 0
                nextTransitionTimeLabel = null
                isNextTransitionTomorrow = false
            }
        } else {
            slotsUntilChange = 0
            nextTransitionTimeLabel = null
            isNextTransitionTomorrow = false
        }

        val nextChangeMinutes = if (slotsUntilChange == 0) {
            null
        } else {
            (slotsUntilChange - 1) * 30 + (30 - minutesIntoCurrentHalfHour)
        }

        val minutesUntilEndOfDay = (47 - currentSlot48) * 30 + (30 - minutesIntoCurrentHalfHour)

        return DialSnapshot(
            halfHourSlots48 = halfHourSlots,
            currentSlotIndex48 = currentSlot48,
            currentPowerState = currentState,
            minutesUntilNextChange = nextChangeMinutes,
            nextTransitionTimeLabel = nextTransitionTimeLabel,
            isNextTransitionTomorrow = isNextTransitionTomorrow,
            minutesUntilEndOfDay = minutesUntilEndOfDay
        )
    }

    /** Текстовые интервалы отключений за сутки (например: "06:00–09:30, 15:00–18:30"). */
    fun formattedOutageIntervals(): List<String> {
        val intervals = mutableListOf<String>()
        var startSlot: Int? = null

        for (i in 0..47) {
            val isOff = halfHourSlots[i] == PowerState.OFF
            if (isOff && startSlot == null) {
                startSlot = i
            } else if (!isOff && startSlot != null) {
                intervals.add(formatSlotRange(startSlot, i))
                startSlot = null
            }
        }
        if (startSlot != null) {
            intervals.add(formatSlotRange(startSlot, 48))
        }
        return intervals
    }

    private fun formatSlotRange(startSlot: Int, endSlot: Int): String {
        val sh = startSlot / 2
        val sm = if (startSlot % 2 == 1) 30 else 0
        val eh = endSlot / 2
        val em = if (endSlot % 2 == 1) 30 else 0
        return "%02d:%02d – %02d:%02d".format(sh, sm, eh, em)
    }

    companion object {
        /**
         * Детерминированная генерация реалистичного графика для выбранной очереди/поставщика,
         * используемая при первом запуске до синхронизации или в качестве fallback-шаблона.
         */
        fun generateDeterministicForQueue(
            profile: ScheduleProfile,
            dateIso: String,
            sourceLevel: DataSourceLevel = DataSourceLevel.DEMO_PRESET,
            statusNote: String = "Типовой график очереди ${profile.queue}"
        ): DailyOutageSchedule {
            val seed = (
                profile.queue.hashCode() * 31 +
                    profile.provider.ordinal * 17 +
                    profile.city.trim().lowercase().hashCode() * 13
                ) and 0x7FFFFFFF
            val shiftHalfHours = (seed % 12) // сдвиг по фазе 0..5.5 часов

            // Реалистичный паттерн стабилизационных отключений (блоки по 3.5–4 часа с окнами света 5–5.5 часов)
            val slots = List(48) { slot ->
                val shifted = (slot + shiftHalfHours) % 48
                val isOutage = (shifted in 6..12) || (shifted in 24..30) || (shifted in 41..45)
                if (isOutage) PowerState.OFF else PowerState.ON
            }

            return DailyOutageSchedule(
                profileId = profile.id,
                dateIso = dateIso,
                halfHourSlots = slots,
                updatedAtEpochMillis = System.currentTimeMillis(),
                sourceLevel = sourceLevel,
                statusNote = statusNote
            )
        }
    }
}

/**
 * Срез состояния для рендеринга 24-часового аналогового циферблата (все 48 получасовых секторов суток).
 */
data class DialSnapshot(
    /** 48 получасовых секторов по кругу: 0 = 00:00..00:30 (верх), 12 = 06:00..06:30 (право), 24 = 12:00..12:30 (низ), 36 = 18:00..18:30 (лево) */
    val halfHourSlots48: List<PowerState>,
    val currentSlotIndex48: Int,
    val currentPowerState: PowerState,
    val minutesUntilNextChange: Int?,
    val nextTransitionTimeLabel: String?,
    val isNextTransitionTomorrow: Boolean = false,
    val minutesUntilEndOfDay: Int = 0
)
