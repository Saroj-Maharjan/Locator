package com.sawrose.locator.core.location

import com.sawrose.locator.core.location.permissions.PermissionState
import com.sawrose.locator.core.model.Location
import kotlinx.coroutines.flow.Flow

interface Locator {
    val locationUpdates: Flow<Location>
    suspend fun getCurrentLocation(): Location?
    fun checkPermission(): PermissionState
    fun isLocationEnabled(): Boolean
}
