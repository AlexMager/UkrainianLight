package com.example.ukrainianlight

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ukrainianlight.ui.MainViewModel
import com.example.ukrainianlight.ui.screens.MainOutageScreen
import com.example.ukrainianlight.ui.theme.UkrainianLightTheme
import com.example.ukrainianlight.ui.theme.SkinRegistry

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applySystemBars(lightAppearance = false)
        setContent {
            val viewModel: MainViewModel = viewModel()
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val darkTheme = isSystemInDarkTheme()
            val lightAppearance = SkinRegistry.specFor(uiState.selectedSkinId, darkTheme).isLightAppearance

            // Светлые скины (Для пожилых, Молодёжный в светлой теме) требуют тёмных иконок системных панелей.
            LaunchedEffect(lightAppearance) {
                applySystemBars(lightAppearance)
            }

            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                viewModel.checkDayRolloverOnForeground()
            }

            UkrainianLightTheme(skinId = uiState.selectedSkinId, darkTheme = darkTheme) {
                MainOutageScreen(
                    uiState = uiState,
                    onSelectProfile = viewModel::selectProfile,
                    onEditCurrentProfile = viewModel::openEditCurrentProfile,
                    onCreateNewProfile = viewModel::openCreateNewProfile,
                    onRefresh = viewModel::refreshNow,
                    onSaveProfile = viewModel::saveProfile,
                    onDeleteProfile = viewModel::deleteProfile,
                    onDismissEditor = viewModel::dismissProfileEditor,
                    onDetectProviderAndQueueByAddress = viewModel::detectProviderAndQueueByAddress,
                    onDiscoverCityQueues = viewModel::discoverCityQueues,
                    onSuggestAddresses = viewModel::suggestAddresses,
                    onOpenSkinPicker = viewModel::openSkinPicker,
                    onSelectSkin = viewModel::selectSkin,
                    onDismissSkinPicker = viewModel::dismissSkinPicker
                )
            }
        }
    }

    private fun applySystemBars(lightAppearance: Boolean) {
        val transparent = android.graphics.Color.TRANSPARENT
        val style = if (lightAppearance) {
            SystemBarStyle.light(transparent, transparent)
        } else {
            SystemBarStyle.dark(transparent)
        }
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }
}
