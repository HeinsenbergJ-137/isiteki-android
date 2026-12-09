package com.isiteki.app.data.mode

import android.content.Context
import androidx.core.content.edit
import com.isiteki.app.BuildConfig
import com.isiteki.app.data.local.IsitekiDatabase

/**
 * Qué datos usa la app (D-019). [TEST] es el modo prueba: otra base de datos y otro archivo de
 * ajustes, así que los datos reales ni se leen ni se escriben mientras está activo.
 */
enum class DataMode(val databaseName: String) {
    REAL(IsitekiDatabase.NAME),
    TEST(IsitekiDatabase.TEST_NAME),
}

/**
 * Modo elegido, guardado aparte de los dos DataStore porque hay que leerlo **antes** de abrir
 * ninguno (al crear el contenedor). Fuera de la compilación debug siempre es [DataMode.REAL].
 */
object DataModeStore {
    private const val FILE = "isiteki_mode"
    private const val KEY_TEST = "test_mode"

    fun read(context: Context): DataMode =
        if (BuildConfig.DEBUG && prefs(context).getBoolean(KEY_TEST, false)) DataMode.TEST else DataMode.REAL

    fun write(context: Context, mode: DataMode) {
        check(BuildConfig.DEBUG || mode == DataMode.REAL) { "El modo prueba solo existe en la compilación debug" }
        // commit (síncrono): el contenedor nuevo se crea justo después y debe leer este valor.
        prefs(context).edit(commit = true) { putBoolean(KEY_TEST, mode == DataMode.TEST) }
    }

    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}
