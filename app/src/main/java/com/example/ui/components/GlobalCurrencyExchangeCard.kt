package com.example.ui.components

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.CountryCatalog
import com.example.data.local.CountryInfo
import com.example.data.local.WorldClockEntity
import com.example.data.remote.CurrencyAndHazardRemoteSource
import com.example.data.remote.CurrencyMetadata
import com.example.data.remote.CurrencyRatesSnapshot
import com.example.data.remote.CurrencyTrendSeries
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.util.WorldClockFormatter
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

private data class RegionalHubCurrencyEntry(
    val currencyCode: String,
    val label: String,
    val flagEmoji: String,
    val localTimeLabel: String?,
    val isRegionalHub: Boolean,
    val isPinnedClock: Boolean
)

/**
 * Real-Time Global Currency Exchange Rates Tool integrated directly inside
 * the World Clock & Regional Hub screen.
 *
 * - Auto-resolves local currency for any selected Country/State/District across 250 countries
 * - Fetches live rates across 160+ world currencies (ExchangeRate-API + ECB Frankfurter fallback)
 * - Encrypts the latest snapshot locally for instant offline access
 * - Links live FX conversion directly to the Regional Hub & all Pinned World Clock cities
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GlobalCurrencyExchangeCard(
    activeCountry: CountryInfo,
    pinnedClocks: List<WorldClockEntity>,
    nowMillis: Long,
    isOnline: Boolean = true,
    initialSnapshot: CurrencyRatesSnapshot? = null,
    initialTrend: CurrencyTrendSeries? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val remoteSource = remember { CurrencyAndHazardRemoteSource() }

    val hubCurrency = remember(activeCountry.code) {
        CurrencyAndHazardRemoteSource.currencyForCountry(activeCountry.code)
    }

    var fromCurrency by remember { mutableStateOf("USD") }
    var toCurrency by remember(hubCurrency) {
        mutableStateOf(
            if (hubCurrency == fromCurrency) {
                if (hubCurrency == "USD") "EUR" else "USD"
            } else {
                hubCurrency
            }
        )
    }
    var amountInput by remember { mutableStateOf("100") }

    var snapshot by remember(initialSnapshot) { mutableStateOf(initialSnapshot) }
    var trendSeries by remember(initialTrend) { mutableStateOf(initialTrend) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // Searchable global currency picker state: null (closed), "FROM", or "TO"
    var activePickerTarget by remember { mutableStateOf<String?>(null) }
    var currencySearchQuery by remember { mutableStateOf("") }

    fun refreshLiveRates(baseToLoad: String = fromCurrency, targetForTrend: String = toCurrency) {
        scope.launch {
            isLoading = true
            errorMessage = null
            if (snapshot == null) {
                CurrencyAndHazardRemoteSource.loadCachedRates(context, baseToLoad)?.let { cached ->
                    snapshot = cached
                }
            }
            remoteSource.fetchLiveRates(baseToLoad, context)
                .onSuccess { liveSnap ->
                    snapshot = liveSnap
                }
                .onFailure { err ->
                    val fallbackCached = CurrencyAndHazardRemoteSource.loadCachedRates(context, baseToLoad)
                    if (fallbackCached != null) {
                        snapshot = fallbackCached
                    } else if (snapshot == null) {
                        errorMessage = err.localizedMessage ?: "Live currency rates temporarily unavailable."
                    }
                }
            remoteSource.fetchSevenDayTrend(baseToLoad, targetForTrend)
                .onSuccess { trendSeries = it }
            isLoading = false
        }
    }

    LaunchedEffect(initialSnapshot == null, isOnline) {
        if (initialSnapshot == null) {
            refreshLiveRates(fromCurrency, toCurrency)
        }
    }

    LaunchedEffect(fromCurrency, toCurrency, initialTrend == null) {
        if (initialTrend == null && snapshot != null) {
            remoteSource.fetchSevenDayTrend(fromCurrency, toCurrency)
                .onSuccess { trendSeries = it }
        }
    }

    val amount = remember(amountInput) {
        amountInput.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    }
    val fromMeta = remember(fromCurrency) { CurrencyAndHazardRemoteSource.currencyMetadata(fromCurrency) }
    val toMeta = remember(toCurrency) { CurrencyAndHazardRemoteSource.currencyMetadata(toCurrency) }

    val convertedValue = remember(amount, fromCurrency, toCurrency, snapshot) {
        val snap = snapshot ?: return@remember 0.0
        CurrencyAndHazardRemoteSource.convertAmount(amount, fromCurrency, toCurrency, snap)
    }
    val directUnitRate = remember(fromCurrency, toCurrency, snapshot) {
        val snap = snapshot ?: return@remember 0.0
        CurrencyAndHazardRemoteSource.unitRate(fromCurrency, toCurrency, snap)
    }
    val inverseUnitRate = remember(fromCurrency, toCurrency, snapshot) {
        val snap = snapshot ?: return@remember 0.0
        CurrencyAndHazardRemoteSource.unitRate(toCurrency, fromCurrency, snap)
    }

    val pickerMatches = remember(currencySearchQuery, snapshot) {
        val rateCodes = snapshot?.rates?.keys ?: emptySet()
        CurrencyAndHazardRemoteSource.searchSupportedCurrencies(currencySearchQuery, rateCodes)
    }

    // Build World Clock + Regional Hub Multi-Currency Board
    val boardEntries = remember(activeCountry, pinnedClocks, nowMillis / 60_000L, fromCurrency, toCurrency, snapshot) {
        val entries = mutableListOf<RegionalHubCurrencyEntry>()
        val seenCodes = mutableSetOf<String>()

        fun tryAdd(
            code: String,
            label: String,
            flag: String,
            zoneId: String?,
            isRegionalHub: Boolean,
            isPinnedClock: Boolean
        ) {
            val cleanCode = code.uppercase(Locale.US)
            if (cleanCode in seenCodes) return
            val activeSnap = snapshot
            if (activeSnap != null && cleanCode != activeSnap.baseCurrency && !activeSnap.rates.containsKey(cleanCode)) {
                return
            }
            seenCodes.add(cleanCode)
            val localTime = zoneId?.let {
                WorldClockFormatter.formatClockCompact(it, nowMillis, use12Hour = false).first
            }
            entries.add(
                RegionalHubCurrencyEntry(
                    currencyCode = cleanCode,
                    label = label,
                    flagEmoji = flag,
                    localTimeLabel = localTime,
                    isRegionalHub = isRegionalHub,
                    isPinnedClock = isPinnedClock
                )
            )
        }

        // 1. Active Regional Hub first
        tryAdd(
            code = hubCurrency,
            label = "${activeCountry.capitalCity} (Hub)",
            flag = activeCountry.flagEmoji,
            zoneId = activeCountry.zoneId,
            isRegionalHub = true,
            isPinnedClock = false
        )

        // 2. Currently selected target currency if distinct
        if (toCurrency != hubCurrency) {
            tryAdd(
                code = toCurrency,
                label = toMeta.displayName,
                flag = toMeta.sampleFlag,
                zoneId = null,
                isRegionalHub = false,
                isPinnedClock = false
            )
        }

        // 3. Pinned World Clock Cities
        pinnedClocks.forEach { clk ->
            val curr = CurrencyAndHazardRemoteSource.currencyForCountry(clk.countryCode)
            val cInfo = CountryCatalog.byCode(clk.countryCode)
            tryAdd(
                code = curr,
                label = clk.cityName,
                flag = cInfo.flagEmoji,
                zoneId = clk.zoneId,
                isRegionalHub = false,
                isPinnedClock = true
            )
        }

        // 4. Global Reserve Currencies (rounded out to 8 rows)
        val reserves = listOf("USD", "EUR", "GBP", "JPY", "INR", "CHF", "AUD", "CAD", "SGD", "AED")
        for (resCode in reserves) {
            if (entries.size >= 8) break
            if (resCode == fromCurrency) continue
            val meta = CurrencyAndHazardRemoteSource.currencyMetadata(resCode)
            tryAdd(
                code = resCode,
                label = meta.displayName,
                flag = meta.sampleFlag,
                zoneId = null,
                isRegionalHub = false,
                isPinnedClock = false
            )
        }

        entries
    }

    Card(
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0A1428)),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        border = BorderStroke(
            width = 1.2.dp,
            brush = Brush.linearGradient(
                colors = listOf(
                    MeridianGoldAccent.copy(alpha = 0.7f),
                    TriGlobeSkyCyan.copy(alpha = 0.5f),
                    MeridianEmeraldAccent.copy(alpha = 0.65f)
                )
            )
        ),
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
            .testTag("global_currency_exchange_card")
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF0E1C36),
                            Color(0xFF081223),
                            Color(0xFF0C1A33)
                        )
                    )
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = MeridianGoldAccent.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.CurrencyExchange,
                                contentDescription = "Global Currency Exchange Rates",
                                tint = MeridianGoldAccent,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "Global Currency Exchange",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${activeCountry.flagEmoji} ${activeCountry.capitalCity} Hub ($hubCurrency) • ${snapshot?.rates?.size ?: 160}+ currencies",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF94A3B8),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val isCached = snapshot?.isFromCache == true || !isOnline
                    Surface(
                        color = if (isCached) MeridianGoldAccent.copy(alpha = 0.18f) else MeridianEmeraldAccent.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = if (isCached) "CACHED" else "LIVE FX",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isCached) MeridianGoldAccent else MeridianEmeraldAccent,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }

                    IconButton(
                        onClick = { refreshLiveRates(fromCurrency, toCurrency) },
                        enabled = !isLoading,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.08f))
                            .testTag("currency_refresh_button")
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = TriGlobeSkyCyan
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Refresh live currency rates",
                                tint = TriGlobeSkyCyan,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // Amount Input & Quick Presets
            OutlinedTextField(
                value = amountInput,
                onValueChange = { raw ->
                    if (raw.length <= 14 && raw.all { it.isDigit() || it == '.' } && raw.count { it == '.' } <= 1) {
                        amountInput = raw
                    }
                },
                label = { Text("Amount (${fromMeta.code})", color = Color(0xFF94A3B8)) },
                prefix = {
                    Text(
                        text = "${fromMeta.symbol} ",
                        color = MeridianGoldAccent,
                        fontWeight = FontWeight.Bold
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = TriGlobeSkyCyan,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.24f),
                    cursorColor = MeridianGoldAccent
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("currency_amount_input")
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val presets = listOf("1", "10", "100", "500", "1000")
                presets.forEach { preset ->
                    FilterChip(
                        selected = amountInput == preset,
                        onClick = { amountInput = preset },
                        label = { Text("${fromMeta.symbol}$preset", style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color.White.copy(alpha = 0.07f),
                            labelColor = Color(0xFFCBD5E1),
                            selectedContainerColor = MeridianGoldAccent.copy(alpha = 0.22f),
                            selectedLabelColor = MeridianGoldAccent
                        ),
                        modifier = Modifier.testTag("currency_preset_$preset")
                    )
                }
            }

            // Currency Pair Selector Row: [FROM]  <->  [TO]
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CurrencySelectorPill(
                    label = "From",
                    meta = fromMeta,
                    isActive = activePickerTarget == "FROM",
                    onClick = {
                        activePickerTarget = if (activePickerTarget == "FROM") null else "FROM"
                        currencySearchQuery = ""
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("currency_from_selector")
                )

                IconButton(
                    onClick = {
                        val oldFrom = fromCurrency
                        fromCurrency = toCurrency
                        toCurrency = oldFrom
                        activePickerTarget = null
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(TriGlobeSkyCyan.copy(alpha = 0.16f))
                        .testTag("currency_swap_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.SwapHoriz,
                        contentDescription = "Swap currencies",
                        tint = TriGlobeSkyCyan
                    )
                }

                CurrencySelectorPill(
                    label = "To",
                    meta = toMeta,
                    isActive = activePickerTarget == "TO",
                    onClick = {
                        activePickerTarget = if (activePickerTarget == "TO") null else "TO"
                        currencySearchQuery = ""
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("currency_to_selector")
                )
            }

            // Searchable 160+ World Currencies Picker Drawer
            AnimatedVisibility(visible = activePickerTarget != null) {
                Surface(
                    color = Color.White.copy(alpha = 0.06f),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, TriGlobeSkyCyan.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("currency_picker_drawer")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Select ${if (activePickerTarget == "FROM") "Base" else "Target"} Currency (160+ Countries)",
                                style = MaterialTheme.typography.labelMedium,
                                color = TriGlobeSkyCyan
                            )
                            IconButton(
                                onClick = { activePickerTarget = null },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Close currency picker", tint = Color(0xFF94A3B8))
                            }
                        }

                        OutlinedTextField(
                            value = currencySearchQuery,
                            onValueChange = { currencySearchQuery = it },
                            placeholder = { Text("Search code, currency, or country (e.g. JPY, India, Euro)…", color = Color(0xFF94A3B8)) },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = TriGlobeSkyCyan) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = TriGlobeSkyCyan,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.22f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("currency_search_input")
                        )

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(pickerMatches, key = { it.code }) { item ->
                                val isCurrentSide = (activePickerTarget == "FROM" && item.code == fromCurrency) ||
                                    (activePickerTarget == "TO" && item.code == toCurrency)
                                FilterChip(
                                    selected = isCurrentSide,
                                    onClick = {
                                        if (activePickerTarget == "FROM") {
                                            fromCurrency = item.code
                                            if (snapshot?.rates?.containsKey(item.code) != true) {
                                                refreshLiveRates(item.code, toCurrency)
                                            }
                                        } else {
                                            toCurrency = item.code
                                        }
                                        activePickerTarget = null
                                    },
                                    label = {
                                        Text("${item.sampleFlag} ${item.code} • ${item.displayName}", maxLines = 1)
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = Color.White.copy(alpha = 0.08f),
                                        labelColor = Color(0xFFE2E8F0),
                                        selectedContainerColor = MeridianEmeraldAccent.copy(alpha = 0.25f),
                                        selectedLabelColor = MeridianEmeraldAccent
                                    ),
                                    modifier = Modifier.testTag("currency_pick_${item.code}")
                                )
                            }
                        }
                    }
                }
            }

            // Primary Conversion Result & 7-Day Sparkline Panel
            if (errorMessage != null && snapshot == null) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFFCA5A5),
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { refreshLiveRates(fromCurrency, toCurrency) }) {
                            Text("Retry", color = TriGlobeSkyCyan)
                        }
                    }
                }
            } else if (snapshot == null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = TriGlobeSkyCyan)
                    Text("Loading real-time global exchange rates…", style = MaterialTheme.typography.bodySmall, color = Color(0xFFCBD5E1))
                }
            } else {
                snapshot?.let { activeSnap ->
                Surface(
                    color = Color.White.copy(alpha = 0.06f),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MeridianEmeraldAccent.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("currency_converted_result")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${formatCurrencyNumber(amount)} ${fromMeta.code} equals",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color(0xFF94A3B8)
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "${toMeta.symbol}${formatCurrencyNumber(convertedValue)} ${toMeta.code}",
                                    style = TextStyle(
                                        fontSize = 26.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontFeatureSettings = "tnum",
                                        color = MeridianEmeraldAccent
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            IconButton(
                                onClick = {
                                    val shareBody = buildString {
                                        appendLine("TriGlobe Real-Time Currency Exchange")
                                        appendLine("${formatCurrencyNumber(amount)} ${fromMeta.code} = ${toMeta.symbol}${formatCurrencyNumber(convertedValue)} ${toMeta.code}")
                                        appendLine("1 ${fromMeta.code} = ${formatRate(directUnitRate)} ${toMeta.code}")
                                        appendLine("1 ${toMeta.code} = ${formatRate(inverseUnitRate)} ${fromMeta.code}")
                                        appendLine("Region: ${activeCountry.capitalCity}, ${activeCountry.name}")
                                        appendLine("Source: ${snapshot?.providerName ?: "Live FX"}")
                                    }
                                    runCatching {
                                        val intent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_SUBJECT, "Currency Quote: ${fromMeta.code} → ${toMeta.code}")
                                            putExtra(Intent.EXTRA_TEXT, shareBody)
                                        }
                                        context.startActivity(Intent.createChooser(intent, "Share Exchange Rate"))
                                    }
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("currency_share_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Share,
                                    contentDescription = "Share exchange rate quote",
                                    tint = TriGlobeSkyCyan
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "1 ${fromMeta.code} = ${formatRate(directUnitRate)} ${toMeta.code}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                    color = Color.White
                                )
                                Text(
                                    text = "1 ${toMeta.code} = ${formatRate(inverseUnitRate)} ${fromMeta.code} • ${activeSnap.providerName}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF94A3B8),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        // Optional 7-Day Historical Trend Sparkline
                        trendSeries?.takeIf { it.points.size >= 2 && it.baseCurrency == fromCurrency && it.targetCurrency == toCurrency }?.let { series ->
                            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("currency_trend_sparkline"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val positive = series.pctChange7d >= 0.0
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (positive) Icons.AutoMirrored.Filled.TrendingUp else Icons.AutoMirrored.Filled.TrendingDown,
                                        contentDescription = "7-day trend",
                                        tint = if (positive) MeridianEmeraldAccent else Color(0xFFF87171),
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = String.format(
                                            Locale.US,
                                            "%+.2f%% (7d ECB trend)",
                                            series.pctChange7d
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (positive) MeridianEmeraldAccent else Color(0xFFF87171),
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                FxTrendSparklineCanvas(
                                    points = series.points,
                                    lineColor = if (positive) MeridianEmeraldAccent else Color(0xFFF87171)
                                )
                            }
                        }
                    }
                }
                }
            }

            // World Clock & Regional Hub Live FX Board
            if (snapshot != null && boardEntries.isNotEmpty()) {
                HorizontalDivider(color = Color.White.copy(alpha = 0.12f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Public,
                            contentDescription = null,
                            tint = TriGlobeSkyCyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "World Clock & Regional Hub FX Board",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White
                        )
                    }
                    if (toCurrency != hubCurrency) {
                        AssistChip(
                            onClick = {
                                if (hubCurrency == fromCurrency) {
                                    fromCurrency = "USD"
                                }
                                toCurrency = hubCurrency
                            },
                            label = { Text("Use Hub $hubCurrency", style = MaterialTheme.typography.labelSmall) },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = TriGlobeSkyCyan.copy(alpha = 0.14f),
                                labelColor = TriGlobeSkyCyan
                            ),
                            modifier = Modifier.testTag("currency_use_hub_chip")
                        )
                    }
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.testTag("currency_world_clock_board")
                ) {
                    boardEntries.forEach { entry ->
                        val activeSnap = snapshot ?: return@forEach
                        val meta = CurrencyAndHazardRemoteSource.currencyMetadata(entry.currencyCode)
                        val rowConverted = CurrencyAndHazardRemoteSource.convertAmount(
                            amount = amount,
                            fromCurrency = fromCurrency,
                            toCurrency = entry.currencyCode,
                            snapshot = activeSnap
                        )
                        val rowUnit = CurrencyAndHazardRemoteSource.unitRate(
                            fromCurrency = fromCurrency,
                            toCurrency = entry.currencyCode,
                            snapshot = activeSnap
                        )
                        val isSelectedTarget = entry.currencyCode == toCurrency

                        Surface(
                            color = if (isSelectedTarget) {
                                TriGlobeSkyCyan.copy(alpha = 0.15f)
                            } else {
                                Color.White.copy(alpha = 0.05f)
                            },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (isSelectedTarget) {
                                    TriGlobeSkyCyan.copy(alpha = 0.55f)
                                } else {
                                    Color.White.copy(alpha = 0.09f)
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (entry.currencyCode == fromCurrency) {
                                        fromCurrency = toCurrency
                                    }
                                    toCurrency = entry.currencyCode
                                }
                                .testTag("currency_board_row_${entry.currencyCode}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "${entry.flagEmoji} ${entry.currencyCode}",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold
                                        )
                                        if (entry.isRegionalHub) {
                                            Surface(
                                                color = MeridianGoldAccent.copy(alpha = 0.20f),
                                                shape = RoundedCornerShape(6.dp)
                                            ) {
                                                Text(
                                                    text = "HUB",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MeridianGoldAccent,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                )
                                            }
                                        } else if (entry.isPinnedClock) {
                                            Surface(
                                                color = MeridianEmeraldAccent.copy(alpha = 0.18f),
                                                shape = RoundedCornerShape(6.dp)
                                            ) {
                                                Text(
                                                    text = "CLOCK",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MeridianEmeraldAccent,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = if (entry.localTimeLabel != null) {
                                            "${entry.label} • ${entry.localTimeLabel} local"
                                        } else {
                                            entry.label
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF94A3B8),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = "${meta.symbol}${formatCurrencyNumber(rowConverted)}",
                                        style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                        color = if (isSelectedTarget) TriGlobeSkyCyan else Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "1 ${fromMeta.code} = ${formatRate(rowUnit)} ${entry.currencyCode}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = Color(0xFF94A3B8)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CurrencySelectorPill(
    label: String,
    meta: CurrencyMetadata,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (isActive) TriGlobeSkyCyan.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.08f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) TriGlobeSkyCyan else Color.White.copy(alpha = 0.16f)
        ),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label.uppercase(Locale.US),
                style = MaterialTheme.typography.labelSmall,
                color = if (isActive) TriGlobeSkyCyan else Color(0xFF94A3B8)
            )
            Text(
                text = "${meta.sampleFlag} ${meta.code} (${meta.symbol})",
                style = MaterialTheme.typography.titleSmall,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = meta.displayName,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFCBD5E1),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun FxTrendSparklineCanvas(
    points: List<Double>,
    lineColor: Color
) {
    Canvas(
        modifier = Modifier
            .width(96.dp)
            .height(26.dp)
    ) {
        if (points.size < 2) return@Canvas
        val minVal = points.minOrNull() ?: return@Canvas
        val maxVal = points.maxOrNull() ?: return@Canvas
        val span = (maxVal - minVal).takeIf { it > 1e-9 } ?: 1.0
        val stepX = size.width / (points.size - 1).coerceAtLeast(1)
        val padY = 3.dp.toPx()
        val usableH = (size.height - padY * 2f).coerceAtLeast(1f)

        val path = Path()
        points.forEachIndexed { idx, value ->
            val x = idx * stepX
            val normalized = ((value - minVal) / span).toFloat().coerceIn(0f, 1f)
            val y = size.height - padY - (normalized * usableH)
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        val lastNormalized = ((points.last() - minVal) / span).toFloat().coerceIn(0f, 1f)
        drawCircle(
            color = lineColor,
            radius = 3.dp.toPx(),
            center = Offset(size.width, size.height - padY - (lastNormalized * usableH))
        )
    }
}

private fun formatCurrencyNumber(value: Double): String {
    val formatter = NumberFormat.getNumberInstance(Locale.US).apply {
        when {
            abs(value) >= 100.0 -> {
                minimumFractionDigits = 2
                maximumFractionDigits = 2
            }
            abs(value) >= 1.0 -> {
                minimumFractionDigits = 2
                maximumFractionDigits = 2
            }
            else -> {
                minimumFractionDigits = 2
                maximumFractionDigits = 4
            }
        }
    }
    return formatter.format(value)
}

private fun formatRate(rate: Double): String = when {
    rate >= 100.0 -> String.format(Locale.US, "%.2f", rate)
    rate >= 1.0 -> String.format(Locale.US, "%.4f", rate)
    else -> String.format(Locale.US, "%.5f", rate)
}
