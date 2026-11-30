package com.sawrose.locator.core.location

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import com.google.android.gms.location.ActivityRecognition
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionRequest
import com.google.android.gms.location.ActivityTransitionResult
import com.google.android.gms.location.DetectedActivity
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.sawrose.locator.core.location.permissions.PermissionState
import com.sawrose.locator.core.location.permissions.exceptions.LocationDisabledException
import com.sawrose.locator.core.location.permissions.exceptions.PermissionDeniedException
import com.sawrose.locator.core.logging.Logger
import com.sawrose.locator.core.logging.Logging
import com.sawrose.locator.core.model.Coordinates
import com.sawrose.locator.core.model.Location
import com.sawrose.locator.core.model.LocationConfig
import com.sawrose.locator.core.model.LocationPriority
import com.sawrose.locator.tools.ContextProvider
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

class AndroidLocator(
    logging: Logging = Logging(),
    private val config: LocationConfig = LocationConfig(),
    private val context: Context = ContextProvider.getInstance().context,
) : Locator {

    private val logger = Logger(logging, tag = "AndroidLocator")

    private val fusedLocationClient by lazy {
        LocationServices.getFusedLocationProviderClient(context)
    }

    private val activityRecognitionClient by lazy {
        ActivityRecognition.getClient(context)
    }

    override fun checkPermission(): PermissionState {
        val hasForeground =
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                ) == PackageManager.PERMISSION_GRANTED

        if (!hasForeground) return PermissionState.DENIED

        if (config.allowBackgroundLocationUpdates && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val hasBackground = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_BACKGROUND_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasBackground) return PermissionState.DENIED
        }

        return PermissionState.GRANTED
    }

    override fun isLocationEnabled(): Boolean {
        val locationManager = context.getSystemService<LocationManager>()
        checkNotNull(locationManager) { "Location Manager is not found in the device" }
        return locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
            locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
    }

    private fun hasActivityRecognitionPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACTIVITY_RECOGNITION,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    private fun androidPriority(): Int = when (config.priority) {
        LocationPriority.HighAccuracy -> Priority.PRIORITY_HIGH_ACCURACY
        LocationPriority.BalancedPower -> Priority.PRIORITY_BALANCED_POWER_ACCURACY
        LocationPriority.LowPower -> Priority.PRIORITY_LOW_POWER
        LocationPriority.Passive -> Priority.PRIORITY_PASSIVE
    }

    override val locationUpdates: Flow<Location> = callbackFlow {
        config.validate()
        if (checkPermission() != PermissionState.GRANTED) {
            throw PermissionDeniedException()
        }
        if (!isLocationEnabled()) {
            throw LocationDisabledException()
        }

        if (config.allowBackgroundLocationUpdates) {
            LocationForegroundService.start(context, config.notification)
        }

        var locationCallback: LocationCallback? = null
        var activityReceiver: BroadcastReceiver? = null
        var activityPendingIntent: PendingIntent? = null

        @SuppressLint("MissingPermission")
        fun startFusedUpdates() {
            if (locationCallback != null) return
            val request = LocationRequest.Builder(androidPriority(), config.intervalMillis)
                .setMinUpdateIntervalMillis(config.minUpdateIntervalMillis)
                .setMinUpdateDistanceMeters(config.minDistanceMeters)
                .build()

            val callback = object : LocationCallback() {
                override fun onLocationResult(result: LocationResult) {
                    val lastLocation = result.lastLocation ?: return
                    trySend(lastLocation.toModel())
                }
            }
            locationCallback = callback
            fusedLocationClient.requestLocationUpdates(request, callback, Looper.getMainLooper())
        }

        fun stopFusedUpdates() {
            val callback = locationCallback ?: return
            fusedLocationClient.removeLocationUpdates(callback)
            locationCallback = null
        }

        @SuppressLint("MissingPermission")
        fun startMotionMonitoring() {
            if (!hasActivityRecognitionPermission()) {
                logger.warn {
                    message = "ACTIVITY_RECOGNITION permission not granted; keeping continuous location updates"
                }
                return
            }

            val transitions = listOf(
                DetectedActivity.STILL,
                DetectedActivity.WALKING,
                DetectedActivity.RUNNING,
                DetectedActivity.ON_BICYCLE,
                DetectedActivity.IN_VEHICLE,
            ).map { activityType ->
                ActivityTransition.Builder()
                    .setActivityType(activityType)
                    .setActivityTransition(ActivityTransition.ACTIVITY_TRANSITION_ENTER)
                    .build()
            }

            val request = ActivityTransitionRequest(transitions)
            val action = "${context.packageName}.ACTION_ACTIVITY_TRANSITION"

            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    if (!ActivityTransitionResult.hasResult(intent)) return
                    val result = ActivityTransitionResult.extractResult(intent) ?: return
                    for (event in result.transitionEvents) {
                        if (event.transitionType != ActivityTransition.ACTIVITY_TRANSITION_ENTER) continue
                        when (event.activityType) {
                            DetectedActivity.STILL -> stopFusedUpdates()
                            DetectedActivity.WALKING,
                            DetectedActivity.RUNNING,
                            DetectedActivity.ON_BICYCLE,
                            DetectedActivity.IN_VEHICLE,
                            -> startFusedUpdates()
                        }
                    }
                }
            }

            ContextCompat.registerReceiver(
                context,
                receiver,
                IntentFilter(action),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            activityReceiver = receiver

            val mutableFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                0,
                Intent(action).setPackage(context.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or mutableFlag,
            )
            activityPendingIntent = pendingIntent

            activityRecognitionClient.requestActivityTransitionUpdates(request, pendingIntent)
                .addOnFailureListener { e ->
                    logger.warn {
                        message = "Activity transition updates unavailable (${e.message}); keeping continuous location updates"
                    }
                }
        }

        // Start updates immediately on collect, then let motion gating pause/resume on STILL/moving.
        startFusedUpdates()
        if (config.enableMotionSensor) {
            startMotionMonitoring()
        }

        awaitClose {
            activityPendingIntent?.let { pendingIntent ->
                if (hasActivityRecognitionPermission()) {
                    @SuppressLint("MissingPermission")
                    activityRecognitionClient.removeActivityTransitionUpdates(pendingIntent)
                }
                activityPendingIntent = null
            }
            activityReceiver?.let { receiver ->
                try {
                    context.unregisterReceiver(receiver)
                } catch (_: IllegalArgumentException) {
                }
                activityReceiver = null
            }
            stopFusedUpdates()
            if (config.allowBackgroundLocationUpdates) {
                LocationForegroundService.stop(context)
            }
        }
    }.buffer(capacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    @SuppressLint("MissingPermission")
    override suspend fun getCurrentLocation(): Location? {
        if (checkPermission() != PermissionState.GRANTED) {
            throw PermissionDeniedException()
        }
        if (!isLocationEnabled()) {
            throw LocationDisabledException()
        }

        val cts = CancellationTokenSource()
        return suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { cts.cancel() }
            fusedLocationClient.getCurrentLocation(androidPriority(), cts.token)
                .addOnSuccessListener { location ->
                    if (cont.isActive) {
                        cont.resume(location?.toModel())
                    }
                }
                .addOnFailureListener { e ->
                    logger.error(e) { message = "Failed to get current location: ${e.message}" }
                    if (cont.isActive) {
                        cont.resume(null)
                    }
                }
        }
    }

    private fun android.location.Location.toModel(): Location = Location(
        coordinates = Coordinates(latitude, longitude),
        accuracy = if (hasAccuracy()) accuracy else null,
        altitude = if (hasAltitude()) altitude else null,
        speed = if (hasSpeed()) speed else null,
        bearing = if (hasBearing()) bearing else null,
        timestampMillis = time,
    )
}
