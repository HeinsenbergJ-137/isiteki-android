# Prompt: isiteki · Fase 4 · Onboarding de 7 pasos y Ajustes

Pega todo lo que hay debajo de la línea en el agente de tu IDE, dentro de `isiteki-android`. Requiere la Fase 3 terminada.

---

Seguimos con **isiteki** (lee `AGENTS.md` primero, sobre todo las "Reglas de interfaz"). La Fase 3 dejó el dominio de horas, áreas, racha y reloj de vida, y la pantalla Hoy. Ahora construye el **onboarding de 7 pasos** (se ve solo la primera vez) y la pantalla de **Ajustes**, donde se puede cambiar todo lo del onboarding después. Objetivo: configurarlo todo en **menos de 3 minutos**, y que cada paso tenga un valor por defecto para poder pasar rápido.

## 0. Reglas comunes de los 7 pasos
- Pantalla completa, fondo negro. Arriba, una barra de progreso de 7 segmentos (1 dp de alto, segmentos hechos en blanco, pendientes en `Line`) y `PASO 2/7` en JetBrains Mono 12 sp gris.
- Título en Space Grotesk Bold 28 sp, máximo 6 palabras. Debajo, como mucho **una frase** de explicación en 15 sp gris `Secondary`.
- Abajo del todo, fijo: botón principal ancho `SIGUIENTE` (blanco relleno, texto negro, alto 56 dp). Encima de él, si el paso se puede saltar, texto `Saltar` en gris.
- Flecha atrás arriba a la izquierda (y el botón atrás del sistema) vuelve al paso anterior sin perder lo escrito.
- Si el usuario cierra la app a mitad, al volver continúa en el mismo paso (guarda el borrador en DataStore).
- Transición entre pasos: deslizamiento horizontal de 200 ms. Nada más.

## 1. Paso 1/7 · "¿Quién eres?"
- Campo `Tu nombre` (foco automático, máx. 20 caracteres).
- Campo `Fecha de nacimiento`: tres ruedas (día, mes, año) o el `DatePicker` de Material 3 en modo entrada, con el año por defecto en 2000.
- En cuanto la fecha es válida, aparece debajo, animado (contador que sube de 0 al número en 800 ms): **`SEMANA 1.534 DE 4.160`** en JetBrains Mono 32 sp, y bajo él, en gris: `Tu horizonte: 80 años.` con un enlace `cambiar` que abre un selector de 50 a 100 años.
- Debajo, una miniatura de la **vida en semanas** (cuadrícula de 52 columnas × 80 filas, cuadritos de 2 dp con 1 dp de separación): semanas vividas rellenas en gris, la actual en blanco brillante, las que quedan vacías con contorno `Line`. No es interactiva aquí.
- `SIGUIENTE` se habilita con nombre y fecha válidos. No se puede saltar.

## 2. Paso 2/7 · "Tu yo futuro"
- Frase: `Cómo quieres ser dentro de 5 años. Una línea por área.`
- 4 campos, uno por área, con su icono y nombre: Mente, Cuerpo, Profesión, Familia. Máx. 80 caracteres cada uno. Placeholder de ejemplo en gris:
  - Mente: `Duermo 7 h y leo 20 libros al año`
  - Cuerpo: `75 kg, corro 10 km sin parar`
  - Profesión: `Vivo de mi propio proyecto`
  - Familia: `Ceno sin móvil con los míos cada semana`
- Bajo cada campo, en 12 sp gris: `Meta: 500 h` con un enlace `cambiar` (selector 100 a 2.000 h en pasos de 100).
- Se puede dejar cualquier área vacía. `Saltar` salta el paso entero.

## 3. Paso 3/7 · "Tus hábitos"
- Frase: `Empieza con pocos. Entre 3 y 6.`
- Lista de plantillas, con las 4 primeras ya marcadas (casilla a la izquierda, un toque marca o desmarca):
  - ☑ "Planificar el día" · Mente · 10 min · todos los días
  - ☑ "Entrenar" · Cuerpo · 45 min · L M X J V
  - ☑ "Trabajo profundo" · Profesión · 60 min · L M X J V
  - ☑ "Llamar a mamá" · Familia · 30 min · 2 veces por semana
  - ☐ "Leer 20 min" · Mente · 20 min · todos los días
  - ☐ "Dormir 7 h" · Mente · 30 min · todos los días
  - ☐ "Pantallas después de las 23:00" · Mente · evitar · 30 min · todos los días
  - ☐ "Cena sin móvil" · Familia · 30 min · 2 veces por semana
- Tocar el **nombre** de una plantilla abre la misma hoja de editar hábito de la Fase 3 (nombre, área, tipo, valor, cuándo).
- Al final: `+ Crear el mío` (abre la hoja vacía).
- Contador fijo encima del botón: `4 hábitos · 2 h 25 min al día`. Si hay menos de 3, `SIGUIENTE` se deshabilita y el contador dice `Elige al menos 3.`; si hay más de 6, dice `Más de 6 al principio suele acabar en abandono.` (aviso, no bloquea).

## 4. Paso 4/7 · "Tus horarios"
- Dos filas grandes, cada una con un selector de hora (el `TimePicker` de Material 3 en un diálogo al tocar):
  - `Revisión de la mañana` · `08:00` · subtexto gris: `Repasas ayer en 30 segundos.`
  - `Aviso de la noche` · `21:00` · subtexto gris: `Solo si aún no has cumplido nada.`
- Debajo, el permiso de notificaciones: botón `ACTIVAR AVISOS` que lanza `POST_NOTIFICATIONS`. Si ya está concedido, se ve `✓ Avisos activados`.
- Si el fabricante es HONOR o Huawei (`Build.MANUFACTURER`), una línea extra: `En HONOR, quita la optimización de batería o los avisos no llegarán.` con botón `ABRIR AJUSTES` (intent a los ajustes de batería de la app o, si falla, a los detalles de la app).

## 5. Paso 5/7 · "Modo duro"
- Interruptor grande, activado por defecto: `Modo duro`.
- Debajo, un ejemplo real de cómo te hablará la app, que cambia al mover el interruptor:
  - Activado: `«Semana 1.534 de 4.160. Esta no vuelve. Hoy tocan 4 hábitos.»`
  - Desactivado: `«Hoy tocan 4 hábitos. Empieza por el más fácil.»`
- Una frase en gris: `Si dos mañanas seguidas marcas el ánimo bajo, se suaviza solo durante 3 días.`

## 6. Paso 6/7 · "Tu compañero"
- Frase: `Compartiréis una racha. Cada uno verá qué cumple y qué falla el otro.`
- Tabla de 2 columnas, sencilla, sin bordes salvo una línea central:
  - **Tu compañero verá:** hábitos cumplidos y fallados de hoy · tus rachas y tu récord · tu % de la semana · tu año en cuadritos · tus horas por área.
  - **Solo tú verás:** tu ánimo · tus horas de sueño · tu momento memorable · tus frases del yo futuro.
- Botón principal `VINCULAR MÁS TARDE` (las cuentas llegan en la Fase 8). No hay otro botón.

## 7. Paso 7/7 · "Revisa y empieza"
- Resumen en bloques, cada uno con `editar` a la derecha que salta a su paso y vuelve aquí al pulsar `SIGUIENTE`:
  - `Jesús · nacido el 01/01/2000 · semana 1.407 de 4.160`
  - `Yo futuro: 3 de 4 áreas definidas`
  - `4 hábitos · 2 h 25 min al día`
  - `Mañana 08:00 · Noche 21:00 · avisos activados`
  - `Modo duro: activado`
  - `Compañero: pendiente`
- Botón `EMPEZAR`. Al tocarlo: guarda todo, fecha de inicio = hoy, `onboardingDone = true`, y transición a Hoy con un único fundido de 400 ms. A partir de ahí el onboarding no vuelve a salir.
- Borra el perfil de prueba de la Fase 3 si existe (solo si el usuario termina el onboarding).

## 8. Ajustes (engranaje en Hoy)
Una lista simple con secciones; cada fila abre el mismo control del onboarding:
- **Tú:** Nombre · Fecha de nacimiento · Horizonte de vida (80 años)
- **Yo futuro:** las 4 frases y sus metas en horas
- **Hábitos:** lista de todos (también archivados, en una sección plegada `Archivados`), con arrastrar para reordenar mediante un asa `≡` a la derecha
- **Avisos:** Revisión de la mañana (hora + interruptor) · Aviso de la noche (hora + interruptor)
- **Modo:** Modo duro (interruptor)
- **Compañero:** `Vincular` (deshabilitado con el texto `Disponible pronto`)
- **Acerca de:** versión de la app

## 9. Tests y calidad
- Tests del ViewModel del onboarding: no avanza sin nombre y fecha; mínimo 3 hábitos; el borrador sobrevive a recrear el ViewModel; `EMPEZAR` guarda todo.
- Las reglas de interfaz de `AGENTS.md` se cumplen en cada paso. Textos exactamente como arriba.

## 10. Entrega
1. Tests en verde, compila, instalada en mi móvil.
2. Commit `feat: onboarding de 7 pasos y ajustes` y `git push` a `main`.
3. Resumen con 3 capturas: paso 1 con la semana calculada, paso 3 y paso 7.

---

## Prueba en el móvil (para Jesús)
1. Desinstala la app del móvil (o en Ajustes de Android > Apps > isiteki > Borrar datos) y vuelve a instalarla desde el IDE.
2. Pon tu nombre y tu fecha de nacimiento: debe salir tu número de semana real y la cuadrícula de tu vida.
3. Desmarca plantillas hasta dejar 2: el botón se bloquea y dice "Elige al menos 3."
4. Cierra la app en el paso 4 y vuelve a abrirla: sigue en el paso 4.
5. En el paso 7 toca "editar" en hábitos, cambia uno y vuelve: el resumen se actualiza.
6. Toca "EMPEZAR": llegas a Hoy con tus hábitos. Cierra y abre la app: no vuelve el onboarding.
