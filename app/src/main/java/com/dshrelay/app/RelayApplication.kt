package com.dshrelay.app

import android.app.Application
import com.dshrelay.core.data.DefaultRelayRepository
import com.dshrelay.core.data.RelayRepository

/**
 * Owns the single repository instance for the process. Tests may subclass and override
 * [createRepository] to inject a fake without touching production code.
 */
open class RelayApplication : Application() {

    lateinit var repository: RelayRepository
        private set

    override fun onCreate() {
        super.onCreate()
        repository = createRepository()
    }

    protected open fun createRepository(): RelayRepository = DefaultRelayRepository(applicationContext)
}
