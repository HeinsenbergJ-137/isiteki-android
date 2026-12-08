# Prompt: isiteki · Fase 5 · Revisión de la mañana, tono duro, modo sereno y avisos

Pega todo lo que hay debajo de la línea en el agente de tu IDE, dentro de `isiteki-android`. Requiere las Fases 3 y 4.

---

Seguimos con **isiteki** (lee `AGENTS.md`, sobre todo las "Reglas de interfaz"). Ahora construye tres cosas que van juntas: la **revisión de la mañana** (30 segundos para cerrar ayer), el **tono por momento** (duro antes de actuar, directo y sin culpa después de fallar) con el **modo sereno** automático, y los **avisos** con WorkManager.

## 1. Revisión de la mañana
**Cuándo aparece:** si ayer no tiene `DayEntry.reviewed = true` y aún está en la ventana de registro, Hoy muestra **arriba del todo, antes de la racha**, una tarjeta con borde blanco 1 dp:
- `REVISIÓN DE AYER · 30 s` (JetBrains Mono 12 sp) y debajo `Cierra el lunes antes de empezar el martes.` (con los nombres de los días reales, 15 sp).
- Toda la tarjeta es tocable. Desaparece al completar la revisión (o al pasar la ventana).
- Sustituye a la fila `AYER 2/4 · completar` de la Fase 3.

**Pantalla de revisión** (pantalla completa, una sola columna con scroll, botón cerrar ✕ arriba a la izquierda). De arriba abajo:
1. Título `AYER · LUN 07 DIC`.
2. **Hábitos de ayer:** las mismas filas de la pantalla Hoy (toque = marcar/desmarcar, misma celebración micro). Debajo, `2/4 cumplidos`.
3. **¿Cómo estás hoy?** 5 círculos de 44 dp en fila con los números 1 a 5 y, bajo el 1 y el 5, `fatal` y `genial` en 11 sp gris. Un toque selecciona (relleno blanco). Es obligatorio para registrar.
4. **Horas de sueño:** valor grande en JetBrains Mono 40 sp (`7,5 h`) y un slider de 3 a 12 en pasos de 0,5, valor inicial = el de la noche anterior o 7. Opcional.
5. **Momento memorable:** campo de 1 línea, placeholder `Lo que quieres recordar de ayer`, contador `0/80`. Opcional.
6. Botón ancho `REGISTRAR DÍA`, habilitado cuando hay ánimo elegido.

**Al registrar:** guarda `DayEntry` (ánimo, sueño, momento, `reviewed = true`), cierra la pantalla y en Hoy, durante 3 s y sin bloquear, una línea bajo la racha con el texto del tono "después de un día" (sección 2). Si ayer fue un día completo, en su lugar: `Ayer contó. +2 h 10 min.`

**Datos privados:** ánimo, sueño y momento memorable son privados. Márcalos como tales en el modelo (comentario y nombre de campo `private*` o similar) porque en la Fase 8 **no se subirán nunca al servidor**.

## 2. Tono por momento (`domain/tone/ToneRules.kt`, funciones puras con tests)
`fun message(moment: Moment, state: ToneState): String`, donde `ToneState` incluye: modo (`HARD`, `NORMAL`, `SERENE`), nombre, semana actual y total, hábitos de hoy, racha, récord, horas que quedan del día, minutos y área del último hábito, número de la próxima semana.

| Momento | Modo duro | Normal (modo duro apagado) | Sereno |
|---|---|---|---|
| Mañana, antes de empezar (aviso y cabecera de Hoy) | `Semana 1.534 de 4.160. Esta no vuelve. Hoy tocan 4 hábitos.` | `Hoy tocan 4 hábitos. Empieza por el más fácil.` | `Hoy basta con uno: «Planificar el día».` (el hábito con menos minutos) |
| Noche, nada marcado (aviso) | `Quedan 3 h para que hoy cuente. Un hábito basta para salvar la racha de 12.` | `Aún puedes salvar la racha de 12 con un hábito.` | `Si te apetece, un hábito pequeño salva la racha.` |
| Al cumplir | `+45 min a Cuerpo. Esto se queda.` | igual | igual |
| Después de un día fallado (tras la revisión) | `Ayer no contó. Tu récord sigue en 23. Hoy, uno.` | igual | `Ayer fue ayer. Hoy, uno pequeño.` |
| Lunes tras una semana que no contó | `Semana gris. El lunes empieza la 1.535.` | `Nueva semana. Empieza la 1.535.` | `Semana nueva. Sin prisa.` |

Reglas:
- En la cabecera de Hoy, la frase `Esta semana no vuelve.` (Fase 3) se sustituye por el mensaje "Mañana" del modo activo, en 12 sp `Secondary`.
- Nunca un texto compara con el compañero ni juzga a la persona ("eres", "siempre fallas", "así vas a acabar"). Añade un test que recorra todas las plantillas y falle si contienen esas palabras.
- Si la racha es 0, la frase de la noche dice `Un hábito y empiezas una racha nueva.`

## 3. Modo sereno automático
- Se activa si el ánimo es **1 o 2 en dos mañanas seguidas**. Dura **3 días** naturales desde la segunda; si el ánimo sigue bajo, se renueva.
- Mientras dura: todos los textos usan la columna "Sereno" (sin mortalidad), la cabecera de Hoy no muestra `SEMANA N DE M` y en su lugar `MODO SERENO · 3 DÍAS`, y la lista de Hoy pone primero el hábito con menos minutos con una marca `▸ empieza aquí`.
- La racha, las horas y las reglas no cambian.
- Se ve en Ajustes > Modo como `Modo sereno activo hasta el jueves` (solo informativo).
- **Ánimo bajo sostenido:** si en los últimos 14 días hay 10 o más revisiones con ánimo 1 o 2, muestra una vez por semana en Hoy una tarjeta con el texto: `Llevas dos semanas con el ánimo bajo. Una app no basta para eso: habla con alguien de confianza o con un profesional.` y un botón `ENTENDIDO`. No vuelve a salir esa semana.
- Tests: 2 mañanas bajas activan, 1 no, ánimo 3 en medio corta, renovación, expiración al cuarto día, umbral de 10 de 14.

## 4. Avisos (WorkManager + notificaciones locales)
- Canal `recordatorios`, importancia por defecto, icono monocromo de la app.
- **Aviso de la mañana:** a la hora de revisión. Título `isiteki`, texto = mensaje "Mañana" del modo activo; si ayer está sin revisar, añade una segunda línea `Revisión de ayer pendiente · 30 s`. Al tocarlo: si falta la revisión, abre la revisión; si no, abre Hoy.
- **Aviso de la noche:** a la hora nocturna (por defecto 21:00), **solo si hoy no hay ningún hábito cumplido**. Texto = mensaje "Noche". Al tocarlo abre Hoy.
- Programa cada aviso como `OneTimeWorkRequest` para la próxima hora exacta y vuelve a programarlo al ejecutarse (no `PeriodicWork` de 24 h, que se desplaza). La comprobación de "si hoy no hay nada" se hace al ejecutarse, no al programar.
- Reprograma al cambiar las horas o los interruptores en Ajustes, al reiniciar el móvil (`RECEIVE_BOOT_COMPLETED`) y al terminar el onboarding.
- Nunca más de 2 avisos al día. Ningún aviso que premie abrir la app.
- En Ajustes > Avisos, un botón de depuración `Probar aviso ahora` (solo en compilación debug) que lanza los dos avisos de inmediato.

## 4b. Herramientas de depuración (solo en compilación debug)
En Ajustes, una sección final `DEPURACIÓN` con: `Probar aviso ahora`, `Fecha simulada: hoy` con botones `−1 día` y `+1 día`, y `Volver a hoy`. Para ello, todo el código que pida la fecha actual debe usar un `Clock` inyectado desde el `AppContainer`, nunca `LocalDate.now()` directo. Esto me permite probar rachas, revisiones y el modo sereno sin esperar días.

## 5. Entrega
1. Tests en verde, compila, instalada en mi móvil.
2. Commits `feat: revisión de la mañana`, `feat: tono y modo sereno`, `feat: avisos` y `git push` a `main`.
3. Resumen y capturas de la tarjeta de revisión, la pantalla de revisión y un aviso.

---

## Prueba en el móvil (para Jesús)
1. Ajustes > DEPURACIÓN > "+1 día": en Hoy sale arriba "REVISIÓN DE AYER · 30 s".
2. Ábrela, marca hábitos, elige ánimo, sueño y una frase, y registra en menos de 30 segundos.
3. Ajustes > Avisos > "Probar aviso ahora": llegan los dos avisos con los textos de la tabla. Tocar cada uno abre la pantalla correcta.
4. Apaga el modo duro en Ajustes: la cabecera de Hoy cambia de texto.
5. Con "+1 día" entre medias, registra ánimo 2 dos mañanas seguidas: aparece "MODO SERENO · 3 DÍAS".
