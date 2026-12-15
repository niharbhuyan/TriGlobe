package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.ai.ImageResolutionOption
import kotlin.math.max
import kotlin.math.min

/**
 * Full-app 4K UHD display, rendering quality, and adaptive multi-column layout profile.
 * Provided at the root via [LocalUhdDisplayProfile] so every screen, list grid, Canvas map,
 * image renderer, and Gemini Visual Studio call adapts seamlessly up to 4K (3840x2160+) displays.
 */
data class UhdDisplayProfile(
    val uhd4kEnabled: Boolean = true,
    val adaptive4kGridEnabled: Boolean = true,
    val preferredResolution: ImageResolutionOption = ImageResolutionOption.RES_4K,
    val is4kHardwareDisplay: Boolean = false,
    val isExpandedScreen: Boolean = false,
    val isUltraWideViewport: Boolean = false,
    val maxContentWidthDp: Dp = 840.dp,
    val gridColumns: Int = 1,
    val physicalWidthPx: Int = 1080,
    val physicalHeightPx: Int = 2400,
    val densityDpi: Int = 420
) {
    val imageFilterQuality: FilterQuality
        get() = if (uhd4kEnabled) FilterQuality.High else FilterQuality.Medium

    val physicalResolutionLabel: String
        get() {
            val tag = if (is4kHardwareDisplay) "4K UHD Native" else if (uhd4kEnabled) "4K UHD Pipeline" else "Standard"
            return "$physicalWidthPx × $physicalHeightPx px • ${densityDpi} dpi ($tag)"
        }
}

val LocalUhdDisplayProfile = compositionLocalOf { UhdDisplayProfile() }

object UhdDisplayResolver {

    fun detectPhysicalResolution(context: Context): Triple<Int, Int, Int> {
        val dm = context.resources.displayMetrics
        var widthPx = dm.widthPixels
        var heightPx = dm.heightPixels
        val dpi = dm.densityDpi

        runCatching {
            val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            val display = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
            if (display != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val activeMode = display.mode
                val supportedModes = display.supportedModes
                val maxSupported = supportedModes.maxByOrNull { it.physicalWidth.toLong() * it.physicalHeight.toLong() }
                val bestMode = maxSupported ?: activeMode
                if (bestMode.physicalWidth > 0 && bestMode.physicalHeight > 0) {
                    widthPx = bestMode.physicalWidth
                    heightPx = bestMode.physicalHeight
                }
            }
        }
        return Triple(widthPx, heightPx, dpi)
    }

    fun buildProfile(
        physicalWidthPx: Int,
        physicalHeightPx: Int,
        densityDpi: Int,
        screenWidthDp: Int,
        isExpandedScreen: Boolean,
        uhd4kEnabled: Boolean,
        adaptive4kGridEnabled: Boolean,
        aiResolutionCode: String
    ): UhdDisplayProfile {
        val longEdge = max(physicalWidthPx, physicalHeightPx)
        val shortEdge = min(physicalWidthPx, physicalHeightPx)
        val is4kHardware = longEdge >= 3840 || shortEdge >= 2160
        val isUltraWide = screenWidthDp >= 1080 || (is4kHardware && screenWidthDp >= 900)

        val maxContentWidth = when {
            isUltraWide && adaptive4kGridEnabled -> 1360.dp
            isExpandedScreen && adaptive4kGridEnabled -> 1140.dp
            isExpandedScreen -> 960.dp
            else -> 840.dp
        }

        val gridColumns = when {
            !adaptive4kGridEnabled -> 1
            screenWidthDp >= 1240 -> 3
            isExpandedScreen || screenWidthDp >= 780 -> 2
            else -> 1
        }

        return UhdDisplayProfile(
            uhd4kEnabled = uhd4kEnabled,
            adaptive4kGridEnabled = adaptive4kGridEnabled,
            preferredResolution = ImageResolutionOption.fromCode(aiResolutionCode),
            is4kHardwareDisplay = is4kHardware,
            isExpandedScreen = isExpandedScreen,
            isUltraWideViewport = isUltraWide,
            maxContentWidthDp = maxContentWidth,
            gridColumns = gridColumns,
            physicalWidthPx = physicalWidthPx,
            physicalHeightPx = physicalHeightPx,
            densityDpi = densityDpi
        )
    }
}

/**
 * Full-screen interactive 4K UHD pinch-to-zoom & pan lightbox for crisp inspection of
 * generated 4K AI visuals or news article photography, with lossless PNG export support.
 */
@Composable
fun UhdZoomableImageDialog(
    title: String,
    subtitle: String?,
    bitmap: Bitmap? = null,
    imageModel: Any? = null,
    isOnline: Boolean = true,
    dataSaverMode: Boolean = false,
    onExportPng: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .testTag("uhd_zoom_lightbox_dialog"),
            color = Color(0xF5070B14)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val nextScale = (scale * zoom).coerceIn(1f, 4f)
                                scale = nextScale
                                offset = if (nextScale > 1.01f) {
                                    offset + pan
                                } else {
                                    Offset.Zero
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    val imgModifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 72.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        }

                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = title,
                            contentScale = ContentScale.Fit,
                            filterQuality = FilterQuality.High,
                            modifier = imgModifier
                        )
                    } else if (imageModel != null) {
                        val context = androidx.compose.ui.platform.LocalContext.current
                        val resolvedModel = if (imageModel is String) {
                            com.example.data.remote.CoilCacheProvider.buildOfflineAwareImageRequest(
                                context = context,
                                imageUrl = imageModel,
                                isOnline = isOnline,
                                dataSaverMode = dataSaverMode,
                                originalSize = true
                            )
                        } else {
                            imageModel
                        }
                        AsyncImage(
                            model = resolvedModel,
                            contentDescription = title,
                            contentScale = ContentScale.Fit,
                            filterQuality = FilterQuality.High,
                            modifier = imgModifier
                        )
                    }
                }

                // Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(Color(0xB3070B14))
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            color = Color(0x3338BDF8),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.HighQuality,
                                contentDescription = "4K UHD inspection mode",
                                tint = Color(0xFF38BDF8),
                                modifier = Modifier
                                    .padding(6.dp)
                                    .size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!subtitle.isNullOrBlank()) {
                                Text(
                                    text = "$subtitle • ${String.format(java.util.Locale.US, "%.1fx", scale)} zoom",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF94A3B8)
                                )
                            }
                        }
                    }

                    Surface(
                        color = Color.White.copy(alpha = 0.14f),
                        shape = CircleShape
                    ) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("uhd_lightbox_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Close 4K preview",
                                tint = Color.White
                            )
                        }
                    }
                }

                // Bottom Controls
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(Color(0xB3070B14))
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            scale = when {
                                scale < 1.8f -> 2f
                                scale < 3.5f -> 4f
                                else -> 1f
                            }
                            if (scale == 1f) offset = Offset.Zero
                        },
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("uhd_lightbox_zoom_cycle_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ZoomIn,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (scale > 1.1f) "Reset / Cycle (${String.format(java.util.Locale.US, "%.1fx", scale)})" else "Zoom 2x / 4x",
                            color = Color.White
                        )
                    }

                    if (onExportPng != null) {
                        Button(
                            onClick = onExportPng,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("uhd_lightbox_export_png_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Download,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Export 4K PNG", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}
