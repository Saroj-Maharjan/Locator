package com.sawrose.locator.core.location.permissions.exceptions

/** Define an exception that is related to permissions */
sealed class PermissionException(
    message: String,
) : Throwable(message)

/**
 * Permission is missing, and it is required for the operation.
 * */
class PermissionMissingException(
    permission: String,
) : PermissionException(
        "Permission $permission is required for this operation",
    )

/**
 * Error while requesting a permission.
 *
 * @param message: The error message
 * @param permission: The permission that failed to request
 * */
class PermissionRequestException(
    message: String,
    permission: String = "Location",
) : PermissionException(
        "Failed to request $permission permission: due to $message",
    )

/**
 * The user has denied the permission.
 *
 * @param permission: The permission that is denied
 * */
class PermissionDeniedException(
    permission: String = "location",
) : PermissionException(
        "Permission $permission is denied",
    )

/**
 * The user has denied the permission forever.
 *
 * @param permission: The permission that is denied forever
 * */
class PermissionDeniedForeverException(
    permission: String = "location",
) : PermissionException(
        "Permission $permission is denied forever",
    )

/**
 * Location services are disabled on the device.
 */
class LocationDisabledException(
    message: String = "Location services are disabled",
) : Exception(message)
