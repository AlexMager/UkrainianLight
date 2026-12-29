package com.example.ukrainianlight

import com.example.ukrainianlight.data.model.DataSourceLevel
import com.example.ukrainianlight.data.model.PowerProvider
import com.example.ukrainianlight.data.model.PowerState
import com.example.ukrainianlight.data.model.ScheduleProfile
import com.example.ukrainianlight.data.remote.ProviderScheduleParsers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.util.Calendar

class ProviderScheduleParsersTest {

    private val testProfile = ScheduleProfile(
        id = "test-id",
        title = "Дом • Яворницкого",
        city = "Днепр",
        address = "пр. Яворницкого, 50",
        provider = PowerProvider.DTEK,
        queue = "3.1"
    )

    @Test
    fun parseApiJson_parsesDtekHourlyFormatWithHalfHours() {
        val json = """
            {
              "fact": {
                "data": {
                  "1734912000": {
                    "GPV3.1": {
                      "1": "yes", "2": "yes", "3": "no", "4": "no",
                      "5": "first", "6": "second", "7": "yes", "8": "yes",
                      "9": "yes", "10": "yes", "11": "yes", "12": "yes",
                      "13": "yes", "14": "yes", "15": "no", "16": "no",
                      "17": "yes", "18": "yes", "19": "yes", "20": "yes",
                      "21": "yes", "22": "yes", "23": "yes", "24": "yes"
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val schedule = ProviderScheduleParsers.parseApiJson(json, testProfile)
        assertNotNull(schedule)
        schedule!!

        assertEquals(DataSourceLevel.API_PRIMARY, schedule.sourceLevel)
        assertEquals(48, schedule.halfHourSlots.size)

        // Час "1" (00:00..01:00) -> ON
        assertEquals(PowerState.ON, schedule.stateAt(0, secondHalf = false))
        assertEquals(PowerState.ON, schedule.stateAt(0, secondHalf = true))

        // Час "3" (02:00..03:00) -> OFF
        assertEquals(PowerState.OFF, schedule.stateAt(2, secondHalf = false))
        assertEquals(PowerState.OFF, schedule.stateAt(2, secondHalf = true))

        // Час "5" ("first" -> 04:00..04:30 OFF, 04:30..05:00 ON)
        assertEquals(PowerState.OFF, schedule.stateAt(4, secondHalf = false))
        assertEquals(PowerState.ON, schedule.stateAt(4, secondHalf = true))

        // Час "6" ("second" -> 05:00..05:30 ON, 05:30..06:00 OFF)
        assertEquals(PowerState.ON, schedule.stateAt(5, secondHalf = false))
        assertEquals(PowerState.OFF, schedule.stateAt(5, secondHalf = true))
    }

    @Test
    fun parseHtml_parsesCekTextIntervalsFallback() {
        val cekProfile = testProfile.copy(provider = PowerProvider.CEK, queue = "2.2")
        val html = """
            <html>
              <body>
                <div class="outages">
                  <p>Черга 2.1: з 04:00 до 08:00, з 14:00 до 18:00</p>
                  <p>Черга 2.2: з 08:00 до 11:30, з 17:30 до 21:00</p>
                </div>
              </body>
            </html>
        """.trimIndent()

        val schedule = ProviderScheduleParsers.parseHtml(html, cekProfile)
        assertNotNull(schedule)
        schedule!!

        assertEquals(DataSourceLevel.HTML_FALLBACK, schedule.sourceLevel)
        // 07:30 -> ON
        assertEquals(PowerState.ON, schedule.stateAt(7, secondHalf = true))
        // 08:00..11:30 -> OFF (слоты 16..22)
        assertEquals(PowerState.OFF, schedule.stateAt(8, secondHalf = false))
        assertEquals(PowerState.OFF, schedule.stateAt(11, secondHalf = false))
        // 11:30..12:00 -> ON
        assertEquals(PowerState.ON, schedule.stateAt(11, secondHalf = true))
        // 17:30..21:00 -> OFF
        assertEquals(PowerState.ON, schedule.stateAt(17, secondHalf = false))
        assertEquals(PowerState.OFF, schedule.stateAt(17, secondHalf = true))
        assertEquals(PowerState.OFF, schedule.stateAt(20, secondHalf = true))
        assertEquals(PowerState.ON, schedule.stateAt(21, secondHalf = false))
    }

    @Test
    fun parseHtml_parsesRealLiveCekMergedFormatForQueue1_1() {
        val cekHomeProfile = ScheduleProfile(
            id = "home-cek-1-1",
            title = "Дом",
            city = "Днепр",
            address = "улица Марганцевская дом 13",
            provider = PowerProvider.CEK,
            queue = "1.1"
        )
        val liveCekHtml = """
            <html><body><div>
              📢 Повідомляємо про зміни у ГПВ на 23 ГРУДНЯ:<br>
              🔹 Черга 1.1<span>12:00-19:00</span><span>22:30-24:00</span><br>
              🔹 Черга 1.2<span>12:00-19:00</span><span>22:30-24:00</span><br>
              🔹 Черга 3.1<span>09:20-12:00</span><span>15:30-22:30</span>
            </div></body></html>
        """.trimIndent()

        val schedule = ProviderScheduleParsers.parseHtml(liveCekHtml, cekHomeProfile)
        assertNotNull(schedule)
        schedule!!

        assertEquals(listOf("12:00 – 19:00", "22:30 – 24:00"), schedule.formattedOutageIntervals())
    }

    @Test
    fun parseHtml_switchesScheduleWhenCityHasSpecialCekOverride() {
        val liveCekHtmlWithPavlohrad = """
            <html><body><div>
              📢 Повідомляємо про зміни у ГПВ на 23 ГРУДНЯ:<br>
              🔹 Черга 2.2<span>12:00-19:00</span><span>22:30-24:00</span><br>
              Попереджаємо, що графік може змінюватися‼️<br>
              📢 Шановні мешканці м. ПАВЛОГРАД‼️<br>
              ГПВ на 23 ГРУДНЯ для споживачів міста, які тимчасово вимикаються за окремим графіком:<br>
              📌 2.2 черга:✔️ 03:00 - 08:00✔️ 13:00 - 18:00✔️ 23:00 - 24:00<br>
              Дякуємо за розуміння‼️
            </div></body></html>
        """.trimIndent()

        val dniproProfile = ScheduleProfile(
            title = "Днепр 2.2",
            city = "Днепр",
            provider = PowerProvider.CEK,
            queue = "2.2"
        )
        val pavlohradProfile = dniproProfile.copy(city = "Павлоград")

        val dniproSchedule = ProviderScheduleParsers.parseHtml(liveCekHtmlWithPavlohrad, dniproProfile)!!
        val pavlohradSchedule = ProviderScheduleParsers.parseHtml(liveCekHtmlWithPavlohrad, pavlohradProfile)!!

        // Для Днепра берётся общий график области, а для Павлограда — отдельный городской график!
        assertEquals(listOf("12:00 – 19:00", "22:30 – 24:00"), dniproSchedule.formattedOutageIntervals())
        assertEquals(listOf("03:00 – 08:00", "13:00 – 18:00", "23:00 – 24:00"), pavlohradSchedule.formattedOutageIntervals())
    }

    @Test
    fun twentyFourHourDialMapping_exposesAll48SlotsAndCurrentPosition() {
        val slots = MutableList(48) { PowerState.ON }
        // Отключение утром 06:00..09:00 (слоты 12..17) и днём 14:00..17:00 (слоты 28..33)
        for (i in 12..17) slots[i] = PowerState.OFF
        for (i in 28..33) slots[i] = PowerState.OFF

        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 13)
            set(Calendar.MINUTE, 30)
            set(Calendar.SECOND, 0)
        }

        val schedule = com.example.ukrainianlight.data.model.DailyOutageSchedule(
            profileId = testProfile.id,
            dateIso = "2026-12-23",
            halfHourSlots = slots,
            updatedAtEpochMillis = cal.timeInMillis,
            sourceLevel = DataSourceLevel.API_PRIMARY
        )

        val snapshot = schedule.toDialSnapshot(cal)
        assertEquals(PowerState.ON, snapshot.currentPowerState)
        assertEquals(27, snapshot.currentSlotIndex48) // 13:30 = слот 27
        assertEquals("14:00", snapshot.nextTransitionTimeLabel)
        assertEquals(30, snapshot.minutesUntilNextChange)

        // На 24-часовом циферблате одновременно видны и утренние (06:00..09:00), и дневные (14:00..17:00) отключения
        assertEquals(PowerState.OFF, snapshot.halfHourSlots48[12]) // 06:00..06:30 OFF
        assertEquals(PowerState.ON, snapshot.halfHourSlots48[27])  // 13:30..14:00 ON
        assertEquals(PowerState.OFF, snapshot.halfHourSlots48[28]) // 14:00..14:30 OFF
    }

    @Test
    fun parseHtml_mergesMidDayUpdateWithBaseFullDaySchedulePreservingPastOutages() {
        val cekHomeProfile = ScheduleProfile(
            id = "home-cek-1-1",
            title = "Дом",
            city = "Днепр",
            address = "улица Марганцевская дом 13",
            provider = PowerProvider.CEK,
            queue = "1.1"
        )
        val dec23Cal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 23, 15, 0, 0)
        }

        val liveCekTwoBlockHtml = """
            <html><body><div>
              📢 Повідомляємо про зміни у ГПВ, за розпорядженням диспетчерського центру НЕК "Укренерго", на 23 ГРУДНЯ з 09:20 до 24:00 застосовуватимуться відключення наступних черг:<br>
              🔹 Черга 1.1<span>12:00-19:00</span><span>22:30-24:00</span><br>
              🔹 Черга 3.1<span>09:20-12:00</span><span>15:30-22:30</span><br>
              Попереджаємо, що протягом доби графік може змінюватися‼️<br>
              📢 Повідомляємо, що за розпорядженням диспетчерського центру НЕК "Укренерго", 23 ГРУДНЯ з 00:00 до 24:00 застосовуватимуться відключення наступних черг:<br>
              🔹 Черга 1.1<span>01:30-08:30</span><span>15:30-19:00</span><span>22:30-24:00</span><br>
              🔹 Черга 3.1<span>00:00-01:30</span><span>08:30-12:00</span><span>15:30-22:30</span><br>
              Попереджаємо, що протягом доби графік може змінюватися‼️
            </div></body></html>
        """.trimIndent()

        val schedule = ProviderScheduleParsers.parseHtml(liveCekTwoBlockHtml, cekHomeProfile, dec23Cal)
        assertNotNull(schedule)
        schedule!!

        // Прошедшее утреннее отключение 01:30–08:30 сохранено вместе с обновлённым дневным 12:00–19:00 и вечерним 22:30–24:00
        assertEquals(
            listOf("01:30 – 08:30", "12:00 – 19:00", "22:30 – 24:00"),
            schedule.formattedOutageIntervals()
        )
        assertEquals(0, schedule.effectiveFromSlot)
        assertEquals(true, schedule.hasExplicitFullDayCoverage)
    }

    @Test
    fun parseHtml_doesNotMergeDifferentDatesAndPrefersTodayOverTomorrow() {
        val cekHomeProfile = ScheduleProfile(
            id = "home-cek-1-1",
            title = "Дом",
            city = "Днепр",
            provider = PowerProvider.CEK,
            queue = "1.1"
        )
        val dec23Cal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 23, 21, 0, 0)
        }

        val htmlWithTomorrowTodayAndYesterday = """
            <html><body><div>
              📢 Повідомляємо, що 24 ГРУДНЯ з 00:00 до 24:00 застосовуватимуться відключення наступних черг:<br>
              🔹 Черга 1.1<span>06:00-10:00</span><br>
              📢 Повідомляємо про зміни у ГПВ на 23 ГРУДНЯ з 09:20 до 24:00 застосовуватимуться відключення наступних черг:<br>
              🔹 Черга 1.1<span>12:00-19:00</span><br>
              📢 Повідомляємо, що 22 ГРУДНЯ з 00:00 до 24:00 застосовуватимуться відключення наступних черг:<br>
              🔹 Черга 1.1<span>02:00-07:00</span>
            </div></body></html>
        """.trimIndent()

        val schedule = ProviderScheduleParsers.parseHtml(htmlWithTomorrowTodayAndYesterday, cekHomeProfile, dec23Cal)!!

        // Выбирается 23 ГРУДНЯ (сегодня), при этом вчерашнее 22 ГРУДНЯ (02:00–07:00) НЕ подмешивается,
        // а effectiveFromSlot = 18 сигнализирует локальному кэшу сохранить утреннюю историю за 23 декабря
        assertEquals(listOf("12:00 – 19:00"), schedule.formattedOutageIntervals())
        assertEquals(18, schedule.effectiveFromSlot)
    }

    @Test
    fun mergePreservingTodayHistory_preservesMorningOutagesWhenBaseBlockDeleted() {
        val morningSlots = MutableList(48) { PowerState.ON }.apply {
            for (i in 3..16) this[i] = PowerState.OFF   // 01:30 – 08:30
            for (i in 31..37) this[i] = PowerState.OFF  // 15:30 – 19:00
        }
        val cachedMorning = com.example.ukrainianlight.data.model.DailyOutageSchedule(
            profileId = "home-cek-1-1",
            dateIso = "2026-12-23",
            halfHourSlots = morningSlots,
            updatedAtEpochMillis = 1000L,
            sourceLevel = DataSourceLevel.HTML_FALLBACK,
            effectiveFromSlot = 0,
            hasExplicitFullDayCoverage = true
        )

        val partialAfternoonSlots = MutableList(48) { PowerState.ON }.apply {
            for (i in 24..37) this[i] = PowerState.OFF  // 12:00 – 19:00
            for (i in 45..47) this[i] = PowerState.OFF  // 22:30 – 24:00
        }
        val incomingPartial = com.example.ukrainianlight.data.model.DailyOutageSchedule(
            profileId = "home-cek-1-1",
            dateIso = "2026-12-23",
            halfHourSlots = partialAfternoonSlots,
            updatedAtEpochMillis = 2000L,
            sourceLevel = DataSourceLevel.HTML_FALLBACK,
            effectiveFromSlot = 18, // з 09:20 до 24:00
            hasExplicitFullDayCoverage = false
        )

        val merged = com.example.ukrainianlight.data.local.ScheduleLocalStore.mergePreservingTodayHistory(
            existing = cachedMorning,
            incoming = incomingPartial
        )

        assertEquals(
            listOf("01:30 – 08:30", "12:00 – 19:00", "22:30 – 24:00"),
            merged.formattedOutageIntervals()
        )
    }

    @Test
    fun parseApiJson_parsesYasnoFullDayPlannedOutagesForDtekQueue17_1() {
        val schoolProfile = ScheduleProfile(
            id = "school-barky-31",
            title = "Школа",
            city = "Днепр",
            address = "Василя барки 31",
            provider = PowerProvider.DTEK,
            queue = "17.1"
        )
        val yasnoJson = """
            {
              "17.1": {
                "today": {
                  "slots": [
                    { "start": 0, "end": 330, "type": "Definite" },
                    { "start": 330, "end": 510, "type": "NotPlanned" },
                    { "start": 510, "end": 960, "type": "Definite" },
                    { "start": 960, "end": 1140, "type": "NotPlanned" },
                    { "start": 1140, "end": 1440, "type": "Definite" }
                  ],
                  "date": "2026-12-23T00:00:00+02:00",
                  "status": "ScheduleApplies"
                },
                "updatedOn": "2026-12-23T15:30:00+00:00"
              }
            }
        """.trimIndent()

        val schedule = ProviderScheduleParsers.parseApiJson(yasnoJson, schoolProfile)
        assertNotNull(schedule)
        schedule!!

        // Все 3 отключения за полные сутки 00:00–24:00 (включая прошедшие утреннее и дневное) присутствуют на циферблате
        assertEquals(
            listOf("00:00 – 05:30", "08:30 – 16:00", "19:00 – 24:00"),
            schedule.formattedOutageIntervals()
        )
        assertEquals(0, schedule.effectiveFromSlot)
        assertEquals(true, schedule.hasExplicitFullDayCoverage)
    }

    @Test
    fun parseStreetAndHouse_extractsStreetAndHouseFromRussianAndUkrainianFormats() {
        val barky = com.example.ukrainianlight.data.remote.YasnoScheduleService.parseStreetAndHouse("Василя барки 31")
        assertNotNull(barky)
        assertEquals("31", barky!!.houseNumber)

        val marhantsevska = com.example.ukrainianlight.data.remote.YasnoScheduleService.parseStreetAndHouse(
            "улица Марганцевская дом 13"
        )
        assertNotNull(marhantsevska)
        assertEquals("13", marhantsevska!!.houseNumber)

        val yavornytskoho = com.example.ukrainianlight.data.remote.YasnoScheduleService.parseStreetAndHouse(
            "пр. Яворницкого, 50А, кв. 12"
        )
        assertNotNull(yavornytskoho)
        assertEquals("50А", yavornytskoho!!.houseNumber)
    }

    @Test
    fun extractAvailableQueues_sortsNumericQueuesAndHandlesKyivEmergencyJson() {
        val kyivJson = """
            {
              "10.1": { "today": { "slots": [], "date": "2026-12-24T00:00:00+02:00", "status": "EmergencyShutdowns" } },
              "2.1":  { "today": { "slots": [], "date": "2026-12-24T00:00:00+02:00", "status": "EmergencyShutdowns" } },
              "1.1":  { "today": { "slots": [], "date": "2026-12-24T00:00:00+02:00", "status": "EmergencyShutdowns" } },
              "60.1": { "today": { "slots": [], "date": "2026-12-24T00:00:00+02:00", "status": "EmergencyShutdowns" } }
            }
        """.trimIndent()

        val queues = ProviderScheduleParsers.extractAvailableQueuesFromJson(kyivJson)
        assertEquals(listOf("1.1", "2.1", "10.1", "60.1"), queues)

        val kyivProfile = ScheduleProfile(
            id = "kyiv-60",
            title = "Киев",
            city = "Киев",
            address = "Хрещатик 22",
            provider = PowerProvider.DTEK,
            queue = "60.1"
        )
        val schedule = ProviderScheduleParsers.parseApiJson(kyivJson, kyivProfile)
        assertNotNull(schedule)
        assertEquals(true, schedule!!.statusNote.contains("Экстренные отключения"))
    }

    @Test
    fun cityDirectory_resolveExactCityDoesNotMatchSingleLetterPrefix() {
        assertEquals(null, com.example.ukrainianlight.data.model.CityDirectory.resolveExactCity("К"))
        assertEquals(null, com.example.ukrainianlight.data.model.CityDirectory.resolveCity("Ки"))
        assertEquals("Киев", com.example.ukrainianlight.data.model.CityDirectory.resolveExactCity("Киев")?.displayName)
        assertEquals("Киев", com.example.ukrainianlight.data.model.CityDirectory.resolveExactCity("Київ")?.displayName)
    }

    @Test
    fun cityDirectory_mapsAllOblastsToRegionalOblenergos() {
        val dir = com.example.ukrainianlight.data.model.CityDirectory
        assertEquals(25, dir.oblastDirectory.size)
        assertEquals(listOf(PowerProvider.DTEK, PowerProvider.CEK), dir.providersForCity("Днепр"))
        assertEquals(listOf(PowerProvider.DTEK), dir.providersForCity("Киев"))
        assertEquals(listOf(PowerProvider.DTEK), dir.providersForCity("Одесса"))
        assertEquals(listOf(PowerProvider.LVIV_OE), dir.providersForCity("Львов"))
        assertEquals(listOf(PowerProvider.KHARKIV_OE), dir.providersForCity("Харьков"))
        assertEquals(listOf(PowerProvider.POLTAVA_OE), dir.providersForCity("Кременчуг"))
        assertEquals(listOf(PowerProvider.ZAPORIZHZHIA_OE), dir.providersForCity("Запорожье"))
        assertEquals(listOf(PowerProvider.PRYKARPATTIA_OE), dir.providersForCity("Ивано-Франковск"))
        assertEquals(listOf(PowerProvider.ZAKARPATTIA_OE), dir.providersForCity("Ужгород"))
        assertEquals(listOf(PowerProvider.VINNYTSIA_OE), dir.providersForCity("Винница"))
        assertEquals(listOf(PowerProvider.POLTAVA_OE), dir.providersForCity("Решетиловка, Полтавская обл."))
    }

    @Test
    fun parseHtml_parsesRegionalOblenergoSubqueueAndColonFormats() {
        val dec24Cal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 24, 11, 0, 0)
        }

        val poltavaHtml = """
            <html><body><div>
              Графік погодинних відключень на 24 грудня:<br>
              Підчерга 1.1: 01:00-04:00, 13:00-16:00<br>
              Підчерга 5.1: 04:00-05:00, 16:00-19:00, 22:00-00:00<br>
            </div></body></html>
        """.trimIndent()
        val poltavaProfile = ScheduleProfile(
            id = "poltava-5-1",
            title = "Полтава",
            city = "Полтава",
            provider = PowerProvider.POLTAVA_OE,
            queue = "5.1"
        )
        val poltavaSchedule = ProviderScheduleParsers.parseHtml(poltavaHtml, poltavaProfile, dec24Cal)
        assertNotNull(poltavaSchedule)
        assertEquals(
            listOf("04:00 – 05:00", "16:00 – 19:00", "22:00 – 24:00"),
            poltavaSchedule!!.formattedOutageIntervals()
        )

        val zaporizhzhiaHtml = """
            <html><body>
              <p>24 грудня по Запорізькій області діятимуть ГПВ. Години відсутності електропостачання по чергах (підчергах):</p>
              <p>1.1: 06:00 – 11:00, 15:00 – 20:00<br>
              1.2: 06:00 – 11:00, 15:00 – 20:00<br>
              2.1: 01:30 – 06:00, 10:30 – 15:30</p>
            </body></html>
        """.trimIndent()
        val zoeProfile = ScheduleProfile(
            id = "zoe-2-1",
            title = "Запорожье",
            city = "Запорожье",
            provider = PowerProvider.ZAPORIZHZHIA_OE,
            queue = "2.1"
        )
        val zoeSchedule = ProviderScheduleParsers.parseHtml(zaporizhzhiaHtml, zoeProfile, dec24Cal)
        assertNotNull(zoeSchedule)
        assertEquals(
            listOf("01:30 – 06:00", "10:30 – 15:30"),
            zoeSchedule!!.formattedOutageIntervals()
        )
        assertEquals(
            listOf("1.1", "1.2", "2.1"),
            ProviderScheduleParsers.extractAvailableQueuesFromHtml(zaporizhzhiaHtml)
        )
    }

    @Test
    fun freshInstallDefaults_haveNoPrepopulatedSchedulesOrPersonalAddresses() {
        val emptyBundle = com.example.ukrainianlight.data.local.PersistedScheduleBundle()
        assertEquals(true, emptyBundle.profiles.isEmpty())
        assertEquals("", emptyBundle.activeProfileId)
        assertEquals(true, emptyBundle.cachedSchedulesByProfile.isEmpty())

        val blankProfile = ScheduleProfile()
        assertEquals("", blankProfile.title)
        assertEquals("", blankProfile.city)
        assertEquals("", blankProfile.address)
        assertEquals("", blankProfile.queue)
    }

    @Test
    fun splitAddressQueryForAutocomplete_separatesStreetAndHousePhases() {
        val streetPhase = com.example.ukrainianlight.data.remote.YasnoScheduleService
            .splitAddressQueryForAutocomplete("Василя Бар")
        assertEquals(Triple("Василя Бар", "", false), streetPhase)

        val houseAfterCommaEmpty = com.example.ukrainianlight.data.remote.YasnoScheduleService
            .splitAddressQueryForAutocomplete("вул. Василя Барки, ")
        assertEquals(Triple("вул. Василя Барки", "", true), houseAfterCommaEmpty)

        val houseAfterCommaPrefix = com.example.ukrainianlight.data.remote.YasnoScheduleService
            .splitAddressQueryForAutocomplete("вул. Марганцівська, 13")
        assertEquals(Triple("вул. Марганцівська", "13", true), houseAfterCommaPrefix)

        val houseInline = com.example.ukrainianlight.data.remote.YasnoScheduleService
            .splitAddressQueryForAutocomplete("Марганцевская дом 13А")
        assertEquals(Triple("Марганцевская", "13А", true), houseInline)
    }

    @Test
    fun osmAddressAutocomplete_parsesStreetAndHouseSuggestionsForUkrainianCities() {
        val osmService = com.example.ukrainianlight.data.remote.OsmAddressAutocompleteService()
        val nominatimJson = """
            [
              {
                "category": "highway",
                "name": "вулиця Городоцька",
                "address": {
                  "road": "вулиця Городоцька",
                  "city": "Львів",
                  "country_code": "ua"
                }
              },
              {
                "category": "building",
                "address": {
                  "house_number": "85",
                  "road": "вулиця Городоцька",
                  "city": "Львів",
                  "country_code": "ua"
                }
              },
              {
                "category": "highway",
                "address": {
                  "road": "вулиця Городоцька",
                  "city": "Тернопіль",
                  "country_code": "ua"
                }
              }
            ]
        """.trimIndent()

        val suggestions = osmService.parseNominatimSuggestions(
            rawJson = nominatimJson,
            expectedCityName = "Львов",
            expectedCityUk = "Львів",
            userQuery = "Городоцька"
        )

        // Отфильтрован чужой город (Тернопіль), оставлены подсказки для г. Львов (улица и дом)
        assertEquals(2, suggestions.size)
        assertEquals("вулиця Городоцька", suggestions[0].displayText)
        assertEquals("вулиця Городоцька, ", suggestions[0].insertText)
        assertEquals(false, suggestions[0].isCompleteWithHouse)

        assertEquals("вулиця Городоцька, 85", suggestions[1].displayText)
        assertEquals(true, suggestions[1].isCompleteWithHouse)
    }

    @Test
    fun parseApiJson_extractsNextDayAndSwitchesImmediatelyAtMidnightEvenOnLaggedCdn() {
        val yasnoEveningJson = """
            {
              "3.1": {
                "today": {
                  "slots": [
                    { "start": 120, "end": 300, "type": "Definite" },
                    { "start": 300, "end": 1440, "type": "NotPlanned" }
                  ],
                  "date": "2026-12-24T00:00:00+02:00",
                  "status": "ScheduleApplies"
                },
                "tomorrow": {
                  "slots": [
                    { "start": 0, "end": 540, "type": "NotPlanned" },
                    { "start": 540, "end": 780, "type": "Definite" },
                    { "start": 780, "end": 1440, "type": "NotPlanned" }
                  ],
                  "date": "2026-12-25T00:00:00+02:00",
                  "status": "ScheduleApplies"
                }
              }
            }
        """.trimIndent()

        val dec24Evening = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 24, 22, 15, 0)
            set(Calendar.MILLISECOND, 0)
        }

        val todayDec24 = ProviderScheduleParsers.parseApiJson(yasnoEveningJson, testProfile, dec24Evening)!!
        val tomorrowDec25 = ProviderScheduleParsers.parseNextDayApiJson(yasnoEveningJson, testProfile, dec24Evening)!!

        assertEquals("2026-12-24", todayDec24.dateIso)
        assertEquals(listOf("02:00 – 05:00"), todayDec24.formattedOutageIntervals())

        assertEquals("2026-12-25", tomorrowDec25.dateIso)
        assertEquals(listOf("09:00 – 13:00"), tomorrowDec25.formattedOutageIntervals())

        // Ровно после полуночи (2026-12-25 00:00:02), даже если CDN оператора ещё отдаёт старый ключ "today" = 2026-12-24,
        // парсер мгновенно выбирает узел "tomorrow" (date = 2026-12-25) как текущий суточный график!
        val dec25JustAfterMidnight = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 25, 0, 0, 2)
            set(Calendar.MILLISECOND, 0)
        }
        val rolledOverSchedule = ProviderScheduleParsers.parseApiJson(
            yasnoEveningJson,
            testProfile,
            dec25JustAfterMidnight
        )!!
        assertEquals("2026-12-25", rolledOverSchedule.dateIso)
        assertEquals(listOf("09:00 – 13:00"), rolledOverSchedule.formattedOutageIntervals())
    }

    @Test
    fun parseHtml_prefetchesTomorrowAnnouncementAndDoesNotStampYesterdayPageWithNewDate() {
        val cekProfile = testProfile.copy(provider = PowerProvider.CEK, queue = "1.1")
        val eveningCekHtmlWithTomorrow = """
            <html><body><div>
              📢 Повідомляємо, що 25 ГРУДНЯ з 00:00 до 24:00 застосовуватимуться відключення наступних черг:<br>
              🔹 Черга 1.1<span>07:00-11:00</span><span>18:00-21:00</span><br>
              📢 Повідомляємо, що 24 ГРУДНЯ з 00:00 до 24:00 застосовуватимуться відключення наступних черг:<br>
              🔹 Черга 1.1<span>01:00-05:00</span>
            </div></body></html>
        """.trimIndent()

        val dec24Evening = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 24, 21, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }

        val todaySchedule = ProviderScheduleParsers.parseHtml(eveningCekHtmlWithTomorrow, cekProfile, dec24Evening)!!
        val nextDaySchedule = ProviderScheduleParsers.parseNextDayHtml(eveningCekHtmlWithTomorrow, cekProfile, dec24Evening)!!

        assertEquals("2026-12-24", todaySchedule.dateIso)
        assertEquals(listOf("01:00 – 05:00"), todaySchedule.formattedOutageIntervals())

        assertEquals("2026-12-25", nextDaySchedule.dateIso)
        assertEquals(listOf("07:00 – 11:00", "18:00 – 21:00"), nextDaySchedule.formattedOutageIntervals())

        // Если в 00:00:03 сайт оператора ещё НЕ опубликовал график на 25 декабря и содержит только вчерашний "24 ГРУДНЯ",
        // парсер возвращает его истинную дату 2026-12-24 (чтобы хранилище не подменило новый день вчерашними отключениями).
        val staleHtmlOnlyDec24 = """
            <html><body><div>
              📢 Повідомляємо, що 24 ГРУДНЯ з 00:00 до 24:00 застосовуватимуться відключення наступних черг:<br>
              🔹 Черга 1.1<span>01:00-05:00</span>
            </div></body></html>
        """.trimIndent()
        val dec25Midnight = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 25, 0, 0, 3)
            set(Calendar.MILLISECOND, 0)
        }
        val staleParsed = ProviderScheduleParsers.parseHtml(staleHtmlOnlyDec24, cekProfile, dec25Midnight)!!
        assertEquals("2026-12-24", staleParsed.dateIso)
    }

    @Test
    fun scheduleLocalStore_switchesImmediatelyToNextDayAtMidnightAndTriggersImmediateSync() {
        val dec24Evening = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 24, 22, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val dec25Midnight = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 25, 0, 0, 1)
            set(Calendar.MILLISECOND, 0)
        }

        val yesterdaySlots = MutableList(48) { PowerState.ON }.apply {
            for (i in 4..9) this[i] = PowerState.OFF // 02:00 – 05:00 (24 декабря)
        }
        val preloadedTomorrowSlots = MutableList(48) { PowerState.ON }.apply {
            for (i in 18..25) this[i] = PowerState.OFF // 09:00 – 13:00 (25 декабря)
        }

        val dec24Schedule = com.example.ukrainianlight.data.model.DailyOutageSchedule(
            profileId = testProfile.id,
            dateIso = "2026-12-24",
            halfHourSlots = yesterdaySlots,
            updatedAtEpochMillis = dec24Evening.timeInMillis,
            sourceLevel = DataSourceLevel.API_PRIMARY
        )
        val dec25Preloaded = com.example.ukrainianlight.data.model.DailyOutageSchedule(
            profileId = testProfile.id,
            dateIso = "2026-12-25",
            halfHourSlots = preloadedTomorrowSlots,
            updatedAtEpochMillis = dec24Evening.timeInMillis,
            sourceLevel = DataSourceLevel.API_PRIMARY
        )

        val bundleWithNextDay = com.example.ukrainianlight.data.local.PersistedScheduleBundle(
            profiles = listOf(testProfile),
            activeProfileId = testProfile.id,
            cachedSchedulesByProfile = mapOf(testProfile.id to dec24Schedule),
            nextDaySchedulesByProfile = mapOf(testProfile.id to dec25Preloaded)
        )

        // 1. В 00:00:01 мгновенно выдаётся предзагруженный график на 2026-12-25 (без показа вчерашнего 02:00–05:00)
        val resolvedAtMidnight = com.example.ukrainianlight.data.local.ScheduleLocalStore.resolveScheduleForDate(
            bundle = bundleWithNextDay,
            profile = testProfile,
            targetDateIso = "2026-12-25"
        )
        assertEquals("2026-12-25", resolvedAtMidnight.dateIso)
        assertEquals(listOf("09:00 – 13:00"), resolvedAtMidnight.formattedOutageIntervals())

        // 2. Даже после продвижения предзагруженного графика в основной кэш, needsImmediateNewDaySync == true,
        // так как его updatedAtEpochMillis был получен до наступления 00:00 (требуется мгновенная сетевая сверка)
        val promotedBundle = bundleWithNextDay.copy(
            cachedSchedulesByProfile = mapOf(testProfile.id to dec25Preloaded),
            nextDaySchedulesByProfile = emptyMap()
        )
        assertEquals(
            true,
            com.example.ukrainianlight.data.local.ScheduleLocalStore.needsImmediateNewDaySync(
                bundle = promotedBundle,
                now = dec25Midnight
            )
        )

        // 3. Как только сетевое обновление в 00:00:05 завершилось, повторный форс-запрос больше не нужен
        val refreshedAfterMidnight = promotedBundle.copy(
            cachedSchedulesByProfile = mapOf(
                testProfile.id to dec25Preloaded.copy(updatedAtEpochMillis = dec25Midnight.timeInMillis)
            )
        )
        assertEquals(
            false,
            com.example.ukrainianlight.data.local.ScheduleLocalStore.needsImmediateNewDaySync(
                bundle = refreshedAfterMidnight,
                now = dec25Midnight
            )
        )

        // 4. Если с вечера завтрашний график ещё не был опубликован оператором — в 00:00 никогда не показывается вчерашний кэш
        val bundleWithoutPreload = bundleWithNextDay.copy(nextDaySchedulesByProfile = emptyMap())
        val cleanNewDay = com.example.ukrainianlight.data.local.ScheduleLocalStore.resolveScheduleForDate(
            bundle = bundleWithoutPreload,
            profile = testProfile,
            targetDateIso = "2026-12-25"
        )
        assertEquals("2026-12-25", cleanNewDay.dateIso)
        assertEquals(emptyList<String>(), cleanNewDay.formattedOutageIntervals())
        assertEquals(0L, cleanNewDay.updatedAtEpochMillis)
    }

    @Test
    fun skins_classicIsDefaultAndOrderMatchesSpec() {
        val bundle = com.example.ukrainianlight.data.local.PersistedScheduleBundle()
        assertEquals(com.example.ukrainianlight.data.model.SkinId.CLASSIC, bundle.selectedSkinId)
        assertEquals(
            listOf("skin_01_classic", "skin_04_dynamic_m3", "skin_03_signal_pro", "skin_02_senior_60plus"),
            com.example.ukrainianlight.data.model.SkinId.displayOrder.map { it.specCode }
        )
    }

    @Test
    fun widgetBucket_mapsLauncherSizesToSpecBuckets() {
        val b = com.example.ukrainianlight.data.model.WidgetBucket
        assertEquals(com.example.ukrainianlight.data.model.WidgetBucket.WIDE_4X1, b.fromDimensionsDp(250, 80))
        assertEquals(com.example.ukrainianlight.data.model.WidgetBucket.SMALL_2X2, b.fromDimensionsDp(180, 180))
        assertEquals(com.example.ukrainianlight.data.model.WidgetBucket.LARGE_4X2, b.fromDimensionsDp(300, 180))
        assertEquals(com.example.ukrainianlight.data.model.WidgetBucket.MEDIUM_3X3, b.fromDimensionsDp(250, 250))
    }

    @Test
    fun skinFormatter_buildsIntervalsDeltasAndDataStates() {
        val f = com.example.ukrainianlight.data.model.ScheduleSkinFormatter
        assertEquals("02:14", f.formatDeltaClock(134))
        assertEquals("00:45", f.formatDeltaClock(45))
        assertEquals("2ч 14м", f.formatDeltaShort(134))
        assertEquals("3 ч 30 мин", f.formatDurationReadable(210))

        val now = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 13)
            set(Calendar.MINUTE, 20)
        }
        val schedule = com.example.ukrainianlight.data.model.DailyOutageSchedule(
            profileId = testProfile.id,
            dateIso = "2026-12-24",
            halfHourSlots = List(48) { slot ->
                if (slot in 12..18 || slot in 30..36) PowerState.OFF else PowerState.ON
            },
            updatedAtEpochMillis = now.timeInMillis,
            sourceLevel = DataSourceLevel.API_PRIMARY
        )
        val intervals = f.extractDayIntervals(schedule, now)
        assertEquals(
            listOf("00:00 – 06:00", "06:00 – 09:30", "09:30 – 15:00", "15:00 – 18:30", "18:30 – 24:00"),
            intervals.map { it.rangeLabel }
        )
        assertEquals("09:30 – 15:00", intervals.single { it.isCurrent }.rangeLabel)
        assertEquals(listOf("15:00 – 18:30"), f.upcomingOutageIntervals(schedule, now).map { it.rangeLabel })

        val state = com.example.ukrainianlight.data.model.ScheduleDataState.Companion
        val empty = com.example.ukrainianlight.data.model.ScheduleDataState.EMPTY
        val active = com.example.ukrainianlight.data.model.ScheduleDataState.ACTIVE
        val stale = com.example.ukrainianlight.data.model.ScheduleDataState.STALE
        assertEquals(empty, state.resolve(null, null, null, now.timeInMillis))
        assertEquals(active, state.resolve(testProfile, schedule, null, now.timeInMillis))
        assertEquals(
            stale,
            state.resolve(testProfile, schedule, null, now.timeInMillis + 3 * 60 * 60_000L)
        )
        assertEquals(
            stale,
            state.resolve(testProfile, schedule.copy(updatedAtEpochMillis = 0L), null, now.timeInMillis)
        )
    }

    @Test
    fun toDialSnapshot_outageUntilEndOfDay_doesNotWrapToMorningOfSameDay() {
        // Утром 00:00..04:00 свет ЕСТЬ, а с 19:00 до 24:00 (слоты 38..47) — отключение до конца дня.
        val todaySlots = List(48) { slot ->
            if (slot >= 38) PowerState.OFF else PowerState.ON
        }
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 21)
            set(Calendar.MINUTE, 15)
            set(Calendar.SECOND, 0)
        }
        val todaySchedule = com.example.ukrainianlight.data.model.DailyOutageSchedule(
            profileId = testProfile.id,
            dateIso = "2026-12-25",
            halfHourSlots = todaySlots,
            updatedAtEpochMillis = cal.timeInMillis,
            sourceLevel = DataSourceLevel.API_PRIMARY
        )

        // 1) Без графика на завтра: не должен зацикливаться на 00:00 утреннего слота этого же дня
        val snapWithoutTomorrow = todaySchedule.toDialSnapshot(cal, nextDaySchedule = null)
        assertEquals(PowerState.OFF, snapWithoutTomorrow.currentPowerState)
        assertEquals(null, snapWithoutTomorrow.nextTransitionTimeLabel)
        assertEquals(null, snapWithoutTomorrow.minutesUntilNextChange)
        assertEquals(false, snapWithoutTomorrow.isNextTransitionTomorrow)
        assertEquals(165, snapWithoutTomorrow.minutesUntilEndOfDay) // с 21:15 до 24:00 = 2ч 45м

        // 2) С предзагруженным графиком на завтра (отключение продолжается до 02:30 завтрашнего дня, слоты 0..4 OFF, с 5 ON)
        val tomorrowSchedule = com.example.ukrainianlight.data.model.DailyOutageSchedule(
            profileId = testProfile.id,
            dateIso = "2026-12-26",
            halfHourSlots = List(48) { slot -> if (slot < 5) PowerState.OFF else PowerState.ON },
            updatedAtEpochMillis = cal.timeInMillis,
            sourceLevel = DataSourceLevel.API_PRIMARY
        )
        val snapWithTomorrow = todaySchedule.toDialSnapshot(cal, nextDaySchedule = tomorrowSchedule)
        assertEquals("02:30", snapWithTomorrow.nextTransitionTimeLabel)
        assertEquals(true, snapWithTomorrow.isNextTransitionTomorrow)
        assertEquals(165 + 150, snapWithTomorrow.minutesUntilNextChange) // 2ч 45м сегодня + 2ч 30м завтра
    }
}

