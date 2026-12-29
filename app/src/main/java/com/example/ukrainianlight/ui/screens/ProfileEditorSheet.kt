package com.example.ukrainianlight.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ukrainianlight.data.model.AddressAutocompleteSuggestion
import com.example.ukrainianlight.data.model.AddressProviderQueueMatch
import com.example.ukrainianlight.data.model.CityDirectory
import com.example.ukrainianlight.data.model.CityQueuesDiscovery
import com.example.ukrainianlight.data.model.PowerProvider
import com.example.ukrainianlight.data.model.ScheduleProfile
import com.example.ukrainianlight.data.remote.YasnoScheduleService
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

/**
 * Диалог / BottomSheet редактирования параметров отслеживаемого графика (п. 3.1 ТЗ):
 * 1. Название (отображается строго над циферблатом)
 * 2. Город / Область — выпадающий список по общему справочнику облэнерго всех областей Украины.
 *    Пока город не выбран, поставщики и черги скрыты; после выбора города автоматически определяется
 *    облэнерго области (или ДТЭК / ЦЭК) и загружается список актуальных черг.
 * 3. Адрес — автоматически определяет поставщика и точную очередь по дому (где открыт адресный API).
 * 4. Поставщик / Облэнерго (только реально работающие в выбранном городе/области)
 * 5. Очередь / Черга (по порядку, по 2 в ряд со спуском вниз)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileEditorSheet(
    initialProfile: ScheduleProfile,
    canDelete: Boolean,
    onSave: (ScheduleProfile) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit,
    onDetectProviderAndQueueByAddress: (
        suspend (String, String, PowerProvider, List<PowerProvider>) -> AddressProviderQueueMatch?
    )? = null,
    onDiscoverCityQueues: (suspend (String) -> CityQueuesDiscovery)? = null,
    onSuggestAddresses: (
        suspend (String, String, List<PowerProvider>) -> List<AddressAutocompleteSuggestion>
    )? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var title by rememberSaveable(initialProfile.id) { mutableStateOf(initialProfile.title) }
    var cityQuery by rememberSaveable(initialProfile.id) { mutableStateOf(initialProfile.city) }
    var cityMenuExpanded by remember { mutableStateOf(false) }
    var address by rememberSaveable(initialProfile.id) { mutableStateOf(initialProfile.address) }
    var addressFieldValue by remember(initialProfile.id) {
        mutableStateOf(
            TextFieldValue(
                text = initialProfile.address,
                selection = TextRange(initialProfile.address.length)
            )
        )
    }
    var addressMenuExpanded by remember { mutableStateOf(false) }
    var addressSuggestions by remember(initialProfile.id) {
        mutableStateOf<List<AddressAutocompleteSuggestion>>(emptyList())
    }
    var isSuggestingAddress by remember(initialProfile.id) { mutableStateOf(false) }
    var completedSelectionText by remember(initialProfile.id) { mutableStateOf<String?>(null) }
    var providerName by rememberSaveable(initialProfile.id) { mutableStateOf(initialProfile.provider.name) }
    var queue by rememberSaveable(initialProfile.id) { mutableStateOf(initialProfile.queue) }
    var manualQueueOverride by rememberSaveable(initialProfile.id) {
        mutableStateOf(initialProfile.manualQueueOverride)
    }
    var manualProviderOverride by rememberSaveable(initialProfile.id) {
        mutableStateOf(false)
    }

    var cityDiscovery by remember(initialProfile.id) { mutableStateOf<CityQueuesDiscovery?>(null) }
    var isDiscoveringCity by remember(initialProfile.id) { mutableStateOf(false) }

    var autoAddressMatch by remember(initialProfile.id) {
        mutableStateOf<AddressProviderQueueMatch?>(null)
    }
    var isDetectingQueue by remember(initialProfile.id) { mutableStateOf(false) }

    val selectedProvider = PowerProvider.entries.find { it.name == providerName } ?: PowerProvider.DTEK
    val matchingCities = remember(cityQuery) {
        CityDirectory.filterCities(cityQuery)
    }
    val exactCityOption = remember(cityQuery) {
        CityDirectory.resolveExactCity(cityQuery)
    }
    val resolvedCityOption = remember(cityQuery) {
        CityDirectory.resolveCity(cityQuery)
    }

    val confirmedCity = remember(cityQuery, exactCityOption, cityMenuExpanded) {
        when {
            exactCityOption != null -> exactCityOption.displayName
            cityQuery.trim().length >= 3 && !cityMenuExpanded -> {
                resolvedCityOption?.displayName ?: cityQuery.trim()
            }
            else -> ""
        }
    }

    // Шаг 1: При выборе города проверяем доступных в нём операторов (ДТЭК / ЦЭК) и их актуальные черги
    LaunchedEffect(confirmedCity, onDiscoverCityQueues) {
        if (confirmedCity.isBlank()) {
            cityDiscovery = null
            isDiscoveringCity = false
            return@LaunchedEffect
        }

        isDiscoveringCity = true
        if (exactCityOption == null) {
            delay(350.milliseconds)
        }

        val discovered = runCatching {
            if (onDiscoverCityQueues != null) {
                onDiscoverCityQueues(confirmedCity)
            } else {
                val providers = CityDirectory.providersForCity(confirmedCity)
                    .ifEmpty { listOf(PowerProvider.DTEK, PowerProvider.CEK) }
                CityQueuesDiscovery(
                    city = confirmedCity,
                    availableProviders = providers,
                    queuesByProvider = providers.associateWith { p ->
                        PowerProvider.queuesForCityFallback(p, confirmedCity)
                    },
                    isLiveFromNetwork = false
                )
            }
        }.getOrNull()

        isDiscoveringCity = false
        cityDiscovery = discovered

        if (discovered != null) {
            val validProvider = if (selectedProvider in discovered.availableProviders) {
                selectedProvider
            } else {
                discovered.availableProviders.first()
            }
            if (validProvider.name != providerName) {
                providerName = validProvider.name
            }

            val validQueues = discovered.queuesByProvider[validProvider].orEmpty()
            if (validQueues.isNotEmpty() && (queue.isBlank() || queue !in validQueues)) {
                val detectedQueue = autoAddressMatch
                    ?.takeIf { it.provider == validProvider }
                    ?.queue
                queue = if (!detectedQueue.isNullOrBlank() && detectedQueue in validQueues) {
                    detectedQueue
                } else {
                    validQueues.first()
                }
            }
        }
    }

    // При ручном переключении поставщика обновляем список очередей под этого оператора
    LaunchedEffect(selectedProvider, cityDiscovery) {
        val discovered = cityDiscovery ?: return@LaunchedEffect
        val validQueues = discovered.queuesByProvider[selectedProvider].orEmpty()
        if (validQueues.isNotEmpty() && (queue.isBlank() || queue !in validQueues)) {
            val detectedQueue = autoAddressMatch
                ?.takeIf { it.provider == selectedProvider }
                ?.queue
            queue = if (!detectedQueue.isNullOrBlank() && detectedQueue in validQueues) {
                detectedQueue
            } else {
                validQueues.first()
            }
        }
    }

    val availableProviders = cityDiscovery?.availableProviders.orEmpty()

    // Шаг 1.5: Автодополнение улиц и номеров домов по мере ввода (базы ДТЭК/ЦЭК + OpenStreetMap для всей Украины)
    LaunchedEffect(confirmedCity, address, availableProviders, addressMenuExpanded, onSuggestAddresses) {
        val suggester = onSuggestAddresses
        val trimmedAddr = address.trimStart()
        if (!addressMenuExpanded ||
            suggester == null ||
            confirmedCity.isBlank() ||
            trimmedAddr.length < 2 ||
            completedSelectionText == address
        ) {
            isSuggestingAddress = false
            if (trimmedAddr.length < 2) {
                addressSuggestions = emptyList()
            }
            return@LaunchedEffect
        }

        isSuggestingAddress = true
        // Если пользователь только что выбрал улицу ("вул. ..., "), сразу подгружаем список домов без задержки
        val immediateHouseLookup = address.endsWith(", ")
        if (!immediateHouseLookup) {
            delay(260.milliseconds)
        }
        val candidates = availableProviders.ifEmpty {
            CityDirectory.providersForCity(confirmedCity).ifEmpty { PowerProvider.entries }
        }
        val fetched = runCatching {
            suggester(confirmedCity, address, candidates)
        }.getOrDefault(emptyList())
        isSuggestingAddress = false
        addressSuggestions = fetched
    }

    // Шаг 2: Автоматическое определение И поставщика (ДТЭК / ЦЭК), И очереди по введённой улице и номеру дома
    LaunchedEffect(confirmedCity, address, availableProviders, onDetectProviderAndQueueByAddress) {
        autoAddressMatch = null
        val detector = onDetectProviderAndQueueByAddress
        val parsedAddress = YasnoScheduleService.parseStreetAndHouse(address)
        val candidates = availableProviders.ifEmpty { PowerProvider.entries }
        if (detector == null || confirmedCity.isBlank() || parsedAddress == null) {
            isDetectingQueue = false
            return@LaunchedEffect
        }
        isDetectingQueue = true
        delay(420.milliseconds)
        val match = runCatching {
            detector(confirmedCity, address, selectedProvider, candidates)
        }.getOrNull()
        isDetectingQueue = false
        autoAddressMatch = match
        if (match != null) {
            if (!manualProviderOverride && match.provider in candidates && providerName != match.provider.name) {
                providerName = match.provider.name
            }
            if (!manualQueueOverride) {
                queue = match.queue
            }
        }
    }

    val availableQueues = remember(cityDiscovery, selectedProvider, autoAddressMatch) {
        val base = cityDiscovery?.queuesByProvider?.get(selectedProvider).orEmpty()
        val matchedQueueForSelected = autoAddressMatch
            ?.takeIf { it.provider == selectedProvider }
            ?.queue
        if (!matchedQueueForSelected.isNullOrBlank() && matchedQueueForSelected !in base && base.isNotEmpty()) {
            PowerProvider.sortQueueKeys(base + matchedQueueForSelected)
        } else {
            base
        }
    }

    // Строго по 3 очереди в ряд по порядку со спуском вниз
    val queueRows = remember(availableQueues) {
        availableQueues.chunked(2)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Параметры графика",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("1. Название (заголовок над циферблатом)") },
                placeholder = { Text("Например: Дом, Работа или Киев") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            // 2. Город — список выбора с быстрым поиском / автодополнением
            ExposedDropdownMenuBox(
                expanded = cityMenuExpanded,
                onExpandedChange = { cityMenuExpanded = it },
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = cityQuery,
                    onValueChange = {
                        cityQuery = it
                        cityMenuExpanded = true
                        manualQueueOverride = false
                        manualProviderOverride = false
                    },
                    label = { Text("2. Город (поиск по всем областям Украины)") },
                    placeholder = { Text("Днепр, Киев, Львов, Полтава, Харьков...") },
                    singleLine = true,
                    trailingIcon = {
                        Row {
                            if (cityQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        cityQuery = ""
                                        queue = ""
                                        cityDiscovery = null
                                        cityMenuExpanded = true
                                        manualQueueOverride = false
                                        manualProviderOverride = false
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Clear,
                                        contentDescription = "Очистить город"
                                    )
                                }
                            }
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = cityMenuExpanded)
                        }
                    },
                    supportingText = {
                        if (resolvedCityOption != null && confirmedCity.isNotBlank()) {
                            Text(
                                text = "${resolvedCityOption.regionLabel} (${resolvedCityOption.nameUk})",
                                style = MaterialTheme.typography.labelSmall
                            )
                        } else {
                            Text(
                                text = "Поиск по городу, области или названию облэнерго",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    },
                    modifier = Modifier
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable)
                        .fillMaxWidth()
                )

                ExposedDropdownMenu(
                    expanded = cityMenuExpanded && matchingCities.isNotEmpty(),
                    onDismissRequest = { cityMenuExpanded = false },
                    modifier = Modifier.heightIn(max = 260.dp)
                ) {
                    matchingCities.forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(
                                        text = option.displayName,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = option.regionLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            },
                            onClick = {
                                cityQuery = option.displayName
                                cityMenuExpanded = false
                                addressSuggestions = emptyList()
                                addressMenuExpanded = false
                                manualQueueOverride = false
                                manualProviderOverride = false
                            },
                            contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                        )
                    }
                }
            }

            if (confirmedCity.isNotBlank()) {
                // 3. Адрес — поле с живым автодополнением улиц и номеров домов
                ExposedDropdownMenuBox(
                    expanded = addressMenuExpanded && addressSuggestions.isNotEmpty(),
                    onExpandedChange = { wantExpand ->
                        if (!wantExpand) {
                            addressMenuExpanded = false
                        } else if (address.trim().length >= 2) {
                            addressMenuExpanded = true
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = addressFieldValue,
                        onValueChange = { newValue ->
                            val textChanged = newValue.text != address
                            addressFieldValue = newValue
                            if (textChanged) {
                                address = newValue.text
                                completedSelectionText = null
                                addressMenuExpanded = newValue.text.trimStart().length >= 2
                                manualQueueOverride = false
                                manualProviderOverride = false
                            }
                        },
                        label = { Text("3. Адрес (автодополнение улицы и дома)") },
                        placeholder = { Text("Начните вводить улицу и номер дома") },
                        singleLine = true,
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (isSuggestingAddress || isDetectingQueue) {
                                    CircularProgressIndicator(
                                        modifier = Modifier
                                            .padding(end = 4.dp)
                                            .size(16.dp),
                                        strokeWidth = 2.dp
                                    )
                                }
                                if (address.isNotEmpty()) {
                                    IconButton(
                                        onClick = {
                                            address = ""
                                            addressFieldValue = TextFieldValue("")
                                            addressSuggestions = emptyList()
                                            addressMenuExpanded = false
                                            completedSelectionText = null
                                            autoAddressMatch = null
                                            manualQueueOverride = false
                                            manualProviderOverride = false
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Clear,
                                            contentDescription = "Очистить адрес"
                                        )
                                    }
                                }
                            }
                        },
                        supportingText = when {
                            isDetectingQueue -> {
                                {
                                    Text(
                                        text = "Определяем поставщика и чергу по дому в г. $confirmedCity…",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                            autoAddressMatch != null -> {
                                val detectedProvLabel = autoAddressMatch!!.provider.shortLabel
                                {
                                    Text(
                                        text = "✓ По адресу определён поставщик $detectedProvLabel • Черга ${autoAddressMatch!!.queue}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            address.endsWith(", ") -> {
                                {
                                    Text(
                                        text = "Выберите номер дома из списка или допишите его",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                            else -> {
                                {
                                    Text(
                                        text = "Введите 2–3 буквы улицы для подсказок",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        },
                        modifier = Modifier
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable)
                            .fillMaxWidth()
                    )

                    ExposedDropdownMenu(
                        expanded = addressMenuExpanded && addressSuggestions.isNotEmpty(),
                        onDismissRequest = { addressMenuExpanded = false },
                        modifier = Modifier.heightIn(max = 240.dp)
                    ) {
                        addressSuggestions.forEach { suggestion ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(
                                            text = suggestion.displayText,
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.Medium
                                        )
                                        if (suggestion.subtitle.isNotBlank()) {
                                            Text(
                                                text = suggestion.subtitle,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    val nextText = suggestion.insertText
                                    address = nextText
                                    addressFieldValue = TextFieldValue(
                                        text = nextText,
                                        selection = TextRange(nextText.length)
                                    )
                                    manualQueueOverride = false
                                    if (suggestion.matchedProvider != null &&
                                        !manualProviderOverride &&
                                        suggestion.matchedProvider in availableProviders
                                    ) {
                                        providerName = suggestion.matchedProvider.name
                                    }
                                    if (suggestion.isCompleteWithHouse) {
                                        completedSelectionText = nextText
                                        addressMenuExpanded = false
                                        addressSuggestions = emptyList()
                                    } else {
                                        // Улица выбрана — сразу оставляем меню открытым для выбора номера дома
                                        completedSelectionText = null
                                        addressSuggestions = emptyList()
                                        addressMenuExpanded = true
                                    }
                                },
                                contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                            )
                        }
                    }
                }
            }

            when {
                confirmedCity.isBlank() -> {
                    Text(
                        text = "Поставщик и список очередей появятся сразу после выбора города.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                isDiscoveringCity -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        Text(
                            text = "Определяем облэнерго и черги в г. $confirmedCity…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                cityDiscovery != null -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val singleProviderOnly = availableProviders.size == 1
                        Text(
                            text = if (singleProviderOnly) {
                                val onlyName = availableProviders.first().shortLabel
                                "4. Поставщик / Облэнерго (в г. $confirmedCity — $onlyName)"
                            } else {
                                "4. Поставщик электроэнергии (облэнерго)"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val providerRows = availableProviders.chunked(2)
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            providerRows.forEach { rowProviders ->
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    rowProviders.forEach { candidate ->
                                        FilterChip(
                                            selected = selectedProvider == candidate,
                                            onClick = {
                                                providerName = candidate.name
                                                manualProviderOverride = true
                                                manualQueueOverride = false
                                            },
                                            label = {
                                                Text(
                                                    text = candidate.shortLabel,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (availableQueues.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            val providerLabel = selectedProvider.shortLabel
                            val sourceBadge = if (cityDiscovery?.isLiveFromNetwork == true) {
                                "загружено с сервера: ${availableQueues.size}"
                            } else {
                                "доступно: ${availableQueues.size}"
                            }
                            Text(
                                text = "5. Очередь / Черга ($providerLabel, $sourceBadge)",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            // По 2 очереди в ряд по порядку со спуском вниз — чтобы двузначные и длинные номера («Черга 58.1») помещались целиком
                            Column(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                queueRows.forEach { rowQueues ->
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        rowQueues.forEach { q ->
                                            FilterChip(
                                                selected = queue == q,
                                                onClick = {
                                                    queue = q
                                                    val detectedForProv = autoAddressMatch
                                                        ?.takeIf { it.provider == selectedProvider }
                                                        ?.queue
                                                    manualQueueOverride = (detectedForProv == null || q != detectedForProv)
                                                },
                                                label = {
                                                    Text(
                                                        text = "Черга $q",
                                                        maxLines = 1,
                                                        softWrap = false,
                                                        textAlign = TextAlign.Center,
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        repeat(2 - rowQueues.size) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            val canSave = confirmedCity.isNotBlank() &&
                !isDiscoveringCity &&
                queue.isNotBlank()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Отмена")
                }

                Button(
                    enabled = canSave,
                    onClick = {
                        val finalCity = confirmedCity
                        val finalProvider = if (availableProviders.isNotEmpty() &&
                            selectedProvider !in availableProviders
                        ) {
                            availableProviders.first()
                        } else {
                            selectedProvider
                        }
                        val cleanTitle = title.trim().ifEmpty {
                            "$finalCity • Черга $queue"
                        }
                        onSave(
                            initialProfile.copy(
                                title = cleanTitle,
                                city = finalCity,
                                address = address.trim(),
                                provider = finalProvider,
                                queue = queue,
                                manualQueueOverride = manualQueueOverride
                            )
                        )
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Сохранить")
                }
            }

            if (canDelete) {
                TextButton(
                    onClick = { onDelete(initialProfile.id) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Удалить этот график",
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
