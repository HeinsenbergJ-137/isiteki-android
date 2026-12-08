package com.isiteki.app.data.local

import androidx.room.migration.Migration

// Migraciones de Room (ARCHITECTURE.md §5.1). Cada subida de `IsitekiDatabase.VERSION` añade aquí
// su migración (o una AutoMigration en @Database si el cambio es solo aditivo) y su caso en
// `MigrationTest`. Una migración publicada no se edita: se corrige con otra.

/**
 * Todas las migraciones manuales, en orden de versión. Vacío: la v2 se borra al pasar a la v3 (D-017)
 * y la v3 es la primera con migraciones reales a partir de ahora (D-012).
 */
val ALL_MIGRATIONS: Array<Migration> = arrayOf()
