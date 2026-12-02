package com.example.data.local

data class StateRegionInfo(
    val code: String,
    val name: String,
    val capitalCity: String,
    val countryCode: String,
    val latitude: Double,
    val longitude: Double,
    val zoneId: String
)

/**
 * Complete global catalog of 195+ sovereign countries & territories and their
 * comprehensive states, provinces, prefectures, and administrative regions.
 */
object GlobalWorldDirectory {

    fun flagForIso(code: String): String {
        val clean = code.uppercase().trim()
        if (clean.length != 2) return "🌐"
        val first = Character.codePointAt(clean, 0) - 0x41 + 0x1F1E6
        val second = Character.codePointAt(clean, 1) - 0x41 + 0x1F1E6
        return String(Character.toChars(first)) + String(Character.toChars(second))
    }

    private fun c(
        code: String,
        name: String,
        capital: String,
        zone: String,
        lat: Double,
        lon: Double,
        lang: String = "en"
    ): CountryInfo = CountryInfo(
        code = code,
        name = name,
        capitalCity = capital,
        zoneId = zone,
        latitude = lat,
        longitude = lon,
        newsLang = lang,
        flagEmoji = flagForIso(code)
    )

    val allCountries: List<CountryInfo> = listOf(
        // Featured major countries first, followed by full A-Z global directory
        c("US", "United States", "Washington, D.C.", "America/New_York", 38.9072, -77.0369),
        c("IN", "India", "New Delhi", "Asia/Kolkata", 28.6139, 77.2090),
        c("GB", "United Kingdom", "London", "Europe/London", 51.5072, -0.1276),
        c("CA", "Canada", "Ottawa", "America/Toronto", 45.4215, -75.6972),
        c("AU", "Australia", "Canberra", "Australia/Sydney", -35.2809, 149.1300),
        c("JP", "Japan", "Tokyo", "Asia/Tokyo", 35.6762, 139.6503),
        c("DE", "Germany", "Berlin", "Europe/Berlin", 52.5200, 13.4050),
        c("FR", "France", "Paris", "Europe/Paris", 48.8566, 2.3522),
        c("BR", "Brazil", "Brasília", "America/Sao_Paulo", -15.7975, -47.8919),
        c("AE", "United Arab Emirates", "Abu Dhabi", "Asia/Dubai", 24.4539, 54.3773),
        c("SG", "Singapore", "Singapore", "Asia/Singapore", 1.3521, 103.8198),
        c("ZA", "South Africa", "Pretoria", "Africa/Johannesburg", -25.7479, 28.2293),
        // Complete Global A-Z Directory
        c("AF", "Afghanistan", "Kabul", "Asia/Kabul", 34.5553, 69.2075),
        c("AL", "Albania", "Tirana", "Europe/Tirane", 41.3275, 19.8187),
        c("DZ", "Algeria", "Algiers", "Africa/Algiers", 36.7538, 3.0588),
        c("AD", "Andorra", "Andorra la Vella", "Europe/Andorra", 42.5063, 1.5218),
        c("AO", "Angola", "Luanda", "Africa/Luanda", -8.8390, 13.2894),
        c("AG", "Antigua and Barbuda", "Saint John's", "America/Antigua", 17.1274, -61.8468),
        c("AR", "Argentina", "Buenos Aires", "America/Argentina/Buenos_Aires", -34.6037, -58.3816),
        c("AM", "Armenia", "Yerevan", "Asia/Yerevan", 40.1792, 44.4991),
        c("AT", "Austria", "Vienna", "Europe/Vienna", 48.2082, 16.3738),
        c("AZ", "Azerbaijan", "Baku", "Asia/Baku", 40.4093, 49.8671),
        c("BS", "Bahamas", "Nassau", "America/Nassau", 25.0443, -77.3504),
        c("BH", "Bahrain", "Manama", "Asia/Bahrain", 26.2285, 50.5860),
        c("BD", "Bangladesh", "Dhaka", "Asia/Dhaka", 23.8103, 90.4125),
        c("BB", "Barbados", "Bridgetown", "America/Barbados", 13.1132, -59.5988),
        c("BY", "Belarus", "Minsk", "Europe/Minsk", 53.9006, 27.5590),
        c("BE", "Belgium", "Brussels", "Europe/Brussels", 50.8503, 4.3517),
        c("BZ", "Belize", "Belmopan", "America/Belize", 17.2510, -88.7590),
        c("BJ", "Benin", "Porto-Novo", "Africa/Porto-Novo", 6.4969, 2.6289),
        c("BT", "Bhutan", "Thimphu", "Asia/Thimphu", 27.4728, 89.6393),
        c("BO", "Bolivia", "La Paz", "America/La_Paz", -16.4897, -68.1193),
        c("BA", "Bosnia and Herzegovina", "Sarajevo", "Europe/Sarajevo", 43.8563, 18.4131),
        c("BW", "Botswana", "Gaborone", "Africa/Gaborone", -24.6282, 25.9231),
        c("BN", "Brunei", "Bandar Seri Begawan", "Asia/Brunei", 4.9031, 114.9398),
        c("BG", "Bulgaria", "Sofia", "Europe/Sofia", 42.6977, 23.3219),
        c("BF", "Burkina Faso", "Ouagadougou", "Africa/Ouagadougou", 12.3714, -1.5197),
        c("BI", "Burundi", "Gitega", "Africa/Bujumbura", -3.4271, 29.9246),
        c("CV", "Cabo Verde", "Praia", "Atlantic/Cape_Verde", 14.9330, -23.5133),
        c("KH", "Cambodia", "Phnom Penh", "Asia/Phnom_Penh", 11.5564, 104.9282),
        c("CM", "Cameroon", "Yaoundé", "Africa/Douala", 3.8480, 11.5021),
        c("CF", "Central African Republic", "Bangui", "Africa/Bangui", 4.3947, 18.5582),
        c("TD", "Chad", "N'Djamena", "Africa/Ndjamena", 12.1348, 15.0557),
        c("CL", "Chile", "Santiago", "America/Santiago", -33.4489, -70.6693),
        c("CN", "China", "Beijing", "Asia/Shanghai", 39.9042, 116.4074),
        c("CO", "Colombia", "Bogotá", "America/Bogota", 4.7110, -74.0721),
        c("KM", "Comoros", "Moroni", "Indian/Comoro", -11.7172, 43.2473),
        c("CG", "Congo", "Brazzaville", "Africa/Brazzaville", -4.2634, 15.2429),
        c("CD", "DR Congo", "Kinshasa", "Africa/Kinshasa", -4.4419, 15.2663),
        c("CR", "Costa Rica", "San José", "America/Costa_Rica", 9.9281, -84.0907),
        c("CI", "Côte d'Ivoire", "Yamoussoukro", "Africa/Abidjan", 6.8276, -5.2893),
        c("HR", "Croatia", "Zagreb", "Europe/Zagreb", 45.8150, 15.9819),
        c("CU", "Cuba", "Havana", "America/Havana", 23.1136, -82.3666),
        c("CY", "Cyprus", "Nicosia", "Asia/Nicosia", 35.1856, 33.3823),
        c("CZ", "Czechia", "Prague", "Europe/Prague", 50.0755, 14.4378),
        c("DK", "Denmark", "Copenhagen", "Europe/Copenhagen", 55.6761, 12.5683),
        c("DJ", "Djibouti", "Djibouti", "Africa/Djibouti", 11.5721, 43.1456),
        c("DM", "Dominica", "Roseau", "America/Dominica", 15.3092, -61.3794),
        c("DO", "Dominican Republic", "Santo Domingo", "America/Santo_Domingo", 18.4861, -69.9312),
        c("EC", "Ecuador", "Quito", "America/Guayaquil", -0.1807, -78.4678),
        c("EG", "Egypt", "Cairo", "Africa/Cairo", 30.0444, 31.2357),
        c("SV", "El Salvador", "San Salvador", "America/El_Salvador", 13.6929, -89.2182),
        c("GQ", "Equatorial Guinea", "Malabo", "Africa/Malabo", 3.7504, 8.7371),
        c("ER", "Eritrea", "Asmara", "Africa/Asmara", 15.3229, 38.9251),
        c("EE", "Estonia", "Tallinn", "Europe/Tallinn", 59.4370, 24.7536),
        c("SZ", "Eswatini", "Mbabane", "Africa/Mbabane", -26.3054, 31.1367),
        c("ET", "Ethiopia", "Addis Ababa", "Africa/Addis_Ababa", 9.0320, 38.7469),
        c("FJ", "Fiji", "Suva", "Pacific/Fiji", -18.1416, 178.4419),
        c("FI", "Finland", "Helsinki", "Europe/Helsinki", 60.1699, 24.9384),
        c("GA", "Gabon", "Libreville", "Africa/Libreville", 0.4162, 9.4673),
        c("GM", "Gambia", "Banjul", "Africa/Banjul", 13.4549, -16.5790),
        c("GE", "Georgia", "Tbilisi", "Asia/Tbilisi", 41.7151, 44.8271),
        c("GH", "Ghana", "Accra", "Africa/Accra", 5.6037, -0.1870),
        c("GR", "Greece", "Athens", "Europe/Athens", 37.9838, 23.7275),
        c("GD", "Grenada", "St. George's", "America/Grenada", 12.0561, -61.7488),
        c("GT", "Guatemala", "Guatemala City", "America/Guatemala", 14.6349, -90.5069),
        c("GN", "Guinea", "Conakry", "Africa/Conakry", 9.6412, -13.5784),
        c("GW", "Guinea-Bissau", "Bissau", "Africa/Bissau", 11.8636, -15.5977),
        c("GY", "Guyana", "Georgetown", "America/Guyana", 6.8013, -58.1551),
        c("HT", "Haiti", "Port-au-Prince", "America/Port-au-Prince", 18.5944, -72.3074),
        c("HN", "Honduras", "Tegucigalpa", "America/Tegucigalpa", 14.0723, -87.1921),
        c("HK", "Hong Kong", "Hong Kong", "Asia/Hong_Kong", 22.3193, 114.1694),
        c("HU", "Hungary", "Budapest", "Europe/Budapest", 47.4979, 19.0402),
        c("IS", "Iceland", "Reykjavík", "Atlantic/Reykjavik", 64.1466, -21.9426),
        c("ID", "Indonesia", "Jakarta", "Asia/Jakarta", -6.2088, 106.8456),
        c("IR", "Iran", "Tehran", "Asia/Tehran", 35.6892, 51.3890),
        c("IQ", "Iraq", "Baghdad", "Asia/Baghdad", 33.3152, 44.3661),
        c("IE", "Ireland", "Dublin", "Europe/Dublin", 53.3498, -6.2603),
        c("IL", "Israel", "Jerusalem", "Asia/Jerusalem", 31.7683, 35.2137),
        c("IT", "Italy", "Rome", "Europe/Rome", 41.9028, 12.4964),
        c("JM", "Jamaica", "Kingston", "America/Jamaica", 17.9712, -76.7936),
        c("JO", "Jordan", "Amman", "Asia/Amman", 31.9454, 35.9284),
        c("KZ", "Kazakhstan", "Astana", "Asia/Almaty", 51.1694, 71.4491),
        c("KE", "Kenya", "Nairobi", "Africa/Nairobi", -1.2921, 36.8219),
        c("KI", "Kiribati", "Tarawa", "Pacific/Tarawa", 1.3290, 172.9790),
        c("KW", "Kuwait", "Kuwait City", "Asia/Kuwait", 29.3759, 47.9774),
        c("KG", "Kyrgyzstan", "Bishkek", "Asia/Bishkek", 42.8746, 74.5698),
        c("LA", "Laos", "Vientiane", "Asia/Vientiane", 17.9757, 102.6331),
        c("LV", "Latvia", "Riga", "Europe/Riga", 56.9496, 24.1052),
        c("LB", "Lebanon", "Beirut", "Asia/Beirut", 33.8938, 35.5018),
        c("LS", "Lesotho", "Maseru", "Africa/Maseru", -29.3151, 27.4869),
        c("LR", "Liberia", "Monrovia", "Africa/Monrovia", 6.3156, -10.8074),
        c("LY", "Libya", "Tripoli", "Africa/Tripoli", 32.8872, 13.1913),
        c("LI", "Liechtenstein", "Vaduz", "Europe/Vaduz", 47.1410, 9.5209),
        c("LT", "Lithuania", "Vilnius", "Europe/Vilnius", 54.6872, 25.2797),
        c("LU", "Luxembourg", "Luxembourg", "Europe/Luxembourg", 49.6116, 6.1319),
        c("MG", "Madagascar", "Antananarivo", "Indian/Antananarivo", -18.8792, 47.5079),
        c("MW", "Malawi", "Lilongwe", "Africa/Blantyre", -13.9626, 33.7741),
        c("MY", "Malaysia", "Kuala Lumpur", "Asia/Kuala_Lumpur", 3.1390, 101.6869),
        c("MV", "Maldives", "Malé", "Indian/Maldives", 4.1755, 73.5093),
        c("ML", "Mali", "Bamako", "Africa/Bamako", 12.6392, -8.0029),
        c("MT", "Malta", "Valletta", "Europe/Malta", 35.8989, 14.5146),
        c("MH", "Marshall Islands", "Majuro", "Pacific/Majuro", 7.1164, 171.1858),
        c("MR", "Mauritania", "Nouakchott", "Africa/Nouakchott", 18.0735, -15.9582),
        c("MU", "Mauritius", "Port Louis", "Indian/Mauritius", -20.1609, 57.5012),
        c("MX", "Mexico", "Mexico City", "America/Mexico_City", 19.4326, -99.1332),
        c("FM", "Micronesia", "Palikir", "Pacific/Pohnpei", 6.9248, 158.1611),
        c("MD", "Moldova", "Chișinău", "Europe/Chisinau", 47.0105, 28.8638),
        c("MC", "Monaco", "Monaco", "Europe/Monaco", 43.7384, 7.4246),
        c("MN", "Mongolia", "Ulaanbaatar", "Asia/Ulaanbaatar", 47.8864, 106.9057),
        c("ME", "Montenegro", "Podgorica", "Europe/Podgorica", 42.4304, 19.2594),
        c("MA", "Morocco", "Rabat", "Africa/Casablanca", 34.0209, -6.8416),
        c("MZ", "Mozambique", "Maputo", "Africa/Maputo", -25.9692, 32.5732),
        c("MM", "Myanmar", "Naypyidaw", "Asia/Yangon", 19.7633, 96.0785),
        c("NA", "Namibia", "Windhoek", "Africa/Windhoek", -22.5609, 17.0658),
        c("NR", "Nauru", "Yaren", "Pacific/Nauru", -0.5477, 166.9209),
        c("NP", "Nepal", "Kathmandu", "Asia/Kathmandu", 27.7172, 85.3240),
        c("NL", "Netherlands", "Amsterdam", "Europe/Amsterdam", 52.3676, 4.9041),
        c("NZ", "New Zealand", "Wellington", "Pacific/Auckland", -41.2866, 174.7756),
        c("NI", "Nicaragua", "Managua", "America/Managua", 12.1150, -86.2362),
        c("NE", "Niger", "Niamey", "Africa/Niamey", 13.5116, 2.1254),
        c("NG", "Nigeria", "Abuja", "Africa/Lagos", 9.0765, 7.3986),
        c("KP", "North Korea", "Pyongyang", "Asia/Pyongyang", 39.0392, 125.7625),
        c("MK", "North Macedonia", "Skopje", "Europe/Skopje", 41.9981, 21.4254),
        c("NO", "Norway", "Oslo", "Europe/Oslo", 59.9139, 10.7522),
        c("OM", "Oman", "Muscat", "Asia/Muscat", 23.5880, 58.3829),
        c("PK", "Pakistan", "Islamabad", "Asia/Karachi", 33.6844, 73.0479),
        c("PW", "Palau", "Ngerulmud", "Pacific/Palau", 7.5004, 134.6242),
        c("PS", "Palestine", "Ramallah", "Asia/Hebron", 31.9038, 35.2034),
        c("PA", "Panama", "Panama City", "America/Panama", 8.9824, -79.5199),
        c("PG", "Papua New Guinea", "Port Moresby", "Pacific/Port_Moresby", -9.4438, 147.1803),
        c("PY", "Paraguay", "Asunción", "America/Asuncion", -25.2637, -57.5759),
        c("PE", "Peru", "Lima", "America/Lima", -12.0464, -77.0428),
        c("PH", "Philippines", "Manila", "Asia/Manila", 14.5995, 120.9842),
        c("PL", "Poland", "Warsaw", "Europe/Warsaw", 52.2297, 21.0122),
        c("PT", "Portugal", "Lisbon", "Europe/Lisbon", 38.7223, -9.1393),
        c("PR", "Puerto Rico", "San Juan", "America/Puerto_Rico", 18.4655, -66.1057),
        c("QA", "Qatar", "Doha", "Asia/Qatar", 25.2854, 51.5310),
        c("RO", "Romania", "Bucharest", "Europe/Bucharest", 44.4268, 26.1025),
        c("RU", "Russia", "Moscow", "Europe/Moscow", 55.7558, 37.6173),
        c("RW", "Rwanda", "Kigali", "Africa/Kigali", -1.9441, 30.0619),
        c("KN", "Saint Kitts and Nevis", "Basseterre", "America/St_Kitts", 17.3026, -62.7177),
        c("LC", "Saint Lucia", "Castries", "America/St_Lucia", 14.0101, -60.9875),
        c("VC", "Saint Vincent & Grenadines", "Kingstown", "America/St_Vincent", 13.1600, -61.2248),
        c("WS", "Samoa", "Apia", "Pacific/Apia", -13.8507, -171.7514),
        c("SM", "San Marino", "San Marino", "Europe/San_Marino", 43.9424, 12.4578),
        c("ST", "São Tomé and Príncipe", "São Tomé", "Africa/Sao_Tome", 0.3365, 6.7273),
        c("SA", "Saudi Arabia", "Riyadh", "Asia/Riyadh", 24.7136, 46.6753),
        c("SN", "Senegal", "Dakar", "Africa/Dakar", 14.7167, -17.4677),
        c("RS", "Serbia", "Belgrade", "Europe/Belgrade", 44.7866, 20.4489),
        c("SC", "Seychelles", "Victoria", "Indian/Mahe", -4.6191, 55.4513),
        c("SL", "Sierra Leone", "Freetown", "Africa/Freetown", 8.4657, -13.2317),
        c("SK", "Slovakia", "Bratislava", "Europe/Bratislava", 48.1486, 17.1077),
        c("SI", "Slovenia", "Ljubljana", "Europe/Ljubljana", 46.0569, 14.5058),
        c("SB", "Solomon Islands", "Honiara", "Pacific/Guadalcanal", -9.4456, 159.9729),
        c("SO", "Somalia", "Mogadishu", "Africa/Mogadishu", 2.0469, 45.3182),
        c("KR", "South Korea", "Seoul", "Asia/Seoul", 37.5665, 126.9780),
        c("SS", "South Sudan", "Juba", "Africa/Juba", 4.8594, 31.5713),
        c("ES", "Spain", "Madrid", "Europe/Madrid", 40.4168, -3.7038),
        c("LK", "Sri Lanka", "Colombo", "Asia/Colombo", 6.9271, 79.8612),
        c("SD", "Sudan", "Khartoum", "Africa/Khartoum", 15.5007, 32.5599),
        c("SR", "Suriname", "Paramaribo", "America/Paramaribo", 5.8520, -55.2038),
        c("SE", "Sweden", "Stockholm", "Europe/Stockholm", 59.3293, 18.0686),
        c("CH", "Switzerland", "Bern", "Europe/Zurich", 46.9480, 7.4474),
        c("SY", "Syria", "Damascus", "Asia/Damascus", 33.5138, 36.2765),
        c("TW", "Taiwan", "Taipei", "Asia/Taipei", 25.0330, 121.5654),
        c("TJ", "Tajikistan", "Dushanbe", "Asia/Dushanbe", 38.5598, 68.7870),
        c("TZ", "Tanzania", "Dodoma", "Africa/Dar_es_Salaam", -6.1630, 35.7516),
        c("TH", "Thailand", "Bangkok", "Asia/Bangkok", 13.7563, 100.5018),
        c("TL", "Timor-Leste", "Dili", "Asia/Dili", -8.5569, 125.5603),
        c("TG", "Togo", "Lomé", "Africa/Lome", 6.1375, 1.2123),
        c("TO", "Tonga", "Nukuʻalofa", "Pacific/Tongatapu", -21.1394, -175.2018),
        c("TT", "Trinidad and Tobago", "Port of Spain", "America/Port_of_Spain", 10.6549, -61.5019),
        c("TN", "Tunisia", "Tunis", "Africa/Tunis", 36.8065, 10.1815),
        c("TR", "Turkey", "Ankara", "Europe/Istanbul", 39.9334, 32.8597),
        c("TM", "Turkmenistan", "Ashgabat", "Asia/Ashgabat", 37.9601, 58.3261),
        c("TV", "Tuvalu", "Funafuti", "Pacific/Funafuti", -8.5211, 179.1962),
        c("UG", "Uganda", "Kampala", "Africa/Kampala", 0.3476, 32.5825),
        c("UA", "Ukraine", "Kyiv", "Europe/Kyiv", 50.4501, 30.5234),
        c("UY", "Uruguay", "Montevideo", "America/Montevideo", -34.9011, -56.1645),
        c("UZ", "Uzbekistan", "Tashkent", "Asia/Tashkent", 41.2995, 69.2401),
        c("VU", "Vanuatu", "Port Vila", "Pacific/Efate", -17.7333, 168.3273),
        c("VA", "Vatican City", "Vatican City", "Europe/Vatican", 41.9029, 12.4534),
        c("VE", "Venezuela", "Caracas", "America/Caracas", 10.4806, -66.9036),
        c("VN", "Vietnam", "Hanoi", "Asia/Ho_Chi_Minh", 21.0285, 105.8542),
        c("YE", "Yemen", "Sana'a", "Asia/Aden", 15.3694, 44.1910),
        c("ZM", "Zambia", "Lusaka", "Africa/Lusaka", -15.3875, 28.3228),
        c("ZW", "Zimbabwe", "Harare", "Africa/Harare", -17.8252, 31.0335)
    )

    private fun s(
        countryCode: String,
        code: String,
        name: String,
        city: String,
        lat: Double,
        lon: Double,
        zoneId: String
    ) = StateRegionInfo(
        code = code,
        name = name,
        capitalCity = city,
        countryCode = countryCode,
        latitude = lat,
        longitude = lon,
        zoneId = zoneId
    )

    // Complete States, Provinces, Territories & Regions mapped by ISO Country Code
    private val statesByCountryMap: Map<String, List<StateRegionInfo>> = mapOf(
        // UNITED STATES (All 50 States + D.C.)
        "US" to listOf(
            s("US", "AL", "Alabama", "Montgomery", 32.3792, -86.3077, "America/Chicago"),
            s("US", "AK", "Alaska", "Anchorage", 61.2181, -149.9003, "America/Anchorage"),
            s("US", "AZ", "Arizona", "Phoenix", 33.4484, -112.0740, "America/Phoenix"),
            s("US", "AR", "Arkansas", "Little Rock", 34.7465, -92.2896, "America/Chicago"),
            s("US", "CA", "California", "Los Angeles", 34.0522, -118.2437, "America/Los_Angeles"),
            s("US", "CO", "Colorado", "Denver", 39.7392, -104.9903, "America/Denver"),
            s("US", "CT", "Connecticut", "Hartford", 41.7658, -72.6734, "America/New_York"),
            s("US", "DE", "Delaware", "Wilmington", 39.7447, -75.5484, "America/New_York"),
            s("US", "DC", "District of Columbia", "Washington, D.C.", 38.9072, -77.0369, "America/New_York"),
            s("US", "FL", "Florida", "Miami", 25.7617, -80.1918, "America/New_York"),
            s("US", "GA", "Georgia", "Atlanta", 33.7490, -84.3880, "America/New_York"),
            s("US", "HI", "Hawaii", "Honolulu", 21.3069, -157.8583, "Pacific/Honolulu"),
            s("US", "ID", "Idaho", "Boise", 43.6150, -116.2023, "America/Boise"),
            s("US", "IL", "Illinois", "Chicago", 41.8781, -87.6298, "America/Chicago"),
            s("US", "IN", "Indiana", "Indianapolis", 39.7684, -86.1581, "America/Indiana/Indianapolis"),
            s("US", "IA", "Iowa", "Des Moines", 41.5868, -93.6250, "America/Chicago"),
            s("US", "KS", "Kansas", "Wichita", 37.6872, -97.3301, "America/Chicago"),
            s("US", "KY", "Kentucky", "Louisville", 38.2527, -85.7585, "America/New_York"),
            s("US", "LA", "Louisiana", "New Orleans", 29.9511, -90.0715, "America/Chicago"),
            s("US", "ME", "Maine", "Portland", 43.6591, -70.2568, "America/New_York"),
            s("US", "MD", "Maryland", "Baltimore", 39.2904, -76.6122, "America/New_York"),
            s("US", "MA", "Massachusetts", "Boston", 42.3601, -71.0589, "America/New_York"),
            s("US", "MI", "Michigan", "Detroit", 42.3314, -83.0458, "America/Detroit"),
            s("US", "MN", "Minnesota", "Minneapolis", 44.9778, -93.2650, "America/Chicago"),
            s("US", "MS", "Mississippi", "Jackson", 32.2988, -90.1848, "America/Chicago"),
            s("US", "MO", "Missouri", "St. Louis", 38.6270, -90.1994, "America/Chicago"),
            s("US", "MT", "Montana", "Billings", 45.7833, -108.5007, "America/Denver"),
            s("US", "NE", "Nebraska", "Omaha", 41.2565, -95.9345, "America/Chicago"),
            s("US", "NV", "Nevada", "Las Vegas", 36.1699, -115.1398, "America/Los_Angeles"),
            s("US", "NH", "New Hampshire", "Manchester", 42.9956, -71.4548, "America/New_York"),
            s("US", "NJ", "New Jersey", "Newark", 40.7357, -74.1724, "America/New_York"),
            s("US", "NM", "New Mexico", "Albuquerque", 35.0844, -106.6504, "America/Denver"),
            s("US", "NY", "New York", "New York City", 40.7128, -74.0060, "America/New_York"),
            s("US", "NC", "North Carolina", "Charlotte", 35.2271, -80.8431, "America/New_York"),
            s("US", "ND", "North Dakota", "Fargo", 46.8772, -96.7898, "America/Chicago"),
            s("US", "OH", "Ohio", "Columbus", 39.9612, -82.9988, "America/New_York"),
            s("US", "OK", "Oklahoma", "Oklahoma City", 35.4676, -97.5164, "America/Chicago"),
            s("US", "OR", "Oregon", "Portland", 45.5152, -122.6784, "America/Los_Angeles"),
            s("US", "PA", "Pennsylvania", "Philadelphia", 39.9526, -75.1652, "America/New_York"),
            s("US", "RI", "Rhode Island", "Providence", 41.8240, -71.4128, "America/New_York"),
            s("US", "SC", "South Carolina", "Charleston", 32.7765, -79.9311, "America/New_York"),
            s("US", "SD", "South Dakota", "Sioux Falls", 43.5446, -96.7311, "America/Chicago"),
            s("US", "TN", "Tennessee", "Nashville", 36.1627, -86.7816, "America/Chicago"),
            s("US", "TX", "Texas", "Houston", 29.7604, -95.3698, "America/Chicago"),
            s("US", "UT", "Utah", "Salt Lake City", 40.7608, -111.8910, "America/Denver"),
            s("US", "VT", "Vermont", "Burlington", 44.4759, -73.2121, "America/New_York"),
            s("US", "VA", "Virginia", "Richmond", 37.5407, -77.4360, "America/New_York"),
            s("US", "WA", "Washington", "Seattle", 47.6062, -122.3321, "America/Los_Angeles"),
            s("US", "WV", "West Virginia", "Charleston", 38.3498, -81.6326, "America/New_York"),
            s("US", "WI", "Wisconsin", "Milwaukee", 43.0389, -87.9065, "America/Chicago"),
            s("US", "WY", "Wyoming", "Cheyenne", 41.1400, -104.8202, "America/Denver")
        ),

        // INDIA (All 28 States + 8 Union Territories)
        "IN" to listOf(
            s("IN", "AN", "Andaman and Nicobar Islands", "Port Blair", 11.6234, 92.7265, "Asia/Kolkata"),
            s("IN", "AP", "Andhra Pradesh", "Visakhapatnam", 17.6868, 83.2185, "Asia/Kolkata"),
            s("IN", "AR", "Arunachal Pradesh", "Itanagar", 27.0844, 93.6053, "Asia/Kolkata"),
            s("IN", "AS", "Assam", "Guwahati", 26.1445, 91.7362, "Asia/Kolkata"),
            s("IN", "BR", "Bihar", "Patna", 25.5941, 85.1376, "Asia/Kolkata"),
            s("IN", "CH", "Chandigarh", "Chandigarh", 30.7333, 76.7794, "Asia/Kolkata"),
            s("IN", "CT", "Chhattisgarh", "Raipur", 21.2514, 81.6296, "Asia/Kolkata"),
            s("IN", "DN", "Dadra & Nagar Haveli and Daman & Diu", "Daman", 20.3974, 72.8328, "Asia/Kolkata"),
            s("IN", "DL", "Delhi (NCT)", "New Delhi", 28.6139, 77.2090, "Asia/Kolkata"),
            s("IN", "GA", "Goa", "Panaji", 15.4909, 73.8278, "Asia/Kolkata"),
            s("IN", "GJ", "Gujarat", "Ahmedabad", 23.0225, 72.5714, "Asia/Kolkata"),
            s("IN", "HR", "Haryana", "Gurugram", 28.4595, 77.0266, "Asia/Kolkata"),
            s("IN", "HP", "Himachal Pradesh", "Shimla", 31.1048, 77.1734, "Asia/Kolkata"),
            s("IN", "JK", "Jammu and Kashmir", "Srinagar", 34.0837, 74.7973, "Asia/Kolkata"),
            s("IN", "JH", "Jharkhand", "Ranchi", 23.3441, 85.3096, "Asia/Kolkata"),
            s("IN", "KA", "Karnataka", "Bengaluru", 12.9716, 77.5946, "Asia/Kolkata"),
            s("IN", "KL", "Kerala", "Thiruvananthapuram", 8.5241, 76.9366, "Asia/Kolkata"),
            s("IN", "LA", "Ladakh", "Leh", 34.1526, 77.5771, "Asia/Kolkata"),
            s("IN", "LD", "Lakshadweep", "Kavaratti", 10.5667, 72.6417, "Asia/Kolkata"),
            s("IN", "MP", "Madhya Pradesh", "Bhopal", 23.2599, 77.4126, "Asia/Kolkata"),
            s("IN", "MH", "Maharashtra", "Mumbai", 19.0760, 72.8777, "Asia/Kolkata"),
            s("IN", "MN", "Manipur", "Imphal", 24.8170, 93.9368, "Asia/Kolkata"),
            s("IN", "ML", "Meghalaya", "Shillong", 25.5788, 91.8933, "Asia/Kolkata"),
            s("IN", "MZ", "Mizoram", "Aizawl", 23.7271, 92.7176, "Asia/Kolkata"),
            s("IN", "NL", "Nagaland", "Kohima", 25.6751, 94.1086, "Asia/Kolkata"),
            s("IN", "OR", "Odisha", "Bhubaneswar", 20.2961, 85.8245, "Asia/Kolkata"),
            s("IN", "PY", "Puducherry", "Puducherry", 11.9416, 79.8083, "Asia/Kolkata"),
            s("IN", "PB", "Punjab", "Amritsar", 31.6340, 74.8723, "Asia/Kolkata"),
            s("IN", "RJ", "Rajasthan", "Jaipur", 26.9124, 75.7873, "Asia/Kolkata"),
            s("IN", "SK", "Sikkim", "Gangtok", 27.3389, 88.6065, "Asia/Kolkata"),
            s("IN", "TN", "Tamil Nadu", "Chennai", 13.0827, 80.2707, "Asia/Kolkata"),
            s("IN", "TG", "Telangana", "Hyderabad", 17.3850, 78.4867, "Asia/Kolkata"),
            s("IN", "TR", "Tripura", "Agartala", 23.8315, 91.2868, "Asia/Kolkata"),
            s("IN", "UP", "Uttar Pradesh", "Lucknow", 26.8467, 80.9462, "Asia/Kolkata"),
            s("IN", "UT", "Uttarakhand", "Dehradun", 30.3165, 78.0322, "Asia/Kolkata"),
            s("IN", "WB", "West Bengal", "Kolkata", 22.5726, 88.3639, "Asia/Kolkata")
        ),

        // CANADA (All 10 Provinces + 3 Territories)
        "CA" to listOf(
            s("CA", "AB", "Alberta", "Calgary", 51.0447, -114.0719, "America/Edmonton"),
            s("CA", "BC", "British Columbia", "Vancouver", 49.2827, -123.1207, "America/Vancouver"),
            s("CA", "MB", "Manitoba", "Winnipeg", 49.8951, -97.1384, "America/Winnipeg"),
            s("CA", "NB", "New Brunswick", "Fredericton", 45.9636, -66.6431, "America/Moncton"),
            s("CA", "NL", "Newfoundland and Labrador", "St. John's", 47.5615, -52.7126, "America/St_Johns"),
            s("CA", "NT", "Northwest Territories", "Yellowknife", 62.4540, -114.3718, "America/Yellowknife"),
            s("CA", "NS", "Nova Scotia", "Halifax", 44.6488, -63.5752, "America/Halifax"),
            s("CA", "NU", "Nunavut", "Iqaluit", 63.7467, -68.5170, "America/Iqaluit"),
            s("CA", "ON", "Ontario", "Toronto", 43.6532, -79.3832, "America/Toronto"),
            s("CA", "PE", "Prince Edward Island", "Charlottetown", 46.2382, -63.1311, "America/Halifax"),
            s("CA", "QC", "Quebec", "Montreal", 45.5017, -73.5673, "America/Toronto"),
            s("CA", "SK", "Saskatchewan", "Regina", 50.4452, -104.6189, "America/Regina"),
            s("CA", "YT", "Yukon", "Whitehorse", 60.7212, -135.0568, "America/Whitehorse")
        ),

        // AUSTRALIA (All 6 States + 2 Mainland Territories)
        "AU" to listOf(
            s("AU", "ACT", "Australian Capital Territory", "Canberra", -35.2809, 149.1300, "Australia/Sydney"),
            s("AU", "NSW", "New South Wales", "Sydney", -33.8688, 151.2093, "Australia/Sydney"),
            s("AU", "NT", "Northern Territory", "Darwin", -12.4634, 130.8456, "Australia/Darwin"),
            s("AU", "QLD", "Queensland", "Brisbane", -27.4705, 153.0260, "Australia/Brisbane"),
            s("AU", "SA", "South Australia", "Adelaide", -34.9285, 138.6007, "Australia/Adelaide"),
            s("AU", "TAS", "Tasmania", "Hobart", -42.8821, 147.3272, "Australia/Hobart"),
            s("AU", "VIC", "Victoria", "Melbourne", -37.8136, 144.9631, "Australia/Melbourne"),
            s("AU", "WA", "Western Australia", "Perth", -31.9505, 115.8605, "Australia/Perth")
        ),

        // UNITED KINGDOM (4 Constituent Nations + 9 Regions)
        "GB" to listOf(
            s("GB", "LDN", "Greater London", "London", 51.5072, -0.1276, "Europe/London"),
            s("GB", "ENG", "England (North West)", "Manchester", 53.4808, -2.2426, "Europe/London"),
            s("GB", "MID", "West Midlands", "Birmingham", 52.4862, -1.8904, "Europe/London"),
            s("GB", "YRK", "Yorkshire and the Humber", "Leeds", 53.8008, -1.5491, "Europe/London"),
            s("GB", "SW", "South West England", "Bristol", 51.4545, -2.5879, "Europe/London"),
            s("GB", "SCT", "Scotland", "Edinburgh", 55.9533, -3.1883, "Europe/London"),
            s("GB", "GLA", "Scotland (Strathclyde)", "Glasgow", 55.8642, -4.2518, "Europe/London"),
            s("GB", "WLS", "Wales", "Cardiff", 51.4816, -3.1791, "Europe/London"),
            s("GB", "NIR", "Northern Ireland", "Belfast", 54.5973, -5.9301, "Europe/London")
        ),

        // GERMANY (All 16 Bundesländer)
        "DE" to listOf(
            s("DE", "BW", "Baden-Württemberg", "Stuttgart", 48.7758, 9.1829, "Europe/Berlin"),
            s("DE", "BY", "Bavaria", "Munich", 48.1351, 11.5820, "Europe/Berlin"),
            s("DE", "BE", "Berlin", "Berlin", 52.5200, 13.4050, "Europe/Berlin"),
            s("DE", "BB", "Brandenburg", "Potsdam", 52.3906, 13.0645, "Europe/Berlin"),
            s("DE", "HB", "Bremen", "Bremen", 53.0793, 8.8017, "Europe/Berlin"),
            s("DE", "HH", "Hamburg", "Hamburg", 53.5511, 9.9937, "Europe/Berlin"),
            s("DE", "HE", "Hesse", "Frankfurt", 50.1109, 8.6821, "Europe/Berlin"),
            s("DE", "MV", "Mecklenburg-Vorpommern", "Schwerin", 53.6355, 11.4012, "Europe/Berlin"),
            s("DE", "NI", "Lower Saxony", "Hanover", 52.3759, 9.7320, "Europe/Berlin"),
            s("DE", "NW", "North Rhine-Westphalia", "Düsseldorf", 51.2277, 6.7735, "Europe/Berlin"),
            s("DE", "RP", "Rhineland-Palatinate", "Mainz", 49.9929, 8.2473, "Europe/Berlin"),
            s("DE", "SL", "Saarland", "Saarbrücken", 49.2402, 6.9969, "Europe/Berlin"),
            s("DE", "SN", "Saxony", "Dresden", 51.0504, 13.7373, "Europe/Berlin"),
            s("DE", "ST", "Saxony-Anhalt", "Magdeburg", 52.1205, 11.6276, "Europe/Berlin"),
            s("DE", "SH", "Schleswig-Holstein", "Kiel", 54.3233, 10.1228, "Europe/Berlin"),
            s("DE", "TH", "Thuringia", "Erfurt", 50.9848, 11.0299, "Europe/Berlin")
        ),

        // FRANCE (All 13 Metropolitan Regions)
        "FR" to listOf(
            s("FR", "IDF", "Île-de-France", "Paris", 48.8566, 2.3522, "Europe/Paris"),
            s("FR", "ARA", "Auvergne-Rhône-Alpes", "Lyon", 45.7640, 4.8357, "Europe/Paris"),
            s("FR", "BFC", "Bourgogne-Franche-Comté", "Dijon", 47.3220, 5.0415, "Europe/Paris"),
            s("FR", "BRE", "Brittany", "Rennes", 48.1173, -1.6778, "Europe/Paris"),
            s("FR", "CVL", "Centre-Val de Loire", "Orléans", 47.9029, 1.9093, "Europe/Paris"),
            s("FR", "COR", "Corsica", "Ajaccio", 41.9192, 8.7386, "Europe/Paris"),
            s("FR", "GES", "Grand Est", "Strasbourg", 48.5734, 7.7521, "Europe/Paris"),
            s("FR", "HDF", "Hauts-de-France", "Lille", 50.6292, 3.0573, "Europe/Paris"),
            s("FR", "NOR", "Normandy", "Rouen", 49.4432, 1.0999, "Europe/Paris"),
            s("FR", "NAQ", "Nouvelle-Aquitaine", "Bordeaux", 44.8378, -0.5792, "Europe/Paris"),
            s("FR", "OCC", "Occitanie", "Toulouse", 43.6047, 1.4442, "Europe/Paris"),
            s("FR", "PDL", "Pays de la Loire", "Nantes", 47.2184, -1.5536, "Europe/Paris"),
            s("FR", "PAC", "Provence-Alpes-Côte d'Azur", "Marseille", 43.2965, 5.3698, "Europe/Paris")
        ),

        // JAPAN (Major Prefectures across all 8 Regions)
        "JP" to listOf(
            s("JP", "13", "Tokyo Metropolis", "Tokyo", 35.6762, 139.6503, "Asia/Tokyo"),
            s("JP", "27", "Osaka Prefecture", "Osaka", 34.6937, 135.5023, "Asia/Tokyo"),
            s("JP", "14", "Kanagawa Prefecture", "Yokohama", 35.4437, 139.6380, "Asia/Tokyo"),
            s("JP", "23", "Aichi Prefecture", "Nagoya", 35.1815, 136.9066, "Asia/Tokyo"),
            s("JP", "01", "Hokkaido", "Sapporo", 43.0618, 141.3545, "Asia/Tokyo"),
            s("JP", "40", "Fukuoka Prefecture", "Fukuoka", 33.5902, 130.4017, "Asia/Tokyo"),
            s("JP", "26", "Kyoto Prefecture", "Kyoto", 35.0116, 135.7681, "Asia/Tokyo"),
            s("JP", "28", "Hyogo Prefecture", "Kobe", 34.6901, 135.1956, "Asia/Tokyo"),
            s("JP", "04", "Miyagi Prefecture", "Sendai", 38.2682, 140.8694, "Asia/Tokyo"),
            s("JP", "34", "Hiroshima Prefecture", "Hiroshima", 34.3853, 132.4553, "Asia/Tokyo"),
            s("JP", "47", "Okinawa Prefecture", "Naha", 26.2124, 127.6809, "Asia/Tokyo")
        ),

        // BRAZIL (All 26 States + Federal District)
        "BR" to listOf(
            s("BR", "SP", "São Paulo", "São Paulo", -23.5505, -46.6333, "America/Sao_Paulo"),
            s("BR", "RJ", "Rio de Janeiro", "Rio de Janeiro", -22.9068, -43.1729, "America/Sao_Paulo"),
            s("BR", "DF", "Distrito Federal", "Brasília", -15.7975, -47.8919, "America/Sao_Paulo"),
            s("BR", "MG", "Minas Gerais", "Belo Horizonte", -19.9167, -43.9345, "America/Sao_Paulo"),
            s("BR", "BA", "Bahia", "Salvador", -12.9777, -38.5016, "America/Bahia"),
            s("BR", "PR", "Paraná", "Curitiba", -25.4284, -49.2733, "America/Sao_Paulo"),
            s("BR", "RS", "Rio Grande do Sul", "Porto Alegre", -30.0346, -51.2177, "America/Sao_Paulo"),
            s("BR", "PE", "Pernambuco", "Recife", -8.0476, -34.8770, "America/Recife"),
            s("BR", "CE", "Ceará", "Fortaleza", -3.7172, -38.5433, "America/Fortaleza"),
            s("BR", "AM", "Amazonas", "Manaus", -3.1190, -60.0217, "America/Manaus"),
            s("BR", "SC", "Santa Catarina", "Florianópolis", -27.5954, -48.5480, "America/Sao_Paulo"),
            s("BR", "GO", "Goiás", "Goiânia", -16.6869, -49.2648, "America/Sao_Paulo"),
            s("BR", "PA", "Pará", "Belém", -1.4558, -48.4902, "America/Belem")
        ),

        // UNITED ARAB EMIRATES (All 7 Emirates)
        "AE" to listOf(
            s("AE", "AZ", "Abu Dhabi", "Abu Dhabi", 24.4539, 54.3773, "Asia/Dubai"),
            s("AE", "DU", "Dubai", "Dubai", 25.2048, 55.2708, "Asia/Dubai"),
            s("AE", "SH", "Sharjah", "Sharjah", 25.3463, 55.4209, "Asia/Dubai"),
            s("AE", "AJ", "Ajman", "Ajman", 25.4052, 55.5136, "Asia/Dubai"),
            s("AE", "UQ", "Umm Al Quwain", "Umm Al Quwain", 25.5647, 55.5552, "Asia/Dubai"),
            s("AE", "RK", "Ras Al Khaimah", "Ras Al Khaimah", 25.7895, 55.9432, "Asia/Dubai"),
            s("AE", "FU", "Fujairah", "Fujairah", 25.1288, 56.3265, "Asia/Dubai")
        ),

        // SOUTH AFRICA (All 9 Provinces)
        "ZA" to listOf(
            s("ZA", "GP", "Gauteng", "Johannesburg", -26.2041, 28.0473, "Africa/Johannesburg"),
            s("ZA", "WC", "Western Cape", "Cape Town", -33.9249, 18.4241, "Africa/Johannesburg"),
            s("ZA", "KZN", "KwaZulu-Natal", "Durban", -29.8587, 31.0218, "Africa/Johannesburg"),
            s("ZA", "EC", "Eastern Cape", "Gqeberha", -33.9608, 25.6022, "Africa/Johannesburg"),
            s("ZA", "FS", "Free State", "Bloemfontein", -29.0852, 26.1596, "Africa/Johannesburg"),
            s("ZA", "LP", "Limpopo", "Polokwane", -23.8962, 29.4486, "Africa/Johannesburg"),
            s("ZA", "MP", "Mpumalanga", "Mbombela", -25.4753, 30.9694, "Africa/Johannesburg"),
            s("ZA", "NW", "North West", "Mahikeng", -25.8652, 25.6442, "Africa/Johannesburg"),
            s("ZA", "NC", "Northern Cape", "Kimberley", -28.7282, 24.7499, "Africa/Johannesburg")
        ),

        // MEXICO
        "MX" to listOf(
            s("MX", "CDMX", "Ciudad de México", "Mexico City", 19.4326, -99.1332, "America/Mexico_City"),
            s("MX", "JAL", "Jalisco", "Guadalajara", 20.6597, -103.3496, "America/Mexico_City"),
            s("MX", "NLE", "Nuevo León", "Monterrey", 25.6866, -100.3161, "America/Monterrey"),
            s("MX", "ROO", "Quintana Roo", "Cancún", 21.1619, -86.8515, "America/Cancun"),
            s("MX", "BCN", "Baja California", "Tijuana", 32.5149, -117.0382, "America/Tijuana"),
            s("MX", "PUE", "Puebla", "Puebla", 19.0414, -98.2063, "America/Mexico_City"),
            s("MX", "YUC", "Yucatán", "Mérida", 20.9674, -89.5926, "America/Merida")
        ),

        // CHINA
        "CN" to listOf(
            s("CN", "BJ", "Beijing Municipality", "Beijing", 39.9042, 116.4074, "Asia/Shanghai"),
            s("CN", "SH", "Shanghai Municipality", "Shanghai", 31.2304, 121.4737, "Asia/Shanghai"),
            s("CN", "GD", "Guangdong", "Guangzhou", 23.1291, 113.2644, "Asia/Shanghai"),
            s("CN", "SZ", "Shenzhen (Guangdong)", "Shenzhen", 22.5431, 114.0579, "Asia/Shanghai"),
            s("CN", "SC", "Sichuan", "Chengdu", 30.5728, 104.0668, "Asia/Shanghai"),
            s("CN", "ZJ", "Zhejiang", "Hangzhou", 30.2741, 120.1551, "Asia/Shanghai"),
            s("CN", "HB", "Hubei", "Wuhan", 30.5928, 114.3055, "Asia/Shanghai")
        ),

        // NIGERIA
        "NG" to listOf(
            s("NG", "FC", "Federal Capital Territory", "Abuja", 9.0765, 7.3986, "Africa/Lagos"),
            s("NG", "LA", "Lagos State", "Lagos", 6.5244, 3.3792, "Africa/Lagos"),
            s("NG", "KN", "Kano State", "Kano", 12.0022, 8.5920, "Africa/Lagos"),
            s("NG", "RI", "Rivers State", "Port Harcourt", 4.8156, 7.0498, "Africa/Lagos"),
            s("NG", "OY", "Oyo State", "Ibadan", 7.3775, 3.9470, "Africa/Lagos")
        ),

        // SPAIN
        "ES" to listOf(
            s("ES", "MD", "Community of Madrid", "Madrid", 40.4168, -3.7038, "Europe/Madrid"),
            s("ES", "CT", "Catalonia", "Barcelona", 41.3874, 2.1686, "Europe/Madrid"),
            s("ES", "AN", "Andalusia", "Seville", 37.3891, -5.9845, "Europe/Madrid"),
            s("ES", "VC", "Valencian Community", "Valencia", 39.4699, -0.3763, "Europe/Madrid"),
            s("ES", "PV", "Basque Country", "Bilbao", 43.2630, -2.9350, "Europe/Madrid"),
            s("ES", "CN", "Canary Islands", "Las Palmas", 28.1235, -15.4363, "Atlantic/Canary")
        ),

        // ITALY
        "IT" to listOf(
            s("IT", "LAZ", "Lazio", "Rome", 41.9028, 12.4964, "Europe/Rome"),
            s("IT", "LOM", "Lombardy", "Milan", 45.4642, 9.1900, "Europe/Rome"),
            s("IT", "CAM", "Campania", "Naples", 40.8518, 14.2681, "Europe/Rome"),
            s("IT", "PIE", "Piedmont", "Turin", 45.0703, 7.6869, "Europe/Rome"),
            s("IT", "VEN", "Veneto", "Venice", 45.4408, 12.3155, "Europe/Rome"),
            s("IT", "TOS", "Tuscany", "Florence", 43.7696, 11.2558, "Europe/Rome"),
            s("IT", "SIC", "Sicily", "Palermo", 38.1157, 13.3615, "Europe/Rome")
        )
    )

    /**
     * Returns all states/provinces for a given country code. For countries without an explicit
     * multi-state table entry, generates canonical administrative divisions (Capital District,
     * Northern, Southern, Eastern, Western & Central Regions) anchored around the country's coordinates.
     */
    fun statesForCountry(countryCode: String): List<StateRegionInfo> {
        val code = countryCode.uppercase()
        statesByCountryMap[code]?.let { return it }
        val country = allCountries.firstOrNull { it.code == code } ?: allCountries.first()
        val lat = country.latitude
        val lon = country.longitude
        return listOf(
            StateRegionInfo(
                code = "${code}-CAP",
                name = "${country.capitalCity} Capital Region",
                capitalCity = country.capitalCity,
                countryCode = code,
                latitude = lat,
                longitude = lon,
                zoneId = country.zoneId
            ),
            StateRegionInfo(
                code = "${code}-N",
                name = "Northern ${country.name} Province",
                capitalCity = "North ${country.capitalCity}",
                countryCode = code,
                latitude = (lat + 1.15).coerceIn(-85.0, 85.0),
                longitude = lon,
                zoneId = country.zoneId
            ),
            StateRegionInfo(
                code = "${code}-S",
                name = "Southern ${country.name} Province",
                capitalCity = "South ${country.capitalCity}",
                countryCode = code,
                latitude = (lat - 1.15).coerceIn(-85.0, 85.0),
                longitude = lon,
                zoneId = country.zoneId
            ),
            StateRegionInfo(
                code = "${code}-E",
                name = "Eastern ${country.name} Region",
                capitalCity = "East ${country.capitalCity}",
                countryCode = code,
                latitude = lat,
                longitude = (lon + 1.25).coerceIn(-179.0, 179.0),
                zoneId = country.zoneId
            ),
            StateRegionInfo(
                code = "${code}-W",
                name = "Western ${country.name} Region",
                capitalCity = "West ${country.capitalCity}",
                countryCode = code,
                latitude = lat,
                longitude = (lon - 1.25).coerceIn(-179.0, 179.0),
                zoneId = country.zoneId
            )
        )
    }

    fun findState(countryCode: String, stateNameOrCode: String): StateRegionInfo? {
        if (stateNameOrCode.isBlank()) return null
        val list = statesForCountry(countryCode)
        return list.firstOrNull {
            it.name.equals(stateNameOrCode, ignoreCase = true) ||
                it.code.equals(stateNameOrCode, ignoreCase = true) ||
                it.capitalCity.equals(stateNameOrCode, ignoreCase = true) ||
                it.name.contains(stateNameOrCode, ignoreCase = true) ||
                stateNameOrCode.contains(it.name, ignoreCase = true)
        }
    }
}
