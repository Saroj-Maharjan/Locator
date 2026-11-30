package com.sawrose.locator.tools

import android.content.Context
import androidx.startup.Initializer

class ContextProviderInitializer : Initializer<ContextProvider> {

    override fun create(context: Context): ContextProvider {
        return ContextProvider.create(context)
    }

    override fun dependencies(): List<Class<out Initializer<*>>> = emptyList()
}