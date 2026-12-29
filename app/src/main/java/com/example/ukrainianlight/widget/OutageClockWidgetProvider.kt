package com.example.ukrainianlight.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.example.ukrainianlight.MainActivity
import com.example.ukrainianlight.R
import com.example.ukrainianlight.data.local.ScheduleLocalStore
import com.example.ukrainianlight.data.model.DailyOutageSchedule
import com.example.ukrainianlight.data.model.DialSnapshot
import com.example.ukrainianlight.data.model.PowerState
import com.example.ukrainianlight.data.model.ScheduleDataState
import com.example.ukrainianlight.data.model.ScheduleProfile
import com.example.ukrainianlight.data.model.ScheduleSkinFormatter
import com.example.ukrainianlight.data.model.SkinId
import com.example.ukrainianlight.data.model.WidgetBucket
import com.example.ukrainianlight.data.repository.ScheduleRepository
import com.example.ukrainianlight.ui.clock.LampClockRenderer
import com.example.ukrainianlight.worker.ScheduleSyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Calendar
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Виджет рабочего стола графиков отключений света с поддержкой 4 скинов оформления
 * (`CLASSIC`, `DYNAMIC_M3`, `SIGNAL_PRO`, `SENIOR_60_PLUS`) и адаптивных размеров (`2x2`, `3x3`, `4x1`, `4x2`):
 * - В классическом скине (`CLASSIC`) на `2x2`/`3x3`/`4x2` отображается тёмный 24-часовой ламповый циферблат
 *   с живыми секундной и минутной стрелками (1 Гц через системный `AnalogClock`), а на узкой полосе `4x1` — линейный статус-бар.
 * - В скинах «Для пожилых», «Для среднего возраста» и «Молодёжный» применяются соответствующие макеты,
 *   непрозрачные подложки, контрастные цвета и плотность информации.
 * - Ровно при смене суток (`00:00` / `ACTION_DATE_CHANGED`) виджет мгновенно переключается на новый день
 *   и запускает сетевое обновление без ожидания 30-минутного таймера.
 */
class OutageClockWidgetProvider : AppWidgetProvider() {

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        ScheduleSyncWorker.ensurePeriodicSyncScheduled(context.applicationContext)
        scheduleNextHalfHourBoundaryTick(context.applicationContext)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        cancelHalfHourBoundaryTick(context.applicationContext)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val appContext = context.applicationContext
        ScheduleSyncWorker.ensurePeriodicSyncScheduled(appContext)
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                renderAllWidgets(appContext, appWidgetManager, appWidgetIds)
                syncImmediatelyIfNewDayNeeded(appContext, forceNetwork = false)
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                renderAllWidgets(context.applicationContext, appWidgetManager, intArrayOf(appWidgetId))
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val appContext = context.applicationContext
        when (intent.action) {
            ACTION_REFRESH_WIDGET -> {
                ScheduleSyncWorker.enqueueImmediateSync(appContext, replaceExisting = true)
                val pendingResult = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
                    try {
                        renderAllActiveWidgets(appContext)
                        withTimeoutOrNull(DIRECT_SYNC_BUDGET_MS) {
                            ScheduleRepository(appContext).refreshAllProfilesSchedules()
                        }
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> {
                ScheduleSyncWorker.ensurePeriodicSyncScheduled(appContext)
                ScheduleSyncWorker.enqueueImmediateSync(appContext, replaceExisting = true)
                val pendingResult = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
                    try {
                        renderAllActiveWidgets(appContext)
                        syncImmediatelyIfNewDayNeeded(appContext, forceNetwork = true)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            ACTION_WIDGET_SLOT_TICK,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_BOOT_COMPLETED -> {
                ScheduleSyncWorker.ensurePeriodicSyncScheduled(appContext)
                val pendingResult = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
                    try {
                        renderAllActiveWidgets(appContext)
                        syncImmediatelyIfNewDayNeeded(appContext, forceNetwork = false)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_REFRESH_WIDGET = "com.example.ukrainianlight.ACTION_REFRESH_WIDGET"
        const val ACTION_WIDGET_SLOT_TICK = "com.example.ukrainianlight.ACTION_WIDGET_SLOT_TICK"
        private const val DIRECT_SYNC_BUDGET_MS = 8_000L

        fun requestFullWidgetUpdate(context: Context) {
            val appContext = context.applicationContext
            CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
                renderAllActiveWidgets(appContext)
            }
        }

        private suspend fun syncImmediatelyIfNewDayNeeded(
            appContext: Context,
            forceNetwork: Boolean
        ) {
            val store = ScheduleLocalStore(appContext)
            val now = Calendar.getInstance()
            val promoted = store.promoteSchedulesForNewDayIfNeeded(now)
            if (promoted) {
                renderAllActiveWidgets(appContext)
            }

            val snapshot = store.getSnapshot()
            if (snapshot.profiles.isEmpty()) return

            val needsSync = forceNetwork ||
                promoted ||
                ScheduleLocalStore.needsImmediateNewDaySync(snapshot, now)

            if (needsSync) {
                ScheduleSyncWorker.enqueueImmediateSync(appContext, replaceExisting = true)
                val refreshed = withTimeoutOrNull(DIRECT_SYNC_BUDGET_MS) {
                    ScheduleRepository(appContext).refreshAllProfilesSchedules()
                } == true
                if (refreshed) {
                    renderAllActiveWidgets(appContext)
                }
            }
        }

        private suspend fun renderAllActiveWidgets(appContext: Context) {
            val manager = AppWidgetManager.getInstance(appContext)
            val component = ComponentName(appContext, OutageClockWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isEmpty()) return
            renderAllWidgets(appContext, manager, ids)
        }

        private suspend fun renderAllWidgets(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetIds: IntArray
        ) {
            if (appWidgetIds.isEmpty()) return

            val store = ScheduleLocalStore(context)
            val bundle = store.getSnapshot()
            val activeProfile = bundle.profiles.find { it.id == bundle.activeProfileId }
                ?: bundle.profiles.firstOrNull()
            val skinId = bundle.selectedSkinId

            val now = Calendar.getInstance()
            val todayIso = ScheduleLocalStore.formatIsoDate(now)
            val memoryCapBytes = calculateWidgetMemoryCapBytes(context)

            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openAppPendingIntent = PendingIntent.getActivity(
                context,
                0,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val refreshIntent = Intent(context, OutageClockWidgetProvider::class.java).apply {
                action = ACTION_REFRESH_WIDGET
            }
            val refreshPendingIntent = PendingIntent.getBroadcast(
                context,
                1,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val schedule: DailyOutageSchedule? = activeProfile?.let { profile ->
                ScheduleLocalStore.resolveScheduleForDate(
                    bundle = bundle,
                    profile = profile,
                    targetDateIso = todayIso
                )
            }
            val nextDaySchedule: DailyOutageSchedule? = activeProfile?.let { profile ->
                ScheduleLocalStore.resolveNextDaySchedule(
                    bundle = bundle,
                    profile = profile,
                    targetDateIso = todayIso
                )
            }

            val snapshot: DialSnapshot = if (schedule != null) {
                schedule.toDialSnapshot(now, nextDaySchedule)
            } else {
                val currentSlot = now.get(Calendar.HOUR_OF_DAY) * 2 +
                    if (now.get(Calendar.MINUTE) >= 30) 1 else 0
                DialSnapshot(
                    halfHourSlots48 = List(48) { PowerState.ON },
                    currentSlotIndex48 = currentSlot,
                    currentPowerState = PowerState.ON,
                    minutesUntilNextChange = null,
                    nextTransitionTimeLabel = null
                )
            }

            val dataState = ScheduleDataState.resolve(
                profile = activeProfile,
                schedule = schedule,
                lastSyncError = bundle.lastSyncError,
                nowMillis = now.timeInMillis
            )

            for (widgetId in appWidgetIds) {
                val options = appWidgetManager.getAppWidgetOptions(widgetId)
                val bucket = resolveWidgetBucket(options)

                val views = when (skinId) {
                    SkinId.CLASSIC -> buildClassicWidgetViews(
                        context = context,
                        bucket = bucket,
                        options = options,
                        memoryCapBytes = memoryCapBytes,
                        activeProfile = activeProfile,
                        schedule = schedule,
                        snapshot = snapshot,
                        now = now,
                        openAppPendingIntent = openAppPendingIntent,
                        refreshPendingIntent = refreshPendingIntent
                    )

                    SkinId.SENIOR_60_PLUS -> buildSeniorWidgetViews(
                        context = context,
                        bucket = bucket,
                        activeProfile = activeProfile,
                        schedule = schedule,
                        snapshot = snapshot,
                        dataState = dataState,
                        now = now,
                        openAppPendingIntent = openAppPendingIntent,
                        refreshPendingIntent = refreshPendingIntent
                    )

                    SkinId.SIGNAL_PRO -> buildSignalWidgetViews(
                        context = context,
                        bucket = bucket,
                        options = options,
                        activeProfile = activeProfile,
                        schedule = schedule,
                        snapshot = snapshot,
                        dataState = dataState,
                        now = now,
                        openAppPendingIntent = openAppPendingIntent,
                        refreshPendingIntent = refreshPendingIntent
                    )

                    SkinId.DYNAMIC_M3 -> buildDynamicWidgetViews(
                        context = context,
                        bucket = bucket,
                        options = options,
                        activeProfile = activeProfile,
                        schedule = schedule,
                        snapshot = snapshot,
                        dataState = dataState,
                        now = now,
                        openAppPendingIntent = openAppPendingIntent,
                        refreshPendingIntent = refreshPendingIntent
                    )
                }

                appWidgetManager.updateAppWidget(widgetId, views)
            }

            scheduleNextHalfHourBoundaryTick(context)
        }

        private fun resolveWidgetBucket(options: Bundle?): WidgetBucket {
            val minW = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 220)
                ?.takeIf { it > 0 } ?: 220
            val minH = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 220)
                ?.takeIf { it > 0 } ?: 220
            return WidgetBucket.fromDimensionsDp(widthDp = minW, heightDp = minH)
        }

        // --------------------------------------------------------------------
        // СКИН №1 — КЛАССИЧЕСКИЙ (24-часовой ламповый циферблат + 4x1 полоса)
        // --------------------------------------------------------------------
        private fun buildClassicWidgetViews(
            context: Context,
            bucket: WidgetBucket,
            options: Bundle?,
            memoryCapBytes: Long,
            activeProfile: ScheduleProfile?,
            schedule: DailyOutageSchedule?,
            snapshot: DialSnapshot,
            now: Calendar,
            openAppPendingIntent: PendingIntent,
            refreshPendingIntent: PendingIntent
        ): RemoteViews {
            val isPowerOn = snapshot.currentPowerState == PowerState.ON
            val isAwaitingNewDayPost = schedule != null && schedule.updatedAtEpochMillis == 0L

            val widgetTitle: String
            val profileSubtitle: String
            val statusBadgeText: String
            val statusBadgeTextColor: Int
            val statusBadgeBgRes: Int

            if (activeProfile == null || schedule == null) {
                widgetTitle = "Нет графика"
                profileSubtitle = "Нажмите, чтобы добавить адрес"
                statusBadgeText = "➕ Добавьте график в приложении"
                statusBadgeTextColor = 0xFFE6DAC6.toInt()
                statusBadgeBgRes = R.drawable.widget_status_pill_off
            } else {
                widgetTitle = activeProfile.title
                profileSubtitle = buildList {
                    if (activeProfile.city.isNotBlank()) add(activeProfile.city)
                    add(activeProfile.provider.shortLabel)
                    add("Черга ${activeProfile.queue}")
                }.joinToString(" • ")

                val hasOutagesToday = schedule.halfHourSlots.any { it == PowerState.OFF }
                val dayPrefix = if (snapshot.isNextTransitionTomorrow) "завтра " else ""
                statusBadgeText = when {
                    isAwaitingNewDayPost -> "🔄 Обновление графика нового дня…"
                    isPowerOn -> {
                        val next = snapshot.nextTransitionTimeLabel
                            ?.let { " • откл. ${dayPrefix}в $it" }
                            ?: if (hasOutagesToday) " • до конца дня" else ""
                        "⚡ Сейчас свет есть$next"
                    }
                    else -> {
                        val next = snapshot.nextTransitionTimeLabel
                            ?.let { " • вкл. ${dayPrefix}в $it" }
                            ?: " • до конца дня"
                        "Сейчас отключение$next"
                    }
                }
                statusBadgeTextColor = if (isPowerOn) 0xFFFFF3C4.toInt() else 0xFFE6DAC6.toInt()
                statusBadgeBgRes = if (isPowerOn) {
                    R.drawable.widget_status_pill_on
                } else {
                    R.drawable.widget_status_pill_off
                }
            }

            if (bucket == WidgetBucket.WIDE_4X1) {
                val minuteOfDay = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
                val barBitmap = WidgetSkinGraphics.renderTimelineBitmap(
                    widthPx = 360,
                    heightPx = 22,
                    slots48 = snapshot.halfHourSlots48,
                    dayFractionElapsed = minuteOfDay / 1440f,
                    onArgb = 0xFFFFCA3A.toInt(),
                    offArgb = 0xFF2A241E.toInt(),
                    markerArgb = 0xFFFFF3B0.toInt(),
                    pillCorners = true
                )
                val header = if (activeProfile != null) {
                    "${activeProfile.title} • Черга ${activeProfile.queue}"
                } else {
                    widgetTitle
                }
                return RemoteViews(context.packageName, R.layout.widget_classic_strip_4x1).apply {
                    setTextViewText(R.id.widget_title, header)
                    setTextViewText(R.id.widget_status_badge, statusBadgeText)
                    setTextColor(R.id.widget_status_badge, statusBadgeTextColor)
                    setInt(R.id.widget_status_badge, "setBackgroundResource", statusBadgeBgRes)
                    setImageViewBitmap(R.id.widget_classic_4x1_bar, barBitmap)
                    setOnClickPendingIntent(R.id.widget_root, openAppPendingIntent)
                    setOnClickPendingIntent(R.id.widget_refresh_btn, refreshPendingIntent)
                }
            }

            val targetPx = computeSafeDialBitmapSizePx(context, options, memoryCapBytes)
            val dialBitmap = LampClockRenderer.renderWidgetBitmap(
                sizePx = targetPx,
                snapshot = snapshot,
                calendar = now
            )

            return RemoteViews(context.packageName, R.layout.widget_outage_clock).apply {
                setTextViewText(R.id.widget_title, widgetTitle)
                setTextViewText(R.id.widget_subtitle, profileSubtitle)
                setViewVisibility(
                    R.id.widget_subtitle,
                    if (bucket == WidgetBucket.SMALL_2X2) View.GONE else View.VISIBLE
                )
                setTextViewText(R.id.widget_status_badge, statusBadgeText)
                setTextColor(R.id.widget_status_badge, statusBadgeTextColor)
                setInt(R.id.widget_status_badge, "setBackgroundResource", statusBadgeBgRes)
                setImageViewBitmap(R.id.widget_clock_image, dialBitmap)
                setOnClickPendingIntent(R.id.widget_root, openAppPendingIntent)
                setOnClickPendingIntent(R.id.widget_refresh_btn, refreshPendingIntent)
            }
        }

        // --------------------------------------------------------------------
        // СКИН №2 — ДЛЯ ПОЖИЛЫХ (skin_02_senior_60plus, высокий контраст)
        // --------------------------------------------------------------------
        private fun buildSeniorWidgetViews(
            context: Context,
            bucket: WidgetBucket,
            activeProfile: ScheduleProfile?,
            schedule: DailyOutageSchedule?,
            snapshot: DialSnapshot,
            dataState: ScheduleDataState,
            now: Calendar,
            openAppPendingIntent: PendingIntent,
            refreshPendingIntent: PendingIntent
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_skin_senior)
            views.setOnClickPendingIntent(R.id.widget_root, openAppPendingIntent)
            views.setOnClickPendingIntent(R.id.widget_refresh_btn, refreshPendingIntent)
            views.setOnClickPendingIntent(R.id.widget_senior_4x1_refresh, refreshPendingIntent)

            if (activeProfile == null || schedule == null) {
                views.setViewVisibility(R.id.widget_senior_row_4x1, View.GONE)
                views.setViewVisibility(R.id.widget_senior_main_col, View.VISIBLE)
                views.setTextViewText(R.id.widget_title, "UkrainianLight")
                views.setTextViewText(R.id.widget_senior_status_headline, "НЕТ АДРЕСА")
                views.setTextColor(R.id.widget_senior_status_headline, 0xFF141413.toInt())
                views.setTextViewText(R.id.widget_senior_next_time, "Нажмите, чтобы добавить")
                views.setViewVisibility(R.id.widget_refresh_btn, View.GONE)
                return views
            }

            val isPowerOn = snapshot.currentPowerState == PowerState.ON
            val fgColor = if (isPowerOn) 0xFF0F5132.toInt() else 0xFF842029.toInt()
            val boxBgRes = if (isPowerOn) {
                R.drawable.widget_senior_status_on
            } else {
                R.drawable.widget_senior_status_off
            }
            val headline = if (isPowerOn) "СВЕТ ЕСТЬ" else "ОТКЛЮЧЕНИЕ"
            val dayPrefix = if (snapshot.isNextTransitionTomorrow) "завтра " else ""
            val nextText = when {
                snapshot.nextTransitionTimeLabel != null -> {
                    val verb = if (isPowerOn) "Отключат" else "Включат"
                    "$verb ${dayPrefix}в ${snapshot.nextTransitionTimeLabel}"
                }
                !isPowerOn -> "До конца дня (24:00)"
                schedule.halfHourSlots.any { it == PowerState.OFF } -> "Свет до конца дня"
                else -> "Без отключений сегодня"
            }

            if (bucket == WidgetBucket.WIDE_4X1) {
                views.setViewVisibility(R.id.widget_senior_row_4x1, View.VISIBLE)
                views.setViewVisibility(R.id.widget_senior_main_col, View.GONE)
                val shortNext = snapshot.nextTransitionTimeLabel
                    ?.let { " • ${dayPrefix}до $it" }
                    ?: if (!isPowerOn) " • до 24:00" else ""
                views.setTextViewText(R.id.widget_senior_4x1_status, "$headline$shortNext")
                views.setTextColor(R.id.widget_senior_4x1_status, fgColor)
                return views
            }

            views.setViewVisibility(R.id.widget_senior_row_4x1, View.GONE)
            views.setViewVisibility(R.id.widget_senior_main_col, View.VISIBLE)

            val freshSuffix = if (dataState != ScheduleDataState.ACTIVE) {
                " • ${dataState.shortBadge}"
            } else {
                ""
            }
            views.setTextViewText(
                R.id.widget_title,
                "${activeProfile.title} • Черга ${activeProfile.queue}$freshSuffix"
            )
            views.setInt(R.id.widget_senior_status_box, "setBackgroundResource", boxBgRes)
            views.setTextViewText(R.id.widget_senior_status_headline, headline)
            views.setTextColor(R.id.widget_senior_status_headline, fgColor)
            views.setTextViewText(R.id.widget_senior_next_time, nextText)

            when (bucket) {
                WidgetBucket.SMALL_2X2 -> {
                    views.setViewVisibility(R.id.widget_senior_intervals, View.GONE)
                    views.setViewVisibility(R.id.widget_refresh_btn, View.GONE)
                }
                WidgetBucket.LARGE_4X2 -> {
                    val upcoming = ScheduleSkinFormatter.upcomingOutageIntervals(schedule, now, maxCount = 2)
                    val intervalsLine = if (upcoming.isEmpty()) {
                        "Окна отключений: нет"
                    } else {
                        "Откл.: " + upcoming.joinToString(" • ") { it.rangeLabel }
                    }
                    views.setTextViewText(R.id.widget_senior_intervals, intervalsLine)
                    views.setViewVisibility(R.id.widget_senior_intervals, View.VISIBLE)
                    views.setViewVisibility(R.id.widget_refresh_btn, View.GONE)
                }
                WidgetBucket.MEDIUM_3X3, WidgetBucket.WIDE_4X1 -> {
                    views.setViewVisibility(R.id.widget_senior_intervals, View.GONE)
                    views.setViewVisibility(R.id.widget_refresh_btn, View.VISIBLE)
                }
            }
            return views
        }

        // --------------------------------------------------------------------
        // СКИН №3 — ДЛЯ СРЕДНЕГО ВОЗРАСТА (skin_03_signal_pro, инструментальный)
        // --------------------------------------------------------------------
        private fun buildSignalWidgetViews(
            context: Context,
            bucket: WidgetBucket,
            options: Bundle?,
            activeProfile: ScheduleProfile?,
            schedule: DailyOutageSchedule?,
            snapshot: DialSnapshot,
            dataState: ScheduleDataState,
            now: Calendar,
            openAppPendingIntent: PendingIntent,
            refreshPendingIntent: PendingIntent
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_skin_signal)
            views.setOnClickPendingIntent(R.id.widget_root, openAppPendingIntent)
            views.setOnClickPendingIntent(R.id.widget_refresh_btn, refreshPendingIntent)
            views.setOnClickPendingIntent(R.id.widget_signal_4x1_refresh, refreshPendingIntent)

            if (activeProfile == null || schedule == null) {
                views.setViewVisibility(R.id.widget_signal_row_4x1, View.GONE)
                views.setViewVisibility(R.id.widget_signal_main_col, View.VISIBLE)
                views.setTextViewText(R.id.widget_signal_status_pill, "EMPTY")
                views.setTextViewText(R.id.widget_signal_queue_chip, "—")
                views.setTextViewText(R.id.widget_title, "Нет активного профиля")
                views.setTextViewText(R.id.widget_signal_delta, "--:--")
                views.setTextViewText(R.id.widget_signal_next_label, "Нажмите для добавления")
                views.setViewVisibility(R.id.widget_signal_timeline_img, View.GONE)
                views.setViewVisibility(R.id.widget_signal_footer, View.GONE)
                return views
            }

            val isPowerOn = snapshot.currentPowerState == PowerState.ON
            val pillBg = if (isPowerOn) R.drawable.widget_signal_pill_on else R.drawable.widget_signal_pill_off
            val pillFg = if (isPowerOn) 0xFF3FB950.toInt() else 0xFFF85149.toInt()
            val effectiveDeltaMin = snapshot.minutesUntilNextChange
                ?: snapshot.minutesUntilEndOfDay.takeIf { it > 0 }
            val deltaStr = if (effectiveDeltaMin != null) {
                "-${ScheduleSkinFormatter.formatDeltaClock(effectiveDeltaMin)}"
            } else {
                "24:00"
            }
            val syncAge = ScheduleSkinFormatter.formatSyncAge(schedule.updatedAtEpochMillis, now.timeInMillis)
            val updatedClock = ScheduleSkinFormatter.formatUpdatedClockTime(schedule.updatedAtEpochMillis)

            if (bucket == WidgetBucket.WIDE_4X1) {
                views.setViewVisibility(R.id.widget_signal_row_4x1, View.VISIBLE)
                views.setViewVisibility(R.id.widget_signal_main_col, View.GONE)
                views.setInt(R.id.widget_signal_4x1_badge, "setBackgroundResource", pillBg)
                views.setTextColor(R.id.widget_signal_4x1_badge, pillFg)
                views.setTextViewText(R.id.widget_signal_4x1_badge, if (isPowerOn) "ON" else "OFF")
                views.setTextViewText(R.id.widget_signal_4x1_delta, deltaStr)
                views.setTextViewText(
                    R.id.widget_signal_4x1_meta,
                    "Ч.${activeProfile.queue} • $syncAge"
                )
                return views
            }

            views.setViewVisibility(R.id.widget_signal_row_4x1, View.GONE)
            views.setViewVisibility(R.id.widget_signal_main_col, View.VISIBLE)

            views.setInt(R.id.widget_signal_status_pill, "setBackgroundResource", pillBg)
            views.setTextColor(R.id.widget_signal_status_pill, pillFg)
            views.setTextViewText(
                R.id.widget_signal_status_pill,
                if (isPowerOn) "СВЕТ ЕСТЬ" else "ОТКЛЮЧЕНИЕ"
            )
            views.setTextViewText(R.id.widget_signal_queue_chip, "Ч. ${activeProfile.queue}")
            views.setTextViewText(
                R.id.widget_title,
                buildList {
                    add(activeProfile.title)
                    if (activeProfile.city.isNotBlank()) add(activeProfile.city)
                }.joinToString(" • ")
            )
            views.setTextViewText(R.id.widget_signal_delta, deltaStr)

            val dayPrefix = if (snapshot.isNextTransitionTomorrow) "завтра " else ""
            val nextLine = when {
                snapshot.nextTransitionTimeLabel != null -> {
                    val action = if (isPowerOn) "откл." else "вкл."
                    "$action ${dayPrefix}в ${snapshot.nextTransitionTimeLabel}"
                }
                !isPowerOn -> "до конца дня (24:00)"
                schedule.halfHourSlots.any { it == PowerState.OFF } -> "свет до 24:00"
                else -> "без отключений"
            }
            views.setTextViewText(R.id.widget_signal_next_label, nextLine)

            when (bucket) {
                WidgetBucket.SMALL_2X2 -> {
                    views.setViewVisibility(R.id.widget_signal_queue_chip, View.GONE)
                    views.setViewVisibility(R.id.widget_signal_timeline_img, View.GONE)
                    views.setViewVisibility(R.id.widget_signal_footer, View.GONE)
                }

                WidgetBucket.MEDIUM_3X3 -> {
                    views.setViewVisibility(R.id.widget_signal_queue_chip, View.VISIBLE)
                    views.setViewVisibility(R.id.widget_signal_timeline_img, View.GONE)
                    views.setViewVisibility(R.id.widget_signal_footer, View.VISIBLE)
                    views.setTextViewText(
                        R.id.widget_signal_footer,
                        "${activeProfile.provider.shortLabel} • обн. $updatedClock ($syncAge)"
                    )
                }

                WidgetBucket.LARGE_4X2, WidgetBucket.WIDE_4X1 -> {
                    views.setViewVisibility(R.id.widget_signal_queue_chip, View.VISIBLE)
                    val maxW = (options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 280) ?: 280)
                        .coerceIn(200, 480)
                    val minuteOfDay = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
                    val timelineBmp = WidgetSkinGraphics.renderTimelineBitmap(
                        widthPx = maxW * 2,
                        heightPx = 30,
                        slots48 = schedule.halfHourSlots,
                        dayFractionElapsed = minuteOfDay / 1440f,
                        onArgb = 0xFF3FB950.toInt(),
                        offArgb = 0xFFF85149.toInt(),
                        markerArgb = 0xFFE6EDF3.toInt(),
                        pillCorners = false
                    )
                    views.setImageViewBitmap(R.id.widget_signal_timeline_img, timelineBmp)
                    views.setViewVisibility(R.id.widget_signal_timeline_img, View.VISIBLE)
                    views.setViewVisibility(R.id.widget_signal_footer, View.VISIBLE)
                    views.setTextViewText(
                        R.id.widget_signal_footer,
                        "${activeProfile.provider.shortLabel} • ${ScheduleSkinFormatter.shortSourceCode(schedule.sourceLevel)} • ${dataState.shortBadge} ($updatedClock)"
                    )
                }
            }
            return views
        }

        // --------------------------------------------------------------------
        // СКИН №4 — МОЛОДЁЖНЫЙ (skin_04_dynamic_m3, Dynamic Color M3)
        // --------------------------------------------------------------------
        private fun buildDynamicWidgetViews(
            context: Context,
            bucket: WidgetBucket,
            options: Bundle?,
            activeProfile: ScheduleProfile?,
            schedule: DailyOutageSchedule?,
            snapshot: DialSnapshot,
            dataState: ScheduleDataState,
            now: Calendar,
            openAppPendingIntent: PendingIntent,
            refreshPendingIntent: PendingIntent
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_skin_dynamic)
            views.setOnClickPendingIntent(R.id.widget_root, openAppPendingIntent)
            views.setOnClickPendingIntent(R.id.widget_refresh_btn, refreshPendingIntent)
            views.setOnClickPendingIntent(R.id.widget_dynamic_4x1_refresh, refreshPendingIntent)

            val accentArgb = ContextCompat.getColor(context, R.color.widget_dynamic_accent)
            val offFgArgb = ContextCompat.getColor(context, R.color.widget_dynamic_off_fg)
            val onFgArgb = ContextCompat.getColor(context, R.color.widget_dynamic_on_fg)
            val trackArgb = ContextCompat.getColor(context, R.color.widget_dynamic_surface_high)
            val markerArgb = ContextCompat.getColor(context, R.color.widget_dynamic_text_primary)

            if (activeProfile == null || schedule == null) {
                views.setViewVisibility(R.id.widget_dynamic_row_4x1, View.GONE)
                views.setViewVisibility(R.id.widget_dynamic_main_col, View.VISIBLE)
                views.setTextViewText(R.id.widget_dynamic_status_pill, "➕ Нет адреса")
                views.setTextViewText(R.id.widget_title, "Нажмите, чтобы добавить график")
                views.setTextViewText(R.id.widget_dynamic_center_delta, "UkrainianLight")
                views.setTextViewText(R.id.widget_dynamic_center_next, "выберите город и чергу")
                views.setViewVisibility(R.id.widget_dynamic_windows_text, View.GONE)
                return views
            }

            val isPowerOn = snapshot.currentPowerState == PowerState.ON
            val pillRes = if (isPowerOn) R.drawable.widget_dynamic_pill_on else R.drawable.widget_dynamic_pill_off
            val pillTextColor = if (isPowerOn) onFgArgb else offFgArgb
            val pillLabel = if (isPowerOn) "⚡ Свет есть" else "Света нет"
            val progressInfo = ScheduleSkinFormatter.computeWindowProgress(schedule, now)
            val effectiveDeltaMin = snapshot.minutesUntilNextChange
                ?: snapshot.minutesUntilEndOfDay.takeIf { it > 0 }
            val deltaShort = ScheduleSkinFormatter.formatDeltaShort(effectiveDeltaMin)
            val dayPrefix = if (snapshot.isNextTransitionTomorrow) "завтра " else ""
            val nextLabel = when {
                snapshot.nextTransitionTimeLabel != null -> {
                    val word = if (isPowerOn) "до откл." else "до вкл."
                    "$word ${dayPrefix}в ${snapshot.nextTransitionTimeLabel}"
                }
                !isPowerOn -> "отключение до конца дня"
                schedule.halfHourSlots.any { it == PowerState.OFF } -> "свет до конца дня"
                else -> "без отключений"
            }

            if (bucket == WidgetBucket.WIDE_4X1) {
                views.setViewVisibility(R.id.widget_dynamic_row_4x1, View.VISIBLE)
                views.setViewVisibility(R.id.widget_dynamic_main_col, View.GONE)
                views.setInt(R.id.widget_dynamic_4x1_pill, "setBackgroundResource", pillRes)
                views.setTextColor(R.id.widget_dynamic_4x1_pill, pillTextColor)
                views.setTextViewText(R.id.widget_dynamic_4x1_pill, pillLabel)
                views.setTextViewText(R.id.widget_dynamic_4x1_next, "$nextLabel • $deltaShort")

                val barBmp = WidgetSkinGraphics.renderTimelineBitmap(
                    widthPx = 320,
                    heightPx = 20,
                    slots48 = schedule.halfHourSlots,
                    dayFractionElapsed = progressInfo.dayFractionElapsed,
                    onArgb = accentArgb,
                    offArgb = offFgArgb,
                    markerArgb = markerArgb,
                    pillCorners = true
                )
                views.setImageViewBitmap(R.id.widget_dynamic_4x1_bar, barBmp)
                return views
            }

            views.setViewVisibility(R.id.widget_dynamic_row_4x1, View.GONE)
            views.setViewVisibility(R.id.widget_dynamic_main_col, View.VISIBLE)
            views.setInt(R.id.widget_dynamic_status_pill, "setBackgroundResource", pillRes)
            views.setTextColor(R.id.widget_dynamic_status_pill, pillTextColor)
            views.setTextViewText(R.id.widget_dynamic_status_pill, pillLabel)
            views.setTextViewText(
                R.id.widget_title,
                "${activeProfile.title} • Черга ${activeProfile.queue}"
            )
            views.setTextViewText(R.id.widget_dynamic_center_delta, deltaShort)
            views.setTextViewText(R.id.widget_dynamic_center_next, nextLabel)

            when (bucket) {
                WidgetBucket.SMALL_2X2 -> {
                    views.setImageViewBitmap(R.id.widget_dynamic_arc_img, null)
                    val barBmp = WidgetSkinGraphics.renderTimelineBitmap(
                        widthPx = 240,
                        heightPx = 22,
                        slots48 = schedule.halfHourSlots,
                        dayFractionElapsed = progressInfo.dayFractionElapsed,
                        onArgb = accentArgb,
                        offArgb = offFgArgb,
                        markerArgb = markerArgb,
                        pillCorners = true
                    )
                    views.setImageViewBitmap(R.id.widget_dynamic_bar_img, barBmp)
                    views.setViewVisibility(R.id.widget_dynamic_bar_img, View.VISIBLE)
                    views.setViewVisibility(R.id.widget_refresh_btn, View.GONE)
                    views.setViewVisibility(R.id.widget_dynamic_windows_text, View.GONE)
                }

                WidgetBucket.LARGE_4X2 -> {
                    views.setImageViewBitmap(R.id.widget_dynamic_arc_img, null)
                    val maxW = (options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 280) ?: 280)
                        .coerceIn(200, 480)
                    val barBmp = WidgetSkinGraphics.renderTimelineBitmap(
                        widthPx = maxW * 2,
                        heightPx = 24,
                        slots48 = schedule.halfHourSlots,
                        dayFractionElapsed = progressInfo.dayFractionElapsed,
                        onArgb = accentArgb,
                        offArgb = offFgArgb,
                        markerArgb = markerArgb,
                        pillCorners = true
                    )
                    views.setImageViewBitmap(R.id.widget_dynamic_bar_img, barBmp)
                    views.setViewVisibility(R.id.widget_dynamic_bar_img, View.VISIBLE)
                    views.setViewVisibility(R.id.widget_refresh_btn, View.VISIBLE)

                    val upcoming = ScheduleSkinFormatter.upcomingOutageIntervals(schedule, now, maxCount = 2)
                    val windowsStr = if (upcoming.isEmpty()) {
                        "Плановых отключений нет • ${dataState.shortBadge}"
                    } else {
                        "Окна: " + upcoming.joinToString(" • ") { it.rangeLabel }
                    }
                    views.setTextViewText(R.id.widget_dynamic_windows_text, windowsStr)
                    views.setViewVisibility(R.id.widget_dynamic_windows_text, View.VISIBLE)
                }

                WidgetBucket.MEDIUM_3X3, WidgetBucket.WIDE_4X1 -> {
                    val arcBmp = WidgetSkinGraphics.renderSoftArcBitmap(
                        sizePx = 220,
                        progress = progressInfo.windowFractionElapsed,
                        activeArgb = if (isPowerOn) accentArgb else offFgArgb,
                        trackArgb = trackArgb
                    )
                    views.setImageViewBitmap(R.id.widget_dynamic_arc_img, arcBmp)
                    views.setViewVisibility(R.id.widget_dynamic_bar_img, View.GONE)
                    views.setViewVisibility(R.id.widget_refresh_btn, View.VISIBLE)
                    val updatedClock = ScheduleSkinFormatter.formatUpdatedClockTime(schedule.updatedAtEpochMillis)
                    views.setTextViewText(
                        R.id.widget_dynamic_windows_text,
                        "${activeProfile.provider.shortLabel} • ${dataState.shortBadge} ($updatedClock)"
                    )
                    views.setViewVisibility(R.id.widget_dynamic_windows_text, View.VISIBLE)
                }
            }

            return views
        }

        private fun scheduleNextHalfHourBoundaryTick(context: Context) {
            val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
            val nextSlotCal = Calendar.getInstance().apply {
                val minute = get(Calendar.MINUTE)
                if (minute < 30) {
                    set(Calendar.MINUTE, 30)
                } else {
                    add(Calendar.HOUR_OF_DAY, 1)
                    set(Calendar.MINUTE, 0)
                }
                set(Calendar.MILLISECOND, 0)
            }
            val isMidnightRollover =
                nextSlotCal.get(Calendar.HOUR_OF_DAY) == 0 && nextSlotCal.get(Calendar.MINUTE) == 0
            nextSlotCal.set(Calendar.SECOND, if (isMidnightRollover) 1 else 2)

            val pendingIntent = buildSlotTickPendingIntent(context)
            if (isMidnightRollover) {
                alarmManager.setWindow(
                    AlarmManager.RTC_WAKEUP,
                    nextSlotCal.timeInMillis,
                    5_000L,
                    pendingIntent
                )
            } else {
                alarmManager.setWindow(
                    AlarmManager.RTC,
                    nextSlotCal.timeInMillis,
                    45_000L,
                    pendingIntent
                )
            }
        }

        private fun cancelHalfHourBoundaryTick(context: Context) {
            val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
            alarmManager.cancel(buildSlotTickPendingIntent(context))
        }

        private fun buildSlotTickPendingIntent(context: Context): PendingIntent {
            val intent = Intent(context, OutageClockWidgetProvider::class.java).apply {
                action = ACTION_WIDGET_SLOT_TICK
            }
            return PendingIntent.getBroadcast(
                context,
                2,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun computeSafeDialBitmapSizePx(
            context: Context,
            options: Bundle?,
            memoryCapBytes: Long
        ): Int {
            val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
            val maxWdp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 220)
                ?.takeIf { it > 0 } ?: 220
            val maxHdp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 240)
                ?.takeIf { it > 0 } ?: 240

            val desiredDialDp = min(maxWdp, (maxHdp - 56).coerceAtLeast(120))
            val desiredPx = (desiredDialDp * density * 1.25f).toInt().coerceIn(220, 640)

            val maxAllowedPixels = (memoryCapBytes / 12L).coerceAtLeast(220L * 220L)
            val capSidePx = sqrt(maxAllowedPixels.toDouble()).toInt()

            return min(desiredPx, capSidePx).coerceIn(192, 640)
        }

        private fun calculateWidgetMemoryCapBytes(context: Context): Long {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bounds = context.getSystemService(WindowManager::class.java)
                    ?.currentWindowMetrics
                    ?.bounds
                if (bounds != null && bounds.width() > 0 && bounds.height() > 0) {
                    return 6L * bounds.width().toLong() * bounds.height().toLong()
                }
            }
            val dm = context.resources.displayMetrics
            return 6L * dm.widthPixels.toLong() * dm.heightPixels.toLong()
        }
    }
}
