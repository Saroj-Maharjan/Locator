package com.sawrose.locator

import com.sawrose.locator.core.location.Locator
import com.sawrose.locator.core.logging.LoggingBuilder
import com.sawrose.locator.core.model.LocationConfigBuilder

expect class LocatorBuilder internal constructor() {

    fun logging(init: LoggingBuilder)

    fun config(init: LocationConfigBuilder)

    internal fun build(): Locator

}
