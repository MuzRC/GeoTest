package com.muzrc.geotest.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Criteria
import android.location.Location
import android.location.LocationManager
import android.location.provider.ProviderProperties
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.muzrc.geotest.MainActivity
import com.muzrc.geotest.R
import com.muzrc.geotest.data.local.AppPreferences
import com.muzrc.geotest.data.model.GeoPoint
import com.muzrc.geotest.data.model.MockError
import com.muzrc.geotest.data.model.MockLocationState
import com.muzrc.geotest.state.MockStateStore
import com.muzrc.geotest.util.LocaleHelper
import com.muzrc.geotest.util.MockLocationHelper
import com.muzrc.geotest.util.NotificationChannels
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import java.util.concurrent.atomic.AtomicBoolean

class MockLocationService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val providerMutex = Mutex()
    private val isStopping = AtomicBoolean(false)

    private lateinit var locationManager: LocationManager
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var appPreferences: AppPreferences

    private var wakeLock: PowerManager.WakeLock? = null
    private var injectionJob: Job? = null

    private val registeredTestProviders = LinkedHashSet<String>()
    private var fusedMockModeEnabled = false

    @Volatile
    private var currentPoint: GeoPoint? = null

    @Volatile
    private var currentIntervalMs: Long = MockLocationState.DEFAULT_INTERVAL_MS

    override fun onCreate() {
        super.onCreate()
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        appPreferences = AppPreferences(this)
        NotificationChannels.createMockLocationChannel(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopMockingSession()
                return START_NOT_STICKY
            }

            ACTION_UPDATE_LOCATION -> {
                val updatedPoint = extractGeoPoint(intent)
                if (updatedPoint == null) {
                    return if (currentPoint != null) START_REDELIVER_INTENT else START_NOT_STICKY
                }
                currentPoint = updatedPoint
                appPreferences.saveLastPoint(updatedPoint)
                MockStateStore.updateTargetPoint(updatedPoint)
                if (injectionJob?.isActive == true) {
                    serviceScope.launch {
                        injectCurrentPointSafely(updatedPoint)
                    }
                    return START_REDELIVER_INTENT
                } else {
                    return startMockingSession(updatedPoint, currentIntervalMs)
                }
            }

            ACTION_START -> {
                val point = extractGeoPoint(intent)
                val interval = intent.getLongExtra(
                    EXTRA_INTERVAL_MS,
                    appPreferences.getIntervalMs()
                ).coerceIn(
                    MockLocationState.MIN_INTERVAL_MS,
                    MockLocationState.MAX_INTERVAL_MS
                )
                if (point == null) {
                    MockStateStore.setError(MockError.INVALID_COORDINATES)
                    stopSelf()
                    return START_NOT_STICKY
                }
                return startMockingSession(point, interval)
            }

            else -> {
                // Defensive recovery if system redelivers null intent
                val fallbackPoint = currentPoint ?: appPreferences.getLastPoint()
                if (fallbackPoint == null) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                return startMockingSession(fallbackPoint, appPreferences.getIntervalMs())
            }
        }
    }

    private fun startMockingSession(point: GeoPoint, intervalMs: Long): Int {
        isStopping.set(false)
        currentPoint = point
        currentIntervalMs = intervalMs
        appPreferences.saveLastPoint(point)
        appPreferences.setIntervalMs(intervalMs)

        // Immediately promote to foreground to satisfy Android 12–15 startForeground contract
        val initialNotif = buildNotification(point, emptySet(), isStarting = true)
        if (!promoteToForeground(initialNotif)) {
            MockStateStore.setError(MockError.SERVICE_START_FAILED, "Foreground service rejected")
            stopSelf()
            return START_NOT_STICKY
        }

        if (!MockLocationHelper.hasLocationPermission(this)) {
            MockStateStore.setError(MockError.LOCATION_PERMISSION_MISSING)
            stopSelfCleanly()
            return START_NOT_STICKY
        }

        if (!MockLocationHelper.isMockLocationAppSelected(this)) {
            MockStateStore.setError(MockError.MOCK_APP_NOT_SELECTED)
            stopSelfCleanly()
            return START_NOT_STICKY
        }

        acquireWakeLock()
        MockStateStore.setStarting(point, intervalMs)

        injectionJob?.cancel()
        injectionJob = serviceScope.launch {
            val initResult = setupProviders()
            if (initResult.activeProviders.isEmpty()) {
                val errorType = if (initResult.sawSecurityException) {
                    MockError.MOCK_APP_NOT_SELECTED
                } else {
                    MockError.PROVIDER_ERROR
                }
                MockStateStore.setError(errorType, initResult.lastErrorMessage)
                stopMockingSessionInternal()
                return@launch
            }

            var lastNotifiedProviders = emptySet<String>()
            var lastNotifiedPoint: GeoPoint? = null

            while (isActive && !isStopping.get()) {
                val target = currentPoint ?: break
                val injectedProviders = injectIntoProviders(target)
                if (injectedProviders.isEmpty()) {
                    MockStateStore.setError(MockError.PROVIDER_ERROR, "No mock providers accepted location")
                    stopMockingSessionInternal()
                    return@launch
                }

                MockStateStore.markInjected(target, injectedProviders, currentIntervalMs)
                if (injectedProviders != lastNotifiedProviders || target != lastNotifiedPoint) {
                    updateNotification(buildNotification(target, injectedProviders, isStarting = false))
                    lastNotifiedProviders = injectedProviders
                    lastNotifiedPoint = target
                }

                delay(currentIntervalMs)
            }
        }

        return START_REDELIVER_INTENT
    }

    private suspend fun injectCurrentPointSafely(point: GeoPoint) {
        if (isStopping.get()) return
        val injectedProviders = injectIntoProviders(point)
        if (injectedProviders.isNotEmpty()) {
            MockStateStore.markInjected(point, injectedProviders, currentIntervalMs)
            updateNotification(buildNotification(point, injectedProviders, isStarting = false))
        }
    }

    private data class ProviderSetupResult(
        val activeProviders: Set<String>,
        val sawSecurityException: Boolean,
        val lastErrorMessage: String?
    )

    private suspend fun setupProviders(): ProviderSetupResult = providerMutex.withLock {
        val active = LinkedHashSet<String>()
        var sawSecurity = false
        var lastError: String? = null

        // 1. Android LocationManager providers (GPS + Network)
        for (provider in TARGET_LM_PROVIDERS) {
            try {
                removeTestProviderUnsafe(provider)
                addTestProviderCompat(provider)
                locationManager.setTestProviderEnabled(provider, true)
                registeredTestProviders.add(provider)
                active.add(provider)
            } catch (e: SecurityException) {
                sawSecurity = true
                lastError = e.message
            } catch (e: IllegalArgumentException) {
                lastError = e.message
            } catch (e: Exception) {
                lastError = e.message
            }
        }

        // 2. Google Play Services FusedLocationProviderClient
        try {
            fusedLocationClient.setMockMode(true).await()
            fusedMockModeEnabled = true
            active.add(PROVIDER_FUSED)
        } catch (e: SecurityException) {
            sawSecurity = true
            lastError = e.message
            fusedMockModeEnabled = false
        } catch (e: Exception) {
            lastError = e.message
            fusedMockModeEnabled = false
        }

        ProviderSetupResult(active, sawSecurity, lastError)
    }

    private suspend fun injectIntoProviders(point: GeoPoint): Set<String> = providerMutex.withLock {
        val succeeded = LinkedHashSet<String>()
        val nowMs = System.currentTimeMillis()
        val elapsedNanos = SystemClock.elapsedRealtimeNanos()

        for (provider in registeredTestProviders.toList()) {
            val mockLoc = createMockLocation(provider, point, nowMs, elapsedNanos)
            try {
                locationManager.setTestProviderLocation(provider, mockLoc)
                succeeded.add(provider)
            } catch (_: SecurityException) {
                registeredTestProviders.remove(provider)
            } catch (_: IllegalArgumentException) {
                // Provider may have been dropped externally; attempt one quick re-registration
                try {
                    addTestProviderCompat(provider)
                    locationManager.setTestProviderEnabled(provider, true)
                    locationManager.setTestProviderLocation(provider, mockLoc)
                    succeeded.add(provider)
                } catch (_: Exception) {
                    registeredTestProviders.remove(provider)
                }
            } catch (_: Exception) {
                // Keep trying remaining providers
            }
        }

        if (fusedMockModeEnabled) {
            val fusedLoc = createMockLocation(
                LocationManager.GPS_PROVIDER,
                point,
                nowMs,
                elapsedNanos
            )
            try {
                fusedLocationClient.setMockLocation(fusedLoc).await()
                succeeded.add(PROVIDER_FUSED)
            } catch (_: SecurityException) {
                fusedMockModeEnabled = false
            } catch (_: Exception) {
                // Keep running if LocationManager providers still work
            }
        }

        succeeded
    }

    private fun createMockLocation(
        provider: String,
        point: GeoPoint,
        timeMs: Long,
        elapsedNanos: Long
    ): Location {
        return Location(provider).apply {
            latitude = point.latitude
            longitude = point.longitude
            altitude = point.altitude
            accuracy = point.accuracyMeters.coerceAtLeast(0.5f)
            speed = 0.0f
            bearing = 0.0f
            time = timeMs
            elapsedRealtimeNanos = elapsedNanos
            verticalAccuracyMeters = 1.0f
            speedAccuracyMetersPerSecond = 0.1f
            bearingAccuracyDegrees = 1.0f
        }
    }

    private fun addTestProviderCompat(provider: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val props = ProviderProperties.Builder()
                .setHasNetworkRequirement(false)
                .setHasSatelliteRequirement(false)
                .setHasCellRequirement(false)
                .setHasMonetaryCost(false)
                .setHasAltitudeSupport(true)
                .setHasSpeedSupport(true)
                .setHasBearingSupport(true)
                .setPowerUsage(ProviderProperties.POWER_USAGE_LOW)
                .setAccuracy(ProviderProperties.ACCURACY_FINE)
                .build()
            locationManager.addTestProvider(provider, props)
        } else {
            @Suppress("DEPRECATION")
            locationManager.addTestProvider(
                provider,
                false,
                false,
                false,
                false,
                true,
                true,
                true,
                Criteria.POWER_LOW,
                Criteria.ACCURACY_FINE
            )
        }
    }

    private fun removeTestProviderUnsafe(provider: String) {
        try {
            locationManager.setTestProviderEnabled(provider, false)
        } catch (_: Exception) {
        }
        try {
            locationManager.removeTestProvider(provider)
        } catch (_: Exception) {
        }
    }

    private suspend fun cleanupProviders() = providerMutex.withLock {
        for (provider in registeredTestProviders.toList()) {
            removeTestProviderUnsafe(provider)
        }
        registeredTestProviders.clear()

        if (fusedMockModeEnabled) {
            try {
                fusedLocationClient.setMockMode(false).await()
            } catch (_: Exception) {
            } finally {
                fusedMockModeEnabled = false
            }
        }
    }

    private fun cleanupProvidersSync() {
        for (provider in TARGET_LM_PROVIDERS) {
            if (registeredTestProviders.contains(provider)) {
                removeTestProviderUnsafe(provider)
            }
        }
        registeredTestProviders.clear()
        if (fusedMockModeEnabled) {
            try {
                fusedLocationClient.setMockMode(false)
            } catch (_: Exception) {
            }
            fusedMockModeEnabled = false
        }
    }

    private fun stopMockingSession() {
        if (!isStopping.compareAndSet(false, true)) return
        injectionJob?.cancel()
        injectionJob = null
        serviceScope.launch {
            cleanupProviders()
            MockStateStore.setStopped()
            releaseWakeLock()
            stopSelfCleanly()
        }
    }

    private suspend fun stopMockingSessionInternal() {
        if (!isStopping.compareAndSet(false, true)) return
        cleanupProviders()
        releaseWakeLock()
        stopSelfCleanly()
    }

    private fun stopSelfCleanly() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun promoteToForeground(notification: Notification): Boolean {
        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        } else {
            0
        }
        return try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgType)
            true
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalStateException) {
            false
        }
    }

    private fun updateNotification(notification: Notification) {
        if (!MockLocationHelper.hasNotificationPermission(this)) return
        try {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
        }
    }

    private fun buildNotification(
        point: GeoPoint,
        providers: Set<String>,
        isStarting: Boolean
    ): Notification {
        val localized = LocaleHelper.wrapContext(this, appPreferences.getLanguage())

        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            REQ_OPEN_APP,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, MockLocationService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            REQ_STOP_MOCK,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (point.label.isNotBlank()) {
            localized.getString(R.string.mock_notif_title_named, point.label)
        } else {
            localized.getString(R.string.mock_notif_title)
        }

        val coords = MockLocationHelper.formatCoordinates(point.latitude, point.longitude, decimals = 5)
        val body = when {
            isStarting -> localized.getString(R.string.mock_notif_starting)
            providers.isNotEmpty() -> localized.getString(
                R.string.mock_notif_text_coords_providers,
                coords,
                providers.joinToString("+") { it.uppercase() }
            )
            else -> localized.getString(R.string.mock_notif_text_coords, coords)
        }

        return NotificationCompat.Builder(this, NotificationChannels.MOCK_LOCATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_pin)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPendingIntent)
            .addAction(
                0,
                localized.getString(R.string.mock_notif_action_stop),
                stopPendingIntent
            )
            .build()
    }

    private fun extractGeoPoint(intent: Intent): GeoPoint? {
        if (!intent.hasExtra(EXTRA_LATITUDE) || !intent.hasExtra(EXTRA_LONGITUDE)) {
            return null
        }
        val lat = intent.getDoubleExtra(EXTRA_LATITUDE, Double.NaN)
        val lng = intent.getDoubleExtra(EXTRA_LONGITUDE, Double.NaN)
        if (!MockLocationHelper.isValidCoordinate(lat, lng)) {
            return null
        }
        val alt = intent.getDoubleExtra(EXTRA_ALTITUDE, 0.0).takeIf { it.isFinite() } ?: 0.0
        val acc = intent.getFloatExtra(EXTRA_ACCURACY, 1.0f).takeIf { it.isFinite() } ?: 1.0f
        val label = intent.getStringExtra(EXTRA_LABEL).orEmpty()
        return GeoPoint(
            latitude = lat,
            longitude = lng,
            altitude = alt,
            accuracyMeters = acc.coerceAtLeast(0.5f),
            label = label
        )
    }

    private fun acquireWakeLock() {
        val current = wakeLock
        if (current != null && current.isHeld) return
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        val lock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKELOCK_TAG).apply {
            setReferenceCounted(false)
            acquire(MAX_WAKELOCK_MS)
        }
        wakeLock = lock
    }

    private fun releaseWakeLock() {
        try {
            val lock = wakeLock
            if (lock != null && lock.isHeld) {
                lock.release()
            }
        } catch (_: Exception) {
        } finally {
            wakeLock = null
        }
    }

    override fun onDestroy() {
        isStopping.set(true)
        injectionJob?.cancel()
        cleanupProvidersSync()
        releaseWakeLock()
        if (MockStateStore.state.value.isRunning) {
            MockStateStore.setStopped()
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.muzrc.geotest.action.START_MOCK"
        const val ACTION_UPDATE_LOCATION = "com.muzrc.geotest.action.UPDATE_MOCK_LOCATION"
        const val ACTION_STOP = "com.muzrc.geotest.action.STOP_MOCK"

        const val EXTRA_LATITUDE = "extra_latitude"
        const val EXTRA_LONGITUDE = "extra_longitude"
        const val EXTRA_ALTITUDE = "extra_altitude"
        const val EXTRA_ACCURACY = "extra_accuracy"
        const val EXTRA_LABEL = "extra_label"
        const val EXTRA_INTERVAL_MS = "extra_interval_ms"

        const val PROVIDER_FUSED = "fused"
        private val TARGET_LM_PROVIDERS = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER
        )

        private const val NOTIFICATION_ID = 2001
        private const val REQ_OPEN_APP = 101
        private const val REQ_STOP_MOCK = 102
        private const val WAKELOCK_TAG = "GeoTest::MockLocationWakeLock"
        private const val MAX_WAKELOCK_MS = 12L * 60L * 60L * 1000L
    }
}
