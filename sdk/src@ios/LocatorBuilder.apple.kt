package com.sawrose.locator

import com.sawrose.locator.core.location.AppleLocator
import com.sawrose.locator.core.location.Locator
import com.sawrose.locator.core.logging.Logging
import com.sawrose.locator.core.logging.LoggingBuilder
import com.sawrose.locator.core.model.LocationConfig
import com.sawrose.locator.core.model.LocationConfigBuilder

actual class LocatorBuilder internal actual constructor() {

    private var logging: Logging = Logging()
    private var config: LocationConfig = LocationConfig()

    actual fun logging(init: LoggingBuilder) {
        logging = Logging().apply(init)
    }

    actual fun config(init: LocationConfigBuilder) {
        config = LocationConfig().apply(init).also { it.validate() }
    }

    internal actual fun build(): Locator {
        return AppleLocator(logging, config)
    }
}
