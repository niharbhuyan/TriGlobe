package com.example.data.local

data class PocketPhrase(
    val meaning: String,
    val localText: String,
    val pronunciation: String
)

data class CountryPocketGuide(
    val countryCode: String,
    val emergencyNumber: String,
    val policeAmbulanceNote: String,
    val powerPlugTypes: String,
    val voltageFreq: String,
    val tippingEtiquette: String,
    val currencyHint: String,
    val phrases: List<PocketPhrase>
)

/**
 * Built-in airplane-mode travel pocket cards bundled directly inside the app so travelers
 * have emergency numbers, plug specs, tipping etiquette, and key phrases with zero signal.
 */
object CountryPocketCardCatalog {

    private val curated: Map<String, CountryPocketGuide> = mapOf(
        "US" to CountryPocketGuide(
            countryCode = "US",
            emergencyNumber = "911",
            policeAmbulanceNote = "Police, Fire & Ambulance all via 911",
            powerPlugTypes = "Type A / B",
            voltageFreq = "120V • 60Hz",
            tippingEtiquette = "15–20% in restaurants; $1–2 per drink or bag",
            currencyHint = "US Dollar (USD • $)",
            phrases = listOf(
                PocketPhrase("Excuse me", "Excuse me", "ik-SKYOOZ mee"),
                PocketPhrase("Where is the restroom?", "Where is the restroom?", "wair iz thuh REST-room"),
                PocketPhrase("I need help", "Please call 911", "pleez kawl nine-wun-wun")
            )
        ),
        "IN" to CountryPocketGuide(
            countryCode = "IN",
            emergencyNumber = "112",
            policeAmbulanceNote = "Police 100 • Ambulance 108 • Fire 101 • Unified 112",
            powerPlugTypes = "Type C / D / M",
            voltageFreq = "230V • 50Hz",
            tippingEtiquette = "5–10% if no service charge; round up taxis",
            currencyHint = "Indian Rupee (INR • ₹)",
            phrases = listOf(
                PocketPhrase("Hello", "नमस्ते (Namaste)", "nah-MAH-stay"),
                PocketPhrase("Thank you", "धन्यवाद (Dhanyavaad)", "dhun-yah-VAAD"),
                PocketPhrase("Help!", "मदद कीजिए (Madad kijiye)", "MAH-dud kee-JEE-yay")
            )
        ),
        "JP" to CountryPocketGuide(
            countryCode = "JP",
            emergencyNumber = "110 / 119",
            policeAmbulanceNote = "Police 110 • Ambulance & Fire 119",
            powerPlugTypes = "Type A / B",
            voltageFreq = "100V • 50/60Hz",
            tippingEtiquette = "No tipping — considered polite not to leave extra cash",
            currencyHint = "Japanese Yen (JPY • ¥)",
            phrases = listOf(
                PocketPhrase("Excuse me", "すみません", "soo-mee-mah-SEN"),
                PocketPhrase("Thank you", "ありがとうございます", "ah-ree-GAH-toh go-zai-MAHS"),
                PocketPhrase("Help!", "助けてください", "tah-skeh-teh koo-dah-SAI")
            )
        ),
        "GB" to CountryPocketGuide(
            countryCode = "GB",
            emergencyNumber = "999",
            policeAmbulanceNote = "Emergency 999 or 112 • Non-urgent medical 111",
            powerPlugTypes = "Type G",
            voltageFreq = "230V • 50Hz",
            tippingEtiquette = "10–12.5% if service charge not included",
            currencyHint = "Pound Sterling (GBP • £)",
            phrases = listOf(
                PocketPhrase("Excuse me", "Excuse me", "ik-SKYOOZ mee"),
                PocketPhrase("Thank you", "Cheers / Thank you", "cheerz / THANK yoo"),
                PocketPhrase("Nearest pharmacy?", "Where is the chemist?", "wair iz thuh KEM-ist")
            )
        ),
        "FR" to CountryPocketGuide(
            countryCode = "FR",
            emergencyNumber = "112",
            policeAmbulanceNote = "EU Emergency 112 • Medical (SAMU) 15 • Police 17",
            powerPlugTypes = "Type C / E",
            voltageFreq = "230V • 50Hz",
            tippingEtiquette = "Service included; round up or leave 5–10% for great service",
            currencyHint = "Euro (EUR • €)",
            phrases = listOf(
                PocketPhrase("Hello", "Bonjour", "bohn-ZHOOR"),
                PocketPhrase("Thank you", "Merci beaucoup", "mair-SEE boh-KOO"),
                PocketPhrase("Help!", "Au secours !", "oh suh-KOOR")
            )
        ),
        "DE" to CountryPocketGuide(
            countryCode = "DE",
            emergencyNumber = "112",
            policeAmbulanceNote = "Fire & Ambulance 112 • Police 110",
            powerPlugTypes = "Type C / F",
            voltageFreq = "230V • 50Hz",
            tippingEtiquette = "Round up or 5–10% handed directly when paying",
            currencyHint = "Euro (EUR • €)",
            phrases = listOf(
                PocketPhrase("Hello", "Guten Tag", "GOO-ten tahk"),
                PocketPhrase("Thank you", "Danke schön", "DAHN-keh shurn"),
                PocketPhrase("Help!", "Hilfe!", "HIL-feh")
            )
        ),
        "AU" to CountryPocketGuide(
            countryCode = "AU",
            emergencyNumber = "000",
            policeAmbulanceNote = "Triple Zero (000) for Police, Fire & Ambulance • Mobile 112",
            powerPlugTypes = "Type I",
            voltageFreq = "230V • 50Hz",
            tippingEtiquette = "Optional; 10% appreciated for great table service",
            currencyHint = "Australian Dollar (AUD • A$)",
            phrases = listOf(
                PocketPhrase("Hello", "G'day", "guh-DAY"),
                PocketPhrase("Thank you", "Thanks mate / Thank you", "thanks mayt"),
                PocketPhrase("Pharmacy", "Where is the chemist?", "wair iz thuh KEM-ist")
            )
        ),
        "SG" to CountryPocketGuide(
            countryCode = "SG",
            emergencyNumber = "999 / 995",
            policeAmbulanceNote = "Police 999 • Ambulance & Fire 995",
            powerPlugTypes = "Type G",
            voltageFreq = "230V • 50Hz",
            tippingEtiquette = "Not expected; 10% service charge is standard",
            currencyHint = "Singapore Dollar (SGD • S$)",
            phrases = listOf(
                PocketPhrase("Thank you", "Thank you / Xie xie", "SYEH-syeh"),
                PocketPhrase("Excuse me", "Excuse me", "ik-SKYOOZ mee"),
                PocketPhrase("Help!", "Please help me", "pleez help mee")
            )
        ),
        "AE" to CountryPocketGuide(
            countryCode = "AE",
            emergencyNumber = "999 / 998",
            policeAmbulanceNote = "Police 999 • Ambulance 998 • Fire 997",
            powerPlugTypes = "Type G",
            voltageFreq = "230V • 50Hz",
            tippingEtiquette = "10–15% in restaurants; 5–10 AED for porters",
            currencyHint = "UAE Dirham (AED)",
            phrases = listOf(
                PocketPhrase("Hello", "مرحبا (Marhaba)", "mar-HAH-bah"),
                PocketPhrase("Thank you", "شكراً (Shukran)", "SHOO-kran"),
                PocketPhrase("Help!", "ساعدني (Sa'idni)", "saa-ID-nee")
            )
        ),
        "BR" to CountryPocketGuide(
            countryCode = "BR",
            emergencyNumber = "190 / 192",
            policeAmbulanceNote = "Police 190 • Ambulance (SAMU) 192 • Fire 193",
            powerPlugTypes = "Type C / N",
            voltageFreq = "127/220V • 60Hz",
            tippingEtiquette = "10% service fee usually added to restaurant bill",
            currencyHint = "Brazilian Real (BRL • R$)",
            phrases = listOf(
                PocketPhrase("Hello", "Olá", "oh-LAH"),
                PocketPhrase("Thank you", "Obrigado / Obrigada", "oh-bree-GAH-doh"),
                PocketPhrase("Help!", "Socorro!", "soh-KOH-hoh")
            )
        ),
        "ES" to CountryPocketGuide(
            countryCode = "ES",
            emergencyNumber = "112",
            policeAmbulanceNote = "Unified EU Emergency 112 • Police 091",
            powerPlugTypes = "Type C / F",
            voltageFreq = "230V • 50Hz",
            tippingEtiquette = "Round up or 5–10% for sit-down dining",
            currencyHint = "Euro (EUR • €)",
            phrases = listOf(
                PocketPhrase("Hello", "Hola", "OH-lah"),
                PocketPhrase("Thank you", "Gracias", "GRAH-syahs"),
                PocketPhrase("Help!", "¡Ayuda!", "ah-YOO-dah")
            )
        ),
        "IT" to CountryPocketGuide(
            countryCode = "IT",
            emergencyNumber = "112",
            policeAmbulanceNote = "Unified EU Emergency 112 • Medical 118",
            powerPlugTypes = "Type C / F / L",
            voltageFreq = "230V • 50Hz",
            tippingEtiquette = "Cover charge (coperto) included; small coins optional",
            currencyHint = "Euro (EUR • €)",
            phrases = listOf(
                PocketPhrase("Hello", "Buongiorno", "bwohn-JOR-noh"),
                PocketPhrase("Thank you", "Grazie", "GRAH-tsyeh"),
                PocketPhrase("Help!", "Aiuto!", "ah-YOO-toh")
            )
        )
    )

    fun guideFor(country: CountryInfo): CountryPocketGuide {
        return curated[country.code.uppercase()] ?: CountryPocketGuide(
            countryCode = country.code.uppercase(),
            emergencyNumber = "112",
            policeAmbulanceNote = "International mobile emergency 112 (verify local desk in ${country.capitalCity})",
            powerPlugTypes = "Universal C / A / G adapter advised",
            voltageFreq = "Check 100–240V dual-voltage rating",
            tippingEtiquette = "Confirm whether service charge is included locally in ${country.name}",
            currencyHint = "Local currency for ${country.name} (check FX card)",
            phrases = listOf(
                PocketPhrase("Hello", "Hello / Good day", "HEH-loh"),
                PocketPhrase("Thank you", "Thank you very much", "THANK yoo"),
                PocketPhrase("Emergency", "Please call emergency services", "112")
            )
        )
    }
}
