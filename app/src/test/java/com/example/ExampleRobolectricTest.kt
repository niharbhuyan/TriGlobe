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
}
