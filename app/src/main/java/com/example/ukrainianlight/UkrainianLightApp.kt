package com.example.ukrainianlight

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.example.ukrainianlight.data.local.ScheduleLocalStore
import com.example.ukrainianlight.data.repository.ScheduleRepository
import com.example.ukrainianlight.widget.OutageClockWidgetProvider
import com.example.ukrainianlight.worker.ScheduleSyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class UkrainianLightApp : Application() {

    lateinit var repository: ScheduleRepository
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var lastObservedDateIso: String = ScheduleLocalStore.todayIso()

    private val timeAndDateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            val action = intent?.action ?: return
            val appContext = context.applicationContext
            val currentIso = ScheduleLocalStore.todayIso()
            val dateRolledOver = currentIso != lastObservedDateIso

            if (dateRolledOver ||
                action == Intent.ACTION_DATE_CHANGED ||
                action == Intent.ACTION_TIME_CHANGED ||
                action == Intent.ACTION_TIMEZONE_CHANGED
            ) {
                lastObservedDateIso = currentIso
                ScheduleSyncWorker.enqueueImmediateSync(appContext, replaceExisting = true)
                appScope.launch {
                    repository.onDayRolloverOrCheckRefresh(forceNetworkRefresh = true)
                }
                return
            }

            when (action) {
                Intent.ACTION_SCREEN_ON -> {
                    OutageClockWidgetProvider.requestFullWidgetUpdate(appContext)
                    appScope.launch {
                        repository.onDayRolloverOrCheckRefresh(forceNetworkRefresh = false)
                    }
                }
                Intent.ACTION_TIME_TICK -> {
                    OutageClockWidgetProvider.requestFullWidgetUpdate(appContext)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        repository = ScheduleRepository(applicationContext)
        ScheduleSyncWorker.ensurePeriodicSyncScheduled(applicationContext)

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(
            this,
            timeAndDateReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }
}
