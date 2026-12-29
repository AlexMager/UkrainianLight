package com.example.ukrainianlight.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ukrainianlight.data.model.DailyOutageSchedule
import com.example.ukrainianlight.data.model.DataSourceLevel
import com.example.ukrainianlight.data.model.PowerProvider
import com.example.ukrainianlight.data.model.PowerState
import com.example.ukrainianlight.data.model.ScheduleProfile
import com.example.ukrainianlight.data.model.SkinId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private val Context.scheduleDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "ukrainian_light_schedules"
)

@Serializable
data class PersistedScheduleBundle(
    val profiles: List<ScheduleProfile> = emptyList(),
    val activeProfileId: String = "",
    val cachedSchedulesByProfile: Map<String, DailyOutageSchedule> = emptyMap(),
    val nextDaySchedulesByProfile: Map<String, DailyOutageSchedule> = emptyMap(),
    val lastSyncError: String? = null,
    val selectedSkinId: SkinId = SkinId.CLASSIC
)

/**
 * Локальное хранилище профилей и кэшированных графиков на базе Preferences DataStore.
 * Поддерживает предзагрузку графика следующего дня (`nextDaySchedulesByProfile`)
 * для мгновенного переключения ровно в `00:00` без показа вчерашнего расписания.
 */
class ScheduleLocalStore(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val stateFlow: Flow<PersistedScheduleBundle> = context.scheduleDataStore.data.map { prefs ->
        val raw = prefs[KEY_BUNDLE_JSON]
        if (raw.isNullOrBlank()) {
            createEmptyBundle()
        } else {
            runCatching { json.decodeFromString<PersistedScheduleBundle>(raw) }
                .getOrElse { createEmptyBundle() }
                .let { normalizeBundle(it) }
        }
    }

    suspend fun getSnapshot(): PersistedScheduleBundle = stateFlow.first()

    suspend fun saveProfile(profile: ScheduleProfile, makeActive: Boolean = true) {
        updateBundle { current ->
            val updatedProfiles = current.profiles.toMutableList()
            val existingIndex = updatedProfiles.indexOfFirst { it.id == profile.id }
            if (existingIndex >= 0) {
                updatedProfiles[existingIndex] = profile
            } else {
                updatedProfiles.add(profile)
            }

            // Если изменились очередь, адрес, поставщик или город — сбрасываем кэш и сразу пересчитываем график
            val oldProfile = current.profiles.find { it.id == profile.id }
            val scheduleTargetChanged = oldProfile == null ||
                oldProfile.queue != profile.queue ||
                oldProfile.address != profile.address ||
                oldProfile.provider != profile.provider ||
                oldProfile.city != profile.city

            val updatedCache = current.cachedSchedulesByProfile.toMutableMap()
            val updatedNextDay = current.nextDaySchedulesByProfile.toMutableMap()
            if (scheduleTargetChanged) {
                updatedNextDay.remove(profile.id)
            }
            if (scheduleTargetChanged || !updatedCache.containsKey(profile.id)) {
                updatedCache[profile.id] = DailyOutageSchedule.generateDeterministicForQueue(
                    profile = profile,
                    dateIso = todayIso()
                )
            }

            current.copy(
                profiles = updatedProfiles,
                activeProfileId = if (makeActive || current.activeProfileId.isBlank()) {
                    profile.id
                } else {
                    current.activeProfileId
                },
                cachedSchedulesByProfile = updatedCache,
                nextDaySchedulesByProfile = updatedNextDay
            )
        }
    }

    suspend fun selectActiveProfile(profileId: String) {
        updateBundle { current ->
            if (current.profiles.any { it.id == profileId }) {
                current.copy(activeProfileId = profileId)
            } else {
                current
            }
        }
    }

    suspend fun deleteProfile(profileId: String) {
        updateBundle { current ->
            val remaining = current.profiles.filterNot { it.id == profileId }
            val newActive = when {
                remaining.isEmpty() -> ""
                current.activeProfileId == profileId -> remaining.first().id
                else -> current.activeProfileId
            }
            current.copy(
                profiles = remaining,
                activeProfileId = newActive,
                cachedSchedulesByProfile = current.cachedSchedulesByProfile - profileId,
                nextDaySchedulesByProfile = current.nextDaySchedulesByProfile - profileId
            )
        }
    }

    suspend fun saveFetchedSchedule(
        schedule: DailyOutageSchedule,
        now: Calendar = Calendar.getInstance()
    ) {
        saveFetchedScheduleWithResolvedQueue(
            schedule = schedule,
            nextDaySchedule = null,
            resolvedQueue = null,
            now = now
        )
    }

    suspend fun saveFetchedScheduleWithResolvedQueue(
        schedule: DailyOutageSchedule,
        nextDaySchedule: DailyOutageSchedule? = null,
        resolvedQueue: String?,
        resolvedProvider: PowerProvider? = null,
        now: Calendar = Calendar.getInstance()
    ) {
        updateBundle { current ->
            val updatedProfiles = current.profiles.toMutableList()
            val profileIdx = updatedProfiles.indexOfFirst { it.id == schedule.profileId }
            if (profileIdx < 0) return@updateBundle current

            var targetChanged = false
            val existingProfile = updatedProfiles[profileIdx]
            val nextQueue = resolvedQueue?.takeIf { it.isNotBlank() } ?: existingProfile.queue
            val nextProvider = resolvedProvider ?: existingProfile.provider
            val resolvedProfile = if (existingProfile.queue != nextQueue || existingProfile.provider != nextProvider) {
                targetChanged = true
                existingProfile.copy(
                    provider = nextProvider,
                    queue = nextQueue
                ).also { updatedProfiles[profileIdx] = it }
            } else {
                existingProfile
            }

            val currentDayIso = formatIsoDate(now)
            val updatedCache = current.cachedSchedulesByProfile.toMutableMap()
            val updatedNextDay = current.nextDaySchedulesByProfile.toMutableMap()
            if (targetChanged) {
                updatedNextDay.remove(schedule.profileId)
            }

            val existing = updatedCache[schedule.profileId]

            when {
                schedule.dateIso == currentDayIso -> {
                    updatedCache[schedule.profileId] = if (targetChanged) {
                        schedule
                    } else {
                        mergePreservingTodayHistory(
                            existing = existing,
                            incoming = schedule,
                            now = now
                        )
                    }
                }
                schedule.dateIso > currentDayIso -> {
                    // Оператор вечером уже выложил завтрашний график вместо сегодняшнего — кладём его в буфер следующего дня
                    updatedNextDay[schedule.profileId] = schedule
                }
                else -> {
                    // Сразу после 00:00 на странице оператора ещё висит вчерашняя дата:
                    // не подменяем новый день вчерашними отключениями
                    val promoted = updatedNextDay[schedule.profileId]?.takeIf { it.dateIso == currentDayIso }
                    if (promoted != null) {
                        updatedCache[schedule.profileId] = promoted
                        updatedNextDay.remove(schedule.profileId)
                    } else if (existing == null || existing.dateIso != currentDayIso) {
                        updatedCache[schedule.profileId] = createNewDayAwaitingSchedule(
                            profile = resolvedProfile,
                            dateIso = currentDayIso,
                            note = "${resolvedProfile.provider.shortLabel} • Ожидание публикации графика на $currentDayIso"
                        )
                    }
                }
            }

            if (nextDaySchedule != null) {
                when {
                    nextDaySchedule.dateIso > currentDayIso -> {
                        updatedNextDay[schedule.profileId] = nextDaySchedule
                    }
                    nextDaySchedule.dateIso == currentDayIso &&
                        (updatedCache[schedule.profileId]?.dateIso != currentDayIso ||
                            updatedCache[schedule.profileId]?.sourceLevel == DataSourceLevel.LOCAL_CACHE) -> {
                        updatedCache[schedule.profileId] = nextDaySchedule
                    }
                }
            }

            current.copy(
                profiles = updatedProfiles,
                cachedSchedulesByProfile = updatedCache,
                nextDaySchedulesByProfile = updatedNextDay,
                lastSyncError = null
            )
        }
    }

    /**
     * Переводит локальный кэш на новую дату ровно при наступлении `00:00`:
     * если с вечера был предзагружен `nextDaySchedule` на наступивший день — мгновенно делает его активным.
     */
    suspend fun promoteSchedulesForNewDayIfNeeded(now: Calendar = Calendar.getInstance()): Boolean {
        val currentDayIso = formatIsoDate(now)
        var changed = false
        updateBundle { current ->
            val updatedCache = current.cachedSchedulesByProfile.toMutableMap()
            val updatedNextDay = current.nextDaySchedulesByProfile.toMutableMap()

            for (profile in current.profiles) {
                val cached = updatedCache[profile.id]
                val preloaded = updatedNextDay[profile.id]
                if (preloaded != null && preloaded.dateIso == currentDayIso && cached?.dateIso != currentDayIso) {
                    updatedCache[profile.id] = preloaded
                    updatedNextDay.remove(profile.id)
                    changed = true
                } else if (cached != null && cached.dateIso != currentDayIso) {
                    updatedCache[profile.id] = createNewDayAwaitingSchedule(
                        profile = profile,
                        dateIso = currentDayIso
                    )
                    changed = true
                }
            }

            updatedNextDay.entries.removeAll { (_, sched) -> sched.dateIso <= currentDayIso }

            if (changed) {
                current.copy(
                    cachedSchedulesByProfile = updatedCache,
                    nextDaySchedulesByProfile = updatedNextDay
                )
            } else {
                current
            }
        }
        return changed
    }

    suspend fun recordSyncError(errorMessage: String) {
        updateBundle { current ->
            current.copy(lastSyncError = errorMessage)
        }
    }

    suspend fun saveSelectedSkin(skinId: SkinId) {
        updateBundle { current ->
            current.copy(selectedSkinId = skinId)
        }
    }

    private suspend fun updateBundle(transform: (PersistedScheduleBundle) -> PersistedScheduleBundle) {
        context.scheduleDataStore.edit { prefs ->
            val currentRaw = prefs[KEY_BUNDLE_JSON]
            val current = if (currentRaw.isNullOrBlank()) {
                createEmptyBundle()
            } else {
                runCatching { json.decodeFromString<PersistedScheduleBundle>(currentRaw) }
                    .getOrElse { createEmptyBundle() }
                    .let { normalizeBundle(it) }
            }
            val updated = normalizeBundle(transform(current))
            prefs[KEY_BUNDLE_JSON] = json.encodeToString(PersistedScheduleBundle.serializer(), updated)
        }
    }

    private fun normalizeBundle(
        bundle: PersistedScheduleBundle,
        currentDateIso: String = todayIso()
    ): PersistedScheduleBundle {
        // Удаляем старый демо-профиль по умолчанию ("default-home-cek-1-1"), оставляя только созданные пользователем графики
        val userProfiles = bundle.profiles.filterNot { it.id == LEGACY_DEMO_PROFILE_ID }
        if (userProfiles.isEmpty()) {
            return PersistedScheduleBundle(
                profiles = emptyList(),
                activeProfileId = "",
                cachedSchedulesByProfile = emptyMap(),
                nextDaySchedulesByProfile = emptyMap(),
                lastSyncError = null,
                selectedSkinId = bundle.selectedSkinId
            )
        }

        val activeId = if (userProfiles.any { it.id == bundle.activeProfileId }) {
            bundle.activeProfileId
        } else {
            userProfiles.first().id
        }
        val validIds = userProfiles.map { it.id }.toSet()
        val caches = bundle.cachedSchedulesByProfile
            .filterKeys { it in validIds }
            .toMutableMap()
        val nextDayCaches = bundle.nextDaySchedulesByProfile
            .filterKeys { it in validIds }
            .toMutableMap()

        for (profile in userProfiles) {
            val preloadedForToday = nextDayCaches[profile.id]?.takeIf { it.dateIso == currentDateIso }
            if (preloadedForToday != null && caches[profile.id]?.dateIso != currentDateIso) {
                caches[profile.id] = preloadedForToday
                nextDayCaches.remove(profile.id)
            }
            if (!caches.containsKey(profile.id)) {
                caches[profile.id] = DailyOutageSchedule.generateDeterministicForQueue(
                    profile = profile,
                    dateIso = currentDateIso
                )
            }
        }
        nextDayCaches.entries.removeAll { (_, sched) -> sched.dateIso <= currentDateIso }

        return bundle.copy(
            profiles = userProfiles,
            activeProfileId = activeId,
            cachedSchedulesByProfile = caches,
            nextDaySchedulesByProfile = nextDayCaches
        )
    }

    private fun createEmptyBundle(): PersistedScheduleBundle = PersistedScheduleBundle()

    companion object {
        private const val LEGACY_DEMO_PROFILE_ID = "default-home-cek-1-1"
        private val KEY_BUNDLE_JSON = stringPreferencesKey("persisted_schedule_bundle_v3")

        fun todayIso(): String = formatIsoDate(Calendar.getInstance())

        fun formatIsoDate(calendar: Calendar): String =
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(calendar.time)

        fun startOfDayMillis(calendar: Calendar): Long {
            val copy = (calendar.clone() as Calendar).apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            return copy.timeInMillis
        }

        fun createNewDayAwaitingSchedule(
            profile: ScheduleProfile,
            dateIso: String,
            note: String = "${profile.provider.shortLabel} • Новый день ($dateIso) • обновление графика…"
        ): DailyOutageSchedule = DailyOutageSchedule(
            profileId = profile.id,
            dateIso = dateIso,
            halfHourSlots = List(48) { PowerState.ON },
            updatedAtEpochMillis = 0L,
            sourceLevel = DataSourceLevel.LOCAL_CACHE,
            statusNote = note,
            effectiveFromSlot = 0,
            hasExplicitFullDayCoverage = false
        )

        /**
         * Возвращает актуальный график строго на запрошенную дату `targetDateIso`:
         * 1) Кэш сегодняшнего дня (`cached.dateIso == targetDateIso`);
         * 2) Предзагруженный график следующего дня (`nextDay.dateIso == targetDateIso`) — мгновенно в `00:00`;
         * 3) Чистый переходный слот нового дня (без показа вчерашнего устаревшего графика), пока идёт сетевое обновление.
         */
        fun resolveNextDaySchedule(
            bundle: PersistedScheduleBundle,
            profile: ScheduleProfile,
            targetDateIso: String = todayIso()
        ): DailyOutageSchedule? {
            val nextDay = bundle.nextDaySchedulesByProfile[profile.id] ?: return null
            return if (nextDay.dateIso > targetDateIso) nextDay else null
        }

        fun resolveScheduleForDate(
            bundle: PersistedScheduleBundle,
            profile: ScheduleProfile,
            targetDateIso: String = todayIso()
        ): DailyOutageSchedule {
            val cached = bundle.cachedSchedulesByProfile[profile.id]
            if (cached != null && cached.dateIso == targetDateIso) {
                return cached
            }
            val nextDay = bundle.nextDaySchedulesByProfile[profile.id]
            if (nextDay != null && nextDay.dateIso == targetDateIso) {
                return nextDay
            }
            return createNewDayAwaitingSchedule(
                profile = profile,
                dateIso = targetDateIso
            )
        }

        /**
         * Проверяет, требуется ли немедленное сетевое обновление после смены суток (00:00):
         * возвращает `true`, если для активного профиля ещё нет графика на текущую дату
         * ИЛИ если график был предзагружен ещё вчера до наступления полуночи (`updatedAtEpochMillis < startOfDayMillis`).
         */
        fun needsImmediateNewDaySync(
            bundle: PersistedScheduleBundle,
            now: Calendar = Calendar.getInstance()
        ): Boolean {
            if (bundle.profiles.isEmpty()) return false
            val currentDayIso = formatIsoDate(now)
            val midnightMillis = startOfDayMillis(now)
            val activeProfile = bundle.profiles.find { it.id == bundle.activeProfileId }
                ?: bundle.profiles.first()
            val cached = bundle.cachedSchedulesByProfile[activeProfile.id] ?: return true
            if (cached.dateIso != currentDayIso) return true
            if (cached.sourceLevel == DataSourceLevel.DEMO_PRESET) return true
            return cached.updatedAtEpochMillis < midnightMillis
        }

        /**
         * Сохраняет уже прошедшие слоты текущих суток (утренние/дневные отключения),
         * если новое обновление с сайта покрывает только оставшуюся часть дня.
         */
        fun mergePreservingTodayHistory(
            existing: DailyOutageSchedule?,
            incoming: DailyOutageSchedule,
            now: Calendar = Calendar.getInstance()
        ): DailyOutageSchedule {
            if (existing == null ||
                existing.dateIso != incoming.dateIso ||
                existing.sourceLevel == DataSourceLevel.DEMO_PRESET ||
                incoming.sourceLevel == DataSourceLevel.DEMO_PRESET ||
                existing.updatedAtEpochMillis == 0L
            ) {
                return incoming
            }

            if (incoming.hasExplicitFullDayCoverage && incoming.effectiveFromSlot == 0) {
                return incoming
            }

            val preserveUntilSlot = if (incoming.effectiveFromSlot > 0) {
                incoming.effectiveFromSlot.coerceIn(0, 48)
            } else {
                val currentSlot48 = (
                    now.get(Calendar.HOUR_OF_DAY) * 2 +
                        if (now.get(Calendar.MINUTE) >= 30) 1 else 0
                    ).coerceIn(0, 48)
                val firstIncomingOffSlot = incoming.halfHourSlots
                    .indexOfFirst { it == PowerState.OFF }
                    .let { if (it < 0) 48 else it }
                minOf(currentSlot48, firstIncomingOffSlot)
            }

            if (preserveUntilSlot <= 0) return incoming

            val mergedSlots = List(48) { idx ->
                if (idx < preserveUntilSlot) {
                    existing.halfHourSlots[idx]
                } else {
                    incoming.halfHourSlots[idx]
                }
            }

            return incoming.copy(
                halfHourSlots = mergedSlots,
                effectiveFromSlot = minOf(existing.effectiveFromSlot, incoming.effectiveFromSlot),
                hasExplicitFullDayCoverage = existing.hasExplicitFullDayCoverage
            )
        }
    }
}
