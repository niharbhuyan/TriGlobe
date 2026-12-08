package com.example.data.local

import java.util.Locale

enum class TapWaterSafety(val label: String) {
    SAFE("Tap Water Safe"),
    FILTER_ADVISED("Filter / Boil Advised"),
    BOTTLED_ONLY("Drink Bottled Water")
}

data class CitySafetyAndTransitGuide(
    val countryCode: String,
    val tapWaterSafety: TapWaterSafety,
    val tapWaterNote: String,
    val rideHailingApps: List<String>,
    val transitCardsAndTips: String,
    val simAndEsimGuidance: String,
    val scamWatchAlerts: List<String>,
    val safetyBriefing: String,
    val culturalDos: List<String>,
    val culturalDonts: List<String>
)

object CitySafetyAndTransitCatalog {

    private val curated: Map<String, CitySafetyAndTransitGuide> = mapOf(
        "JP" to CitySafetyAndTransitGuide(
            countryCode = "JP",
            tapWaterSafety = TapWaterSafety.SAFE,
            tapWaterNote = "Tap water across Japan meets strict potable standards everywhere.",
            rideHailingApps = listOf("GO Taxi", "Uber", "S.RIDE"),
            transitCardsAndTips = "Use Suica, PASMO, or ICOCA (physical or Apple/Google Wallet) for trains, buses, and convenience stores.",
            simAndEsimGuidance = "Airalo/Ubigi eSIMs or airport Docomo/SoftBank tourist SIMs work immediately; reserve pocket Wi-Fi for group travel.",
            scamWatchAlerts = listOf(
                "Avoid unsolicited bar/club touts in Kabukicho or Roppongi who quote hidden cover charges.",
                "Verify menu prices upfront in nightlife alleys before ordering.",
                "Watch for unofficial luggage storage lockers outside station concourses."
            ),
            safetyBriefing = "Very low street crime; keep passport on you as required by law and save earthquake alert channels.",
            culturalDos = listOf(
                "Bow lightly when greeting and queue neatly along station platform lines.",
                "Remove shoes at traditional inns (ryokan), temples, and homes.",
                "Keep phone calls silent on trains and carry a small pouch for trash."
            ),
            culturalDonts = listOf(
                "Don't leave cash tips—excellent service is built into every bill.",
                "Don't stick chopsticks upright in rice or pass food chopstick-to-chopstick.",
                "Don't eat while walking down crowded shopping arcades."
            )
        ),
        "IN" to CitySafetyAndTransitGuide(
            countryCode = "IN",
            tapWaterSafety = TapWaterSafety.BOTTLED_ONLY,
            tapWaterNote = "Drink factory-sealed bottled water or UV/RO-filtered water; avoid street ice unless verified.",
            rideHailingApps = listOf("Uber", "Ola", "Rapido", "BluSmart"),
            transitCardsAndTips = "Use Delhi/Mumbai/Bengaluru Metro QR tickets or National Common Mobility Card (NCMC); book intercity trains via IRCTC.",
            simAndEsimGuidance = "Jio or Airtel tourist SIMs at airport arrival kiosks activate with passport; international eSIMs work reliably in cities.",
            scamWatchAlerts = listOf(
                "Use official prepaid airport taxi counters or app-booked Uber/Ola instead of terminal touts.",
                "Ignore unsolicited claims that your hotel or monument is 'closed today' for redirection.",
                "Inspect seal caps on bottled water and confirm auto-rickshaw meter or app fare upfront."
            ),
            safetyBriefing = "Busy urban traffic—use verified app rides at night, keep digital UPI/card backups, and carry lightweight breathable layers.",
            culturalDos = listOf(
                "Greet with 'Namaste' (palms pressed together) and remove footwear before entering temples or homes.",
                "Use your right hand when eating traditional meals or passing money and gifts.",
                "Dress modestly covering shoulders and knees at religious sites."
            ),
            culturalDonts = listOf(
                "Don't point the soles of your feet toward people, shrines, or books.",
                "Don't photograph people or restricted security checkpoints without asking.",
                "Don't skip bargaining politely at local handicraft bazaars (not fixed-price stores)."
            )
        ),
        "US" to CitySafetyAndTransitGuide(
            countryCode = "US",
            tapWaterSafety = TapWaterSafety.SAFE,
            tapWaterNote = "Municipal tap water is potable nationwide; carry a refillable bottle at airports and parks.",
            rideHailingApps = listOf("Uber", "Lyft", "Curb"),
            transitCardsAndTips = "Tap contactless credit/debit directly on NYC OMNY, Chicago Ventra, and SF Clipper transit gates.",
            simAndEsimGuidance = "T-Mobile, AT&T, and Verizon support instant tourist eSIM plans with nationwide 5G coverage.",
            scamWatchAlerts = listOf(
                "Avoid unlicensed 'flat-rate' rides outside airport baggage claim—use marked taxi stands or rideshare pickup zones.",
                "Beware of 'free' mixtape/bracelet handouts in tourist plazas followed by aggressive payment demands.",
                "Never leave bags visible inside parked rental cars."
            ),
            safetyBriefing = "Follow neighborhood-specific guidance after dark and carry comprehensive travel health insurance due to high medical costs.",
            culturalDos = listOf(
                "Respect personal space, maintain friendly eye contact, and queue patiently.",
                "Tip 15–20% at sit-down restaurants as service wages rely on gratuities.",
                "Ask before snapping photos of private property or individuals."
            ),
            culturalDonts = listOf(
                "Don't forget sales tax is added at the register on top of shelf prices.",
                "Don't cross restricted highway/jaywalking corridors outside marked crosswalks.",
                "Don't ignore tipping customs for bartenders, bellhops, and rideshare drivers."
            )
        ),
        "GB" to CitySafetyAndTransitGuide(
            countryCode = "GB",
            tapWaterSafety = TapWaterSafety.SAFE,
            tapWaterNote = "Tap water across the UK is strictly regulated and completely safe to drink.",
            rideHailingApps = listOf("Uber", "Bolt", "FREE NOW", "Addison Lee"),
            transitCardsAndTips = "Tap any contactless card/phone on London Underground, buses, and Elizabeth Line for automatic daily fare capping.",
            simAndEsimGuidance = "EE, Vodafone, Three, and O2 offer affordable prepaid SIMs/eSIMs at Heathrow/Gatwick and high-street shops.",
            scamWatchAlerts = listOf(
                "Keep phones gripped firmly near busy curbs to prevent snatch-and-grab e-bike theft.",
                "Book theatre tickets only through official box offices or TKTS Leicester Square.",
                "Avoid unlicensed pedicabs in central London that charge per-minute rates without caps."
            ),
            safetyBriefing = "Look right first when stepping onto roads (left-hand traffic); carry a compact umbrella year-round.",
            culturalDos = listOf(
                "Queue orderly at bus stops, stations, and cafes—it is deeply respected.",
                "Stand on the right side of Underground escalators so walkers pass on the left.",
                "Say 'please', 'thank you', and 'cheers' generously in daily interactions."
            ),
            culturalDonts = listOf(
                "Don't jump queues or block train doors before exiting passengers step off.",
                "Don't assume service charge isn't already on the bill—check before tipping extra.",
                "Don't speak loudly on quiet rail carriages."
            )
        ),
        "FR" to CitySafetyAndTransitGuide(
            countryCode = "FR",
            tapWaterSafety = TapWaterSafety.SAFE,
            tapWaterNote = "Public tap water and Wallace drinking fountains across France are safe; ask for 'une carafe d'eau' at dining tables.",
            rideHailingApps = listOf("Uber", "Bolt", "G7 Taxi", "FREE NOW"),
            transitCardsAndTips = "Load Navigo Easy or digital metro tickets in the Île-de-France Mobilités app; validate every bus/tram tap.",
            simAndEsimGuidance = "Orange Holiday eSIM and Bouygues Travel SIM include generous EU-wide roaming data and local numbers.",
            scamWatchAlerts = listOf(
                "Decline clipboard 'charity petition' signers and friendship-bracelet weavers around major monuments.",
                "Watch zippered bags tightly on crowded Metro Line 1, RER B airport trains, and station platforms.",
                "Only buy museum passes on official websites—avoid street ticket resellers."
            ),
            safetyBriefing = "Stay vigilant for pickpockets around Eiffel Tower, Louvre, and Gare du Nord; keep passport copies in hotel safes.",
            culturalDos = listOf(
                "Always open every shop or cafe interaction with a polite 'Bonjour' (or 'Bonsoir' after 6 PM).",
                "Keep voices conversational in bistros and linger—rushing a meal is uncommon.",
                "Dress smart-casual when visiting galleries, cathedrals, and fine restaurants."
            ),
            culturalDonts = listOf(
                "Don't jump straight into English questions without greeting first.",
                "Don't touch produce at open-air markets unless the vendor invites you to.",
                "Don't leave phones or wallets resting on outdoor sidewalk café tables."
            )
        ),
        "TH" to CitySafetyAndTransitGuide(
            countryCode = "TH",
            tapWaterSafety = TapWaterSafety.BOTTLED_ONLY,
            tapWaterNote = "Use sealed bottled water or filtered dispensers (widely available at 7-Eleven); commercial bagged ice is normally factory-filtered.",
            rideHailingApps = listOf("Grab", "Bolt", "InDrive"),
            transitCardsAndTips = "Use Bangkok BTS Skytrain Rabbit Card & MRT contactless Visa/Mastercard tap to bypass heavy rush-hour traffic.",
            simAndEsimGuidance = "AIS and TrueMove H tourist SIMs/eSIMs deliver fast 5G across Bangkok, Chiang Mai, and islands.",
            scamWatchAlerts = listOf(
                "Ignore strangers claiming the Grand Palace or Wat Pho is 'closed for a royal ceremony' offering cheap tuk-tuk gem tours.",
                "Insist on metered taxis ('meter, please') or book via Grab/Bolt for transparent fares.",
                "Photograph any rental motorbike thoroughly before riding to prevent unfair damage claims."
            ),
            safetyBriefing = "Warm, hospitable travel hub—hydrate well in tropical heat and wear helmets when riding scooters.",
            culturalDos = listOf(
                "Greet with a polite 'Wai' (palms pressed together) and warm smile.",
                "Cover shoulders and knees and remove footwear when entering Buddhist temples.",
                "Show deep respect toward royal imagery and sacred statues."
            ),
            culturalDonts = listOf(
                "Don't touch anyone's head or point your feet toward people or Buddha images.",
                "Don't raise your voice or show visible anger—staying calm ('jai yen') solves issues faster.",
                "Don't step on Thai currency notes or coins."
            )
        ),
        "AE" to CitySafetyAndTransitGuide(
            countryCode = "AE",
            tapWaterSafety = TapWaterSafety.FILTER_ADVISED,
            tapWaterNote = "Desalinated municipal water is treated, though most residents and travelers prefer filtered or bottled water for taste.",
            rideHailingApps = listOf("Careem", "Uber", "DTC App"),
            transitCardsAndTips = "Pick up a Dubai Nol Silver Card (or Abu Dhabi Hafilat Card) for Metro, trams, buses, and water ferries.",
            simAndEsimGuidance = "Complimentary tourist starter SIMs from Du/Etisalat are often issued at immigration; top up data or use travel eSIM.",
            scamWatchAlerts = listOf(
                "Use official RTA taxis or Careem/Uber; decline unmarked luxury car offers at airport exits.",
                "Verify desert safari and dhow cruise operators via licensed tourism portals.",
                "Beware of counterfeit designer goods pushed in back-alley souk rooms."
            ),
            safetyBriefing = "Exceptionally low violent crime; strictly observe local public conduct, photography, and medication import rules.",
            culturalDos = listOf(
                "Dress respectfully in malls, heritage districts, and mosques (modest attire).",
                "Check UAE restricted-medicine lists before packing prescription painkillers or sedatives.",
                "Use your right hand for handshakes, coffee cups, and exchanging items."
            ),
            culturalDonts = listOf(
                "Don't photograph government buildings, security staff, or strangers without explicit permission.",
                "Don't eat or drink openly in public spaces during Ramadan fasting hours.",
                "Don't engage in public displays of affection or profane gestures."
            )
        ),
        "DE" to CitySafetyAndTransitGuide(
            countryCode = "DE",
            tapWaterSafety = TapWaterSafety.SAFE,
            tapWaterNote = "German tap water is among the most rigorously tested in Europe and completely safe everywhere.",
            rideHailingApps = listOf("FREE NOW", "Uber", "Bolt"),
            transitCardsAndTips = "Use the DB Navigator app for ICE trains and regional Deutschlandticket; validate paper S-Bahn/U-Bahn tickets before boarding.",
            simAndEsimGuidance = "Telekom, Vodafone, and O2 offer EU-roaming eSIMs; note local SIM registration requires quick passport ID check.",
            scamWatchAlerts = listOf(
                "Watch for plainclothes transit inspectors—unvalidated or expired tickets trigger immediate €60 fines.",
                "Ignore cup-and-ball street gambling games near major tourist bridges.",
                "Carry some euro cash as smaller bakeries, kiosks, and traditional beer gardens may still be cash-only."
            ),
            safetyBriefing = "Very safe urban infrastructure; respect cycling lanes carefully when walking on city sidewalks.",
            culturalDos = listOf(
                "Be punctual for trains, tours, and business meetings.",
                "Wait for the green pedestrian signal ('Ampelmann') even on empty streets.",
                "Carry a reusable shopping bag and return Pfand deposit bottles."
            ),
            culturalDonts = listOf(
                "Don't walk inside red-paved bicycle lanes—cyclists move fast.",
                "Don't expect retail stores or supermarkets to be open on Sundays (Ruhetag).",
                "Don't make loud noise in residential areas on Sundays or after 10 PM."
            )
        ),
        "IT" to CitySafetyAndTransitGuide(
            countryCode = "IT",
            tapWaterSafety = TapWaterSafety.SAFE,
            tapWaterNote = "Tap water and historic street drinking fountains ('nasoni' in Rome) flow with fresh, potable mountain water.",
            rideHailingApps = listOf("FREE NOW", "itTaxi", "Uber Black"),
            transitCardsAndTips = "Tap contactless cards on Rome/Milan metros; ALWAYS validate regional Trenitalia paper tickets in green/yellow platform machines.",
            simAndEsimGuidance = "TIM, Vodafone IT, and Iliad offer tourist eSIMs with EU roaming; airport booths are quick to activate.",
            scamWatchAlerts = listOf(
                "Decline 'free' roses or bracelets offered near Colosseum, Duomo, or Spanish Steps.",
                "Keep valuables zipped tightly on Rome Bus 64, Termini Station, and crowded Vaporetto boats.",
                "Avoid unofficial 'skip-the-line' touts outside Vatican/Uffizi—book official timed slots."
            ),
            safetyBriefing = "Watch for ZTL restricted driving zones in historic centers to avoid heavy automatic camera fines.",
            culturalDos = listOf(
                "Greet with 'Buongiorno' / 'Buonasera' and cover shoulders & knees inside churches.",
                "Note the 'coperto' (table cover charge) listed on menus—it is standard and legal.",
                "Enjoy espresso standing at the coffee bar ('al banco') for local pricing."
            ),
            culturalDonts = listOf(
                "Don't sit on historic monument steps or dip hands/feet into historic fountains (fines apply).",
                "Don't board regional trains without validating paper tickets first.",
                "Don't leave bags hanging on the back of outdoor patio chairs."
            )
        ),
        "SG" to CitySafetyAndTransitGuide(
            countryCode = "SG",
            tapWaterSafety = TapWaterSafety.SAFE,
            tapWaterNote = "Singapore PUB tap water exceeds WHO drinking standards straight from the tap.",
            rideHailingApps = listOf("Grab", "Gojek", "Zig (ComfortDelGro)", "Tada"),
            transitCardsAndTips = "Tap Visa/Mastercard/Apple/Google Pay directly on MRT and bus readers via SimplyGo—no separate card needed.",
            simAndEsimGuidance = "Singtel, StarHub, and M1 tourist eSIMs activate instantly at Changi Airport with blazing 5G.",
            scamWatchAlerts = listOf(
                "Stick to official Changi Taxi queues or Grab rather than unauthorized terminal touts.",
                "Verify electronics warranties and full pricing at Sim Lim Square before paying.",
                "Be mindful of strict customs bans (chewing gum import, e-vaporizers, littering)."
            ),
            safetyBriefing = "One of the world's safest cities day and night; dress light for equatorial humidity and strong indoor AC.",
            culturalDos = listOf(
                "Return your dining tray at hawker centers and food courts (legally required).",
                "Notice tissue packets placed on hawker seats—that marks a 'chope' (reserved) seat.",
                "Stand on the left of MRT escalators and allow passengers to exit first."
            ),
            culturalDonts = listOf(
                "Don't eat, drink, or carry pungent durian fruit inside MRT trains or stations (heavy fines).",
                "Don't jaywalk within 50 meters of a pedestrian crossing or smoke outside designated yellow boxes.",
                "Don't import vapes or chew gum in public transit."
            )
        ),
        "AU" to CitySafetyAndTransitGuide(
            countryCode = "AU",
            tapWaterSafety = TapWaterSafety.SAFE,
            tapWaterNote = "Municipal tap water across Australian cities and towns is clean and safe to drink.",
            rideHailingApps = listOf("Uber", "DiDi", "Ola", "13cabs"),
            transitCardsAndTips = "Tap contactless cards on Sydney Opal ferries/trains; grab a Myki card for Melbourne trams (Free Tram Zone in CBD).",
            simAndEsimGuidance = "Telstra offers the widest rural/outback coverage; Optus and Vodafone work great in metro coastal areas.",
            scamWatchAlerts = listOf(
                "Declare ALL food, wooden items, and muddy hiking boots at biosecurity customs—strict instant fines apply.",
                "Swim strictly between red-and-yellow patrolled surf flags to avoid dangerous rip currents.",
                "Confirm metered airport taxi fares or use rideshare pickup zones."
            ),
            safetyBriefing = "Very safe urban areas; UV index is extreme—wear SPF 50+ sunscreen, sunglasses, and hat daily.",
            culturalDos = listOf(
                "Swim only between lifeguard flags and check bushfire/weather alerts before road trips.",
                "Keep left on footpaths, escalators, and highways.",
                "Use relaxed, friendly greetings ('G'day', 'No worries')—egalitarian culture."
            ),
            culturalDonts = listOf(
                "Don't underestimate outback driving distances or dusk wildlife crossings (kangaroos).",
                "Don't skip declaring snacks or fruit at airport quarantine.",
                "Don't feel pressured to tip heavily—hospitality wages are included."
            )
        ),
        "KR" to CitySafetyAndTransitGuide(
            countryCode = "KR",
            tapWaterSafety = TapWaterSafety.SAFE,
            tapWaterNote = "Seoul Arisu municipal water is treated to potable standards; filtered dispensers are also everywhere in cafes and hotels.",
            rideHailingApps = listOf("Kakao T", "Uber (UT)", "Tada"),
            transitCardsAndTips = "Load a T-money or Climate Card at any convenience store; install Naver Map or KakaoMap (far more detailed than Google Maps locally).",
            simAndEsimGuidance = "KT, SK Telecom, and LG U+ offer unlimited 5G tourist eSIMs at Incheon Airport with optional Korean voice numbers.",
            scamWatchAlerts = listOf(
                "Use Kakao T or Uber (UT) instead of unmarked black vans outside nightlife hubs.",
                "Check seafood market weight/prep fees upfront before ordering.",
                "Use official airport AREX trains or limousine buses for fixed-rate transfers."
            ),
            safetyBriefing = "Exceptionally safe day and night with fast emergency response; download Emergency Ready App for localized alerts.",
            culturalDos = listOf(
                "Pass and receive cards, money, or drinks using two hands as a sign of respect.",
                "Remove shoes when entering homes and floor-seated restaurants.",
                "Yield pink priority seats on subways for elderly and expectant passengers."
            ),
            culturalDonts = listOf(
                "Don't tip at restaurants or taxis—it is not customary and can cause confusion.",
                "Don't stick chopsticks upright in rice bowls or blow your nose loudly at the dining table.",
                "Don't speak loudly on subway cars."
            )
        )
    )

    fun guideFor(country: CountryInfo): CitySafetyAndTransitGuide {
        val code = country.code.uppercase(Locale.US)
        curated[code]?.let { return it }

        val continent = WorldQuizEngine.continentOf(country)
        val isSafeWaterRegion = code in setOf(
            "CA", "NZ", "CH", "NL", "SE", "NO", "DK", "FI", "IS", "AT", "BE", "LU", "IE",
            "ES", "PT", "GR", "CZ", "PL", "SI", "HR", "EE", "LV", "LT", "IL", "CL", "UY", "CR", "HK", "TW"
        )
        val isFilterRegion = code in setOf(
            "MX", "BR", "AR", "CO", "PE", "ZA", "TR", "MY", "QA", "SA", "OM", "KW", "BH", "CN", "HU", "RO", "BG"
        )
        val waterSafety = when {
            isSafeWaterRegion -> TapWaterSafety.SAFE
            isFilterRegion -> TapWaterSafety.FILTER_ADVISED
            else -> TapWaterSafety.BOTTLED_ONLY
        }
        val waterNote = when (waterSafety) {
            TapWaterSafety.SAFE -> "Municipal tap water in ${country.capitalCity} is generally treated to potable drinking standards."
            TapWaterSafety.FILTER_ADVISED -> "Use hotel-filtered, boiled, or sealed bottled water in ${country.name} to avoid traveler stomach upset."
            TapWaterSafety.BOTTLED_ONLY -> "Drink factory-sealed bottled or UV-purified water across ${country.name} and avoid unverified street ice."
        }
        val apps = when (continent) {
            "Europe" -> listOf("Uber", "Bolt", "FREE NOW")
            "Asia" -> listOf("Grab", "Uber", "InDrive")
            "North America" -> listOf("Uber", "Lyft", "InDrive")
            "South America" -> listOf("Uber", "Cabify", "InDrive")
            "Africa" -> listOf("Uber", "Bolt", "InDrive")
            else -> listOf("Uber", "DiDi", "Local Radio Taxi")
        }
        return CitySafetyAndTransitGuide(
            countryCode = code,
            tapWaterSafety = waterSafety,
            tapWaterNote = waterNote,
            rideHailingApps = apps,
            transitCardsAndTips = "Purchase official airport rail/bus passes or top-up metro cards in ${country.capitalCity}; avoid paying cash to unofficial platform brokers.",
            simAndEsimGuidance = "Pre-install an international travel eSIM before landing or purchase a verified carrier SIM at the ${country.capitalCity} airport arrival hall with your passport.",
            scamWatchAlerts = listOf(
                "Use official airport taxi dispatch desks or app-based rides (${apps.first()}) with upfront fare estimates.",
                "Keep valuables in front zipped pockets in busy transit hubs and open-air markets.",
                "Confirm total prices, currency, and taxes before accepting tours, currency exchanges, or street services."
            ),
            safetyBriefing = "Keep offline copies of your passport, emergency numbers, and embassy address in ${country.capitalCity}; monitor TriGlobe severe weather & news alerts.",
            culturalDos = listOf(
                "Learn 'hello', 'please', and 'thank you' in the local language—it unlocks warm hospitality.",
                "Dress respectfully when entering places of worship, civic buildings, or heritage districts.",
                "Ask permission before taking close-up portraits of locals or vendors."
            ),
            culturalDonts = listOf(
                "Don't flash large amounts of cash or leave electronics unattended on cafe tables.",
                "Don't photograph military, border, or sensitive government facilities.",
                "Don't skip local etiquette cues—observe how residents greet, queue, and dine."
            )
        )
    }
}
