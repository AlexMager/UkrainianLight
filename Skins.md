# AGENTS.md — UI Skins Integration Agent (Power Outage App UA)

## Role
Ты — Senior Android Engineer и Design Technologist. Твоя задача — интегрировать **три новых скина** (`skin_02_senior_60plus`, `skin_03_signal_pro`, `skin_04_dynamic_m3`) в существующее Android-приложение графиков отключений света (Украина), сохранив существующий Скин №1 (`skin_01_classic`) как рабочий дефолт.

## Non-Negotiable Rules
1. **Не ломать Скин №1 (`skin_01_classic`).** Существующий тёмный 24-часовой циферблат остаётся без регрессий и доступен по умолчанию.
2. **Каждый скин = App UI + Home Widget UI.** Реализуй оба представления (экран приложения на Jetpack Compose и виджет на Jetpack Glance / `RemoteViews`, в зависимости от текущего стека проекта).
3. **Смена скина переключает плотность информации.** Выбор скина меняет не только палитру, но и `DensityMode` (набор и иерархию блоков).
4. **Без модуля «Сад» и без блока ИБП/батареи.** Не добавляй ручные заметки по батареям/генераторам ни в один скин.
5. **Все размеры виджетов.** Поддержи `2x2`, `3x3`, `4x1`, `4x2` через `SizeMode.Responsive` (или адаптивные брейкпоинты текущей реализации виджета). При узких размерах заменяй сложную графику на линейный статус/бар.
6. **Состояния данных обязательны везде:** `active`, `stale`, `error`, `offline`, `empty`. Метка свежести данных / источника (например, время обновления и статус парсера) должна быть заметной во всех скинах.
7. **Доступность и эргономика:**
   - Сетка `4 dp` / шаг `8 dp`, кликабельные цели `>= 48 dp` (`>= 52 dp` в `skin_02_senior_60plus`).
   - Контраст текста `>= 4.5:1` (`>= 3:1` для крупного и иконок), без неоновых заливок.
   - Устойчивость к `fontScale` до `200%` — без жёстких `height` у текстовых контейнеров.
   - Табулярные цифры (`fontFeatureSettings = "tnum"`) для таймеров и часов.
   - Edge-to-edge и `windowInsetsPadding` для экранов приложения.
8. **Не придумывай отсутствующие файлы.** Сначала просканируй проект, определи пакет, DI/настройки хранения (DataStore / SharedPreferences), тему, экраны и класс виджета. Встраивайся в существующую архитектуру.

## Target Architecture (adapt package name to project)
- `SkinId` enum: `CLASSIC`, `SENIOR_60_PLUS`, `SIGNAL_PRO`, `DYNAMIC_M3`
- `DensityMode` enum: `STANDARD`, `SENIOR`, `DENSE`, `ADAPTIVE`
- `WidgetBucket` enum: `SMALL_2X2`, `MEDIUM_3X3`, `WIDE_4X1`, `LARGE_4X2`
- `SkinSpec` / `SkinRegistry`: единая таблица токенов (цвета, радиусы, минимальный touch-target, `supportsDynamicColor`, `widgetOpaqueDefault`).
- Сохранение выбранного `SkinId` в существующем хранилище настроек с мгновенным обновлением и экрана приложения, и активных виджетов (`updateAll`).
- Переключатель скинов в настройках приложения (простой список с превью-названием, плотностью и описанием).

## Skins Specification

### 1. `skin_01_classic` (existing — keep intact)
- `density`: `STANDARD`
- `theme`: dark amber/black, 24h radial dial.
- Keep existing App and Widget layouts; only hook into `SkinRegistry` so switching back restores it cleanly.

### 2. `skin_02_senior_60plus` (NEW — Simplified High-Contrast)
- **Target:** 60+, слабое зрение, чтение на солнце без очков.
- **Density:** `SENIOR` (минимум элементов, максимум размера и контраста).
- **Widget default:** полностью непрозрачная подложка (`widgetOpaqueDefault = true`).
- **Min touch target:** `52 dp`.
- **Colors:**
  - `appBg`: `#F7F4EC`, `appSurface`: `#FFFDF8`
  - `textPrimary`: `#141413`, `textSecondary`: `#3D3C38`
  - `statusOnBg`: `#E6F4EA`, `statusOnFg`: `#0F5132`
  - `statusOffBg`: `#FCE8E6`, `statusOffFg`: `#842029`
  - `staleBg`: `#FEF3C7`, `staleFg`: `#78350F`
  - `widgetBg`: `#FFFDF8`, `widgetOutline`: `#141413`
- **Radii:** appCard `16 dp`, widget `20 dp`, chip `12 dp`.
- **App UI:** без циферблата; крупный баннер текущего статуса (`СВІТЛО Є` / `ВІДКЛЮЧЕННЯ` или в текущей локали проекта), время следующего переключения крупно, 2 большие кнопки (`Оновити`, `Адреса`), вертикальный список интервалов дня с крупными подписями.
- **Widget UI:**
  - `2x2`: статус + следующее время.
  - `3x3`: статус + следующее время + кнопка `Оновити` (`>= 52 dp`).
  - `4x1`: одна высококонтрастная строка: статус + время + иконка обновления.
  - `4x2`: статус + следующее время + 2 ближайших интервала.

### 3. `skin_03_signal_pro` (NEW — Technical / Instrumental)
- **Target:** 25–45, контроль окон, точные дельты времени, статус источника/парсера (без заметок по ИБП/батареям).
- **Density:** `DENSE`.
- **Widget default:** непрозрачный тёмный контейнер.
- **Min touch target:** `48 dp`.
- **Colors:**
  - `appBg`: `#101214`, `appSurface`: `#181C20`, `outline`: `#2C333A`
  - `textPrimary`: `#E6EDF3`, `textSecondary`: `#9BA6B2`
  - `statusOnBg`: `#122D21`, `statusOnFg`: `#3FB950`
  - `statusOffBg`: `#33181A`, `statusOffFg`: `#F85149`
  - `staleBg`: `#2F2612`, `staleFg`: `#D29922`
- **Radii:** appCard `10 dp`, widget `16 dp`, chip `8 dp`.
- **App UI:** компактная шапка с быстрыми чипами адресов, крупная дельта обратного отсчёта (`tnum`), явный бейдж очереди и свежести источника (оператор, очередь, время синхронизации, уровень парсера/кэша), плотный список/таймлайн интервалов.
- **Widget UI:**
  - `2x2`: статус + дельта времени.
  - `3x3`: статус + дельта + очередь + время обновления.
  - `4x1`: компактная полоса: статус | дельта | очередь | sync age.
  - `4x2`: статус + дельта + очередь + линейный таймлайн суток + источник.

### 4. `skin_04_dynamic_m3` (NEW — Material 3 Expressive / Dynamic Color)
- **Target:** 18–30, современный Android, гармония с обоями.
- **Density:** `ADAPTIVE`.
- **Dynamic Color:** `true` (Android 12+ `dynamicDarkColorScheme` / `dynamicLightColorScheme` с fallback на спокойную M3-палитру).
- **Radii:** appCard `24 dp`, widget `24 dp`, pills `Full`.
- **Min touch target:** `48 dp`.
- **App UI:** тональные контейнеры M3 (`surfaceContainer`, `surfaceContainerHigh`), мягкий дуговой индикатор прогресса текущего окна (вместо тяжёлого хронографа), минимум визуального шума, edge-to-edge.
- **Widget UI:**
  - `2x2`: тональная карточка со статусом и компактным прогрессом окна.
  - `3x3`: статус + дуговой/круговой индикатор + следующее время + 1 кнопка.
  - `4x1`: капсульная полоса с прогресс-баром и временем переключения.
  - `4x2`: статус + прогресс-бар суток + 2 ближайших окна.
  - На пёстрых обоях всегда использовать `surfaceContainer` с достаточной непрозрачностью (не прозрачное «стекло»).

## Execution Steps
1. Проанализируй текущий проект: пакет, стек UI (Compose/XML), стек виджета (Glance/`RemoteViews`), хранилище настроек, модель данных графика и локализацию.
2. Сформируй `SkinModels.kt` и `SkinRegistry.kt` с 4 скинами и их токенами.
3. Реализуй 3 новых варианта экрана приложения (`SeniorApp`, `SignalApp`, `DynamicApp`) и оберни текущий
