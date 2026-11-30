package com.sawrose.locator.core.model

import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class LocationConfigTest {

    @Test
    fun defaultConfigIsValid() {
        val config = LocationConfig()
        config.validate()
        assertFalse(config.allowBackgroundLocationUpdates)
        assertFalse(config.enableMotionSensor)
    }

    @Test
    fun invalidIntervalThrows() {
        assertFailsWith<IllegalArgumentException> {
            LocationConfig(intervalMillis = 0L).validate()
        }
        assertFailsWith<IllegalArgumentException> {
            LocationConfig(intervalMillis = -1L).validate()
        }
    }

    @Test
    fun invalidMinUpdateIntervalThrows() {
        assertFailsWith<IllegalArgumentException> {
            LocationConfig(minUpdateIntervalMillis = -1L).validate()
        }
    }

    @Test
    fun invalidMinDistanceThrows() {
        assertFailsWith<IllegalArgumentException> {
            LocationConfig(minDistanceMeters = -0.1f).validate()
        }
    }

    @Test
    fun backgroundNotificationValidation() {
        LocationConfig(allowBackgroundLocationUpdates = true).validate()

        assertFailsWith<IllegalArgumentException> {
            LocationConfig(
                allowBackgroundLocationUpdates = true,
                notification = NotificationConfig(channelId = ""),
            ).validate()
        }
        assertFailsWith<IllegalArgumentException> {
            LocationConfig(
                allowBackgroundLocationUpdates = true,
                notification = NotificationConfig(channelName = " "),
            ).validate()
        }
        assertFailsWith<IllegalArgumentException> {
            LocationConfig(
                allowBackgroundLocationUpdates = true,
                notification = NotificationConfig(notificationId = 0),
            ).validate()
        }
    }
}
