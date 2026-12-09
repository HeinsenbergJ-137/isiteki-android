package com.isiteki.app

import android.app.Application

class IsitekiApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Features.forEach { it.onAppStart(container) }
    }
}
