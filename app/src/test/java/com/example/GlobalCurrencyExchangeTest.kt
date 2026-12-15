package com.example

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.CountryCatalog
import com.example.data.local.WorldClockEntity
import com.example.data.remote.CurrencyAndHazardRemoteSource
import com.example.data.remote.CurrencyRatesSnapshot
import com.example.data.remote.CurrencyTrendSeries
import com.example.ui.components.GlobalCurrencyExchangeCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GlobalCurrencyExchangeTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `parses open exchange rate and frankfurter payloads and computes accurate cross rates`() {
        val openErPayload = """
            {
              "result": "success",
              "base_code": "USD",
              "time_last_update_utc": "Sun, 13 Dec 2026 00:00:01 +0000",
              "rates": {
                "USD": 1,
                "EUR": 0.92,
                "GBP": 0.78,
                "JPY": 150.0,
                "INR": 84.5,
                "AED": 3.6725,
                "SGD": 1.34
              }
            }
        """.trimIndent()

        val snap = CurrencyAndHazardRemoteSource.parseExchangeRatesJson(openErPayload, "USD")
        assertEquals("USD", snap.baseCurrency)
        assertTrue(snap.providerName.contains("ExchangeRate-API"))
        assertEquals(84.5, snap.rates["INR"] ?: 0.0, 0.0001)
        assertEquals(3.6725, snap.rates["AED"] ?: 0.0, 0.0001)

        // Direct conversion: 100 USD -> 15000 JPY
        assertEquals(
            15_000.0,
            CurrencyAndHazardRemoteSource.convertAmount(100.0, "USD", "JPY", snap),
            0.01
        )
        // Cross conversion without network round-trip: 92 EUR -> 8450 INR
        assertEquals(
            8_450.0,
            CurrencyAndHazardRemoteSource.convertAmount(92.0, "EUR", "INR", snap),
            0.05
        )

        // Rebasing snapshot to EUR
        val eurRebased = CurrencyAndHazardRemoteSource.rebaseSnapshot(snap, "EUR")
        assertEquals("EUR", eurRebased.baseCurrency)
        assertEquals(1.0, eurRebased.rates["EUR"] ?: 0.0, 0.0001)
        assertEquals(1.0 / 0.92, eurRebased.rates["USD"] ?: 0.0, 0.0001)

        // Frankfurter 7-day trend series parsing
        val frankfurterTrendJson = """
            {
              "amount": 1.0,
              "base": "USD",
              "start_date": "2026-12-03",
              "end_date": "2026-12-12",
              "rates": {
                "2026-12-03": { "JPY": 148.0 },
                "2026-12-08": { "JPY": 149.2 },
                "2026-12-12": { "JPY": 150.96 }
              }
            }
        """.trimIndent()
        val series = CurrencyAndHazardRemoteSource.parseFrankfurterTimeSeriesJson(
            frankfurterTrendJson,
            "USD",
            "JPY"
        )
        assertEquals(3, series.points.size)
        assertEquals(2.0, series.pctChange7d, 0.01)
    }

    @Test
    fun `all 250 countries resolve valid ISO-4217 currencies and encrypted offline FX cache rebases cleanly`() {
        assertEquals("USD", CurrencyAndHazardRemoteSource.currencyForCountry("US"))
        assertEquals("INR", CurrencyAndHazardRemoteSource.currencyForCountry("IN"))
        assertEquals("JPY", CurrencyAndHazardRemoteSource.currencyForCountry("JP"))
        assertEquals("AED", CurrencyAndHazardRemoteSource.currencyForCountry("AE"))
        assertEquals("SAR", CurrencyAndHazardRemoteSource.currencyForCountry("SA"))
        assertEquals("ARS", CurrencyAndHazardRemoteSource.currencyForCountry("AR"))
        assertEquals("NGN", CurrencyAndHazardRemoteSource.currencyForCountry("NG"))
        assertEquals("VND", CurrencyAndHazardRemoteSource.currencyForCountry("VN"))
        assertEquals("EGP", CurrencyAndHazardRemoteSource.currencyForCountry("EG"))
        assertEquals("EUR", CurrencyAndHazardRemoteSource.currencyForCountry("DE"))
        assertEquals("GBP", CurrencyAndHazardRemoteSource.currencyForCountry("GB"))

        CountryCatalog.countries.forEach { c ->
            val curr = CurrencyAndHazardRemoteSource.currencyForCountry(c.code)
            assertEquals("Country ${c.code} (${c.name}) invalid currency $curr", 3, curr.length)
        }

        val context = ApplicationProvider.getApplicationContext<Context>()
        val liveSnap = CurrencyRatesSnapshot(
            baseCurrency = "USD",
            dateLabel = "2026-12-13",
            rates = mapOf("USD" to 1.0, "INR" to 84.0, "EUR" to 0.92, "JPY" to 150.0),
            fetchedAtMillis = 1_765_000_000_000L,
            providerName = "ExchangeRate-API (160+ Currencies)"
        )
        CurrencyAndHazardRemoteSource.persistEncryptedRatesCache(context, liveSnap)

        val rebasedOffline = CurrencyAndHazardRemoteSource.loadCachedRates(context, requestedBase = "EUR")
        assertNotNull(rebasedOffline)
        assertTrue(rebasedOffline!!.isFromCache)
        assertEquals("EUR", rebasedOffline.baseCurrency)
        assertEquals(84.0 / 0.92, rebasedOffline.rates["INR"] ?: 0.0, 0.001)
    }

    @Test
    fun `global currency exchange card syncs with regional hub and pinned world clocks interactively`() {
        val japanHub = CountryCatalog.byCode("JP")
        val pinnedClocks = listOf(
            WorldClockEntity(
                zoneId = "Europe/London",
                countryCode = "GB",
                countryName = "United Kingdom",
                cityName = "London",
                latitude = 51.5,
                longitude = -0.12
            )
        )
        val snapshot = CurrencyRatesSnapshot(
            baseCurrency = "USD",
            dateLabel = "2026-12-13",
            rates = mapOf(
                "USD" to 1.0,
                "JPY" to 150.0,
                "GBP" to 0.78,
                "EUR" to 0.92,
                "INR" to 84.5,
                "SGD" to 1.34,
                "CHF" to 0.88,
                "AUD" to 1.54,
                "CAD" to 1.40,
                "AED" to 3.6725
            ),
            fetchedAtMillis = 1_765_000_000_000L,
            providerName = "ExchangeRate-API (160+ Currencies)",
            isFromCache = false
        )
        val trend = CurrencyTrendSeries(
            baseCurrency = "USD",
            targetCurrency = "JPY",
            points = listOf(148.0, 149.1, 150.0),
            dates = listOf("2026-12-10", "2026-12-11", "2026-12-13"),
            pctChange7d = 1.35
        )

        composeTestRule.setContent {
            MaterialTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    GlobalCurrencyExchangeCard(
                        activeCountry = japanHub,
                        pinnedClocks = pinnedClocks,
                        nowMillis = 1_765_600_000_000L,
                        isOnline = true,
                        initialSnapshot = snapshot,
                        initialTrend = trend
                    )
                }
            }
        }

        // Default target currency matches Regional Hub (Japan -> JPY), 100 USD -> ¥15,000.00 JPY
        composeTestRule.onNodeWithTag("global_currency_exchange_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("currency_converted_result").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("¥15,000.00 JPY").assertIsDisplayed()
        composeTestRule.onNodeWithTag("currency_trend_sparkline").assertIsDisplayed()

        // World Clock & Regional Hub Board displays Hub (JPY) & Pinned Clock (GBP)
        composeTestRule.onNodeWithTag("currency_world_clock_board").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("currency_board_row_JPY").assertIsDisplayed()
        composeTestRule.onNodeWithTag("currency_board_row_GBP").performScrollTo().assertIsDisplayed()

        // Preset 1000 USD -> ¥150,000.00 JPY
        composeTestRule.onNodeWithTag("currency_preset_1000").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("currency_converted_result").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("¥150,000.00 JPY").performScrollTo().assertIsDisplayed()

        // Swap USD <-> JPY -> 1000 JPY -> $6.67 USD
        composeTestRule.onNodeWithTag("currency_swap_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("currency_converted_result").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("$6.67 USD").performScrollTo().assertIsDisplayed()

        // Open global currency search picker and select Singapore Dollar (SGD)
        composeTestRule.onNodeWithTag("currency_to_selector").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("currency_picker_drawer").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("currency_search_input").performTextInput("Singapore")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("currency_pick_SGD").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("currency_converted_result").performScrollTo().assertIsDisplayed()
    }
}
