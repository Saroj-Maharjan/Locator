package com.sawrose.locator

import com.sawrose.locator.core.location.Locator

fun locator(
    buildAction: LocatorBuilder.() -> Unit = {},
): Locator = LocatorBuilder().apply(buildAction).build()
