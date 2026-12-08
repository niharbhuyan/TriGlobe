package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.CountryInfo
import com.example.data.local.GlobalTravelSuiteRepository
import com.example.data.local.VisaAndCostOfLivingCatalog
import com.example.data.local.WorldQuizEngine
import com.example.data.local.WorldQuizStats
import com.example.data.remote.CurrencyAndHazardRemoteSource
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.util.IsoDateCompat
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Offline Visa, Entry & Customs Quick-Guide + Live Cost-of-Living & Tipping Etiquette Card.
 * Automatically updates local currency price benchmarks whenever FX rates refresh.
 */
@Composable
fun VisaCustomsAndCostGuideCard(
    activeCountry: CountryInfo,
    isOnline: Boolean,
    modifier: Modifier = Modifier
) {
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Visa & Customs, 1 = Cost & Tipping
    var passportCode by remember { mutableStateOf("US") }
    var usdToLocalRate by remember(activeCountry.code) { mutableStateOf<Double?>(null) }

    val passportChoices = remember {
        listOf("US" to "🇺🇸 US", "IN" to "🇮🇳 India", "GB" to "🇬🇧 UK", "JP" to "🇯🇵 Japan", "DE" to "🇩🇪 Germany", "CA" to "🇨🇦 Canada", "AU" to "🇦🇺 Australia", "SG" to "🇸🇬 Singapore", "AE" to "🇦🇪 UAE")
    }

    val visaGuide = remember(passportCode, activeCountry.code) {
        VisaAndCostOfLivingCatalog.visaGuide(passportCode, activeCountry)
    }
    val costGuide = remember(activeCountry.code) {
        VisaAndCostOfLivingCatalog.costAndTippingGuide(activeCountry)
    }

    // Auto-update live FX rate for cost-of-living conversion
    LaunchedEffect(activeCountry.code, isOnline) {
        if (isOnline) {
            CurrencyAndHazardRemoteSource().fetchLiveUsdRates().onSuccess { snapshot ->
                usdToLocalRate = snapshot.rates[costGuide.currencyCode]
            }
        }
    }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("visa_cost_tipping_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (activeTab == 0) Icons.Filled.VerifiedUser else Icons.Filled.AttachMoney,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column {
                    Text(
                        text = "Visa, Customs & Cost of Living",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(
                        text = "${activeCountry.flagEmoji} ${activeCountry.name} • Offline entry rules & live ${costGuide.currencyCode} pricing",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = activeTab == 0,
                    onClick = { activeTab = 0 },
                    label = { Text("Visa & Customs") },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("visa_guide_tab")
                )
                FilterChip(
                    selected = activeTab == 1,
                    onClick = { activeTab = 1 },
                    label = { Text("Cost & Tipping") },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("cost_tipping_tab")
                )
            }

            AnimatedContent(targetState = activeTab, label = "visaCostTab") { tab ->
                if (tab == 0) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Your Passport Country",
                            style = MaterialTheme.typography.labelLarge
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(passportChoices, key = { it.first }) { (code, label) ->
                                FilterChip(
                                    selected = passportCode == code,
                                    onClick = { passportCode = code },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("passport_chip_$code")
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = visaGuide.entryStatus,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = "Max Stay: ${visaGuide.maxStayLabel}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        GuideInfoLine("Passport Validity", visaGuide.passportValidityRule)
                        GuideInfoLine("Customs & Duty-Free", visaGuide.customsDutyFreeNote)
                        GuideInfoLine("Cash Declaration Limit", visaGuide.currencyDeclarationLimit)
                        GuideInfoLine("Health & Vaccines", visaGuide.healthAndVaccinationNote)
                        GuideInfoLine("Embassy & Arrival", visaGuide.embassyHotlineTip)
                    }
                } else {
                    val rate = usdToLocalRate
                    fun fmtCost(usd: Double): String {
                        val usdStr = String.format(Locale.US, "$%.0f", usd)
                        return if (rate != null && costGuide.currencyCode != "USD") {
                            val localAmt = usd * rate
                            "$usdStr (~${String.format(Locale.US, "%.0f", localAmt)} ${costGuide.currencyCode})"
                        } else {
                            usdStr
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CostTile("Budget Meal", fmtCost(costGuide.budgetMealUsd), Modifier.weight(1f))
                            CostTile("Mid Dinner", fmtCost(costGuide.midRangeDinnerUsd), Modifier.weight(1f))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CostTile("Airport Transit", fmtCost(costGuide.airportTransitUsd), Modifier.weight(1f))
                            CostTile("Daily eSIM", fmtCost(costGuide.dailyEsimDataUsd), Modifier.weight(1f))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CostTile("Coffee", fmtCost(costGuide.coffeeUsd), Modifier.weight(1f))
                            CostTile("Mid Hotel/Night", fmtCost(costGuide.midHotelNightUsd), Modifier.weight(1f))
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                        GuideInfoLine("Restaurant Tipping", costGuide.restaurantTippingRule)
                        GuideInfoLine("Taxi & Rideshare", costGuide.taxiTippingRule)
                        GuideInfoLine("Hotels & Guides", costGuide.hotelAndGuideTippingRule)
                        GuideInfoLine("Payments & Bargaining", costGuide.paymentAndBargainingNote)
                    }
                }
            }
        }
    }
}

/**
 * Interactive Daily World Geography Challenge & Practice Quiz powered by all 195 world countries.
 * Automatically generates a fresh 5-question challenge every calendar day and tracks streak & XP.
 */
@Composable
fun WorldQuizChallengeCard(
    onQuizCompleted: ((correct: Int, total: Int) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember(context) { GlobalTravelSuiteRepository(context.applicationContext) }
    val stats by repo.quizStatsFlow.collectAsStateWithLifecycle(initialValue = WorldQuizStats())

    val todayIso = remember { IsoDateCompat.todayIso() }
    var practiceRound by remember { mutableIntStateOf(0) }
    val isDailyChallenge = practiceRound == 0
    val questions = remember(todayIso, practiceRound) {
        WorldQuizEngine.generateChallenge(dateSeedIso = todayIso, practiceOffset = practiceRound)
    }

    var currentIndex by remember(todayIso, practiceRound) { mutableIntStateOf(0) }
    var selectedOption by remember(todayIso, practiceRound, currentIndex) { mutableStateOf<Int?>(null) }
    var roundScore by remember(todayIso, practiceRound) { mutableIntStateOf(0) }
    var roundFinished by remember(todayIso, practiceRound) { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("world_quiz_challenge_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Quiz,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = if (isDailyChallenge) "Daily World Quiz" else "World Quiz Practice #$practiceRound",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.semantics { heading() }
                        )
                        Text(
                            text = "Auto-updates daily from all 195 world countries",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MeridianGoldAccent.copy(alpha = 0.16f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Filled.LocalFireDepartment, null, Modifier.size(14.dp), tint = MeridianGoldAccent)
                            Text(
                                text = "${stats.currentStreak}d",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MeridianGoldAccent
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "${stats.totalXp} XP",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            if (questions.isEmpty()) {
                Text("Quiz directory loading…", style = MaterialTheme.typography.bodySmall)
            } else if (roundFinished) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MeridianEmeraldAccent.copy(alpha = 0.14f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("world_quiz_summary_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.EmojiEvents, null, tint = MeridianEmeraldAccent)
                            Text(
                                text = "Round Complete: $roundScore / ${questions.size} Correct!",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MeridianEmeraldAccent
                            )
                        }
                        Text(
                            text = "Best Streak: ${stats.bestStreak} days • Lifetime Accuracy: ${stats.accuracyPct}% • Total XP: ${stats.totalXp}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Button(
                    onClick = { practiceRound += 1 },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("world_quiz_practice_again_button")
                ) {
                    Text("Play New 5-Question Practice Round")
                }
            } else {
                val q = questions[currentIndex]
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Question ${currentIndex + 1} of ${questions.size} • ${q.category}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Score: $roundScore",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                LinearProgressIndicator(
                    progress = { (currentIndex + 1).toFloat() / questions.size.toFloat() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                )

                Text(
                    text = q.prompt,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    q.options.forEachIndexed { idx, optionText ->
                        val isAnswered = selectedOption != null
                        val isCorrectChoice = idx == q.correctIndex
                        val isSelectedChoice = idx == selectedOption

                        val bgColor = when {
                            !isAnswered -> MaterialTheme.colorScheme.surfaceContainerLow
                            isCorrectChoice -> MeridianEmeraldAccent.copy(alpha = 0.18f)
                            isSelectedChoice -> MaterialTheme.colorScheme.errorContainer
                            else -> MaterialTheme.colorScheme.surfaceContainerLow
                        }
                        val borderColor = when {
                            !isAnswered -> MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)
                            isCorrectChoice -> MeridianEmeraldAccent
                            isSelectedChoice -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)
                        }

                        Surface(
                            onClick = {
                                if (selectedOption == null) {
                                    selectedOption = idx
                                    if (idx == q.correctIndex) {
                                        roundScore += 1
                                    }
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = bgColor,
                            border = BorderStroke(1.dp, borderColor),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("world_quiz_option_$idx")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = optionText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isAnswered && isCorrectChoice) {
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = "Correct answer",
                                        tint = MeridianEmeraldAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (selectedOption != null) {
                    Text(
                        text = q.explanation,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = {
                            if (currentIndex + 1 < questions.size) {
                                currentIndex += 1
                            } else {
                                roundFinished = true
                                scope.launch {
                                    repo.recordQuizCompletion(
                                        correctCount = roundScore,
                                        totalQuestions = questions.size,
                                        isDailyChallenge = isDailyChallenge,
                                        todayIso = todayIso
                                    )
                                    onQuizCompleted?.invoke(roundScore, questions.size)
                                }
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("world_quiz_next_button")
                    ) {
                        Text(if (currentIndex + 1 < questions.size) "Next Question" else "Finish & Claim XP")
                    }
                } else if (stats.isCompletedToday(todayIso) && isDailyChallenge) {
                    OutlinedButton(
                        onClick = { practiceRound += 1 },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Daily Challenge Completed Today • Start Bonus Practice")
                    }
                }
            }
        }
    }
}

@Composable
private fun GuideInfoLine(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun CostTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
