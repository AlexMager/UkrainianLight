package com.example.ukrainianlight.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ukrainianlight.data.model.DailyOutageSchedule
import com.example.ukrainianlight.data.model.DayScheduleInterval
import com.example.ukrainianlight.data.model.DialSnapshot
import com.example.ukrainianlight.data.model.PowerState
import com.example.ukrainianlight.data.model.ScheduleDataState
import com.example.ukrainianlight.data.model.ScheduleProfile
import com.example.ukrainianlight.data.model.ScheduleSkinFormatter
import com.example.ukrainianlight.ui.theme.LocalSkinSpec
import com.example.ukrainianlight.ui.theme.SkinSpec
import java.util.Calendar
import kotlin.math.cos
import kotlin.math.sin

private const val TABULAR_NUMBERS = "tnum"

// ============================================================================
// СКИН №2 — ДЛЯ ПОЖИЛЫХ (skin_02_senior_60plus, 60+, высокий контраст)
// ============================================================================

@Composable
fun SeniorOutageContent(
    profiles: List<ScheduleProfile>,
    activeProfile: ScheduleProfile,
    schedule: DailyOutageSchedule,
    snapshot: DialSnapshot,
    dataState: ScheduleDataState,
    lastSyncError: String?,
    isRefreshing: Boolean,
    referenceCalendar: Calendar,
    onSelectProfile: (String) -> Unit,
    onCreateNewProfile: () -> Unit,
    onEditCurrentProfile: () -> Unit,
    onOpenSkinPicker: () -> Unit,
    onRefresh: () -> Unit,
    innerPadding: PaddingValues,
    modifier: Modifier = Modifier
) {
    val spec = LocalSkinSpec.current
    val isPowerOn = snapshot.currentPowerState == PowerState.ON
    val dayIntervals = remember(schedule, referenceCalendar.timeInMillis / 30_000L) {
        ScheduleSkinFormatter.extractDayIntervals(schedule, referenceCalendar)
    }
    val updatedClock = remember(schedule.updatedAtEpochMillis) {
        ScheduleSkinFormatter.formatUpdatedClockTime(schedule.updatedAtEpochMillis)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(spec.appBg)
            .padding(innerPadding)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Шапка: крупное название адреса + крупная кнопка смены оформления (>= 52dp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = activeProfile.title,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = 34.sp
                    ),
                    color = spec.textPrimary
                )
                val subtitle = buildList {
                    if (activeProfile.city.isNotBlank()) add(activeProfile.city)
                    add(activeProfile.provider.shortLabel)
                    add("Черга ${activeProfile.queue}")
                }.joinToString(" • ")
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = spec.textSecondary
                )
            }

            OutlinedButton(
                onClick = onOpenSkinPicker,
                shape = RoundedCornerShape(spec.chipRadius),
                border = androidx.compose.foundation.BorderStroke(2.dp, spec.outline),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = spec.appSurface,
                    contentColor = spec.textPrimary
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                modifier = Modifier.defaultMinSize(minWidth = 56.dp, minHeight = 56.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Palette,
                    contentDescription = "Сменить оформление",
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Вид",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
        }

        // Крупные кнопки переключения между сохранёнными адресами (если их несколько) + "+ Адрес"
        if (profiles.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                profiles.forEach { profile ->
                    val selected = profile.id == activeProfile.id
                    Button(
                        onClick = { onSelectProfile(profile.id) },
                        shape = RoundedCornerShape(spec.chipRadius),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (selected) spec.outline else spec.appSurface,
                            contentColor = if (selected) spec.appSurface else spec.textPrimary
                        ),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 52.dp)
                            .border(
                                width = 2.dp,
                                color = spec.outline,
                                shape = RoundedCornerShape(spec.chipRadius)
                            )
                    ) {
                        Text(
                            text = profile.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }
                OutlinedButton(
                    onClick = onCreateNewProfile,
                    shape = RoundedCornerShape(spec.chipRadius),
                    border = androidx.compose.foundation.BorderStroke(2.dp, spec.outline),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = spec.appSurface,
                        contentColor = spec.textPrimary
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = 52.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Новый",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }
        }

        // Заметная плашка состояния данных (если кэш устарел / офлайн / ошибка)
        if (dataState != ScheduleDataState.ACTIVE) {
            DataFreshnessAlertBanner(
                dataState = dataState,
                spec = spec,
                updatedClock = updatedClock,
                sourceLabel = schedule.sourceLevel.label,
                lastSyncError = lastSyncError,
                largeText = true
            )
        }

        // 2. Главный высококонтрастный баннер статуса (без мелкого циферблата!)
        val statusBg = if (isPowerOn) spec.statusOnBg else spec.statusOffBg
        val statusFg = if (isPowerOn) spec.statusOnFg else spec.statusOffFg

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .border(2.5.dp, statusFg, RoundedCornerShape(spec.appCardRadius)),
            shape = RoundedCornerShape(spec.appCardRadius),
            colors = CardDefaults.cardColors(containerColor = statusBg)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = if (isPowerOn) Icons.Default.Bolt else Icons.Default.FlashOff,
                        contentDescription = null,
                        tint = statusFg,
                        modifier = Modifier.size(40.dp)
                    )
                    Text(
                        text = if (isPowerOn) "СВЕТ ЕСТЬ" else "ОТКЛЮЧЕНИЕ",
                        style = MaterialTheme.typography.headlineLarge.copy(
                            fontWeight = FontWeight.Black,
                            fontSize = 32.sp,
                            lineHeight = 38.sp
                        ),
                        color = statusFg
                    )
                }

                if (snapshot.nextTransitionTimeLabel != null && snapshot.minutesUntilNextChange != null) {
                    val actionTitle = if (isPowerOn) "Отключат" else "Включат"
                    val dayPrefix = if (snapshot.isNextTransitionTomorrow) "завтра " else ""
                    val readableWait = ScheduleSkinFormatter.formatDurationReadable(snapshot.minutesUntilNextChange)
                    Text(
                        text = "$actionTitle ${dayPrefix}в ${snapshot.nextTransitionTimeLabel}",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.ExtraBold,
                            fontFeatureSettings = TABULAR_NUMBERS
                        ),
                        color = spec.textPrimary
                    )
                    Text(
                        text = "Осталось: $readableWait",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = TABULAR_NUMBERS
                        ),
                        color = spec.textSecondary
                    )
                } else if (!isPowerOn) {
                    Text(
                        text = "Отключение до конца дня",
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
                        color = spec.textPrimary
                    )
                    Text(
                        text = "До 24:00 включений не будет",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = spec.textSecondary
                    )
                } else {
                    val hasOutagesToday = schedule.halfHourSlots.any { it == PowerState.OFF }
                    val note = when {
                        schedule.statusNote.contains("Экстренные", ignoreCase = true) ->
                            "Действуют экстренные отключения"
                        hasOutagesToday ->
                            "Свет до конца дня (до 24:00 без отключений)"
                        else ->
                            "Отключений сегодня не запланировано"
                    }
                    Text(
                        text = note,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = spec.textPrimary
                    )
                }
            }
        }

        // 3. Две большие кнопки управления (>= 56 dp): «Обновить» и «Адрес»
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(
                onClick = onRefresh,
                enabled = !isRefreshing,
                shape = RoundedCornerShape(spec.appCardRadius),
                colors = ButtonDefaults.buttonColors(
                    containerColor = spec.accent,
                    contentColor = spec.onAccent
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 60.dp)
            ) {
                if (isRefreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 3.dp,
                        color = spec.onAccent
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Обновить",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
            }

            OutlinedButton(
                onClick = onEditCurrentProfile,
                shape = RoundedCornerShape(spec.appCardRadius),
                border = androidx.compose.foundation.BorderStroke(2.dp, spec.outline),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = spec.appSurface,
                    contentColor = spec.textPrimary
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 60.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Адрес",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
            }
        }

        if (profiles.size == 1) {
            OutlinedButton(
                onClick = onCreateNewProfile,
                shape = RoundedCornerShape(spec.appCardRadius),
                border = androidx.compose.foundation.BorderStroke(2.dp, spec.outline),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = spec.appSurface,
                    contentColor = spec.textPrimary
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 54.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(24.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Добавить ещё один адрес",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
        }

        // 4. Крупный вертикальный список интервалов на весь день
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .border(2.dp, spec.outline, RoundedCornerShape(spec.appCardRadius)),
            shape = RoundedCornerShape(spec.appCardRadius),
            colors = CardDefaults.cardColors(containerColor = spec.appSurface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "Расписание на сегодня (${schedule.dateIso})",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                    color = spec.textPrimary
                )

                dayIntervals.forEach { interval ->
                    SeniorIntervalRow(interval = interval, spec = spec)
                }

                // Метка свежести источника крупным понятным шрифтом
                Text(
                    text = "Проверено в $updatedClock • ${schedule.sourceLevel.label} • ${dataState.shortBadge}",
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = TABULAR_NUMBERS
                    ),
                    color = spec.textSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun SeniorIntervalRow(
    interval: DayScheduleInterval,
    spec: SkinSpec
) {
    val isOn = interval.state == PowerState.ON
    val rowBg = when {
        interval.isCurrent && isOn -> spec.statusOnBg
        interval.isCurrent && !isOn -> spec.statusOffBg
        else -> spec.appBg
    }
    val badgeFg = if (isOn) spec.statusOnFg else spec.statusOffFg
    val borderWidth = if (interval.isCurrent) 2.5.dp else 1.5.dp
    val borderColor = if (interval.isCurrent) badgeFg else spec.outline.copy(alpha = 0.35f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(rowBg)
            .border(borderWidth, borderColor, RoundedCornerShape(12.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = interval.rangeLabel,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.ExtraBold,
                    fontFeatureSettings = TABULAR_NUMBERS
                ),
                color = spec.textPrimary
            )
            if (interval.isCurrent) {
                Text(
                    text = "СЕЙЧАС",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Black),
                    color = badgeFg
                )
            }
        }
        Text(
            text = if (isOn) {
                "Свет есть (${ScheduleSkinFormatter.formatDurationReadable(interval.durationMinutes)})"
            } else {
                "Отключение (${ScheduleSkinFormatter.formatDurationReadable(interval.durationMinutes)})"
            },
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = badgeFg
        )
    }
}

// ============================================================================
// СКИН №3 — ДЛЯ СРЕДНЕГО ВОЗРАСТА (skin_03_signal_pro, 25–45, инструментальный)
// ============================================================================

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SignalProOutageContent(
    profiles: List<ScheduleProfile>,
    activeProfile: ScheduleProfile,
    schedule: DailyOutageSchedule,
    snapshot: DialSnapshot,
    dataState: ScheduleDataState,
    lastSyncError: String?,
    isRefreshing: Boolean,
    referenceCalendar: Calendar,
    onSelectProfile: (String) -> Unit,
    onCreateNewProfile: () -> Unit,
    onEditCurrentProfile: () -> Unit,
    onOpenSkinPicker: () -> Unit,
    onRefresh: () -> Unit,
    innerPadding: PaddingValues,
    modifier: Modifier = Modifier
) {
    val spec = LocalSkinSpec.current
    val isPowerOn = snapshot.currentPowerState == PowerState.ON
    val nowMillis = referenceCalendar.timeInMillis
    val dayIntervals = remember(schedule, nowMillis / 30_000L) {
        ScheduleSkinFormatter.extractDayIntervals(schedule, referenceCalendar)
    }
    val progressInfo = remember(schedule, nowMillis / 30_000L) {
        ScheduleSkinFormatter.computeWindowProgress(schedule, referenceCalendar)
    }
    val syncAge = remember(schedule.updatedAtEpochMillis, nowMillis / 30_000L) {
        ScheduleSkinFormatter.formatSyncAge(schedule.updatedAtEpochMillis, nowMillis)
    }
    val updatedClock = remember(schedule.updatedAtEpochMillis) {
        ScheduleSkinFormatter.formatUpdatedClockTime(schedule.updatedAtEpochMillis)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(spec.appBg)
            .padding(innerPadding)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Компактная инструментальная панель: действия справа и переносящиеся чипы адресов + «+ Адрес»
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                AssistChip(
                    onClick = onCreateNewProfile,
                    shape = RoundedCornerShape(spec.chipRadius),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Добавить адрес",
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text("Адрес") },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onOpenSkinPicker,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Palette,
                            contentDescription = "Сменить скин оформления",
                            tint = spec.accent
                        )
                    }

                    IconButton(
                        onClick = onEditCurrentProfile,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Настроить график",
                            tint = spec.textPrimary
                        )
                    }

                    IconButton(
                        onClick = onRefresh,
                        enabled = !isRefreshing,
                        modifier = Modifier.size(48.dp)
                    ) {
                        if (isRefreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = spec.accent
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Обновить график",
                                tint = spec.accent
                            )
                        }
                    }
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                profiles.forEach { profile ->
                    val selected = profile.id == activeProfile.id
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectProfile(profile.id) },
                        shape = RoundedCornerShape(spec.chipRadius),
                        label = {
                            Text(
                                text = "${profile.title} [${profile.queue}]",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = spec.appSurface,
                            labelColor = spec.textSecondary,
                            selectedContainerColor = spec.appSurfaceElevated,
                            selectedLabelColor = spec.textPrimary
                        ),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                }
            }
        }

        // 2. Телеметрия источника и очереди (Оператор | Очередь | Парсер | Sync Age | Статус данных)
        SignalTelemetryStrip(
            profile = activeProfile,
            schedule = schedule,
            dataState = dataState,
            syncAge = syncAge,
            updatedClock = updatedClock,
            spec = spec
        )

        if (dataState != ScheduleDataState.ACTIVE) {
            DataFreshnessAlertBanner(
                dataState = dataState,
                spec = spec,
                updatedClock = updatedClock,
                sourceLabel = schedule.sourceLevel.label,
                lastSyncError = lastSyncError,
                largeText = false
            )
        }

        // 3. Главный инструментальный блок: статус + крупная табулярная дельта обратного отсчёта (tnum)
        val statusBg = if (isPowerOn) spec.statusOnBg else spec.statusOffBg
        val statusFg = if (isPowerOn) spec.statusOnFg else spec.statusOffFg
        val effectiveDeltaMin = snapshot.minutesUntilNextChange ?: snapshot.minutesUntilEndOfDay.takeIf { it > 0 }
        val deltaClock = ScheduleSkinFormatter.formatDeltaClock(effectiveDeltaMin)

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, statusFg.copy(alpha = 0.55f), RoundedCornerShape(spec.appCardRadius)),
            shape = RoundedCornerShape(spec.appCardRadius),
            colors = CardDefaults.cardColors(containerColor = spec.appSurface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(statusBg)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(statusFg)
                        )
                        Text(
                            text = if (isPowerOn) "ПИТАНИЕ В НОРМЕ" else "ОТКЛЮЧЕНИЕ ГПВ",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = statusFg
                        )
                    }

                    Text(
                        text = "${activeProfile.city} • ${activeProfile.title}",
                        style = MaterialTheme.typography.labelMedium,
                        color = spec.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column {
                        Text(
                            text = when {
                                snapshot.nextTransitionTimeLabel != null ->
                                    if (isPowerOn) "ДО ОТКЛЮЧЕНИЯ" else "ДО ВКЛЮЧЕНИЯ"
                                !isPowerOn -> "ОТКЛЮЧЕНИЕ ДО 24:00"
                                schedule.halfHourSlots.any { it == PowerState.OFF } -> "ДО КОНЦА СУТОК"
                                else -> "СТАБИЛЬНЫЙ РЕЖИМ"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                            color = spec.textSecondary
                        )
                        Text(
                            text = if (effectiveDeltaMin != null) "-$deltaClock" else "24:00",
                            style = MaterialTheme.typography.displayMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = TABULAR_NUMBERS
                            ),
                            color = spec.textPrimary
                        )
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = if (snapshot.isNextTransitionTomorrow) "ЗАВТРА" else "СЛЕД. РУБЕЖ",
                            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                            color = spec.textSecondary
                        )
                        Text(
                            text = snapshot.nextTransitionTimeLabel ?: "24:00",
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = TABULAR_NUMBERS
                            ),
                            color = statusFg
                        )
                    }
                }

                LinearProgressIndicator(
                    progress = { progressInfo.windowFractionElapsed },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = statusFg,
                    trackColor = spec.appSurfaceElevated
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Окно: ${progressInfo.windowStartLabel} → ${progressInfo.windowEndLabel}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_NUMBERS),
                        color = spec.textSecondary
                    )
                    Text(
                        text = "Прошло ${ScheduleSkinFormatter.formatDeltaShort(progressInfo.elapsedMinutes)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_NUMBERS),
                        color = spec.textSecondary
                    )
                }
            }
        }

        // 4. Линейный 24-часовой таймлайн суток (48 получасовых сегментов + маркер текущего времени)
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, spec.outline, RoundedCornerShape(spec.appCardRadius)),
            shape = RoundedCornerShape(spec.appCardRadius),
            colors = CardDefaults.cardColors(containerColor = spec.appSurface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "СУТОЧНЫЙ ГРАФИК 00:00–24:00",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp
                        ),
                        color = spec.textPrimary
                    )
                    Text(
                        text = schedule.dateIso,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            fontFeatureSettings = TABULAR_NUMBERS
                        ),
                        color = spec.textSecondary
                    )
                }

                Linear24hTimelineBar(
                    slots48 = schedule.halfHourSlots,
                    dayFractionElapsed = progressInfo.dayFractionElapsed,
                    onColor = spec.statusOnFg,
                    offColor = spec.statusOffFg,
                    markerColor = spec.textPrimary,
                    barHeight = 22.dp
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    listOf("00", "06", "12", "18", "24").forEach { mark ->
                        Text(
                            text = mark,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontFeatureSettings = TABULAR_NUMBERS
                            ),
                            color = spec.textSecondary
                        )
                    }
                }
            }
        }

        // 5. Плотная таблица всех окон суток с длительностями
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, spec.outline, RoundedCornerShape(spec.appCardRadius)),
            shape = RoundedCornerShape(spec.appCardRadius),
            colors = CardDefaults.cardColors(containerColor = spec.appSurface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "ОКНА ЭЛЕКТРОСНАБЖЕНИЯ И ОТКЛЮЧЕНИЙ",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp
                    ),
                    color = spec.textPrimary
                )

                dayIntervals.forEach { interval ->
                    SignalDenseIntervalRow(interval = interval, spec = spec)
                }

                if (schedule.statusNote.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = schedule.statusNote,
                        style = MaterialTheme.typography.labelSmall,
                        color = spec.textSecondary
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun SignalTelemetryStrip(
    profile: ScheduleProfile,
    schedule: DailyOutageSchedule,
    dataState: ScheduleDataState,
    syncAge: String,
    updatedClock: String,
    spec: SkinSpec
) {
    val stateColor = when (dataState) {
        ScheduleDataState.ACTIVE -> spec.statusOnFg
        ScheduleDataState.STALE, ScheduleDataState.OFFLINE -> spec.staleFg
        ScheduleDataState.ERROR, ScheduleDataState.EMPTY -> spec.statusOffFg
    }
    val stateBg = when (dataState) {
        ScheduleDataState.ACTIVE -> spec.statusOnBg
        ScheduleDataState.STALE, ScheduleDataState.OFFLINE -> spec.staleBg
        ScheduleDataState.ERROR, ScheduleDataState.EMPTY -> spec.statusOffBg
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(spec.chipRadius))
            .background(spec.appSurface)
            .border(1.dp, spec.outline, RoundedCornerShape(spec.chipRadius))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TelemetryPill(
            text = profile.provider.shortLabel,
            bg = spec.appSurfaceElevated,
            fg = spec.textPrimary
        )
        TelemetryPill(
            text = "ЧЕРГА ${profile.queue}",
            bg = spec.appSurfaceElevated,
            fg = spec.accent
        )
        TelemetryPill(
            text = ScheduleSkinFormatter.shortSourceCode(schedule.sourceLevel),
            bg = spec.appSurfaceElevated,
            fg = spec.textPrimary
        )
        TelemetryPill(
            text = "${dataState.shortBadge.uppercase()} • $updatedClock ($syncAge)",
            bg = stateBg,
            fg = stateColor
        )
    }
}

@Composable
private fun TelemetryPill(
    text: String,
    bg: Color,
    fg: Color
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = TABULAR_NUMBERS
            ),
            color = fg
        )
    }
}

@Composable
private fun SignalDenseIntervalRow(
    interval: DayScheduleInterval,
    spec: SkinSpec
) {
    val isOn = interval.state == PowerState.ON
    val accent = if (isOn) spec.statusOnFg else spec.statusOffFg
    val rowBg = when {
        interval.isCurrent && isOn -> spec.statusOnBg
        interval.isCurrent && !isOn -> spec.statusOffBg
        else -> spec.appSurfaceElevated.copy(alpha = if (interval.isPast) 0.45f else 0.85f)
    }
    val textAlpha = if (interval.isPast && !interval.isCurrent) 0.6f else 1f

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(rowBg)
            .then(
                if (interval.isCurrent) {
                    Modifier.border(1.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(18.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(accent.copy(alpha = textAlpha))
            )
            Text(
                text = interval.rangeLabel,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = TABULAR_NUMBERS
                ),
                color = spec.textPrimary.copy(alpha = textAlpha)
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (interval.isCurrent) {
                Text(
                    text = "АКТИВНО",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = accent
                )
            }
            Text(
                text = "${if (isOn) "ON" else "OFF"} • ${ScheduleSkinFormatter.formatDeltaShort(interval.durationMinutes)}",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = TABULAR_NUMBERS
                ),
                color = accent.copy(alpha = textAlpha)
            )
        }
    }
}

// ============================================================================
// СКИН №4 — МОЛОДЁЖНЫЙ (skin_04_dynamic_m3, 18–30, Material 3 Dynamic Color)
// ============================================================================

@Composable
fun DynamicM3OutageContent(
    profiles: List<ScheduleProfile>,
    activeProfile: ScheduleProfile,
    schedule: DailyOutageSchedule,
    snapshot: DialSnapshot,
    dataState: ScheduleDataState,
    lastSyncError: String?,
    isRefreshing: Boolean,
    referenceCalendar: Calendar,
    onSelectProfile: (String) -> Unit,
    onCreateNewProfile: () -> Unit,
    onEditCurrentProfile: () -> Unit,
    onOpenSkinPicker: () -> Unit,
    onRefresh: () -> Unit,
    innerPadding: PaddingValues,
    modifier: Modifier = Modifier
) {
    val spec = LocalSkinSpec.current
    val scheme = MaterialTheme.colorScheme
    val isPowerOn = snapshot.currentPowerState == PowerState.ON
    val nowMillis = referenceCalendar.timeInMillis
    val progressInfo = remember(schedule, nowMillis / 30_000L) {
        ScheduleSkinFormatter.computeWindowProgress(schedule, referenceCalendar)
    }
    val outageIntervals = remember(schedule, nowMillis / 30_000L) {
        ScheduleSkinFormatter.extractDayIntervals(schedule, referenceCalendar)
            .filter { it.state == PowerState.OFF }
    }
    val updatedClock = remember(schedule.updatedAtEpochMillis) {
        ScheduleSkinFormatter.formatUpdatedClockTime(schedule.updatedAtEpochMillis)
    }
    val syncAge = remember(schedule.updatedAtEpochMillis, nowMillis / 30_000L) {
        ScheduleSkinFormatter.formatSyncAge(schedule.updatedAtEpochMillis, nowMillis)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(scheme.background)
            .padding(innerPadding)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Верхняя капсульная панель профилей и тональных иконок (>= 48 dp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                profiles.forEach { profile ->
                    val selected = profile.id == activeProfile.id
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectProfile(profile.id) },
                        shape = CircleShape,
                        label = {
                            Text(
                                text = profile.title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = scheme.surfaceContainer,
                            selectedContainerColor = scheme.secondaryContainer,
                            selectedLabelColor = scheme.onSecondaryContainer
                        ),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                }

                AssistChip(
                    onClick = onCreateNewProfile,
                    shape = CircleShape,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Добавить адрес",
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    label = { Text("Адрес") },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                )
            }

            FilledTonalIconButton(
                onClick = onOpenSkinPicker,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Palette,
                    contentDescription = "Сменить стиль оформления"
                )
            }

            FilledTonalIconButton(
                onClick = onRefresh,
                enabled = !isRefreshing,
                modifier = Modifier.size(48.dp)
            ) {
                if (isRefreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Обновить график"
                    )
                }
            }
        }

        if (dataState != ScheduleDataState.ACTIVE) {
            DataFreshnessAlertBanner(
                dataState = dataState,
                spec = spec,
                updatedClock = updatedClock,
                sourceLabel = schedule.sourceLevel.label,
                lastSyncError = lastSyncError,
                largeText = false
            )
        }

        // 2. Hero-карточка Material 3 Expressive с мягкой дугой прогресса текущего окна
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = scheme.surfaceContainer
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Капсула адреса + очереди
                Surface(
                    onClick = onEditCurrentProfile,
                    shape = CircleShape,
                    color = scheme.surfaceContainerHigh,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "${activeProfile.city} • ${activeProfile.provider.shortLabel} • Черга ${activeProfile.queue}",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Редактировать адрес",
                            tint = scheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // Мягкий дуговой индикатор прогресса текущего окна (вместо тяжёлого хронографа)
                val arcActiveColor = if (isPowerOn) scheme.primary else scheme.error
                val arcTrackColor = scheme.surfaceContainerHigh

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 270.dp)
                        .height(220.dp),
                    contentAlignment = Alignment.Center
                ) {
                    SoftWindowArcGauge(
                        progress = progressInfo.windowFractionElapsed,
                        activeColor = arcActiveColor,
                        trackColor = arcTrackColor,
                        modifier = Modifier.size(220.dp)
                    )

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 24.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (isPowerOn) scheme.primaryContainer else scheme.errorContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = if (isPowerOn) Icons.Default.Bolt else Icons.Default.FlashOff,
                                    contentDescription = null,
                                    tint = if (isPowerOn) scheme.onPrimaryContainer else scheme.onErrorContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (isPowerOn) "Свет есть" else "Света нет",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = if (isPowerOn) scheme.onPrimaryContainer else scheme.onErrorContainer
                                )
                            }
                        }

                        Text(
                            text = when {
                                snapshot.minutesUntilNextChange != null ->
                                    ScheduleSkinFormatter.formatDeltaShort(snapshot.minutesUntilNextChange)
                                snapshot.minutesUntilEndOfDay > 0 ->
                                    ScheduleSkinFormatter.formatDeltaShort(snapshot.minutesUntilEndOfDay)
                                else -> "24 ч"
                            },
                            style = MaterialTheme.typography.displaySmall.copy(
                                fontWeight = FontWeight.ExtraBold,
                                fontFeatureSettings = TABULAR_NUMBERS
                            ),
                            color = scheme.onSurface,
                            textAlign = TextAlign.Center
                        )

                        Text(
                            text = when {
                                snapshot.nextTransitionTimeLabel != null -> {
                                    val nextAction = if (isPowerOn) "до отключения" else "до включения"
                                    val dayPrefix = if (snapshot.isNextTransitionTomorrow) "завтра " else ""
                                    "$nextAction ${dayPrefix}в ${snapshot.nextTransitionTimeLabel}"
                                }
                                !isPowerOn -> "отключение до конца дня (24:00)"
                                schedule.halfHourSlots.any { it == PowerState.OFF } -> "свет до конца дня (24:00)"
                                else -> "без отключений сегодня"
                            },
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFeatureSettings = TABULAR_NUMBERS
                            ),
                            color = scheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                // Мягкая капсульная шкала прогресса всего дня
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Linear24hTimelineBar(
                        slots48 = schedule.halfHourSlots,
                        dayFractionElapsed = progressInfo.dayFractionElapsed,
                        onColor = scheme.primary.copy(alpha = 0.78f),
                        offColor = scheme.error.copy(alpha = 0.72f),
                        markerColor = scheme.onSurface,
                        barHeight = 14.dp,
                        pillShape = true
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "00:00",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_NUMBERS),
                            color = scheme.onSurfaceVariant
                        )
                        Text(
                            text = "Окно ${progressInfo.windowStartLabel} – ${progressInfo.windowEndLabel}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = TABULAR_NUMBERS
                            ),
                            color = scheme.onSurface
                        )
                        Text(
                            text = "24:00",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_NUMBERS),
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // 3. Тональные капсульные карточки окон отключений на сутки
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = scheme.surfaceContainer
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Окна отключений",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface
                    )
                    Text(
                        text = schedule.dateIso,
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = TABULAR_NUMBERS),
                        color = scheme.onSurfaceVariant
                    )
                }

                if (outageIntervals.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = scheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = scheme.onPrimaryContainer
                            )
                            val msg = if (schedule.statusNote.contains("Экстренные", ignoreCase = true)) {
                                "Введены экстренные отключения без фиксированных часов"
                            } else {
                                "Сегодня плановых отключений нет"
                            }
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = scheme.onPrimaryContainer
                            )
                        }
                    }
                } else {
                    outageIntervals.forEach { interval ->
                        Surface(
                            shape = CircleShape,
                            color = if (interval.isCurrent) {
                                scheme.errorContainer
                            } else {
                                scheme.surfaceContainerHigh
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = if (interval.isCurrent) {
                                            Icons.Default.FlashOff
                                        } else {
                                            Icons.Default.Schedule
                                        },
                                        contentDescription = null,
                                        tint = if (interval.isCurrent) {
                                            scheme.onErrorContainer
                                        } else {
                                            scheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = interval.rangeLabel,
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontFeatureSettings = TABULAR_NUMBERS
                                        ),
                                        color = if (interval.isCurrent) {
                                            scheme.onErrorContainer
                                        } else {
                                            scheme.onSurface.copy(alpha = if (interval.isPast) 0.58f else 1f)
                                        }
                                    )
                                }

                                Text(
                                    text = when {
                                        interval.isCurrent -> "Сейчас • ${ScheduleSkinFormatter.formatDeltaShort(interval.durationMinutes)}"
                                        interval.isPast -> "Прошло"
                                        else -> ScheduleSkinFormatter.formatDeltaShort(interval.durationMinutes)
                                    },
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontFeatureSettings = TABULAR_NUMBERS
                                    ),
                                    color = if (interval.isCurrent) {
                                        scheme.onErrorContainer
                                    } else {
                                        scheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                }

                // Заметная капсула свежести источника + быстрая смена адреса
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${dataState.shortBadge} • $updatedClock ($syncAge) • ${ScheduleSkinFormatter.shortSourceCode(schedule.sourceLevel)}",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = TABULAR_NUMBERS),
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )

                    FilledTonalButton(
                        onClick = onRefresh,
                        enabled = !isRefreshing,
                        shape = CircleShape,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Обновить")
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

// ============================================================================
// ОБЩИЕ ВИЗУАЛЬНЫЕ КОМПОНЕНТЫ СКИНОВ (ДУГА, 24Ч ШКАЛА, СТАТУС СВЕЖЕСТИ)
// ============================================================================

@Composable
fun DataFreshnessAlertBanner(
    dataState: ScheduleDataState,
    spec: SkinSpec,
    updatedClock: String,
    sourceLabel: String,
    lastSyncError: String?,
    largeText: Boolean,
    modifier: Modifier = Modifier
) {
    val isError = dataState == ScheduleDataState.ERROR
    val bg = if (isError) spec.statusOffBg else spec.staleBg
    val fg = if (isError) spec.statusOffFg else spec.staleFg
    val icon = when (dataState) {
        ScheduleDataState.OFFLINE -> Icons.Default.WifiOff
        ScheduleDataState.ERROR -> Icons.Default.ErrorOutline
        else -> Icons.Default.Schedule
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(spec.chipRadius.coerceAtMost(18.dp)))
            .background(bg)
            .border(1.5.dp, fg.copy(alpha = 0.7f), RoundedCornerShape(spec.chipRadius.coerceAtMost(18.dp)))
            .padding(horizontal = 14.dp, vertical = if (largeText) 14.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(if (largeText) 28.dp else 20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = dataState.statusTitle,
                style = if (largeText) {
                    MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold)
                } else {
                    MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                },
                color = fg
            )
            val details = buildString {
                append("Обновлено: ")
                append(updatedClock)
                append(" • ")
                append(sourceLabel)
                if (!lastSyncError.isNullOrBlank() && dataState == ScheduleDataState.ERROR) {
                    append(" • Проверьте подключение")
                }
            }
            Text(
                text = details,
                style = if (largeText) {
                    MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold)
                } else {
                    MaterialTheme.typography.labelSmall
                },
                color = fg.copy(alpha = 0.9f)
            )
        }
    }
}

@Composable
private fun Linear24hTimelineBar(
    slots48: List<PowerState>,
    dayFractionElapsed: Float,
    onColor: Color,
    offColor: Color,
    markerColor: Color,
    barHeight: androidx.compose.ui.unit.Dp,
    pillShape: Boolean = false
) {
    val shape = if (pillShape) CircleShape else RoundedCornerShape(6.dp)
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(barHeight + 6.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        val totalWidth = maxWidth
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(barHeight)
                .clip(shape),
            horizontalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            slots48.forEach { state ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(if (state == PowerState.ON) onColor else offColor)
                )
            }
        }

        val markerOffset = (totalWidth - 3.dp) * dayFractionElapsed.coerceIn(0f, 1f)
        Box(
            modifier = Modifier
                .offset(x = markerOffset)
                .width(3.dp)
                .height(barHeight + 6.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(markerColor)
        )
    }
}

@Composable
private fun SoftWindowArcGauge(
    progress: Float,
    activeColor: Color,
    trackColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val strokePx = 16.dp.toPx()
        val inset = strokePx / 2f + 6.dp.toPx()
        val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
        val topLeft = Offset(inset, inset)
        val startAngle = 140f
        val fullSweep = 260f
        val clamped = progress.coerceIn(0.03f, 1f)

        drawArc(
            color = trackColor,
            startAngle = startAngle,
            sweepAngle = fullSweep,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokePx, cap = StrokeCap.Round)
        )

        drawArc(
            color = activeColor,
            startAngle = startAngle,
            sweepAngle = fullSweep * clamped,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokePx, cap = StrokeCap.Round)
        )

        // Мягкая точка на конце текущей дуги
        val endRad = Math.toRadians((startAngle + fullSweep * clamped).toDouble())
        val radius = arcSize.width / 2f
        val cx = size.width / 2f + (radius * cos(endRad)).toFloat()
        val cy = size.height / 2f + (radius * sin(endRad)).toFloat()
        drawCircle(
            color = activeColor,
            radius = strokePx * 0.56f,
            center = Offset(cx, cy)
        )
    }
}
