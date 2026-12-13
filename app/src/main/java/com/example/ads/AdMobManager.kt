package com.example.ads

import android.app.Activity
import android.content.Context
import android.os.Build
import android.util.Log
import com.example.BuildConfig
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

private const val ADS_TAG = "TriGlobeAdMob"

/**
 * Centralized Google AdMob configuration for TriGlobe.
 * Production builds (!BuildConfig.DEBUG) serve the live publisher IDs below;
 * debug builds automatically resolve to Google's official test ad units to protect
 * the publisher account from invalid-traffic policy violations.
 */
object AdMobConfig {
    const val DEVELOPER_WEBSITE_URL = "https://niharbhuyan.github.io"
    const val PRIVACY_POLICY_URL = "https://sites.google.com/view/triglobe-privacy-policy/home"
    const val PRIVACY_CONTACT_EMAIL = "niharbhuyan@gmail.com"
    const val APP_ADS_TXT_URL = "https://niharbhuyan.github.io/app-ads.txt"
    const val APP_ADS_TXT_LINE = "google.com, pub-4880243637225183, DIRECT, f08c47fec0942fa0"
    const val PUBLISHER_ID = "pub-4880243637225183"
    const val APP_ID = "ca-app-pub-4880243637225183~3607182751"

    // Production Ad Unit IDs
    const val PROD_BANNER_PULSE = "ca-app-pub-4880243637225183/2892866883"
    const val PROD_BANNER_EXPLORE = "ca-app-pub-4880243637225183/7454306304"
    const val PROD_BANNER_SAVED = "ca-app-pub-4880243637225183/7842600373"
    const val PROD_INTERSTITIAL_ARTICLE = "ca-app-pub-4880243637225183/9912948682"
    const val PROD_REWARDED_INSIGHT = "ca-app-pub-4880243637225183/6320976002"
    const val PROD_BANNER_STUDIO_CONTROL = "ca-app-pub-4880243637225183/7559529340"

    // Official Google AdMob Test Unit IDs (used automatically in debug builds)
    private const val TEST_BANNER = "ca-app-pub-3940256099942544/9214589741"
    private const val TEST_INTERSTITIAL = "ca-app-pub-3940256099942544/1033173712"
    private const val TEST_REWARDED = "ca-app-pub-3940256099942544/5224354917"

    fun bannerForRoute(route: String): String {
        if (BuildConfig.DEBUG) return TEST_BANNER
        return when (route) {
            "pulse" -> PROD_BANNER_PULSE
            "explore" -> PROD_BANNER_EXPLORE
            "saved" -> PROD_BANNER_SAVED
            else -> PROD_BANNER_STUDIO_CONTROL
        }
    }

    fun interstitialUnitId(): String =
        if (BuildConfig.DEBUG) TEST_INTERSTITIAL else PROD_INTERSTITIAL_ARTICLE

    fun rewardedUnitId(): String =
        if (BuildConfig.DEBUG) TEST_REWARDED else PROD_REWARDED_INSIGHT
}

object AdMobManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val initialized = AtomicBoolean(false)
    private val isLoadingInterstitial = AtomicBoolean(false)
    private val isLoadingRewarded = AtomicBoolean(false)
    private val _isSdkInitialized = MutableStateFlow(false)
    val isSdkInitialized: StateFlow<Boolean> = _isSdkInitialized.asStateFlow()

    @Volatile
    private var interstitialAd: InterstitialAd? = null

    @Volatile
    private var rewardedAd: RewardedAd? = null

    private val articleOpenCounter = AtomicInteger(0)
    private val lastInterstitialShownMillis = AtomicLong(0L)

    // Frequency cap: never more than 1 interstitial every 3 minutes & every 4 article opens
    private const val INTERSTITIAL_COOLDOWN_MS = 3L * 60L * 1000L
    private const val ARTICLE_OPENS_BEFORE_INTERSTITIAL = 4

    /**
     * In debug builds running on virtual emulators (Cuttlefish/AVD), Android System WebView
     * lacks a signed Chrome variations seed and emits Chromium loader errors on initialization.
     * Release builds and all physical devices always initialize and serve AdMob normally.
     */
    fun shouldSkipAdsOnDebugEmulator(): Boolean {
        if (!BuildConfig.DEBUG) return false
        val fingerprint = Build.FINGERPRINT.orEmpty()
        val model = Build.MODEL.orEmpty()
        val manufacturer = Build.MANUFACTURER.orEmpty()
        val brand = Build.BRAND.orEmpty()
        val device = Build.DEVICE.orEmpty()
        val product = Build.PRODUCT.orEmpty()
        val hardware = Build.HARDWARE.orEmpty()
        return fingerprint.startsWith("generic") ||
            fingerprint.startsWith("unknown") ||
            fingerprint.contains("emulator", ignoreCase = true) ||
            model.contains("google_sdk", ignoreCase = true) ||
            model.contains("Emulator", ignoreCase = true) ||
            model.contains("Android SDK built for", ignoreCase = true) ||
            model.contains("Cuttlefish", ignoreCase = true) ||
            manufacturer.contains("Genymotion", ignoreCase = true) ||
            (brand.startsWith("generic") && device.startsWith("generic")) ||
            product == "google_sdk" ||
            product.contains("sdk_gphone", ignoreCase = true) ||
            product.contains("emulator", ignoreCase = true) ||
            product.contains("cuttlefish", ignoreCase = true) ||
            product.startsWith("cf_") ||
            hardware.contains("goldfish", ignoreCase = true) ||
            hardware.contains("ranchu", ignoreCase = true) ||
            hardware.contains("cutf_cvm", ignoreCase = true)
    }

    fun initializeAsync(context: Context) {
        if (shouldSkipAdsOnDebugEmulator()) {
            Log.d(ADS_TAG, "Skipping MobileAds WebView initialization on debug emulator preview")
            return
        }
        if (!initialized.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        scope.launch {
            runCatching {
                MobileAds.initialize(appContext) {
                    _isSdkInitialized.value = true
                    Log.d(ADS_TAG, "Google Mobile Ads SDK initialized (debug=${BuildConfig.DEBUG})")
                    preloadInterstitial(appContext)
                    preloadRewarded(appContext)
                }
            }.onFailure { err ->
                Log.w(ADS_TAG, "MobileAds initialization skipped: ${err.message}")
            }
        }
    }

    fun preloadInterstitial(context: Context) {
        if (shouldSkipAdsOnDebugEmulator() || !_isSdkInitialized.value) return
        if (interstitialAd != null || !isLoadingInterstitial.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        val request = AdRequest.Builder().build()
        mainScope.launch {
            runCatching {
                InterstitialAd.load(
                    appContext,
                    AdMobConfig.interstitialUnitId(),
                    request,
                    object : InterstitialAdLoadCallback() {
                        override fun onAdLoaded(ad: InterstitialAd) {
                            isLoadingInterstitial.set(false)
                            interstitialAd = ad
                            Log.d(ADS_TAG, "Interstitial ad preloaded")
                        }

                        override fun onAdFailedToLoad(error: LoadAdError) {
                            isLoadingInterstitial.set(false)
                            interstitialAd = null
                            Log.d(ADS_TAG, "Interstitial load skipped: ${error.message}")
                        }
                    }
                )
            }.onFailure {
                isLoadingInterstitial.set(false)
            }
        }
    }

    fun preloadRewarded(context: Context) {
        if (shouldSkipAdsOnDebugEmulator() || !_isSdkInitialized.value) return
        if (rewardedAd != null || !isLoadingRewarded.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        val request = AdRequest.Builder().build()
        mainScope.launch {
            runCatching {
                RewardedAd.load(
                    appContext,
                    AdMobConfig.rewardedUnitId(),
                    request,
                    object : RewardedAdLoadCallback() {
                        override fun onAdLoaded(ad: RewardedAd) {
                            isLoadingRewarded.set(false)
                            rewardedAd = ad
                            Log.d(ADS_TAG, "Rewarded ad preloaded")
                        }

                        override fun onAdFailedToLoad(error: LoadAdError) {
                            isLoadingRewarded.set(false)
                            rewardedAd = null
                            Log.d(ADS_TAG, "Rewarded load skipped: ${error.message}")
                        }
                    }
                )
            }.onFailure {
                isLoadingRewarded.set(false)
            }
        }
    }

    /**
     * Records an article open and shows a frequency-capped interstitial when eligible and online.
     * Never blocks reading if an ad isn't loaded or while offline/Data Saver is active.
     */
    fun onArticleOpened(activity: Activity?, isOnline: Boolean, dataSaverMode: Boolean) {
        if (activity == null || !isOnline || dataSaverMode) return
        val count = articleOpenCounter.incrementAndGet()
        if (count % ARTICLE_OPENS_BEFORE_INTERSTITIAL != 0) return

        val now = System.currentTimeMillis()
        if (now - lastInterstitialShownMillis.get() < INTERSTITIAL_COOLDOWN_MS) return

        val ad = interstitialAd ?: run {
            preloadInterstitial(activity)
            return
        }

        lastInterstitialShownMillis.set(now)
        interstitialAd = null
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                preloadInterstitial(activity)
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                preloadInterstitial(activity)
            }
        }
        runCatching { ad.show(activity) }
    }

    fun showRewardedAd(
        activity: Activity?,
        onRewardEarned: () -> Unit,
        onUnavailable: () -> Unit = {}
    ) {
        if (activity == null) {
            onUnavailable()
            return
        }
        val ad = rewardedAd
        if (ad == null) {
            preloadRewarded(activity)
            onUnavailable()
            return
        }
        rewardedAd = null
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                preloadRewarded(activity)
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                preloadRewarded(activity)
            }
        }
        runCatching {
            ad.show(activity) { onRewardEarned() }
        }.onFailure {
            onUnavailable()
        }
    }
}
