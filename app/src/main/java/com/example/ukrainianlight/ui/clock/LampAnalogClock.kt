package com.example.ukrainianlight.ui.clock

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.example.ukrainianlight.data.model.DailyOutageSchedule
import com.example.ukrainianlight.data.model.PowerState
import kotlinx.coroutines.delay
import java.util.Calendar

/**
 * Аналоговый «ламповый» 24-часовой циферблат суточного графика со встроенным внутрь
 * малым циферблатом на 60 делений (минутная и секундная стрелки).
 * Обновляет время раз в секунду от единого таймера.
 */
@Composable
fun LampAnalogClock(
    schedule: DailyOutageSchedule,
    modifier: Modifier = Modifier,
    fixedTimeMillis: Long? = null,
    showSecondHand: Boolean = true
) {
    var currentTimeMillis by remember(fixedTimeMillis) {
        mutableLongStateOf(fixedTimeMillis ?: System.currentTimeMillis())
    }

    if (fixedTimeMillis == null) {
        LaunchedEffect(Unit) {
            while (true) {
                currentTimeMillis = System.currentTimeMillis()
                delay(1_000L)
            }
        }
    }

    val calendar = remember(currentTimeMillis) {
        Calendar.getInstance().apply {
            timeInMillis = currentTimeMillis
        }
    }
    val snapshot = remember(schedule, currentTimeMillis / 60_000L) {
        schedule.toDialSnapshot(calendar)
    }

    val stateDesc = if (snapshot.currentPowerState == PowerState.ON) {
        "Свет есть"
    } else {
        "Отключение света"
    }

    Canvas(
        modifier = modifier
            .aspectRatio(1f)
            .semantics {
                contentDescription = "24-часовой циферблат графика света со встроенным минутным циферблатом. Текущий статус: $stateDesc"
            }
    ) {
        LampClockRenderer.drawClock(
            canvas = drawContext.canvas.nativeCanvas,
            width = size.width,
            height = size.height,
            snapshot = snapshot,
            calendar = calendar,
            showSecondHand = showSecondHand,
            showEmbeddedMinuteDial = true,
            showMinuteAndSecondHands = false
        )
    }
}
