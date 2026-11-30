package com.sawrose.locator.core.location

import com.sawrose.locator.core.location.permissions.PermissionState
import com.sawrose.locator.core.location.permissions.exceptions.LocationDisabledException
import com.sawrose.locator.core.location.permissions.exceptions.PermissionDeniedException
import com.sawrose.locator.core.location.permissions.exceptions.PermissionDeniedForeverException
import com.sawrose.locator.core.logging.Logger
import com.sawrose.locator.core.logging.Logging
import com.sawrose.locator.core.model.Coordinates
import com.sawrose.locator.core.model.Location
import com.sawrose.locator.core.model.LocationConfig
import com.sawrose.locator.core.model.LocationPriority
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.CoreLocation.CLLocation
import platform.CoreLocation.CLLocationAccuracy
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.CLLocationManagerDelegateProtocol
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedAlways
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedWhenInUse
import platform.CoreLocation.kCLAuthorizationStatusDenied
import platform.CoreLocation.kCLAuthorizationStatusNotDetermined
import platform.CoreLocation.kCLAuthorizationStatusRestricted
import platform.CoreLocation.kCLDistanceFilterNone
import platform.CoreLocation.kCLLocationAccuracyBest
import platform.CoreLocation.kCLLocationAccuracyHundredMeters
import platform.CoreLocation.kCLLocationAccuracyKilometer
import platform.CoreLocation.kCLLocationAccuracyThreeKilometers
import platform.CoreMotion.CMMotionActivityManager
import platform.Foundation.NSError
import platform.Foundation.NSOperationQueue
import platform.Foundation.timeIntervalSince1970
import platform.darwin.NSObject
import kotlin.coroutines.resume

@OptIn(ExperimentalForeignApi::class)
class AppleLocator(
    logging: Logging = Logging(),
    private val config: LocationConfig = LocationConfig(),
) : Locator {

    private val logger = Logger(logging, tag = "AppleLocator")

    override fun checkPermission(): PermissionState {
        val status = CLLocationManager().authorizationStatus
        return when (status) {
            kCLAuthorizationStatusAuthorizedAlways -> PermissionState.GRANTED
            kCLAuthorizationStatusAuthorizedWhenInUse ->
                if (config.allowBackgroundLocationUpdates) PermissionState.DENIED else PermissionState.GRANTED
            kCLAuthorizationStatusNotDetermined -> PermissionState.NOT_REQUESTED
            kCLAuthorizationStatusDenied,
            kCLAuthorizationStatusRestricted,
            -> PermissionState.DENIED_FOREVER
            else -> PermissionState.DENIED
        }
    }

    override fun isLocationEnabled(): Boolean = CLLocationManager.locationServicesEnabled()

    private fun requireAuthorizedAndEnabled() {
        when (checkPermission()) {
            PermissionState.GRANTED -> Unit
            PermissionState.DENIED_FOREVER -> throw PermissionDeniedForeverException()
            PermissionState.NOT_REQUESTED,
            PermissionState.DENIED,
            -> throw PermissionDeniedException()
        }
        if (!isLocationEnabled()) {
            throw LocationDisabledException()
        }
    }

    private fun desiredAccuracy(): CLLocationAccuracy = when (config.priority) {
        LocationPriority.HighAccuracy -> kCLLocationAccuracyBest
        LocationPriority.BalancedPower -> kCLLocationAccuracyHundredMeters
        LocationPriority.LowPower -> kCLLocationAccuracyKilometer
        LocationPriority.Passive -> kCLLocationAccuracyThreeKilometers
    }

    override val locationUpdates: Flow<Location> = callbackFlow {
        config.validate()
        requireAuthorizedAndEnabled()

        val locationManager = CLLocationManager().apply {
            desiredAccuracy = this@AppleLocator.desiredAccuracy()
            distanceFilter =
                if (config.minDistanceMeters > 0f) config.minDistanceMeters.toDouble() else kCLDistanceFilterNone
            allowsBackgroundLocationUpdates = config.allowBackgroundLocationUpdates
            pausesLocationUpdatesAutomatically = !config.allowBackgroundLocationUpdates
        }

        val delegate = object : NSObject(), CLLocationManagerDelegateProtocol {
            override fun locationManager(manager: CLLocationManager, didUpdateLocations: List<*>) {
                val clLocation = didUpdateLocations.lastOrNull() as? CLLocation ?: return
                trySend(clLocation.toModel())
            }

            override fun locationManager(manager: CLLocationManager, didFailWithError: NSError) {
                logger.error { message = "Location update failed: ${didFailWithError.localizedDescription}" }
            }
        }
        locationManager.delegate = delegate
        // Start updates immediately on collect, then let CoreMotion pause/resume on stationary/moving.
        locationManager.startUpdatingLocation()

        val motionActivityManager = CMMotionActivityManager()
        var isMonitoringMotion = false
        if (config.enableMotionSensor) {
            if (CMMotionActivityManager.isActivityAvailable()) {
                isMonitoringMotion = true
                motionActivityManager.startActivityUpdatesToQueue(NSOperationQueue.mainQueue) { activity ->
                    if (activity != null &&
                        (activity.walking || activity.running || activity.automotive || activity.cycling) &&
                        !activity.stationary
                    ) {
                        locationManager.startUpdatingLocation()
                    } else if (activity?.stationary == true) {
                        locationManager.stopUpdatingLocation()
                    }
                }
            } else {
                logger.warn {
                    message = "Motion activity unavailable; keeping continuous location updates"
                }
            }
        }

        awaitClose {
            if (isMonitoringMotion) {
                motionActivityManager.stopActivityUpdates()
            }
            locationManager.stopUpdatingLocation()
            locationManager.delegate = null
        }
    }.buffer(capacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    override suspend fun getCurrentLocation(): Location? {
        requireAuthorizedAndEnabled()

        return suspendCancellableCoroutine { cont ->
            val locationManager = CLLocationManager().apply {
                desiredAccuracy = this@AppleLocator.desiredAccuracy()
            }
            var isResumed = false
            var retainedDelegate: CLLocationManagerDelegateProtocol? = null

            val delegate = object : NSObject(), CLLocationManagerDelegateProtocol {
                override fun locationManager(manager: CLLocationManager, didUpdateLocations: List<*>) {
                    if (isResumed) return
                    isResumed = true
                    manager.delegate = null
                    retainedDelegate = null
                    val clLocation = didUpdateLocations.lastOrNull() as? CLLocation
                    if (cont.isActive) {
                        cont.resume(clLocation?.toModel())
                    }
                }

                override fun locationManager(manager: CLLocationManager, didFailWithError: NSError) {
                    logger.error { message = "Failed to get current location: ${didFailWithError.localizedDescription}" }
                    if (isResumed) return
                    isResumed = true
                    manager.delegate = null
                    retainedDelegate = null
                    if (cont.isActive) {
                        cont.resume(null)
                    }
                }
            }

            retainedDelegate = delegate
            locationManager.delegate = delegate
            cont.invokeOnCancellation {
                isResumed = true
                locationManager.stopUpdatingLocation()
                locationManager.delegate = null
                retainedDelegate = null
            }
            locationManager.requestLocation()
        }
    }

    private fun CLLocation.toModel(): Location {
        val coords = coordinate.useContents { Coordinates(latitude, longitude) }
        return Location(
            coordinates = coords,
            accuracy = horizontalAccuracy.toFloat().takeIf { it >= 0f },
            altitude = altitude,
            speed = speed.toFloat().takeIf { it >= 0f },
            bearing = course.toFloat().takeIf { it >= 0f },
            timestampMillis = (timestamp.timeIntervalSince1970 * 1000.0).toLong(),
        )
    }
}
