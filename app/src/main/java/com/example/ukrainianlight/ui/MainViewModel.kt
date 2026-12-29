package com.example.ukrainianlight.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ukrainianlight.UkrainianLightApp
import com.example.ukrainianlight.data.local.ScheduleLocalStore
import com.example.ukrainianlight.data.model.DailyOutageSchedule
import com.example.ukrainianlight.data.model.PowerProvider
import com.example.ukrainianlight.data.model.ScheduleProfile
import com.example.ukrainianlight.data.model.SkinId
import com.example.ukrainianlight.data.repository.ScheduleRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class MainScreenUiState(
    val profiles: List<ScheduleProfile> = emptyList(),
    val activeProfile: ScheduleProfile? = null,
    val schedule: DailyOutageSchedule? = null,
    val nextDaySchedule: DailyOutageSchedule? = null,
    val isLoaded: Boolean = true,
    val isRefreshing: Boolean = false,
    val lastSyncError: String? = null,
    val editingProfile: ScheduleProfile? = null,
    val selectedSkinId: SkinId = SkinId.CLASSIC,
    val isSkinPickerOpen: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: ScheduleRepository =
        (application as? UkrainianLightApp)?.repository ?: ScheduleRepository(application)

    private val isRefreshingFlow = MutableStateFlow(false)
    private val editingProfileFlow = MutableStateFlow<ScheduleProfile?>(null)
    private val currentDateIsoFlow = MutableStateFlow(ScheduleLocalStore.todayIso())
    private val isSkinPickerOpenFlow = MutableStateFlow(false)

    val uiState: StateFlow<MainScreenUiState> = combine(
        repository.bundleFlow,
        isRefreshingFlow,
        editingProfileFlow,
        currentDateIsoFlow,
        isSkinPickerOpenFlow
    ) { bundle, isRefreshing, editing, currentDateIso, isSkinPickerOpen ->
        val activeState = repository.mapBundleToActiveState(bundle, currentDateIso)
        MainScreenUiState(
            profiles = activeState.profiles,
            activeProfile = activeState.activeProfile,
            schedule = activeState.schedule,
            nextDaySchedule = activeState.nextDaySchedule,
            isLoaded = true,
            isRefreshing = isRefreshing,
            lastSyncError = activeState.lastSyncError,
            editingProfile = editing,
            selectedSkinId = activeState.selectedSkinId,
            isSkinPickerOpen = isSkinPickerOpen
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = MainScreenUiState(isLoaded = false)
    )

    init {
        viewModelScope.launch {
            if (repository.getActiveStateSnapshot().activeProfile != null) {
                isRefreshingFlow.value = true
                try {
                    repository.onDayRolloverOrCheckRefresh(forceNetworkRefresh = true)
                } finally {
                    isRefreshingFlow.value = false
                }
            }
        }

        // Непрерывный контроль наступления новых суток (00:00), пока приложение запущено:
        // ровно при смене даты мгновенно переключает циферблат на график следующего дня и обновляет его из сети
        viewModelScope.launch {
            while (isActive) {
                val now = System.currentTimeMillis()
                val nextMidnightMillis = ScheduleLocalStore.startOfDayMillis(
                    java.util.Calendar.getInstance().apply {
                        timeInMillis = now
                        add(java.util.Calendar.DAY_OF_YEAR, 1)
                    }
                )
                val waitMillis = (nextMidnightMillis - now + 150L).coerceIn(1_000L, 15_000L)
                delay(waitMillis)
                checkDayRolloverOnForeground()
            }
        }
    }

    /**
     * Вызывается по таймеру полуночи и при возврате приложения на экран (`ON_RESUME`):
     * если наступили новые сутки — мгновенно переключает дату и без ожидания 30-минутного таймера загружает свежий график.
     */
    fun checkDayRolloverOnForeground() {
        val today = ScheduleLocalStore.todayIso()
        val dateChanged = today != currentDateIsoFlow.value
        if (dateChanged) {
            currentDateIsoFlow.value = today
        }

        viewModelScope.launch {
            val snapshot = repository.getActiveStateSnapshot()
            if (snapshot.activeProfile == null) return@launch
            val scheduleDateMismatch = snapshot.schedule?.dateIso != today
            if (!dateChanged && !scheduleDateMismatch) return@launch

            isRefreshingFlow.value = true
            try {
                repository.onDayRolloverOrCheckRefresh(forceNetworkRefresh = true)
            } finally {
                isRefreshingFlow.value = false
            }
        }
    }

    fun refreshNow() {
        if (isRefreshingFlow.value) return
        currentDateIsoFlow.value = ScheduleLocalStore.todayIso()
        viewModelScope.launch {
            if (repository.getActiveStateSnapshot().activeProfile == null) return@launch
            isRefreshingFlow.value = true
            try {
                repository.refreshAllProfilesSchedules()
            } finally {
                isRefreshingFlow.value = false
            }
        }
    }

    fun selectProfile(profileId: String) {
        viewModelScope.launch {
            repository.selectActiveProfile(profileId)
            refreshNow()
        }
    }

    fun openEditCurrentProfile() {
        val current = uiState.value.activeProfile ?: return
        editingProfileFlow.value = current
    }

    fun openCreateNewProfile() {
        editingProfileFlow.value = ScheduleProfile(
            title = "",
            city = "",
            address = "",
            provider = PowerProvider.DTEK,
            queue = ""
        )
    }

    fun dismissProfileEditor() {
        editingProfileFlow.value = null
    }

    fun saveProfile(profile: ScheduleProfile) {
        editingProfileFlow.value = null
        viewModelScope.launch {
            isRefreshingFlow.value = true
            try {
                repository.saveAndActivateProfile(profile)
            } finally {
                isRefreshingFlow.value = false
            }
        }
    }

    suspend fun detectProviderAndQueueByAddress(
        city: String,
        address: String,
        preferredProvider: PowerProvider,
        candidateProviders: List<PowerProvider>
    ): com.example.ukrainianlight.data.model.AddressProviderQueueMatch? =
        repository.detectProviderAndQueueByAddress(
            city = city,
            address = address,
            preferredProvider = preferredProvider,
            candidateProviders = candidateProviders
        )

    suspend fun discoverCityQueues(
        city: String
    ): com.example.ukrainianlight.data.model.CityQueuesDiscovery = repository.discoverCityQueues(city)

    suspend fun suggestAddresses(
        city: String,
        query: String,
        candidateProviders: List<PowerProvider>
    ): List<com.example.ukrainianlight.data.model.AddressAutocompleteSuggestion> =
        repository.suggestAddresses(
            city = city,
            query = query,
            candidateProviders = candidateProviders
        )

    fun deleteProfile(profileId: String) {
        editingProfileFlow.value = null
        viewModelScope.launch {
            repository.deleteProfile(profileId)
        }
    }

    fun openSkinPicker() {
        isSkinPickerOpenFlow.value = true
    }

    fun dismissSkinPicker() {
        isSkinPickerOpenFlow.value = false
    }

    fun selectSkin(skinId: SkinId) {
        isSkinPickerOpenFlow.value = false
        viewModelScope.launch {
            repository.selectSkin(skinId)
        }
    }
}
