package com.isiteki.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.isiteki.app.ui.navigation.IsitekiNavHost
import com.isiteki.app.ui.theme.IsitekiTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Barras del sistema negras con iconos claros.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.BLACK),
            navigationBarStyle = SystemBarStyle.dark(Color.BLACK),
        )
        super.onCreate(savedInstanceState)
        setContent {
            IsitekiTheme {
                IsitekiNavHost()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Al volver a primer plano, "hoy" se relee (medianoche, cambio de hora o de zona).
        (application as IsitekiApp).container.dateProvider.refresh()
    }
}
