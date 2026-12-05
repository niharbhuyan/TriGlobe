package com.example.data.local

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private val Context.tripExpensesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "triglobe_trip_expenses"
)

data class TripExpenseEntry(
    val id: String,
    val title: String,
    val category: String,
    val amount: Double,
    val currency: String,
    val countryCode: String,
    val usdEquivalent: Double,
    val createdAtMillis: Long
)

data class ExpenseBudgetState(
    val budgetCapUsd: Double = 1500.0,
    val expenses: List<TripExpenseEntry> = emptyList()
) {
    val totalSpentUsd: Double
        get() = expenses.sumOf { it.usdEquivalent }

    val progressFraction: Float
        get() = if (budgetCapUsd <= 0.0) 0f else (totalSpentUsd / budgetCapUsd).toFloat().coerceIn(0f, 1.5f)
}

class TripExpenseRepository(private val context: Context) {

    private object Keys {
        val BUDGET_CAP_USD = doublePreferencesKey("trip_budget_cap_usd_v1")
        val EXPENSES_JSON = stringPreferencesKey("trip_expenses_json_v1")
    }

    val budgetStateFlow: Flow<ExpenseBudgetState> = context.tripExpensesDataStore.data.map { prefs ->
        val cap = prefs[Keys.BUDGET_CAP_USD]?.takeIf { it.isFinite() && it >= 50.0 } ?: 1500.0
        val list = decodeExpenses(prefs[Keys.EXPENSES_JSON].orEmpty())
        ExpenseBudgetState(budgetCapUsd = cap, expenses = list)
    }

    suspend fun setBudgetCapUsd(capUsd: Double) {
        if (!capUsd.isFinite() || capUsd < 50.0) return
        context.tripExpensesDataStore.edit { prefs ->
            prefs[Keys.BUDGET_CAP_USD] = capUsd.coerceIn(50.0, 250_000.0)
        }
    }

    suspend fun addExpense(
        title: String,
        category: String,
        amount: Double,
        currency: String,
        countryCode: String,
        liveRatesPerUsd: Map<String, Double> = emptyMap()
    ) {
        if (!amount.isFinite() || amount <= 0.0) return
        val cleanTitle = title.trim().ifBlank { "Travel Expense" }.take(64)
        val cleanCat = category.trim().ifBlank { "Transit" }.take(24)
        val cleanCurr = currency.trim().uppercase(Locale.US).take(3).ifBlank { "USD" }
        val cleanCountry = countryCode.trim().uppercase(Locale.US).take(2).ifBlank { "US" }
        val usdVal = convertToUsd(amount, cleanCurr, liveRatesPerUsd)

        context.tripExpensesDataStore.edit { prefs ->
            val current = decodeExpenses(prefs[Keys.EXPENSES_JSON].orEmpty()).toMutableList()
            current.add(
                0,
                TripExpenseEntry(
                    id = UUID.randomUUID().toString(),
                    title = cleanTitle,
                    category = cleanCat,
                    amount = amount,
                    currency = cleanCurr,
                    countryCode = cleanCountry,
                    usdEquivalent = usdVal,
                    createdAtMillis = System.currentTimeMillis()
                )
            )
            prefs[Keys.EXPENSES_JSON] = encodeExpenses(current.take(60))
        }
    }

    suspend fun deleteExpense(expenseId: String) {
        context.tripExpensesDataStore.edit { prefs ->
            val updated = decodeExpenses(prefs[Keys.EXPENSES_JSON].orEmpty()).filterNot { it.id == expenseId }
            prefs[Keys.EXPENSES_JSON] = encodeExpenses(updated)
        }
    }

    private fun encodeExpenses(list: List<TripExpenseEntry>): String {
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("title", item.title)
                    put("category", item.category)
                    put("amount", item.amount)
                    put("currency", item.currency)
                    put("countryCode", item.countryCode)
                    put("usdEquivalent", item.usdEquivalent)
                    put("createdAtMillis", item.createdAtMillis)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeExpenses(raw: String): List<TripExpenseEntry> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val amt = o.optDouble("amount", 0.0)
                    val usd = o.optDouble("usdEquivalent", amt)
                    if (amt <= 0.0 || amt.isNaN()) continue
                    add(
                        TripExpenseEntry(
                            id = o.optString("id"),
                            title = o.optString("title", "Expense"),
                            category = o.optString("category", "General"),
                            amount = amt,
                            currency = o.optString("currency", "USD"),
                            countryCode = o.optString("countryCode", "US"),
                            usdEquivalent = if (usd.isFinite() && usd > 0.0) usd else amt,
                            createdAtMillis = o.optLong("createdAtMillis", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        val OFFLINE_FALLBACK_PER_USD: Map<String, Double> = mapOf(
            "USD" to 1.0,
            "EUR" to 0.92,
            "GBP" to 0.79,
            "INR" to 84.2,
            "JPY" to 152.0,
            "CAD" to 1.39,
            "AUD" to 1.52,
            "CHF" to 0.88,
            "CNY" to 7.18,
            "SGD" to 1.34,
            "KRW" to 1380.0,
            "BRL" to 5.75,
            "MXN" to 20.1,
            "ZAR" to 17.9,
            "SEK" to 10.6,
            "NOK" to 11.0,
            "NZD" to 1.67,
            "HKD" to 7.78,
            "TRY" to 34.3,
            "IDR" to 15750.0,
            "PHP" to 58.3,
            "THB" to 34.2,
            "MYR" to 4.42,
            "PLN" to 4.02,
            "AED" to 3.67
        )

        val SUPPORTED_CURRENCIES: List<String> = OFFLINE_FALLBACK_PER_USD.keys.toList()

        fun convertToUsd(
            amount: Double,
            currency: String,
            liveRatesPerUsd: Map<String, Double> = emptyMap()
        ): Double {
            if (!amount.isFinite() || amount <= 0.0) return 0.0
            val code = currency.trim().uppercase(Locale.US)
            if (code == "USD") return amount
            val rate = liveRatesPerUsd[code]?.takeIf { it.isFinite() && it > 0.0 }
                ?: OFFLINE_FALLBACK_PER_USD[code]
                ?: 1.0
            return amount / rate
        }

        suspend fun exportExpensesCsvUri(
            context: Context,
            expenses: List<TripExpenseEntry>
        ): Result<Uri> = withContext(Dispatchers.IO) {
            runCatching {
                val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val csvFile = File(exportDir, "triglobe_expenses_$stamp.csv")
                val dateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)

                val csvText = buildString {
                    appendLine("Date,Title,Category,Country,OriginalAmount,Currency,UsdEquivalent")
                    expenses.forEach { e ->
                        val date = dateFmt.format(Date(e.createdAtMillis))
                        val safeTitle = e.title.replace("\"", "\"\"")
                        appendLine(
                            String.format(
                                Locale.US,
                                "\"%s\",\"%s\",\"%s\",\"%s\",%.2f,\"%s\",%.2f",
                                date, safeTitle, e.category, e.countryCode, e.amount, e.currency, e.usdEquivalent
                            )
                        )
                    }
                }
                csvFile.writeText(csvText, Charsets.UTF_8)
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", csvFile)
            }
        }
    }
}
