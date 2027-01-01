package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.CountryInfo
import com.example.data.local.NextGenSuiteState
import com.example.data.local.SafetyRelayRecord
import com.example.data.local.SavedPocketCardSnapshot
import com.example.data.local.UserSettingsState
import com.example.data.local.WeatherCacheEntity
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.util.OfflineSafetyRelayCodec
import com.example.util.QrBriefingHelper
import com.example.util.WorldClockFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Zero-permission Nearby Offline Safety Relay card.
 *
 * Uses the auto-armed SHA-256 verified `TGS1:` emergency telemetry packet (updated during
 * background sync) for crisp QR sharing, OS Quick Share / Nearby Share / Bluetooth handoff via
 * FileProvider, and zero-permission QR photo or pasted packet verification into offline Pocket Cards.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OfflineSafetyRelayCard(
    activeCountry: CountryInfo,
    activeWeather: WeatherCacheEntity?,
    topHeadline: String?,
    suiteState: NextGenSuiteState,
    settings: UserSettingsState,
    onArmNow: (rawPacket: String, checksum: String) -> Unit,
    onRecordTransfer: (SafetyRelayRecord) -> Unit,
    onImportPocketCard: (SavedPocketCardSnapshot) -> Unit,
    onSelectCountry: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showQr by remember { mutableStateOf(true) }
    var showPasteBox by remember { mutableStateOf(false) }
    var pasteInput by remember { mutableStateOf("") }
    var relayFeedback by remember { mutableStateOf<String?>(null) }

    val fallbackPair = remember(
        activeCountry.code,
        activeWeather?.fetchedAtMillis,
        suiteState.hazardSnapshot.fetchedAtMillis,
        topHeadline,
        settings.temperatureUnit
    ) {
        OfflineSafetyRelayCodec.buildSignedPacket(
            country = activeCountry,
            weather = activeWeather,
            hazardSnapshot = suiteState.hazardSnapshot,
            topHeadline = topHeadline,
            tempUnit = settings.temperatureUnit
        )
    }

    val activeRawPayload = remember(suiteState.armedSafetyPacketRaw, fallbackPair.second) {
        suiteState.armedSafetyPacketRaw.ifBlank { fallbackPair.second }
    }
    val activePacket = remember(activeRawPayload, fallbackPair.first) {
        OfflineSafetyRelayCodec.decodeAndVerify(activeRawPayload).getOrDefault(fallbackPair.first)
    }
    val qrBitmap = remember(activeRawPayload) {
        OfflineSafetyRelayCodec.generateRelayQrBitmap(activeRawPayload, 440)
    }

    val importVerifiedPayload: (String) -> Unit = { candidateRaw ->
        val decoded = OfflineSafetyRelayCodec.decodeAndVerify(candidateRaw)
        decoded.onSuccess { packet ->
            onRecordTransfer(
                SafetyRelayRecord(
                    packetId = packet.packetId,
                    countryCode = packet.countryCode,
                    countryName = packet.countryName,
                    title = "${packet.cityName} • ${packet.severeAlert}",
                    summary = "${packet.weatherLine} | ${packet.smokeAqiLine} | ${packet.topQuakeLine}",
                    direction = "IMPORTED",
                    checksum = packet.checksum,
                    timestampMillis = System.currentTimeMillis()
                )
            )
            onImportPocketCard(
                SavedPocketCardSnapshot(
                    countryCode = packet.countryCode,
                    countryName = packet.countryName,
                    weatherLine = "${packet.weatherLine} • ${packet.smokeAqiLine}",
                    topHeadline = "[Relay ${packet.checksum}] ${packet.severeAlert} — ${packet.topHeadline}",
                    savedAtMillis = System.currentTimeMillis()
                )
            )
            onSelectCountry(packet.countryCode)
            relayFeedback = "Verified packet ${packet.checksum} for ${packet.countryName} saved to Pocket Cards."
            pasteInput = ""
            showPasteBox = false
        }.onFailure { err ->
            relayFeedback = err.message ?: "Invalid or tampered safety relay packet."
        }
    }

    val pickQrImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val decodedText = withContext(Dispatchers.IO) {
                    QrBriefingHelper.decodeRawQrTextFromUri(context.applicationContext, uri).getOrNull()
                }
                if (decodedText.isNullOrBlank()) {
                    relayFeedback = "No valid QR safety code found in that image."
                } else {
                    importVerifiedPayload(decodedText)
                }
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("offline_safety_relay_card")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Shield,
                        contentDescription = null,
                        tint = MeridianEmeraldAccent
                    )
                    Column {
                        Text(
                            text = "Offline Safety Relay (Zero-Permission)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "SHA-256 verified emergency packet • Quick Share, Bluetooth & QR",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MeridianEmeraldAccent.copy(alpha = 0.14f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.VerifiedUser,
                            contentDescription = null,
                            tint = MeridianEmeraldAccent,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = activePacket.checksum,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = MeridianEmeraldAccent
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "${activeCountry.flagEmoji} ${activePacket.cityName} (${activePacket.countryCode}) Safety Packet",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Alert: ${activePacket.severeAlert} • Emergency: ${activePacket.emergencyNumber}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${activePacket.weatherLine} • ${activePacket.smokeAqiLine} • ${activePacket.topQuakeLine}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (suiteState.armedSafetyUpdatedMillis > 0L) {
                        Text(
                            text = "Auto-armed ${WorldClockFormatter.relativeTime(suiteState.armedSafetyUpdatedMillis)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MeridianEmeraldAccent
                        )
                    }
                }
            }

            if (showQr && qrBitmap != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White)
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = "Signed TriGlobe offline safety relay QR code",
                        modifier = Modifier.size(164.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        onArmNow(fallbackPair.second, fallbackPair.first.checksum)
                        val shareRes = OfflineSafetyRelayCodec.sharePacketViaSystemNearby(
                            context = context,
                            packet = activePacket,
                            rawPayload = activeRawPayload
                        )
                        if (shareRes.isSuccess) {
                            onRecordTransfer(
                                SafetyRelayRecord(
                                    packetId = activePacket.packetId,
                                    countryCode = activePacket.countryCode,
                                    countryName = activePacket.countryName,
                                    title = "${activePacket.cityName} • ${activePacket.severeAlert}",
                                    summary = "${activePacket.weatherLine} | ${activePacket.smokeAqiLine}",
                                    direction = "OUTBOUND",
                                    checksum = activePacket.checksum,
                                    timestampMillis = System.currentTimeMillis()
                                )
                            )
                            relayFeedback = "Relaying signed packet ${activePacket.checksum} via system chooser."
                        } else {
                            relayFeedback = shareRes.exceptionOrNull()?.message ?: "Share unavailable."
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("safety_relay_share_nearby_button")
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Relay Nearby")
                }

                FilledTonalButton(
                    onClick = { showQr = !showQr },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("safety_relay_toggle_qr_button")
                ) {
                    Icon(Icons.Filled.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (showQr) "Hide QR" else "Show QR")
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        pickQrImageLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("safety_relay_scan_qr_button")
                ) {
                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Scan QR Photo")
                }

                OutlinedButton(
                    onClick = { showPasteBox = !showPasteBox },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("safety_relay_paste_toggle_button")
                ) {
                    Text(if (showPasteBox) "Close Import" else "Paste TGS1 Packet")
                }
            }

            if (showPasteBox) {
                OutlinedTextField(
                    value = pasteInput,
                    onValueChange = { pasteInput = it },
                    label = { Text("Paste TGS1:{...} packet") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("safety_relay_paste_input")
                )
                Button(
                    onClick = { importVerifiedPayload(pasteInput) },
                    enabled = pasteInput.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("safety_relay_verify_import_button")
                ) {
                    Text("Verify SHA-256 & Save Offline")
                }
            }

            if (!relayFeedback.isNullOrBlank()) {
                Text(
                    text = relayFeedback.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MeridianGoldAccent,
                    modifier = Modifier.testTag("safety_relay_feedback_text")
                )
            }

            if (suiteState.safetyRelayHistory.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "RECENT RELAY LOG",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    suiteState.safetyRelayHistory.take(3).forEach { rec ->
                        Text(
                            text = "[${rec.direction}] ${rec.countryCode} • ${rec.title} (${rec.checksum})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
