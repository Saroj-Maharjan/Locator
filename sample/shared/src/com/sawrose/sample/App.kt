package com.sawrose.sample

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sawrose.locator.core.logging.Logging
import com.sawrose.locator.core.model.Location
import com.sawrose.locator.core.model.LocationPriority
import com.sawrose.locator.locator
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

@Composable
fun App() {
    val scope = rememberCoroutineScope()
    val platformLocator = remember {
        locator {
            logging {
                level = Logging.Level.Events
                identifier = "SampleApp"
            }
            config {
                priority = LocationPriority.HighAccuracy
                intervalMillis = 5_000L
                minUpdateIntervalMillis = 2_000L
                minDistanceMeters = 0f
                allowBackgroundLocationUpdates = false
                enableMotionSensor = false
            }
        }
    }

    var isTracking by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Idle") }
    var latestLocation by remember { mutableStateOf<Location?>(null) }

    LaunchedEffect(isTracking) {
        if (!isTracking) return@LaunchedEffect
        try {
            status = "Listening for location updates..."
            platformLocator.locationUpdates.collect { loc ->
                latestLocation = loc
                status = "Location updates active"
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            status = "Error: ${t.message}"
            isTracking = false
        }
    }

    MaterialTheme {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "Locator Sample",
                    style = MaterialTheme.typography.headlineMedium,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(text = status)
                latestLocation?.let { loc ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(text = "Lat: ${loc.coordinates.latitude}, Lng: ${loc.coordinates.longitude}")
                    Text(text = "Accuracy: ${loc.accuracy ?: "-"} m | Speed: ${loc.speed ?: "-"} m/s")
                    Text(text = "Timestamp: ${loc.timestampMillis}")
                }
                Spacer(modifier = Modifier.height(24.dp))
                Button(
                    onClick = {
                        if (isTracking) {
                            isTracking = false
                            status = "Stopped"
                        } else {
                            isTracking = true
                        }
                    },
                ) {
                    Text(if (isTracking) "Stop Location Updates" else "Start Location Updates")
                }
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = {
                        scope.launch {
                            try {
                                status = "Fetching current location..."
                                val current = platformLocator.getCurrentLocation()
                                if (current != null) {
                                    latestLocation = current
                                    status = "Current location fetched"
                                } else {
                                    status = "Current location unavailable"
                                }
                            } catch (t: Throwable) {
                                if (t is CancellationException) throw t
                                status = "Error: ${t.message}"
                            }
                        }
                    },
                ) {
                    Text("Get Current Location")
                }
            }
        }
    }
}
