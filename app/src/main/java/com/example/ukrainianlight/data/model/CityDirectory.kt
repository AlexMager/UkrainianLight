package com.example.ukrainianlight.data.model

/**
 * Региональные операторы группы ДТЭК (у каждого региона собственный сайт и сетка очередей).
 */
enum class DtekRegion(
    val title: String,
    val shortBadge: String,
    val officialUrl: String,
    val apiEndpoint: String
) {
    DNIPRO(
        title = "Днепропетровская обл. (ДТЭК ДЭМ)",
        shortBadge = "ДТЭК ДЭМ",
        officialUrl = "https://www.dtek-dnem.com.ua/ua/shutdowns",
        apiEndpoint = "https://www.dtek-dnem.com.ua/ua/ajax"
    ),
    KYIV_CITY(
        title = "г. Киев (ДТЭК КЭМ)",
        shortBadge = "ДТЭК КЭМ",
        officialUrl = "https://www.dtek-kem.com.ua/ua/shutdowns",
        apiEndpoint = "https://www.dtek-kem.com.ua/ua/ajax"
    ),
    KYIV_REGION(
        title = "Киевская обл. (ДТЭК КРЭМ)",
        shortBadge = "ДТЭК КРЭМ",
        officialUrl = "https://www.dtek-krem.com.ua/ua/shutdowns",
        apiEndpoint = "https://www.dtek-krem.com.ua/ua/ajax"
    ),
    ODESA(
        title = "Одесская обл. (ДТЭК ОЭМ)",
        shortBadge = "ДТЭК ОЭМ",
        officialUrl = "https://www.dtek-oem.com.ua/ua/shutdowns",
        apiEndpoint = "https://www.dtek-oem.com.ua/ua/ajax"
    ),
    DONETSK(
        title = "Донецкая обл. (ДТЭК ДЭМ)",
        shortBadge = "ДТЭК ДЭМ",
        officialUrl = "https://www.dtek-dem.com.ua/ua/shutdowns",
        apiEndpoint = "https://www.dtek-dem.com.ua/ua/ajax"
    )
}

/**
 * Запись общего справочника облэнерго Украины по областям.
 */
data class OblastOblenergoEntry(
    val oblastName: String,
    val oblastNameUk: String,
    val providers: List<PowerProvider>,
    val dtekRegion: DtekRegion? = null,
    val searchKeywords: List<String> = emptyList()
)

/**
 * Элемент справочника городов Украины с привязкой к области и региональным операторам (облэнерго).
 */
data class CityOption(
    val displayName: String,
    val nameUk: String,
    val oblastName: String,
    val providers: List<PowerProvider>,
    val dtekRegion: DtekRegion? = null,
    val searchAliases: List<String> = emptyList()
) {
    val regionLabel: String
        get() {
            val operatorsLabel = providers.joinToString(" / ") { provider ->
                if (provider == PowerProvider.DTEK && dtekRegion != null) {
                    dtekRegion.shortBadge
                } else {
                    provider.shortLabel
                }
            }
            return "$oblastName • $operatorsLabel"
        }

    val cekSupported: Boolean
        get() = PowerProvider.CEK in providers

    fun matchesQuery(query: String): Boolean {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return true
        return displayName.lowercase().contains(q) ||
            nameUk.lowercase().contains(q) ||
            oblastName.lowercase().contains(q) ||
            regionLabel.lowercase().contains(q) ||
            providers.any {
                it.shortLabel.lowercase().contains(q) ||
                    it.displayName.lowercase().contains(q)
            } ||
            searchAliases.any { it.lowercase().contains(q) }
    }
}

/**
 * Общий справочник облэнерго Украины по всем областям и основным городам.
 */
object CityDirectory {

    /** Полный реестр операторов распределения (облэнерго) по всем областям Украины + г. Киев. */
    val oblastDirectory: List<OblastOblenergoEntry> = listOf(
        OblastOblenergoEntry(
            oblastName = "г. Киев",
            oblastNameUk = "м. Київ",
            providers = listOf(PowerProvider.DTEK),
            dtekRegion = DtekRegion.KYIV_CITY,
            searchKeywords = listOf("киев", "київ", "kyiv", "kiev", "дтэк кэм")
        ),
        OblastOblenergoEntry(
            oblastName = "Киевская обл.",
            oblastNameUk = "Київська обл.",
            providers = listOf(PowerProvider.DTEK),
            dtekRegion = DtekRegion.KYIV_REGION,
            searchKeywords = listOf("киевская", "київська", "дтэк крэм")
        ),
        OblastOblenergoEntry(
            oblastName = "Днепропетровская обл.",
            oblastNameUk = "Дніпропетровська обл.",
            providers = listOf(PowerProvider.DTEK, PowerProvider.CEK),
            dtekRegion = DtekRegion.DNIPRO,
            searchKeywords = listOf("днепропетровская", "дніпропетровська", "цэк", "цек")
        ),
        OblastOblenergoEntry(
            oblastName = "Одесская обл.",
            oblastNameUk = "Одеська обл.",
            providers = listOf(PowerProvider.DTEK),
            dtekRegion = DtekRegion.ODESA,
            searchKeywords = listOf("одесская", "одеська", "дтэк оэм")
        ),
        OblastOblenergoEntry(
            oblastName = "Донецкая обл.",
            oblastNameUk = "Донецька обл.",
            providers = listOf(PowerProvider.DTEK),
            dtekRegion = DtekRegion.DONETSK,
            searchKeywords = listOf("донецкая", "донецька")
        ),
        OblastOblenergoEntry(
            oblastName = "Винницкая обл.",
            oblastNameUk = "Вінницька обл.",
            providers = listOf(PowerProvider.VINNYTSIA_OE),
            searchKeywords = listOf("винницкая", "вінницька", "винницаоблэнерго", "вінницяобленерго")
        ),
        OblastOblenergoEntry(
            oblastName = "Волынская обл.",
            oblastNameUk = "Волинська обл.",
            providers = listOf(PowerProvider.VOLYN_OE),
            searchKeywords = listOf("волынская", "волинська", "волыньоблэнерго", "волиньобленерго")
        ),
        OblastOblenergoEntry(
            oblastName = "Житомирская обл.",
            oblastNameUk = "Житомирська обл.",
            providers = listOf(PowerProvider.ZHYTOMYR_OE),
            searchKeywords = listOf("житомирская", "житомирська", "житомироблэнерго", "житомиробленерго")
        ),
        OblastOblenergoEntry(
            oblastName = "Закарпатская обл.",
            oblastNameUk = "Закарпатська обл.",
            providers = listOf(PowerProvider.ZAKARPATTIA_OE),
            searchKeywords = listOf("закарпатская", "закарпатська", "закарпатьеоблэнерго", "закарпаттяобленерго")
        ),
        OblastOblenergoEntry(
            oblastName = "Запорожская обл.",
            oblastNameUk = "Запорізька обл.",
            providers = listOf(PowerProvider.ZAPORIZHZHIA_OE),
            searchKeywords = listOf("запорожская", "запорізька", "запорожьеоблэнерго", "запоріжжяобленерго")
        ),
        OblastOblenergoEntry(
            oblastName = "Ивано-Франковская обл.",
            oblastNameUk = "Івано-Франківська обл.",
            providers = listOf(PowerProvider.PRYKARPATTIA_OE),
            searchKeywords = listOf("ивано-франковская", "івано-франківська", "прикарпатьеоблэнерго", "прикарпаттяобленерго")
        ),
        OblastOblenergoEntry(
            oblastName = "Кировоградская обл.",
            oblastNameUk = "Кіровоградська обл.",
            providers = listOf(PowerProvider.KIROVOHRAD_OE),
            searchKeywords = listOf("кировоградская", "кіровоградська", "кировоградоблэнерго", "кіровоградобленерго")
        ),
        OblastOblenergoEntry(
            oblastName = "Луганская обл.",
            oblastNameUk = "Луганська обл.",
            providers = listOf(PowerProvider.LUHANSK_OE),
            searchKeywords = listOf("луганская", "луганська", "лэо", "лео")
        ),
        OblastOblenergoEntry(
            oblastName = "Львовская обл.",
            oblastNameUk = "Львівська обл.",
            providers = listOf(PowerProvider.LVIV_OE),
            searchKeywords = listOf("львовская", "львівська", "львовоблэнерго", "львівобленерго")
        ),
        OblastOblenergoEntry(
            oblastName = "Николаевская обл.",
            oblastNameUk = "Миколаївська обл.",
            providers = listOf(PowerProvider.MYKOLAIV_OE),
            searchKeywords = listOf("николаевская", "миколаївська", "николаевоблэнерго", "миколаївобленерго")
        ),
        OblastOblenergoEntry(
            oblastName = "Полтавская обл.",
            oblastNameUk = "Полтавська обл.",
            providers = listOf(PowerProvider.POLTAVA_OE),
            searchKeywords = listOf("полтавская", "полтавська", "полтаваоблэнерго", "полтаваобленерго")
        ),
        OblastOblenergoEntry(
            oblastName = "Ровненская обл.",
            oblastNameUk = "Рівненська обл.",
            providers = listOf(PowerProvider.RIVNE_OE),
            searchKeywords = listOf("ровненская", "рівненська", "ровнооблэнерго", "рівнеобленерго")
        ),
        OblastOblenergoEntry(
            oblastName = "Сумская обл.",
            oblastNameUk = "Сумська обл.",
            providers = listOf(PowerProvider.SUMY_OE),
            searchKeywords = listOf("сумская", "сумська", "сумыоблэнерго", "сумиобленерго")
        ),
        OblastOblenergoEntry(
            oblastName = "Тернопольская обл.",
            oblastNameUk = "Тернопільська обл.",
            providers = listOf(PowerProvider.TERNOPIL_OE),
            searchKeywords = listOf("тернопольская", "тернопільська", "тернопольоблэнерго", "тернопільобленерго")
        ),
        OblastOblenergoEntry(
            oblastName = "Харьковская обл.",
            oblastNameUk = "Харківська обл.",
            providers = listOf(PowerProvider.KHARKIV_OE),
            searchKeywords = listOf("харьковская", "харківська", "харьковоблэнерго", "харківобленерго")
        ),
        OblastOblenergoEntry(
            oblastName = "Херсонская обл.",
            oblastNameUk = "Херсонська обл.",
            providers = listOf(PowerProvider.KHERSON_OE),
            searchKeywords = listOf("херсонская", "херсонська", "херсоноблэнерго", "херсонобленерго")
        ),
        OblastOblenergoEntry(
            oblastName = "Хмельницкая обл.",
            oblastNameUk = "Хмельницька обл.",
            providers = listOf(PowerProvider.KHMELNYTSKYI_OE),
            searchKeywords = listOf("хмельницкая", "хмельницька", "хмельницкоблэнерго", "хмельницькобленерго")
        ),
        OblastOblenergoEntry(
            oblastName = "Черкасская обл.",
            oblastNameUk = "Черкаська обл.",
            providers = listOf(PowerProvider.CHERKASY_OE),
            searchKeywords = listOf("черкасская", "черкаська", "черкассыоблэнерго", "черкасиобленерго")
        ),
        OblastOblenergoEntry(
            oblastName = "Черновицкая обл.",
            oblastNameUk = "Чернівецька обл.",
            providers = listOf(PowerProvider.CHERNIVTSI_OE),
            searchKeywords = listOf("черновицкая", "чернівецька", "черновцыоблэнерго", "чернівціобленерго")
        ),
        OblastOblenergoEntry(
            oblastName = "Черниговская обл.",
            oblastNameUk = "Чернігівська обл.",
            providers = listOf(PowerProvider.CHERNIHIV_OE),
            searchKeywords = listOf("черниговская", "чернігівська", "черниговоблэнерго", "чернігівобленерго")
        )
    )

    private val dtekAndCek = listOf(PowerProvider.DTEK, PowerProvider.CEK)
    private val dtekOnly = listOf(PowerProvider.DTEK)

    val cities: List<CityOption> = listOf(
        // === Днепропетровская область (ДТЭК ДЭМ + ЦЭК) ===
        CityOption("Днепр", "Дніпро", "Днепропетровская обл.", dtekAndCek, DtekRegion.DNIPRO, listOf("днепропетровск", "dnipro")),
        CityOption("Кривой Рог", "Кривий Ріг", "Днепропетровская обл.", dtekAndCek, DtekRegion.DNIPRO, listOf("kryvyi rih")),
        CityOption("Каменское", "Кам'янське", "Днепропетровская обл.", dtekAndCek, DtekRegion.DNIPRO, listOf("днепродзержинск", "камянське")),
        CityOption("Павлоград", "Павлоград", "Днепропетровская обл.", dtekAndCek, DtekRegion.DNIPRO),
        CityOption("Никополь", "Нікополь", "Днепропетровская обл.", dtekOnly, DtekRegion.DNIPRO),
        CityOption("Самар (Новомосковск)", "Самар", "Днепропетровская обл.", dtekAndCek, DtekRegion.DNIPRO, listOf("новомосковск", "новомосковськ")),
        CityOption("Жёлтые Воды", "Жовті Води", "Днепропетровская обл.", dtekAndCek, DtekRegion.DNIPRO, listOf("желтые воды", "жовти води")),
        CityOption("Вольногорск", "Вільногірськ", "Днепропетровская обл.", dtekAndCek, DtekRegion.DNIPRO),
        CityOption("Марганец", "Марганець", "Днепропетровская обл.", dtekOnly, DtekRegion.DNIPRO),
        CityOption("Покров", "Покров", "Днепропетровская обл.", dtekOnly, DtekRegion.DNIPRO, listOf("орджоникидзе")),
        CityOption("Синельниково", "Синельникове", "Днепропетровская обл.", dtekAndCek, DtekRegion.DNIPRO),
        CityOption("Подгородное", "Підгородне", "Днепропетровская обл.", dtekAndCek, DtekRegion.DNIPRO),
        CityOption("Верхнеднепровск", "Верхньодніпровськ", "Днепропетровская обл.", dtekAndCek, DtekRegion.DNIPRO),
        CityOption("Апостолово", "Апостолове", "Днепропетровская обл.", dtekAndCek, DtekRegion.DNIPRO),
        CityOption("Зеленодольск", "Зеленодольськ", "Днепропетровская обл.", dtekAndCek, DtekRegion.DNIPRO),
        CityOption("Пятихатки", "П'ятихатки", "Днепропетровская обл.", dtekAndCek, DtekRegion.DNIPRO),
        CityOption("Терновка", "Тернівка", "Днепропетровская обл.", dtekOnly, DtekRegion.DNIPRO),
        CityOption("Шахтёрское (Першотравенск)", "Шахтарське", "Днепропетровская обл.", dtekOnly, DtekRegion.DNIPRO, listOf("першотравенск", "шахтерское")),
        CityOption("Гвардейское / Заречное", "Гвардійське", "Днепропетровская обл.", listOf(PowerProvider.CEK, PowerProvider.DTEK), DtekRegion.DNIPRO),

        // === г. Киев и Киевская область (ДТЭК КЭМ / ДТЭК КРЭМ) ===
        CityOption("Киев", "Київ", "г. Киев", dtekOnly, DtekRegion.KYIV_CITY, listOf("kyiv", "kiev")),
        CityOption("Белая Церковь", "Біла Церква", "Киевская обл.", dtekOnly, DtekRegion.KYIV_REGION),
        CityOption("Бровары", "Бровари", "Киевская обл.", dtekOnly, DtekRegion.KYIV_REGION),
        CityOption("Борисполь", "Бориспіль", "Киевская обл.", dtekOnly, DtekRegion.KYIV_REGION),
        CityOption("Ирпень", "Ірпінь", "Киевская обл.", dtekOnly, DtekRegion.KYIV_REGION),
        CityOption("Буча", "Буча", "Киевская обл.", dtekOnly, DtekRegion.KYIV_REGION),
        CityOption("Фастов", "Фастів", "Киевская обл.", dtekOnly, DtekRegion.KYIV_REGION),
        CityOption("Вышгород", "Вишгород", "Киевская обл.", dtekOnly, DtekRegion.KYIV_REGION),
        CityOption("Обухов", "Обухів", "Киевская обл.", dtekOnly, DtekRegion.KYIV_REGION),

        // === Одесская область (ДТЭК ОЭМ) ===
        CityOption("Одесса", "Одеса", "Одесская обл.", dtekOnly, DtekRegion.ODESA, listOf("odesa", "odessa")),
        CityOption("Черноморск", "Чорноморськ", "Одесская обл.", dtekOnly, DtekRegion.ODESA, listOf("ильичевск")),
        CityOption("Измаил", "Ізмаїл", "Одесская обл.", dtekOnly, DtekRegion.ODESA),
        CityOption("Белгород-Днестровский", "Білгород-Дністровський", "Одесская обл.", dtekOnly, DtekRegion.ODESA),
        CityOption("Подольск", "Подільськ", "Одесская обл.", dtekOnly, DtekRegion.ODESA, listOf("котовск")),

        // === Донецкая область (ДТЭК ДЭМ) ===
        CityOption("Краматорск", "Краматорськ", "Донецкая обл.", dtekOnly, DtekRegion.DONETSK),
        CityOption("Славянск", "Слов'янськ", "Донецкая обл.", dtekOnly, DtekRegion.DONETSK, listOf("словянськ")),
        CityOption("Дружковка", "Дружківка", "Донецкая обл.", dtekOnly, DtekRegion.DONETSK),
        CityOption("Доброполье", "Добропілля", "Донецкая обл.", dtekOnly, DtekRegion.DONETSK),

        // === Винницкая область (Винницаоблэнерго) ===
        CityOption("Винница", "Вінниця", "Винницкая обл.", listOf(PowerProvider.VINNYTSIA_OE), searchAliases = listOf("vinnytsia")),
        CityOption("Жмеринка", "Жмеринка", "Винницкая обл.", listOf(PowerProvider.VINNYTSIA_OE)),
        CityOption("Могилёв-Подольский", "Могилів-Подільський", "Винницкая обл.", listOf(PowerProvider.VINNYTSIA_OE), searchAliases = listOf("могилев-подольский")),
        CityOption("Хмельник", "Хмільник", "Винницкая обл.", listOf(PowerProvider.VINNYTSIA_OE)),

        // === Волынская область (Волыньоблэнерго) ===
        CityOption("Луцк", "Луцьк", "Волынская обл.", listOf(PowerProvider.VOLYN_OE), searchAliases = listOf("lutsk")),
        CityOption("Ковель", "Ковель", "Волынская обл.", listOf(PowerProvider.VOLYN_OE)),
        CityOption("Нововолынск", "Нововолинськ", "Волынская обл.", listOf(PowerProvider.VOLYN_OE)),
        CityOption("Владимир", "Володимир", "Волынская обл.", listOf(PowerProvider.VOLYN_OE), searchAliases = listOf("владимир-волынский")),

        // === Житомирская область (Житомироблэнерго) ===
        CityOption("Житомир", "Житомир", "Житомирская обл.", listOf(PowerProvider.ZHYTOMYR_OE), searchAliases = listOf("zhytomyr")),
        CityOption("Бердичев", "Бердичів", "Житомирская обл.", listOf(PowerProvider.ZHYTOMYR_OE)),
        CityOption("Коростень", "Коростень", "Житомирская обл.", listOf(PowerProvider.ZHYTOMYR_OE)),
        CityOption("Звягель", "Звягель", "Житомирская обл.", listOf(PowerProvider.ZHYTOMYR_OE), searchAliases = listOf("новоград-волынский")),

        // === Закарпатская область (Закарпатьеоблэнерго) ===
        CityOption("Ужгород", "Ужгород", "Закарпатская обл.", listOf(PowerProvider.ZAKARPATTIA_OE), searchAliases = listOf("uzhhorod")),
        CityOption("Мукачево", "Мукачево", "Закарпатская обл.", listOf(PowerProvider.ZAKARPATTIA_OE)),
        CityOption("Хуст", "Хуст", "Закарпатская обл.", listOf(PowerProvider.ZAKARPATTIA_OE)),
        CityOption("Берегово", "Берегове", "Закарпатская обл.", listOf(PowerProvider.ZAKARPATTIA_OE)),

        // === Запорожская область (Запорожьеоблэнерго) ===
        CityOption("Запорожье", "Запоріжжя", "Запорожская обл.", listOf(PowerProvider.ZAPORIZHZHIA_OE), searchAliases = listOf("zaporizhzhia")),
        CityOption("Вольнянск", "Вільнянськ", "Запорожская обл.", listOf(PowerProvider.ZAPORIZHZHIA_OE)),

        // === Ивано-Франковская область (Прикарпатьеоблэнерго) ===
        CityOption("Ивано-Франковск", "Івано-Франківськ", "Ивано-Франковская обл.", listOf(PowerProvider.PRYKARPATTIA_OE), searchAliases = listOf("франковск", "ivano-frankivsk")),
        CityOption("Калуш", "Калуш", "Ивано-Франковская обл.", listOf(PowerProvider.PRYKARPATTIA_OE)),
        CityOption("Коломыя", "Коломия", "Ивано-Франковская обл.", listOf(PowerProvider.PRYKARPATTIA_OE)),
        CityOption("Яремче", "Яремче", "Ивано-Франковская обл.", listOf(PowerProvider.PRYKARPATTIA_OE)),

        // === Кировоградская область (Кировоградоблэнерго) ===
        CityOption("Кропивницкий", "Кропивницький", "Кировоградская обл.", listOf(PowerProvider.KIROVOHRAD_OE), searchAliases = listOf("кировоград", "kropyvnytskyi")),
        CityOption("Александрия", "Олександрія", "Кировоградская обл.", listOf(PowerProvider.KIROVOHRAD_OE)),
        CityOption("Светловодск", "Світловодськ", "Кировоградская обл.", listOf(PowerProvider.KIROVOHRAD_OE)),

        // === Львовская область (Львовоблэнерго) ===
        CityOption("Львов", "Львів", "Львовская обл.", listOf(PowerProvider.LVIV_OE), searchAliases = listOf("lviv")),
        CityOption("Дрогобыч", "Дрогобич", "Львовская обл.", listOf(PowerProvider.LVIV_OE)),
        CityOption("Шептицкий (Червоноград)", "Шептицький", "Львовская обл.", listOf(PowerProvider.LVIV_OE), searchAliases = listOf("червоноград")),
        CityOption("Стрый", "Стрий", "Львовская обл.", listOf(PowerProvider.LVIV_OE)),
        CityOption("Трускавец", "Трускавець", "Львовская обл.", listOf(PowerProvider.LVIV_OE)),
        CityOption("Самбор", "Самбір", "Львовская обл.", listOf(PowerProvider.LVIV_OE)),

        // === Николаевская область (Николаевоблэнерго) ===
        CityOption("Николаев", "Миколаїв", "Николаевская обл.", listOf(PowerProvider.MYKOLAIV_OE), searchAliases = listOf("mykolaiv")),
        CityOption("Первомайск", "Первомайськ", "Николаевская обл.", listOf(PowerProvider.MYKOLAIV_OE)),
        CityOption("Пивденноукраинск (Южноукраинск)", "Південноукраїнськ", "Николаевская обл.", listOf(PowerProvider.MYKOLAIV_OE), searchAliases = listOf("южноукраинск")),
        CityOption("Вознесенск", "Вознесенськ", "Николаевская обл.", listOf(PowerProvider.MYKOLAIV_OE)),

        // === Полтавская область (Полтаваоблэнерго) ===
        CityOption("Полтава", "Полтава", "Полтавская обл.", listOf(PowerProvider.POLTAVA_OE), searchAliases = listOf("poltava")),
        CityOption("Кременчуг", "Кременчук", "Полтавская обл.", listOf(PowerProvider.POLTAVA_OE)),
        CityOption("Горишние Плавни", "Горішні Плавні", "Полтавская обл.", listOf(PowerProvider.POLTAVA_OE), searchAliases = listOf("комсомольск")),
        CityOption("Лубны", "Лубни", "Полтавская обл.", listOf(PowerProvider.POLTAVA_OE)),
        CityOption("Миргород", "Миргород", "Полтавская обл.", listOf(PowerProvider.POLTAVA_OE)),

        // === Ровненская область (Ровнооблэнерго) ===
        CityOption("Ровно", "Рівне", "Ровненская обл.", listOf(PowerProvider.RIVNE_OE), searchAliases = listOf("rivne")),
        CityOption("Вараш", "Вараш", "Ровненская обл.", listOf(PowerProvider.RIVNE_OE), searchAliases = listOf("кузнецовск")),
        CityOption("Дубно", "Дубно", "Ровненская обл.", listOf(PowerProvider.RIVNE_OE)),
        CityOption("Костополь", "Костопіль", "Ровненская обл.", listOf(PowerProvider.RIVNE_OE)),

        // === Сумская область (Сумыоблэнерго) ===
        CityOption("Сумы", "Суми", "Сумская обл.", listOf(PowerProvider.SUMY_OE), searchAliases = listOf("sumy")),
        CityOption("Конотоп", "Конотоп", "Сумская обл.", listOf(PowerProvider.SUMY_OE)),
        CityOption("Шостка", "Шостка", "Сумская обл.", listOf(PowerProvider.SUMY_OE)),
        CityOption("Ахтырка", "Охтирка", "Сумская обл.", listOf(PowerProvider.SUMY_OE)),
        CityOption("Ромны", "Ромни", "Сумская обл.", listOf(PowerProvider.SUMY_OE)),

        // === Тернопольская область (Тернопольоблэнерго) ===
        CityOption("Тернополь", "Тернопіль", "Тернопольская обл.", listOf(PowerProvider.TERNOPIL_OE), searchAliases = listOf("ternopil")),
        CityOption("Чортков", "Чортків", "Тернопольская обл.", listOf(PowerProvider.TERNOPIL_OE)),
        CityOption("Кременец", "Кременець", "Тернопольская обл.", listOf(PowerProvider.TERNOPIL_OE)),

        // === Харьковская область (Харьковоблэнерго) ===
        CityOption("Харьков", "Харків", "Харьковская обл.", listOf(PowerProvider.KHARKIV_OE), searchAliases = listOf("kharkiv")),
        CityOption("Лозовая", "Лозова", "Харьковская обл.", listOf(PowerProvider.KHARKIV_OE)),
        CityOption("Изюм", "Ізюм", "Харьковская обл.", listOf(PowerProvider.KHARKIV_OE)),
        CityOption("Чугуев", "Чугуїв", "Харьковская обл.", listOf(PowerProvider.KHARKIV_OE)),
        CityOption("Златополь (Первомайский)", "Златопіль", "Харьковская обл.", listOf(PowerProvider.KHARKIV_OE), searchAliases = listOf("первомайский")),

        // === Херсонская область (Херсоноблэнерго) ===
        CityOption("Херсон", "Херсон", "Херсонская обл.", listOf(PowerProvider.KHERSON_OE), searchAliases = listOf("kherson")),

        // === Хмельницкая область (Хмельницкоблэнерго) ===
        CityOption("Хмельницкий", "Хмельницький", "Хмельницкая обл.", listOf(PowerProvider.KHMELNYTSKYI_OE), searchAliases = listOf("khmelnytskyi")),
        CityOption("Каменец-Подольский", "Кам'янець-Подільський", "Хмельницкая обл.", listOf(PowerProvider.KHMELNYTSKYI_OE), searchAliases = listOf("камянець-подільський")),
        CityOption("Шепетовка", "Шепетівка", "Хмельницкая обл.", listOf(PowerProvider.KHMELNYTSKYI_OE)),
        CityOption("Староконстантинов", "Старокостянтинів", "Хмельницкая обл.", listOf(PowerProvider.KHMELNYTSKYI_OE)),

        // === Черкасская область (Черкассыоблэнерго) ===
        CityOption("Черкассы", "Черкаси", "Черкасская обл.", listOf(PowerProvider.CHERKASY_OE), searchAliases = listOf("cherkasy")),
        CityOption("Умань", "Умань", "Черкасская обл.", listOf(PowerProvider.CHERKASY_OE)),
        CityOption("Смела", "Сміла", "Черкасская обл.", listOf(PowerProvider.CHERKASY_OE)),
        CityOption("Золотоноша", "Золотоноша", "Черкасская обл.", listOf(PowerProvider.CHERKASY_OE)),

        // === Черновицкая область (Черновцыоблэнерго) ===
        CityOption("Черновцы", "Чернівці", "Черновицкая обл.", listOf(PowerProvider.CHERNIVTSI_OE), searchAliases = listOf("chernivtsi")),
        CityOption("Сторожинец", "Сторожинець", "Черновицкая обл.", listOf(PowerProvider.CHERNIVTSI_OE)),

        // === Черниговская область (Черниговоблэнерго) ===
        CityOption("Чернигов", "Чернігів", "Черниговская обл.", listOf(PowerProvider.CHERNIHIV_OE), searchAliases = listOf("chernihiv")),
        CityOption("Нежин", "Ніжин", "Черниговская обл.", listOf(PowerProvider.CHERNIHIV_OE)),
        CityOption("Прилуки", "Прилуки", "Черниговская обл.", listOf(PowerProvider.CHERNIHIV_OE))
    )

    fun filterCities(query: String): List<CityOption> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return cities
        return cities.filter { it.matchesQuery(trimmed) }
    }

    fun resolveExactCity(cityName: String): CityOption? {
        val clean = cityName.trim().lowercase()
        if (clean.isEmpty()) return null
        return cities.firstOrNull { option ->
            option.displayName.lowercase() == clean ||
                option.nameUk.lowercase() == clean ||
                option.searchAliases.any { it.lowercase() == clean }
        }
    }

    fun resolveCity(cityName: String): CityOption? {
        val clean = cityName.trim().lowercase()
        if (clean.isEmpty()) return null
        resolveExactCity(clean)?.let { return it }
        if (clean.length < 3) return null
        return cities.firstOrNull { option ->
            option.displayName.lowercase().startsWith(clean) ||
                option.nameUk.lowercase().startsWith(clean)
        }
    }

    /** Определяет запись областного справочника по упоминанию области или названия облэнерго в строке. */
    fun resolveOblastByText(text: String): OblastOblenergoEntry? {
        val clean = text.trim().lowercase()
        if (clean.length < 3) return null
        return oblastDirectory.firstOrNull { entry ->
            clean.contains(entry.oblastName.lowercase().removeSuffix(" обл.")) ||
                clean.contains(entry.oblastNameUk.lowercase().removeSuffix(" обл.")) ||
                entry.searchKeywords.any { clean.contains(it.lowercase()) }
        }
    }

    /** Возвращает список облэнерго, обслуживающих указанный город или область. */
    fun providersForCity(cityName: String): List<PowerProvider> {
        resolveCity(cityName)?.let { return it.providers }
        resolveOblastByText(cityName)?.let { return it.providers }
        return emptyList()
    }

    fun officialUrlFor(provider: PowerProvider, cityName: String): String {
        if (provider != PowerProvider.DTEK) return provider.officialUrl
        val dtekRegion = resolveCity(cityName)?.dtekRegion
            ?: resolveOblastByText(cityName)?.dtekRegion
            ?: DtekRegion.DNIPRO
        return dtekRegion.officialUrl
    }

    fun apiEndpointFor(provider: PowerProvider, cityName: String): String {
        if (provider != PowerProvider.DTEK) return provider.apiEndpoint
        val dtekRegion = resolveCity(cityName)?.dtekRegion
            ?: resolveOblastByText(cityName)?.dtekRegion
            ?: DtekRegion.DNIPRO
        return dtekRegion.apiEndpoint
    }
}
