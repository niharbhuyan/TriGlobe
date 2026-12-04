package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.CountryInfo
import com.example.data.local.WeatherCacheEntity
import com.example.data.remote.CurrencyAndHazardRemoteSource
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.util.QrBriefingHelper
import com.example.util.QrBriefingPayload
import com.example.util.WorldClockFormatter

@Composable
fun QrBriefingHandoffCard(
    activeCountry: CountryInfo,
    weather: WeatherCacheEntity?,
    tempUnit: String,
    onApplyDecodedCountry: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val currency = remember(activeCountry.code) {
        CurrencyAndHazardRemoteSource.currencyForCountry(activeCountry.code)
    }
    val payload = remember(activeCountry.code, weather?.tempCelsius, weather?.conditionLabel, tempUnit) {
        QrBriefingPayload(
            countryCode = activeCountry.code,
            countryName = activeCountry.name,
            capitalCity = activeCountry.capitalCity,
            zoneId = activeCountry.zoneId,
            temperatureLabel = weather?.let { WorldClockFormatter.formatTemperature(it.tempCelsius, tempUnit) } ?: "--",
            conditionLabel = weather?.conditionLabel ?: "Live World Telemetry",
            aqiLabel = "Open-Meteo AQI",
            fxSummary = "USD / $currency"
        )
    }
    val encodedString = remember(payload) { QrBriefingHelper.encodePayloadString(payload) }
    val qrBitmap = remember(encodedString) { QrBriefingHelper.generateQrBitmap(encodedString, 480) }

    var decodedBrief by remember { mutableStateOf<QrBriefingPayload?>(null) }
    var decodeError by remember { mutableStateOf<String?>(null) }
    var showPasteBox by remember { mutableStateOf(false) }
    var pasteInput by remember { mutableStateOf("") }

    // Zero-permission Photo Picker per Google Play Policy
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            QrBriefingHelper.decodeQrFromUri(context, uri)
                .onSuccess {
                    decodedBrief = it
                    decodeError = null
                }
                .onFailure {
                    decodedBrief = null
                    decodeError = it.localizedMessage ?: "No valid TriGlobe QR briefing detected in image."
                }
        }
    }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                brush = Brush.horizontalGradient(
                    colors = listOf(MeridianGoldAccent.copy(alpha = 0.55f), TriGlobeSkyCyan.copy(alpha = 0.55f))
                ),
                shape = RoundedCornerShape(22.dp)
            )
            .testTag("qr_briefing_handoff_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.QrCode2,
                    contentDescription = "QR Briefing Card",
                    tint = MeridianGoldAccent
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "SCANNABLE QR TRIP BRIEFING",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Share or Import ${activeCountry.flagEmoji} ${activeCountry.capitalCity} Pass",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (qrBitmap != null) {
                    Box(
                        modifier = Modifier
                            .size(124.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White)
                            .padding(6.dp)
                            .testTag("qr_briefing_bitmap_preview"),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "Scannable QR Briefing code for ${activeCountry.capitalCity}",
                            modifier = Modifier.size(112.dp)
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "${activeCountry.capitalCity}, ${activeCountry.name}",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = "${payload.temperatureLabel} • ${payload.conditionLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "TZ: ${activeCountry.zoneId} • FX: $currency",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        qrBitmap?.let {
                            QrBriefingHelper.shareQrBitmap(
                                context = context,
                                bitmap = it,
                                title = "TriGlobe QR Briefing • ${activeCountry.capitalCity}"
                            )
                        }
                    },
                    enabled = qrBitmap != null,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("share_qr_briefing_button")
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share QR PNG")
                }

                OutlinedButton(
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("scan_qr_photo_picker_button")
                ) {
                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Scan QR Photo")
                }
            }

            TextButton(
                onClick = { showPasteBox = !showPasteBox },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("toggle_qr_paste_importer_button")
            ) {
                Text(if (showPasteBox) "Hide Manual Briefing Code Input" else "Or Paste Shared Briefing Payload")
            }

            if (showPasteBox) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = pasteInput,
                        onValueChange = { pasteInput = it },
                        label = { Text("Paste QR payload JSON or URL") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("qr_paste_payload_input")
                    )
                    Button(
                        onClick = {
                            QrBriefingHelper.decodePayloadString(pasteInput)
                                .onSuccess {
                                    decodedBrief = it
                                    decodeError = null
                                }
                                .onFailure {
                                    decodedBrief = null
                                    decodeError = it.localizedMessage ?: "Invalid QR briefing code."
                                }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("decode_pasted_qr_button")
                    ) {
                        Text("Import")
                    }
                }
            }

            decodeError?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            decodedBrief?.let { parsed ->
                Surface(
                    color = MeridianEmeraldAccent.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("decoded_qr_brief_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Imported Trip Pass: ${parsed.capitalCity}, ${parsed.countryName} (${parsed.countryCode})",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "${parsed.temperatureLabel} • ${parsed.conditionLabel} • ${parsed.fxSummary}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = { onApplyDecodedCountry(parsed.countryCode) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("apply_decoded_qr_country_button")
                        ) {
                            Text("Load ${parsed.countryName} Dashboard")
                        }
                    }
                }
            }
        }
    }
}
