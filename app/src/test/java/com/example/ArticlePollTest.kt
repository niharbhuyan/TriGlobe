package com.example

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.data.cloud.ArticlePollRepository
import com.example.data.cloud.ArticlePollUiState
import com.example.data.local.CachedArticleEntity
import com.example.ui.components.ArticlePollCard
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
class ArticlePollTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun sampleArticle(
        id: String = "art_poll_tech_1",
        category: String = "Technology",
        breaking: Boolean = false
    ) = CachedArticleEntity(
        id = id,
        countryCode = "US",
        title = "Next-Gen Open AI Grid Controllers Roll Out Across Major Cities",
        summary = "Municipalities pilot automated energy routing to balance clean power peaks.",
        offlineBody = "Full coverage of city smart-grid deployments across metropolitan hubs.",
        category = category,
        tagsCsv = "tech,energy",
        imageUrl = null,
        videoUrl = null,
        sourceName = "Global Tech Desk",
        sourceUrl = "https://example.com/tech-grid",
        publishedAtMillis = 1_765_000_000_000L,
        fetchedAtMillis = 1_765_000_000_000L,
        breaking = breaking
    )

    @Test
    fun `poll blueprint enforces Firestore schema rules and generates contextual prompts`() {
        val techBlueprint = ArticlePollRepository.buildPollBlueprint(
            sampleArticle(id = "story/with spaces?and#symbols", category = "Technology", breaking = false)
        )
        assertTrue(techBlueprint.pollId.matches(Regex("^[a-zA-Z0-9_-]{1,128}$")))
        assertTrue(techBlueprint.question.length in 3..200)
        assertEquals(3, techBlueprint.options.size)
        assertTrue(techBlueprint.options.all { it.isNotBlank() && it.length <= 80 })
        assertTrue(techBlueprint.question.contains("adoption", ignoreCase = true))

        val breakingBlueprint = ArticlePollRepository.buildPollBlueprint(
            sampleArticle(id = "art_breaking_99", category = "World", breaking = true)
        )
        assertTrue(breakingBlueprint.question.contains("urgently", ignoreCase = true))
        assertEquals(3, breakingBlueprint.options.size)
    }

    @Test
    fun `optionsWithPercentages computes live percentage splits and handles zero votes cleanly`() {
        val article = sampleArticle()
        val blueprint = ArticlePollRepository.buildPollBlueprint(article)

        val emptyState = ArticlePollUiState(
            blueprint = blueprint,
            optionCounts = listOf(0L, 0L, 0L),
            totalVotes = 0L,
            userSelectedOptionIndex = null
        )
        assertTrue(emptyState.optionsWithPercentages.all { it.percentage == 0 && !it.isSelectedByUser })

        val activeState = ArticlePollUiState(
            blueprint = blueprint,
            optionCounts = listOf(12L, 6L, 2L),
            totalVotes = 20L,
            userSelectedOptionIndex = 1,
            isSyncedFromCloud = true
        )
        val results = activeState.optionsWithPercentages
        assertEquals(60, results[0].percentage)
        assertEquals(30, results[1].percentage)
        assertEquals(10, results[2].percentage)
        assertFalse(results[0].isSelectedByUser)
        assertTrue(results[1].isSelectedByUser)
        assertFalse(results[2].isSelectedByUser)
    }

    @Test
    fun `ArticlePollCard renders live percentages triggers voting and gates unauthenticated taps`() {
        val article = sampleArticle(id = "art_ui_1")
        val blueprint = ArticlePollRepository.buildPollBlueprint(article)
        val populatedState = ArticlePollUiState(
            blueprint = blueprint,
            optionCounts = listOf(12L, 6L, 2L),
            totalVotes = 20L,
            userSelectedOptionIndex = 0,
            isSyncedFromCloud = true
        )

        var votedIndex: Int? = null
        var signInRequests = 0

        composeTestRule.setContent {
            MaterialTheme {
                ArticlePollCard(
                    article = article,
                    pollState = populatedState,
                    isSignedIn = true,
                    isOnline = true,
                    onVoteOption = { idx -> votedIndex = idx },
                    onRequestSignIn = { signInRequests++ }
                )
            }
        }

        composeTestRule.onNodeWithTag("article_poll_card_art_ui_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("article_poll_total_art_ui_1").assertIsDisplayed()
        composeTestRule.onNodeWithText("20 votes").assertIsDisplayed()
        composeTestRule.onNodeWithText("60%").assertIsDisplayed()
        composeTestRule.onNodeWithText("30%").assertIsDisplayed()
        composeTestRule.onNodeWithText("10%").assertIsDisplayed()

        // Tapping a different option dispatches vote/switch action
        composeTestRule.onNodeWithTag("article_poll_option_art_ui_1_1").performClick()
        assertEquals(1, votedIndex)
        assertEquals(0, signInRequests)
    }

    @Test
    fun `ArticlePollCard shows Google Sign-In prompt when user is signed out`() {
        val article = sampleArticle(id = "art_signedout_1")
        var signInRequests = 0
        var votedIndex: Int? = null

        composeTestRule.setContent {
            MaterialTheme {
                ArticlePollCard(
                    article = article,
                    pollState = ArticlePollRepository.initialPollState(article),
                    isSignedIn = false,
                    isOnline = true,
                    onVoteOption = { idx -> votedIndex = idx },
                    onRequestSignIn = { signInRequests++ }
                )
            }
        }

        composeTestRule.onNodeWithTag("article_poll_signin_btn_art_signedout_1")
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, signInRequests)

        composeTestRule.onNodeWithTag("article_poll_option_art_signedout_1_0").performClick()
        assertEquals(2, signInRequests)
        assertEquals(null, votedIndex)
    }
}
