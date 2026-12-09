package com.isiteki.app.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Paleta de Isiteki: blanco y negro puros. Sin colores de acento;
 * el único "acento" es el brillo blanco ([Glow]).
 */
object IsitekiColors {
    val Black = Color(0xFF000000)
    val Surface = Color(0xFF0A0A0A)
    val Line = Color(0xFF1F1F1F)
    val Muted = Color(0xFF6B6B6B)
    val Secondary = Color(0xFFA3A3A3)
    val White = Color(0xFFFFFFFF)
    val Glow = Color.White.copy(alpha = 0.6f)

    /** Franja de brillo que recorre una ventana de sistema al abrirse (blanco al 20 %). */
    val GlowBand = Color.White.copy(alpha = 0.2f)
}
