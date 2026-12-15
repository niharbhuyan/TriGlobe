package com.example.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.MeridianEmeraldAccent
import com.example.ui.theme.MeridianGoldAccent
import com.example.util.AnalogClockFaceStyle
import com.example.util.DigitalClockFaceStyle
import com.example.util.WorldClockFormatter
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * High-precision customizable analog watch face rendered cleanly on a Jetpack Compose Canvas.
 * Supports four distinct architectural watch styles, day/night dial tinting, optional numerals,
 * and live hour/minute/second hand motion for any IANA timezone.
 */
@Composable
fun CustomizableAnalogClockFace(
    zoneId: String,
    epochMillis: Long,
    style: AnalogClockFaceStyle,
    showSeconds: Boolean = true,
    showDayNightTint: Boolean = true,
    showNumerals: Boolean = true,
    isActiveBase: Boolean = false,
    size: Dp = 78.dp,
    modifier: Modifier = Modifier
) {
    val cal = remember(zoneId, epochMillis / 1000L) {
        Calendar.getInstance(TimeZone.getTimeZone(zoneId)).apply {
            timeInMillis = epochMillis
        }
    }
    val hour24 = cal.get(Calendar.HOUR_OF_DAY)
    val hour12 = cal.get(Calendar.HOUR)
    val minute = cal.get(Calendar.MINUTE)
    val second = cal.get(Calendar.SECOND)
    val isDaytime = hour24 in 6..18

    val numeralPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
    }

    Canvas(
        modifier = modifier
            .size(size)
            .testTag("analog_clock_face_${style.name.lowercase()}")
    ) {
        val diameter = min(this.size.width, this.size.height)
        val radius = diameter / 2f
        val center = Offset(this.size.width / 2f, this.size.height / 2f)

        val dialBaseColor: Color
        val ringPrimary: Color
        val ringSecondary: Color
        val tickMajorColor: Color
        val tickMinorColor: Color
        val handHourColor: Color
        val handMinuteColor: Color
        val handSecondColor: Color
        val numeralColor: Color

        when (style) {
            AnalogClockFaceStyle.CLASSIC_MERIDIAN -> {
                dialBaseColor = if (showDayNightTint && isDaytime) {
                    Color(0xFF15294B)
                } else {
                    Color(0xFF0A1429)
                }
                ringPrimary = if (isActiveBase) TriGlobeSkyCyan else MeridianGoldAccent
                ringSecondary = Color(0xFF334155)
                tickMajorColor = MeridianGoldAccent
                tickMinorColor = Color.White.copy(alpha = 0.35f)
                handHourColor = Color(0xFFF8FAFC)
                handMinuteColor = TriGlobeSkyCyan
                handSecondColor = MeridianGoldAccent
                numeralColor = Color(0xFFE2E8F0)
            }
            AnalogClockFaceStyle.SWISS_RAILWAY -> {
                dialBaseColor = if (showDayNightTint && isDaytime) {
                    Color(0xFFF1F5F9)
                } else {
                    Color(0xFF1E293B)
                }
                ringPrimary = if (isActiveBase) TriGlobeSkyCyan else Color(0xFF94A3B8)
                ringSecondary = Color(0xFF64748B)
                tickMajorColor = if (showDayNightTint && isDaytime) Color(0xFF0F172A) else Color(0xFFF8FAFC)
                tickMinorColor = if (showDayNightTint && isDaytime) Color(0xFF475569) else Color(0xFF94A3B8)
                handHourColor = tickMajorColor
                handMinuteColor = tickMajorColor
                handSecondColor = Color(0xFFDC2626)
                numeralColor = tickMajorColor
            }
            AnalogClockFaceStyle.GMT_CHRONO -> {
                dialBaseColor = Color(0xFF0B1324)
                ringPrimary = if (isDaytime) MeridianGoldAccent else TriGlobeSkyCyan
                ringSecondary = Color(0xFF1D4ED8)
                tickMajorColor = Color(0xFFF8FAFC)
                tickMinorColor = TriGlobeSkyCyan.copy(alpha = 0.45f)
                handHourColor = Color(0xFFF8FAFC)
                handMinuteColor = MeridianEmeraldAccent
                handSecondColor = Color(0xFFF97316)
                numeralColor = Color(0xFFBAE6FD)
            }
            AnalogClockFaceStyle.ORBITAL_NEON -> {
                dialBaseColor = if (showDayNightTint && isDaytime) {
                    Color(0xFF0E223F)
                } else {
                    Color(0xFF050B18)
                }
                ringPrimary = if (isActiveBase) MeridianEmeraldAccent else TriGlobeSkyCyan
                ringSecondary = MeridianEmeraldAccent.copy(alpha = 0.4f)
                tickMajorColor = TriGlobeSkyCyan
                tickMinorColor = TriGlobeSkyCyan.copy(alpha = 0.25f)
                handHourColor = Color.White
                handMinuteColor = TriGlobeSkyCyan
                handSecondColor = MeridianEmeraldAccent
                numeralColor = TriGlobeSkyCyan
            }
        }

        // Outer dial fill
        drawCircle(
            color = dialBaseColor,
            radius = radius * 0.96f,
            center = center
        )

        // Bezel ring styling
        if (style == AnalogClockFaceStyle.GMT_CHRONO) {
            drawArc(
                color = Color(0xFF0284C7).copy(alpha = 0.72f),
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(center.x - radius * 0.92f, center.y - radius * 0.92f),
                size = androidx.compose.ui.geometry.Size(radius * 1.84f, radius * 1.84f),
                style = Stroke(width = (radius * 0.11f).coerceAtLeast(2.dp.toPx()))
            )
            drawArc(
                color = Color(0xFF1E293B),
                startAngle = 0f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(center.x - radius * 0.92f, center.y - radius * 0.92f),
                size = androidx.compose.ui.geometry.Size(radius * 1.84f, radius * 1.84f),
                style = Stroke(width = (radius * 0.11f).coerceAtLeast(2.dp.toPx()))
            )
        } else {
            drawCircle(
                brush = Brush.sweepGradient(listOf(ringPrimary, ringSecondary, ringPrimary)),
                radius = radius * 0.94f,
                center = center,
                style = Stroke(width = (radius * 0.07f).coerceAtLeast(1.8.dp.toPx()))
            )
        }

        // Minute and hour ticks
        val showFineTicks = diameter >= 46.dp.toPx()
        for (idx in 0 until 60) {
            val isHourMark = idx % 5 == 0
            if (!isHourMark && (!showFineTicks || style == AnalogClockFaceStyle.ORBITAL_NEON)) continue
            val angleRad = Math.toRadians((idx * 6.0) - 90.0)
            val outerR = radius * 0.85f
            val innerR = when {
                isHourMark && style == AnalogClockFaceStyle.SWISS_RAILWAY -> radius * 0.68f
                isHourMark -> radius * 0.73f
                else -> radius * 0.79f
            }
            val start = Offset(
                x = center.x + (cos(angleRad) * innerR).toFloat(),
                y = center.y + (sin(angleRad) * innerR).toFloat()
            )
            val end = Offset(
                x = center.x + (cos(angleRad) * outerR).toFloat(),
                y = center.y + (sin(angleRad) * outerR).toFloat()
            )
            val strokeW = when {
                isHourMark && style == AnalogClockFaceStyle.SWISS_RAILWAY -> (radius * 0.08f).coerceAtLeast(1.8.dp.toPx())
                isHourMark -> (radius * 0.055f).coerceAtLeast(1.3.dp.toPx())
                else -> (radius * 0.025f).coerceAtLeast(0.8.dp.toPx())
            }
            drawLine(
                color = if (isHourMark) tickMajorColor else tickMinorColor,
                start = start,
                end = end,
                strokeWidth = strokeW,
                cap = StrokeCap.Round
            )
        }

        // Optional cardinal numerals (12, 3, 6, 9) when dial is large enough
        if (showNumerals && diameter >= 52.dp.toPx()) {
            numeralPaint.color = numeralColor.toArgb()
            numeralPaint.textSize = (radius * 0.24f).coerceIn(7.sp.toPx(), 13.sp.toPx())
            val numRadius = radius * 0.56f
            val cardinals = listOf("12" to -90.0, "3" to 0.0, "6" to 90.0, "9" to 180.0)
            drawIntoCanvas { canvas ->
                cardinals.forEach { (text, deg) ->
                    val rad = Math.toRadians(deg)
                    val tx = center.x + (cos(rad) * numRadius).toFloat()
                    val ty = center.y + (sin(rad) * numRadius).toFloat() + numeralPaint.textSize * 0.35f
                    canvas.nativeCanvas.drawText(text, tx, ty, numeralPaint)
                }
            }
        }

        // Hour hand
        val hourAngleDeg = ((hour12 % 12) + minute / 60f) * 30f - 90f
        val hourRad = Math.toRadians(hourAngleDeg.toDouble())
        val hourEnd = Offset(
            x = center.x + (cos(hourRad) * radius * 0.50f).toFloat(),
            y = center.y + (sin(hourRad) * radius * 0.50f).toFloat()
        )
        drawLine(
            color = handHourColor,
            start = center,
            end = hourEnd,
            strokeWidth = (radius * 0.09f).coerceAtLeast(2.2.dp.toPx()),
            cap = StrokeCap.Round
        )

        // Minute hand
        val minAngleDeg = (minute + second / 60f) * 6f - 90f
        val minRad = Math.toRadians(minAngleDeg.toDouble())
        val minEnd = Offset(
            x = center.x + (cos(minRad) * radius * 0.72f).toFloat(),
            y = center.y + (sin(minRad) * radius * 0.72f).toFloat()
        )
        drawLine(
            color = handMinuteColor,
            start = center,
            end = minEnd,
            strokeWidth = (radius * 0.065f).coerceAtLeast(1.6.dp.toPx()),
            cap = StrokeCap.Round
        )

        // Optional second hand
        if (showSeconds) {
            val secAngleDeg = second * 6f - 90f
            val secRad = Math.toRadians(secAngleDeg.toDouble())
            val secTail = Offset(
                x = center.x - (cos(secRad) * radius * 0.16f).toFloat(),
                y = center.y - (sin(secRad) * radius * 0.16f).toFloat()
            )
            val secTip = Offset(
                x = center.x + (cos(secRad) * radius * 0.77f).toFloat(),
                y = center.y + (sin(secRad) * radius * 0.77f).toFloat()
            )
            drawLine(
                color = handSecondColor,
                start = secTail,
                end = secTip,
                strokeWidth = (radius * 0.03f).coerceAtLeast(1.dp.toPx()),
                cap = StrokeCap.Round
            )
            if (style == AnalogClockFaceStyle.SWISS_RAILWAY) {
                val discCenter = Offset(
                    x = center.x + (cos(secRad) * radius * 0.58f).toFloat(),
                    y = center.y + (sin(secRad) * radius * 0.58f).toFloat()
                )
                drawCircle(
                    color = handSecondColor,
                    radius = (radius * 0.075f).coerceAtLeast(2.dp.toPx()),
                    center = discCenter
                )
            }
        }

        // Center jewel cap
        drawCircle(
            color = handSecondColor,
            radius = (radius * 0.08f).coerceAtLeast(2.2.dp.toPx()),
            center = center
        )
    }
}

/**
 * Stylized digital clock face supporting four distinct customizable face aesthetics:
 * Telemetry HUD, Retro Split-Flap, Neon Glass, and Editorial Minimal.
 */
@Composable
fun CustomizableDigitalClockFace(
    zoneId: String,
    epochMillis: Long,
    style: DigitalClockFaceStyle,
    use12Hour: Boolean = false,
    showSeconds: Boolean = true,
    isActiveBase: Boolean = false,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val cal = remember(zoneId, epochMillis / 1000L) {
        Calendar.getInstance(TimeZone.getTimeZone(zoneId)).apply { timeInMillis = epochMillis }
    }
    val hour24 = cal.get(Calendar.HOUR_OF_DAY)
    val hour12 = cal.get(Calendar.HOUR).let { if (it == 0) 12 else it }
    val minute = cal.get(Calendar.MINUTE)
    val second = cal.get(Calendar.SECOND)
    val amPm = if (hour24 < 12) "AM" else "PM"

    val hourText = String.format(Locale.US, "%02d", if (use12Hour) hour12 else hour24)
    val minText = String.format(Locale.US, "%02d", minute)
    val secText = String.format(Locale.US, "%02d", second)
    val (_, _, _) = remember(zoneId, epochMillis / 10_000L, use12Hour) {
        WorldClockFormatter.formatClockCompact(zoneId, epochMillis, use12Hour)
    }

    val digitSize: TextUnit = if (compact) 19.sp else 26.sp
    val secSize: TextUnit = if (compact) 11.sp else 13.sp
    val accent = if (isActiveBase) TriGlobeSkyCyan else Color(0xFFF8FAFC)

    when (style) {
        DigitalClockFaceStyle.TELEMETRY_HUD -> {
            val formatted = if (showSeconds) "$hourText:$minText:$secText" else "$hourText:$minText"
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = modifier.testTag("digital_clock_face_telemetry_hud")
            ) {
                Text(
                    text = formatted,
                    style = TextStyle(
                        fontSize = digitSize,
                        fontWeight = FontWeight.ExtraBold,
                        fontFeatureSettings = "tnum",
                        fontFamily = FontFamily.Monospace,
                        color = accent
                    ),
                    maxLines = 1
                )
                if (use12Hour) {
                    Text(
                        text = amPm,
                        style = TextStyle(
                            fontSize = secSize,
                            fontWeight = FontWeight.Bold,
                            color = MeridianGoldAccent
                        ),
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }
            }
        }
        DigitalClockFaceStyle.SPLIT_FLAP -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = modifier.testTag("digital_clock_face_split_flap")
            ) {
                FlipDigitTile(text = hourText, fontSize = digitSize, accent = accent)
                Text(
                    text = ":",
                    style = TextStyle(fontSize = digitSize, fontWeight = FontWeight.Bold, color = MeridianGoldAccent)
                )
                FlipDigitTile(text = minText, fontSize = digitSize, accent = accent)
                if (showSeconds) {
                    FlipDigitTile(text = secText, fontSize = secSize, accent = TriGlobeSkyCyan)
                }
                if (use12Hour) {
                    Text(
                        text = amPm,
                        style = TextStyle(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MeridianGoldAccent
                        ),
                        modifier = Modifier.padding(start = 2.dp)
                    )
                }
            }
        }
        DigitalClockFaceStyle.NEON_OBSIDIAN -> {
            val formatted = if (showSeconds) "$hourText:$minText:$secText" else "$hourText:$minText"
            Surface(
                color = Color(0xFF040B1A),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(
                    width = 1.dp,
                    brush = Brush.horizontalGradient(
                        listOf(
                            if (isActiveBase) TriGlobeSkyCyan else MeridianEmeraldAccent,
                            MeridianGoldAccent
                        )
                    )
                ),
                modifier = modifier.testTag("digital_clock_face_neon_obsidian")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = if (compact) 8.dp else 11.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = formatted,
                        style = TextStyle(
                            fontSize = if (compact) 17.sp else 24.sp,
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum",
                            color = if (isActiveBase) TriGlobeSkyCyan else MeridianEmeraldAccent
                        ),
                        maxLines = 1
                    )
                    if (use12Hour) {
                        Text(
                            text = amPm,
                            style = TextStyle(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFE2E8F0)
                            ),
                            modifier = Modifier.padding(bottom = 2.dp)
                        )
                    }
                }
            }
        }
        DigitalClockFaceStyle.EDITORIAL_MINIMAL -> {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = modifier.testTag("digital_clock_face_editorial_minimal")
            ) {
                Text(
                    text = "$hourText:$minText",
                    style = TextStyle(
                        fontSize = if (compact) 20.sp else 28.sp,
                        fontWeight = FontWeight.Light,
                        fontFeatureSettings = "tnum",
                        fontFamily = FontFamily.Serif,
                        color = if (isActiveBase) MeridianGoldAccent else Color(0xFFF8FAFC)
                    ),
                    maxLines = 1
                )
                if (showSeconds) {
                    Text(
                        text = secText,
                        style = TextStyle(
                            fontSize = secSize,
                            fontWeight = FontWeight.Normal,
                            fontFeatureSettings = "tnum",
                            color = TriGlobeSkyCyan
                        ),
                        modifier = Modifier.padding(bottom = 3.dp)
                    )
                }
                if (use12Hour) {
                    Text(
                        text = amPm.lowercase(Locale.US),
                        style = TextStyle(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFFCBD5E1)
                        ),
                        modifier = Modifier.padding(bottom = 3.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun FlipDigitTile(
    text: String,
    fontSize: TextUnit,
    accent: Color
) {
    Surface(
        color = Color(0xFF060E1F),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.16f))
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
        ) {
            Text(
                text = text,
                style = TextStyle(
                    fontSize = fontSize,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                    fontFamily = FontFamily.Monospace,
                    color = accent
                ),
                maxLines = 1
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .padding(vertical = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .background(Color.Black.copy(alpha = 0.35f))
                )
            }
        }
    }
}
