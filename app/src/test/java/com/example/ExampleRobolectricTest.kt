package com.example

import android.content.Context
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.CachedArticleEntity
import com.example.data.local.GlobalWorldDirectory
import com.example.util.ArticleShareFormat
import com.example.util.ArticleShareHelper
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasTestTag
import com.example.data.local.MeridianDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @get:Rule
  val composeTestRule = createAndroidComposeRule<MainActivity>()

  @Test
  fun `read app name from context matches TriGlobe`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("TriGlobe", appName)
  }

  @Test
  fun `global world directory country and state keys are unique`() {
    val countryCodes = GlobalWorldDirectory.allCountries.map { it.code }
    val duplicateCountries = countryCodes.groupBy { it }.filter { it.value.size > 1 }.keys
    assertTrue("Duplicate country codes found: $duplicateCountries", duplicateCountries.isEmpty())

    GlobalWorldDirectory.allCountries.forEach { country ->
      val states = GlobalWorldDirectory.statesForCountry(country.code)
      val stateCodes = states.map { it.code }
      val dupStates = stateCodes.groupBy { it }.filter { it.value.size > 1 }.keys
      assertTrue("Duplicate state codes in ${country.code}: $dupStates", dupStates.isEmpty())
    }
  }

  @Test
  fun `main activity launches and navigates across all five tabs without crashing`() {
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("bottom_navigation_bar").assertExists()

    composeTestRule.onNodeWithTag("nav_item_explore").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("explore_clocks_list").assertExists()

    composeTestRule.onNodeWithTag("nav_item_saved").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("nav_item_ai_lab").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("ai_tab_1").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("ai_tab_2").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("ai_tab_0").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("nav_item_control").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("control_panel_list").assertExists()

    composeTestRule.onNodeWithTag("nav_item_pulse").performClick()
    composeTestRule.waitForIdle()
  }

  @Test
  fun `world clock converter city search and 12h toggle work without duplicate key crashes`() {
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("nav_item_explore").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("explore_clocks_list")
      .performScrollToNode(hasTestTag("saved_world_clocks_converter_card"))
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("toggle_add_world_clock_city_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("add_city_search_input").performTextInput("wa")
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("toggle_clock_12_24_chip").performClick()
    composeTestRule.waitForIdle()
  }

  @Test
  fun `country and state directory dialog opens and filters cleanly`() {
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("open_country_state_directory_chip").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("directory_search_input").performTextInput("India")
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("directory_close_button").performClick()
    composeTestRule.waitForIdle()
  }

  @Test
  fun `room database persists bookmarked articles and notes reliably`() = runBlocking<Unit> {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val dao = MeridianDatabase.getInstance(context).meridianDao()
    val article = CachedArticleEntity(
      id = "test_room_bookmark_1",
      countryCode = "US",
      title = "Offline Room Persistence Verification",
      summary = "Verifies local bookmarking and offline notes survive queries.",
      offlineBody = "Full offline article text stored in Room SQLite.",
      category = "Technology",
      tagsCsv = "room,offline,us",
      imageUrl = null,
      videoUrl = null,
      sourceName = "TriGlobe QA",
      sourceUrl = "https://example.org/qa/1",
      publishedAtMillis = 1_700_000_000_000L,
      fetchedAtMillis = 1_700_000_000_000L,
      bookmarked = true,
      bookmarkedAtMillis = 1_700_000_000_000L
    )
    dao.upsertArticles(listOf(article))
    dao.updateArticlePersonalNote(article.id, "Saved note verified")
    val saved = dao.observeBookmarkedArticles().first().firstOrNull { it.id == article.id }
    assertEquals("Saved note verified", saved?.personalNote)
    dao.setBookmarkFlag(article.id, false, 0L)
  }

  @Test
  fun `article share payload honors format and personal note toggle`() {
    val article = CachedArticleEntity(
      id = "art_us_1",
      countryCode = "US",
      title = "Ocean Current Telemetry Improves Storm Forecasting",
      summary = "New buoy sensors deliver faster Atlantic hurricane track updates.",
      offlineBody = "Full offline article dispatch with sensor network telemetry details.",
      category = "Weather",
      tagsCsv = "weather,atlantic,us",
      imageUrl = null,
      videoUrl = null,
      sourceName = "Global Weather Desk",
      sourceUrl = "https://example.org/storms/1",
      publishedAtMillis = 1_700_000_000_000L,
      fetchedAtMillis = 1_700_000_000_000L,
      bookmarked = true,
      personalNote = "Check coastal alerts before Friday flight."
    )

    val summaryWithNote = ArticleShareHelper.buildSharePayload(
      article = article,
      format = ArticleShareFormat.SUMMARY_AND_LINK,
      includePersonalNote = true
    )
    assertTrue(summaryWithNote.contains("Ocean Current Telemetry Improves Storm Forecasting"))
    assertTrue(summaryWithNote.contains("https://example.org/storms/1"))
    assertTrue(summaryWithNote.contains("Check coastal alerts before Friday flight."))

    val linkOnlyWithoutNote = ArticleShareHelper.buildSharePayload(
      article = article,
      format = ArticleShareFormat.LINK_ONLY,
      includePersonalNote = false
    )
    assertTrue(linkOnlyWithoutNote.contains("https://example.org/storms/1"))
    assertFalse(linkOnlyWithoutNote.contains("Check coastal alerts before Friday flight."))

    val collectionPayload = ArticleShareHelper.buildBookmarkCollectionPayload(
      articles = listOf(article),
      includeNotes = true
    )
    assertTrue(collectionPayload.contains("TriGlobe Bookmarked Reading List (1 story)"))
    assertTrue(collectionPayload.contains("Note: Check coastal alerts before Friday flight."))
  }

  @Test
  fun `currency mapping and encrypted travel journal vault persist cleanly`() = runBlocking<Unit> {
    assertEquals("INR", com.example.data.remote.CurrencyAndHazardRemoteSource.currencyForCountry("IN"))
    assertEquals("JPY", com.example.data.remote.CurrencyAndHazardRemoteSource.currencyForCountry("JP"))
    assertEquals("EUR", com.example.data.remote.CurrencyAndHazardRemoteSource.currencyForCountry("DE"))

    val context = ApplicationProvider.getApplicationContext<Context>()
    val journalRepo = com.example.data.local.EncryptedJournalRepository(context)
    journalRepo.addEntry("IN", "Mumbai Transit Check", "Confirm airport express schedule.")
    val entries = journalRepo.entriesFlow.first()
    val saved = entries.firstOrNull { it.title == "Mumbai Transit Check" }
    assertTrue("Expected saved travel journal entry", saved != null)
    assertEquals("IN", saved?.countryCode)
    saved?.let { journalRepo.deleteEntry(it.id) }
    val afterDelete = journalRepo.entriesFlow.first()
    assertFalse(afterDelete.any { it.id == saved?.id })
  }

  @Test
  fun `explore global intelligence module and control privacy policy card render cleanly`() {
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("nav_item_explore").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("explore_clocks_list")
      .performScrollToNode(hasTestTag("global_intelligence_expansion_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("tab_encrypted_journal").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("journal_title_input").assertExists()

    composeTestRule.onNodeWithTag("nav_item_control").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("control_panel_list")
      .performScrollToNode(hasTestTag("play_compliance_privacy_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("open_privacy_policy_button").assertExists()
  }

  @Test
  fun `air quality classification, fx alerts, and preflight pack repository persist accurately`() = runBlocking<Unit> {
    assertEquals("Good", com.example.data.remote.CurrencyAndHazardRemoteSource.classifyUsAqi(32).first)
    assertEquals("Moderate", com.example.data.remote.CurrencyAndHazardRemoteSource.classifyUsAqi(75).first)
    assertEquals("Hazardous", com.example.data.remote.CurrencyAndHazardRemoteSource.classifyUsAqi(240).first)

    val aboveRule = com.example.data.local.FxRateAlertRule(
      id = "r1",
      targetCurrency = "INR",
      direction = "ABOVE",
      thresholdRate = 85.0
    )
    assertTrue(aboveRule.matchesRate(85.5))
    assertFalse(aboveRule.matchesRate(84.2))

    val belowRule = com.example.data.local.FxRateAlertRule(
      id = "r2",
      targetCurrency = "EUR",
      direction = "BELOW",
      thresholdRate = 0.90
    )
    assertTrue(belowRule.matchesRate(0.88))
    assertFalse(belowRule.matchesRate(0.92))

    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = com.example.data.local.TravelAlertsAndPackRepository(context)
    repo.addFxAlert("JPY", "ABOVE", 152.5)
    val savedAlert = repo.fxAlertsFlow.first().firstOrNull { it.targetCurrency == "JPY" }
    assertTrue("Expected persisted JPY alert rule", savedAlert != null)
    savedAlert?.let { repo.deleteFxAlert(it.id) }

    val pack = com.example.data.local.PreFlightPackRecord(
      countryCode = "JP",
      countryName = "Japan",
      cityName = "Tokyo",
      articleCount = 14,
      weatherSummary = "18°C • Clear Sky",
      aqiSummary = "US AQI 28 (Good)",
      fxSummary = "1 USD = 151.40 JPY",
      estimatedBytes = 64_000L,
      downloadedAtMillis = 1_700_000_000_000L
    )
    repo.upsertPreFlightPack(pack)
    val packs = repo.preFlightPacksFlow.first()
    assertTrue(packs.any { it.countryCode == "JP" && it.cityName == "Tokyo" })
    repo.removePreFlightPack("JP")
  }

  @Test
  fun `qr briefing encodes bitmap and decodes exact trip payload round trip`() {
    val payload = com.example.util.QrBriefingPayload(
      countryCode = "JP",
      countryName = "Japan",
      capitalCity = "Tokyo",
      zoneId = "Asia/Tokyo",
      temperatureLabel = "19°C",
      conditionLabel = "Clear Sky",
      aqiLabel = "Good (28)",
      fxSummary = "USD / JPY"
    )
    val encoded = com.example.util.QrBriefingHelper.encodePayloadString(payload)
    val bitmap = com.example.util.QrBriefingHelper.generateQrBitmap(encoded, 360)
    assertTrue("QR bitmap should generate non-null matrix", bitmap != null)

    val decoded = com.example.util.QrBriefingHelper.decodeQrFromBitmap(bitmap!!).getOrThrow()
    assertEquals("JP", decoded.countryCode)
    assertEquals("Tokyo", decoded.capitalCity)
    assertEquals("Asia/Tokyo", decoded.zoneId)
    assertEquals("19°C", decoded.temperatureLabel)

    val uriDecoded = com.example.util.QrBriefingHelper
      .decodePayloadString("triglobe://brief?c=IN&city=New+Delhi&tz=Asia%2FKolkata&temp=30%C2%B0C")
      .getOrThrow()
    assertEquals("IN", uriDecoded.countryCode)
    assertEquals("New Delhi", uriDecoded.capitalCity)

    assertTrue(
      "Malformed arbitrary text must be rejected",
      com.example.util.QrBriefingHelper.decodePayloadString("not a valid qr payload").isFailure
    )
  }

  @Test
  fun `explore air quality tab and saved preflight plus qr briefing cards render cleanly`() {
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("nav_item_explore").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("explore_clocks_list")
      .performScrollToNode(hasTestTag("global_intelligence_expansion_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("tab_air_quality").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("nav_item_saved").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("saved_offline_list")
      .performScrollToNode(hasTestTag("preflight_offline_pack_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("download_preflight_pack_button").assertExists()

    composeTestRule.onNodeWithTag("saved_offline_list")
      .performScrollToNode(hasTestTag("qr_briefing_handoff_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("qr_briefing_bitmap_preview").assertExists()
    composeTestRule.onNodeWithTag("share_qr_briefing_button").assertExists()
    composeTestRule.onNodeWithTag("scan_qr_photo_picker_button").assertExists()

    composeTestRule.onNodeWithTag("toggle_qr_paste_importer_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("qr_paste_payload_input")
      .performTextInput("""{"c":"IN","n":"India","city":"New Delhi","tz":"Asia/Kolkata","temp":"31°C"}""")
    composeTestRule.onNodeWithTag("decode_pasted_qr_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("decoded_qr_brief_banner").assertExists()
  }

  @Test
  fun `emergency toolkit catalog resolves numbers plugs and phrases offline`() {
    val jp = com.example.data.local.CountryCatalog.byCode("JP")
    val jpProfile = com.example.data.local.EmergencyToolkitCatalog.profileFor(jp)
    assertEquals("110", jpProfile.policeNumber)
    assertEquals("119", jpProfile.ambulanceNumber)
    assertTrue(jpProfile.plugType.contains("A"))
    assertTrue(jpProfile.phrases.size >= 4)

    val summary = com.example.data.local.EmergencyToolkitCatalog.compactSummary("GB")
    assertTrue(summary.contains("999"))
  }

  @Test
  fun `jet lag coach and sky photography planner compute accurate schedules`() {
    val us = com.example.data.local.CountryCatalog.byCode("US")
    val jp = com.example.data.local.CountryCatalog.byCode("JP")
    val planUsToJp = com.example.util.JetLagAndSkyPlanner.calculateJetLagPlan(
      originCountry = us,
      destinationCountry = jp,
      departureDaysOut = 2,
      nowMillis = 1_700_000_000_000L
    )
    assertTrue(planUsToJp.recoveryDaysEstimate >= 1)
    assertTrue(planUsToJp.dailySchedule.size == 5)

    val sameRegion = com.example.util.JetLagAndSkyPlanner.calculateJetLagPlan(
      originCountry = us,
      destinationCountry = us,
      departureDaysOut = 1,
      nowMillis = 1_700_000_000_000L
    )
    assertEquals(com.example.util.JetLagDirection.MINIMAL, sameRegion.direction)

    val clearWeather = com.example.data.local.WeatherCacheEntity(
      countryCode = "JP",
      cityName = "Tokyo",
      latitude = 35.6762,
      longitude = 139.6503,
      tempCelsius = 21.0,
      feelsLikeCelsius = 21.5,
      weatherCode = 0,
      conditionLabel = "Clear Sky",
      humidityPct = 42,
      windKph = 8.0,
      uvIndex = 7.2,
      severeAlertTitle = null,
      severeAlertSeverity = null,
      hourlyTempsCsv = "18,20,21",
      fetchedAtMillis = 1_700_000_000_000L
    )
    val skyPlan = com.example.util.JetLagAndSkyPlanner.deriveSkyPhotographyAndUvPlan(
      country = jp,
      weather = clearWeather,
      nowMillis = 1_700_000_000_000L
    )
    assertTrue(skyPlan.stargazingScore >= 75)
    assertTrue(skyPlan.morningGoldenHour.contains("–"))
    assertTrue(skyPlan.uvSeverity.contains("High"))
  }

  @Test
  fun `trip expense repository converts currencies and persists budget state`() = runBlocking<Unit> {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = com.example.data.local.TripExpenseRepository(context)
    val usdFromJpy = com.example.data.local.TripExpenseRepository.convertToUsd(15200.0, "JPY")
    assertEquals(100.0, usdFromJpy, 0.5)

    repo.setBudgetCapUsd(2000.0)
    repo.addExpense(
      title = "Narita Express",
      category = "Transit",
      amount = 3040.0,
      currency = "JPY",
      countryCode = "JP"
    )
    val state = repo.budgetStateFlow.first()
    assertEquals(2000.0, state.budgetCapUsd, 0.1)
    assertTrue(state.expenses.any { it.title == "Narita Express" && it.currency == "JPY" })
    state.expenses.firstOrNull { it.title == "Narita Express" }?.let { repo.deleteExpense(it.id) }
  }

  @Test
  fun `pulse morning anchor explore safety sky cards and saved budget workspace render cleanly`() {
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("pulse_dashboard_list")
      .performScrollToNode(hasTestTag("audio_briefing_radio_bar"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("radio_anchor_briefing_button").assertExists()

    composeTestRule.onNodeWithTag("nav_item_explore").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("explore_clocks_list")
      .performScrollToNode(hasTestTag("emergency_toolkit_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("dial_police_button").assertExists()

    composeTestRule.onNodeWithTag("explore_clocks_list")
      .performScrollToNode(hasTestTag("jet_lag_coach_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("explore_clocks_list")
      .performScrollToNode(hasTestTag("golden_hour_stargazing_card"))
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("nav_item_saved").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("saved_offline_list")
      .performScrollToNode(hasTestTag("expense_budget_tracker_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("expense_add_button").assertExists()
    composeTestRule.onNodeWithTag("expense_export_csv_button").assertExists()

    composeTestRule.onNodeWithTag("saved_offline_list")
      .performScrollToNode(hasTestTag("shared_trip_workspace_card"))
    composeTestRule.waitForIdle()
  }
}
