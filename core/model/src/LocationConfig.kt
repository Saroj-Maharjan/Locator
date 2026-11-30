package com.sawrose.locator.core.model

typealias LocationConfigBuilder = LocationConfig.() -> Unit

enum class LocationPriority {
    HighAccuracy,
    BalancedPower,
    LowPower,
    Passive,
}

data class NotificationConfig(
    var channelId: String = "locator_location_channel",
    var channelName: String = "Location Updates",
    var title: String = "Location tracking active",
    var text: String = "Updating your location in the background",
    var notificationId: Int = 1001,
    var smallIconRes: Int? = null,
)

data class LocationConfig(
    var priority: LocationPriority = LocationPriority.HighAccuracy,
    var intervalMillis: Long = 5_000L,
    var minUpdateIntervalMillis: Long = 2_000L,
    var minDistanceMeters: Float = 0f,
    var allowBackgroundLocationUpdates: Boolean = false,
    var enableMotionSensor: Boolean = false,
    var notification: NotificationConfig = NotificationConfig(),
) {
    fun notification(init: NotificationConfig.() -> Unit) {
        notification.apply(init)
    }

    fun validate() {
        require(intervalMillis > 0L) { "intervalMillis must be > 0" }
        require(minUpdateIntervalMillis >= 0L) { "minUpdateIntervalMillis must be >= 0" }
        require(minDistanceMeters >= 0f) { "minDistanceMeters must be >= 0" }
        if (allowBackgroundLocationUpdates) {
            require(notification.channelId.isNotBlank()) { "notification.channelId must not be blank" }
            require(notification.channelName.isNotBlank()) { "notification.channelName must not be blank" }
            require(notification.notificationId != 0) { "notification.notificationId must be non-zero" }
        }
    }
}
