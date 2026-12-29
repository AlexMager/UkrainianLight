package com.example.ukrainianlight.worker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.ukrainianlight.data.repository.ScheduleRepository
import java.util.concurrent.TimeUnit

/**
 * Фоновый планировщик обновления графиков отключений (п. 3.2 ТЗ):
 * - Интервал PeriodicWorkRequest: каждые 30 минут.
 * - Обновляет все сохранённые профили пользователя (включая предзагрузку графика следующего дня tomorrow).
 * - При сбое обоих уровней (API + HTML-парсер) или отсутствии сети сохраняет локальный кэш
 *   и планирует отложенный повтор запроса при появлении интернет-соединения (`Result.retry()`).
 */
class ScheduleSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val repository = ScheduleRepository(applicationContext)
        val succeeded = repository.refreshAllProfilesSchedules()

        return if (succeeded) {
            Result.success()
        } else if (runAttemptCount < MAX_RETRY_ATTEMPTS) {
            Result.retry()
        } else {
            Result.success()
        }
    }

    companion object {
        private const val PERIODIC_WORK_NAME = "ukrainian_light_periodic_schedule_sync_30m"
        private const val IMMEDIATE_WORK_NAME = "ukrainian_light_immediate_schedule_sync"
        private const val SYNC_INTERVAL_MINUTES = 30L
        private const val MAX_RETRY_ATTEMPTS = 3

        private fun networkConstraints(): Constraints {
            return Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
        }

        /**
         * Регистрирует периодическое обновление 1 раз в 30 минут (безопасно вызывать повторно из Application и AppWidgetProvider).
         */
        fun ensurePeriodicSyncScheduled(context: Context) {
            val periodicRequest = PeriodicWorkRequestBuilder<ScheduleSyncWorker>(
                SYNC_INTERVAL_MINUTES,
                TimeUnit.MINUTES
            )
                .setConstraints(networkConstraints())
                .setBackoffCriteria(
                    BackoffPolicy.EXPONENTIAL,
                    5,
                    TimeUnit.MINUTES
                )
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                periodicRequest
            )
        }

        /**
         * Запускает однократную синхронизацию при наступлении новых суток (00:00), восстановлении сети или ручном запросе из виджета.
         */
        fun enqueueImmediateSync(
            context: Context,
            replaceExisting: Boolean = false
        ) {
            val oneTimeRequest = OneTimeWorkRequestBuilder<ScheduleSyncWorker>()
                .setConstraints(networkConstraints())
                .setBackoffCriteria(
                    BackoffPolicy.EXPONENTIAL,
                    2,
                    TimeUnit.MINUTES
                )
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                IMMEDIATE_WORK_NAME,
                if (replaceExisting) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                oneTimeRequest
            )
        }
    }
}
