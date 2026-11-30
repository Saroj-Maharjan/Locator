package com.sawrose.locator.core.model

data class Location(
    val coordinates: Coordinates,
    val accuracy: Float? = null,
    val altitude: Double? = null,
    val speed: Float? = null,
    val bearing: Float? = null,
    val timestampMillis: Long = 0L,
)
