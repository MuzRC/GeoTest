package com.muzrc.geotest.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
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
import android.service.quicksettings.TileService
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
import com.muzrc.geotest.data.model.RouteConfig
import com.muzrc.geotest.data.model.RouteLoopMode
import com.muzrc.geotest.state.MockStateStore
import com.muzrc.geotest.util.LocaleHelper
import com.muzrc.geotest.util.MockLocationHelper
import com.muzrc.geotest.util.NotificationChannels
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.random.Random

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
    private var activeRoute: RouteConfig? = null

    @Volatile
    private var currentIntervalMs: Long = MockLocationState.DEFAULT_INTERVAL_MS

    @Volatile
    private var currentAccuracyMeters: Float = MockLocationState.DEFAULT_ACCURACY_METERS

    @Volatile
    private var currentJitterEnabled: Boolean = false

    override fun onCreate() {
        super.onCreate()
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        appPreferences = AppPreferences(this)
        currentIntervalMs = appPreferences.getIntervalMs()
        currentAccuracyMeters = appPreferences.getAccuracyMeters()
        currentJitterEnabled = appPreferences.isJitterEnabled()
        NotificationChannels.createMockLocationChannel(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopMockingSession()
                return START_NOT_STICKY
            }

            ACTION_UPDATE_SETTINGS -> {
                val interval = intent.getLongExtra(EXTRA_INTERVAL_MS, currentIntervalMs)
                    .coerceIn(MockLocationState.MIN_INTERVAL_MS, MockLocationState.MAX_INTERVAL_MS)
                val accuracy = intent.getFloatExtra(EXTRA_ACCURACY, currentAccuracyMeters)
                    .coerceIn(0.5f, 100f)
                val jitter = intent.getBooleanExtra(EXTRA_JITTER_ENABLED, currentJitterEnabled)
                currentIntervalMs = interval
                currentAccuracyMeters = accuracy
                currentJitterEnabled = jitter
                appPreferences.setIntervalMs(interval)
                appPreferences.setAccuracyMeters(accuracy)
                appPreferences.setJitterEnabled(jitter)
                MockStateStore.updateLiveSettings(interval, accuracy, jitter)
                return if (currentPoint != null) START_REDELIVER_INTENT else START_NOT_STICKY
            }

            ACTION_UPDATE_LOCATION -> {
                val updatedPoint = extractGeoPoint(intent)
                if (updatedPoint == null) {
                    return if (currentPoint != null) START_REDELIVER_INTENT else START_NOT_STICKY
                }
                activeRoute = null
                currentPoint = updatedPoint
                currentAccuracyMeters = intent.getFloatExtra(EXTRA_ACCURACY, currentAccuracyMeters)
                    .coerceIn(0.5f, 100f)
                currentJitterEnabled = intent.getBooleanExtra(EXTRA_JITTER_ENABLED, currentJitterEnabled)
                appPreferences.saveLastPoint(updatedPoint)
                MockStateStore.updateTargetPoint(updatedPoint)
                return startMockingSession(
                    point = updatedPoint,
                    intervalMs = currentIntervalMs,
                    accuracyMeters = currentAccuracyMeters,
                    jitterEnabled = currentJitterEnabled,
                    route = null
                )
            }

            ACTION_START_ROUTE -> {
                val route = extractRouteConfig(intent)
                if (route == null) {
                    MockStateStore.setError(MockError.INVALID_COORDINATES)
                    stopSelf()
                    return START_NOT_STICKY
                }
                val interval = intent.getLongExtra(EXTRA_INTERVAL_MS, appPreferences.getIntervalMs())
                    .coerceIn(MockLocationState.MIN_INTERVAL_MS, MockLocationState.MAX_INTERVAL_MS)
                val accuracy = intent.getFloatExtra(EXTRA_ACCURACY, appPreferences.getAccuracyMeters())
                    .coerceIn(0.5f, 100f)
                val jitter = intent.getBooleanExtra(EXTRA_JITTER_ENABLED, appPreferences.isJitterEnabled())
                return startMockingSession(
                    point = route.pointA,
                    intervalMs = interval,
                    accuracyMeters = accuracy,
                    jitterEnabled = jitter,
                    route = route
                )
            }

            ACTION_START -> {
                val point = extractGeoPoint(intent)
                val interval = intent.getLongExtra(EXTRA_INTERVAL_MS, appPreferences.getIntervalMs())
                    .coerceIn(MockLocationState.MIN_INTERVAL_MS, MockLocationState.MAX_INTERVAL_MS)
                val accuracy = intent.getFloatExtra(EXTRA_ACCURACY, appPreferences.getAccuracyMeters())
                    .coerceIn(0.5f, 100f)
                val jitter = intent.getBooleanExtra(EXTRA_JITTER_ENABLED, appPreferences.isJitterEnabled())
                if (point == null) {
                    MockStateStore.setError(MockError.INVALID_COORDINATES)
                    stopSelf()
                    return START_NOT_STICKY
                }
                return startMockingSession(
                    point = point,
                    intervalMs = interval,
                    accuracyMeters = accuracy,
                    jitterEnabled = jitter,
                    route = null
                )
            }

            else -> {
                val fallbackPoint = currentPoint ?: appPreferences.getLastPoint()
                if (fallbackPoint == null) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                return startMockingSession(
                    point = fallbackPoint,
                    intervalMs = appPreferences.getIntervalMs(),
                    accuracyMeters = appPreferences.getAccuracyMeters(),
                    jitterEnabled = appPreferences.isJitterEnabled(),
                    route = null
                )
            }
        }
    }

    private fun startMockingSession(
        point: GeoPoint,
        intervalMs: Long,
        accuracyMeters: Float,
        jitterEnabled: Boolean,
        route: RouteConfig?
    ): Int {
        isStopping.set(false)
        activeRoute = route
        currentPoint = point
        currentIntervalMs = intervalMs
        currentAccuracyMeters = accuracyMeters
        currentJitterEnabled = jitterEnabled
        appPreferences.saveLastPoint(point)
        appPreferences.setIntervalMs(intervalMs)
        appPreferences.setAccuracyMeters(accuracyMeters)
        appPreferences.setJitterEnabled(jitterEnabled)

        val initialNotif = buildNotification(
            point = point,
            providers = emptySet(),
            isStarting = true,
            routeProgress = if (route != null) 0f else null,
            routeArrived = false
        )
        if (!promoteToForeground(initialNotif)) {
            MockStateStore.setError(MockError.SERVICE_START_FAILED, "Foreground service rejected")
            requestTileRefresh()
            stopSelf()
            return START_NOT_STICKY
        }

        if (!MockLocationHelper.hasLocationPermission(this)) {
            MockStateStore.setError(MockError.LOCATION_PERMISSION_MISSING)
            requestTileRefresh()
            stopSelfCleanly()
            return START_NOT_STICKY
        }

        if (!MockLocationHelper.isMockLocationAppSelected(this)) {
            MockStateStore.setError(MockError.MOCK_APP_NOT_SELECTED)
            requestTileRefresh()
            stopSelfCleanly()
            return START_NOT_STICKY
        }

        acquireWakeLock()
        MockStateStore.setStarting(point, intervalMs, accuracyMeters, jitterEnabled, route)
        requestTileRefresh()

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
                requestTileRefresh()
                stopMockingSessionInternal()
                return@launch
            }

            if (route == null) {
                runStaticLoop()
            } else {
                runRouteLoop(route)
            }
        }

        return START_REDELIVER_INTENT
    }

    private suspend fun runStaticLoop() = coroutineScope {
        var lastNotifiedProviders = emptySet<String>()
        var lastNotifiedPoint: GeoPoint? = null

        while (isActive && !isStopping.get()) {
            val baseTarget = currentPoint ?: break
            val (lat, lng, effAcc) = applyDriftIfEnabled(
                baseTarget.latitude,
                baseTarget.longitude,
                currentAccuracyMeters,
                currentJitterEnabled
            )
            val injected = injectIntoProviders(
                latitude = lat,
                longitude = lng,
                altitude = baseTarget.altitude,
                accuracy = effAcc,
                speedMps = 0.0f,
                bearingDeg = 0.0f
            )
            if (injected.isEmpty()) {
                MockStateStore.setError(MockError.PROVIDER_ERROR, "No mock providers accepted location")
                requestTileRefresh()
                stopMockingSessionInternal()
                return@coroutineScope
            }

            MockStateStore.markInjected(
                point = baseTarget,
                providers = injected,
                intervalMs = currentIntervalMs,
                accuracyMeters = currentAccuracyMeters,
                jitterEnabled = currentJitterEnabled,
                isRouteActive = false
            )

            if (injected != lastNotifiedProviders || baseTarget != lastNotifiedPoint) {
                updateNotification(buildNotification(baseTarget, injected, isStarting = false))
                lastNotifiedProviders = injected
                lastNotifiedPoint = baseTarget
                requestTileRefresh()
            }

            delay(currentIntervalMs)
        }
    }

    private suspend fun runRouteLoop(route: RouteConfig) = coroutineScope {
        val totalDistance = MockLocationHelper.haversineMeters(
            route.pointA.latitude,
            route.pointA.longitude,
            route.pointB.latitude,
            route.pointB.longitude
        )
        if (totalDistance < 1.0) {
            currentPoint = route.pointB
            activeRoute = null
            runStaticLoop()
            return@coroutineScope
        }

        val speedMps = (route.speedKmh / 3.6).toFloat().coerceAtLeast(0.5f)
        var traveled = 0.0
        var forward = true
        var arrived = false
        var lastTickMs = SystemClock.elapsedRealtime()
        var lastNotifyMs = 0L
        var lastBearing = MockLocationHelper.bearingDegrees(
            route.pointA.latitude,
            route.pointA.longitude,
            route.pointB.latitude,
            route.pointB.longitude
        )

        while (isActive && !isStopping.get()) {
            val nowMs = SystemClock.elapsedRealtime()
            val dtSec = ((nowMs - lastTickMs) / 1000.0).coerceIn(0.0, 5.0)
            lastTickMs = nowMs

            if (!arrived) {
                val delta = speedMps * dtSec
                if (forward) {
                    traveled += delta
                    if (traveled >= totalDistance) {
                        when (route.loopMode) {
                            RouteLoopMode.STOP_AT_END -> {
                                traveled = totalDistance
                                arrived = true
                            }
                            RouteLoopMode.PING_PONG -> {
                                traveled = totalDistance
                                forward = false
                            }
                            RouteLoopMode.LOOP -> {
                                traveled = 0.0
                            }
                        }
                    }
                } else {
                    traveled -= delta
                    if (traveled <= 0.0) {
                        traveled = 0.0
                        forward = true
                    }
                }
            }

            val progress = (traveled / totalDistance).toFloat().coerceIn(0f, 1f)
            val baseLat = route.pointA.latitude + (route.pointB.latitude - route.pointA.latitude) * progress
            val baseLng = route.pointA.longitude + (route.pointB.longitude - route.pointA.longitude) * progress
            val destPoint = if (forward) route.pointB else route.pointA
            val remaining = if (arrived) {
                0.0
            } else {
                MockLocationHelper.haversineMeters(baseLat, baseLng, destPoint.latitude, destPoint.longitude)
            }

            if (!arrived) {
                lastBearing = MockLocationHelper.bearingDegrees(
                    baseLat,
                    baseLng,
                    destPoint.latitude,
                    destPoint.longitude
                )
            }

            val activePoint = GeoPoint(
                latitude = baseLat,
                longitude = baseLng,
                altitude = 0.0,
                accuracyMeters = currentAccuracyMeters,
                label = if (arrived) route.pointB.label else route.pointA.label
            )
            currentPoint = activePoint

            val (lat, lng, effAcc) = applyDriftIfEnabled(
                baseLat,
                baseLng,
                currentAccuracyMeters,
                currentJitterEnabled
            )
            val effectiveSpeed = if (arrived) 0.0f else speedMps

            val injected = injectIntoProviders(
                latitude = lat,
                longitude = lng,
                altitude = 0.0,
                accuracy = effAcc,
                speedMps = effectiveSpeed,
                bearingDeg = lastBearing
            )
            if (injected.isEmpty()) {
                MockStateStore.setError(MockError.PROVIDER_ERROR, "No mock providers accepted location")
                requestTileRefresh()
                stopMockingSessionInternal()
                return@coroutineScope
            }

            MockStateStore.markInjected(
                point = activePoint,
                providers = injected,
                intervalMs = currentIntervalMs,
                accuracyMeters = currentAccuracyMeters,
                jitterEnabled = currentJitterEnabled,
                isRouteActive = true,
                routePointA = route.pointA,
                routePointB = route.pointB,
                routeSpeedKmh = if (arrived) 0f else route.speedKmh,
                routeLoopMode = route.loopMode,
                routeProgress = progress,
                routeDistanceRemainingMeters = remaining,
                routeArrived = arrived
            )

            if (nowMs - lastNotifyMs >= 1000L || arrived) {
                lastNotifyMs = nowMs
                updateNotification(
                    buildNotification(
                        point = activePoint,
                        providers = injected,
                        isStarting = false,
                        routeProgress = progress,
                        routeArrived = arrived
                    )
                )
                requestTileRefresh()
            }

            delay(currentIntervalMs)
        }
    }

    private fun applyDriftIfEnabled(
        baseLat: Double,
        baseLng: Double,
        baseAccuracy: Float,
        jitterEnabled: Boolean
    ): Triple<Double, Double, Float> {
        if (!jitterEnabled) {
            return Triple(baseLat, baseLng, baseAccuracy.coerceAtLeast(0.5f))
        }
        val radius = Random.nextDouble(0.4, MockLocationState.DEFAULT_JITTER_RADIUS_METERS)
        val bearing = Random.nextDouble(0.0, 2.0 * PI)
        val (dLat, dLng) = MockLocationHelper.offsetPoint(baseLat, baseLng, radius, bearing)
        val wobble = 1.0f + ((Random.nextFloat() - 0.5f) * 0.25f)
        val effAcc = (baseAccuracy * wobble).coerceAtLeast(0.5f)
        return Triple(dLat, dLng, effAcc)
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
            } catch (e: Exception) {
                lastError = e.message
            }
        }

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

    private suspend fun injectIntoProviders(
        latitude: Double,
        longitude: Double,
        altitude: Double,
        accuracy: Float,
        speedMps: Float,
        bearingDeg: Float
    ): Set<String> = providerMutex.withLock {
        val succeeded = LinkedHashSet<String>()
        val nowMs = System.currentTimeMillis()
        val elapsedNanos = SystemClock.elapsedRealtimeNanos()

        for (provider in registeredTestProviders.toList()) {
            val mockLoc = createMockLocation(
                provider = provider,
                lat = latitude,
                lng = longitude,
                alt = altitude,
                acc = accuracy,
                spd = speedMps,
                brg = bearingDeg,
                timeMs = nowMs,
                elapsedNanos = elapsedNanos
            )
            try {
                locationManager.setTestProviderLocation(provider, mockLoc)
                succeeded.add(provider)
            } catch (_: SecurityException) {
                registeredTestProviders.remove(provider)
            } catch (_: IllegalArgumentException) {
                try {
                    addTestProviderCompat(provider)
                    locationManager.setTestProviderEnabled(provider, true)
                    locationManager.setTestProviderLocation(provider, mockLoc)
                    succeeded.add(provider)
                } catch (_: Exception) {
                    registeredTestProviders.remove(provider)
                }
            } catch (_: Exception) {
            }
        }

        if (fusedMockModeEnabled) {
            val fusedLoc = createMockLocation(
                provider = LocationManager.GPS_PROVIDER,
                lat = latitude,
                lng = longitude,
                alt = altitude,
                acc = accuracy,
                spd = speedMps,
                brg = bearingDeg,
                timeMs = nowMs,
                elapsedNanos = elapsedNanos
            )
            try {
                fusedLocationClient.setMockLocation(fusedLoc).await()
                succeeded.add(PROVIDER_FUSED)
            } catch (_: SecurityException) {
                fusedMockModeEnabled = false
            } catch (_: Exception) {
            }
        }

        succeeded
    }

    private fun createMockLocation(
        provider: String,
        lat: Double,
        lng: Double,
        alt: Double,
        acc: Float,
        spd: Float,
        brg: Float,
        timeMs: Long,
        elapsedNanos: Long
    ): Location {
        return Location(provider).apply {
            latitude = lat
            longitude = lng
            altitude = alt
            accuracy = acc.coerceAtLeast(0.5f)
            speed = spd.coerceAtLeast(0.0f)
            bearing = brg
            time = timeMs
            elapsedRealtimeNanos = elapsedNanos
            verticalAccuracyMeters = maxOf(1.0f, acc * 0.5f)
            speedAccuracyMetersPerSecond = 0.2f
            bearingAccuracyDegrees = 2.0f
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
        activeRoute = null
        injectionJob?.cancel()
        injectionJob = null
        serviceScope.launch {
            cleanupProviders()
            MockStateStore.setStopped()
            requestTileRefresh()
            releaseWakeLock()
            stopSelfCleanly()
        }
    }

    private suspend fun stopMockingSessionInternal() {
        if (!isStopping.compareAndSet(false, true)) return
        activeRoute = null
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

    private fun requestTileRefresh() {
        try {
            TileService.requestListeningState(
                this,
                ComponentName(this, GeoTestTileService::class.java)
            )
        } catch (_: Exception) {
        }
    }

    private fun buildNotification(
        point: GeoPoint,
        providers: Set<String>,
        isStarting: Boolean,
        routeProgress: Float? = null,
        routeArrived: Boolean = false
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

        val title = when {
            routeArrived -> localized.getString(R.string.route_notif_arrived)
            routeProgress != null -> localized.getString(
                R.string.route_notif_title,
                (routeProgress * 100f).toInt().coerceIn(0, 100)
            )
            point.label.isNotBlank() -> localized.getString(R.string.mock_notif_title_named, point.label)
            else -> localized.getString(R.string.mock_notif_title)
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
            .addAction(0, localized.getString(R.string.mock_notif_action_stop), stopPendingIntent)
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

    private fun extractRouteConfig(intent: Intent): RouteConfig? {
        val latA = intent.getDoubleExtra(EXTRA_LAT_A, Double.NaN)
        val lngA = intent.getDoubleExtra(EXTRA_LNG_A, Double.NaN)
        val latB = intent.getDoubleExtra(EXTRA_LAT_B, Double.NaN)
        val lngB = intent.getDoubleExtra(EXTRA_LNG_B, Double.NaN)
        if (!MockLocationHelper.isValidCoordinate(latA, lngA) ||
            !MockLocationHelper.isValidCoordinate(latB, lngB)
        ) {
            return null
        }
        val speedKmh = intent.getFloatExtra(EXTRA_ROUTE_SPEED_KMH, 30f).coerceIn(1f, 200f)
        val loopMode = RouteLoopMode.fromId(intent.getStringExtra(EXTRA_ROUTE_LOOP_MODE))
        return RouteConfig(
            pointA = GeoPoint(latA, lngA, label = intent.getStringExtra(EXTRA_LABEL_A).orEmpty()),
            pointB = GeoPoint(latB, lngB, label = intent.getStringExtra(EXTRA_LABEL_B).orEmpty()),
            speedKmh = speedKmh,
            loopMode = loopMode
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
        activeRoute = null
        injectionJob?.cancel()
        cleanupProvidersSync()
        releaseWakeLock()
        if (MockStateStore.state.value.isRunning) {
            MockStateStore.setStopped()
        }
        requestTileRefresh()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.muzrc.geotest.action.START_MOCK"
        const val ACTION_START_ROUTE = "com.muzrc.geotest.action.START_ROUTE"
        const val ACTION_UPDATE_LOCATION = "com.muzrc.geotest.action.UPDATE_MOCK_LOCATION"
        const val ACTION_UPDATE_SETTINGS = "com.muzrc.geotest.action.UPDATE_SETTINGS"
        const val ACTION_STOP = "com.muzrc.geotest.action.STOP_MOCK"

        const val EXTRA_LATITUDE = "extra_latitude"
        const val EXTRA_LONGITUDE = "extra_longitude"
        const val EXTRA_ALTITUDE = "extra_altitude"
        const val EXTRA_ACCURACY = "extra_accuracy"
        const val EXTRA_JITTER_ENABLED = "extra_jitter_enabled"
        const val EXTRA_LABEL = "extra_label"
        const val EXTRA_INTERVAL_MS = "extra_interval_ms"

        const val EXTRA_LAT_A = "extra_lat_a"
        const val EXTRA_LNG_A = "extra_lng_a"
        const val EXTRA_LABEL_A = "extra_label_a"
        const val EXTRA_LAT_B = "extra_lat_b"
        const val EXTRA_LNG_B = "extra_lng_b"
        const val EXTRA_LABEL_B = "extra_label_b"
        const val EXTRA_ROUTE_SPEED_KMH = "extra_route_speed_kmh"
        const val EXTRA_ROUTE_LOOP_MODE = "extra_route_loop_mode"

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
