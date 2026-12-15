package com.example

import android.content.Context
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.CachedArticleEntity
import com.example.data.local.CountryCatalog
import com.example.data.local.GlobalWorldDirectory
import com.example.util.ArticleShareFormat
import com.example.util.ArticleShareHelper
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.unit.dp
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
    composeTestRule.onNodeWithTag("read_privacy_policy_in_app_button").assertExists()
    composeTestRule.onNodeWithTag("open_privacy_policy_button").assertExists()
    composeTestRule.onNodeWithTag("open_app_ads_txt_button").assertExists()

    composeTestRule.onNodeWithTag("read_privacy_policy_in_app_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("in_app_privacy_policy_dialog").assertExists()
    composeTestRule.onNodeWithTag("privacy_dialog_close_button").performClick()
    composeTestRule.waitForIdle()

    assertEquals("https://niharbhuyan.github.io", com.example.ads.AdMobConfig.DEVELOPER_WEBSITE_URL)
    assertEquals("https://sites.google.com/view/triglobe-privacy-policy/home", com.example.ads.AdMobConfig.PRIVACY_POLICY_URL)
    assertFalse(com.example.ads.AdMobConfig.PRIVACY_POLICY_URL.contains("ais-dev"))
    assertFalse(com.example.ads.AdMobConfig.PRIVACY_POLICY_URL.contains("run.app"))
    assertEquals("https://niharbhuyan.github.io/app-ads.txt", com.example.ads.AdMobConfig.APP_ADS_TXT_URL)
    assertEquals("pub-4880243637225183", com.example.ads.AdMobConfig.PUBLISHER_ID)
    assertEquals(
      "google.com, pub-4880243637225183, DIRECT, f08c47fec0942fa0",
      com.example.ads.AdMobConfig.APP_ADS_TXT_LINE
    )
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

  @Test
  fun `top app bar sync status displays online offline state and last sync timestamp`() {
    composeTestRule.waitForIdle()
    val barNode = composeTestRule.onNodeWithTag("triglobe_top_app_bar").assertExists()
    val brandNode = composeTestRule.onNodeWithTag("top_bar_centered_brand").assertExists()
    composeTestRule.onNodeWithTag("top_bar_app_logo").assertExists()
    composeTestRule.onNodeWithTag("top_bar_app_name").assertExists()
    val syncNode = composeTestRule.onNodeWithTag("top_bar_sync_status").assertExists()
    composeTestRule.onNodeWithTag("top_bar_sync_state_label", useUnmergedTree = true).assertExists()
    composeTestRule.onNodeWithTag("top_bar_last_sync_label", useUnmergedTree = true).assertExists()

    val barBounds = barNode.fetchSemanticsNode().boundsInRoot
    val brandBounds = brandNode.fetchSemanticsNode().boundsInRoot
    val horizontalCenterDelta = kotlin.math.abs((brandBounds.left + brandBounds.right) / 2f - (barBounds.left + barBounds.right) / 2f)
    assertTrue("Centered brand delta too large: $horizontalCenterDelta", horizontalCenterDelta <= 6f)
    assertTrue("Brand lockup should be within top app bar vertical bounds", brandBounds.top >= barBounds.top && brandBounds.bottom <= barBounds.bottom)

    composeTestRule.onNodeWithTag("top_bar_sync_status").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("top_bar_sync_details_menu").assertExists()
    composeTestRule.onNodeWithTag("top_bar_sync_now_menu_item").assertExists()

    val baseNow = 1_700_000_000_000L
    assertEquals("Never", com.example.util.WorldClockFormatter.relativeTime(0L, baseNow))
    assertEquals("Just now", com.example.util.WorldClockFormatter.relativeTime(baseNow - 20_000L, baseNow))
    assertEquals("5m ago", com.example.util.WorldClockFormatter.relativeTime(baseNow - 5 * 60_000L, baseNow))
  }

  @Test
  fun `news feed horizontal category chip row filters World Tech Science and Environment`() {
    assertTrue(com.example.data.local.CountryCatalog.categories.contains("World"))
    assertTrue(com.example.data.local.CountryCatalog.categories.contains("Tech"))
    assertTrue(com.example.data.local.CountryCatalog.categories.contains("Science"))
    assertTrue(com.example.data.local.CountryCatalog.categories.contains("Environment"))

    assertTrue(com.example.data.local.CountryCatalog.categoryMatches("Technology", "Tech"))
    assertTrue(com.example.data.local.CountryCatalog.categoryMatches("Tech", "Tech"))
    assertTrue(com.example.data.local.CountryCatalog.categoryMatches("Environment", "Environment"))
    assertFalse(com.example.data.local.CountryCatalog.categoryMatches("Sports", "Science"))

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("pulse_dashboard_list")
      .performScrollToNode(hasTestTag("category_filter_row"))
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("category_chip_World").assertExists()
    composeTestRule.onNodeWithTag("category_filter_row")
      .performScrollToNode(hasTestTag("category_chip_Tech"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("category_chip_Tech").assertExists()
    composeTestRule.onNodeWithTag("category_filter_row")
      .performScrollToNode(hasTestTag("category_chip_Science"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("category_chip_Science").assertExists()
    composeTestRule.onNodeWithTag("category_filter_row")
      .performScrollToNode(hasTestTag("category_chip_Environment"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("category_chip_Environment").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("clear_category_filter_button").assertExists().performClick()
    composeTestRule.waitForIdle()
  }

  @Test
  fun `swr ephemeral cache pruning preserves bookmarks and talkback headings exist`() = runBlocking<Unit> {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val dao = MeridianDatabase.getInstance(context).meridianDao()
    val oldStaleTs = 1_600_000_000_000L
    val freshTs = 1_800_000_000_000L

    val oldUnbookmarked = CachedArticleEntity(
      id = "swr_old_ephemeral",
      countryCode = "FR",
      title = "Old Stale Unbookmarked Dispatch",
      summary = "Should be pruned after 48h",
      offlineBody = "Body",
      category = "World",
      tagsCsv = "world,fr",
      imageUrl = null,
      videoUrl = null,
      sourceName = "QA",
      sourceUrl = null,
      publishedAtMillis = oldStaleTs,
      fetchedAtMillis = oldStaleTs,
      bookmarked = false
    )
    val oldBookmarked = oldUnbookmarked.copy(
      id = "swr_old_bookmarked",
      title = "Old Bookmarked Offline Story",
      bookmarked = true,
      bookmarkedAtMillis = oldStaleTs
    )
    val freshUnbookmarked = oldUnbookmarked.copy(
      id = "swr_fresh_ephemeral",
      title = "Fresh Dispatch",
      fetchedAtMillis = freshTs
    )
    dao.upsertArticles(listOf(oldUnbookmarked, oldBookmarked, freshUnbookmarked))
    dao.purgeStaleEphemeralArticles(cutoffMillis = 1_700_000_000_000L)

    val remainingIds = dao.getArticlesByCountrySync("FR").map { it.id }
    assertFalse("Old unbookmarked article must be pruned", remainingIds.contains("swr_old_ephemeral"))
    assertTrue("Old bookmarked article must be retained", remainingIds.contains("swr_old_bookmarked"))
    assertTrue("Fresh unbookmarked article must be retained", remainingIds.contains("swr_fresh_ephemeral"))
    assertEquals(freshTs, dao.getLatestArticleFetchTimeSync("FR"))
    dao.setBookmarkFlag("swr_old_bookmarked", false, 0L)

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("pulse_pull_to_refresh").assertExists()
    val headingNodes = composeTestRule.onAllNodes(
      androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(
        androidx.compose.ui.semantics.SemanticsProperties.Heading
      )
    ).fetchSemanticsNodes()
    assertTrue("Expected TalkBack heading semantics nodes on Pulse dashboard", headingNodes.isNotEmpty())
  }

  @Test
  fun `local directory overpass parser classifies pharmacies retail gov offices and street food cleanly`() {
    val source = com.example.data.remote.LocalDirectoryRemoteSource()

    val pharmacyQuery = source.buildOverpassQuery(
      com.example.data.remote.DirectoryCategory.PHARMACY_MEDICINE,
      28.6139,
      77.2090,
      12_000
    )
    assertTrue(pharmacyQuery.contains("\"amenity\"=\"pharmacy\""))
    assertTrue(pharmacyQuery.contains("\"shop\"=\"chemist\""))
    assertTrue(pharmacyQuery.contains("\"shop\"=\"herbalist\""))
    assertTrue(pharmacyQuery.contains("\"healthcare\"=\"alternative\""))

    val pharmacyJson = """
      {
        "elements": [
          {
            "type": "node",
            "id": 101,
            "lat": 28.6145,
            "lon": 77.2095,
            "tags": {
              "name": "Patanjali Ayurved Kendra",
              "shop": "herbalist",
              "addr:street": "Janpath Road",
              "addr:city": "New Delhi",
              "phone": "+91-11-23450001",
              "opening_hours": "Mo-Sa 09:00-21:00"
            }
          },
          {
            "type": "node",
            "id": 102,
            "lat": 28.6155,
            "lon": 77.2105,
            "tags": {
              "name": "Dr Batra Homeopathy Pharmacy",
              "healthcare": "alternative",
              "healthcare:speciality": "homeopathy",
              "addr:full": "Connaught Place Block B, New Delhi"
            }
          },
          {
            "type": "node",
            "id": 103,
            "lat": 28.6165,
            "lon": 77.2115,
            "tags": {
              "name": "Apollo Pharmacy 24x7",
              "amenity": "pharmacy",
              "dispensing": "yes",
              "wheelchair": "yes"
            }
          },
          {
            "type": "node",
            "id": 104,
            "lat": 28.6175,
            "lon": 77.2125,
            "tags": {
              "name": "City Chemist & Druggist",
              "shop": "chemist"
            }
          }
        ]
      }
    """.trimIndent()
    val medPlaces = source.parseOverpassJson(
      pharmacyJson,
      com.example.data.remote.DirectoryCategory.PHARMACY_MEDICINE,
      28.6139,
      77.2090
    )
    assertEquals(4, medPlaces.size)
    assertEquals("Ayurvedic & Herbal Medicines", medPlaces[0].subcategory)
    assertEquals("+91-11-23450001", medPlaces[0].phone)
    assertEquals("Homeopathy Clinic & Medicines", medPlaces[1].subcategory)
    assertEquals("Allopathic Pharmacy & Medicines", medPlaces[2].subcategory)
    assertTrue(medPlaces[2].extraDetails.contains("Rx Dispensing"))
    assertEquals("Chemist & Druggist Store", medPlaces[3].subcategory)

    val retailJson = """
      {
        "elements": [
          {"type":"node","id":201,"lat":28.614,"lon":77.209,"tags":{"name":"Gupta Kirana Store","shop":"convenience","payment:upi":"yes"}},
          {"type":"way","id":202,"center":{"lat":28.62,"lon":77.21},"tags":{"name":"Select Citywalk Mall","shop":"mall"}},
          {"type":"node","id":203,"lat":28.625,"lon":77.22,"tags":{"name":"Croma Electronics","shop":"electronics"}},
          {"type":"node","id":204,"lat":28.63,"lon":77.23,"tags":{"name":"Havells Electrical Mart","shop":"electrical"}}
        ]
      }
    """.trimIndent()
    val retailPlaces = source.parseOverpassJson(
      retailJson,
      com.example.data.remote.DirectoryCategory.RETAIL_AND_ELECTRONICS,
      28.6139,
      77.2090
    )
    assertEquals("Kirana & Convenience Store", retailPlaces[0].subcategory)
    assertTrue(retailPlaces[0].extraDetails.contains("Digital Payments"))
    assertEquals("Shopping Mall", retailPlaces[1].subcategory)
    assertEquals("Electronics Store", retailPlaces[2].subcategory)
    assertEquals("Electrical Supplies Store", retailPlaces[3].subcategory)

    val govAndFoodJson = """
      {
        "elements": [
          {"type":"node","id":301,"lat":28.614,"lon":77.209,"tags":{"name":"NDMC Municipal Civic Center","amenity":"townhall","government":"municipal","operator":"New Delhi Municipal Council"}}
        ]
      }
    """.trimIndent()
    val govPlaces = source.parseOverpassJson(
      govAndFoodJson,
      com.example.data.remote.DirectoryCategory.GOVERNMENT_CIVIC,
      28.6139,
      77.2090
    )
    assertEquals("Municipal & Civic Office", govPlaces.first().subcategory)
    assertTrue(govPlaces.first().operatorOrOfficial.contains("New Delhi Municipal Council"))

    val foodJson = """
      {
        "elements": [
          {"type":"node","id":401,"lat":28.614,"lon":77.209,"tags":{"name":"Chandni Chowk Chaat Corner","amenity":"street_vendor","cuisine":"indian;chaat","diet:vegetarian":"only","takeaway":"yes"}}
        ]
      }
    """.trimIndent()
    val foodPlaces = source.parseOverpassJson(
      foodJson,
      com.example.data.remote.DirectoryCategory.DINING_AND_STREET_FOOD,
      28.6139,
      77.2090
    )
    assertEquals("Street Food Vendor", foodPlaces.first().subcategory)
    assertTrue(foodPlaces.first().extraDetails.contains("Veg Options"))
    assertTrue(foodPlaces.first().extraDetails.contains("Takeaway"))
  }

  @Test
  fun `explore local places directory card renders and switches all four categories`() {
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("nav_item_explore").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("explore_clocks_list")
      .performScrollToNode(hasTestTag("local_places_directory_card"))
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("fetch_local_directory_button").assertExists()
    composeTestRule.onNodeWithTag("ai_local_directory_button").assertExists()
    composeTestRule.onNodeWithTag("maps_local_directory_button").assertExists()

    composeTestRule.onNodeWithTag("directory_subtype_filter_row")
      .performScrollToNode(hasTestTag("directory_subtype_ayurvedic"))
    composeTestRule.onNodeWithTag("directory_subtype_ayurvedic").assertExists()

    composeTestRule.onNodeWithTag("directory_cat_retail_and_electronics").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("directory_subtype_kirana").assertExists()

    composeTestRule.onNodeWithTag("directory_category_tabs")
      .performScrollToNode(hasTestTag("directory_cat_government_civic"))
    composeTestRule.onNodeWithTag("directory_cat_government_civic").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("directory_subtype_court").assertExists()

    composeTestRule.onNodeWithTag("directory_category_tabs")
      .performScrollToNode(hasTestTag("directory_cat_dining_and_street_food"))
    composeTestRule.onNodeWithTag("directory_cat_dining_and_street_food").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("directory_subtype_filter_row")
      .performScrollToNode(hasTestTag("directory_subtype_street food"))
    composeTestRule.onNodeWithTag("directory_subtype_street food").assertExists()
  }

  @Test
  fun `world encyclopedia a to z index parser and offline cache handle all details`() = runBlocking<Unit> {
    val source = com.example.data.remote.WorldEncyclopediaRemoteSource()

    val jCountries = com.example.data.remote.WorldEncyclopediaRemoteSource.countriesByAlphabetAndContinent(
      letterFilter = "J",
      continentFilter = "ALL"
    )
    assertTrue(jCountries.any { it.code == "JP" })
    assertTrue(jCountries.all { it.name.startsWith("J", ignoreCase = true) })

    val asiaCountries = com.example.data.remote.WorldEncyclopediaRemoteSource.countriesByAlphabetAndContinent(
      letterFilter = "ALL",
      continentFilter = "Asia"
    )
    assertTrue(asiaCountries.any { it.code == "IN" })
    assertTrue(asiaCountries.any { it.code == "JP" })

    val wikiTopic = source.parseWikipediaSummaryJson(
      """
        {
          "title": "Japan",
          "description": "Island country in East Asia",
          "extract": "Japan is an island country in East Asia separated from the Asian mainland by the Sea of Japan.",
          "content_urls": { "mobile": { "page": "https://en.m.wikipedia.org/wiki/Japan" } }
        }
      """.trimIndent(),
      1_700_000_000_000L
    )
    assertEquals("Japan", wikiTopic?.title)
    assertEquals("Island country in East Asia", wikiTopic?.subtitle)

    val restJson = org.json.JSONObject(
      """
        {
          "name": {
            "common": "Japan",
            "official": "Japan",
            "nativeName": { "jpn": { "common": "日本", "official": "日本国" } }
          },
          "capital": ["Tokyo"],
          "region": "Asia",
          "subregion": "Eastern Asia",
          "continents": ["Asia"],
          "population": 123294513,
          "area": 377930.0,
          "languages": { "jpn": "Japanese" },
          "currencies": { "JPY": { "name": "Japanese yen", "symbol": "¥" } },
          "idd": { "root": "+8", "suffixes": ["1"] },
          "timezones": ["UTC+09:00"],
          "car": { "side": "left" },
          "startOfWeek": "monday",
          "tld": [".jp"],
          "independent": true,
          "unMember": true,
          "landlocked": false
        }
      """.trimIndent()
    )

    val jpInfo = com.example.data.local.CountryCatalog.byCode("JP")
    val dossier = source.parseCombinedDossier(jpInfo, restJson, wikiTopic, 1_700_000_000_000L)
    assertEquals("Japan", dossier.commonName)
    assertEquals("日本", dossier.nativeName)
    assertEquals("Tokyo", dossier.capitalCity)
    assertEquals("Japanese", dossier.languages)
    assertTrue(dossier.currencies.contains("JPY"))
    assertEquals("+81", dossier.callingCode)
    assertEquals("Left", dossier.drivingSide)
    assertEquals(".jp", dossier.tld)
    assertTrue(dossier.unMember)
    assertFalse(dossier.landlocked)
    assertTrue(dossier.wikiExtract.contains("East Asia"))

    val context = ApplicationProvider.getApplicationContext<Context>()
    val cacheRepo = com.example.data.remote.WorldEncyclopediaCacheRepository(context)
    cacheRepo.saveDossier(dossier)
    val cached = cacheRepo.observeDossier("JP").first()
    assertEquals("Tokyo", cached?.capitalCity)
    assertEquals("+81", cached?.callingCode)
  }

  @Test
  fun `explore world a to z encyclopedia card and pulse launcher open global atlas dialog`() {
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("pulse_world_az_atlas_chip").assertExists().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("world_az_atlas_dialog").assertExists()

    composeTestRule.onNodeWithTag("az_letter_row")
      .performScrollToNode(hasTestTag("az_letter_chip_J"))
    composeTestRule.onNodeWithTag("az_letter_chip_J").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("world_az_country_list")
      .performScrollToNode(hasTestTag("atlas_country_row_JP"))
    composeTestRule.onNodeWithTag("atlas_country_row_JP").assertExists()

    composeTestRule.onNodeWithTag("world_az_mode_topics").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("search_world_topics_button").assertExists()
    composeTestRule.onNodeWithTag("ai_world_topic_guide_button").assertExists()

    composeTestRule.onNodeWithTag("world_az_atlas_close_button").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("nav_item_explore").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("explore_clocks_list")
      .performScrollToNode(hasTestTag("world_az_encyclopedia_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("open_full_world_az_atlas_button").assertExists()
    composeTestRule.onNodeWithTag("generate_country_az_ai_dossier_button").assertExists()
    composeTestRule.onNodeWithTag("toggle_az_dossier_details_button").performClick()
    composeTestRule.waitForIdle()
  }

  @Test
  fun `quick section jump strips and back to top fabs work on pulse and explore tabs`() {
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("pulse_quick_jump_row").assertExists()
    composeTestRule.onNodeWithTag("pulse_jump_news_feed").performClick()
    composeTestRule.waitUntil(timeoutMillis = 3000) {
      composeTestRule.onAllNodesWithTag("pulse_scroll_to_top_fab").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("pulse_scroll_to_top_fab").assertExists().performClick()
    composeTestRule.waitUntil(timeoutMillis = 3000) {
      composeTestRule.onAllNodesWithTag("pulse_scroll_to_top_fab").fetchSemanticsNodes().isEmpty()
    }
    composeTestRule.onNodeWithTag("pulse_quick_jump_row").assertExists()

    composeTestRule.onNodeWithTag("nav_item_explore").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("explore_quick_jump_row").assertExists()
    composeTestRule.onNodeWithTag("explore_jump_8").performClick()
    composeTestRule.waitUntil(timeoutMillis = 3000) {
      composeTestRule.onAllNodesWithTag("explore_scroll_to_top_fab").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("explore_scroll_to_top_fab").assertExists().performClick()
    composeTestRule.waitUntil(timeoutMillis = 3000) {
      composeTestRule.onAllNodesWithTag("explore_scroll_to_top_fab").fetchSemanticsNodes().isEmpty()
    }
    composeTestRule.onNodeWithTag("explore_quick_jump_row").assertExists()
  }

  @Test
  fun `full app enhancements work across saved ai lab control and article reader`() {
    composeTestRule.waitForIdle()

    // 1. Saved tab quick-jump & Top FAB
    composeTestRule.onNodeWithTag("nav_item_saved").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("saved_quick_jump_row").assertExists()
    composeTestRule.onNodeWithTag("saved_jump_trip_budget").performClick()
    composeTestRule.waitUntil(timeoutMillis = 3000) {
      composeTestRule.onAllNodesWithTag("saved_scroll_to_top_fab").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("saved_scroll_to_top_fab").assertExists().performClick()
    composeTestRule.waitUntil(timeoutMillis = 3000) {
      composeTestRule.onAllNodesWithTag("saved_scroll_to_top_fab").fetchSemanticsNodes().isEmpty()
    }

    // 2. AI Lab starter prompts & animated tab switch
    composeTestRule.onNodeWithTag("nav_item_ai_lab").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("ai_starter_prompts_row").assertExists()
    composeTestRule.onNodeWithTag("ai_starter_world_briefing").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("ai_chat_send_button").assertExists()
    composeTestRule.onNodeWithTag("ai_tab_2").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("ai_tab_0").performClick()
    composeTestRule.waitForIdle()

    // 3. Control Panel quick-jump & Top FAB
    composeTestRule.onNodeWithTag("nav_item_control").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("control_quick_jump_row").assertExists()
    composeTestRule.onNodeWithTag("control_jump_5").performClick()
    composeTestRule.waitUntil(timeoutMillis = 3000) {
      composeTestRule.onAllNodesWithTag("control_scroll_to_top_fab").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("control_scroll_to_top_fab").assertExists().performClick()
    composeTestRule.waitUntil(timeoutMillis = 3000) {
      composeTestRule.onAllNodesWithTag("control_scroll_to_top_fab").fetchSemanticsNodes().isEmpty()
    }
  }

  @Test
  fun `oauth client id, gemini search and maps grounding chips, and maps platform card render cleanly`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val webClientId = context.getString(R.string.default_web_client_id)
    assertTrue(
      "Expected provisioned OAuth web client ID ending in .apps.googleusercontent.com",
      webClientId.endsWith(".apps.googleusercontent.com")
    )

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("nav_item_ai_lab").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("chat_mode_GROUNDED_CHAT").assertExists().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("chat_mode_MAPS_GROUNDED").assertExists().performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("nav_item_explore").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("explore_clocks_list")
      .performScrollToNode(hasTestTag("interactive_google_maps_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("google_maps_layer_row").assertExists()
    composeTestRule.onNodeWithTag("maps_mode_globe_chip").assertExists().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("geospatial_interactive_canvas").assertExists()
  }

  @Test
  fun `world news dao, weather cache dao, offline repository, and gemini news weather repository work end to end`() = runBlocking<Unit> {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = MeridianDatabase.getInstance(context)
    val offlineRepo = com.example.data.local.OfflineNewsWeatherRepository(
      worldNewsDao = db.worldNewsDao(),
      weatherCacheDao = db.weatherCacheDao()
    )

    val now = 1_750_000_000_000L
    val article = CachedArticleEntity(
      id = "world_dao_test_1",
      countryCode = "CA",
      title = "Arctic Atmospheric Observatory Upgrades Storm Telemetry",
      summary = "High-latitude weather stations expand real-time satellite downlink coverage.",
      offlineBody = "Full offline dispatch body detailing Arctic storm monitoring upgrades across northern stations.",
      category = "Science",
      tagsCsv = "arctic,weather,science",
      imageUrl = null,
      videoUrl = null,
      sourceName = "Northern Wire",
      sourceUrl = "https://example.org/ca/1",
      publishedAtMillis = now,
      fetchedAtMillis = now
    )

    offlineRepo.cacheWorldNews(listOf(article))
    offlineRepo.saveArticleSummary(article.id, "Arctic stations upgraded storm telemetry for faster forecasts.", now)
    offlineRepo.setArticleBookmark(article.id, true, now)

    // Re-syncing fresh remote article without local summary/bookmark must preserve local state
    val resynced = offlineRepo.cacheWorldNews(listOf(article.copy(summary = "Updated remote summary")))
    assertEquals(1, resynced.size)
    assertTrue(resynced.first().bookmarked)
    assertEquals("Arctic stations upgraded storm telemetry for faster forecasts.", resynced.first().aiConciseSummary)

    // Offline search and TTL staleness checks
    val searchHits = offlineRepo.searchOfflineNews("CA", "Arctic").first()
    assertTrue(searchHits.any { it.id == article.id })
    assertFalse(offlineRepo.isNewsCacheStale("CA", nowMillis = now + 60_000L))
    assertTrue(offlineRepo.isNewsCacheStale("CA", nowMillis = now + 20 * 60_000L))

    // WeatherCacheDao caching + AI weather insight persistence across weather refreshes
    val weather = com.example.data.local.WeatherCacheEntity(
      countryCode = "CA",
      cityName = "Ottawa",
      latitude = 45.4215,
      longitude = -75.6972,
      tempCelsius = 14.0,
      feelsLikeCelsius = 12.5,
      weatherCode = 2,
      conditionLabel = "Partly Cloudy",
      humidityPct = 58,
      windKph = 16.0,
      uvIndex = 4.0,
      severeAlertTitle = null,
      severeAlertSeverity = null,
      hourlyTempsCsv = "11,13,14,15,12",
      fetchedAtMillis = now
    )
    offlineRepo.cacheWeather(weather)
    offlineRepo.saveWeatherInsight("CA", "Crisp and breezy in Ottawa — pack a light windbreaker for late afternoon.", now)

    // Refreshing telemetry with empty insight preserves the cached AI weather insight
    val refreshedWeather = offlineRepo.cacheWeather(weather.copy(tempCelsius = 15.0, fetchedAtMillis = now + 60_000L))
    assertEquals("Crisp and breezy in Ottawa — pack a light windbreaker for late afternoon.", refreshedWeather.aiWeatherInsight)
    assertFalse(offlineRepo.isWeatherCacheStale("CA", nowMillis = now + 120_000L))
    assertTrue(offlineRepo.isWeatherCacheStale("CA", nowMillis = now + 30 * 60_000L))

    // GeminiNewsWeatherRepository lazy instantiation + prompt & structured JSON parsers
    val geminiNewsWeatherRepo = com.example.data.ai.GeminiNewsWeatherRepository(offlineRepo)
    assertEquals("GeminiNewsWeatherRepository", geminiNewsWeatherRepo::class.java.simpleName)
    val caInfo = com.example.data.local.CountryCatalog.byCode("CA")
    val weatherPromptF = com.example.data.ai.GeminiNewsWeatherRepository.buildWeatherInsightPrompt(
      weather = refreshedWeather,
      country = caInfo,
      tempUnit = "F",
      languageName = "English"
    )
    assertTrue(weatherPromptF.contains("Ottawa"))
    assertTrue(weatherPromptF.contains("°F"))

    val parsedNews = com.example.data.ai.GeminiNewsWeatherRepository.parseStructuredNewsSummaryJson(
      """{"headlineTakeaway":"Arctic telemetry expanded.","keyPoints":["Faster storm alerts","Satellite downlink"],"regionalImpact":"Improves polar aviation safety.","toneLabel":"Informative"}"""
    )
    assertEquals("Arctic telemetry expanded.", parsedNews.headlineTakeaway)
    assertEquals(2, parsedNews.keyPoints.size)
    assertEquals("Informative", parsedNews.toneLabel)

    val parsedWeather = com.example.data.ai.GeminiNewsWeatherRepository.parseStructuredWeatherInsightJson(
      """{"naturalSummary":"Cool and clear.","comfortLevel":"Cool","clothingAdvice":"Wear a light jacket.","outdoorWindow":"Midday sun is mildest.","safetyNote":"No severe alerts."}"""
    )
    assertEquals("Cool", parsedWeather.comfortLevel)
    assertEquals("Wear a light jacket.", parsedWeather.clothingAdvice)

    // Clean up test bookmark flag
    offlineRepo.setArticleBookmark(article.id, false, 0L)

    // Verify Pulse Dashboard weather insight panel renders cleanly
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("pulse_dashboard_list")
      .performScrollToNode(hasTestTag("weather_clock_hero_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("weather_insight_panel").assertExists()
    composeTestRule.onNodeWithTag("weather_insight_trigger_button").assertExists()
  }

  @Test
  fun `google sign in control card and cloud sync models support preferences and offline cache`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val firestoreDbId = context.getString(R.string.firestore_database_id)
    assertTrue("Expected non-empty firestore_database_id", firestoreDbId.isNotBlank())

    val profile = com.example.data.cloud.UserProfile(
      userId = "user_sync_test",
      displayName = "Alex Mercer",
      email = "alex@example.com",
      preferredCountry = "IN",
      preferredState = "DL",
      watchlistKeywordsCsv = "monsoon,ai,aviation",
      languageCode = "en",
      temperatureUnit = "C",
      themeMode = "DARK"
    )
    assertEquals("DL", profile.preferredState)
    assertEquals("monsoon,ai,aviation", profile.watchlistKeywordsCsv)

    val bookmark = com.example.data.cloud.CloudBookmark(
      id = "art_offline_sync_1",
      userId = "user_sync_test",
      title = "Global Satellite Weather Network Expands",
      summary = "Real-time atmospheric sensors go live.",
      offlineBody = "Complete offline article body cached for flight.",
      personalNote = "Review before Tokyo departure",
      aiConciseSummary = "Satellite upgrades boost forecast accuracy.",
      readOffline = true
    )
    assertEquals("Review before Tokyo departure", bookmark.personalNote)
    assertEquals("Satellite upgrades boost forecast accuracy.", bookmark.aiConciseSummary)
    assertTrue(bookmark.readOffline)

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("nav_item_control").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("control_panel_list")
      .performScrollToNode(hasTestTag("account_google_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("account_google_card").assertExists()
    composeTestRule.onNodeWithTag("control_google_sign_in_button").assertExists()
  }

  @Test
  fun `settings screen toggles theme and notifications and clears room cache safely`() = runBlocking<Unit> {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = MeridianDatabase.getInstance(context)
    val now = 1_760_000_000_000L

    // Seed an ephemeral cached article, a bookmarked article, and a weather row in Room
    val ephemeralArticle = CachedArticleEntity(
      id = "settings_cache_ephemeral_1",
      countryCode = "DE",
      title = "Ephemeral Berlin Briefing",
      summary = "Should be removed when Room cache is cleared.",
      offlineBody = "Body text",
      category = "World",
      tagsCsv = "de,world",
      imageUrl = null,
      videoUrl = null,
      sourceName = "QA Desk",
      sourceUrl = null,
      publishedAtMillis = now,
      fetchedAtMillis = now,
      bookmarked = false
    )
    val bookmarkedArticle = ephemeralArticle.copy(
      id = "settings_cache_bookmark_1",
      title = "Saved Offline Bookmark",
      bookmarked = true,
      bookmarkedAtMillis = now
    )
    val cachedWeather = com.example.data.local.WeatherCacheEntity(
      countryCode = "DE",
      cityName = "Berlin",
      latitude = 52.52,
      longitude = 13.405,
      tempCelsius = 16.0,
      feelsLikeCelsius = 15.0,
      weatherCode = 1,
      conditionLabel = "Mainly Clear",
      humidityPct = 52,
      windKph = 11.0,
      uvIndex = 3.5,
      severeAlertTitle = null,
      severeAlertSeverity = null,
      hourlyTempsCsv = "14,15,16",
      fetchedAtMillis = now
    )
    db.worldNewsDao().upsertArticles(listOf(ephemeralArticle, bookmarkedArticle))
    db.weatherCacheDao().upsertWeather(cachedWeather)

    // Navigate to Control Panel -> open dedicated SettingsScreen
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("nav_item_control").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("open_settings_screen_button").assertExists().performClick()
    composeTestRule.waitForIdle()

    // 1. Switch Light / Dark / System themes
    composeTestRule.onNodeWithTag("settings_theme_card").assertExists()
    composeTestRule.onNodeWithTag("settings_theme_dark").assertExists().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_theme_light").assertExists().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_dark_mode_switch").assertExists().performClick()
    composeTestRule.waitForIdle()

    // 2. Toggle notification preferences
    composeTestRule.onNodeWithTag("settings_screen_list")
      .performScrollToNode(hasTestTag("settings_notifications_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_toggle_severe_weather").assertExists().performClick()
    composeTestRule.onNodeWithTag("settings_toggle_breaking_news").assertExists().performClick()
    composeTestRule.onNodeWithTag("settings_quiet_hours_0_0").assertExists().performClick()
    composeTestRule.waitForIdle()

    // 3. Clear cached Room database data via confirmation dialog
    composeTestRule.onNodeWithTag("settings_screen_list")
      .performScrollToNode(hasTestTag("settings_room_cache_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_room_cache_card").assertExists()
    composeTestRule.onNodeWithTag("settings_screen_list")
      .performScrollToNode(hasTestTag("settings_clear_cache_button"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_clear_cache_button").assertExists().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_clear_cache_dialog").assertExists()
    composeTestRule.onNodeWithTag("settings_confirm_clear_cache_button").performClick()

    composeTestRule.waitUntil(timeoutMillis = 5000) {
      composeTestRule.onAllNodesWithTag("settings_cache_clear_result_banner")
        .fetchSemanticsNodes().isNotEmpty()
    }

    // Verify ephemeral article & weather cache cleared while bookmark preserved
    assertEquals(null, db.worldNewsDao().getArticleById(ephemeralArticle.id))
    assertEquals(null, db.weatherCacheDao().getWeatherSync("DE"))
    assertTrue(
      "Saved offline bookmark should be preserved when includeBookmarks is false",
      db.worldNewsDao().getArticleById(bookmarkedArticle.id) != null
    )

    // Clean up test bookmark and verify back navigation
    db.worldNewsDao().setBookmark(bookmarkedArticle.id, false, 0L)
    db.worldNewsDao().clearUnbookmarkedArticles()

    composeTestRule.onNodeWithTag("settings_screen_list")
      .performScrollToNode(hasTestTag("settings_header_banner"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_back_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("control_panel_list").assertExists()
  }

  @Test
  fun `airport radar, public holidays, visa, cost tipping, smart packing, and daily world quiz engines work end to end`() = runBlocking<Unit> {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val remote = com.example.data.remote.AirportAndHolidayRemoteSource()
    val jp = com.example.data.local.CountryCatalog.byCode("JP")
    val jpHub = com.example.data.remote.AirportAndHolidayRemoteSource.hubsForCountry(jp).first()
    assertEquals("HND", jpHub.iataCode)

    // 1. Airport Delay Radar telemetry parsing & delay risk classification
    val stormRadar = remote.parseAirportTelemetryJson(
      hub = jpHub,
      jsonText = """{"current":{"temperature_2m":17.5,"wind_speed_10m":42.0,"wind_gusts_10m":72.0,"visibility":900.0,"weather_code":95,"precipitation":12.0}}""",
      nowMillis = 1_760_000_000_000L
    )
    assertEquals(com.example.data.remote.AirportDelayRisk.GROUND_STOP_WATCH, stormRadar.delayRisk)
    assertEquals("Thunderstorm", stormRadar.conditionLabel)

    val clearRadar = remote.parseAirportTelemetryJson(
      hub = jpHub,
      jsonText = """{"current":{"temperature_2m":21.0,"wind_speed_10m":8.0,"wind_gusts_10m":12.0,"visibility":10000.0,"weather_code":0,"precipitation":0.0}}""",
      nowMillis = 1_760_000_000_000L
    )
    assertEquals(com.example.data.remote.AirportDelayRisk.ON_TIME, clearRadar.delayRisk)

    // 2. Public Holidays Nager.Date JSON parser & API-24-safe IsoDateCompat date math
    val parsedHolidays = remote.parseNagerHolidaysJson(
      jsonText = """[{"date":"2026-12-25","localName":"Christmas Day","name":"Christmas Day","types":["Public","Bank"]}]""",
      countryCode = "US",
      todayIso = "2026-12-06"
    )
    assertEquals(1, parsedHolidays.size)
    assertEquals(19L, parsedHolidays.first().daysUntil)
    assertTrue(parsedHolidays.first().isBankClosure)
    assertEquals("2026-12-05", com.example.util.IsoDateCompat.minusDays("2026-12-06", 1))
    assertEquals(null, com.example.util.IsoDateCompat.daysBetween("2026-02-30", "2026-03-01"))
    assertTrue(com.example.data.remote.AirportAndHolidayRemoteSource.workweekForCountry("SA").contains("Fri–Sat"))

    // 3. Offline Visa/Customs & Cost-of-Living/Tipping catalogs
    val usToJpVisa = com.example.data.local.VisaAndCostOfLivingCatalog.visaGuide("US", jp)
    assertTrue(usToJpVisa.entryStatus.contains("Visa-Free"))
    val jpCost = com.example.data.local.VisaAndCostOfLivingCatalog.costAndTippingGuide(jp)
    assertEquals("JPY", jpCost.currencyCode)
    assertTrue(jpCost.restaurantTippingRule.contains("Do NOT tip"))

    // 4. Smart Packing List weather/plug adaptation & DataStore persistence
    val rainyWeather = com.example.data.local.WeatherCacheEntity(
      countryCode = "JP",
      cityName = "Tokyo",
      latitude = 35.6762,
      longitude = 139.6503,
      tempCelsius = 14.0,
      feelsLikeCelsius = 13.0,
      weatherCode = 63,
      conditionLabel = "Rain",
      humidityPct = 85,
      windKph = 18.0,
      uvIndex = 2.0,
      severeAlertTitle = null,
      severeAlertSeverity = null,
      hourlyTempsCsv = "13,14,15",
      fetchedAtMillis = 1_760_000_000_000L
    )
    val packing = com.example.data.local.SmartPackingGenerator.generate(jp, rainyWeather, tripDays = 5, tripStyle = "Business")
    assertTrue("Rainy forecast should inject umbrella", packing.items.any { it.id == "wx_umbrella" && it.weatherTriggered })
    assertTrue("Business style should inject blazer", packing.items.any { it.id == "style_blazer" })

    val suiteRepo = com.example.data.local.GlobalTravelSuiteRepository(context)
    suiteRepo.savePackingState(packing)
    suiteRepo.saveAirportRadar("JP", listOf(clearRadar))
    assertEquals("JP", suiteRepo.packingStateFlow.first()?.countryCode)
    assertEquals("HND", suiteRepo.observeAirportRadar("JP").first().firstOrNull()?.iataCode)

    // 5. Daily World Quiz deterministic generator & streak/XP persistence
    val dailyQuestions = com.example.data.local.WorldQuizEngine.generateChallenge(dateSeedIso = "2026-12-06")
    val nextDayQuestions = com.example.data.local.WorldQuizEngine.generateChallenge(dateSeedIso = "2026-12-07")
    assertEquals(5, dailyQuestions.size)
    assertTrue(dailyQuestions.all { it.correctIndex in it.options.indices })
    assertFalse("Different dates should auto-generate different daily questions", dailyQuestions.map { it.prompt } == nextDayQuestions.map { it.prompt })

    suiteRepo.recordQuizCompletion(correctCount = 4, totalQuestions = 5, isDailyChallenge = true, todayIso = "2026-12-06")
    val quizStats = suiteRepo.quizStatsFlow.first()
    assertTrue(quizStats.totalXp >= 80)
    assertTrue(quizStats.currentStreak >= 1)
  }

  @Test
  fun `new travel hub cards, smart packing card, and ai voice interpreter tab render cleanly across screens`() {
    composeTestRule.waitForIdle()

    // 1. Explore: Airport Radar & Holidays, Visa & Cost, and Daily World Quiz cards
    composeTestRule.onNodeWithTag("nav_item_explore").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("explore_clocks_list")
      .performScrollToNode(hasTestTag("airport_radar_and_holidays_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("public_holidays_tab").assertExists().performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("explore_clocks_list")
      .performScrollToNode(hasTestTag("visa_cost_tipping_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("cost_tipping_tab").assertExists().performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("explore_clocks_list")
      .performScrollToNode(hasTestTag("world_quiz_challenge_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("world_quiz_option_0").assertExists()

    // 2. Saved: Smart Packing Checklist card
    composeTestRule.onNodeWithTag("nav_item_saved").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("saved_offline_list")
      .performScrollToNode(hasTestTag("smart_packing_list_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("packing_days_10").assertExists()

    // 3. AI Lab: 4th tab Voice Travel Interpreter
    composeTestRule.onNodeWithTag("nav_item_ai_lab").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("ai_tab_3").assertExists().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("ai_voice_interpreter_pane").assertExists()
    composeTestRule.onNodeWithTag("interpreter_swap_direction_button").assertExists().performClick()
    composeTestRule.onNodeWithTag("interpreter_phrase_input").assertExists()
  }

  @Test
  fun `travel passport, safety guide, moon phases, countdowns, and vision or itinerary parsers work end to end`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val jp = CountryCatalog.byCode("JP")
    val ind = CountryCatalog.byCode("IN")

    // 1. City Safety, Tap-Water, Transit & Cultural Etiquette Catalog
    val jpSafety = com.example.data.local.CitySafetyAndTransitCatalog.guideFor(jp)
    val inSafety = com.example.data.local.CitySafetyAndTransitCatalog.guideFor(ind)
    assertEquals(com.example.data.local.TapWaterSafety.SAFE, jpSafety.tapWaterSafety)
    assertEquals(com.example.data.local.TapWaterSafety.BOTTLED_ONLY, inSafety.tapWaterSafety)
    assertTrue(jpSafety.rideHailingApps.isNotEmpty())
    assertTrue(jpSafety.culturalDos.isNotEmpty() && jpSafety.culturalDonts.isNotEmpty())

    // 2. Categorized Offline Survival Phrasebook
    val categories = com.example.data.local.EmergencyToolkitCatalog.survivalPhraseCategories(jp)
    assertTrue(categories.keys.containsAll(listOf("Emergency", "Food & Allergies", "Transit & Taxi", "Hotel & Shop")))
    assertTrue(categories["Food & Allergies"]!!.isNotEmpty())

    // 3. Solar Arc, UV Burn Time & 4-Day Moon Phase Astronomy Forecast
    val skyPlan = com.example.util.JetLagAndSkyPlanner.deriveSkyPhotographyAndUvPlan(jp, weather = null)
    assertEquals(4, skyPlan.moonForecast.size)
    assertTrue(skyPlan.sunProgressFraction in 0f..1f)
    assertTrue(skyPlan.nextEventCountdown.isNotBlank())
    assertTrue(skyPlan.uvBurnTimeSummary.isNotBlank())

    // 4. Travel Passport, Badges, Trip Countdowns & Jet-Lag Reminder Persistence
    val expRepo = com.example.data.local.TravelExperienceRepository(context)
    expRepo.upsertPassportStamp("JP", "VISITED", "2025", "Autumn foliage in Kyoto")
    expRepo.upsertPassportStamp("AU", "VISITED", "2026", "Sydney Opera House")
    expRepo.upsertPassportStamp("FR", "BUCKET")
    val passport = expRepo.passportFlow.first()
    assertTrue("JP" in passport.visitedCodes && "AU" in passport.visitedCodes)
    assertTrue("FR" in passport.bucketCodes)
    assertTrue(passport.badges().first { it.id == "first_stamp" }.unlocked)
    assertTrue(passport.badges().first { it.id == "hemisphere_hopper" }.unlocked)

    val trip = expRepo.addTripCountdown("Tokyo Spring Trip", "JP", daysFromNow = 5, fxCurrencyCode = "JPY", fxTargetRate = 150.0)
    expRepo.toggleTripChecklist(trip.id, "passport")
    val savedTrips = expRepo.tripCountdownsFlow.first()
    assertTrue(savedTrips.any { it.id == trip.id && it.passportChecked && it.daysRemaining() >= 4 })

    expRepo.saveJetLagReminderConfig(
      com.example.data.local.JetLagReminderConfig(enabled = true, originCode = "US", destinationCode = "JP", leadDays = 2, usualBedtimeHour = 22)
    )
    assertTrue(expRepo.jetLagReminderFlow.first().enabled)

    // 5. Gemini Vision Menu/Receipt JSON Parser + USD FX Conversion
    val sampleReceiptJson = """
      {
        "headline": "Ichiran Ramen Shibuya",
        "summary": "Classic tonkotsu ramen meal with extra noodles.",
        "detectedCurrency": "JPY",
        "totalAmountLocal": 3040.0,
        "expenseCategory": "Dining",
        "dietaryAndSafetyAlerts": ["Contains pork broth", "Contains wheat/gluten"],
        "items": [
          {"originalText": "天然とんこつラーメン", "translatedText": "Natural Tonkotsu Ramen", "localPrice": 1520.0, "note": "Rich pork broth"}
        ]
      }
    """.trimIndent()
    val scanResult = com.example.data.ai.GeminiIntelligenceRepository.parsePhotoScanJson(
      rawJson = sampleReceiptJson,
      scanMode = com.example.data.ai.TravelPhotoScanMode.RECEIPT,
      fallbackCurrency = "JPY",
      liveRatesPerUsd = mapOf("JPY" to 152.0)
    )
    assertEquals("Ichiran Ramen Shibuya", scanResult.headline)
    assertEquals(20.0, scanResult.totalUsdEquivalent, 0.05)
    assertEquals(2, scanResult.dietaryAndSafetyAlerts.size)
    assertEquals(1, scanResult.items.size)

    // 6. Structured Gemini AI Day-by-Day Itinerary JSON Parser & Persistence
    val sampleItinJson = """
      {
        "title": "2-Day Tokyo Cultural Escape",
        "daylightTip": "Visit Senso-ji before 08:00 and catch golden hour at Shibuya Sky.",
        "holidayNote": "Check national Monday museum closures.",
        "days": [
          {
            "dayNumber": 1,
            "themeTitle": "Historic Asakusa & Modern Shibuya",
            "weatherNote": "Carry a light rain shell for afternoon drizzle.",
            "activities": [
              {"timeSlot": "Morning", "title": "Senso-ji Temple", "detail": "Explore Nakamise shopping street early."},
              {"timeSlot": "Afternoon", "title": "Meiji Jingu Shrine", "detail": "Forested walk near Harajuku station."},
              {"timeSlot": "Evening", "title": "Shibuya Crossing", "detail": "Watch sunset glow from Shibuya Sky."}
            ]
          }
        ]
      }
    """.trimIndent()
    val itinerary = com.example.data.ai.GeminiIntelligenceRepository.parseItineraryJson(sampleItinJson, jp, 2, "Culture")
    expRepo.saveItinerary(itinerary)
    val storedItins = expRepo.itinerariesFlow.first()
    assertTrue(storedItins.any { it.title == "2-Day Tokyo Cultural Escape" && it.days.first().activities.size == 3 })
  }

  @Test
  fun `new passport scratch map, safety transit guide, countdowns, scanner, and itinerary tabs render cleanly`() {
    composeTestRule.waitForIdle()

    // 1. Explore: Upgraded Solar Arc & Moon Calendar, City Safety/Water/Transit, and Travel Passport Scratch Map
    composeTestRule.onNodeWithTag("nav_item_explore").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("explore_clocks_list")
      .performScrollToNode(hasTestTag("golden_hour_stargazing_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("solar_arc_canvas").assertExists()

    composeTestRule.onNodeWithTag("explore_clocks_list")
      .performScrollToNode(hasTestTag("city_safety_transit_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("tap_water_safety_badge").assertExists()

    composeTestRule.onNodeWithTag("explore_clocks_list")
      .performScrollToNode(hasTestTag("travel_passport_scratch_map_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("passport_scratch_map_canvas").assertExists()

    // 2. Saved: Trip Countdown & Auto-Alerts + AI Trip Itinerary cards
    composeTestRule.onNodeWithTag("nav_item_saved").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("saved_offline_list")
      .performScrollToNode(hasTestTag("trip_countdown_alerts_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("trip_countdown_add_button").assertExists()

    composeTestRule.onNodeWithTag("saved_offline_list")
      .performScrollToNode(hasTestTag("ai_trip_itinerary_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("generate_itinerary_button").assertExists()

    // 3. AI Lab: Tab 4 (Vision Menu/Receipt Scanner) & Tab 5 (Itinerary Planner)
    composeTestRule.onNodeWithTag("nav_item_ai_lab").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("ai_studio_tabs")
      .performScrollToNode(hasTestTag("ai_tab_4"))
    composeTestRule.onNodeWithTag("ai_tab_4").assertExists().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("ai_menu_receipt_scanner_pane").assertExists()
    composeTestRule.onNodeWithTag("scanner_mode_receipt").assertExists().performClick()

    composeTestRule.onNodeWithTag("ai_studio_tabs")
      .performScrollToNode(hasTestTag("ai_tab_5"))
    composeTestRule.onNodeWithTag("ai_tab_5").assertExists().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("ai_trip_itinerary_card").assertExists()
  }

  @Test
  fun `room world clock repository, multi-api ingestion logs, rbac matrix, and encryption specs work offline`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = MeridianDatabase.getInstance(context)
    val clockRepo = com.example.data.local.WorldClockRepository(db.worldClockDao())
    val ingestionDao = db.apiIngestionDao()

    // 1. World Clock Room CRUD: Add, Label, Reorder, Remove
    val france = CountryCatalog.byCode("FR")
    val brazil = CountryCatalog.byCode("BR")
    clockRepo.addOrPinTimeZone(france, "Paris HQ")
    clockRepo.addOrPinTimeZone(brazil, "Rio Office")

    val savedAfterAdd = clockRepo.pinnedClocksFlow.first()
    assertTrue(savedAfterAdd.any { it.zoneId == france.zoneId && it.customLabel == "Paris HQ" })
    assertTrue(savedAfterAdd.any { it.zoneId == brazil.zoneId && it.customLabel == "Rio Office" })

    clockRepo.updateCustomLabel(france.zoneId, "EU Hub")
    val updatedFrance = db.worldClockDao().getClockByZoneId(france.zoneId)
    assertEquals("EU Hub", updatedFrance?.customLabel)

    val beforeMoveIdx = clockRepo.pinnedClocksFlow.first().indexOfFirst { it.zoneId == brazil.zoneId }
    assertTrue(beforeMoveIdx > 0)
    clockRepo.moveClock(brazil.zoneId, moveUp = true)
    val afterMoveIdx = clockRepo.pinnedClocksFlow.first().indexOfFirst { it.zoneId == brazil.zoneId }
    assertEquals(beforeMoveIdx - 1, afterMoveIdx)

    clockRepo.removeTimeZone(brazil.zoneId)
    assertTrue(db.worldClockDao().getClockByZoneId(brazil.zoneId) == null)

    // 2. Automated Multi-API Ingestion Telemetry Log persistence in Room
    val now = System.currentTimeMillis()
    val receipt = com.example.data.local.ApiIngestionLogEntity(
      id = "test_auto_sync_$now",
      providerName = "Open-Meteo Weather API",
      apiCategory = "WEATHER",
      regionCode = "FR",
      status = "SUCCESS",
      recordsIngested = 1,
      latencyMs = 142L,
      cacheTtlSeconds = 900,
      triggerSource = "AUTO_WORKMANAGER",
      checksumSha256 = com.example.data.local.MultiApiIngestionArchitectureCatalog.sha256ShortDigest("FR:$now"),
      ingestedAtMillis = now
    )
    ingestionDao.insertLog(receipt)
    val logs = ingestionDao.getRecentLogsSync(10)
    assertTrue(logs.any { it.id == receipt.id && it.triggerSource == "AUTO_WORKMANAGER" })

    // 3. Multi-API Schemas, 3-Tier Cache Policy, 4-Tier RBAC, Encryption & MET Norway Failover Parser
    assertEquals(6, com.example.data.local.MultiApiIngestionArchitectureCatalog.connectorSpecs.size)
    assertEquals(3, com.example.data.local.MultiApiIngestionArchitectureCatalog.offlineCacheTiers.size)
    assertEquals(4, com.example.security.RbacRole.entries.size)
    assertTrue(com.example.security.RbacRole.entries.all { it.firestoreRulesEnforcement.isNotBlank() })
    assertEquals(4, com.example.security.BiometricSecurityManager.encryptionProtocols.size)

    val sampleMetNorwayJson = """
      {
        "properties": {
          "timeseries": [
            {
              "data": {
                "instant": { "details": { "air_temperature": 18.5, "relative_humidity": 64.0, "wind_speed": 4.0 } },
                "next_1_hours": { "summary": { "symbol_code": "partlycloudy_day" } }
              }
            }
          ]
        }
      }
    """.trimIndent()
    val failoverWeather = com.example.data.remote.WeatherApiService().parseMetNorwayJson(sampleMetNorwayJson, france).getOrThrow()
    assertEquals(18.5, failoverWeather.tempCelsius, 0.01)
    assertEquals(64, failoverWeather.humidityPct)
    assertEquals("Partly Cloudy", failoverWeather.conditionLabel)
  }

  @Test
  fun `interactive world clock map and multi-api encryption architecture tabs render and interact cleanly`() {
    composeTestRule.waitForIdle()

    // 1. Explore tab: Interactive World Clock Map, Zoom & Search-to-Add Room persistence
    composeTestRule.onNodeWithTag("nav_item_explore").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("explore_clocks_list")
      .performScrollToNode(hasTestTag("interactive_world_clock_map_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("world_clock_timezone_canvas").assertExists()
    composeTestRule.onNodeWithTag("world_clock_map_inspector").assertExists()
    composeTestRule.onNodeWithTag("world_clock_map_filter_row")
      .performScrollToNode(hasTestTag("world_clock_zoom_chip"))
    composeTestRule.onNodeWithTag("world_clock_zoom_chip").assertExists().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("world_clock_map_search_input").performTextInput("Singapore")
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("world_clock_search_add_SG").assertExists().performClick()
    composeTestRule.waitForIdle()

    // 2. Control tab: Multi-API Ingestion & Encryption Protocols tab + 4-Tier RBAC tab
    composeTestRule.onNodeWithTag("nav_item_control").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("control_panel_list")
      .performScrollToNode(hasTestTag("technical_architecture_security_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("tab_ingestion_encryption").assertExists().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("ingestion_crypto_panel").assertExists()
  }

  @Test
  fun `full app 4k uhd display config, coil cache pipeline, ai 4k resolution, and settings controls work end to end`() = runBlocking<Unit> {
    val context = ApplicationProvider.getApplicationContext<Context>()

    // 1. 4K Hardware Display Profile vs Compact Handheld Profile
    val uhd4kProfile = com.example.util.UhdDisplayResolver.buildProfile(
      physicalWidthPx = 3840,
      physicalHeightPx = 2160,
      densityDpi = 480,
      screenWidthDp = 1440,
      isExpandedScreen = true,
      uhd4kEnabled = true,
      adaptive4kGridEnabled = true,
      aiResolutionCode = "4K"
    )
    assertTrue(uhd4kProfile.is4kHardwareDisplay)
    assertTrue(uhd4kProfile.isUltraWideViewport)
    assertEquals(3, uhd4kProfile.gridColumns)
    assertEquals(1360.dp, uhd4kProfile.maxContentWidthDp)
    assertEquals(androidx.compose.ui.graphics.FilterQuality.High, uhd4kProfile.imageFilterQuality)

    val phoneProfile = com.example.util.UhdDisplayResolver.buildProfile(
      physicalWidthPx = 1080,
      physicalHeightPx = 2400,
      densityDpi = 420,
      screenWidthDp = 411,
      isExpandedScreen = false,
      uhd4kEnabled = true,
      adaptive4kGridEnabled = true,
      aiResolutionCode = "4K"
    )
    assertFalse(phoneProfile.is4kHardwareDisplay)
    assertEquals(1, phoneProfile.gridColumns)
    assertEquals(840.dp, phoneProfile.maxContentWidthDp)

    // 2. Gemini 4K Visual Resolution enum mapping
    assertEquals(com.example.data.ai.ImageResolutionOption.RES_4K, com.example.data.ai.ImageResolutionOption.fromCode("4K"))
    assertEquals("4096px", com.example.data.ai.ImageResolutionOption.RES_4K.pixelTarget)
    assertEquals(com.example.data.ai.ImageResolutionOption.RES_2K, com.example.data.ai.ImageResolutionOption.fromCode("2K"))

    // 3. Coil 4K Pipeline respects uhd4kEnabled & dataSaverMode
    com.example.data.remote.CoilCacheProvider.initialize(context, uhd4kEnabled = true, dataSaverMode = false)
    assertTrue(com.example.data.remote.CoilCacheProvider.isUhd4kActive)
    com.example.data.remote.CoilCacheProvider.initialize(context, uhd4kEnabled = true, dataSaverMode = true)
    assertFalse(com.example.data.remote.CoilCacheProvider.isUhd4kActive)
    com.example.data.remote.CoilCacheProvider.initialize(context, uhd4kEnabled = true, dataSaverMode = false)

    // 4. PreferencesRepository persists 4K preferences
    val prefsRepo = com.example.data.local.PreferencesRepository(context)
    prefsRepo.updateSettings {
      it.copy(uhd4kEnabled = true, adaptive4kGridEnabled = true, aiImageResolution = "4K")
    }
    val savedPrefs = prefsRepo.settingsFlow.first()
    assertTrue(savedPrefs.uhd4kEnabled)
    assertTrue(savedPrefs.adaptive4kGridEnabled)
    assertEquals("4K", savedPrefs.aiImageResolution)

    // 5. SettingsScreen renders 4K Ultra-HD controls & AI Studio renders 4K chip
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("nav_item_ai_lab").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("ai_tab_2").assertExists().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("image_res_4k").assertExists()

    composeTestRule.onNodeWithTag("nav_item_control").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("open_settings_screen_button").assertExists().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_screen_list")
      .performScrollToNode(hasTestTag("settings_4k_uhd_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_toggle_uhd_4k").assertExists().performClick()
    composeTestRule.onNodeWithTag("settings_toggle_adaptive_4k_grid").assertExists().performClick()
    composeTestRule.onNodeWithTag("settings_ai_res_4k").assertExists().performClick()
  }

  @Test
  fun `market overlap, 4k bio-weather radar, story threader, walking tour, layover concierge, and 4k poster exporter work end to end`() = runBlocking<Unit> {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val autoRepo = com.example.data.local.AutoIntelligenceSuiteRepository(context)
    val jp = CountryCatalog.byCode("JP")
    val gb = CountryCatalog.byCode("GB")
    val now = 1_760_000_000_000L

    // 1. Global Market Exchange Sessions & Cross-Zone Golden Overlap Finder
    val sessions = com.example.data.local.AutoIntelligenceSuiteRepository.evaluateExchangeSessions(now)
    assertEquals(7, sessions.size)
    assertTrue(sessions.all { it.statusBadge.isNotBlank() && it.countdownLabel.isNotBlank() })

    val overlapSlots = com.example.data.local.AutoIntelligenceSuiteRepository.computeGoldenMeetingOverlap(
      activeCountry = jp,
      pinnedClocks = emptyList(),
      nowMillis = now
    )
    assertEquals(24, overlapSlots.size)
    assertTrue(overlapSlots.any { it.overlapScorePct >= 60 })

    // 2. 4K Severe Weather Radar & Barometric Migraine/Comfort Index + DataStore Auto-Persistence
    val stormyWeather = com.example.data.local.WeatherCacheEntity(
      countryCode = "JP",
      cityName = "Tokyo",
      latitude = 35.6762,
      longitude = 139.6503,
      tempCelsius = 16.0,
      feelsLikeCelsius = 15.0,
      weatherCode = 65,
      conditionLabel = "Heavy Rain",
      humidityPct = 88,
      windKph = 28.0,
      uvIndex = 2.0,
      severeAlertTitle = "Typhoon Outer Band Advisory",
      severeAlertSeverity = "HIGH",
      hourlyTempsCsv = "15,16,16,15,14",
      fetchedAtMillis = now
    )
    val bioReport = com.example.data.local.AutoIntelligenceSuiteRepository.deriveBarometricBioWeatherReport(
      country = jp,
      weather = stormyWeather,
      nowMillis = now
    )
    assertEquals(24, bioReport.hourlyRadarFrames.size)
    assertTrue(bioReport.migraineRiskLevel.startsWith("HIGH"))
    assertTrue(bioReport.runningComfortScore in 18..98)
    autoRepo.saveAutoRefreshedBioWeather(bioReport)
    assertEquals(now, autoRepo.lastAutoSyncMillisFlow.first())

    // 3. Multi-Country Story Comparison & Chronological Timeline Threader
    val comparison = com.example.data.local.AutoIntelligenceSuiteRepository.buildStoryComparisonAndTimeline(
      activeCountry = jp,
      comparisonCountry = gb,
      articles = emptyList(),
      bookmarks = emptyList()
    )
    assertEquals("JP", comparison.primaryCountryCode)
    assertEquals("GB", comparison.secondaryCountryCode)
    assertTrue(comparison.timelineThread.isNotEmpty())

    // 4. Offline Neighborhood Audio Walking Tour & Stop Completion Persistence
    val jpTour = com.example.data.local.AutoIntelligenceSuiteRepository.buildWalkingTourForCountry(jp)
    assertEquals(5, jpTour.stops.size)
    assertTrue(jpTour.stops.first().landmarkTitle.contains("Senso-ji"))
    autoRepo.toggleWalkingStopCompleted("JP_1")
    assertTrue("JP_1" in autoRepo.completedTourStopsFlow.first())

    // 5. Layover Concierge & Offline Transit Cheat-Sheet (4h airside vs 8h downtown exploration)
    val shortLayover = com.example.data.local.AutoIntelligenceSuiteRepository.buildLayoverConciergePlan(jp, 4)
    assertFalse(shortLayover.canLeaveAirportSafely)
    val longLayover = com.example.data.local.AutoIntelligenceSuiteRepository.buildLayoverConciergePlan(jp, 8)
    assertTrue(longLayover.canLeaveAirportSafely)
    assertEquals("HND", longLayover.airportIata)
    assertTrue(longLayover.timetable.size >= 4)

    // 6. 4K Dynamic Wallpaper & Executive Briefing Poster Exporter
    val posterFile = com.example.util.ReportExporter.export4kExecutivePosterAndShare(
      context = context,
      baseBitmap = null,
      countryName = "Japan",
      cityName = "Tokyo",
      liveTime = "09:42:00",
      weatherSummary = "18°C • Clear Sky",
      topHeadline = "Tokyo Expands High-Speed Rail & Climate Telemetry Network",
      posterStyle = "WALLPAPER"
    ).getOrThrow()
    assertTrue(posterFile.exists() && posterFile.length() > 1024L)
  }

  @Test
  fun `all six new auto-updating intelligence cards render and interact cleanly across screens`() {
    composeTestRule.waitForIdle()

    // 1. Pulse Dashboard: 4K Weather Radar & Bio-Comfort card + Story Comparison & Timeline card
    composeTestRule.onNodeWithTag("pulse_dashboard_list")
      .performScrollToNode(hasTestTag("weather_radar_bio_comfort_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("weather_radar_4k_canvas").assertExists()
    composeTestRule.onNodeWithTag("barometric_migraine_advisory_box").assertExists()

    composeTestRule.onNodeWithTag("pulse_dashboard_list")
      .performScrollToNode(hasTestTag("story_comparison_timeline_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("story_tab_timeline").assertExists().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("story_timeline_thread_column").assertExists()

    // 2. Explore Clocks: Global Market Hours & Overlap Finder + Offline Audio Walking Tour
    composeTestRule.onNodeWithTag("nav_item_explore").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("explore_clocks_list")
      .performScrollToNode(hasTestTag("global_market_overlap_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("global_market_exchanges_row").assertExists()
    composeTestRule.onNodeWithTag("golden_overlap_jump_best_chip").assertExists().performClick()

    composeTestRule.onNodeWithTag("explore_clocks_list")
      .performScrollToNode(hasTestTag("offline_audio_walking_tour_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("walking_tour_stops_row").assertExists()
    composeTestRule.onNodeWithTag("walking_tour_stop_2").assertExists().performClick()

    // 3. Saved Vault: Layover Concierge & Offline Rail Guide
    composeTestRule.onNodeWithTag("nav_item_saved").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("saved_offline_list")
      .performScrollToNode(hasTestTag("layover_concierge_transit_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("layover_hours_14").assertExists().performClick()
    composeTestRule.onNodeWithTag("layover_verdict_banner").assertExists()

    // 4. AI Lab (Tab 2 Visual Studio): 4K Dynamic Wallpaper & Executive Briefing Poster Exporter
    composeTestRule.onNodeWithTag("nav_item_ai_lab").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("ai_tab_2").assertExists().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("executive_4k_poster_exporter_card").assertExists()
    composeTestRule.onNodeWithTag("poster_style_briefing").assertExists().performClick()
  }

  @Test
  fun `dynamic world clock dashboard widget renders multi-zone clocks with automatic DST detection and transition previews`() {
    // 1. Verify DST detection across Northern Hemisphere, Southern Hemisphere, Fixed UTC, and half-hour zones
    val julySummerUtcMillis = 1783684800000L // July 2026
    val decWinterUtcMillis = 1796817600000L // December 2026

    val nySummer = com.example.util.WorldClockFormatter.inspectDstAdjustment("America/New_York", julySummerUtcMillis)
    assertTrue(nySummer.observesDst)
    assertTrue(nySummer.isCurrentlyInDst)
    assertEquals("UTC-4", nySummer.currentOffsetLabel)
    assertTrue(nySummer.nextTransitionLabel.startsWith("Fall Back"))

    val nyWinter = com.example.util.WorldClockFormatter.inspectDstAdjustment("America/New_York", decWinterUtcMillis)
    assertFalse(nyWinter.isCurrentlyInDst)
    assertEquals("UTC-5", nyWinter.currentOffsetLabel)
    assertTrue(nyWinter.nextTransitionLabel.startsWith("Spring Forward"))

    val sydneySummerDec = com.example.util.WorldClockFormatter.inspectDstAdjustment("Australia/Sydney", decWinterUtcMillis)
    assertTrue(sydneySummerDec.isCurrentlyInDst)
    assertEquals("UTC+11", sydneySummerDec.currentOffsetLabel)

    val tokyoFixed = com.example.util.WorldClockFormatter.inspectDstAdjustment("Asia/Tokyo", julySummerUtcMillis)
    assertFalse(tokyoFixed.observesDst)
    assertFalse(tokyoFixed.isCurrentlyInDst)
    assertEquals("UTC+9", tokyoFixed.currentOffsetLabel)

    val indiaHalfHour = com.example.util.WorldClockFormatter.inspectDstAdjustment("Asia/Kolkata", julySummerUtcMillis)
    assertFalse(indiaHalfHour.observesDst)
    assertEquals("UTC+5:30", indiaHalfHour.currentOffsetLabel)

    // 2. Verify Dynamic World Clock Dashboard Widget renders and responds to controls on Pulse Dashboard
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("pulse_dashboard_list")
      .performScrollToNode(hasTestTag("dynamic_world_clock_dashboard_widget"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("dynamic_clock_primary_time").assertExists()
    composeTestRule.onNodeWithTag("dynamic_clock_multi_zone_grid").assertExists()
    composeTestRule.onNodeWithTag("dynamic_clock_12_24_toggle").assertExists().performClick()
    composeTestRule.onNodeWithTag("dynamic_clock_dst_preview_180").assertExists().performClick()
    composeTestRule.onNodeWithTag("dynamic_clock_add_zone_button").assertExists().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("dynamic_clock_zone_drawer").assertExists()
    composeTestRule.onNodeWithTag("dynamic_clock_sync_widget_button").assertExists()
    composeTestRule.onNodeWithTag("dynamic_clock_pin_widget_button").assertExists()
  }

  @Test
  fun `biometric security manager aes-256-gcm aad rejects wrong aad and ciphertext tampering`() {
    val secretJson = """{"token":"triglobe-secret-payload","scope":"news_weather_clock"}"""
    val sealed = com.example.security.BiometricSecurityManager.encryptWithAad(
      plainText = secretJson,
      aad = "vault:NEWS_US"
    )
    assertTrue(sealed.startsWith("GCM2:"))
    assertFalse(sealed.contains("triglobe-secret-payload"))

    // 1. Valid AAD succeeds
    assertEquals(
      secretJson,
      com.example.security.BiometricSecurityManager.decryptWithAad(sealed, "vault:NEWS_US")
    )

    // 2. Wrong AAD fails authentication tag check
    assertEquals(
      "",
      com.example.security.BiometricSecurityManager.decryptWithAad(sealed, "vault:NEWS_JP")
    )

    // 3. Single-byte tamper in Base64 payload fails GCM tag verification
    val b64 = sealed.removePrefix("GCM2:")
    val bytes = android.util.Base64.decode(b64, android.util.Base64.NO_WRAP)
    bytes[bytes.size - 1] = (bytes[bytes.size - 1].toInt() xor 0xFF).toByte()
    val tampered = "GCM2:" + android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
    assertEquals(
      "",
      com.example.security.BiometricSecurityManager.decryptWithAad(tampered, "vault:NEWS_US")
    )
  }

  @Test
  fun `encrypted ingestion vault helper seals news weather clock and radar into room v8 and rejects corrupted digests`() = runBlocking<Unit> {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = com.example.data.local.MeridianDatabase.getInstance(context)
    val vaultDao = db.encryptedIngestionDao()
    vaultDao.clearAll()

    val now = 1_765_000_000_000L
    val weather = com.example.data.local.WeatherCacheEntity(
      countryCode = "JP",
      cityName = "Tokyo",
      latitude = 35.6762,
      longitude = 139.6503,
      tempCelsius = 19.4,
      feelsLikeCelsius = 18.9,
      weatherCode = 2,
      conditionLabel = "Partly Cloudy",
      humidityPct = 61,
      windKph = 14.5,
      uvIndex = 4.0,
      severeAlertTitle = null,
      severeAlertSeverity = null,
      hourlyTempsCsv = "18,19,20,21",
      fetchedAtMillis = now
    )
    val article = com.example.data.local.CachedArticleEntity(
      id = "art_jp_enc_1",
      countryCode = "JP",
      title = "Tokyo Grid Deploys Automated Sub-Minute Telemetry",
      summary = "Encrypted edge sensors stream live atmospheric metrics.",
      offlineBody = "Full offline article text stored securely.",
      category = "Tech",
      tagsCsv = "Energy,Telemetry",
      imageUrl = null,
      videoUrl = null,
      sourceName = "NHK World",
      sourceUrl = null,
      publishedAtMillis = now,
      fetchedAtMillis = now,
      bookmarked = true
    )
    val clockSnapshot = com.example.data.remote.WorldClockSyncSnapshot(
      zoneId = "Asia/Tokyo",
      authoritativeUtcMillis = now + 120L,
      clockDriftMillis = 120L,
      utcOffsetLabel = "UTC+09:00",
      isDstActive = false,
      providerName = "TimeAPI.io",
      syncedAtMillis = now
    )
    val radarSnapshot = com.example.data.remote.RadarManifestSnapshot(
      host = "https://tilecache.rainviewer.com",
      radarFrames = listOf(
        com.example.data.remote.RadarFrameSpec(
          timestampSec = 1_765_000_000L,
          path = "/v2/radar/1765000000",
          isNowcast = false,
          layerType = com.example.data.remote.RadarLayerType.PRECIPITATION_RADAR
        )
      ),
      satelliteFrames = emptyList(),
      fetchedAtMillis = now,
      isLive = true
    )

    assertTrue(com.example.sync.EncryptedIngestionVaultHelper.encryptAndStoreWeather(vaultDao, weather, "Open-Meteo"))
    assertTrue(com.example.sync.EncryptedIngestionVaultHelper.encryptAndStoreNews(vaultDao, "JP", listOf(article)))
    assertTrue(com.example.sync.EncryptedIngestionVaultHelper.encryptAndStoreClock(vaultDao, "JP", clockSnapshot))
    assertTrue(com.example.sync.EncryptedIngestionVaultHelper.encryptAndStoreRadarManifest(vaultDao, "JP", radarSnapshot))

    assertEquals(4, vaultDao.observeVaultCount().first())

    val weatherEntry = vaultDao.getByKeySync("WEATHER_JP")!!
    assertTrue(weatherEntry.encryptedPayload.startsWith("GCM2:"))
    assertFalse(weatherEntry.encryptedPayload.contains("Tokyo"))
    val recoveredWeather = com.example.sync.EncryptedIngestionVaultHelper.decryptWeather(weatherEntry)!!
    assertEquals("Tokyo", recoveredWeather.cityName)
    assertEquals(19.4, recoveredWeather.tempCelsius, 0.01)

    // Digest mismatch must fail verification
    val corruptedDigestEntry = weatherEntry.copy(payloadSha256 = "0".repeat(64))
    org.junit.Assert.assertNull(com.example.sync.EncryptedIngestionVaultHelper.decryptWeather(corruptedDigestEntry))

    val newsEntry = vaultDao.getByKeySync("NEWS_JP")!!
    val recoveredNews = com.example.sync.EncryptedIngestionVaultHelper.decryptNewsArticles(newsEntry)!!
    assertEquals(1, recoveredNews.size)
    assertEquals("Tokyo Grid Deploys Automated Sub-Minute Telemetry", recoveredNews.first().title)

    val clockEntry = vaultDao.getByKeySync("CLOCK_Asia_Tokyo")!!
    val recoveredClock = com.example.sync.EncryptedIngestionVaultHelper.decryptClockSnapshot(clockEntry)!!
    assertEquals("Asia/Tokyo", recoveredClock.zoneId)
    assertEquals(120L, recoveredClock.clockDriftMillis)
    assertTrue(recoveredClock.fromOfflineCache)
  }

  @Test
  fun `world clock cache and preferences repository persist aes-256-gcm aad encrypted snapshots offline`() = runBlocking<Unit> {
    val context = ApplicationProvider.getApplicationContext<Context>()

    // 1. WorldClockRemoteSource encrypts fetched TimeAPI.io JSON and removes legacy plaintext keys
    val fakeClient = okhttp3.OkHttpClient.Builder()
      .addInterceptor { chain ->
        val json = """{"timeZone":"America/New_York","dstActive":true,"dateTime":"2026-07-10T12:30:00"}"""
        okhttp3.Response.Builder()
          .request(chain.request())
          .protocol(okhttp3.Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body(
            with(okhttp3.ResponseBody.Companion) {
              json.toResponseBody(
                with(okhttp3.MediaType.Companion) { "application/json".toMediaType() }
              )
            }
          )
          .build()
      }
      .build()
    val clockSource = com.example.data.remote.WorldClockRemoteSource(
      context = context,
      clientProvider = { fakeClient }
    )
    val fetched = clockSource.fetchAuthoritativeClock("America/New_York").getOrThrow()
    assertEquals("America/New_York", fetched.zoneId)
    assertTrue(fetched.isDstActive)

    val clockPrefs = context.getSharedPreferences("triglobe_clock_sync_cache", Context.MODE_PRIVATE)
    val rawCipher = clockPrefs.getString("encrypted_clock_snapshot_v2", "") ?: ""
    assertTrue(rawCipher.startsWith("GCM2:"))
    assertFalse(rawCipher.contains("America/New_York"))
    assertFalse(clockPrefs.contains("zone_id"))

    val offlineClock = com.example.data.remote.WorldClockRemoteSource(context = context).loadCachedSnapshot()
    assertEquals("America/New_York", offlineClock.zoneId)
    assertTrue(offlineClock.fromOfflineCache)

    // 2. PreferencesRepository encrypts UserSettingsState snapshot and decrypts cleanly
    val prefsRepo = com.example.data.local.PreferencesRepository(context)
    val previousSettings = prefsRepo.settingsFlow.first()
    try {
      prefsRepo.updateSettings {
        it.copy(
          preferredCountry = "DE",
          preferredState = "Berlin",
          biometricLockEnabled = true,
          watchlistKeywordsCsv = "Quantum,Energy"
        )
      }
      val envelope = prefsRepo.readDecryptedSettingsEnvelope()!!
      assertEquals("DE", envelope.preferredCountry)
      assertEquals("Berlin", envelope.preferredState)
      assertTrue(envelope.biometricLockEnabled)
      assertEquals("Quantum,Energy", envelope.watchlistKeywordsCsv)
    } finally {
      prefsRepo.updateSettings { previousSettings }
    }
  }

  @Test
  fun `cloud vault crypto supports cross-device same-uid decryption and blocks cross-user or tampered envelopes`() {
    val uidAlice = "firebase_uid_alice_999"
    val uidBob = "firebase_uid_bob_777"

    // 1. User settings + profile E2E encryption
    val settings = com.example.data.local.UserSettingsState(
      preferredCountry = "FR",
      preferredState = "Paris",
      languageCode = "fr",
      themeMode = "DARK",
      biometricLockEnabled = true,
      watchlistKeywordsCsv = "Aerospace,AI"
    )
    val profileBlob = com.example.security.CloudVaultCrypto.encryptUserSettingsEnvelope(
      userId = uidAlice,
      settings = settings,
      displayName = "Alice Meridian",
      email = "alice@example.org"
    )
    assertTrue(profileBlob.startsWith("CGCM1:"))
    assertFalse(profileBlob.contains("alice@example.org"))
    assertFalse(profileBlob.contains("Paris"))

    val decryptedProfile = com.example.security.CloudVaultCrypto.decryptUserSettingsEnvelope(uidAlice, profileBlob)!!
    assertEquals("Alice Meridian", decryptedProfile.displayName)
    assertEquals("alice@example.org", decryptedProfile.email)
    assertEquals("FR", decryptedProfile.preferredCountry)
    assertEquals("Paris", decryptedProfile.preferredState)
    assertTrue(decryptedProfile.biometricLockEnabled)

    // Cross-user decryption fails
    org.junit.Assert.assertNull(com.example.security.CloudVaultCrypto.decryptUserSettingsEnvelope(uidBob, profileBlob))

    // 2. Bookmark E2E encryption (bound to docId + uid)
    val article = com.example.data.local.CachedArticleEntity(
      id = "doc_bookmark_42",
      countryCode = "FR",
      title = "Paris Clean Fusion Milestone",
      summary = "Encrypted cloud bookmark summary.",
      offlineBody = "Full offline article payload protected by AEAD.",
      category = "Science",
      tagsCsv = "Fusion,Energy",
      imageUrl = null,
      videoUrl = null,
      sourceName = "Le Monde",
      sourceUrl = null,
      publishedAtMillis = 1_765_000_000_000L,
      fetchedAtMillis = 1_765_000_000_000L,
      bookmarked = true,
      personalNote = "Review lab paper Friday",
      aiConciseSummary = "Concise AI brief",
      isReadOffline = true
    )
    val bookmarkBlob = com.example.security.CloudVaultCrypto.encryptBookmarkEnvelope(
      userId = uidAlice,
      docId = "doc_bookmark_42",
      article = article
    )
    assertTrue(bookmarkBlob.startsWith("CGCM1:"))
    assertFalse(bookmarkBlob.contains("Review lab paper Friday"))

    val recoveredBookmark = com.example.security.CloudVaultCrypto.decryptBookmarkEnvelope(
      userId = uidAlice,
      docId = "doc_bookmark_42",
      envelope = bookmarkBlob
    )!!
    assertEquals("Paris Clean Fusion Milestone", recoveredBookmark.title)
    assertEquals("Review lab paper Friday", recoveredBookmark.personalNote)
    assertTrue(recoveredBookmark.readOffline)

    // Transplanted docId or wrong UID must fail AAD check
    org.junit.Assert.assertNull(com.example.security.CloudVaultCrypto.decryptBookmarkEnvelope(uidAlice, "other_doc", bookmarkBlob))
    org.junit.Assert.assertNull(com.example.security.CloudVaultCrypto.decryptBookmarkEnvelope(uidBob, "doc_bookmark_42", bookmarkBlob))

    // 3. Saved Location E2E encryption
    val japan = CountryCatalog.byCode("JP")
    val locBlob = com.example.security.CloudVaultCrypto.encryptLocationEnvelope(
      userId = uidAlice,
      docId = "JP",
      country = japan,
      order = 2
    )
    val recoveredLoc = com.example.security.CloudVaultCrypto.decryptLocationEnvelope(uidAlice, "JP", locBlob)!!
    assertEquals("JP", recoveredLoc.countryCode)
    assertEquals("Asia/Tokyo", recoveredLoc.zoneId)
    assertEquals(2, recoveredLoc.displayOrder)
    org.junit.Assert.assertNull(com.example.security.CloudVaultCrypto.decryptLocationEnvelope(uidBob, "JP", locBlob))
  }

  @Test
  fun `control panel displays encrypted ingestion vault metrics and cloud e2e telemetry`() {
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("nav_item_control").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("control_panel_list")
      .performScrollToNode(hasTestTag("sql_cloud_database_inspector_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("sql_cloud_database_inspector_card").assertExists()
    composeTestRule.onNodeWithTag("sql_encrypted_vault_count_tile").assertExists()

    composeTestRule.onNodeWithTag("control_panel_list")
      .performScrollToNode(hasTestTag("technical_architecture_security_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("tab_ingestion_encryption").assertExists().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("encrypted_ingestion_vault_banner").assertExists()

    composeTestRule.onNodeWithTag("control_panel_list")
      .performScrollToNode(hasTestTag("admin_monitoring_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("admin_monitoring_card").assertExists()
    composeTestRule.onNodeWithTag("admin_monitoring_role_badge").assertExists()
    composeTestRule.onNodeWithTag("admin_monitoring_locked_notice").assertExists()

    composeTestRule.onNodeWithTag("control_panel_list")
      .performScrollToNode(hasTestTag("toggle_fx_alerts"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("toggle_fx_alerts").assertExists()
    composeTestRule.onNodeWithTag("toggle_travel_reminders").assertExists()
  }

  @Test
  fun `custom notification settings encrypt round-trip across repository and cloud vault`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val prefsRepo = com.example.data.local.PreferencesRepository(context)
    val previousSettings = prefsRepo.settingsFlow.first()
    try {
      prefsRepo.updateSettings {
        it.copy(
          severeWeatherAlerts = false,
          breakingNewsAlerts = true,
          fxAlertsEnabled = false,
          travelRemindersEnabled = false,
          quietHoursStart = 23,
          quietHoursEnd = 6
        )
      }
      val decryptedLocal = prefsRepo.readDecryptedSettingsEnvelope()!!
      assertFalse(decryptedLocal.severeWeatherAlerts)
      assertTrue(decryptedLocal.breakingNewsAlerts)
      assertFalse(decryptedLocal.fxAlertsEnabled)
      assertFalse(decryptedLocal.travelRemindersEnabled)
      assertEquals(23, decryptedLocal.quietHoursStart)
      assertEquals(6, decryptedLocal.quietHoursEnd)

      val latest = prefsRepo.settingsFlow.first()
      val uid = "firebase_uid_notify_sync_101"
      val cloudEnvelope = com.example.security.CloudVaultCrypto.encryptUserSettingsEnvelope(
        userId = uid,
        settings = latest,
        displayName = "Notify Sync",
        email = "notify@example.org"
      )
      val decryptedCloud = com.example.security.CloudVaultCrypto.decryptUserSettingsEnvelope(uid, cloudEnvelope)!!
      assertFalse(decryptedCloud.severeWeatherAlerts)
      assertTrue(decryptedCloud.breakingNewsAlerts)
      assertFalse(decryptedCloud.fxAlertsEnabled)
      assertFalse(decryptedCloud.travelRemindersEnabled)
      assertEquals(23, decryptedCloud.quietHoursStart)
      assertEquals(6, decryptedCloud.quietHoursEnd)

      // Quiet hours disabled (0 == 0) must allow alerts 24/7
      val alwaysOnSettings = latest.copy(quietHoursStart = 0, quietHoursEnd = 0)
      assertFalse(com.example.sync.AlertNotificationManager.isInQuietHours(alwaysOnSettings))
    } finally {
      prefsRepo.updateSettings { previousSettings }
    }
  }

  @Test
  fun `world news category customization supports Politics Finance Tech Environment and encrypted sync`() = runBlocking<Unit> {
    assertTrue(CountryCatalog.categories.contains("Politics"))
    assertTrue(CountryCatalog.categories.contains("Finance"))
    assertTrue(CountryCatalog.categories.contains("Environment"))
    assertTrue(CountryCatalog.categories.contains("Tech"))
    assertEquals("Technology", CountryCatalog.displayLabel("Tech"))
    assertEquals(
      listOf("Politics", "Tech", "Environment", "Finance"),
      CountryCatalog.parsePreferredCategoriesCsv("Politics,Technology,Environment,Finance")
    )
    assertTrue(CountryCatalog.categoryMatches("Technology", "Tech"))
    assertTrue(CountryCatalog.categoryMatches("Markets", "Finance"))

    val context = ApplicationProvider.getApplicationContext<Context>()
    val prefsRepo = com.example.data.local.PreferencesRepository(context)
    val previousSettings = prefsRepo.settingsFlow.first()
    try {
      prefsRepo.updateSettings {
        it.copy(preferredNewsCategoriesCsv = "Politics,Tech,Environment,Finance")
      }
      val localEnvelope = prefsRepo.readDecryptedSettingsEnvelope()!!
      assertEquals("Politics,Tech,Environment,Finance", localEnvelope.preferredNewsCategoriesCsv)
      assertEquals(
        listOf("Politics", "Tech", "Environment", "Finance"),
        localEnvelope.preferredNewsCategories()
      )

      val uid = "firebase_uid_feed_custom_202"
      val cloudBlob = com.example.security.CloudVaultCrypto.encryptUserSettingsEnvelope(
        userId = uid,
        settings = localEnvelope,
        displayName = "Feed Reader",
        email = "feed@example.org"
      )
      val decryptedCloud = com.example.security.CloudVaultCrypto.decryptUserSettingsEnvelope(uid, cloudBlob)!!
      assertEquals("Politics,Tech,Environment,Finance", decryptedCloud.preferredNewsCategoriesCsv)

      // Reset before Compose interaction so UI test starts from default All Topics
      prefsRepo.updateSettings { it.copy(preferredNewsCategoriesCsv = "") }

      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("pulse_dashboard_list")
        .performScrollToNode(hasTestTag("category_filter_row"))
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithTag("category_filter_row")
        .performScrollToNode(hasTestTag("category_chip_Politics"))
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("category_chip_Politics").assertExists()
      composeTestRule.onNodeWithTag("category_filter_row")
        .performScrollToNode(hasTestTag("category_chip_Finance"))
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("category_chip_Finance").assertExists()

      composeTestRule.onNodeWithTag("customize_news_feed_button").assertExists().performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("customize_news_feed_dialog").assertExists()
      composeTestRule.onNodeWithTag("preset_core_brief_button").performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("save_custom_feed_button").performClick()
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithTag("custom_feed_summary_banner").assertExists()
      composeTestRule.onNodeWithTag("category_filter_row")
        .performScrollToNode(hasTestTag("category_chip_My Feed"))
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("category_chip_My Feed").assertExists()
    } finally {
      prefsRepo.updateSettings { previousSettings }
    }
  }

  @Test
  fun `global geodata includes all countries states and districts with resolution and persistence`() = runBlocking {
    val allCountries = GlobalWorldDirectory.allCountries
    assertTrue("Expected at least 245 countries/territories, found ${allCountries.size}", allCountries.size >= 245)

    // Every country must have at least one state/region and unique state codes
    allCountries.forEach { country ->
      val states = GlobalWorldDirectory.statesForCountry(country.code)
      assertTrue("Country ${country.code} (${country.name}) had no states", states.isNotEmpty())
    }

    // Verify broad global countries beyond the initial featured set have real states & districts/cities
    val checkCountries = listOf("US", "IN", "GB", "FR", "DE", "JP", "BR", "CA", "AU", "TH", "VN", "EG", "AR", "PL", "TR", "KE", "PK", "BD", "SG", "KR", "MX", "IT", "ES", "ID", "NG")
    checkCountries.forEach { cc ->
      val states = GlobalWorldDirectory.statesForCountry(cc)
      assertTrue("Expected states for $cc", states.isNotEmpty())
      val districtsInCountry = GlobalWorldDirectory.districtsForCountry(cc)
      assertTrue("Expected districts/cities for $cc", districtsInCountry.isNotEmpty())
      // Check first few states in each sampled country each have non-empty districts/cities
      states.take(5).forEach { st ->
        val dists = GlobalWorldDirectory.districtsForState(cc, st.code)
        assertTrue("Expected districts/cities for $cc/${st.code} (${st.name})", dists.isNotEmpty())
      }
    }

    // Verify specific hierarchical drills and district/county + city distinction
    val odisha = GlobalWorldDirectory.findState("IN", "Odisha")
    assertTrue("Odisha state should exist in IN", odisha != null)
    val odishaDistricts = GlobalWorldDirectory.districtsForState("IN", odisha!!.code)
    assertTrue("Odisha should have multiple districts & cities", odishaDistricts.size >= 25)
    assertTrue("Odisha should include Bhubaneswar", odishaDistricts.any { it.name.equals("Bhubaneswar", ignoreCase = true) })

    val caState = GlobalWorldDirectory.findState("US", "California")!!
    val caItems = GlobalWorldDirectory.districtsForState("US", caState.code)
    assertTrue("California should have counties (District) and cities", caItems.any { it.kind == "District" } && caItems.any { it.kind == "City" })

    val idf = GlobalWorldDirectory.findState("FR", "Île-de-France")!!
    val idfCities = GlobalWorldDirectory.districtsForState("FR", idf.code)
    assertTrue("Île-de-France should include Paris", idfCities.any { it.name.equals("Paris", ignoreCase = true) })

    // Verify resolveRegionTarget handles Country -> State -> District/City overrides cleanly
    val target = CountryCatalog.resolveRegionTarget("IN", "Odisha", "Bhubaneswar")
    assertEquals("IN", target.code)
    assertEquals("Bhubaneswar, Odisha", target.capitalCity)
    assertEquals("Asia/Kolkata", target.zoneId)

    // Verify PreferencesRepository + CloudVaultCrypto preserve preferredDistrict
    val context = ApplicationProvider.getApplicationContext<Context>()
    val prefsRepo = com.example.data.local.PreferencesRepository(context)
    val prev = prefsRepo.settingsFlow.first()
    try {
      prefsRepo.updateSettings {
        it.copy(
          preferredCountry = "IN",
          preferredState = "Odisha",
          preferredDistrict = "Bhubaneswar"
        )
      }
      val localDecrypted = prefsRepo.readDecryptedSettingsEnvelope()!!
      assertEquals("Bhubaneswar", localDecrypted.preferredDistrict)

      val latest = prefsRepo.settingsFlow.first()
      assertEquals("Bhubaneswar", latest.preferredDistrict)

      val uid = "firebase_uid_geodata_303"
      val cloudBlob = com.example.security.CloudVaultCrypto.encryptUserSettingsEnvelope(
        userId = uid,
        settings = latest,
        displayName = "Geo Traveler",
        email = "geo@example.org"
      )
      val cloudDecrypted = com.example.security.CloudVaultCrypto.decryptUserSettingsEnvelope(uid, cloudBlob)!!
      assertEquals("IN", cloudDecrypted.preferredCountry)
      assertEquals("Odisha", cloudDecrypted.preferredState)
      assertEquals("Bhubaneswar", cloudDecrypted.preferredDistrict)
    } finally {
      prefsRepo.updateSettings { prev }
    }
  }

  @Test
  fun `three-tier global atlas dialog drills country to state to district and selects city cleanly`() {
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("open_country_state_directory_chip").assertExists().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("country_state_directory_dialog").assertExists()

    composeTestRule.onNodeWithTag("directory_search_input").performTextInput("Thailand")
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("browse_states_TH").assertExists().performClick()
    composeTestRule.waitForIdle()

    // Now on States tab for Thailand; search Bangkok and open its Districts & Cities tab
    composeTestRule.onNodeWithTag("directory_search_input").performTextInput("Bangkok")
    composeTestRule.waitForIdle()
    val thBangkokState = GlobalWorldDirectory.findState("TH", "Bangkok")!!
    composeTestRule.onNodeWithTag("browse_districts_${thBangkokState.code}").assertExists().performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("tab_state_districts").assertExists()
    composeTestRule.onNodeWithTag("district_kind_filter_all").assertExists()
    val firstDistrict = GlobalWorldDirectory.districtsForState("TH", thBangkokState.code).first()
    composeTestRule.onNodeWithTag("dir_district_${firstDistrict.code}").assertExists().performClick()
    composeTestRule.waitForIdle()

    // Dialog should close after selecting the district/city
    assertTrue(composeTestRule.onAllNodesWithTag("country_state_directory_dialog").fetchSemanticsNodes().isEmpty())
  }
}
