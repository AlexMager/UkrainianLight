package com.example.ukrainianlight.ui.clock

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.example.ukrainianlight.data.model.DialSnapshot
import com.example.ukrainianlight.data.model.PowerState
import java.util.Calendar
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Единый графический рендерер 24-часового аналогового «лампового» циферблата.
 * Используется одновременно в Jetpack Compose на главном экране (через `nativeCanvas`)
 * и для генерации `Bitmap` виджета рабочего стола.
 *
 * Ключевые элементы 24-часовой шкалы:
 * - 48 получасовых секторов-лучей (полные сутки 00:00–24:00, каждый сектор = 7.5°, каждый час = 15°):
 *   * `00` сверху, `6` справа, `12` снизу, `18` слева.
 *   * Свет есть (`PowerState.ON`): тёплый жёлтый ламповый свет (эффект нити накаливания и мягкого свечения).
 *   * Отключение (`PowerState.OFF`): глубокие тёмные неактивные сектора с высоким контрастом.
 * - Нумерация всех 24 часов (`00`, `1`..`23`) с выделением опорных точек `00`, `6`, `12`, `18` и чётных часов.
 * - Графическая иконка молнии строго в центре циферблата.
 * - 24-часовая стрелка текущего времени (указывает прямо на текущий час и сектор графика) + минутная стрелка.
 */
object LampClockRenderer {

    private const val COLOR_DIAL_DEEP_BG = 0xFF15110D.toInt()
    private const val COLOR_DIAL_INNER_BG = 0xFF201A13.toInt()
    private const val COLOR_BEZEL_OUTER = 0xFF3E3224.toInt()
    private const val COLOR_BEZEL_HIGHLIGHT = 0xFF70583C.toInt()

    private const val COLOR_LAMP_FILAMENT = 0xFFFFF7C2.toInt()     // Яркий центр лампы накаливания
    private const val COLOR_LAMP_WARM_YELLOW = 0xFFFFCB3D.toInt()  // Тёплый жёлтый луч
    private const val COLOR_LAMP_AMBER_EDGE = 0xFFE58E09.toInt()   // Мягкий янтарный край луча
    private const val COLOR_LAMP_OUTER_HALO = 0x38FFB703           // Тёплое внешнее гало

    private const val COLOR_DARK_SECTOR_INNER = 0xFF050404.toInt()
    private const val COLOR_DARK_SECTOR_OUTER = 0xFF0A0807.toInt()
    private const val COLOR_DARK_SECTOR_STROKE = 0x4D4A3D2E
    private const val COLOR_SECTOR_DIVIDER = 0xCC040303.toInt()

    private const val COLOR_NUMERAL_CARDINAL_LIT = 0xFFFFF3C4.toInt()
    private const val COLOR_NUMERAL_CARDINAL_DIM = 0xFFD2C4AE.toInt()
    private const val COLOR_NUMERAL_MINOR = 0xFF9C8E7B.toInt()

    private const val COLOR_HAND_CREAM = 0xFFFDF6E4.toInt()
    private const val COLOR_HAND_GOLD = 0xFFFFCA3A.toInt()
    private const val COLOR_HAND_SHADOW = 0x99000000.toInt()

    fun drawClock(
        canvas: Canvas,
        width: Float,
        height: Float,
        snapshot: DialSnapshot,
        calendar: Calendar,
        showSecondHand: Boolean = false,
        showEmbeddedMinuteDial: Boolean = true,
        showMinuteAndSecondHands: Boolean = false,
        showSubDialHands: Boolean = true
    ) {
        val size = min(width, height)
        if (size <= 4f) return

        val cx = width / 2f
        val cy = height / 2f
        val outerRadius = size * 0.48f

        val dialRadius = outerRadius * 0.948f
        val sectorOuterRadius = dialRadius * 0.785f
        val sectorInnerRadius = dialRadius * 0.19f
        val centerHubRadius = dialRadius * 0.185f
        val numeralRadius = dialRadius * 0.875f

        val isCurrentlyOn = snapshot.currentPowerState == PowerState.ON

        // 1. Мягкое внешнее ламповое свечение вокруг циферблата, если сейчас свет есть
        if (isCurrentlyOn) {
            val ambientPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx,
                    cy,
                    outerRadius * 1.04f,
                    intArrayOf(0x44FFC93C, 0x1AFFA800, 0x00000000),
                    floatArrayOf(0.45f, 0.82f, 1.0f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawCircle(cx, cy, outerRadius * 1.04f, ambientPaint)
        }

        // 2. Бронзовый обод циферблата
        val bezelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                cx - outerRadius,
                cy - outerRadius,
                cx + outerRadius,
                cy + outerRadius,
                intArrayOf(COLOR_BEZEL_HIGHLIGHT, COLOR_BEZEL_OUTER, 0xFF221B14.toInt()),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(cx, cy, outerRadius, bezelPaint)

        // Основа циферблата
        val facePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx,
                cy,
                dialRadius,
                intArrayOf(COLOR_DIAL_INNER_BG, COLOR_DIAL_DEEP_BG),
                floatArrayOf(0.2f, 1.0f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(cx, cy, dialRadius, facePaint)

        // 3. Отрисовка 48 получасовых секторов/лучей (каждый сектор = 7.5°, полный круг = 24 часа)
        // Индекс 0 = 00:00..00:30 (-90° .. -82.5°), индекс 12 = 06:00 (0°), индекс 24 = 12:00 (+90°), индекс 36 = 18:00 (+180°)
        val litBeamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = RadialGradient(
                cx,
                cy,
                sectorOuterRadius,
                intArrayOf(
                    COLOR_LAMP_FILAMENT,
                    COLOR_LAMP_WARM_YELLOW,
                    COLOR_LAMP_AMBER_EDGE,
                    0xCC9E5804.toInt()
                ),
                floatArrayOf(0.16f, 0.52f, 0.85f, 1.0f),
                Shader.TileMode.CLAMP
            )
        }

        val litHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = RadialGradient(
                cx,
                cy,
                sectorOuterRadius * 1.08f,
                intArrayOf(
                    0x55FFE57F,
                    COLOR_LAMP_OUTER_HALO,
                    0x00FFB703
                ),
                floatArrayOf(0.25f, 0.82f, 1.0f),
                Shader.TileMode.CLAMP
            )
        }

        val darkSectorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = RadialGradient(
                cx,
                cy,
                sectorOuterRadius,
                intArrayOf(COLOR_DARK_SECTOR_INNER, COLOR_DARK_SECTOR_OUTER),
                floatArrayOf(0.2f, 1.0f),
                Shader.TileMode.CLAMP
            )
        }

        val sectorPath = Path()
        val haloPath = Path()
        val outerArcRect = RectF(
            cx - sectorOuterRadius,
            cy - sectorOuterRadius,
            cx + sectorOuterRadius,
            cy + sectorOuterRadius
        )
        val innerArcRect = RectF(
            cx - sectorInnerRadius,
            cy - sectorInnerRadius,
            cx + sectorInnerRadius,
            cy + sectorInnerRadius
        )
        val haloOuterRadius = sectorOuterRadius * 1.065f
        val haloOuterRect = RectF(
            cx - haloOuterRadius,
            cy - haloOuterRadius,
            cx + haloOuterRadius,
            cy + haloOuterRadius
        )

        // 3.1. Мягкое ламповое гало наружу (строго в пределах угла освещённых получасов)
        for (slotIndex in 0 until 48) {
            val state = snapshot.halfHourSlots48.getOrElse(slotIndex) { PowerState.ON }
            if (state == PowerState.ON) {
                val startDeg = -90f + slotIndex * 7.5f
                buildAnnularSectorPath(
                    path = haloPath,
                    outerRect = haloOuterRect,
                    innerRect = innerArcRect,
                    startAngleDeg = startDeg,
                    sweepAngleDeg = 7.5f
                )
                canvas.drawPath(haloPath, litHaloPaint)
            }
        }

        // 3.2. Контрастные грани за все 24 часа суток (включая уже прошедшие и будущие интервалы):
        // тёплые жёлтые — когда свет был/есть, глубокие тёмные — когда света не было/нет
        val beamHighlightStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = maxOf(0.9f, size * 0.0028f)
            color = 0x66FFF4B8
        }
        val darkFacetStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = maxOf(0.8f, size * 0.0024f)
            color = COLOR_DARK_SECTOR_STROKE
        }

        for (slotIndex in 0 until 48) {
            val state = snapshot.halfHourSlots48.getOrElse(slotIndex) { PowerState.ON }
            val startDeg = -90f + slotIndex * 7.5f
            buildAnnularSectorPath(
                path = sectorPath,
                outerRect = outerArcRect,
                innerRect = innerArcRect,
                startAngleDeg = startDeg + 0.12f,
                sweepAngleDeg = 7.26f
            )

            if (state == PowerState.ON) {
                canvas.drawPath(sectorPath, litBeamPaint)
                canvas.drawPath(sectorPath, beamHighlightStroke)
            } else {
                canvas.drawPath(sectorPath, darkSectorPaint)
                canvas.drawPath(sectorPath, darkFacetStroke)
            }
        }

        // 3.3. Радиальные линии граней часов (каждый час = 15° — чёткая грань, каждые 30 мин = 7.5° — тонкая полугрань)
        val hourDividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
        }
        for (i in 0 until 48) {
            val angleRad = Math.toRadians(-90.0 + i * 7.5)
            val isWholeHour = i % 2 == 0
            val isMajorSixHour = i % 12 == 0
            hourDividerPaint.strokeWidth = when {
                isMajorSixHour -> size * 0.006f
                isWholeHour -> size * 0.0042f
                else -> size * 0.002f
            }
            hourDividerPaint.color = if (isWholeHour) COLOR_SECTOR_DIVIDER else 0x55070605
            val x1 = cx + sectorInnerRadius * cos(angleRad).toFloat()
            val y1 = cy + sectorInnerRadius * sin(angleRad).toFloat()
            val x2 = cx + sectorOuterRadius * cos(angleRad).toFloat()
            val y2 = cy + sectorOuterRadius * sin(angleRad).toFloat()
            canvas.drawLine(x1, y1, x2, y2, hourDividerPaint)
        }

        // Внешнее кольцо вокруг шкалы лучей
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = size * 0.005f
            color = 0x668F7551
        }
        canvas.drawCircle(cx, cy, sectorOuterRadius, ringPaint)

        // 4. Часовые и получасовые деления по ободу + 24-часовая нумерация (00, 1..23)
        val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        for (slot in 0 until 48) {
            val isHourTick = slot % 2 == 0
            val angleRad = Math.toRadians(-90.0 + slot * 7.5)
            val tickOuter = dialRadius * 0.975f
            val tickInner = if (isHourTick) dialRadius * 0.942f else dialRadius * 0.958f

            tickPaint.strokeWidth = if (isHourTick) size * 0.0052f else size * 0.0026f
            tickPaint.color = if (isHourTick) 0xFFD0C0A8.toInt() else 0x668E7F6B
            canvas.drawLine(
                cx + tickInner * cos(angleRad).toFloat(),
                cy + tickInner * sin(angleRad).toFloat(),
                cx + tickOuter * cos(angleRad).toFloat(),
                cy + tickOuter * sin(angleRad).toFloat(),
                tickPaint
            )
        }

        // На маленьких виджетах (< 240px) показываем чётные часы (00, 2, 4..22), а в приложении и крупных виджетах — все 24 часа (00..23)
        val showOddHours = size >= 240f

        val cardinalTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            textSize = size * 0.064f
        }
        val evenTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = size * 0.044f
        }
        val oddTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textSize = size * 0.034f
        }

        for (hour in 0 until 24) {
            val isCardinal = hour % 6 == 0 // 00, 6, 12, 18
            val isEven = hour % 2 == 0
            if (!isEven && !showOddHours) continue

            val angleRad = Math.toRadians(-90.0 + hour * 15.0)
            val tx = cx + numeralRadius * cos(angleRad).toFloat()
            val ty = cy + numeralRadius * sin(angleRad).toFloat()

            // Цифра часа подсвечивается тёплым светом, если в этом часе есть свет
            val firstSlot = hour * 2
            val hourLit = snapshot.halfHourSlots48.getOrElse(firstSlot) { PowerState.OFF } == PowerState.ON ||
                snapshot.halfHourSlots48.getOrElse(firstSlot + 1) { PowerState.OFF } == PowerState.ON

            val paint = when {
                isCardinal -> cardinalTextPaint.apply {
                    color = if (hourLit) COLOR_NUMERAL_CARDINAL_LIT else COLOR_NUMERAL_CARDINAL_DIM
                    if (hourLit) {
                        setShadowLayer(size * 0.018f, 0f, 0f, 0x88FFB703.toInt())
                    } else {
                        clearShadowLayer()
                    }
                }
                isEven -> evenTextPaint.apply {
                    color = if (hourLit) 0xFFF0E0C0.toInt() else COLOR_NUMERAL_MINOR
                }
                else -> oddTextPaint.apply {
                    color = if (hourLit) 0xFFD4C3A3.toInt() else 0xFF786C5D.toInt()
                }
            }

            val label = if (hour == 0) "00" else hour.toString()
            val fm = paint.fontMetrics
            val baselineOffset = -(fm.ascent + fm.descent) / 2f
            canvas.drawText(label, tx, ty + baselineOffset, paint)
        }

        // 5. Вложенный малый циферблат на 60 делений (минутная и секундная стрелки) внутри нижней части большого циферблата
        if (showEmbeddedMinuteDial) {
            val subBoxSize = dialRadius * 0.50f
            val subCx = cx
            val subCy = cy + dialRadius * 0.468f

            val subShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    subCx,
                    subCy + subBoxSize * 0.018f,
                    subBoxSize * 0.545f,
                    intArrayOf(0xD9000000.toInt(), 0x77000000, 0x00000000),
                    floatArrayOf(0.74f, 0.89f, 1.0f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawCircle(subCx, subCy + subBoxSize * 0.018f, subBoxSize * 0.545f, subShadowPaint)

            canvas.save()
            canvas.translate(subCx - subBoxSize / 2f, subCy - subBoxSize / 2f)
            drawMinutesSecondsDial(
                canvas = canvas,
                width = subBoxSize,
                height = subBoxSize,
                calendar = calendar,
                isPowerOn = isCurrentlyOn,
                showSecondHand = showSecondHand,
                showHands = showSubDialHands
            )
            canvas.restore()
        }

        // 6. Центральный медальон с графической иконкой молнии
        drawCenterHubWithLightning(
            canvas = canvas,
            cx = cx,
            cy = cy,
            hubRadius = centerHubRadius,
            isPowerOn = isCurrentlyOn,
            dialSize = size
        )

        // 7. 24-часовая стрелка текущего времени поверх циферблата (делает 1 полный оборот за 24 часа)
        drawClockHands24h(
            canvas = canvas,
            cx = cx,
            cy = cy,
            dialRadius = dialRadius,
            sectorOuterRadius = sectorOuterRadius,
            calendar = calendar,
            showMinuteAndSecondHands = showMinuteAndSecondHands,
            showSecondHand = showSecondHand,
            dialSize = size
        )
    }

    /**
     * Отрисовывает малый 60-единичный аналоговый циферблат (шкала 60 минут / 60 секунд)
     * в едином тёплом «ламповом» стиле для минутной и секундной стрелок под основным 24-часовым циферблатом.
     */
    fun drawMinutesSecondsDial(
        canvas: Canvas,
        width: Float,
        height: Float,
        calendar: Calendar,
        isPowerOn: Boolean,
        showSecondHand: Boolean = true,
        showHands: Boolean = true
    ) {
        val size = min(width, height)
        if (size <= 4f) return

        val cx = width / 2f
        val cy = height / 2f
        val outerRadius = size * 0.48f
        val dialRadius = outerRadius * 0.935f
        val numeralRadius = dialRadius * 0.735f

        // 1. Тёплое ламповое свечение вокруг малого циферблата, когда свет есть
        if (isPowerOn) {
            val ambientPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx,
                    cy,
                    outerRadius * 1.05f,
                    intArrayOf(0x38FFC93C, 0x16FFA800, 0x00000000),
                    floatArrayOf(0.45f, 0.82f, 1.0f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawCircle(cx, cy, outerRadius * 1.05f, ambientPaint)
        }

        // 2. Бронзовый обод в едином стиле с главным 24-часовым циферблатом + чёткий контур
        val bezelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                cx - outerRadius,
                cy - outerRadius,
                cx + outerRadius,
                cy + outerRadius,
                intArrayOf(COLOR_BEZEL_HIGHLIGHT, COLOR_BEZEL_OUTER, 0xFF221B14.toInt()),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(cx, cy, outerRadius, bezelPaint)

        val bezelOutlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = maxOf(1.2f, size * 0.010f)
            color = 0xCC14100B.toInt()
        }
        canvas.drawCircle(cx, cy, outerRadius, bezelOutlinePaint)

        // Тёмно-эспрессовая подложка циферблата с мягким тёплым центром при наличии света
        val facePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx,
                cy,
                dialRadius,
                if (isPowerOn) {
                    intArrayOf(0xFF271E12.toInt(), COLOR_DIAL_DEEP_BG)
                } else {
                    intArrayOf(COLOR_DIAL_INNER_BG, COLOR_DIAL_DEEP_BG)
                },
                floatArrayOf(0.15f, 1.0f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(cx, cy, dialRadius, facePaint)

        // Внутреннее декоративное кольцо часового регулятора
        val innerTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = maxOf(1f, size * 0.005f)
            color = if (isPowerOn) 0x44FFB703 else 0x338F7551
        }
        canvas.drawCircle(cx, cy, dialRadius * 0.56f, innerTrackPaint)

        // 3. 60 минутных/секундных делений (каждое деление = 6°)
        val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        for (unit in 0 until 60) {
            val isCardinal = unit % 15 == 0
            val isFive = unit % 5 == 0
            val angleRad = Math.toRadians(-90.0 + unit * 6.0)
            val tickOuter = dialRadius * 0.965f
            val tickInner = when {
                isCardinal -> dialRadius * 0.865f
                isFive -> dialRadius * 0.892f
                else -> dialRadius * 0.928f
            }

            tickPaint.strokeWidth = when {
                isCardinal -> size * 0.013f
                isFive -> size * 0.0085f
                else -> size * 0.0045f
            }
            tickPaint.color = when {
                isCardinal -> if (isPowerOn) COLOR_LAMP_WARM_YELLOW else 0xFFD8C8B0.toInt()
                isFive -> 0xFFD4C4AC.toInt()
                else -> 0x77948470
            }

            canvas.drawLine(
                cx + tickInner * cos(angleRad).toFloat(),
                cy + tickInner * sin(angleRad).toFloat(),
                cx + tickOuter * cos(angleRad).toFloat(),
                cy + tickOuter * sin(angleRad).toFloat(),
                tickPaint
            )
        }

        // 4. Нумерация шкалы на 60 (60 сверху, 5, 10, 15, 20, 25, 30, 35, 40, 45, 50, 55)
        val cardinalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            textSize = size * 0.102f
            color = if (isPowerOn) COLOR_NUMERAL_CARDINAL_LIT else COLOR_NUMERAL_CARDINAL_DIM
            if (isPowerOn) {
                setShadowLayer(size * 0.022f, 0f, 0f, 0x77FFB703)
            }
        }
        val fivePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = size * 0.076f
            color = if (isPowerOn) 0xFFEAD9BA.toInt() else COLOR_NUMERAL_MINOR
        }

        for (step in 0 until 12) {
            val value = if (step == 0) 60 else step * 5
            val isCardinal = step % 3 == 0 // 60, 15, 30, 45
            val angleRad = Math.toRadians(-90.0 + step * 30.0)
            val tx = cx + numeralRadius * cos(angleRad).toFloat()
            val ty = cy + numeralRadius * sin(angleRad).toFloat()

            val paint = if (isCardinal) cardinalPaint else fivePaint
            val fm = paint.fontMetrics
            val baselineOffset = -(fm.ascent + fm.descent) / 2f
            canvas.drawText(value.toString(), tx, ty + baselineOffset, paint)
        }

        if (showHands) {
            // 5. Минутная и секундная стрелки на 60-единичной шкале
            val minute = calendar.get(Calendar.MINUTE)
            val second = calendar.get(Calendar.SECOND)
            val minuteAngleDeg = -90f + (minute + second / 60f) * 6f
            val secondAngleDeg = -90f + second * 6f
            val shadowOffset = size * 0.012f

            // Минутная стрелка
            drawTaperedHand(
                canvas = canvas,
                cx = cx,
                cy = cy,
                angleDeg = minuteAngleDeg,
                length = dialRadius * 0.80f,
                startOffset = -dialRadius * 0.14f,
                baseWidth = size * 0.042f,
                tipWidth = size * 0.014f,
                fillColor = COLOR_HAND_CREAM,
                shadowOffset = shadowOffset
            )

            // Секундная стрелка с противовесом
            if (showSecondHand) {
                val rad = Math.toRadians(secondAngleDeg.toDouble())
                val cosA = cos(rad).toFloat()
                val sinA = sin(rad).toFloat()
                val tailStart = -dialRadius * 0.22f
                val tipEnd = dialRadius * 0.88f

                val secShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = size * 0.012f
                    strokeCap = Paint.Cap.ROUND
                    color = COLOR_HAND_SHADOW
                }
                canvas.drawLine(
                    cx + tailStart * cosA + shadowOffset * 0.4f,
                    cy + tailStart * sinA + shadowOffset * 0.8f,
                    cx + tipEnd * cosA + shadowOffset * 0.4f,
                    cy + tipEnd * sinA + shadowOffset * 0.8f,
                    secShadowPaint
                )

                val secPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = size * 0.012f
                    strokeCap = Paint.Cap.ROUND
                    color = if (isPowerOn) COLOR_HAND_GOLD else 0xFFE59838.toInt()
                }
                canvas.drawLine(
                    cx + tailStart * cosA,
                    cy + tailStart * sinA,
                    cx + tipEnd * cosA,
                    cy + tipEnd * sinA,
                    secPaint
                )
            }

            // 6. Центральная бронзово-золотая втулка стрелок
            val capRadius = dialRadius * 0.085f
            val capOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = 0xFF231B12.toInt()
            }
            canvas.drawCircle(cx, cy, capRadius * 1.25f, capOuterPaint)

            val capFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = if (isPowerOn) COLOR_LAMP_WARM_YELLOW else 0xFF8C765A.toInt()
            }
            canvas.drawCircle(cx, cy, capRadius, capFillPaint)

            val pinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = if (isPowerOn) COLOR_LAMP_FILAMENT else 0xFFD8C8B0.toInt()
            }
            canvas.drawCircle(cx, cy, capRadius * 0.38f, pinPaint)
        }
    }

    /**
     * Генерирует `Bitmap` 24-часового циферблата для виджета рабочего стола.
     * По умолчанию `showSubDialHands = false`, так как минутная и секундная стрелки
     * рисуются поверх малого циферблата системным `AnalogClock` в реальном времени (1 Гц) без задержек.
     */
    fun renderWidgetBitmap(
        sizePx: Int,
        snapshot: DialSnapshot,
        calendar: Calendar = Calendar.getInstance(),
        showSubDialHands: Boolean = false
    ): Bitmap {
        val safeSize = sizePx.coerceIn(160, 720)
        val bitmap = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawClock(
            canvas = canvas,
            width = safeSize.toFloat(),
            height = safeSize.toFloat(),
            snapshot = snapshot,
            calendar = calendar,
            showSecondHand = true,
            showEmbeddedMinuteDial = true,
            showMinuteAndSecondHands = false,
            showSubDialHands = showSubDialHands
        )
        return bitmap
    }

    private fun drawCenterHubWithLightning(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        hubRadius: Float,
        isPowerOn: Boolean,
        dialSize: Float
    ) {
        if (isPowerOn) {
            val centerGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx,
                    cy,
                    hubRadius * 1.45f,
                    intArrayOf(0x88FFD54F.toInt(), 0x33FFA000, 0x00000000),
                    floatArrayOf(0.2f, 0.75f, 1.0f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawCircle(cx, cy, hubRadius * 1.45f, centerGlowPaint)
        }

        val hubFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx,
                cy,
                hubRadius,
                if (isPowerOn) {
                    intArrayOf(0xFF332613.toInt(), 0xFF1C160E.toInt())
                } else {
                    intArrayOf(0xFF1F1B18.toInt(), 0xFF12100E.toInt())
                },
                floatArrayOf(0.15f, 1.0f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(cx, cy, hubRadius, hubFillPaint)

        val hubBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dialSize * 0.008f
            color = if (isPowerOn) COLOR_LAMP_WARM_YELLOW else 0xFF4C4033.toInt()
        }
        canvas.drawCircle(cx, cy, hubRadius, hubBorderPaint)

        val boltHalfH = hubRadius * 0.62f
        val boltHalfW = hubRadius * 0.44f
        val boltPath = Path().apply {
            moveTo(cx + boltHalfW * 0.18f, cy - boltHalfH)
            lineTo(cx - boltHalfW * 0.85f, cy + boltHalfH * 0.08f)
            lineTo(cx - boltHalfW * 0.05f, cy + boltHalfH * 0.08f)
            lineTo(cx - boltHalfW * 0.25f, cy + boltHalfH)
            lineTo(cx + boltHalfW * 0.88f, cy - boltHalfH * 0.10f)
            lineTo(cx + boltHalfW * 0.06f, cy - boltHalfH * 0.10f)
            close()
        }

        val boltPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            if (isPowerOn) {
                color = COLOR_LAMP_FILAMENT
                setShadowLayer(dialSize * 0.025f, 0f, 0f, COLOR_LAMP_WARM_YELLOW)
            } else {
                color = 0xFF6E6152.toInt()
            }
        }
        canvas.drawPath(boltPath, boltPaint)
    }

    private fun drawClockHands24h(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        dialRadius: Float,
        sectorOuterRadius: Float,
        calendar: Calendar,
        showMinuteAndSecondHands: Boolean,
        showSecondHand: Boolean,
        dialSize: Float
    ) {
        val hour24 = calendar.get(Calendar.HOUR_OF_DAY)
        val minute = calendar.get(Calendar.MINUTE)
        val second = calendar.get(Calendar.SECOND)

        // 24-часовая стрелка: 15° на каждый час (0.25° на минуту) -> указывает точно на текущий сектор суток!
        val hour24AngleDeg = -90f + (hour24 + minute / 60f + second / 3600f) * 15f
        val minuteAngleDeg = -90f + (minute + second / 60f) * 6f
        val secondAngleDeg = -90f + second * 6f

        val shadowOffset = dialSize * 0.008f

        // Светящийся маркер-указатель на внешнем кольце секторов ровно в точке текущего времени суток (hour24AngleDeg)
        val markerRad = Math.toRadians(hour24AngleDeg.toDouble())
        val markerX = cx + sectorOuterRadius * cos(markerRad).toFloat()
        val markerY = cy + sectorOuterRadius * sin(markerRad).toFloat()
        val markerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = COLOR_HAND_CREAM
            setShadowLayer(dialSize * 0.015f, 0f, 0f, 0xCC000000.toInt())
        }
        canvas.drawCircle(markerX, markerY, dialSize * 0.013f, markerPaint)

        // Главная 24-часовая стрелка (доходит почти до края секторов, указывая "мы сейчас здесь")
        drawTaperedHand(
            canvas = canvas,
            cx = cx,
            cy = cy,
            angleDeg = hour24AngleDeg,
            length = sectorOuterRadius * 0.92f,
            startOffset = dialRadius * 0.195f,
            baseWidth = dialSize * 0.026f,
            tipWidth = dialSize * 0.010f,
            fillColor = COLOR_HAND_CREAM,
            shadowOffset = shadowOffset
        )

        if (showMinuteAndSecondHands) {
            drawTaperedHand(
                canvas = canvas,
                cx = cx,
                cy = cy,
                angleDeg = minuteAngleDeg,
                length = dialRadius * 0.78f,
                startOffset = dialRadius * 0.195f,
                baseWidth = dialSize * 0.015f,
                tipWidth = dialSize * 0.006f,
                fillColor = COLOR_HAND_GOLD,
                shadowOffset = shadowOffset
            )

            if (showSecondHand) {
                val rad = Math.toRadians(secondAngleDeg.toDouble())
                val secPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = dialSize * 0.0042f
                    strokeCap = Paint.Cap.ROUND
                    color = 0xFFFF9E2C.toInt()
                }
                val secStart = dialRadius * 0.198f
                canvas.drawLine(
                    cx + secStart * cos(rad).toFloat(),
                    cy + secStart * sin(rad).toFloat(),
                    cx + dialRadius * 0.81f * cos(rad).toFloat(),
                    cy + dialRadius * 0.81f * sin(rad).toFloat(),
                    secPaint
                )
            }
        }
    }

    private fun drawTaperedHand(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        angleDeg: Float,
        length: Float,
        startOffset: Float,
        baseWidth: Float,
        tipWidth: Float,
        fillColor: Int,
        shadowOffset: Float
    ) {
        val rad = Math.toRadians(angleDeg.toDouble())
        val perpRad = rad + Math.PI / 2.0

        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()
        val cosP = cos(perpRad).toFloat()
        val sinP = sin(perpRad).toFloat()

        val baseCenterX = cx + startOffset * cosA
        val baseCenterY = cy + startOffset * sinA
        val tipCenterX = cx + length * cosA
        val tipCenterY = cy + length * sinA

        val halfBase = baseWidth / 2f
        val halfTip = tipWidth / 2f

        val path = Path().apply {
            moveTo(baseCenterX + halfBase * cosP, baseCenterY + halfBase * sinP)
            lineTo(tipCenterX + halfTip * cosP, tipCenterY + halfTip * sinP)
            lineTo(tipCenterX + halfTip * 1.6f * cosA, tipCenterY + halfTip * 1.6f * sinA)
            lineTo(tipCenterX - halfTip * cosP, tipCenterY - halfTip * sinP)
            lineTo(baseCenterX - halfBase * cosP, baseCenterY - halfBase * sinP)
            close()
        }

        canvas.save()
        canvas.translate(shadowOffset * 0.5f, shadowOffset)
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = COLOR_HAND_SHADOW
        }
        canvas.drawPath(path, shadowPaint)
        canvas.restore()

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = fillColor
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = maxOf(1.5f, baseWidth * 0.16f)
            strokeJoin = Paint.Join.ROUND
            color = 0xFF1C150D.toInt()
        }
        canvas.drawPath(path, fillPaint)
        canvas.drawPath(path, strokePaint)
    }

    private fun buildAnnularSectorPath(
        path: Path,
        outerRect: RectF,
        innerRect: RectF,
        startAngleDeg: Float,
        sweepAngleDeg: Float
    ) {
        path.reset()
        path.arcTo(outerRect, startAngleDeg, sweepAngleDeg, true)
        path.arcTo(innerRect, startAngleDeg + sweepAngleDeg, -sweepAngleDeg, false)
        path.close()
    }
}
