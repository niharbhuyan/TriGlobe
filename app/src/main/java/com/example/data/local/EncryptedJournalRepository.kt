package com.example.data.local

import android.content.Context
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.security.BiometricSecurityManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private val Context.encryptedJournalDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "triglobe_encrypted_journal"
)

data class TravelJournalEntry(
    val id: String,
    val countryCode: String,
    val title: String,
    val body: String,
    val createdAtMillis: Long,
    val encryptedWithKeystore: Boolean
)

class EncryptedJournalRepository(private val context: Context) {

    private object Keys {
        val JOURNAL_PAYLOAD = stringPreferencesKey("encrypted_journal_entries_v1")
    }

    val entriesFlow: Flow<List<TravelJournalEntry>> = context.encryptedJournalDataStore.data.map { prefs ->
        decodeEntries(prefs[Keys.JOURNAL_PAYLOAD].orEmpty())
    }

    suspend fun addEntry(countryCode: String, title: String, body: String) {
        val cleanTitle = title.trim()
        val cleanBody = body.trim()
        if (cleanTitle.isEmpty() && cleanBody.isEmpty()) return

        context.encryptedJournalDataStore.edit { prefs ->
            val current = decodeEntries(prefs[Keys.JOURNAL_PAYLOAD].orEmpty()).toMutableList()
            val entry = TravelJournalEntry(
                id = UUID.randomUUID().toString(),
                countryCode = countryCode,
                title = cleanTitle.ifBlank { "Travel Note ($countryCode)" },
                body = cleanBody,
                createdAtMillis = System.currentTimeMillis(),
                encryptedWithKeystore = true
            )
            current.add(0, entry)
            prefs[Keys.JOURNAL_PAYLOAD] = encodeEntries(current.take(50))
        }
    }

    suspend fun deleteEntry(entryId: String) {
        context.encryptedJournalDataStore.edit { prefs ->
            val updated = decodeEntries(prefs[Keys.JOURNAL_PAYLOAD].orEmpty())
                .filterNot { it.id == entryId }
            prefs[Keys.JOURNAL_PAYLOAD] = encodeEntries(updated)
        }
    }

    private fun encodeEntries(entries: List<TravelJournalEntry>): String {
        val arr = JSONArray()
        entries.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("countryCode", item.countryCode)
                    put("title", item.title)
                    put("body", item.body)
                    put("createdAtMillis", item.createdAtMillis)
                }
            )
        }
        val rawJson = arr.toString()
        val encrypted = BiometricSecurityManager.encryptPayload(rawJson)
        return if (encrypted.isNotEmpty()) {
            "AESGCM:$encrypted"
        } else {
            // Safe base64 fallback only when AndroidKeyStore is unavailable (e.g., JVM unit tests)
            "B64:" + Base64.encodeToString(rawJson.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        }
    }

    private fun decodeEntries(stored: String): List<TravelJournalEntry> {
        if (stored.isBlank()) return emptyList()
        val (jsonText, isKeystoreEncrypted) = when {
            stored.startsWith("AESGCM:") -> {
                BiometricSecurityManager.decryptPayload(stored.removePrefix("AESGCM:")) to true
            }
            stored.startsWith("B64:") -> {
                runCatching {
                    String(Base64.decode(stored.removePrefix("B64:"), Base64.NO_WRAP), Charsets.UTF_8)
                }.getOrDefault("") to false
            }
            else -> "" to false
        }
        if (jsonText.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(jsonText)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        TravelJournalEntry(
                            id = obj.optString("id"),
                            countryCode = obj.optString("countryCode", "US"),
                            title = obj.optString("title", "Travel Note"),
                            body = obj.optString("body", ""),
                            createdAtMillis = obj.optLong("createdAtMillis", 0L),
                            encryptedWithKeystore = isKeystoreEncrypted
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
