package com.example.data.local

data class PhraseItem(
    val id: String,
    val englishLabel: String,
    val localPhrase: String,
    val pronunciation: String,
    val ttsLocaleTag: String
)

data class EmergencyRegionProfile(
    val countryCode: String,
    val policeNumber: String,
    val ambulanceNumber: String,
    val fireNumber: String,
    val universalNote: String,
    val plugType: String,
    val voltageHz: String,
    val drivingSide: String,
    val embassyGuidance: String,
    val languageName: String,
    val ttsLocaleTag: String,
    val phrases: List<PhraseItem>
)

object EmergencyToolkitCatalog {

    private data class SpecSeed(
        val police: String,
        val ambulance: String,
        val fire: String,
        val plug: String,
        val voltage: String,
        val drive: String,
        val langName: String,
        val ttsTag: String,
        val embassyHint: String,
        val phrases: List<PhraseItem>
    )

    private val defaultEnglishPhrases = listOf(
        PhraseItem("help", "I need help", "Please help me urgently.", "pleez help mee ur-jent-lee", "en-US"),
        PhraseItem("doctor", "Need a doctor", "Please call an ambulance or doctor.", "pleez kawl an am-byoo-lans", "en-US"),
        PhraseItem("police", "Call police", "Please contact the local police.", "pleez kon-takt po-lees", "en-US"),
        PhraseItem("embassy", "My embassy", "Where is the nearest embassy or consulate?", "wair iz the em-buh-see", "en-US"),
        PhraseItem("pharmacy", "Pharmacy / Medicine", "Where is the nearest open pharmacy?", "wair iz the far-muh-see", "en-US")
    )

    private val japanesePhrases = listOf(
        PhraseItem("help", "I need help", "助けてください (Tasukete kudasai)", "tah-soo-keh-teh koo-dah-sai", "ja-JP"),
        PhraseItem("doctor", "Need a doctor", "救急車を呼んでください", "kyoo-kyoo-sha o yon-de koo-dah-sai", "ja-JP"),
        PhraseItem("police", "Call police", "警察を呼んでください", "kei-sat-soo o yon-de koo-dah-sai", "ja-JP"),
        PhraseItem("embassy", "My embassy", "大使館はどこですか？", "tai-shi-kan wa do-ko des-ka", "ja-JP"),
        PhraseItem("english", "Do you speak English?", "英語を話せますか？", "ei-go o ha-na-se-mas-ka", "ja-JP")
    )

    private val frenchPhrases = listOf(
        PhraseItem("help", "I need help", "Aidez-moi, s'il vous plaît.", "eh-day mwah seel voo pleh", "fr-FR"),
        PhraseItem("doctor", "Need a doctor", "Appelez une ambulance.", "ah-play oon ahm-byoo-lahns", "fr-FR"),
        PhraseItem("police", "Call police", "Appelez la police.", "ah-play lah po-lees", "fr-FR"),
        PhraseItem("embassy", "My embassy", "Où est l'ambassade la plus proche ?", "oo eh lahm-bah-sahd", "fr-FR"),
        PhraseItem("pharmacy", "Pharmacy", "Où est la pharmacie la plus proche ?", "oo eh lah far-mah-see", "fr-FR")
    )

    private val spanishPhrases = listOf(
        PhraseItem("help", "I need help", "Necesito ayuda urgente.", "neh-seh-see-toh ah-yoo-dah", "es-ES"),
        PhraseItem("doctor", "Need a doctor", "Llame a una ambulancia, por favor.", "yah-meh ah oo-nah ahm-boo-lahn-syah", "es-ES"),
        PhraseItem("police", "Call police", "Por favor llame a la policía.", "yah-meh ah lah po-lee-see-ah", "es-ES"),
        PhraseItem("embassy", "My embassy", "¿Dónde está la embajada más cercana?", "don-deh es-tah lah em-bah-hah-dah", "es-ES"),
        PhraseItem("pharmacy", "Pharmacy", "¿Dónde hay una farmacia abierta?", "don-deh eye oo-nah far-mah-syah", "es-ES")
    )

    private val germanPhrases = listOf(
        PhraseItem("help", "I need help", "Bitte helfen Sie mir!", "bit-teh hel-fen zee meer", "de-DE"),
        PhraseItem("doctor", "Need a doctor", "Bitte rufen Sie einen Krankenwagen.", "roo-fen zee eye-nen kran-ken-vah-gen", "de-DE"),
        PhraseItem("police", "Call police", "Rufen Sie bitte die Polizei.", "roo-fen zee dee po-li-tsai", "de-DE"),
        PhraseItem("embassy", "My embassy", "Wo ist die nächste Botschaft?", "vo ist dee nekh-steh boht-shaft", "de-DE"),
        PhraseItem("pharmacy", "Pharmacy", "Wo ist die nächste Apotheke?", "vo ist dee ah-po-tay-keh", "de-DE")
    )

    private val hindiPhrases = listOf(
        PhraseItem("help", "I need help", "कृपया मेरी मदद करें (Kripya meri madad karein)", "krip-ya meh-ree ma-dad ka-rein", "hi-IN"),
        PhraseItem("doctor", "Need a doctor", "कृपया एम्बुलेंस बुलाएं", "krip-ya em-bu-lens bu-la-ein", "hi-IN"),
        PhraseItem("police", "Call police", "कृपया पुलिस को बुलाएं", "krip-ya pu-lis ko bu-la-ein", "hi-IN"),
        PhraseItem("embassy", "My embassy", "सबसे नजदीकी दूतावास कहाँ है?", "doo-ta-vaas ka-haan hai", "hi-IN"),
        PhraseItem("pharmacy", "Pharmacy", "पास की दवा की दुकान कहाँ है?", "da-va ki du-kaan ka-haan hai", "hi-IN")
    )

    private val italianPhrases = listOf(
        PhraseItem("help", "I need help", "Aiuto, per favore!", "ah-yoo-toh per fah-vo-reh", "it-IT"),
        PhraseItem("doctor", "Need a doctor", "Chiami un'ambulanza, per favore.", "kyah-mee oon ahm-boo-lahn-tsah", "it-IT"),
        PhraseItem("police", "Call police", "Chiami la polizia.", "kyah-mee lah po-leet-zyah", "it-IT"),
        PhraseItem("embassy", "My embassy", "Dov'è l'ambasciata più vicina?", "do-veh lahm-bah-shah-tah", "it-IT"),
        PhraseItem("pharmacy", "Pharmacy", "Dov'è la farmacia più vicina?", "do-veh lah far-mah-chee-ah", "it-IT")
    )

    private val portuguesePhrases = listOf(
        PhraseItem("help", "I need help", "Preciso de ajuda urgente!", "preh-see-zoo deh ah-zhoo-dah", "pt-BR"),
        PhraseItem("doctor", "Need a doctor", "Por favor, chame uma ambulância.", "shah-meh oo-mah ahm-boo-lahn-syah", "pt-BR"),
        PhraseItem("police", "Call police", "Chame a polícia, por favor.", "shah-meh ah po-lee-syah", "pt-BR"),
        PhraseItem("embassy", "My embassy", "Onde fica a embaixada mais próxima?", "on-deh fee-kah ah em-bai-sha-dah", "pt-BR"),
        PhraseItem("pharmacy", "Pharmacy", "Onde há uma farmácia aberta?", "on-deh ah oo-mah far-mah-syah", "pt-BR")
    )

    private val koreanPhrases = listOf(
        PhraseItem("help", "I need help", "도와주세요! (Dowajuseyo)", "do-wa-joo-seh-yo", "ko-KR"),
        PhraseItem("doctor", "Need a doctor", "구급차를 불러주세요.", "goo-geup-cha-reul bool-leo-joo-seh-yo", "ko-KR"),
        PhraseItem("police", "Call police", "경찰을 불러주세요.", "gyeong-chal-eul bool-leo-joo-seh-yo", "ko-KR"),
        PhraseItem("embassy", "My embassy", "대사관이 어디에 있나요?", "dae-sa-gwan-ee eo-di-eh it-na-yo", "ko-KR"),
        PhraseItem("pharmacy", "Pharmacy", "가까운 약국이 어디인가요?", "yak-gook-ee eo-di-in-ga-yo", "ko-KR")
    )

    private val curatedSpecs: Map<String, SpecSeed> = mapOf(
        "US" to SpecSeed("911", "911", "911", "Type A / B", "120V • 60Hz", "Right", "English", "en-US", "Dial 911 nationwide; contact local municipal consulate or 24/7 traveler assistance.", defaultEnglishPhrases),
        "CA" to SpecSeed("911", "911", "911", "Type A / B", "120V • 60Hz", "Right", "English / French", "en-US", "Dial 911; Ottawa hosts diplomatic missions with regional consulates in Toronto & Vancouver.", defaultEnglishPhrases),
        "GB" to SpecSeed("999", "999", "999", "Type G (3-pin)", "230V • 50Hz", "Left", "English", "en-GB", "Both 999 and 112 connect to UK police, ambulance, and fire; dial 111 for non-urgent NHS medical.", defaultEnglishPhrases),
        "IN" to SpecSeed("112", "108", "101", "Type C / D / M", "230V • 50Hz", "Left", "Hindi / English", "hi-IN", "112 is India's unified emergency helpline (Police 100, Ambulance 102/108); New Delhi Chanakyapuri diplomatic enclave.", hindiPhrases),
        "JP" to SpecSeed("110", "119", "119", "Type A / B", "100V • 50/60Hz", "Left", "Japanese", "ja-JP", "110 connects to Police; 119 handles Ambulance and Fire with multilingual interpretation support.", japanesePhrases),
        "FR" to SpecSeed("17", "15", "18", "Type C / E", "230V • 50Hz", "Right", "French", "fr-FR", "EU-wide 112 works anywhere alongside 15 (SAMU), 17 (Police), and 18 (Fire).", frenchPhrases),
        "DE" to SpecSeed("110", "112", "112", "Type C / F", "230V • 50Hz", "Right", "German", "de-DE", "Dial 110 for Police and 112 for Fire/Ambulance across Germany with English operators.", germanPhrases),
        "ES" to SpecSeed("091", "061", "080", "Type C / F", "230V • 50Hz", "Right", "Spanish", "es-ES", "112 is the universal EU emergency line in Spain; Tourist Attention Police available in major hubs.", spanishPhrases),
        "IT" to SpecSeed("112", "118", "115", "Type C / F / L", "230V • 50Hz", "Right", "Italian", "it-IT", "112 routes all emergency services across Italy; carry photo ID and offline passport copy.", italianPhrases),
        "AU" to SpecSeed("000", "000", "000", "Type I", "230V • 50Hz", "Left", "English", "en-AU", "Dial 000 (Triple Zero) or 112 from mobile; register remote outback travel locally.", defaultEnglishPhrases),
        "NZ" to SpecSeed("111", "111", "111", "Type I", "230V • 50Hz", "Left", "English", "en-NZ", "Dial 111 for Police, Fire, or Ambulance across New Zealand; keep GeoNet alerts enabled.", defaultEnglishPhrases),
        "SG" to SpecSeed("999", "995", "995", "Type G", "230V • 50Hz", "Left", "English / Mandarin", "en-SG", "999 connects Police, 995 handles SCDF Ambulance & Fire; 1777 for non-emergency medical transport.", defaultEnglishPhrases),
        "KR" to SpecSeed("112", "119", "119", "Type C / F", "220V • 60Hz", "Right", "Korean", "ko-KR", "112 Police, 119 Fire & Medical, and 1330 Korea Travel Hotline offers 24/7 multilingual guidance.", koreanPhrases),
        "BR" to SpecSeed("190", "192", "193", "Type N", "127/220V • 60Hz", "Right", "Portuguese", "pt-BR", "190 Military Police, 192 SAMU Ambulance, 193 Fire; safeguard electronics when transiting.", portuguesePhrases),
        "MX" to SpecSeed("911", "911", "911", "Type A / B", "127V • 60Hz", "Right", "Spanish", "es-MX", "Unified 911 emergency response across Mexico; check municipal consular hours before arrival.", spanishPhrases),
        "CH" to SpecSeed("117", "144", "118", "Type C / J", "230V • 50Hz", "Right", "German / French", "de-CH", "112, 117 (Police), 144 (Medical), and 1414 (Rega alpine rescue) operate nationwide.", germanPhrases),
        "AE" to SpecSeed("999", "998", "997", "Type G", "230V • 50Hz", "Right", "Arabic / English", "en-US", "999 Police and 998 Ambulance respond rapidly in English & Arabic across Abu Dhabi and Dubai.", defaultEnglishPhrases),
        "ZA" to SpecSeed("10111", "10177", "10177", "Type C / M / N", "230V • 50Hz", "Left", "English", "en-ZA", "Dial 112 from any mobile network or 10111 for SAPS Police; use verified airport transfers.", defaultEnglishPhrases),
        "TH" to SpecSeed("191", "1669", "199", "Type A / B / C", "220V • 50Hz", "Left", "Thai / English", "en-US", "1155 Tourist Police connects multilingual officers; 1669 connects National Medical Emergency.", defaultEnglishPhrases),
        "NL" to SpecSeed("112", "112", "112", "Type C / F", "230V • 50Hz", "Right", "Dutch / English", "en-GB", "112 nationwide emergency; The Hague hosts international diplomatic & consular missions.", defaultEnglishPhrases),
        "SE" to SpecSeed("112", "112", "112", "Type C / F", "230V • 50Hz", "Right", "Swedish / English", "en-GB", "112 nationwide emergency; 1177 for non-urgent Swedish healthcare nurse advice.", defaultEnglishPhrases),
        "IE" to SpecSeed("999", "112", "112", "Type G", "230V • 50Hz", "Left", "English", "en-IE", "999 and 112 connect to Gardaí, HSE Ambulance, and Fire across the Republic of Ireland.", defaultEnglishPhrases),
        "PT" to SpecSeed("112", "112", "112", "Type C / F", "230V • 50Hz", "Right", "Portuguese", "pt-PT", "112 universal EU helpline with English support across Lisbon, Porto, and Madeira.", portuguesePhrases),
        "AR" to SpecSeed("911", "107", "100", "Type C / I", "220V • 50Hz", "Right", "Spanish", "es-AR", "911 Police & Emergencies, 107 SAME Medical; keep physical passport & insurance info accessible.", spanishPhrases),
        "CN" to SpecSeed("110", "120", "119", "Type A / C / I", "220V • 50Hz", "Right", "Mandarin", "zh-CN", "110 Police, 120 Ambulance, 119 Fire; download offline maps and embassy registration before transit.", defaultEnglishPhrases)
    )

    fun profileFor(country: CountryInfo): EmergencyRegionProfile {
        val code = country.code.uppercase()
        val seed = curatedSpecs[code]
        if (seed != null) {
            return EmergencyRegionProfile(
                countryCode = code,
                policeNumber = seed.police,
                ambulanceNumber = seed.ambulance,
                fireNumber = seed.fire,
                universalNote = "International GSM fallback: 112",
                plugType = seed.plug,
                voltageHz = seed.voltage,
                drivingSide = seed.drive,
                embassyGuidance = seed.embassyHint,
                languageName = seed.langName,
                ttsLocaleTag = seed.ttsTag,
                phrases = seed.phrases
            )
        }

        val isEuropeanZone = country.zoneId.startsWith("Europe/")
        val isAmericas = country.zoneId.startsWith("America/")
        val isSpanish = code in setOf("CO", "CL", "PE", "EC", "VE", "BO", "PY", "UY", "CR", "PA", "CU", "DO", "GT", "HN", "SV", "NI")
        val isFrench = code in setOf("BE", "LU", "SN", "CI", "CM", "MA", "TN", "DZ", "MG", "HT")

        val phrases = when {
            isSpanish -> spanishPhrases
            isFrench -> frenchPhrases
            else -> defaultEnglishPhrases
        }
        val langLabel = when {
            isSpanish -> "Spanish"
            isFrench -> "French"
            else -> "English / Local"
        }
        val ttsTag = when {
            isSpanish -> "es-ES"
            isFrench -> "fr-FR"
            else -> "en-US"
        }
        val (police, med, fire) = when {
            isEuropeanZone -> Triple("112", "112", "112")
            isAmericas -> Triple("911", "911", "911")
            else -> Triple("112", "112", "112")
        }
        val plug = if (isAmericas) "Type A / B" else "Type C / F"
        val voltage = if (isAmericas && country.latitude > 5.0) "120V • 60Hz" else "230V • 50Hz"
        val drive = if (code in setOf("KE", "MY", "LK", "PK", "BD", "NP", "JM", "BS", "CY", "MT", "HK", "MO")) "Left" else "Right"

        return EmergencyRegionProfile(
            countryCode = code,
            policeNumber = police,
            ambulanceNumber = med,
            fireNumber = fire,
            universalNote = "112 GSM emergency works offline with SIM/no-SIM",
            plugType = plug,
            voltageHz = voltage,
            drivingSide = drive,
            embassyGuidance = "Primary diplomatic missions & traveler assistance center located in ${country.capitalCity}, ${country.name}.",
            languageName = langLabel,
            ttsLocaleTag = ttsTag,
            phrases = phrases
        )
    }

    fun compactSummary(countryCode: String): String {
        val country = CountryCatalog.byCode(countryCode)
        val p = profileFor(country)
        return "Police ${p.policeNumber} • Med ${p.ambulanceNumber} • Plug ${p.plugType} (${p.voltageHz})"
    }

    fun survivalPhraseCategories(country: CountryInfo): Map<String, List<PhraseItem>> {
        val profile = profileFor(country)
        val tag = profile.ttsLocaleTag
        val food = when {
            tag.startsWith("ja") -> listOf(
                PhraseItem("allergy", "Food allergy (nuts/peanuts)", "ナッツアレルギーがあります。", "nat-tsu a-re-ru-gee ga a-ri-mas", tag),
                PhraseItem("veg", "Vegetarian meal please", "ベジタリアン料理はありますか？", "be-ji-ta-ri-an ryo-ri wa a-ri-mas-ka", tag),
                PhraseItem("bill", "Check / Bill please", "お会計をお願いします。", "o-kai-kei o o-ne-gai shi-mas", tag)
            )
            tag.startsWith("fr") -> listOf(
                PhraseItem("allergy", "Food allergy (nuts/dairy)", "Je suis allergique aux noix et produits laitiers.", "zhuh swee ah-lehr-zheek oh nwah", tag),
                PhraseItem("veg", "Vegetarian option", "Avez-vous un plat végétarien ?", "ah-vay voo un plah vay-zhay-tah-ryen", tag),
                PhraseItem("bill", "Check / Bill please", "L'addition, s'il vous plaît.", "lah-dee-syon seel voo pleh", tag)
            )
            tag.startsWith("es") -> listOf(
                PhraseItem("allergy", "Food allergy", "Tengo alergia alimentaria grave.", "ten-go ah-lehr-hee-ah", tag),
                PhraseItem("veg", "Vegetarian option", "¿Tienen opciones vegetarianas?", "tyeh-nen op-syo-nes", tag),
                PhraseItem("bill", "Check / Bill please", "La cuenta, por favor.", "lah kwen-tah por fah-vor", tag)
            )
            tag.startsWith("de") -> listOf(
                PhraseItem("allergy", "Food allergy", "Ich habe eine Lebensmittelallergie.", "ikh hah-beh eye-neh al-lehr-gee", tag),
                PhraseItem("veg", "Vegetarian option", "Haben Sie vegetarische Gerichte?", "hah-ben zee veh-geh-tah-ri-sheh", tag),
                PhraseItem("bill", "Check / Bill please", "Die Rechnung, bitte.", "dee rekh-noong bit-teh", tag)
            )
            tag.startsWith("hi") -> listOf(
                PhraseItem("allergy", "Food allergy", "मुझे खाने से एलर्जी है।", "mu-jhe khaa-ne se e-ler-jee hai", tag),
                PhraseItem("veg", "Vegetarian food", "क्या शुद्ध शाकाहारी खाना मिलेगा?", "kya shudh shaa-kaa-haa-ree khaa-na", tag),
                PhraseItem("bill", "Check / Bill please", "कृपया बिल दे दीजिए।", "krip-ya bil de dee-ji-ye", tag)
            )
            tag.startsWith("it") -> listOf(
                PhraseItem("allergy", "Food allergy", "Ho una grave allergia alimentare.", "oh oo-nah ah-lehr-jee-ah", tag),
                PhraseItem("veg", "Vegetarian option", "Avete piatti vegetariani?", "ah-veh-teh pyah-tee veh-jeh-tah-ryah-nee", tag),
                PhraseItem("bill", "Check / Bill please", "Il conto, per favore.", "eel kon-toh per fah-vo-reh", tag)
            )
            tag.startsWith("ko") -> listOf(
                PhraseItem("allergy", "Food allergy", "음식 알레르기가 있어요.", "eum-sik al-le-reu-gi-ga is-seo-yo", tag),
                PhraseItem("veg", "Vegetarian option", "채식 메뉴가 있나요?", "chae-sik me-nyu-ga in-na-yo", tag),
                PhraseItem("bill", "Check / Bill please", "계산서 부탁드립니다.", "gye-san-seo bu-tak-deu-rim-ni-da", tag)
            )
            tag.startsWith("pt") -> listOf(
                PhraseItem("allergy", "Food allergy", "Tenho alergia alimentar grave.", "ten-yoo ah-lehr-zhee-ah", tag),
                PhraseItem("veg", "Vegetarian option", "Vocês têm opções vegetarianas?", "vo-ses tem op-soys", tag),
                PhraseItem("bill", "Check / Bill please", "A conta, por favor.", "ah kon-tah por fah-vor", tag)
            )
            else -> listOf(
                PhraseItem("allergy", "Food allergy", "I have a serious food allergy—no nuts or shellfish please.", "ser-ee-us food al-er-jee", tag),
                PhraseItem("veg", "Vegetarian option", "Could you recommend a vegetarian dish?", "vej-eh-tair-ee-an dish", tag),
                PhraseItem("bill", "Check / Bill please", "May I have the bill please?", "may eye hav the bil", tag)
            )
        }

        val transit = when {
            tag.startsWith("ja") -> listOf(
                PhraseItem("airport", "To the airport", "空港までお願いします。", "koo-ko ma-de o-ne-gai shi-mas", tag),
                PhraseItem("station", "Nearest train station", "一番近い駅はどこですか？", "i-chi-ban chi-kai e-ki wa do-ko des-ka", tag),
                PhraseItem("stop", "Stop here please", "ここで止めてください。", "ko-ko de to-me-te koo-dah-sai", tag)
            )
            tag.startsWith("fr") -> listOf(
                PhraseItem("airport", "To the airport", "À l'aéroport, s'il vous plaît.", "ah lah-eh-ro-por seel voo pleh", tag),
                PhraseItem("station", "Nearest metro/train", "Où est la station de métro la plus proche ?", "oo eh lah stah-syon duh meh-tro", tag),
                PhraseItem("stop", "Stop here please", "Arrêtez-vous ici, s'il vous plaît.", "ah-reh-tay voo ee-see", tag)
            )
            tag.startsWith("es") -> listOf(
                PhraseItem("airport", "To the airport", "Al aeropuerto, por favor.", "ahl ah-eh-ro-pwehr-toh", tag),
                PhraseItem("station", "Nearest station", "¿Dónde está la estación de metro más cercana?", "don-deh es-tah lah es-tah-syon", tag),
                PhraseItem("stop", "Stop here please", "Pare aquí, por favor.", "pah-reh ah-kee por fah-vor", tag)
            )
            tag.startsWith("hi") -> listOf(
                PhraseItem("airport", "To the airport", "कृपया एयरपोर्ट ले चलिए।", "krip-ya air-port le cha-li-ye", tag),
                PhraseItem("station", "Nearest metro/station", "पास का मेट्रो स्टेशन कहाँ है?", "paas ka met-ro stay-shun ka-haan hai", tag),
                PhraseItem("stop", "Stop here please", "कृपया यहीं रोक दीजिए।", "krip-ya ya-heen rok dee-ji-ye", tag)
            )
            else -> listOf(
                PhraseItem("airport", "To the airport", "Please take me to the international airport.", "tayk mee to air-port", tag),
                PhraseItem("station", "Nearest station", "Where is the nearest metro or rail station?", "wair iz the stay-shun", tag),
                PhraseItem("stop", "Stop here please", "Please stop right here. Thank you!", "pleez stop rite heer", tag)
            )
        }

        val hotelShop = when {
            tag.startsWith("ja") -> listOf(
                PhraseItem("checkin", "Hotel check-in", "予約しています。チェックインお願いします。", "yo-ya-ku shi-te i-mas", tag),
                PhraseItem("price", "How much is this?", "これはいくらですか？", "ko-re wa i-ku-ra des-ka", tag),
                PhraseItem("card", "Do you take card?", "クレジットカードは使えますか？", "ku-re-jit-to kaa-do wa tsu-ka-e-mas-ka", tag)
            )
            tag.startsWith("fr") -> listOf(
                PhraseItem("checkin", "Hotel check-in", "J'ai une réservation à ce nom.", "zhay oon ray-zehr-vah-syon", tag),
                PhraseItem("price", "How much is this?", "Combien coûte ceci ?", "kom-byen koot suh-see", tag),
                PhraseItem("card", "Card payment", "Acceptez-vous la carte bancaire ?", "ak-sep-tay voo lah kart", tag)
            )
            tag.startsWith("es") -> listOf(
                PhraseItem("checkin", "Hotel check-in", "Tengo una reserva a mi nombre.", "ten-go oo-nah reh-sehr-vah", tag),
                PhraseItem("price", "How much is this?", "¿Cuánto cuesta esto?", "kwan-toh kwes-tah es-toh", tag),
                PhraseItem("card", "Card payment", "¿Aceptan tarjeta de crédito?", "ah-sep-tan tar-heh-tah", tag)
            )
            else -> listOf(
                PhraseItem("checkin", "Hotel check-in", "Hello, I have a hotel reservation under my name.", "ho-tel rez-er-vay-shun", tag),
                PhraseItem("price", "How much is this?", "How much does this cost in local currency?", "how much duz this kost", tag),
                PhraseItem("card", "Card payment", "Do you accept contactless card payment?", "kon-takt-les kard pay-ment", tag)
            )
        }

        return linkedMapOf(
            "Emergency" to profile.phrases,
            "Food & Allergies" to food,
            "Transit & Taxi" to transit,
            "Hotel & Shop" to hotelShop
        )
    }
}
