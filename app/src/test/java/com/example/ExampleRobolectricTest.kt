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
import androidx.compose.ui.test.onAllNodesWithTag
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
    composeTestRule.onNodeWithTag("category_chip_Tech").assertExists()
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
}

