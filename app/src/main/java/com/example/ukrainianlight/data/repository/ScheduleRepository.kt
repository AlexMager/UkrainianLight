package com.example.ukrainianlight.data.repository

import android.content.Context
import com.example.ukrainianlight.data.local.PersistedScheduleBundle
import com.example.ukrainianlight.data.local.ScheduleLocalStore
import com.example.ukrainianlight.data.model.DailyOutageSchedule
import com.example.ukrainianlight.data.model.DataSourceLevel
import com.example.ukrainianlight.data.model.ScheduleProfile
import com.example.ukrainianlight.data.model.SkinId
import com.example.ukrainianlight.data.remote.HybridFetchResult
import com.example.ukrainianlight.data.remote.HybridScheduleDataSource
import com.example.ukrainianlight.widget.OutageClockWidgetProvider
import kotlinx.coroutines.flow.Flow
import java.util.Calendar

data class ActiveScheduleState(
    val profiles: List<ScheduleProfile>,
    val activeProfile: ScheduleProfile?,
    val schedule: DailyOutageSchedule?,
    val nextDaySchedule: DailyOutageSchedule? = null,
    val lastSyncError: String?,
    val selectedSkinId: SkinId = SkinId.CLASSIC
)

/**
 * Репозиторий графиков отключений.
 * Координирует гибридный сетевой модуль (API -> HTML-парсер), локальный кэш DataStore
 * (включая буфер графика следующего дня для мгновенного перехода через `00:00`) и обновление виджета.
 */
class ScheduleRepository(
    private val appContext: Context,
    private val localStore: ScheduleLocalStore = ScheduleLocalStore(appContext),
    private val remoteDataSource: HybridScheduleDataSource = HybridScheduleDataSource()
) {

    val bundleFlow: Flow<PersistedScheduleBundle> = localStore.stateFlow

    suspend fun getActiveStateSnapshot(): ActiveScheduleState {
        val bundle = localStore.getSnapshot()
        return mapBundleToActiveState(bundle)
    }

    fun mapBundleToActiveState(
        bundle: PersistedScheduleBundle,
        targetDateIso: String = ScheduleLocalStore.todayIso()
    ): ActiveScheduleState {
        if (bundle.profiles.isEmpty()) {
            return ActiveScheduleState(
                profiles = emptyList(),
                activeProfile = null,
                schedule = null,
                lastSyncError = null,
                selectedSkinId = bundle.selectedSkinId
            )
        }
        val activeProfile = bundle.profiles.find { it.id == bundle.activeProfileId }
            ?: bundle.profiles.first()
        val schedule = ScheduleLocalStore.resolveScheduleForDate(
            bundle = bundle,
            profile = activeProfile,
            targetDateIso = targetDateIso
        )
        val nextDaySchedule = ScheduleLocalStore.resolveNextDaySchedule(
            bundle = bundle,
            profile = activeProfile,
            targetDateIso = targetDateIso
        )
        return ActiveScheduleState(
            profiles = bundle.profiles,
            activeProfile = activeProfile,
            schedule = schedule,
            nextDaySchedule = nextDaySchedule,
            lastSyncError = bundle.lastSyncError,
            selectedSkinId = bundle.selectedSkinId
        )
    }

    /**
     * Проверяет переход через полночь (`00:00`):
     * 1) Мгновенно переключает локальный кэш и виджет на предзагруженный график нового дня (если он был загружен вечером)
     *    или чистый слот новых суток (чтобы вчерашний график не оставался на циферблате после 00:00);
     * 2) Немедленно запускает сетевую загрузку актуального графика нового дня без ожидания 30-минутного таймера.
     */
    suspend fun onDayRolloverOrCheckRefresh(forceNetworkRefresh: Boolean = false): Boolean {
        val now = Calendar.getInstance()
        val promoted = localStore.promoteSchedulesForNewDayIfNeeded(now)
        if (promoted) {
            OutageClockWidgetProvider.requestFullWidgetUpdate(appContext)
        }

        val bundle = localStore.getSnapshot()
        if (bundle.profiles.isEmpty()) return true

        val shouldSyncNow = forceNetworkRefresh ||
            promoted ||
            ScheduleLocalStore.needsImmediateNewDaySync(bundle, now)

        return if (shouldSyncNow) {
            refreshAllProfilesSchedules()
        } else {
            true
        }
    }

    /**
     * Обновляет сначала активный профиль (для минимальной задержки UI/виджета), а затем остальные сохранённые профили.
     */
    suspend fun refreshAllProfilesSchedules(): Boolean {
        val bundle = localStore.getSnapshot()
        if (bundle.profiles.isEmpty()) return true

        val activeProfile = bundle.profiles.find { it.id == bundle.activeProfileId }
            ?: bundle.profiles.first()
        var allSucceeded = refreshProfileSchedule(activeProfile)

        for (profile in bundle.profiles) {
            if (profile.id == activeProfile.id) continue
            if (!refreshProfileSchedule(profile)) {
                allSucceeded = false
            }
        }
        return allSucceeded
    }

    /**
     * Обновляет активный график через гибридную архитектуру (Уровень 1 API -> Уровень 2 HTML-парсер).
     * Если пользователь ещё не добавил ни одного графика, возвращает `true` без сетевых запросов.
     */
    suspend fun refreshActiveSchedule(): Boolean {
        val activeProfile = getActiveStateSnapshot().activeProfile ?: return true
        return refreshProfileSchedule(activeProfile)
    }

    suspend fun refreshProfileSchedule(profile: ScheduleProfile): Boolean {
        return when (val result = remoteDataSource.fetchSchedule(profile)) {
            is HybridFetchResult.Success -> {
                localStore.saveFetchedScheduleWithResolvedQueue(
                    schedule = result.schedule,
                    nextDaySchedule = result.nextDaySchedule,
                    resolvedQueue = result.resolvedQueue,
                    resolvedProvider = result.resolvedProvider
                )
                OutageClockWidgetProvider.requestFullWidgetUpdate(appContext)
                true
            }
            is HybridFetchResult.Failure -> {
                val today = ScheduleLocalStore.todayIso()
                val currentBundle = localStore.getSnapshot()
                val existing = currentBundle.cachedSchedulesByProfile[profile.id]
                if (existing != null &&
                    existing.dateIso == today &&
                    existing.sourceLevel != DataSourceLevel.DEMO_PRESET
                ) {
                    localStore.saveFetchedSchedule(
                        existing.copy(
                            sourceLevel = DataSourceLevel.LOCAL_CACHE,
                            statusNote = "Офлайн-кэш • ожидание сети"
                        )
                    )
                }
                localStore.recordSyncError(result.errorMessage)
                OutageClockWidgetProvider.requestFullWidgetUpdate(appContext)
                false
            }
        }
    }

    suspend fun detectProviderAndQueueByAddress(
        city: String,
        address: String,
        preferredProvider: com.example.ukrainianlight.data.model.PowerProvider,
        candidateProviders: List<com.example.ukrainianlight.data.model.PowerProvider>
    ): com.example.ukrainianlight.data.model.AddressProviderQueueMatch? =
        remoteDataSource.detectProviderAndQueueByAddress(
            city = city,
            address = address,
            preferredProvider = preferredProvider,
            candidateProviders = candidateProviders
        )

    suspend fun discoverCityQueues(
        city: String
    ): com.example.ukrainianlight.data.model.CityQueuesDiscovery = remoteDataSource.discoverCityQueues(city)

    suspend fun suggestAddresses(
        city: String,
        query: String,
        candidateProviders: List<com.example.ukrainianlight.data.model.PowerProvider>
    ): List<com.example.ukrainianlight.data.model.AddressAutocompleteSuggestion> =
        remoteDataSource.suggestAddresses(
            city = city,
            query = query,
            candidateProviders = candidateProviders
        )

    suspend fun saveAndActivateProfile(profile: ScheduleProfile): Boolean {
        localStore.saveProfile(profile, makeActive = true)
        OutageClockWidgetProvider.requestFullWidgetUpdate(appContext)
        return refreshProfileSchedule(profile)
    }

    suspend fun selectActiveProfile(profileId: String) {
        localStore.selectActiveProfile(profileId)
        OutageClockWidgetProvider.requestFullWidgetUpdate(appContext)
    }

    suspend fun deleteProfile(profileId: String) {
        localStore.deleteProfile(profileId)
        OutageClockWidgetProvider.requestFullWidgetUpdate(appContext)
    }

    suspend fun selectSkin(skinId: SkinId) {
        localStore.saveSelectedSkin(skinId)
        OutageClockWidgetProvider.requestFullWidgetUpdate(appContext)
    }
}
