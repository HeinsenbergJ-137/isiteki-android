package com.isiteki.app

import android.app.Application
import android.content.Context
import com.isiteki.app.data.local.IsitekiDatabase
import com.isiteki.app.data.preferences.PreferencesStore
import com.isiteki.app.data.preferences.isitekiDataStore

class IsitekiApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

/** Contenedor de dependencias manual (sin framework de DI). Todo se crea de forma perezosa. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: IsitekiDatabase by lazy { IsitekiDatabase.build(appContext) }
    val preferences: PreferencesStore by lazy { PreferencesStore(appContext.isitekiDataStore) }
}
