package com.example.ukrainianlight.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ukrainianlight.data.model.SkinId
import com.example.ukrainianlight.ui.theme.LocalSkinSpec
import com.example.ukrainianlight.ui.theme.SkinRegistry

/**
 * Нижняя шторка выбора оформления (скина) приложения и виджета рабочего стола:
 * 1. Классический (по умолчанию)
 * 2. Молодёжный (`DYNAMIC_M3`)
 * 3. Для среднего возраста (`SIGNAL_PRO`)
 * 4. Для пожилых (`SENIOR_60_PLUS`)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkinPickerSheet(
    selectedSkinId: SkinId,
    onSelectSkin: (SkinId) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val currentSpec = LocalSkinSpec.current
    val darkTheme = isSystemInDarkTheme()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = currentSpec.appSurface,
        contentColor = currentSpec.textPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Palette,
                    contentDescription = null,
                    tint = currentSpec.accent,
                    modifier = Modifier.size(26.dp)
                )
                Column {
                    Text(
                        text = "Оформление программы",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = currentSpec.textPrimary
                    )
                    Text(
                        text = "Меняет стиль приложения и виджета на рабочем столе",
                        style = MaterialTheme.typography.bodySmall,
                        color = currentSpec.textSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            SkinId.displayOrder.forEach { skinId ->
                val optionSpec = SkinRegistry.specFor(skinId = skinId, darkTheme = darkTheme)
                val isSelected = skinId == selectedSkinId
                SkinOptionCard(
                    skinId = skinId,
                    previewBg = optionSpec.appBg,
                    previewAccent = optionSpec.accent,
                    previewStatusOn = optionSpec.statusOnFg,
                    isSelected = isSelected,
                    onClick = { onSelectSkin(skinId) }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minHeight = currentSpec.minTouchTarget)
                ) {
                    Text(
                        text = "Закрыть",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = currentSpec.accent
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SkinOptionCard(
    skinId: SkinId,
    previewBg: Color,
    previewAccent: Color,
    previewStatusOn: Color,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val activeSpec = LocalSkinSpec.current
    val shape = RoundedCornerShape(16.dp)
    val borderColor = if (isSelected) activeSpec.accent else activeSpec.outline.copy(alpha = 0.55f)
    val borderWidth = if (isSelected) 2.dp else 1.dp
    val cardBg = if (isSelected) {
        activeSpec.appSurfaceElevated.copy(alpha = 0.65f)
    } else {
        activeSpec.appBg.copy(alpha = 0.55f)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 76.dp)
            .clip(shape)
            .background(cardBg)
            .border(borderWidth, borderColor, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Мини-палитра превью скина
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(previewBg)
                .border(1.dp, activeSpec.outline.copy(alpha = 0.6f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(previewAccent)
                )
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(previewStatusOn)
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            FlowRow(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = skinId.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = activeSpec.textPrimary,
                    modifier = Modifier.align(Alignment.CenterVertically)
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = activeSpec.appSurfaceElevated,
                    modifier = Modifier.align(Alignment.CenterVertically)
                ) {
                    Text(
                        text = skinId.audienceBadge,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = activeSpec.textSecondary,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }

            Text(
                text = skinId.description,
                style = MaterialTheme.typography.bodySmall,
                color = activeSpec.textSecondary
            )

            Text(
                text = "Плотность: ${skinId.densityMode.label}",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                color = activeSpec.accent
            )
        }

        Spacer(modifier = Modifier.width(2.dp))

        Icon(
            imageVector = if (isSelected) {
                Icons.Default.CheckCircle
            } else {
                Icons.Outlined.RadioButtonUnchecked
            },
            contentDescription = null,
            tint = if (isSelected) activeSpec.accent else activeSpec.textSecondary,
            modifier = Modifier.size(24.dp)
        )
    }
}
