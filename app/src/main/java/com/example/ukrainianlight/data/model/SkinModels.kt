package com.example.ukrainianlight.data.model

import kotlinx.serialization.Serializable
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Идентификатор оформления (скина) приложения и виджета рабочего стола.
 * По умолчанию используется `CLASSIC` (существующий ламповый 24-часовой циферблат).
 */
@Serializable
enum class SkinId(
    val specCode: String,
    val title: String,
    val audienceBadge: String,
    val description: String,
    val densityMode: DensityMode
) {
    CLASSIC(
        specCode = "skin_01_classic",
        title = "Классический",
        audienceBadge = "По умолчанию",
        description = "Тёмный 24-часовой ламповый циферблат с тёплым янтарным свечением",
        densityMode = DensityMode.STANDARD
    ),
    DYNAMIC_M3(
        specCode = "skin_04_dynamic_m3",
        title = "Молодёжный",
        audienceBadge = "18–30 • Material 3",
        description = "Динамические цвета обоев Android, мягкая дуга текущего окна и капсульные карточки",
        densityMode = DensityMode.ADAPTIVE
    ),
    SIGNAL_PRO(
        specCode = "skin_03_signal_pro",
        title = "Для среднего возраста",
        audienceBadge = "25–45 • Инструментальный",
        description = "Плотный 24ч таймлайн, точный обратный отсчёт и контроль свежести источника",
        densityMode = DensityMode.DENSE
    ),
    SENIOR_60_PLUS(
        specCode = "skin_02_senior_60plus",
        title = "Для пожилых",
        audienceBadge = "60+ • Высокий контраст",
        description = "Крупный шрифт, чтение на солнце без очков, большие кнопки и минимум деталей",
        densityMode = DensityMode.SENIOR
    );

    companion object {
        /** Порядок отображения в переключателе скинов. */
        val displayOrder: List<SkinId> = listOf(
            CLASSIC,
            DYNAMIC_M3,
            SIGNAL_PRO,
            SENIOR_60_PLUS
        )
    }
}

/**
 * Режим информационной плотности интерфейса (меняет набор и иерархию блоков при смене скина).
 */
@Serializable
enum class DensityMode(val label: String) {
    STANDARD("Стандартная"),
    SENIOR("Крупная (60+)"),
    DENSE("Плотная"),
    ADAPTIVE("Адаптивная M3")
}

/**
 * Адаптивные размерные корзины виджета рабочего стола (`2x2`, `3x3`, `4x1`, `4x2`).
 */
enum class WidgetBucket {
    SMALL_2X2,
    MEDIUM_3X3,
    WIDE_4X1,
    LARGE_4X2;

    companion object {
        fun fromDimensionsDp(widthDp: Int, heightDp: Int): WidgetBucket {
            return when {
                heightDp < 118 -> WIDE_4X1
                widthDp < 215 && heightDp < 215 -> SMALL_2X2
                heightDp < 225 && widthDp >= 260 -> LARGE_4X2
                else -> MEDIUM_3X3
            }
        }
    }
}

/**
 * Обязательные состояния данных графика и синхронизации во всех скинах.
 */
enum class ScheduleDataState(
    val shortBadge: String,
    val statusTitle: String
) {
    ACTIVE(
        shortBadge = "Актуально",
        statusTitle = "График актуален"
    ),
    STALE(
        shortBadge = "Устарело",
        statusTitle = "Требуется обновление графика"
    ),
    OFFLINE(
        shortBadge = "Офлайн",
        statusTitle = "Офлайн-кэш • нет связи с сервером"
    ),
    ERROR(
        shortBadge = "Ошибка",
        statusTitle = "Ошибка загрузки графика"
    ),
    EMPTY(
        shortBadge = "Нет адреса",
        statusTitle = "Нет добавленных графиков"
    );

    companion object {
        private const val STALE_THRESHOLD_MS = 90L * 60_000L

        fun resolve(
            profile: ScheduleProfile?,
            schedule: DailyOutageSchedule?,
            lastSyncError: String?,
            nowMillis: Long = System.currentTimeMillis()
        ): ScheduleDataState {
            if (profile == null || schedule == null) return EMPTY
            val hasError = !lastSyncError.isNullOrBlank()
            val isOfflineNote = schedule.sourceLevel == DataSourceLevel.LOCAL_CACHE &&
                schedule.statusNote.contains("Офлайн", ignoreCase = true)

            if (isOfflineNote) return OFFLINE
            if (hasError) {
                return if (schedule.updatedAtEpochMillis <= 0L ||
                    schedule.sourceLevel == DataSourceLevel.DEMO_PRESET
                ) {
                    ERROR
                } else {
                    OFFLINE
                }
            }
            if (schedule.updatedAtEpochMillis <= 0L ||
                schedule.sourceLevel == DataSourceLevel.DEMO_PRESET
            ) {
                return STALE
            }
            if (nowMillis - schedule.updatedAtEpochMillis > STALE_THRESHOLD_MS) {
                return STALE
            }
            return ACTIVE
        }
    }
}

/**
 * Непрерывный интервал суток (`00:00 – 24:00`) с вычисленной длительностью и статусом относительно текущего времени.
 */
data class DayScheduleInterval(
    val startSlot: Int,
    val endSlot: Int,
    val state: PowerState,
    val startTimeLabel: String,
    val endTimeLabel: String,
    val rangeLabel: String,
    val durationMinutes: Int,
    val isCurrent: Boolean,
    val isPast: Boolean
)

/**
 * Прогресс текущего окна электроснабжения/отключения (используется для мягкой дуги и прогресс-баров).
 */
data class WindowProgressInfo(
    val currentState: PowerState,
    val windowStartLabel: String,
    val windowEndLabel: String,
    val elapsedMinutes: Int,
    val remainingMinutes: Int?,
    val totalWindowMinutes: Int,
    val windowFractionElapsed: Float,
    val dayFractionElapsed: Float
)

/**
 * Вспомогательные расчёты интервалов, дельт времени и свежести источника для всех 4 скинов.
 */
object ScheduleSkinFormatter {

    fun extractDayIntervals(
        schedule: DailyOutageSchedule,
        now: Calendar = Calendar.getInstance()
    ): List<DayScheduleInterval> {
        val currentSlot = (
            now.get(Calendar.HOUR_OF_DAY) * 2 +
                if (now.get(Calendar.MINUTE) >= 30) 1 else 0
            ).coerceIn(0, 47)

        val result = mutableListOf<DayScheduleInterval>()
        var startSlot = 0
        var runState = schedule.halfHourSlots[0]

        for (slot in 1..47) {
            val s = schedule.halfHourSlots[slot]
            if (s != runState) {
                result.add(buildInterval(startSlot, slot, runState, currentSlot))
                startSlot = slot
                runState = s
            }
        }
        result.add(buildInterval(startSlot, 48, runState, currentSlot))
        return result
    }

    fun upcomingOutageIntervals(
        schedule: DailyOutageSchedule,
        now: Calendar = Calendar.getInstance(),
        maxCount: Int = 2
    ): List<DayScheduleInterval> {
        val allOff = extractDayIntervals(schedule, now).filter { it.state == PowerState.OFF }
        val activeOrFuture = allOff.filter { !it.isPast }
        return (activeOrFuture.ifEmpty { allOff }).take(maxCount)
    }

    fun computeWindowProgress(
        schedule: DailyOutageSchedule,
        now: Calendar = Calendar.getInstance(),
        nextDaySchedule: DailyOutageSchedule? = null
    ): WindowProgressInfo {
        val hour = now.get(Calendar.HOUR_OF_DAY)
        val minute = now.get(Calendar.MINUTE)
        val minuteOfDay = (hour * 60 + minute).coerceIn(0, 1439)
        val dayFraction = (minuteOfDay / 1440f).coerceIn(0f, 1f)

        val intervals = extractDayIntervals(schedule, now)
        val currentInterval = intervals.firstOrNull { it.isCurrent } ?: intervals.first()
        val snapshot = schedule.toDialSnapshot(now, nextDaySchedule)

        val startMin = currentInterval.startSlot * 30
        val endMin = currentInterval.endSlot * 30
        val elapsedInTodayBlock = (minuteOfDay - startMin).coerceAtLeast(0)
        val totalMin = (endMin - startMin).coerceAtLeast(30)
        val fraction = (elapsedInTodayBlock.toFloat() / totalMin.toFloat()).coerceIn(0.04f, 1f)
        val endLabel = when {
            snapshot.nextTransitionTimeLabel == null -> currentInterval.endTimeLabel
            snapshot.isNextTransitionTomorrow -> "завтра ${snapshot.nextTransitionTimeLabel}"
            else -> snapshot.nextTransitionTimeLabel
        }

        return WindowProgressInfo(
            currentState = currentInterval.state,
            windowStartLabel = currentInterval.startTimeLabel,
            windowEndLabel = endLabel,
            elapsedMinutes = elapsedInTodayBlock,
            remainingMinutes = snapshot.minutesUntilNextChange,
            totalWindowMinutes = totalMin,
            windowFractionElapsed = fraction,
            dayFractionElapsed = dayFraction
        )
    }

    /** Табулярный формат обратного отсчёта `ЧЧ:ММ` (например, `02:14` или `00:45`). */
    fun formatDeltaClock(minutesUntilChange: Int?): String {
        if (minutesUntilChange == null || minutesUntilChange <= 0) return "24:00"
        val hours = minutesUntilChange / 60
        val mins = minutesUntilChange % 60
        return "%02d:%02d".format(hours, mins)
    }

    /** Компактная дельта времени (`2ч 14м` или `45 мин`). */
    fun formatDeltaShort(minutesUntilChange: Int?): String {
        if (minutesUntilChange == null || minutesUntilChange <= 0) return "весь день"
        val hours = minutesUntilChange / 60
        val mins = minutesUntilChange % 60
        return when {
            hours > 0 && mins > 0 -> "${hours}ч ${mins}м"
            hours > 0 -> "${hours}ч"
            else -> "${mins} мин"
        }
    }

    /** Развёрнутая человекочитаемая длительность (`2 ч 14 мин`). */
    fun formatDurationReadable(minutes: Int): String {
        val hours = minutes / 60
        val mins = minutes % 60
        return when {
            hours > 0 && mins > 0 -> "$hours ч $mins мин"
            hours > 0 -> "$hours ч"
            else -> "$mins мин"
        }
    }

    /** Возраст последней синхронизации (`только что`, `12м назад`, `1ч 05м`, `ожидание`). */
    fun formatSyncAge(updatedAtEpochMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        if (updatedAtEpochMillis <= 0L) return "ожидание"
        val diffMin = ((nowMillis - updatedAtEpochMillis).coerceAtLeast(0L) / 60_000L).toInt()
        return when {
            diffMin < 1 -> "только что"
            diffMin < 60 -> "${diffMin}м назад"
            else -> {
                val h = diffMin / 60
                val m = diffMin % 60
                if (m == 0) "${h}ч назад" else "${h}ч ${m}м"
            }
        }
    }

    fun formatUpdatedClockTime(updatedAtEpochMillis: Long): String {
        if (updatedAtEpochMillis <= 0L) return "--:--"
        return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(updatedAtEpochMillis))
    }

    fun shortSourceCode(sourceLevel: DataSourceLevel): String = when (sourceLevel) {
        DataSourceLevel.API_PRIMARY -> "API L1"
        DataSourceLevel.HTML_FALLBACK -> "HTML L2"
        DataSourceLevel.LOCAL_CACHE -> "КЭШ"
        DataSourceLevel.DEMO_PRESET -> "ШАБЛОН"
    }

    private fun buildInterval(
        startSlot: Int,
        endSlot: Int,
        state: PowerState,
        currentSlot: Int
    ): DayScheduleInterval {
        val startLabel = slotToTimeLabel(startSlot)
        val endLabel = slotToTimeLabel(endSlot)
        return DayScheduleInterval(
            startSlot = startSlot,
            endSlot = endSlot,
            state = state,
            startTimeLabel = startLabel,
            endTimeLabel = endLabel,
            rangeLabel = "$startLabel – $endLabel",
            durationMinutes = (endSlot - startSlot) * 30,
            isCurrent = currentSlot in startSlot until endSlot,
            isPast = endSlot <= currentSlot
        )
    }

    private fun slotToTimeLabel(slot: Int): String {
        val h = slot / 2
        val m = if (slot % 2 == 1) 30 else 0
        return "%02d:%02d".format(h, m)
    }
}
