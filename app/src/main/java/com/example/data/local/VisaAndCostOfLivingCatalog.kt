package com.example.data.local

import com.example.data.remote.CurrencyAndHazardRemoteSource
import java.util.Locale

data class VisaEntryGuide(
    val passportCountryCode: String,
    val destinationCountryCode: String,
    val destinationName: String,
    val entryStatus: String,
    val maxStayLabel: String,
    val passportValidityRule: String,
    val customsDutyFreeNote: String,
    val currencyDeclarationLimit: String,
    val healthAndVaccinationNote: String,
    val embassyHotlineTip: String
)

data class CostOfLivingAndTippingGuide(
    val countryCode: String,
    val countryName: String,
    val currencyCode: String,
    val budgetMealUsd: Double,
    val midRangeDinnerUsd: Double,
    val coffeeUsd: Double,
    val airportTransitUsd: Double,
    val dailyEsimDataUsd: Double,
    val midHotelNightUsd: Double,
    val restaurantTippingRule: String,
    val taxiTippingRule: String,
    val hotelAndGuideTippingRule: String,
    val paymentAndBargainingNote: String
)

/**
 * Offline-first global Visa/Entry/Customs quick-guide and Cost-of-Living / Tipping Etiquette catalog
 * covering all 195 world countries with live FX conversion support.
 */
object VisaAndCostOfLivingCatalog {

    private val SCHENGEN_CODES = setOf(
        "AT", "BE", "HR", "CZ", "DK", "EE", "FI", "FR", "DE", "GR", "HU", "IS",
        "IT", "LV", "LI", "LT", "LU", "MT", "NL", "NO", "PL", "PT", "SK", "SI", "ES", "SE", "CH"
    )

    private val VISA_WAIVER_PASSPORTS = setOf(
        "US", "CA", "GB", "AU", "NZ", "JP", "KR", "SG", "DE", "FR", "IT", "ES", "NL", "SE", "CH", "AE"
    )

    fun visaGuide(passportCode: String, destination: CountryInfo): VisaEntryGuide {
        val home = passportCode.uppercase(Locale.US)
        val dest = destination.code.uppercase(Locale.US)

        if (home == dest) {
            return VisaEntryGuide(
                passportCountryCode = home,
                destinationCountryCode = dest,
                destinationName = destination.name,
                entryStatus = "Domestic / Citizen Entry",
                maxStayLabel = "Unlimited stay",
                passportValidityRule = "Valid national ID or domestic passport accepted for internal flights.",
                customsDutyFreeNote = "No international customs declaration for domestic travel.",
                currencyDeclarationLimit = "Standard domestic banking & cash limits apply.",
                healthAndVaccinationNote = "Routine domestic health coverage applies.",
                embassyHotlineTip = "Use local emergency services (${EmergencyToolkitCatalog.profileFor(destination).policeNumber})."
            )
        }

        if (home in SCHENGEN_CODES && dest in SCHENGEN_CODES) {
            return VisaEntryGuide(
                passportCountryCode = home,
                destinationCountryCode = dest,
                destinationName = destination.name,
                entryStatus = "Freedom of Movement (Schengen)",
                maxStayLabel = "Open stay (register > 90 days)",
                passportValidityRule = "Valid national ID card or passport.",
                customsDutyFreeNote = "EU internal personal-use allowances apply; declare cash >= €10,000 crossing external borders.",
                currencyDeclarationLimit = "€10,000 when entering/leaving EU external border",
                healthAndVaccinationNote = "Carry EHIC / GHIC card for reciprocal emergency care.",
                embassyHotlineTip = "Dial 112 across all EU/Schengen countries."
            )
        }

        val (status, stay, validity, customs, cashLimit, health) = when (dest) {
            "US" -> {
                val isVwp = home in setOf("GB", "JP", "KR", "SG", "AU", "NZ", "DE", "FR", "IT", "ES", "NL", "SE", "CH")
                Tuple6(
                    if (home == "CA") "Visa-Free (Canadian Citizen)" else if (isVwp) "ESTA Electronic Authorization" else "B1/B2 Embassy Visa Required",
                    if (home == "CA") "Up to 180 days" else "Up to 90 days (ESTA) / 180 days (B1/B2)",
                    "Valid for duration of stay (6-month club exemptions apply)",
                    "1L alcohol, 200 cigarettes, $800 goods; strict USDA agricultural/food declaration.",
                    "$10,000 USD (FinCEN 105 form required)",
                    "Comprehensive travel medical insurance strongly advised."
                )
            }
            "IN" -> Tuple6(
                if (home in setOf("NP", "BT")) "Visa-Free" else "India e-Visa (Online)",
                "30 days / 1-year / 5-year e-Tourist options",
                "At least 6 months validity + 2 blank passport pages",
                "2L alcohol, ₹50,000 duty-free personal goods; declare drones & satellite phones.",
                "$5,000 cash or $10,000 total currency/notes",
                "Routine vaccines + Hepatitis A & Typhoid recommended; Yellow Fever cert if arriving from endemic zone."
            )
            "JP" -> Tuple6(
                if (home in VISA_WAIVER_PASSPORTS) "Visa-Free (Short Stay)" else "Japan eVISA / Embassy Visa",
                "Up to 90 days (Visa-Free) / 15–30 days (eVISA)",
                "Valid for entire duration of stay",
                "3 bottles alcohol, 200 cigarettes, ¥200,000 goods; strict rules on OTC cold meds (pseudoephedrine/codeine).",
                "¥1,000,000 JPY equivalent",
                "Use Visit Japan Web QR for fast immigration & customs clearance."
            )
            "GB" -> Tuple6(
                if (home in VISA_WAIVER_PASSPORTS) "UK ETA (Electronic Travel Auth)" else "UK Standard Visitor Visa",
                "Up to 6 months",
                "Valid for duration of stay",
                "4L spirits or 18L wine, 200 cigarettes, £390 goods.",
                "£10,000 GBP equivalent",
                "Routine vaccinations; travel medical insurance recommended for non-residents."
            )
            "AE" -> Tuple6(
                if (home in VISA_WAIVER_PASSPORTS) "Visa on Arrival (Free)" else if (home == "IN") "14-Day VoA (with US/UK/EU visa) or e-Visa" else "UAE e-Visa Required",
                "30 to 90 days (nationality dependent)",
                "Minimum 6 months remaining validity",
                "4L alcohol, 400 cigarettes; carry doctor's prescription for controlled medications.",
                "AED 60,000 (~$16,300 USD)",
                "Check UAE MOHAP restricted medication list before flying."
            )
            "SG" -> Tuple6(
                if (home in VISA_WAIVER_PASSPORTS) "Visa-Free + SG Arrival Card" else "e-Visa + SG Arrival Card",
                "30 to 90 days",
                "Minimum 6 months validity",
                "Zero duty-free tobacco allowance; strict ban on chewing gum & e-cigarettes/vapes.",
                "SGD 20,000 equivalent",
                "Submit free SG Arrival Card online within 3 days before landing."
            )
            "TH", "ID", "VN", "MY", "LK", "MV" -> Tuple6(
                if (home in VISA_WAIVER_PASSPORTS || home == "IN") "Visa-Free / e-Visa / VoA" else "e-Visa / Visa on Arrival",
                "30 to 60 days",
                "Minimum 6 months validity + proof of onward flight",
                "1L alcohol, 200 cigarettes; declare high-value electronics & drones.",
                "$10,000 USD equivalent",
                "Routine vaccines + mosquito bite protection recommended."
            )
            else -> {
                val isSchengenDest = dest in SCHENGEN_CODES
                if (isSchengenDest) {
                    Tuple6(
                        if (home in VISA_WAIVER_PASSPORTS) "Visa-Free (Schengen 90/180)" else "Schengen C-Type Visa Required",
                        "90 days within any 180-day period",
                        "Valid 3+ months beyond departure & issued within last 10 years",
                        "1L spirits, 200 cigarettes, €430 air traveler allowance.",
                        "€10,000 EUR equivalent",
                        "Schengen visa applicants require €30,000 medical coverage."
                    )
                } else {
                    Tuple6(
                        if (home in VISA_WAIVER_PASSPORTS) "Visa-Free / e-Visa (Verify Official Portal)" else "e-Visa or Embassy Visa",
                        "30 to 90 days (typical tourist entry)",
                        "Minimum 6 months validity + 2 blank pages",
                        "Standard 1L alcohol, 200 cigarettes, personal-use goods; declare cash & restricted items.",
                        "$10,000 USD equivalent",
                        "Check WHO & destination health advisories prior to departure."
                    )
                }
            }
        }

        val emergency = EmergencyToolkitCatalog.profileFor(destination)
        return VisaEntryGuide(
            passportCountryCode = home,
            destinationCountryCode = dest,
            destinationName = destination.name,
            entryStatus = status,
            maxStayLabel = stay,
            passportValidityRule = validity,
            customsDutyFreeNote = customs,
            currencyDeclarationLimit = cashLimit,
            healthAndVaccinationNote = health,
            embassyHotlineTip = "${emergency.embassyGuidance} • Police ${emergency.policeNumber}"
        )
    }

    fun costAndTippingGuide(country: CountryInfo): CostOfLivingAndTippingGuide {
        val code = country.code.uppercase(Locale.US)
        val currency = CurrencyAndHazardRemoteSource.currencyForCountry(code)
        return when (code) {
            "IN" -> CostOfLivingAndTippingGuide(
                code, country.name, currency,
                budgetMealUsd = 3.0, midRangeDinnerUsd = 14.0, coffeeUsd = 2.0,
                airportTransitUsd = 6.0, dailyEsimDataUsd = 1.2, midHotelNightUsd = 55.0,
                restaurantTippingRule = "5–10% if a service charge is not already added to the bill.",
                taxiTippingRule = "Not required; round up fare for helpful drivers.",
                hotelAndGuideTippingRule = "₹100–200 for porters; ₹300–500/day for private guides.",
                paymentAndBargainingNote = "UPI & cards are ubiquitous in cities; carry small INR notes for street vendors & autos. Polite bargaining is common in local bazaars."
            )
            "US" -> CostOfLivingAndTippingGuide(
                code, country.name, currency,
                budgetMealUsd = 16.0, midRangeDinnerUsd = 55.0, coffeeUsd = 5.5,
                airportTransitUsd = 38.0, dailyEsimDataUsd = 4.5, midHotelNightUsd = 175.0,
                restaurantTippingRule = "15–20% is standard for sit-down service (18–22% in major metros).",
                taxiTippingRule = "10–15% for taxis and rideshares.",
                hotelAndGuideTippingRule = "$2–5 per bag for bellhops; $3–5/night for housekeeping.",
                paymentAndBargainingNote = "Tap-to-pay cards accepted nearly everywhere; listed prices exclude local sales tax. Fixed prices (no bargaining)."
            )
            "JP" -> CostOfLivingAndTippingGuide(
                code, country.name, currency,
                budgetMealUsd = 8.0, midRangeDinnerUsd = 30.0, coffeeUsd = 3.5,
                airportTransitUsd = 18.0, dailyEsimDataUsd = 3.0, midHotelNightUsd = 115.0,
                restaurantTippingRule = "Do NOT tip — tipping is not customary and staff may chase you to return extra cash.",
                taxiTippingRule = "No tipping; fares are metered and exact.",
                hotelAndGuideTippingRule = "No tipping at standard hotels; service fee included at ryokans.",
                paymentAndBargainingNote = "IC cards (Suica/PASMO) & contactless work widely, but keep ¥5,000–10,000 cash for shrines and ramen counters. Fixed prices."
            )
            "GB" -> CostOfLivingAndTippingGuide(
                code, country.name, currency,
                budgetMealUsd = 14.0, midRangeDinnerUsd = 48.0, coffeeUsd = 4.5,
                airportTransitUsd = 22.0, dailyEsimDataUsd = 3.0, midHotelNightUsd = 155.0,
                restaurantTippingRule = "10–12.5% discretionary service charge often included; skip extra tip if already on bill.",
                taxiTippingRule = "Round up to nearest pound or 10% for black cabs.",
                hotelAndGuideTippingRule = "£1–2 per bag for porters; optional for housekeeping.",
                paymentAndBargainingNote = "Contactless tap works on London Tube/buses and nearly all shops; very few places require cash."
            )
            "FR", "DE", "IT", "ES", "NL" -> CostOfLivingAndTippingGuide(
                code, country.name, currency,
                budgetMealUsd = 13.0, midRangeDinnerUsd = 42.0, coffeeUsd = 3.8,
                airportTransitUsd = 16.0, dailyEsimDataUsd = 2.8, midHotelNightUsd = 135.0,
                restaurantTippingRule = "Service is included by law; leave 5–10% or round up for standout service.",
                taxiTippingRule = "Round up to the nearest €1–2.",
                hotelAndGuideTippingRule = "€1–2 per bag for porters; €5–10 for full-day tour guides.",
                paymentAndBargainingNote = "Cards widely accepted; carry €20–30 cash for small bakeries, markets, and rural cafes. Fixed pricing."
            )
            "AE" -> CostOfLivingAndTippingGuide(
                code, country.name, currency,
                budgetMealUsd = 10.0, midRangeDinnerUsd = 42.0, coffeeUsd = 5.0,
                airportTransitUsd = 18.0, dailyEsimDataUsd = 4.0, midHotelNightUsd = 145.0,
                restaurantTippingRule = "10–15% if service charge is not already included.",
                taxiTippingRule = "Round up to nearest AED 5–10.",
                hotelAndGuideTippingRule = "AED 10–20 for porters and valet.",
                paymentAndBargainingNote = "Cards accepted everywhere in malls & taxis; respectful bargaining is expected in traditional gold/spice souks."
            )
            "SG" -> CostOfLivingAndTippingGuide(
                code, country.name, currency,
                budgetMealUsd = 6.0, midRangeDinnerUsd = 35.0, coffeeUsd = 4.2,
                airportTransitUsd = 14.0, dailyEsimDataUsd = 2.5, midHotelNightUsd = 160.0,
                restaurantTippingRule = "Not expected; most restaurants add 10% service charge + GST.",
                taxiTippingRule = "Not required; metered fares.",
                hotelAndGuideTippingRule = "Optional SGD 2–5 for porters.",
                paymentAndBargainingNote = "Contactless works on MRT & malls; bring small SGD bills for neighborhood hawker centers."
            )
            else -> {
                val highIncome = code in setOf("AU", "CA", "CH", "NO", "DK", "SE", "NZ", "IE", "IS", "KR")
                CostOfLivingAndTippingGuide(
                    code, country.name, currency,
                    budgetMealUsd = if (highIncome) 14.0 else 5.5,
                    midRangeDinnerUsd = if (highIncome) 46.0 else 20.0,
                    coffeeUsd = if (highIncome) 4.5 else 2.5,
                    airportTransitUsd = if (highIncome) 22.0 else 9.0,
                    dailyEsimDataUsd = if (highIncome) 3.5 else 1.8,
                    midHotelNightUsd = if (highIncome) 145.0 else 65.0,
                    restaurantTippingRule = if (highIncome) "5–10% or round up if service is not included." else "5–10% appreciated in tourist restaurants.",
                    taxiTippingRule = "Round up fare or confirm metered/app price before riding.",
                    hotelAndGuideTippingRule = "Small local cash tip for porters and private guides.",
                    paymentAndBargainingNote = if (highIncome) "Cards widely accepted; fixed prices in retail." else "Use cards at hotels/malls and local cash at street markets where friendly bargaining is common."
                )
            }
        }
    }

    private data class Tuple6<A, B, C, D, E, F>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
        val fifth: E,
        val sixth: F
    )
}
