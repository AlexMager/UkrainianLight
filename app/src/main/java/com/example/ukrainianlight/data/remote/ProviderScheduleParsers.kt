package com.example.ukrainianlight.data.remote

import com.example.ukrainianlight.data.model.CityDirectory
import com.example.ukrainianlight.data.model.DailyOutageSchedule
import com.example.ukrainianlight.data.model.DataSourceLevel
import com.example.ukrainianlight.data.model.PowerProvider
import com.example.ukrainianlight.data.model.PowerState
import com.example.ukrainianlight.data.model.ScheduleProfile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Набор парсеров для гибридного модуля обновления (п. 3.2 ТЗ):
 * - Уровень 1: JSON API-адаптер (`parseApiJson`)
 * - Уровень 2: Устойчивый HTML-парсер страниц ДТЭК и ЦЭК (`parseHtml`)
 *
 * Важная особенность для 24-часового циферблата:
 * Провайдеры (особенно ЦЭК) в течение дня публикуют частичные изменения вида
 * `"зміни у ГПВ на 23 ГРУДНЯ з 09:20 до 24:00"` поверх исходного суточного объявления
 * `"23 ГРУДНЯ з 00:00 до 24:00"`. Парсер объединяет такие объявления за текущие сутки,
 * чтобы уже прошедшие утренние/дневные отключения также оставались выделенными тёмным на циферблате.
 */
object ProviderScheduleParsers {

    private val lenientJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    // Регулярное выражение для поиска временных диапазонов отключений вида "06:00 - 09:30", "з 14:00 до 18:00", "08.00–12.30"
    private val timeRangeRegex = Regex(
        """(?:з|с|від|from)?\s*(\d{1,2})[:.](\d{2})\s*(?:-|–|—|до|по|to)\s*(\d{1,2})[:.](\d{2})""",
        RegexOption.IGNORE_CASE
    )

    // Окно действия объявления в шапке (например: "з 09:20 до 24:00", "з 00:00 до 24:00")
    private val headerEffectiveWindowRegex = Regex(
        """(?:з|с|від)\s*(\d{1,2})[:.](\d{2})\s*(?:до|по|-|–|—)\s*(\d{1,2})[:.](\d{2})""",
        RegexOption.IGNORE_CASE
    )

    // Граница начала отдельного объявления на странице провайдера
    private val announcementStartRegex = Regex(
        """📢\s*(?:Повідомляємо)?|(?:^|\n)\s*Повідомляємо\b""",
        RegexOption.IGNORE_CASE
    )

    // Любое упоминание заголовка очереди/подчереди (включая "Підчерга 1.1", "Група 1.1", "Черга 1.1" и таблично-списочный формат "1.1: 06:00-10:00")
    private val anyQueueHeaderRegex = Regex(
        """(?:підчерг[аиу]|подочеред[ьи]|черг[аиу]|груп[аиу]|очеред[ьи]|gpv)\s*[:№#-]?\s*(\d{1,2}[.,]\d)|(?:^|\s|📌|🔹)(\d{1,2}[.,]\d)\s*(?:підчерг[аиу]|подочеред[ьи]|черг[аиу]|груп[аиу]|очеред[ьи])|(?:^|[\n\r•▪▫📌🔹])\s*(\d{1,2}[.,]\d)\s*:(?=\s*(?:з|с|від|\d{1,2}[:.]|без|не\s))""",
        RegexOption.IGNORE_CASE
    )

    private val noOutagePhraseRegex = Regex(
        """без\s+відключен|не\s+вимика|не\s+застосову|не\s+плану|скасован""",
        RegexOption.IGNORE_CASE
    )

    private val verbalMonthMap = mapOf(
        "січня" to 1, "января" to 1,
        "лютого" to 2, "февраля" to 2,
        "березня" to 3, "марта" to 3,
        "квітня" to 4, "апреля" to 4,
        "травня" to 5, "мая" to 5,
        "червня" to 6, "июня" to 6,
        "липня" to 7, "июля" to 7,
        "серпня" to 8, "августа" to 8,
        "вересня" to 9, "сентября" to 9,
        "жовтня" to 10, "октября" to 10,
        "листопада" to 11, "ноября" to 11,
        "грудня" to 12, "декабря" to 12
    )

    private val verbalDateRegex = Regex(
        """(\d{1,2})\s+(січня|лютого|березня|квітня|травня|червня|липня|серпня|вересня|жовтня|листопада|грудня|января|февраля|марта|апреля|мая|июня|июля|августа|сентября|октября|ноября|декабря)""",
        RegexOption.IGNORE_CASE
    )

    private val numericDateRegex = Regex("""\b(\d{1,2})[./](\d{1,2})(?:[./]\d{2,4})?\b""")

    private data class ParsedAnnouncement(
        val dateKey: String?,
        val effectiveStartSlot: Int,
        val effectiveEndSlot: Int,
        val hasExplicitWindow: Boolean,
        val slots: List<PowerState>
    )

    private data class MergedScheduleSlots(
        val slots: List<PowerState>,
        val effectiveFromSlot: Int,
        val hasExplicitFullDayCoverage: Boolean,
        val matchedDateKey: String? = null
    )

    /**
     * Уровень 1 (API-адаптер): пытается извлечь 48 получасовых слотов из JSON-ответа провайдера.
     * Поддерживает:
     * 0) Официальный полный суточный JSON `planned-outages` (YASNO / ДТЭК / ЦЭК: `today.slots[{start, end, type}]` от 0 до 1440 мин = полные 24 часа).
     * 1) Структуру ДТЭК `fact.data.<timestamp>.GPV<queue>` с ключами часов `"1".."24"` (`"yes"`, `"no"`, `"first"`, `"second"`).
     * 2) Массив слотов/интервалов `slots` или `hours` / `intervals` для выбранной очереди `queue`.
     */
    fun parseApiJson(
        rawJson: String,
        profile: ScheduleProfile,
        referenceCalendar: Calendar = Calendar.getInstance()
    ): DailyOutageSchedule? {
        val root = runCatching { lenientJson.parseToJsonElement(rawJson) }.getOrNull() ?: return null
        val normalizedQueue = normalizeQueueKey(profile.queue)
        val todayIso = formatIsoDate(referenceCalendar)

        // 0. Полный суточный формат planned-outages (00:00–24:00, 0..1440 минут, включая уже прошедшие часы дня)
        if (root is JsonObject) {
            parsePlannedOutagesMinuteSlots(
                root = root,
                normalizedQueue = normalizedQueue,
                profile = profile,
                targetDateIso = todayIso,
                strictDateMatch = false
            )?.let { return it }
        }

        // 1. Поиск объекта очереди (например "GPV3.1", "3.1", "queue_3_1"), с учётом epoch-ключей суток в fact.data
        val matchedQueue = findQueueObjectForDate(
            element = root,
            normalizedQueue = normalizedQueue,
            targetDateIso = todayIso,
            strictDateMatch = false
        )
        if (matchedQueue != null) {
            val (queueNode, resolvedEpochDateIso) = matchedQueue
            parseHourlyMapObject(queueNode)?.let { slots ->
                return DailyOutageSchedule(
                    profileId = profile.id,
                    dateIso = resolvedEpochDateIso ?: todayIso,
                    halfHourSlots = slots,
                    updatedAtEpochMillis = System.currentTimeMillis(),
                    sourceLevel = DataSourceLevel.API_PRIMARY,
                    statusNote = "${profile.provider.displayName} • JSON API",
                    effectiveFromSlot = 0,
                    hasExplicitFullDayCoverage = true
                )
            }
        }

        // 2. Поиск текстовых интервалов внутри JSON по ключу очереди
        val intervalsText = extractTextForQueueFromJson(root, normalizedQueue)
        if (!intervalsText.isNullOrBlank()) {
            parseTimeRangesFromText(intervalsText)?.let { slots ->
                return DailyOutageSchedule(
                    profileId = profile.id,
                    dateIso = todayIso,
                    halfHourSlots = slots,
                    updatedAtEpochMillis = System.currentTimeMillis(),
                    sourceLevel = DataSourceLevel.API_PRIMARY,
                    statusNote = "${profile.provider.displayName} • API интервалы",
                    effectiveFromSlot = 0,
                    hasExplicitFullDayCoverage = false
                )
            }
        }

        return null
    }

    /**
     * Извлекает из того же JSON-ответа предзагруженный график на СЛЕДУЮЩИЙ день (tomorrow),
     * если оператор уже опубликовал его (чтобы ровно в 00:00 мгновенно переключиться без ожидания сети).
     */
    fun parseNextDayApiJson(
        rawJson: String,
        profile: ScheduleProfile,
        referenceCalendar: Calendar = Calendar.getInstance()
    ): DailyOutageSchedule? {
        val root = runCatching { lenientJson.parseToJsonElement(rawJson) }.getOrNull() ?: return null
        val normalizedQueue = normalizeQueueKey(profile.queue)
        val tomorrowIso = formatIsoDate(tomorrowCalendar(referenceCalendar))

        if (root is JsonObject) {
            parsePlannedOutagesMinuteSlots(
                root = root,
                normalizedQueue = normalizedQueue,
                profile = profile,
                targetDateIso = tomorrowIso,
                strictDateMatch = true
            )?.let { return it }
        }

        val matchedTomorrow = findQueueObjectForDate(
            element = root,
            normalizedQueue = normalizedQueue,
            targetDateIso = tomorrowIso,
            strictDateMatch = true
        )
        if (matchedTomorrow != null) {
            val (queueNode, _) = matchedTomorrow
            parseHourlyMapObject(queueNode)?.let { slots ->
                return DailyOutageSchedule(
                    profileId = profile.id,
                    dateIso = tomorrowIso,
                    halfHourSlots = slots,
                    updatedAtEpochMillis = System.currentTimeMillis(),
                    sourceLevel = DataSourceLevel.API_PRIMARY,
                    statusNote = "${profile.provider.displayName} • JSON API",
                    effectiveFromSlot = 0,
                    hasExplicitFullDayCoverage = true
                )
            }
        }

        return null
    }

    private fun parsePlannedOutagesMinuteSlots(
        root: JsonObject,
        normalizedQueue: String,
        profile: ScheduleProfile,
        targetDateIso: String,
        strictDateMatch: Boolean
    ): DailyOutageSchedule? {
        val majorGroup = normalizedQueue.substringBefore('.')
        val queueEntry = (root[normalizedQueue] as? JsonObject)
            ?: (root["$majorGroup.1"] as? JsonObject)
            ?: root.entries.firstOrNull { (k, v) ->
                v is JsonObject && normalizeQueueKey(k) == normalizedQueue
            }?.value as? JsonObject
            ?: return null

        val todayObj = queueEntry["today"] as? JsonObject
        val tomorrowObj = queueEntry["tomorrow"] as? JsonObject
        val todayNodeDate = extractNodeIsoDate(todayObj)
        val tomorrowNodeDate = extractNodeIsoDate(tomorrowObj)

        val chosenPair: Pair<JsonObject, String>? = when {
            todayObj != null && todayNodeDate == targetDateIso -> todayObj to targetDateIso
            tomorrowObj != null && tomorrowNodeDate == targetDateIso -> tomorrowObj to targetDateIso
            strictDateMatch -> {
                // Если в блоке tomorrow нет поля date, но сам узел tomorrow присутствует — используем targetDateIso
                if (tomorrowObj != null && tomorrowNodeDate == null) {
                    tomorrowObj to targetDateIso
                } else {
                    null
                }
            }
            todayObj != null -> todayObj to (todayNodeDate ?: targetDateIso)
            else -> null
        }

        val (dayObj, dateIso) = chosenPair ?: return null
        val slotsArray = dayObj["slots"] as? JsonArray ?: return null
        val status = (dayObj["status"] as? JsonPrimitive)?.content.orEmpty()
        if (status.equals("WaitingForSchedule", ignoreCase = true)) return null

        // Если в городе (например, в Киеве) действуют экстренные отключения и массив почасовых слотов пуст
        if (slotsArray.isEmpty()) {
            if (status.equals("EmergencyShutdowns", ignoreCase = true)) {
                return DailyOutageSchedule(
                    profileId = profile.id,
                    dateIso = dateIso,
                    halfHourSlots = List(48) { PowerState.ON },
                    updatedAtEpochMillis = System.currentTimeMillis(),
                    sourceLevel = DataSourceLevel.API_PRIMARY,
                    statusNote = "${profile.provider.displayName} • ${profile.city} • Черга ${profile.queue} • Экстренные отключения",
                    effectiveFromSlot = 0,
                    hasExplicitFullDayCoverage = false
                )
            }
            if (status.equals("ScheduleApplies", ignoreCase = true)) {
                return DailyOutageSchedule(
                    profileId = profile.id,
                    dateIso = dateIso,
                    halfHourSlots = List(48) { PowerState.ON },
                    updatedAtEpochMillis = System.currentTimeMillis(),
                    sourceLevel = DataSourceLevel.API_PRIMARY,
                    statusNote = "${profile.provider.displayName} • ${profile.city} • Черга ${profile.queue} • Без плановых отключений",
                    effectiveFromSlot = 0,
                    hasExplicitFullDayCoverage = true
                )
            }
            return null
        }

        val halfHourSlots = MutableList(48) { PowerState.ON }
        var parsedAnySlot = false

        for (item in slotsArray) {
            val slotObj = item as? JsonObject ?: continue
            val startMin = (slotObj["start"] as? JsonPrimitive)?.content?.toIntOrNull() ?: continue
            val endMin = (slotObj["end"] as? JsonPrimitive)?.content?.toIntOrNull() ?: continue
            val type = (slotObj["type"] as? JsonPrimitive)?.content.orEmpty()

            if (endMin <= startMin) continue
            val startSlot = (startMin / 30).coerceIn(0, 48)
            val endSlot = ((endMin + 29) / 30).coerceIn(0, 48)
            val isOff = type.equals("Definite", ignoreCase = true) ||
                type.equals("Outage", ignoreCase = true)

            for (idx in startSlot until endSlot) {
                halfHourSlots[idx] = if (isOff) PowerState.OFF else PowerState.ON
            }
            parsedAnySlot = true
        }

        if (!parsedAnySlot) return null

        val emergencySuffix = if (status.equals("EmergencyShutdowns", ignoreCase = true)) {
            " • Экстренные отключения"
        } else {
            ""
        }

        return DailyOutageSchedule(
            profileId = profile.id,
            dateIso = dateIso,
            halfHourSlots = halfHourSlots,
            updatedAtEpochMillis = System.currentTimeMillis(),
            sourceLevel = DataSourceLevel.API_PRIMARY,
            statusNote = "${profile.provider.displayName} • ${profile.city} • Черга ${profile.queue}$emergencySuffix",
            effectiveFromSlot = 0,
            hasExplicitFullDayCoverage = true
        )
    }

    private fun extractNodeIsoDate(dayObj: JsonObject?): String? {
        if (dayObj == null) return null
        val rawDate = (dayObj["date"] as? JsonPrimitive)?.content.orEmpty()
        return if (rawDate.length >= 10 && rawDate[4] == '-' && rawDate[7] == '-') {
            rawDate.substring(0, 10)
        } else {
            null
        }
    }

    /**
     * Уровень 2 (Резервный устойчивый HTML-парсер):
     * Извлекает расписание из HTML-страницы ДТЭК или ЦЭК:
     * - Проверяет встроенные `<script>` блоки с JSON (`DisconSchedule.fact`, `scheduleData` и т.п.)
     * - Ищет таблицы расписания (`<table>`, строки `<tr>` с ячейками часов)
     * - Ищет текстовые объявления для нужной очереди и склеивает частичные дневные обновления
     *   (`з 09:20 до 24:00`) с базовым суточным графиком (`з 00:00 до 24:00`) за один и тот же день,
     *   чтобы прошедшие отключения оставались тёмными на 24-часовом циферблате.
     */
    fun parseHtml(
        html: String,
        profile: ScheduleProfile,
        referenceCalendar: Calendar = Calendar.getInstance()
    ): DailyOutageSchedule? {
        if (html.isBlank()) return null
        val doc: Document = Jsoup.parse(html)
        val normalizedQueue = normalizeQueueKey(profile.queue)
        val dateIso = formatIsoDate(referenceCalendar)

        // Шаг 2.1: Проверка встроенных JSON-объектов в <script> (очень часто используется на сайте ДТЭК)
        for (script in doc.select("script")) {
            val scriptData = script.data()
            if (scriptData.contains("GPV", ignoreCase = true) ||
                scriptData.contains("schedule", ignoreCase = true) ||
                scriptData.contains(normalizedQueue)
            ) {
                extractEmbeddedJsonObjects(scriptData).forEach { candidateJson ->
                    parseApiJson(candidateJson, profile, referenceCalendar)?.let { parsed ->
                        // В DisconSchedule.fact на сайте ДТЭК прошедшие часы суток сбрасываются в "yes",
                        // поэтому помечаем hasExplicitFullDayCoverage = false для сохранения утренней истории из кэша
                        return parsed.copy(
                            sourceLevel = DataSourceLevel.HTML_FALLBACK,
                            statusNote = "${profile.provider.displayName} • HTML Script Parser",
                            hasExplicitFullDayCoverage = false
                        )
                    }
                }
            }
        }

        // Шаг 2.2: Поиск строки таблицы для очереди пользователя (ДТЭК / ЦЭК таблицы)
        parseHtmlTableForQueue(doc, normalizedQueue)?.let { slots ->
            return DailyOutageSchedule(
                profileId = profile.id,
                dateIso = dateIso,
                halfHourSlots = slots,
                updatedAtEpochMillis = System.currentTimeMillis(),
                sourceLevel = DataSourceLevel.HTML_FALLBACK,
                statusNote = "${profile.provider.displayName} • HTML таблица",
                effectiveFromSlot = 0,
                hasExplicitFullDayCoverage = true
            )
        }

        val fullText = doc.wholeText()

        // Шаг 2.2b: Приоритетная проверка отдельного спецграфика для выбранного города
        // (например, на cek.dp.ua публикуются блоки "Шановні мешканці м. ПАВЛОГРАД‼️ ГПВ ... 📌 2.2 черга: 03:00 - 08:00 ...")
        val cityBlocks = extractCitySpecificBlocks(fullText, profile.city)
        if (cityBlocks.isNotEmpty()) {
            parseMergedAnnouncementsFromBlocks(
                blocks = cityBlocks,
                normalizedQueue = normalizedQueue,
                referenceCalendar = referenceCalendar,
                strictDateMatch = false
            )?.let { merged ->
                val resolvedDateIso = resolveDateIsoFromKey(merged.matchedDateKey, referenceCalendar)
                return DailyOutageSchedule(
                    profileId = profile.id,
                    dateIso = resolvedDateIso,
                    halfHourSlots = merged.slots,
                    updatedAtEpochMillis = System.currentTimeMillis(),
                    sourceLevel = DataSourceLevel.HTML_FALLBACK,
                    statusNote = "${profile.provider.displayName} • Спецграфик г. ${profile.city} (${profile.queue})",
                    effectiveFromSlot = merged.effectiveFromSlot,
                    hasExplicitFullDayCoverage = merged.hasExplicitFullDayCoverage
                )
            }
        }

        // Шаг 2.3: Поиск общих текстовых объявлений по очереди в порядке публикации (сверху вниз)
        // с объединением частичных дневных изменений ("з 09:20 до 24:00") и полного графика ("з 00:00 до 24:00") за сутки
        val cleanedGeneralText = stripOtherCitySections(fullText, profile.city)
        val generalBlocks = splitIntoAnnouncementBlocks(cleanedGeneralText)
        parseMergedAnnouncementsFromBlocks(
            blocks = generalBlocks,
            normalizedQueue = normalizedQueue,
            referenceCalendar = referenceCalendar,
            strictDateMatch = false
        )?.let { merged ->
            val resolvedDateIso = resolveDateIsoFromKey(merged.matchedDateKey, referenceCalendar)
            return DailyOutageSchedule(
                profileId = profile.id,
                dateIso = resolvedDateIso,
                halfHourSlots = merged.slots,
                updatedAtEpochMillis = System.currentTimeMillis(),
                sourceLevel = DataSourceLevel.HTML_FALLBACK,
                statusNote = "${profile.provider.displayName} • ${profile.city} • Черга ${profile.queue}",
                effectiveFromSlot = merged.effectiveFromSlot,
                hasExplicitFullDayCoverage = merged.hasExplicitFullDayCoverage
            )
        }

        return null
    }

    /**
     * Извлекает из той же HTML-страницы предзагруженный график на СЛЕДУЮЩИЙ день (завтра),
     * если оператор уже опубликовал вечернее объявление с завтрашней датой.
     */
    fun parseNextDayHtml(
        html: String,
        profile: ScheduleProfile,
        referenceCalendar: Calendar = Calendar.getInstance()
    ): DailyOutageSchedule? {
        if (html.isBlank()) return null
        val doc: Document = Jsoup.parse(html)
        val normalizedQueue = normalizeQueueKey(profile.queue)
        val tomorrowCal = tomorrowCalendar(referenceCalendar)
        val tomorrowIso = formatIsoDate(tomorrowCal)

        for (script in doc.select("script")) {
            val scriptData = script.data()
            if (scriptData.contains("GPV", ignoreCase = true) ||
                scriptData.contains("schedule", ignoreCase = true) ||
                scriptData.contains(normalizedQueue)
            ) {
                extractEmbeddedJsonObjects(scriptData).forEach { candidateJson ->
                    parseNextDayApiJson(candidateJson, profile, referenceCalendar)?.let { parsed ->
                        return parsed.copy(
                            dateIso = tomorrowIso,
                            sourceLevel = DataSourceLevel.HTML_FALLBACK,
                            statusNote = "${profile.provider.displayName} • HTML Script Parser"
                        )
                    }
                }
            }
        }

        val fullText = doc.wholeText()
        val cityBlocks = extractCitySpecificBlocks(fullText, profile.city)
        if (cityBlocks.isNotEmpty()) {
            parseMergedAnnouncementsFromBlocks(
                blocks = cityBlocks,
                normalizedQueue = normalizedQueue,
                referenceCalendar = tomorrowCal,
                strictDateMatch = true
            )?.let { merged ->
                return DailyOutageSchedule(
                    profileId = profile.id,
                    dateIso = tomorrowIso,
                    halfHourSlots = merged.slots,
                    updatedAtEpochMillis = System.currentTimeMillis(),
                    sourceLevel = DataSourceLevel.HTML_FALLBACK,
                    statusNote = "${profile.provider.displayName} • Спецграфик г. ${profile.city} (${profile.queue})",
                    effectiveFromSlot = merged.effectiveFromSlot,
                    hasExplicitFullDayCoverage = merged.hasExplicitFullDayCoverage
                )
            }
        }

        val cleanedGeneralText = stripOtherCitySections(fullText, profile.city)
        val generalBlocks = splitIntoAnnouncementBlocks(cleanedGeneralText)
        parseMergedAnnouncementsFromBlocks(
            blocks = generalBlocks,
            normalizedQueue = normalizedQueue,
            referenceCalendar = tomorrowCal,
            strictDateMatch = true
        )?.let { merged ->
            return DailyOutageSchedule(
                profileId = profile.id,
                dateIso = tomorrowIso,
                halfHourSlots = merged.slots,
                updatedAtEpochMillis = System.currentTimeMillis(),
                sourceLevel = DataSourceLevel.HTML_FALLBACK,
                statusNote = "${profile.provider.displayName} • ${profile.city} • Черга ${profile.queue}",
                effectiveFromSlot = merged.effectiveFromSlot,
                hasExplicitFullDayCoverage = merged.hasExplicitFullDayCoverage
            )
        }

        return null
    }

    /**
     * Разбирает строку с диапазонами времени отключений (например: "Черга 3.1: 06:00-09:30, 16:00-20:00")
     * в 48 получасовых слотов суток.
     */
    fun parseTimeRangesFromText(text: String): List<PowerState>? {
        val matches = timeRangeRegex.findAll(text).toList()
        if (matches.isEmpty()) return null

        val slots = MutableList(48) { PowerState.ON }
        var appliedAny = false

        for (match in matches) {
            val sh = match.groupValues[1].toIntOrNull() ?: continue
            val sm = match.groupValues[2].toIntOrNull() ?: continue
            val eh = match.groupValues[3].toIntOrNull() ?: continue
            val em = match.groupValues[4].toIntOrNull() ?: continue

            if (sh !in 0..24 || eh !in 0..24 || sm !in 0..59 || em !in 0..59) continue

            val startSlot = ((sh * 60 + sm) / 30).coerceIn(0, 48)
            val rawEndMinutes = if (eh == 0 && em == 0 && sh > 0) 24 * 60 else (eh * 60 + em)
            val endSlot = ((rawEndMinutes + 29) / 30).coerceIn(0, 48)

            if (endSlot > startSlot) {
                for (i in startSlot until endSlot) {
                    slots[i] = PowerState.OFF
                }
                appliedAny = true
            } else if (endSlot < startSlot) {
                // Переход через полночь (например 22:00 - 02:00)
                for (i in startSlot until 48) slots[i] = PowerState.OFF
                for (i in 0 until endSlot) slots[i] = PowerState.OFF
                appliedAny = true
            }
        }

        return if (appliedAny) slots else null
    }

    private fun splitIntoAnnouncementBlocks(sourceText: String): List<String> {
        val starts = announcementStartRegex.findAll(sourceText).map { it.range.first }.toList()
        if (starts.isEmpty()) {
            return listOf(sourceText)
        }

        val blocks = mutableListOf<String>()
        val firstStart = starts.first()
        if (firstStart > 0) {
            val prefix = sourceText.substring(0, firstStart).trim()
            if (prefix.isNotEmpty()) {
                blocks.add(prefix)
            }
        }

        for (i in starts.indices) {
            val blockStart = starts[i]
            val blockEnd = if (i + 1 < starts.size) starts[i + 1] else sourceText.length
            val chunk = sourceText.substring(blockStart, blockEnd).trim()
            if (chunk.isNotEmpty()) {
                blocks.add(chunk)
            }
        }
        return blocks
    }

    private fun parseMergedAnnouncementsFromBlocks(
        blocks: List<String>,
        normalizedQueue: String,
        referenceCalendar: Calendar,
        strictDateMatch: Boolean = false
    ): MergedScheduleSlots? {
        val parsedAnnouncements = blocks.mapNotNull { block ->
            parseSingleAnnouncementBlock(block, normalizedQueue)
        }
        if (parsedAnnouncements.isEmpty()) return null

        val targetKey = formatDateKey(
            day = referenceCalendar.get(Calendar.DAY_OF_MONTH),
            month = referenceCalendar.get(Calendar.MONTH) + 1
        )

        val selectedDateKey = when {
            parsedAnnouncements.any { it.dateKey == targetKey } -> targetKey
            strictDateMatch -> return null
            else -> parsedAnnouncements.first().dateKey
        }

        val sameDayAnnouncements = if (selectedDateKey != null) {
            parsedAnnouncements.filter { it.dateKey == selectedDateKey }
        } else {
            parsedAnnouncements
        }
        if (sameDayAnnouncements.isEmpty()) return null

        val mergedSlots = MutableList(48) { PowerState.ON }
        var coveredFromSlot = 48
        var explicitFullDay = false

        // Проходим сверху вниз (от самого свежего изменения к базовому утреннему графику 00:00–24:00):
        // каждое объявление заполняет свой диапазон [effectiveStartSlot .. coveredFromSlot),
        // а всё, что было ДО его начала (уже прошедшие часы суток), дозаполняется из предыдущего графика того же дня.
        for (ann in sameDayAnnouncements) {
            val start = ann.effectiveStartSlot.coerceIn(0, 48)
            val end = minOf(coveredFromSlot, ann.effectiveEndSlot.coerceIn(0, 48))
            if (start < end) {
                for (slot in start until end) {
                    mergedSlots[slot] = ann.slots[slot]
                }
                coveredFromSlot = start
                if (ann.hasExplicitWindow && start == 0 && ann.effectiveEndSlot >= 48) {
                    explicitFullDay = true
                }
            }
            if (coveredFromSlot <= 0) {
                if (ann.hasExplicitWindow) {
                    explicitFullDay = true
                }
                break
            }
        }

        return MergedScheduleSlots(
            slots = mergedSlots,
            effectiveFromSlot = coveredFromSlot.coerceIn(0, 47),
            hasExplicitFullDayCoverage = explicitFullDay && coveredFromSlot == 0,
            matchedDateKey = selectedDateKey
        )
    }

    private fun parseSingleAnnouncementBlock(
        block: String,
        normalizedQueue: String
    ): ParsedAnnouncement? {
        val firstQueueMatch = anyQueueHeaderRegex.find(block)
        val headerText = if (firstQueueMatch != null) {
            block.substring(0, firstQueueMatch.range.first)
        } else {
            block
        }
        val bodyText = if (firstQueueMatch != null) {
            block.substring(firstQueueMatch.range.first)
        } else {
            block
        }

        // Извлекаем интервалы конкретной очереди пользователя внутри данного объявления
        val queueSlices = extractQueueSlicesFromBlock(bodyText, normalizedQueue)
        val slotsForQueue: List<PowerState> = when {
            queueSlices.isNotEmpty() -> {
                val sliceWithRanges = queueSlices.firstNotNullOfOrNull { parseTimeRangesFromText(it) }
                when {
                    sliceWithRanges != null -> sliceWithRanges
                    queueSlices.any { noOutagePhraseRegex.containsMatchIn(it) } -> List(48) { PowerState.ON }
                    else -> return null
                }
            }
            // Если это сводка ГПВ "відключення наступних черг" на часть дня, и другие очереди в ней перечислены,
            // а наша очередь отсутствует — значит в этом окне для нашей очереди отключений нет (свет есть).
            headerText.contains("відключення наступних черг", ignoreCase = true) &&
                parseTimeRangesFromText(bodyText) != null -> {
                List(48) { PowerState.ON }
            }
            else -> return null
        }

        val dateKey = extractDateKey(headerText)

        // Определяем окно действия объявления (например, "з 09:20 до 24:00" -> слоты 18..48)
        val windowMatch = headerEffectiveWindowRegex.find(headerText)
        var effectiveStartSlot = 0
        var effectiveEndSlot = 48
        var hasExplicitWindow = false

        if (windowMatch != null) {
            val sh = windowMatch.groupValues[1].toIntOrNull()
            val sm = windowMatch.groupValues[2].toIntOrNull()
            val eh = windowMatch.groupValues[3].toIntOrNull()
            val em = windowMatch.groupValues[4].toIntOrNull()
            if (sh != null && sm != null && eh != null && em != null &&
                sh in 0..24 && eh in 0..24 && sm in 0..59 && em in 0..59
            ) {
                effectiveStartSlot = ((sh * 60 + sm) / 30).coerceIn(0, 48)
                val rawEndMinutes = if (eh == 0 && em == 0 && sh > 0) 24 * 60 else (eh * 60 + em)
                effectiveEndSlot = ((rawEndMinutes + 29) / 30).coerceIn(0, 48)
                if (effectiveEndSlot <= effectiveStartSlot) {
                    effectiveEndSlot = 48
                }
                hasExplicitWindow = true
            }
        } else if (headerText.contains("змін", ignoreCase = true)) {
            // Если в шапке написано "про зміни у ГПВ", но без явного "з HH:MM до 24:00",
            // берём самый ранний старт среди всех очередей в этом блоке изменений.
            earliestStartSlotInText(bodyText)?.let { inferredStart ->
                if (inferredStart in 1..47) {
                    effectiveStartSlot = inferredStart
                }
            }
        }

        return ParsedAnnouncement(
            dateKey = dateKey,
            effectiveStartSlot = effectiveStartSlot,
            effectiveEndSlot = effectiveEndSlot,
            hasExplicitWindow = hasExplicitWindow,
            slots = slotsForQueue
        )
    }

    private fun earliestStartSlotInText(text: String): Int? {
        var minSlot: Int? = null
        for (match in timeRangeRegex.findAll(text)) {
            val sh = match.groupValues[1].toIntOrNull() ?: continue
            val sm = match.groupValues[2].toIntOrNull() ?: continue
            if (sh !in 0..24 || sm !in 0..59) continue
            val slot = ((sh * 60 + sm) / 30).coerceIn(0, 48)
            if (minSlot == null || slot < minSlot) {
                minSlot = slot
            }
        }
        return minSlot
    }

    private fun extractDateKey(headerText: String): String? {
        verbalDateRegex.find(headerText)?.let { match ->
            val day = match.groupValues[1].toIntOrNull()
            val monthName = match.groupValues[2].lowercase()
            val month = verbalMonthMap[monthName]
            if (day != null && month != null && day in 1..31) {
                return formatDateKey(day, month)
            }
        }
        numericDateRegex.find(headerText)?.let { match ->
            val day = match.groupValues[1].toIntOrNull()
            val month = match.groupValues[2].toIntOrNull()
            if (day != null && month != null && day in 1..31 && month in 1..12) {
                return formatDateKey(day, month)
            }
        }
        return null
    }

    private fun formatDateKey(day: Int, month: Int): String = "%02d-%02d".format(day, month)

    private fun parseHourlyMapObject(obj: JsonObject): List<PowerState>? {
        // Формат ДТЭК: ключи "1".."24" (или "0".."23"), значения:
        // "yes" (свет есть), "no" (света нет), "first" (первая половина часа без света), "second" (вторая половина без света)
        val oneBasedKeys = (1..24).count { obj.containsKey(it.toString()) }
        val zeroBasedKeys = (0..23).count { obj.containsKey(it.toString()) }

        if (oneBasedKeys < 12 && zeroBasedKeys < 12) {
            val slotsArray = (obj["slots"] ?: obj["hours"]) as? JsonArray ?: return null
            return parseSlotsJsonArray(slotsArray)
        }

        val isOneBased = oneBasedKeys >= zeroBasedKeys
        val result = MutableList(48) { PowerState.ON }

        for (hour in 0..23) {
            val key = if (isOneBased) (hour + 1).toString() else hour.toString()
            val value = (obj[key] as? JsonPrimitive)?.content?.lowercase()?.trim() ?: continue
            val firstHalfIndex = hour * 2
            val secondHalfIndex = hour * 2 + 1

            when (value) {
                "no", "off", "false", "0", "outage", "mno" -> {
                    result[firstHalfIndex] = PowerState.OFF
                    result[secondHalfIndex] = PowerState.OFF
                }
                "first", "mfirst", "first_half" -> {
                    result[firstHalfIndex] = PowerState.OFF
                    result[secondHalfIndex] = PowerState.ON
                }
                "second", "msecond", "second_half" -> {
                    result[firstHalfIndex] = PowerState.ON
                    result[secondHalfIndex] = PowerState.OFF
                }
                else -> {
                    result[firstHalfIndex] = PowerState.ON
                    result[secondHalfIndex] = PowerState.ON
                }
            }
        }
        return result
    }

    private fun parseSlotsJsonArray(array: JsonArray): List<PowerState>? {
        if (array.size != 24 && array.size != 48) return null
        val mapped = array.map { elem ->
            val raw = (elem as? JsonPrimitive)?.content?.lowercase()?.trim().orEmpty()
            if (raw in setOf("0", "false", "off", "no", "dark", "outage")) {
                PowerState.OFF
            } else {
                PowerState.ON
            }
        }
        return if (mapped.size == 48) {
            mapped
        } else {
            mapped.flatMap { listOf(it, it) }
        }
    }

    private fun parseHtmlTableForQueue(doc: Document, normalizedQueue: String): List<PowerState>? {
        for (row in doc.select("tr")) {
            val cells = row.select("td, th")
            if (cells.size < 25) continue
            val headerText = cells.first()?.text()?.trim().orEmpty()
            if (!containsQueueMention(headerText, normalizedQueue) &&
                normalizeQueueKey(headerText) != normalizedQueue
            ) {
                continue
            }

            val hourCells = cells.drop(1)
            if (hourCells.size >= 48) {
                return List(48) { idx -> classifyTableCell(hourCells[idx].className(), hourCells[idx].text()) }
            } else if (hourCells.size >= 24) {
                val slots = MutableList(48) { PowerState.ON }
                for (h in 0 until 24) {
                    val cell = hourCells[h]
                    val cls = cell.className().lowercase()
                    val txt = cell.text().lowercase()
                    when {
                        cls.contains("first") -> {
                            slots[h * 2] = PowerState.OFF
                            slots[h * 2 + 1] = PowerState.ON
                        }
                        cls.contains("second") -> {
                            slots[h * 2] = PowerState.ON
                            slots[h * 2 + 1] = PowerState.OFF
                        }
                        else -> {
                            val state = classifyTableCell(cls, txt)
                            slots[h * 2] = state
                            slots[h * 2 + 1] = state
                        }
                    }
                }
                return slots
            }
        }
        return null
    }

    private fun classifyTableCell(className: String, text: String): PowerState {
        val combined = "$className $text".lowercase()
        return if (
            combined.contains("scheduled") ||
            combined.contains("outage") ||
            combined.contains("off") ||
            combined.contains("no-light") ||
            combined.contains("blackout") ||
            combined.contains("відкл") ||
            text.trim() == "-" ||
            text.trim() == "0"
        ) {
            PowerState.OFF
        } else {
            PowerState.ON
        }
    }

    private fun findQueueObjectForDate(
        element: JsonElement,
        normalizedQueue: String,
        targetDateIso: String,
        strictDateMatch: Boolean
    ): Pair<JsonObject, String?>? {
        val epochCandidates = mutableListOf<Pair<String, JsonObject>>()
        collectEpochDatedQueueObjects(element, normalizedQueue, null, epochCandidates)

        if (epochCandidates.isNotEmpty()) {
            epochCandidates.firstOrNull { it.first == targetDateIso }?.let { (iso, obj) ->
                return obj to iso
            }
            if (strictDateMatch) return null
            // Если в fact.data несколько дат, но ни одна не совпала с targetDateIso, возвращаем реальную дату первой записи,
            // а если запись всего одна (например, в изолированном тестовом JSON без реальной текущей даты) — сохраняем её дату
            val first = epochCandidates.first()
            return first.second to (if (epochCandidates.size > 1) first.first else null)
        }

        if (strictDateMatch) return null
        return findQueueObject(element, normalizedQueue)?.let { it to null }
    }

    private fun collectEpochDatedQueueObjects(
        element: JsonElement,
        normalizedQueue: String,
        activeEpochDateIso: String?,
        out: MutableList<Pair<String, JsonObject>>
    ) {
        when (element) {
            is JsonObject -> {
                for ((key, value) in element) {
                    val epochDateIso = parseEpochKeyToIsoDate(key) ?: activeEpochDateIso
                    val normalizedKey = normalizeQueueKey(key.removePrefix("GPV").removePrefix("gpv"))
                    if (normalizedKey == normalizedQueue && value is JsonObject && epochDateIso != null) {
                        out.add(epochDateIso to value)
                    } else {
                        collectEpochDatedQueueObjects(value, normalizedQueue, epochDateIso, out)
                    }
                }
            }
            is JsonArray -> {
                for (item in element) {
                    collectEpochDatedQueueObjects(item, normalizedQueue, activeEpochDateIso, out)
                }
            }
            else -> Unit
        }
    }

    private fun parseEpochKeyToIsoDate(key: String): String? {
        val num = key.trim().toLongOrNull() ?: return null
        val millis = when (num) {
            in 1_500_000_000L..2_600_000_000L -> num * 1_000L
            in 1_500_000_000_000L..2_600_000_000_000L -> num
            else -> return null
        }
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        return formatIsoDate(cal)
    }

    private fun formatIsoDate(calendar: Calendar): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(calendar.time)

    private fun tomorrowCalendar(referenceCalendar: Calendar): Calendar =
        (referenceCalendar.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, 1)
        }

    private fun resolveDateIsoFromKey(
        matchedDateKey: String?,
        referenceCalendar: Calendar
    ): String {
        if (matchedDateKey == null) return formatIsoDate(referenceCalendar)
        val parts = matchedDateKey.split('-')
        val day = parts.getOrNull(0)?.toIntOrNull() ?: return formatIsoDate(referenceCalendar)
        val month = parts.getOrNull(1)?.toIntOrNull() ?: return formatIsoDate(referenceCalendar)

        val refYear = referenceCalendar.get(Calendar.YEAR)
        val refMonth = referenceCalendar.get(Calendar.MONTH) + 1
        val resolvedYear = when {
            refMonth == 12 && month == 1 -> refYear + 1
            refMonth == 1 && month == 12 -> refYear - 1
            else -> refYear
        }
        return "%04d-%02d-%02d".format(Locale.US, resolvedYear, month, day)
    }

    private fun findQueueObject(element: JsonElement, normalizedQueue: String): JsonObject? {
        when (element) {
            is JsonObject -> {
                for ((key, value) in element) {
                    val normalizedKey = normalizeQueueKey(key.removePrefix("GPV").removePrefix("gpv"))
                    if (normalizedKey == normalizedQueue && value is JsonObject) {
                        return value
                    }
                }
                for ((_, value) in element) {
                    findQueueObject(value, normalizedQueue)?.let { return it }
                }
            }
            is JsonArray -> {
                for (item in element) {
                    if (item is JsonObject) {
                        val q = (item["queue"] ?: item["group"] ?: item["cherga"]) as? JsonPrimitive
                        if (q != null && normalizeQueueKey(q.content) == normalizedQueue) {
                            return item
                        }
                    }
                    findQueueObject(item, normalizedQueue)?.let { return it }
                }
            }
            else -> Unit
        }
        return null
    }

    private fun extractTextForQueueFromJson(element: JsonElement, normalizedQueue: String): String? {
        when (element) {
            is JsonObject -> {
                for ((key, value) in element) {
                    if (normalizeQueueKey(key) == normalizedQueue && value is JsonPrimitive) {
                        return value.content
                    }
                    extractTextForQueueFromJson(value, normalizedQueue)?.let { return it }
                }
            }
            is JsonArray -> {
                for (item in element) {
                    extractTextForQueueFromJson(item, normalizedQueue)?.let { return it }
                }
            }
            else -> Unit
        }
        return null
    }

    private fun extractEmbeddedJsonObjects(script: String): List<String> {
        val results = mutableListOf<String>()
        var depth = 0
        var startIdx = -1
        var inString = false
        var escape = false

        for (i in script.indices) {
            val ch = script[i]
            if (escape) {
                escape = false
                continue
            }
            if (ch == '\\' && inString) {
                escape = true
                continue
            }
            if (ch == '"') {
                inString = !inString
                continue
            }
            if (inString) continue

            if (ch == '{') {
                if (depth == 0) startIdx = i
                depth++
            } else if (ch == '}') {
                depth--
                if (depth == 0 && startIdx >= 0) {
                    val candidate = script.substring(startIdx, i + 1)
                    if (candidate.length > 30) {
                        results.add(candidate)
                    }
                    startIdx = -1
                }
            }
        }
        return results
    }

    /**
     * Ищет на странице все специальные объявления именно для выбранного города
     * (например, "м. ПАВЛОГРАД", "м. ЖОВТІ ВОДИ", "м. ВІЛЬНОГІРСЬК") в порядке публикации сверху вниз.
     */
    private fun extractCitySpecificBlocks(
        fullText: String,
        cityName: String
    ): List<String> {
        val cityOption = CityDirectory.resolveCity(cityName)
        val candidates = buildList {
            if (cityOption != null) {
                add(cityOption.nameUk)
                add(cityOption.displayName)
            } else if (cityName.isNotBlank()) {
                add(cityName.trim())
            }
        }.distinct()

        if (candidates.isEmpty()) return emptyList()

        val cityHeaderPattern = candidates.joinToString("|") { Regex.escape(it) }
        val sectionStartRegex = Regex(
            """Шановні\s+(?:мешканці|споживачі)[^!\n]{0,40}?(?:м\.|міста|г\.)\s*(?:$cityHeaderPattern)""",
            RegexOption.IGNORE_CASE
        )
        val nextAnnouncementRegex = Regex(
            """📢|Шановні\s+(?:мешканці|споживачі)""",
            RegexOption.IGNORE_CASE
        )

        val blocks = mutableListOf<String>()
        for (headerMatch in sectionStartRegex.findAll(fullText)) {
            val headerStart = headerMatch.range.first
            val afterHeader = headerMatch.range.last + 1
            if (afterHeader >= fullText.length) continue
            val rest = fullText.substring(afterHeader)
            val endOffset = nextAnnouncementRegex.find(rest)?.range?.first ?: minOf(rest.length, 1500)
            blocks.add(fullText.substring(headerStart, afterHeader + endOffset))
        }
        return blocks
    }

    /**
     * Вырезает из текста объявления, адресованные другим конкретным городам ("Шановні мешканці м. ПАВЛОГРАД..."),
     * чтобы при выборе г. Днепр случайно не захватить спецграфик Павлограда.
     */
    private fun stripOtherCitySections(fullText: String, selectedCity: String): String {
        val citySectionRegex = Regex(
            """Шановні\s+(?:мешканці|споживачі)[^!\n]{0,40}?(?:м\.|міста|г\.)[\s\S]{0,1200}?(?=📢|Шановні\s+(?:мешканці|споживачі)|##|$)""",
            RegexOption.IGNORE_CASE
        )
        val cityOption = CityDirectory.resolveCity(selectedCity)
        val ukName = (cityOption?.nameUk ?: selectedCity).lowercase()

        return citySectionRegex.replace(fullText) { matchResult ->
            if (ukName.isNotBlank() && matchResult.value.lowercase().contains(ukName)) {
                matchResult.value
            } else {
                "\n"
            }
        }
    }

    /**
     * Извлекает из блока объявления фрагменты текста, относящиеся исключительно к нужной очереди `normalizedQueue`
     * (например `1.1`), обрезая до начала следующей очереди или конца объявления.
     * Поддерживает слипшийся формат ЦЭК вида `"Черга 1.112:00-19:0022:30-24:00"`.
     */
    private fun extractQueueSlicesFromBlock(sourceText: String, normalizedQueue: String): List<String> {
        val escaped = Regex.escape(normalizedQueue)
        val altComma = Regex.escape(normalizedQueue.replace('.', ','))

        val targetStartRegex = Regex(
            """(?:підчерг[аиу]|подочеред[ьи]|черг[аиу]|груп[аиу]|очеред[ьи]|gpv)\s*[:№#-]?\s*($escaped|$altComma)(?=\D|\d{2}[:.])|(?:^|\s|📌|🔹)($escaped|$altComma)\s*(?:підчерг[аиу]|подочеред[ьи]|черг[аиу]|груп[аиу]|очеред[ьи])|(?:^|[\n\r•▪▫📌🔹])\s*($escaped|$altComma)\s*:(?=\s*(?:з|с|від|\d{1,2}[:.]|без|не\s))""",
            RegexOption.IGNORE_CASE
        )

        val anyNextQueueRegex = Regex(
            """(?:підчерг[аиу]|подочеред[ьи]|черг[аиу]|груп[аиу]|очеред[ьи]|gpv)\s*[:№#-]?\s*\d{1,2}[.,]\d|\d{1,2}[.,]\d\s*(?:підчерг[аиу]|подочеред[ьи]|черг[аиу]|груп[аиу]|очеред[ьи])|(?:^|[\n\r•▪▫📌🔹])\s*\d{1,2}[.,]\d\s*:|Попереджаємо|Шановні|Дякуємо|📢|Повідомляємо""",
            RegexOption.IGNORE_CASE
        )

        val slices = mutableListOf<String>()

        for (match in targetStartRegex.findAll(sourceText)) {
            val contentStart = match.range.last + 1
            if (contentStart >= sourceText.length) continue
            val tail = sourceText.substring(contentStart, minOf(sourceText.length, contentStart + 220))
            val nextBoundary = anyNextQueueRegex.find(tail)?.range?.first ?: tail.length
            val isolatedQueueSlice = tail.substring(0, nextBoundary).trim()
            if (isolatedQueueSlice.isNotEmpty()) {
                slices.add(isolatedQueueSlice)
            }
        }

        return slices
    }

    /**
     * Извлекает полный список доступных очередей из JSON-ответа провайдера
     * (например, `"1.1".."60.1"` в г. Киев, `"1.1".."18.1"` в ДТЭК Днепр, `"1.1".."6.2"` в ЦЭК или `GPV1.1..GPV6.2`).
     */
    fun extractAvailableQueuesFromJson(rawJson: String): List<String> {
        val root = runCatching { lenientJson.parseToJsonElement(rawJson) }.getOrNull() ?: return emptyList()
        val found = LinkedHashSet<String>()
        collectQueueKeysFromJsonElement(root, found)
        return PowerProvider.sortQueueKeys(found)
    }

    private fun collectQueueKeysFromJsonElement(element: JsonElement, acc: MutableSet<String>) {
        when (element) {
            is JsonObject -> {
                for ((rawKey, value) in element) {
                    val cleaned = normalizeQueueKey(rawKey.removePrefix("GPV").removePrefix("gpv"))
                    if (cleaned.matches(Regex("""^\d{1,2}\.\d{1,2}$""")) && value is JsonObject) {
                        acc.add(cleaned)
                    } else if (value is JsonObject || value is JsonArray) {
                        collectQueueKeysFromJsonElement(value, acc)
                    }
                }
            }
            is JsonArray -> {
                for (item in element) {
                    collectQueueKeysFromJsonElement(item, acc)
                }
            }
            else -> Unit
        }
    }

    /**
     * Извлекает список всех очередей, опубликованных на HTML-странице провайдера
     * (как из встроенных `<script>` JSON-блоков `DisconSchedule.fact`, так и из текстовых блоков / таблиц).
     */
    fun extractAvailableQueuesFromHtml(html: String): List<String> {
        if (html.isBlank()) return emptyList()
        val doc: Document = Jsoup.parse(html)
        val found = LinkedHashSet<String>()

        for (script in doc.select("script")) {
            val scriptData = script.data()
            if (scriptData.contains("GPV", ignoreCase = true) ||
                scriptData.contains("schedule", ignoreCase = true)
            ) {
                for (candidateJson in extractEmbeddedJsonObjects(scriptData)) {
                    found.addAll(extractAvailableQueuesFromJson(candidateJson))
                }
            }
        }

        val fullText = doc.body().wholeText()
        for (match in anyQueueHeaderRegex.findAll(fullText)) {
            val rawQ = match.groupValues.drop(1).firstOrNull { it.isNotBlank() }.orEmpty()
            val cleaned = normalizeQueueKey(rawQ)
            if (cleaned.matches(Regex("""^\d{1,2}\.\d{1,2}$"""))) {
                found.add(cleaned)
            }
        }

        for (row in doc.select("tr")) {
            val firstCell = row.select("td, th").firstOrNull()?.text()?.trim().orEmpty()
            val cleaned = normalizeQueueKey(firstCell)
            if (cleaned.matches(Regex("""^\d{1,2}\.\d{1,2}$"""))) {
                found.add(cleaned)
            }
        }

        return PowerProvider.sortQueueKeys(found)
    }

    private fun containsQueueMention(text: String, normalizedQueue: String): Boolean {
        val escaped = Regex.escape(normalizedQueue)
        val altComma = Regex.escape(normalizedQueue.replace('.', ','))
        val pattern = Regex(
            """(?:підчерг[аиу]|подочеред[ьи]|черг[аиу]|груп[аиу]|очеред[ьи]|gpv|^|\s)($escaped|$altComma)(?=\D|\d{2}[:.]|$)""",
            RegexOption.IGNORE_CASE
        )
        return pattern.containsMatchIn(text)
    }

    private fun normalizeQueueKey(raw: String): String {
        return raw.trim()
            .lowercase()
            .replace("підчерга", "")
            .replace("подочередь", "")
            .replace("черга", "")
            .replace("очередь", "")
            .replace("група", "")
            .replace(',', '.')
            .replace(":", "")
            .replace(" ", "")
    }
}
