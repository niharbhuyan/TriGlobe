package com.example

import com.example.data.local.UserSettingsState
import com.example.data.local.WeatherCacheEntity
import com.example.security.EnterpriseSecurityAndArchitectureEngine
import com.example.security.RbacRole
import com.example.sync.AlertNotificationManager
import com.example.util.QuadrupleCityTarget
import com.example.util.SolarAndWeatherIntelligence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

  @Test
  fun `weather hourlyTemperatures filters invalid tokens cleanly`() {
    val entity = WeatherCacheEntity(
      countryCode = "US",
      cityName = "Washington",
      latitude = 38.9,
      longitude = -77.0,
      tempCelsius = 21.5,
      feelsLikeCelsius = 21.0,
      weatherCode = 1,
      conditionLabel = "Mainly Clear",
      humidityPct = 55,
      windKph = 12.0,
      uvIndex = 6.0,
      severeAlertTitle = null,
      severeAlertSeverity = null,
      hourlyTempsCsv = "18.2, 19.5, invalid, 21.0, NaN",
      fetchedAtMillis = 1_700_000_000_000L
    )

    val parsed = entity.hourlyTemperatures()
    assertEquals(3, parsed.size)
    assertEquals(listOf(18.2, 19.5, 21.0), parsed)
  }

  @Test
  fun `solar schedule and meeting overlap compute deterministic windows`() {
    val fixedMillis = 1_735_689_600_000L // 2025-01-01T00:00:00Z
    val solar = SolarAndWeatherIntelligence.calculateSolarSchedule(
      latitude = 35.6762,
      longitude = 139.6503,
      zoneId = "Asia/Tokyo",
      nowMillis = fixedMillis
    )
    assertTrue(solar.sunriseTime.matches(Regex("\\d{2}:\\d{2}")))
    assertTrue(solar.sunsetTime.matches(Regex("\\d{2}:\\d{2}")))
    assertTrue(solar.sunProgressFraction in 0f..1f)

    val targets = listOf(
      QuadrupleCityTarget("London", "United Kingdom", "🇬🇧", "Europe/London"),
      QuadrupleCityTarget("New York", "United States", "🇺🇸", "America/New_York"),
      QuadrupleCityTarget("Berlin", "Germany", "🇩🇪", "Europe/Berlin")
    )
    val overlap = SolarAndWeatherIntelligence.calculateMeetingOverlap(
      selectedUtcHour = 14,
      targets = targets,
      nowMillis = fixedMillis
    )
    assertEquals(3, overlap.participants.size)
    assertTrue(overlap.readinessScorePct >= 85)
    assertTrue(overlap.bestUtcHour in 0..23)
  }

  @Test
  fun `rbac role and rfc6238 totp verification enforce zero trust gates`() {
    assertEquals(RbacRole.GUEST_OFFLINE, EnterpriseSecurityAndArchitectureEngine.resolveRbacRole(null, isAdmin = true, mfaVerified = true))

    val nowMillis = 1_735_689_600_000L
    val (code, remaining) = EnterpriseSecurityAndArchitectureEngine.generateRfc6238Totp("uid_test_123", nowMillis)
    assertEquals(6, code.length)
    assertTrue(remaining in 1..30)
    assertTrue(EnterpriseSecurityAndArchitectureEngine.verifyTotpStepUpCode(code, "uid_test_123", nowMillis))
    assertFalse(EnterpriseSecurityAndArchitectureEngine.verifyTotpStepUpCode("000000", "uid_test_123", nowMillis))
  }

  @Test
  fun `quiet hours evaluation handles disabled and active windows`() {
    val disabled = UserSettingsState(quietHoursStart = 0, quietHoursEnd = 0)
    assertFalse(AlertNotificationManager.isInQuietHours(disabled, currentHour = 23))
    assertFalse(AlertNotificationManager.isInQuietHours(disabled, currentHour = 3))

    val overnight = UserSettingsState(quietHoursStart = 22, quietHoursEnd = 7)
    assertTrue(AlertNotificationManager.isInQuietHours(overnight, currentHour = 23))
    assertTrue(AlertNotificationManager.isInQuietHours(overnight, currentHour = 6))
    assertFalse(AlertNotificationManager.isInQuietHours(overnight, currentHour = 7))
    assertFalse(AlertNotificationManager.isInQuietHours(overnight, currentHour = 14))

    val daytime = UserSettingsState(quietHoursStart = 9, quietHoursEnd = 17)
    assertTrue(AlertNotificationManager.isInQuietHours(daytime, currentHour = 12))
    assertFalse(AlertNotificationManager.isInQuietHours(daytime, currentHour = 20))
  }
}
