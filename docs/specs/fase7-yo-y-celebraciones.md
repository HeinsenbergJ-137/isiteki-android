# Prompt: isiteki · Fase 7 · Pestaña Yo: personaje, áreas, yo futuro y celebración grande

Pega todo lo que hay debajo de la línea en el agente de tu IDE, dentro de `isiteki-android`. Requiere las Fases 3 a 6.

---

Seguimos con **isiteki** (lee `AGENTS.md`, sobre todo las "Reglas de interfaz"). Ahora construye la pestaña **Yo**: tu personaje actual frente a tu yo futuro, tus horas por área, y la **celebración grande** en hitos. Todavía no hay arte nuevo del personaje: usa la silueta `referencia_personaje` que ya existe (y sus animaciones, si la Fase 2 las hizo).

## 1. Pestaña Yo · de arriba abajo

**1.1 Los dos personajes (mitad superior de la pantalla)**
- Dos siluetas lado a lado sobre negro, a la misma altura (unos 260 dp):
  - Izquierda, **TÚ HOY**: la silueta en blanco sobre negro, con las animaciones de siempre (respiración de escala 1,00 a 1,02 en 4 s, línea de escaneo cada 6 s). Si no existen, créalas. El brillo y las partículas que orbitan crecen con el nivel global: niveles 1 a 4 sin partículas, 5 a 9 con 6, 10 a 19 con 12, 20 o más con 20 y un halo.
  - Derecha, **TU YO FUTURO**: la misma silueta solo en **contorno** blanco de 1 dp, que se va **rellenando de abajo arriba** según el % que llevas hacia él. Línea de escaneo, sin partículas.
- Debajo de cada una, en JetBrains Mono 11 sp gris: `TÚ HOY · NIVEL 7` y `TU YO FUTURO`.
- Entre ambas, centrado, el dato grande: **`18 %`** en JetBrains Mono 40 sp y debajo `del camino hacia él` en 12 sp gris.
- Cálculo (en `domain/`, con test): % = suma por área de `min(horas del área, meta del área)` / suma de las metas de las áreas que tienen frase. Si ninguna área tiene frase de yo futuro, la silueta derecha no se muestra y en su lugar sale `Define tu yo futuro` con botón `EMPEZAR` que abre esa sección de Ajustes.

**1.2 Horas por área**
- Título `TUS HORAS · 186 h en total`.
- 4 filas, una por área. Cada fila (alto 72 dp):
  - Icono del área y nombre (`Cuerpo`) en Space Grotesk 17 sp; a la derecha `NIVEL 4` en JetBrains Mono (o `DOMINIO` a partir de 1.000 h).
  - Línea de texto exacta: `42 h · te faltan 8 h para el 5` en 13 sp gris.
  - Barra de 3 dp con el progreso dentro del nivel actual.
- Tocar una fila la despliega (y otro toque la pliega) mostrando:
  - La frase de yo futuro del área entre comillas, en 14 sp `Secondary` (o `Sin frase · añadir`).
  - `Hacia tu yo futuro: 42 de 500 h (8 %)`.
  - Los hábitos de esa área con sus horas acumuladas: `Entrenar · 38 h`.
  - `Últimos 30 días: 11 h` (base para el avatar de los últimos 30 días, más adelante).

**1.3 Récords (una línea al final)**
`RÉCORD DE RACHA 23 · MEJOR SEMANA 96 % · SEMANAS QUE CONTARON 14`

## 2. Celebración grande (solo en hitos, la única que bloquea)
**Hitos que la disparan:**
- Subir de nivel global.
- Subir de nivel en un área.
- Llegar a una racha de **7, 30, 66 y 100** días (66 es la media científica para que un hábito sea automático; dilo en el texto).
- Llegar a 1.000 h (DOMINIO) en un área.

**Qué se ve (pantalla completa, sobre cualquier pantalla):**
1. Fondo negro; un glitch de 400 ms (desplazamientos horizontales de franjas y ruido blanco).
2. La silueta del personaje entra con un brillo fuerte; las partículas nuevas, si el nivel las desbloquea, aparecen orbitando.
3. Texto principal en Space Grotesk Bold 40 sp y secundario en 15 sp gris, según el hito:
   - Nivel global: `NIVEL 8` / `186 horas invertidas en tu vida.`
   - Nivel de área: `CUERPO · NIVEL 5` / `50 h. Te faltan 25 h para el 6.`
   - Racha 7: `7 DÍAS` / `Una semana entera. Ya no es suerte.`
   - Racha 30: `30 DÍAS` / `Un mes sin romper la cadena.`
   - Racha 66: `66 DÍAS` / `La media para que un hábito sea automático. Lo has hecho.`
   - Racha 100: `100 DÍAS` / `Tres cifras.`
   - Dominio: `DOMINIO · MENTE` / `1.000 horas. Esto ya es parte de ti.`
4. Vibración larga (un patrón de 3 pulsos: 40 ms, pausa 60 ms, 40 ms, pausa 60 ms, 120 ms).
5. Abajo, en 12 sp gris: `Toca para continuar`. Se cierra con un toque en cualquier parte, nunca solo.
- Si coinciden varios hitos a la vez, se muestran en cola, uno tras otro, empezando por el más grande.
- Cada hito se celebra **una sola vez en la vida** (guarda los celebrados en Room: `Milestone(type, value, achievedOn)`); desmarcar y volver a marcar no lo repite.
- Al cerrarla, el hito queda listado al final de la pestaña Yo, en una sección plegada `HITOS`, con su fecha.

## 3. Tests
- % hacia el yo futuro con áreas sin frase, con horas por encima de la meta y sin ninguna frase.
- Detección de hitos: se dispara al cruzar el umbral, no se repite, cola ordenada cuando coinciden nivel de área y nivel global.

## 4. Entrega
1. Tests en verde, compila, instalada en mi móvil.
2. Commits `feat: pestaña Yo`, `feat: celebración grande en hitos` y `git push` a `main`.
3. Resumen con captura de la pestaña Yo y de una celebración (puedes forzarla con un botón en DEPURACIÓN: `Simular hito`).

---

## Prueba en el móvil (para Jesús)
1. Pestaña Yo: ves tu personaje y, a su lado, el contorno de tu yo futuro relleno hasta el % que llevas.
2. Toca "Cuerpo": se despliega tu frase de yo futuro y tus horas por hábito.
3. Ajustes > DEPURACIÓN > "Simular hito": sale la pantalla completa con glitch, texto y vibración; solo se cierra al tocar.
4. Con "+1 día" y marcando un hábito cada día, llega a 7 días de racha: sale "7 DÍAS" una vez y no vuelve a salir.
