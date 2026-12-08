package com.example.ui.components

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.ai.TravelPhotoScanMode
import com.example.data.local.CountryCatalog
import com.example.data.local.TripExpenseRepository
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.ui.viewmodel.PhotoScanUiState
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiMenuReceiptScannerPane(
    countryCode: String,
    photoScanState: PhotoScanUiState,
    onScanBitmap: (Bitmap, TravelPhotoScanMode) -> Unit,
    onScanImageUri: (Uri, TravelPhotoScanMode) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val expenseRepo = remember(context) { TripExpenseRepository(context.applicationContext) }
    val country = remember(countryCode) { CountryCatalog.byCode(countryCode) }
    var selectedMode by remember { mutableStateOf(TravelPhotoScanMode.MENU) }
    var loggedMessage by remember { mutableStateOf<String?>(null) }

    // Zero-permission camera intent (delegated to system camera app)
    val cameraCaptureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) {
            loggedMessage = null
            onScanBitmap(bitmap, selectedMode)
        }
    }

    // Zero-permission Android Photo Picker
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            loggedMessage = null
            onScanImageUri(uri, selectedMode)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .testTag("ai_menu_receipt_scanner_pane"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        imageVector = Icons.Filled.QrCodeScanner,
                        contentDescription = "Camera Menu, Sign and Receipt Scanner",
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text("Menu, Sign & Receipt Scanner", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "${country.flagEmoji} ${country.name} • Instant Gemini Vision translation & FX conversion",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TravelPhotoScanMode.entries.forEach { mode ->
                        FilterChip(
                            selected = selectedMode == mode,
                            onClick = { selectedMode = mode },
                            label = { Text(mode.label) },
                            modifier = Modifier.testTag("scanner_mode_${mode.name.lowercase()}")
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            runCatching { cameraCaptureLauncher.launch(null) }.onFailure {
                                Toast.makeText(context, "Camera unavailable on this device. Try Pick Photo.", Toast.LENGTH_SHORT).show()
                            }
                        },
                        enabled = photoScanState !is PhotoScanUiState.Loading,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("scanner_take_photo_button")
                    ) {
                        Icon(Icons.Filled.CameraAlt, contentDescription = "Take photo", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Camera")
                    }

                    OutlinedButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        enabled = photoScanState !is PhotoScanUiState.Loading,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("scanner_pick_photo_button")
                    ) {
                        Icon(Icons.Filled.PhotoLibrary, contentDescription = "Pick photo from gallery", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Pick Photo")
                    }
                }
            }
        }

        when (photoScanState) {
            PhotoScanUiState.Idle -> {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Snap or pick a foreign restaurant menu, travel receipt, or street sign. Gemini Vision translates items, flags food allergens/dietary notes, converts local prices to USD, and lets you log receipts to your Trip Budget in one tap.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            PhotoScanUiState.Loading -> {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp)
                        Text(
                            text = "Analyzing ${selectedMode.label.lowercase()} with Gemini Vision…",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            is PhotoScanUiState.Error -> {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = photoScanState.message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            is PhotoScanUiState.Success -> {
                val res = photoScanState.result
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("scanner_result_card")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Image(
                            bitmap = photoScanState.previewBitmap.asImageBitmap(),
                            contentDescription = "Scanned ${res.mode.label} photo preview",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(150.dp)
                                .clip(RoundedCornerShape(14.dp))
                        )

                        Text(res.headline, style = MaterialTheme.typography.titleMedium)
                        if (res.summary.isNotBlank()) {
                            Text(res.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }

                        if (res.dietaryAndSafetyAlerts.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                res.dietaryAndSafetyAlerts.forEach { alert ->
                                    Surface(
                                        color = MeridianGoldAccent.copy(alpha = 0.18f),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(Icons.Filled.Warning, null, Modifier.size(13.dp), tint = MeridianGoldAccent)
                                            Text(alert, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                        }

                        if (res.totalAmountLocal > 0.0) {
                            Surface(
                                color = MeridianEmeraldAccent.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = String.format(Locale.US, "Total: %.2f %s", res.totalAmountLocal, res.detectedCurrency),
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text(
                                            text = String.format(Locale.US, "≈ $%.2f USD • %s", res.totalUsdEquivalent, res.expenseCategory),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MeridianEmeraldAccent
                                        )
                                    }
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                expenseRepo.addExpense(
                                                    title = res.headline,
                                                    category = res.expenseCategory,
                                                    amount = res.totalAmountLocal,
                                                    currency = res.detectedCurrency,
                                                    countryCode = country.code
                                                )
                                                loggedMessage = "Logged ${res.headline} (${res.detectedCurrency}) to Trip Budget!"
                                            }
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("scanner_log_budget_button")
                                    ) {
                                        Icon(Icons.Filled.AccountBalanceWallet, null, Modifier.size(15.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Log Budget")
                                    }
                                }
                            }
                        }

                        loggedMessage?.let { msg ->
                            Text(msg, style = MaterialTheme.typography.labelMedium, color = MeridianEmeraldAccent)
                        }

                        if (res.items.isNotEmpty()) {
                            HorizontalDivider()
                            res.items.forEach { item ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(item.translatedText.ifBlank { item.originalText }, style = MaterialTheme.typography.labelLarge)
                                            if (item.originalText.isNotBlank() && item.originalText != item.translatedText) {
                                                Text(item.originalText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            if (item.note.isNotBlank()) {
                                                Text(item.note, style = MaterialTheme.typography.bodySmall)
                                            }
                                        }
                                        if (item.localPrice > 0.0) {
                                            Column(horizontalAlignment = Alignment.End) {
                                                Text(
                                                    text = String.format(Locale.US, "%.2f %s", item.localPrice, res.detectedCurrency),
                                                    style = MaterialTheme.typography.labelMedium
                                                )
                                                Text(
                                                    text = String.format(Locale.US, "$%.2f", item.usdEquivalent),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MeridianEmeraldAccent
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
        }
    }
}
