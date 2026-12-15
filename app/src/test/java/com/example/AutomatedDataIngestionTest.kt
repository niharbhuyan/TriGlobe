package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.CountryInfo
import com.example.data.remote.BandwidthTier
import com.example.data.remote.ConditionalCacheStore
import com.example.data.remote.LowBandwidthHttpClient
import com.example.data.remote.WeatherApiService
import com.example.data.remote.WorldClockRemoteSource
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AutomatedDataIngestionTest {

    @Test
    fun `bandwidth tier classification adapts payloads for data saver slow links and unmetered wifi`() {
        val saver = LowBandwidthHttpClient.evaluateBandwidthTier(
            context = null,
            dataSaverMode = true,
            isUnmeteredOverride = true,
            downstreamKbpsOverride = 100_000
        )
        assertEquals(BandwidthTier.LOW_BANDWIDTH_SAVER, saver)
        assertTrue(saver.compactWeatherPayload)
        assertEquals(0, saver.prefetchImageCount)
        assertTrue(saver.skipSecondaryNewsEnrichment)

        val slowLink = LowBandwidthHttpClient.evaluateBandwidthTier(
            context = null,
            dataSaverMode = false,
            isUnmeteredOverride = true,
            downstreamKbpsOverride = 900
        )
        assertEquals(BandwidthTier.LOW_BANDWIDTH_SAVER, slowLink)

        val metered = LowBandwidthHttpClient.evaluateBandwidthTier(
            context = null,
            dataSaverMode = false,
            isUnmeteredOverride = false,
            downstreamKbpsOverride = 15_000
        )
        assertEquals(BandwidthTier.METERED_ADAPTIVE, metered)
        assertFalse(metered.compactWeatherPayload)

        val unmetered = LowBandwidthHttpClient.evaluateBandwidthTier(
            context = null,
            dataSaverMode = false,
            isUnmeteredOverride = true,
            downstreamKbpsOverride = 80_000
        )
        assertEquals(BandwidthTier.UNMETERED_HIGH, unmetered)
        assertEquals(20, unmetered.maxNewsItems)
    }

    @Test
    fun `conditional cache store tracks ETag Last-Modified and 304 bandwidth savings`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = ConditionalCacheStore(context)
        store.clear()

        val feedUrl = "https://feeds.bbci.co.uk/news/world/rss.xml"
        store.recordFreshResponse(
            url = feedUrl,
            etag = "\"v42-etag\"",
            lastModified = "Wed, 09 Dec 2026 10:00:00 GMT",
            payloadBytes = 18_432
        )

        assertEquals("\"v42-etag\"", store.getEtag(feedUrl))
        assertEquals("Wed, 09 Dec 2026 10:00:00 GMT", store.getLastModified(feedUrl))
        assertEquals(18_432L, store.getLastPayloadBytes(feedUrl))

        val savedFirst = store.recordNotModified304(feedUrl)
        val savedSecond = store.recordNotModified304(feedUrl)
        assertEquals(18_432L, savedFirst)
        assertEquals(18_432L, savedSecond)

        val stats = store.stats()
        assertEquals(3, stats.totalRequests)
        assertEquals(2, stats.notModified304Hits)
        assertEquals(36_864L, stats.estimatedBytesSaved)

        store.clear()
        assertNull(store.getEtag(feedUrl))
        assertNull(store.getLastModified(feedUrl))
    }

    @Test
    fun `world clock remote source parses TimeAPI WorldTimeAPI and HTTP Date headers with drift clamping`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val clockSource = WorldClockRemoteSource(context)

        // 1. TimeAPI.io JSON parsing (UTC zone)
        val timeApiJson = """
            {
              "dateTime": "2026-12-09T12:00:00.123456",
              "timeZone": "UTC",
              "dstActive": false
            }
        """.trimIndent()
        val expectedUtcMs = 1796817600000L // 2026-12-09T12:00:00Z
        val timeApiResult = clockSource.parseTimeApiIoJson(
            body = timeApiJson,
            requestedZoneId = "UTC",
            deviceReferenceMillis = expectedUtcMs - 450L
        )
        assertTrue(timeApiResult.isSuccess)
        val snap1 = timeApiResult.getOrThrow()
        assertEquals("TimeAPI.io", snap1.providerName)
        assertEquals("UTC", snap1.zoneId)
        assertEquals(450L, snap1.clockDriftMillis)
        assertFalse(snap1.isDstActive)

        // 2. WorldTimeAPI.org JSON parsing + skew clamping when >24h off
        val worldTimeJson = """
            {
              "unixtime": 1796817600,
              "timezone": "Asia/Tokyo",
              "utc_offset": "+09:00",
              "dst": false
            }
        """.trimIndent()
        val normalResult = clockSource.parseWorldTimeApiJson(
            body = worldTimeJson,
            requestedZoneId = "Asia/Tokyo",
            deviceReferenceMillis = expectedUtcMs + 1200L
        )
        assertTrue(normalResult.isSuccess)
        assertEquals(-1200L, normalResult.getOrThrow().clockDriftMillis)
        assertEquals("UTC+09:00", normalResult.getOrThrow().utcOffsetLabel)

        val clampedResult = clockSource.parseWorldTimeApiJson(
            body = worldTimeJson,
            requestedZoneId = "Asia/Tokyo",
            deviceReferenceMillis = expectedUtcMs - (48L * 60L * 60L * 1000L)
        )
        assertTrue(clampedResult.isSuccess)
        assertEquals(0L, clampedResult.getOrThrow().clockDriftMillis)

        // 3. RFC 1123 HTTP Date header fallback
        val headerResult = clockSource.parseHttpDateHeader(
            dateHeader = "Wed, 09 Dec 2026 12:00:00 GMT",
            requestedZoneId = "Europe/London",
            deviceReferenceMillis = expectedUtcMs - 250L
        )
        assertTrue(headerResult.isSuccess)
        val snap3 = headerResult.getOrThrow()
        assertEquals("HTTP Date Time Sync", snap3.providerName)
        assertEquals(250L, snap3.clockDriftMillis)
    }

    @Test
    fun `weather api service parses compact low-bandwidth Open-Meteo and MET Norway failover payloads`() {
        val weatherService = WeatherApiService()
        val tokyoCountry = CountryInfo(
            code = "JP",
            name = "Japan",
            capitalCity = "Tokyo",
            zoneId = "Asia/Tokyo",
            latitude = 35.6762,
            longitude = 139.6503,
            newsLang = "en",
            flagEmoji = "🇯🇵"
        )

        // Compact payload omits hourly object to minimize mobile data usage
        val compactOpenMeteoJson = """
            {
              "current": {
                "temperature_2m": 16.4,
                "apparent_temperature": 15.8,
                "relative_humidity_2m": 62,
                "weather_code": 2,
                "wind_speed_10m": 11.5
              }
            }
        """.trimIndent()
        val parsedCompact = weatherService.parseOpenMeteoJson(compactOpenMeteoJson, tokyoCountry)
        assertTrue(parsedCompact.isSuccess)
        val entity = parsedCompact.getOrThrow()
        assertEquals("JP", entity.countryCode)
        assertEquals(16.4, entity.tempCelsius, 0.01)
        assertEquals(62, entity.humidityPct)
        assertEquals("", entity.hourlyTempsCsv)

        // MET Norway failover payload
        val metNorwayJson = """
            {
              "properties": {
                "timeseries": [
                  {
                    "data": {
                      "instant": {
                        "details": {
                          "air_temperature": 14.2,
                          "relative_humidity": 71.0,
                          "wind_speed": 4.0
                        }
                      },
                      "next_1_hours": {
                        "summary": {
                          "symbol_code": "partlycloudy_day"
                        }
                      }
                    }
                  }
                ]
              }
            }
        """.trimIndent()
        val parsedMet = weatherService.parseMetNorwayJson(metNorwayJson, tokyoCountry)
        assertTrue(parsedMet.isSuccess)
        val metEntity = parsedMet.getOrThrow()
        assertEquals(14.2, metEntity.tempCelsius, 0.01)
        assertEquals(71, metEntity.humidityPct)
        assertEquals(14.4, metEntity.windKph, 0.05)
    }

    @Test
    fun `weather radar remote source derives live wind pattern streamlines and Beaufort classifications`() {
        assertEquals("Calm / Light Air", com.example.data.remote.WeatherRadarRemoteSource.classifyBeaufortScale(3.0))
        assertEquals("Moderate Breeze (Beaufort 4-5)", com.example.data.remote.WeatherRadarRemoteSource.classifyBeaufortScale(24.0))
        assertEquals("Strong Gale (Beaufort 9)", com.example.data.remote.WeatherRadarRemoteSource.classifyBeaufortScale(58.0))
        assertEquals("NE", com.example.data.remote.WeatherRadarRemoteSource.compassFromBearing(45))
        assertEquals("W", com.example.data.remote.WeatherRadarRemoteSource.compassFromBearing(270))

        val us = com.example.data.local.CountryCatalog.byCode("US")
        val jp = com.example.data.local.CountryCatalog.byCode("JP")
        val usWeather = com.example.data.local.WeatherCacheEntity(
            countryCode = "US",
            cityName = us.capitalCity,
            latitude = us.latitude,
            longitude = us.longitude,
            tempCelsius = 21.0,
            feelsLikeCelsius = 22.0,
            conditionLabel = "Thunderstorm",
            weatherCode = 95,
            humidityPct = 82,
            windKph = 58.0,
            uvIndex = 6.0,
            hourlyTempsCsv = "20,21,21",
            severeAlertTitle = "High Wind & Thunderstorm Warning",
            severeAlertSeverity = "CRITICAL",
            fetchedAtMillis = System.currentTimeMillis()
        )
        val jpWeather = com.example.data.local.WeatherCacheEntity(
            countryCode = "JP",
            cityName = jp.capitalCity,
            latitude = jp.latitude,
            longitude = jp.longitude,
            tempCelsius = 17.5,
            feelsLikeCelsius = 17.0,
            conditionLabel = "Rain Showers",
            weatherCode = 61,
            humidityPct = 76,
            windKph = 26.0,
            uvIndex = 4.0,
            hourlyTempsCsv = "17,18,18",
            severeAlertTitle = null,
            severeAlertSeverity = null,
            fetchedAtMillis = System.currentTimeMillis()
        )
        val markers = com.example.data.remote.WeatherRadarRemoteSource.deriveStormAlertMarkers(
            activeCountry = us,
            activeWeather = usWeather,
            pinnedClocks = emptyList(),
            allWeather = listOf(usWeather, jpWeather)
        )
        val streamlines = com.example.data.remote.WeatherRadarRemoteSource.deriveGlobalWindVectorStreamlines(
            markers = markers,
            step = null
        )
        assertTrue(streamlines.isNotEmpty())
        assertTrue(streamlines.any { it.regionCode == "US" && it.isGaleOrJetStream })
    }

    @Test
    fun `smart meeting overlap engine computes multi-city overlap score and optimal UTC meeting window`() {
        val cities = listOf(
            com.example.data.local.CountryCatalog.byCode("US"),
            com.example.data.local.CountryCatalog.byCode("GB"),
            com.example.data.local.CountryCatalog.byCode("DE")
        )
        val refMs = 1796817600000L
        val bestMinutes = com.example.ui.components.MeetingOverlapEngine.findOptimalBaseMinutes(
            baseZoneId = "UTC",
            cities = cities,
            referenceEpochMillis = refMs
        )
        val evaluation = com.example.ui.components.MeetingOverlapEngine.evaluateMeetingSlot(
            baseZoneId = "UTC",
            baseMinutesOfDay = bestMinutes,
            cities = cities,
            referenceEpochMillis = refMs
        )
        assertEquals(3, evaluation.cityStatuses.size)
        assertTrue(evaluation.overlapScorePct >= 65)
    }

    @Test
    fun `low bandwidth http client applies tier timeouts and serves stale disk cache on server or network error`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cacheDir = java.io.File(context.cacheDir, "test_http_disk_cache_${System.nanoTime()}")
        val diskCache = okhttp3.Cache(cacheDir, 2L * 1024L * 1024L)
        val failNextCall = java.util.concurrent.atomic.AtomicBoolean(false)

        val serverSocket = java.net.ServerSocket(0, 10, java.net.InetAddress.getByName("127.0.0.1"))
        val serverThread = Thread {
            while (!serverSocket.isClosed) {
                val clientSock = runCatching { serverSocket.accept() }.getOrNull() ?: break
                runCatching {
                    clientSock.use { sock ->
                        val reader = sock.getInputStream().bufferedReader()
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                        }
                        val out = sock.getOutputStream()
                        if (failNextCall.get()) {
                            val errBody = "upstream down"
                            val resp = "HTTP/1.1 503 Service Unavailable\r\n" +
                                "Content-Type: text/plain\r\n" +
                                "Content-Length: ${errBody.toByteArray().size}\r\n" +
                                "Connection: close\r\n\r\n$errBody"
                            out.write(resp.toByteArray(Charsets.UTF_8))
                        } else {
                            val jsonBody = """{"ok":true,"temp":21.5}"""
                            val resp = "HTTP/1.1 200 OK\r\n" +
                                "Content-Type: application/json\r\n" +
                                "Cache-Control: public, max-age=300\r\n" +
                                "ETag: \"v1\"\r\n" +
                                "Content-Length: ${jsonBody.toByteArray().size}\r\n" +
                                "Connection: close\r\n\r\n$jsonBody"
                            out.write(resp.toByteArray(Charsets.UTF_8))
                        }
                        out.flush()
                    }
                }
            }
        }.apply { isDaemon = true; start() }

        try {
            val baseClient = okhttp3.OkHttpClient.Builder()
                .cache(diskCache)
                .build()

            val saverClient = LowBandwidthHttpClient.clientFor(BandwidthTier.LOW_BANDWIDTH_SAVER, baseClient)
            val highClient = LowBandwidthHttpClient.clientFor(BandwidthTier.UNMETERED_HIGH, baseClient)
            assertTrue(saverClient.readTimeoutMillis < highClient.readTimeoutMillis)
            assertTrue(saverClient.callTimeoutMillis < highClient.callTimeoutMillis)

            val store = ConditionalCacheStore(null)
            val testUrl = "http://127.0.0.1:${serverSocket.localPort}/weather/cached-fallback"
            val firstRes = LowBandwidthHttpClient.executeConditionalGet(
                url = testUrl,
                bandwidthTier = BandwidthTier.METERED_ADAPTIVE,
                httpClient = baseClient,
                store = store
            )
            assertTrue(firstRes is com.example.data.remote.ConditionalHttpResult.FreshContent)

            // Simulate HTTP 503 upstream failure -> must recover cached payload from disk cache
            failNextCall.set(true)
            val fallbackRes = LowBandwidthHttpClient.executeConditionalGet(
                url = testUrl,
                bandwidthTier = BandwidthTier.LOW_BANDWIDTH_SAVER,
                httpClient = baseClient,
                store = store
            )
            assertTrue(fallbackRes is com.example.data.remote.ConditionalHttpResult.FreshContent)
            val cachedContent = fallbackRes as com.example.data.remote.ConditionalHttpResult.FreshContent
            assertTrue(cachedContent.servedFromDiskCache)
            assertTrue(cachedContent.body.contains("21.5"))
        } finally {
            runCatching { serverSocket.close() }
            runCatching { serverThread.interrupt() }
            runCatching { diskCache.delete() }
        }
    }

    @Test
    fun `world clock remote source persists and loads per zone encrypted cache snapshots`() = kotlinx.coroutines.runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val timeApiJson = """
            {
              "dateTime": "2026-12-09T21:00:00.000",
              "timeZone": "Asia/Tokyo",
              "dstActive": false
            }
        """.trimIndent()
        val mockClient = okhttp3.OkHttpClient.Builder()
            .addInterceptor { chain ->
                okhttp3.Response.Builder()
                    .request(chain.request())
                    .protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(timeApiJson.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()
        val clockSource = WorldClockRemoteSource(
            context = context,
            clientProvider = { mockClient }
        )
        val fetched = clockSource.fetchAuthoritativeClock(
            zoneId = "Asia/Tokyo",
            lowBandwidthMode = false
        )
        assertTrue(fetched.isSuccess)
        val loadedTokyo = clockSource.loadCachedSnapshotForZone("Asia/Tokyo")
        assertEquals("Asia/Tokyo", loadedTokyo.zoneId)
        assertEquals("TimeAPI.io", loadedTokyo.providerName)
        assertTrue(loadedTokyo.syncedAtMillis > 0L)
    }
}


