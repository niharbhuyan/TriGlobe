# TriGlobe v1.0 (Version Code 1) — Release Notes

## Google Play Console "What's New" (Under 500 Characters)

```text
<en-US>
Welcome to TriGlobe 1.0 — Global Intelligence Across Time, Sky, and Story:
• World News & Offline Reader: Curated global headlines with local offline caching.
• AI Bullet Summaries: Instant 3-bullet article takeaways, translation & 360° fact matrices.
• Live Community Polls: Real-time voting & percentage feedback inside news stories.
• 24h Weather Radar & Storm Alerts: Interactive map with 24-hour precipitation scrubber.
• World Clocks & Biometric Sync: Multi-timezone converter & secure cloud profile sync.
</en-US>
```

## Full Release Notes (Changelog)

### 1. World News Feed & Offline Local Caching
- Real-time global news feed spanning 195+ countries and key categories (World, Technology, Business, Environment, Weather, Science, Health, Sports) with instant search and tag filtering.
- Full offline article snapshots and personal notes powered by a local Room database (`CachedArticleEntity`) and automated background `WorkManager` synchronization.

### 2. Firebase AI Logic & Concise Bullet Summaries
- Automatic 3-bullet article summaries rendered directly inside feed cards via Firebase AI Logic (Gemini).
- Multi-perspective 360° Fact Matrix, one-tap translation, daily executive briefings, and text-to-speech audio radio playback.

### 3. Real-Time Community Voting Polls (Cloud Firestore)
- Interactive voting polls embedded directly inside world news cards and the article reader.
- Powered by atomic Cloud Firestore transactions with live animated community percentage bars, vote switching, and Google Sign-In verification.

### 4. Interactive Weather Radar & 24-Hour Timeline Scrubber
- Google Maps integration with live RainViewer precipitation radar and infrared satellite tile layers.
- Animated 24-hour precipitation timeline scrubber (`-24h` to `Now`) with storm advection tracking, adjustable playback speed (`1x`, `2x`, `4x`), intensity sparkline, and severe storm alert markers.

### 5. Synchronized World Clock Dashboard & Time Conversion
- Customizable multi-timezone world clock dashboard with live solar phase indicators, 7-day forecasts, and cross-timezone time conversion tools.

### 6. Secure Authentication & Biometric Lock
- Google Sign-In via Android Credential Manager alongside biometric authentication (fingerprint and face unlock) and cloud-synced user preferences, bookmarks, and saved locations.
