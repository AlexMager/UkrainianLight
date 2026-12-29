package com.example.ukrainianlight.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.ukrainianlight.data.model.DailyOutageSchedule
import com.example.ukrainianlight.data.model.DataSourceLevel
import com.example.ukrainianlight.data.model.PowerProvider
import com.example.ukrainianlight.data.model.PowerState
import com.example.ukrainianlight.data.model.ScheduleDataState
import com.example.ukrainianlight.data.model.ScheduleProfile
import com.example.ukrainianlight.data.model.SkinId
import com.example.ukrainianlight.ui.MainScreenUiState
import com.example.ukrainianlight.ui.clock.LampAnalogClock
import com.example.ukrainianlight.ui.theme.IncandescentAmberGlow
import com.example.ukrainianlight.ui.theme.IncandescentCore
import com.example.ukrainianlight.ui.theme.IncandescentWarmYellow
import com.example.ukrainianlight.ui.theme.LampBackgroundDeep
import com.example.ukrainianlight.ui.theme.LampSurfaceCard
import com.example.ukrainianlight.ui.theme.UkrainianLightTheme
import com.example.ukrainianlight.ui.theme.LocalSkinSpec
import com.example.ukrainianlight.ui.theme.OutageSectorDark
import com.example.ukrainianlight.ui.theme.OutageSectorStroke
import com.example.ukrainianlight.ui.theme.WarmCreamText
import com.example.ukrainianlight.ui.theme.WarmMutedText
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun MainOutageScreen(
    uiState: MainScreenUiState,
    onSelectProfile: (String) -> Unit,
    onEditCurrentProfile: () -> Unit,
    onCreateNewProfile: () -> Unit,
    onRefresh: () -> Unit,
    onSaveProfile: (ScheduleProfile) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onDismissEditor: () -> Unit,
    modifier: Modifier = Modifier,
    fixedPreviewTimeMillis: Long? = null,
    onDetectProviderAndQueueByAddress: (
        suspend (String, String, PowerProvider, List<PowerProvider>) -> com.example.ukrainianlight.data.model.AddressProviderQueueMatch?
    )? = null,
    onDiscoverCityQueues: (suspend (String) -> com.example.ukrainianlight.data.model.CityQueuesDiscovery)? = null,
    onSuggestAddresses: (
        suspend (String, String, List<PowerProvider>) -> List<com.example.ukrainianlight.data.model.AddressAutocompleteSuggestion>
    )? = null,
    onOpenSkinPicker: () -> Unit = {},
    onSelectSkin: (SkinId) -> Unit = {},
    onDismissSkinPicker: () -> Unit = {}
) {
    val skinSpec = LocalSkinSpec.current
    val selectedSkin = uiState.selectedSkinId
    var liveNowMillis by remember(fixedPreviewTimeMillis) {
        mutableLongStateOf(fixedPreviewTimeMillis ?: System.currentTimeMillis())
    }
    if (fixedPreviewTimeMillis == null) {
        LaunchedEffect(Unit) {
            while (true) {
                liveNowMillis = System.currentTimeMillis()
                kotlinx.coroutines.delay(5_000L)
            }
        }
    }

    val referenceCalendar = remember(liveNowMillis / 5_000L) {
        Calendar.getInstance().apply {
            timeInMillis = liveNowMillis
        }
    }

    val activeProfile = uiState.activeProfile
    val activeSchedule = uiState.schedule

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = skinSpec.appBg
    ) { innerPadding ->
        val backgroundBrush = remember(selectedSkin, skinSpec.appBg) {
            if (selectedSkin == SkinId.CLASSIC) {
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF17130E),
                        LampBackgroundDeep,
                        Color(0xFF0A0908)
                    )
                )
            } else {
                Brush.verticalGradient(colors = listOf(skinSpec.appBg, skinSpec.appBg))
            }
        }

        when {
            !uiState.isLoaded -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(backgroundBrush)
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = skinSpec.accent)
                }
            }

            activeProfile == null || activeSchedule == null -> {
                EmptySchedulesWelcomeView(
                    onCreateNewProfile = onCreateNewProfile,
                    onOpenSkinPicker = onOpenSkinPicker,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(backgroundBrush)
                        .padding(innerPadding)
                        .padding(horizontal = 24.dp, vertical = 20.dp)
                )
            }

            selectedSkin != SkinId.CLASSIC -> {
                val snapshot = remember(activeSchedule, uiState.nextDaySchedule, liveNowMillis / 5_000L) {
                    activeSchedule.toDialSnapshot(referenceCalendar, uiState.nextDaySchedule)
                }
                val dataState = remember(activeSchedule, uiState.lastSyncError, liveNowMillis / 30_000L) {
                    ScheduleDataState.resolve(
                        profile = activeProfile,
                        schedule = activeSchedule,
                        lastSyncError = uiState.lastSyncError,
                        nowMillis = liveNowMillis
                    )
                }
                when (selectedSkin) {
                    SkinId.SENIOR_60_PLUS -> SeniorOutageContent(
                        profiles = uiState.profiles,
                        activeProfile = activeProfile,
                        schedule = activeSchedule,
                        snapshot = snapshot,
                        dataState = dataState,
                        lastSyncError = uiState.lastSyncError,
                        isRefreshing = uiState.isRefreshing,
                        referenceCalendar = referenceCalendar,
                        onSelectProfile = onSelectProfile,
                        onCreateNewProfile = onCreateNewProfile,
                        onEditCurrentProfile = onEditCurrentProfile,
                        onOpenSkinPicker = onOpenSkinPicker,
                        onRefresh = onRefresh,
                        innerPadding = innerPadding
                    )

                    SkinId.SIGNAL_PRO -> SignalProOutageContent(
                        profiles = uiState.profiles,
                        activeProfile = activeProfile,
                        schedule = activeSchedule,
                        snapshot = snapshot,
                        dataState = dataState,
                        lastSyncError = uiState.lastSyncError,
                        isRefreshing = uiState.isRefreshing,
                        referenceCalendar = referenceCalendar,
                        onSelectProfile = onSelectProfile,
                        onCreateNewProfile = onCreateNewProfile,
                        onEditCurrentProfile = onEditCurrentProfile,
                        onOpenSkinPicker = onOpenSkinPicker,
                        onRefresh = onRefresh,
                        innerPadding = innerPadding
                    )

                    else -> DynamicM3OutageContent(
                        profiles = uiState.profiles,
                        activeProfile = activeProfile,
                        schedule = activeSchedule,
                        snapshot = snapshot,
                        dataState = dataState,
                        lastSyncError = uiState.lastSyncError,
                        isRefreshing = uiState.isRefreshing,
                        referenceCalendar = referenceCalendar,
                        onSelectProfile = onSelectProfile,
                        onCreateNewProfile = onCreateNewProfile,
                        onEditCurrentProfile = onEditCurrentProfile,
                        onOpenSkinPicker = onOpenSkinPicker,
                        onRefresh = onRefresh,
                        innerPadding = innerPadding
                    )
                }
            }

            else -> {
                val snapshot = remember(activeSchedule, uiState.nextDaySchedule, liveNowMillis / 5_000L) {
                    activeSchedule.toDialSnapshot(referenceCalendar, uiState.nextDaySchedule)
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(backgroundBrush)
                        .padding(innerPadding)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    TopProfileSelectorBar(
                        profiles = uiState.profiles,
                        activeProfileId = activeProfile.id,
                        isRefreshing = uiState.isRefreshing,
                        onSelectProfile = onSelectProfile,
                        onCreateNewProfile = onCreateNewProfile,
                        onEditCurrentProfile = onEditCurrentProfile,
                        onOpenSkinPicker = onOpenSkinPicker,
                        onRefresh = onRefresh
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    ScheduleHeaderAboveDial(
                        profile = activeProfile
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    LampAnalogClock(
                        schedule = activeSchedule,
                        fixedTimeMillis = fixedPreviewTimeMillis,
                        showSecondHand = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 380.dp)
                            .padding(horizontal = 4.dp)
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    DialLegendRow(periodRangeLabel = "Полные сутки 00:00 – 24:00")

                    Spacer(modifier = Modifier.height(16.dp))

                    CurrentPowerStatusCard(
                        isPowerOn = snapshot.currentPowerState == PowerState.ON,
                        minutesUntilNextChange = snapshot.minutesUntilNextChange,
                        nextTransitionTimeLabel = snapshot.nextTransitionTimeLabel,
                        isNextTransitionTomorrow = snapshot.isNextTransitionTomorrow,
                        hasOutagesToday = remember(activeSchedule) {
                            activeSchedule.halfHourSlots.any { it == PowerState.OFF }
                        }
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    DailyScheduleDetailsCard(
                        schedule = activeSchedule,
                        profile = activeProfile
                    )

                    Spacer(modifier = Modifier.height(20.dp))
                }
            }
        }

        val editingProfile = uiState.editingProfile
        if (editingProfile != null) {
            val canDelete = uiState.profiles.any { it.id == editingProfile.id }
            ProfileEditorSheet(
                initialProfile = editingProfile,
                canDelete = canDelete,
                onSave = onSaveProfile,
                onDelete = onDeleteProfile,
                onDismiss = onDismissEditor,
                onDetectProviderAndQueueByAddress = onDetectProviderAndQueueByAddress,
                onDiscoverCityQueues = onDiscoverCityQueues,
                onSuggestAddresses = onSuggestAddresses
            )
        }

        if (uiState.isSkinPickerOpen) {
            SkinPickerSheet(
                selectedSkinId = selectedSkin,
                onSelectSkin = onSelectSkin,
                onDismiss = onDismissSkinPicker
            )
        }
    }
}

@Composable
private fun EmptySchedulesWelcomeView(
    onCreateNewProfile: () -> Unit,
    onOpenSkinPicker: () -> Unit,
    modifier: Modifier = Modifier
) {
    val spec = LocalSkinSpec.current
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        IconButton(
            onClick = onOpenSkinPicker,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(spec.minTouchTarget)
        ) {
            Icon(
                imageVector = Icons.Default.Palette,
                contentDescription = "Оформление программы",
                tint = spec.accent
            )
        }
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .border(1.dp, spec.accent.copy(alpha = 0.35f), RoundedCornerShape(spec.appCardRadius)),
            shape = RoundedCornerShape(spec.appCardRadius),
            colors = CardDefaults.cardColors(containerColor = spec.appSurface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(spec.accent.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Bolt,
                        contentDescription = null,
                        tint = spec.accent,
                        modifier = Modifier.size(34.dp)
                    )
                }

                Text(
                    text = "Нет добавленных графиков",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = spec.textPrimary,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = "Выберите свой город, облэнерго и чергу (или укажите адрес для автоопределения), чтобы построить 24-часовой циферблат отключений.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = spec.textSecondary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(4.dp))

                Button(
                    onClick = onCreateNewProfile,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = spec.accent,
                        contentColor = spec.onAccent
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = maxOf(50.dp, spec.minTouchTarget))
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Добавить адрес / график",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun TopProfileSelectorBar(
    profiles: List<ScheduleProfile>,
    activeProfileId: String,
    isRefreshing: Boolean,
    onSelectProfile: (String) -> Unit,
    onCreateNewProfile: () -> Unit,
    onEditCurrentProfile: () -> Unit,
    onOpenSkinPicker: () -> Unit,
    onRefresh: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            profiles.forEach { profile ->
                val selected = profile.id == activeProfileId
                FilterChip(
                    selected = selected,
                    onClick = { onSelectProfile(profile.id) },
                    label = {
                        Text(
                            text = profile.title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color(0xFF3A2C0E),
                        selectedLabelColor = IncandescentCore
                    )
                )
            }

            AssistChip(
                onClick = onCreateNewProfile,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Добавить график",
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = { Text("Адрес") }
            )
        }

        Spacer(modifier = Modifier.width(4.dp))

        IconButton(onClick = onOpenSkinPicker) {
            Icon(
                imageVector = Icons.Default.Palette,
                contentDescription = "Оформление программы",
                tint = IncandescentWarmYellow
            )
        }

        IconButton(onClick = onEditCurrentProfile) {
            Icon(
                imageVector = Icons.Default.Edit,
                contentDescription = "Настроить параметры графика",
                tint = WarmCreamText
            )
        }

        IconButton(onClick = onRefresh, enabled = !isRefreshing) {
            if (isRefreshing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = IncandescentWarmYellow
                )
            } else {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Обновить график",
                    tint = IncandescentWarmYellow
                )
            }
        }
    }
}

/**
 * Заголовок строго над циферблатом (п. 2.1 ТЗ).
 */
@Composable
private fun ScheduleHeaderAboveDial(
    profile: ScheduleProfile
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = profile.title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = WarmCreamText,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(4.dp))
        val subtitleParts = buildList {
            if (profile.city.isNotBlank()) add(profile.city)
            if (profile.address.isNotBlank()) add(profile.address)
            add(profile.provider.shortLabel)
            add("Черга ${profile.queue}")
        }
        Text(
            text = subtitleParts.joinToString(" • "),
            style = MaterialTheme.typography.bodyMedium,
            color = WarmMutedText,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DialLegendRow(periodRangeLabel: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (periodRangeLabel.isNotBlank()) {
            Text(
                text = "Шкала циферблата: $periodRangeLabel",
                style = MaterialTheme.typography.labelMedium,
                color = WarmMutedText
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                listOf(IncandescentCore, IncandescentWarmYellow, IncandescentAmberGlow)
                            )
                        )
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Свет есть",
                    style = MaterialTheme.typography.labelLarge,
                    color = WarmCreamText
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(OutageSectorDark)
                        .border(1.dp, OutageSectorStroke, CircleShape)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Света нет",
                    style = MaterialTheme.typography.labelLarge,
                    color = WarmMutedText
                )
            }
        }
    }
}

@Composable
private fun CurrentPowerStatusCard(
    isPowerOn: Boolean,
    minutesUntilNextChange: Int?,
    nextTransitionTimeLabel: String?,
    isNextTransitionTomorrow: Boolean = false,
    hasOutagesToday: Boolean = false
) {
    val containerColor = if (isPowerOn) Color(0xFF281F0C) else LampSurfaceCard
    val borderColor = if (isPowerOn) Color(0x66FFCA3A) else Color(0xFF3A3128)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, borderColor, RoundedCornerShape(18.dp)),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(
                        if (isPowerOn) Color(0x33FFCA3A) else Color(0xFF171310)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isPowerOn) Icons.Default.Bolt else Icons.Default.FlashOff,
                    contentDescription = null,
                    tint = if (isPowerOn) IncandescentWarmYellow else WarmMutedText,
                    modifier = Modifier.size(26.dp)
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isPowerOn) "Сейчас свет есть" else "Сейчас отключение по графику",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (isPowerOn) IncandescentCore else WarmCreamText
                )
                val transitionHint = if (minutesUntilNextChange != null && nextTransitionTimeLabel != null) {
                    val hours = minutesUntilNextChange / 60
                    val mins = minutesUntilNextChange % 60
                    val durationStr = if (hours > 0) "$hours ч $mins мин" else "$mins мин"
                    val actionWord = if (isPowerOn) "Отключение" else "Включение"
                    val dayPrefix = if (isNextTransitionTomorrow) "завтра " else ""
                    "$actionWord ${dayPrefix}в $nextTransitionTimeLabel (через $durationStr)"
                } else if (!isPowerOn) {
                    "Отключение до конца суток (24:00) • включений сегодня больше нет"
                } else if (hasOutagesToday) {
                    "До конца суток (24:00) отключений больше не запланировано"
                } else {
                    "Отключений по графику сегодня не запланировано"
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = transitionHint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = WarmMutedText
                )
            }
        }
    }
}

@Composable
private fun DailyScheduleDetailsCard(
    schedule: DailyOutageSchedule,
    profile: ScheduleProfile
) {
    val intervals = remember(schedule) { schedule.formattedOutageIntervals() }
    val updatedTimeText = remember(schedule.updatedAtEpochMillis) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(schedule.updatedAtEpochMillis))
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = LampSurfaceCard)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Отключения за сутки (${schedule.dateIso})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = WarmCreamText
            )

            if (intervals.isEmpty()) {
                val emptyMessage = if (schedule.statusNote.contains("Экстренные", ignoreCase = true)) {
                    "Введены экстренные отключения — почасовые графики ГПВ временно не действуют"
                } else {
                    "Отключений для очереди ${profile.queue} не запланировано"
                }
                Text(
                    text = emptyMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = IncandescentWarmYellow
                )
            } else {
                intervals.forEach { range ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(IncandescentAmberGlow)
                        )
                        Text(
                            text = range,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = WarmCreamText
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(2.dp))
            if (schedule.statusNote.isNotBlank()) {
                Text(
                    text = schedule.statusNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = IncandescentWarmYellow
                )
            }
            Text(
                text = "Обновлено в $updatedTimeText • ${schedule.sourceLevel.label} • Автообновление каждые 30 мин",
                style = MaterialTheme.typography.labelSmall,
                color = WarmMutedText
            )
        }
    }
}

@Preview(
    name = "Главный экран • Пустой старт после установки",
    showSystemUi = true
)
@Composable
private fun MainOutageScreenEmptyPreview() {
    UkrainianLightTheme {
        MainOutageScreen(
            uiState = MainScreenUiState(
                profiles = emptyList(),
                activeProfile = null,
                schedule = null
            ),
            onSelectProfile = {},
            onEditCurrentProfile = {},
            onCreateNewProfile = {},
            onRefresh = {},
            onSaveProfile = {},
            onDeleteProfile = {},
            onDismissEditor = {}
        )
    }
}

@Preview(
    name = "Главный экран • Ламповый циферблат",
    showSystemUi = true
)
@Composable
private fun MainOutageScreenPreview() {
    SkinnedMainOutagePreview(skinId = SkinId.CLASSIC)
}

@Preview(name = "Скин • Молодёжный (Dynamic M3)", showSystemUi = true)
@Composable
private fun MainOutageScreenDynamicPreview() {
    SkinnedMainOutagePreview(skinId = SkinId.DYNAMIC_M3, darkTheme = false)
}

@Preview(name = "Скин • Средний возраст (Signal Pro)", showSystemUi = true)
@Composable
private fun MainOutageScreenSignalPreview() {
    SkinnedMainOutagePreview(skinId = SkinId.SIGNAL_PRO)
}

@Preview(name = "Скин • Для пожилых (Senior 60+)", showSystemUi = true)
@Composable
private fun MainOutageScreenSeniorPreview() {
    SkinnedMainOutagePreview(skinId = SkinId.SENIOR_60_PLUS)
}

@Preview(name = "Скин • Для пожилых, шрифт 200%", showSystemUi = true, fontScale = 2f)
@Composable
private fun MainOutageScreenSeniorLargeFontPreview() {
    SkinnedMainOutagePreview(skinId = SkinId.SENIOR_60_PLUS)
}

@Composable
private fun SkinnedMainOutagePreview(skinId: SkinId, darkTheme: Boolean = true) {
    val sampleProfile = ScheduleProfile(
        id = "preview-1",
        title = "Дом",
        city = "Днепр",
        address = "пр. Науки 10",
        provider = PowerProvider.DTEK,
        queue = "1.1"
    )
    val previewCal = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 13)
        set(Calendar.MINUTE, 20)
        set(Calendar.SECOND, 0)
    }
    val sampleSchedule = DailyOutageSchedule(
        profileId = sampleProfile.id,
        dateIso = "2026-12-24",
        halfHourSlots = List(48) { slot ->
            if (slot in 12..18 || slot in 30..36) PowerState.OFF else PowerState.ON
        },
        updatedAtEpochMillis = previewCal.timeInMillis,
        sourceLevel = DataSourceLevel.API_PRIMARY
    )

    UkrainianLightTheme(skinId = skinId, darkTheme = darkTheme) {
        MainOutageScreen(
            uiState = MainScreenUiState(
                profiles = listOf(sampleProfile),
                activeProfile = sampleProfile,
                schedule = sampleSchedule,
                selectedSkinId = skinId
            ),
            onSelectProfile = {},
            onEditCurrentProfile = {},
            onCreateNewProfile = {},
            onRefresh = {},
            onSaveProfile = {},
            onDeleteProfile = {},
            onDismissEditor = {},
            fixedPreviewTimeMillis = previewCal.timeInMillis
        )
    }
}
