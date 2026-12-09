# TriGlobe v1.0.1 (Version Code 2) — Release Notes

## Google Play Console "What's New" (Under 500 Characters)

```text
<en-US>
What's New in TriGlobe 1.0.1:
• Live Radar & Wind Patterns: Google Maps precipitation radar + global wind streamlines & Beaufort telemetry with 60s auto-updates.
• Auto-Ingestion & 304 Cache: Immediate parallel sync for News, Weather & World Clocks with low-bandwidth ETag caching.
• Smart Meeting & Watchlist Suite: Multi-city overlap planner, quiet-hours alerts, trip packing boards & live poll trends.
• Security & MFA Hardening: Biometric + RFC 6238 TOTP MFA, 4-tier RBAC & APK SHA-1 key binding.
</en-US>
```

## Full Release Notes (Changelog)

### 1. Google Maps Live Precipitation Radar & Global Wind Pattern Overlays
- Native Google Maps integration with live RainViewer Doppler precipitation radar and infrared satellite `TileOverlay` layers plus an interactive 4K Doppler fallback canvas.
- Real-time planetary wind pattern streamlines and directional arrowheads (`Polyline` overlays) combining live Open-Meteo regional wind telemetry with Trade Winds, Westerlies, and Jet Stream corridors.
- Live Beaufort wind scale classification, compass bearing telemetry bar, 24-hour precipitation timeline scrubber (`-24h` to `Now` to `+6h`), and automatic 60-second live radar refresh.

### 2. Automated Multi-API Data Ingestion & Low-Bandwidth Offline Caching
- Parallel immediate-upon-receipt ingestion engine (`AutomatedDataIngestionEngine`) pulling World News RSS, Open-Meteo / MET Norway failover weather, and authoritative TimeAPI.io / WorldTimeAPI world clock drift telemetry concurrently without head-of-line blocking.
- HTTP conditional revalidation (`If-None-Match` ETag / `If-Modified-Since` `304 Not Modified`) and adaptive payload sizing (`BandwidthTier`) for low-bandwidth networks.

### 3. Auto-Updating Productivity & Intelligence Suite
- **Smart Meeting & Overlap Planner**: Multi-city working-hour overlap calculator across 2–5 global cities with interactive 24-hour heatmap, one-tap optimal slot finder, and Android Calendar invite export.
- **Severe Weather & Breaking Watchlist Alerts**: Multi-country watchlist with automatic push notifications and Home Time-Zone Quiet Hours enforcement.
- **Poll Insights & Regional Sentiment Trends**: Real-time community voting aggregation filterable by topic and active region.
- **Collaborative Trip & Team Boards**: Weather-driven 7-day packing checklist generator, pinned destination clocks, and local news clippings.
- **Auto-Synced Android Home Screen Widget**: Automatic Glance/AppWidget refresh immediately upon weather or headline ingestion receipt.

### 4. Enterprise Authentication, MFA, RBAC & API Key Security Attestation
- OAuth 2.0 Google Sign-In via Android `CredentialManager`, Class 3 Hardware Biometric authentication (`BiometricPrompt.CryptoObject`), and RFC 6238 TOTP / SMS Multi-Factor Authentication (MFA) with brute-force lockout protection and automatic background idle re-lock.
- 4-Tier Role-Based Access Control (`GUEST_OFFLINE`, `AUTHENTICATED_READER`, `REGIONAL_ANALYST`, `GLOBAL_ADMIN`) and runtime APK `SHA-1` / `SHA-256` package-binding attestation for Google Maps API key restrictions.
