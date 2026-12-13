package com.example.ui.components

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.example.R
import com.example.ads.AdMobConfig

/**
 * In-app Google Play compliant Privacy Policy dialog so users and Play reviewers can always
 * read the complete policy offline or online, plus open the public HTTPS webpage on GitHub Pages.
 */
@Composable
fun InAppPrivacyPolicyDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("in_app_privacy_policy_dialog"),
        icon = {
            Icon(
                imageVector = Icons.Filled.Policy,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(text = stringResource(R.string.play_privacy_dialog_title))
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(scrollState),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Effective Date: December 12, 2026 • App: TriGlobe (com.niharsales.triglobe) • Developer: Nihar Bhuyan",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )

                PrivacySection(
                    heading = "1. Account, Sync & Offline Storage",
                    body = "Optional Google Sign-In uses your display name, email, and Firebase User ID strictly to sync bookmarks, pinned world clocks, preferences, and shared Trip Workspaces via Cloud Firestore. News, weather, bookmarks, and offline sync queues are cached locally in Room SQLite for offline access."
                )

                PrivacySection(
                    heading = "2. Biometrics, MFA & Encryption",
                    body = "All network traffic uses HTTPS/TLS and sensitive local vaults use Android Keystore AES-256-GCM encryption. Fingerprint and Face Unlock stay strictly on-device hardware and are never sent to servers. Optional TOTP/SMS multi-factor authentication adds step-up verification."
                )

                PrivacySection(
                    heading = "3. Optional Permissions & Third-Party Services",
                    body = "Location is optional for local weather, radar, and clocks. Audio is requested only when recording AI voice notes, and media selection uses the zero-permission Android Photo Picker. Third-party services include Google Firebase, Google Maps SDK, Google AdMob (pub-4880243637225183), RainViewer, Open-Meteo, OpenStreetMap, USGS, and Wikipedia."
                )

                PrivacySection(
                    heading = "4. Data Deletion & Contact",
                    body = "Clear cached data anytime in App Settings → Room Database Cache. For account or cloud data deletion requests, email ${AdMobConfig.PRIVACY_CONTACT_EMAIL} (processed within 30 days)."
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                Text(
                    text = stringResource(R.string.play_privacy_policy_url_label, AdMobConfig.PRIVACY_POLICY_URL),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, AdMobConfig.PRIVACY_POLICY_URL.toUri())
                        )
                    }
                },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("privacy_dialog_open_web_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.play_open_privacy_web_button))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("privacy_dialog_close_button")
            ) {
                Text(stringResource(R.string.play_privacy_dialog_close))
            }
        }
    )
}

@Composable
private fun PrivacySection(heading: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = heading,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
