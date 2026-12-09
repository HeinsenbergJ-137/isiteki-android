package com.isiteki.app.debugtools

import android.content.Context
import com.isiteki.app.AppContainer
import com.isiteki.app.domain.repository.DebugTools

/** En release no hay herramientas de DEPURACIÓN (D-019): ni modo prueba, ni escenarios, ni reinicio. */
@Suppress("UNUSED_PARAMETER")
fun createDebugTools(container: AppContainer, context: Context): DebugTools? = null
