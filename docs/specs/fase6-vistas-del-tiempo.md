# Prompt: isiteki · Fase 6 · Pestaña Tiempo: mes, año, vida y metas

Pega todo lo que hay debajo de la línea en el agente de tu IDE, dentro de `isiteki-android`. Requiere las Fases 3 a 5.

---

Seguimos con **isiteki** (lee `AGENTS.md`, sobre todo las "Reglas de interfaz"). Ahora construye la pestaña **Tiempo**: cuatro zooms de la misma verdad, de lo más cercano a lo más grande. Sustituye a la pestaña "Mes" que exista. Todo se dibuja con `Canvas` o `LazyGrid` en blanco y grises; nada de librerías de gráficos.

## 0. Estructura de la pestaña
- La barra inferior queda así: **Hoy · Tiempo · Yo** (iconos de línea; "Yo" es la pestaña del personaje, que antes se llamaba Personaje).
- Arriba de Tiempo, un selector segmentado de 4 opciones en JetBrains Mono 12 sp: `MES · AÑO · VIDA · METAS`. El seleccionado en blanco con subrayado de 2 dp; el resto en gris. Se recuerda el último elegido. También se puede cambiar deslizando a izquierda o derecha.
- Cada vista tiene **una frase de cabecera grande** que resume la vista sin tener que interpretar el gráfico (ver cada una).
- Leyenda: una sola línea de 11 sp bajo cada gráfico con las formas y su significado. Nunca más de 4 elementos.

## 1. MES (la cuadrícula del rastreador mensual)
- Cabecera: `DICIEMBRE 2026` con flechas `‹ ›` a los lados para cambiar de mes (no se puede ir más allá del mes actual ni antes del mes de inicio). Debajo, la frase grande: `78 % del mes cumplido` (Space Grotesk 24 sp).
- Cuadrícula: filas = hábitos activos ese mes (incluidos `TimesPerWeek`), columnas = días 1 a 28/30/31. Celdas cuadradas de 14 dp con 2 dp de separación. Columna de nombres fija a la izquierda (110 dp, nombre truncado con "…"), y scroll horizontal del resto. Al abrir, el scroll se coloca para que se vea hoy.
- Cabecera de columnas: números de día en 9 sp gris; los lunes en blanco.
- Estados de celda (se distinguen por forma, no por color):
  - Cumplido: cuadrado relleno blanco (en hábitos "evitar", una ✕ blanca).
  - Fallado: contorno gris `Muted`.
  - Sin registro (fuera de la ventana y sin marcar): relleno `Line` con una diagonal.
  - No programado: vacío.
  - Futuro: un punto pequeño tenue.
  - Hoy: además, borde blanco brillante de 1 dp alrededor de toda la columna.
- A la derecha de cada fila, el % del mes del hábito en JetBrains Mono 11 sp.
- Tocar una celda de hoy o ayer la marca o desmarca (con celebración micro). Tocar otra muestra un tooltip de 1 línea: `Entrenar · jue 03 · cumplido`.
- Debajo de la cuadrícula:
  - **Fila "MOMENTOS":** una fila con un punto por cada día que tenga momento memorable. Tocar el punto muestra la frase en una línea debajo: `03 DIC · «Primer 10 km sin parar»`.
  - **Gráfico de sueño:** 120 dp de alto, eje Y de 4 a 10 h con líneas guía en 6 y 8 h, eje X = días del mes; puntos de 3 dp unidos por una línea blanca de 1 dp; los días sin dato rompen la línea. Título `SUEÑO · media 7,1 h`.

## 2. AÑO (tipo gráfico de contribuciones de GitHub)
- Frase grande: `2026 · 94 % gastado` y debajo, en 15 sp gris: `214 días que contaron desde que empezaste`.
- Cuadrícula de 7 filas (lunes arriba, domingo abajo) × 53 columnas (semanas), celdas de 11 dp con 2 dp de separación, scroll horizontal colocado en la semana actual. Etiquetas de mes (`ENE`, `FEB`…) encima, en 9 sp.
- Intensidad por % del día (solo blanco con opacidad):
  - sin hábitos programados o antes de empezar: `Line`
  - 0 %: contorno `Muted`
  - 1 a 39 %: blanco 25 %
  - 40 a 69 %: blanco 50 %
  - 70 a 99 %: blanco 75 %
  - 100 %: blanco 100 %
  - futuro: vacío
- Hoy con borde blanco brillante. Tocar un día: tooltip `Mar 08 dic · 3/5 hábitos · 1 h 25 min`.
- Debajo, 3 cifras en fila (JetBrains Mono 20 sp con etiqueta gris debajo): `RACHA 12` · `RÉCORD 23` · `HORAS 186`.
- Flechas `‹ ›` para ver años anteriores desde el de inicio.

## 3. VIDA (tu vida en semanas)
- Frase grande: `Semana 1.534 de 4.160` y debajo, 15 sp gris: `Has vivido el 37 %. Te quedan 2.626 semanas.` (en modo sereno: solo `Semana 1.534`, sin la segunda línea).
- Cuadrícula de 52 columnas × horizonte filas (80). Calcula el tamaño de celda para que **las 52 columnas quepan en el ancho de la pantalla** sin scroll horizontal; scroll vertical para las filas. Cada 10 años, una etiqueta lateral (`10`, `20`…) en 9 sp gris.
- Estados (usa `WeekState` de la Fase 3):
  - Vivida antes de empezar la app: relleno gris `Muted`.
  - Semana que contó (≥ 70 %): relleno blanco.
  - Semana que no contó: contorno blanco.
  - Sin registro: relleno `Line`.
  - Semana actual: blanco que late suavemente (opacidad 60 % ↔ 100 %, 2 s).
  - Futuras: contorno `Line` muy tenue.
- Al abrir, el scroll se centra en la semana actual con una animación de 600 ms.
- Tocar una semana pasada: tooltip `Semana 1.530 · 72 % · contó`. Una futura: `Semana 2.000 · tendrás 38 años`.
- Bajo la cuadrícula, una línea fija en 12 sp gris: `Horizonte de referencia: 80 años. No es una predicción.`

## 4. METAS (cuenta atrás)
- Si no hay metas: icono de línea de una bandera, texto `Pon una fecha que te importe: un examen, una carrera, un viaje.` y botón `CREAR META`.
- Cada meta es una tarjeta con borde 1 dp:
  - Nombre en Space Grotesk 20 sp (`Maratón de Valencia`).
  - Cuenta atrás grande: `41` en JetBrains Mono 48 sp y `DÍAS` en 12 sp.
  - Línea: `Llevas 12 h de preparación en Cuerpo` (horas del área elegida desde que creaste la meta).
  - Una barra fina del tiempo transcurrido entre la creación y la fecha.
- Crear o editar meta (hoja inferior, una pantalla): `Nombre` · `Fecha` (DatePicker) · `Área que la prepara` (4 chips) · `GUARDAR`. Máximo **3 metas activas**; al intentar crear la cuarta: `Máximo 3 metas. Termina o borra una.`
- Al llegar la fecha, la tarjeta muestra `HOY` y al día siguiente pasa a una sección plegada `Pasadas` con `Llegaste con 58 h de preparación.`
- Room: nueva entidad `Goal(id, name, targetDate, area, createdOn, archived)`.

## 5. Rendimiento y tests
- La vista VIDA tiene ~4.160 celdas: dibújala en un solo `Canvas` (no 4.160 composables) y calcula los estados en el ViewModel fuera del hilo principal. Debe abrir en menos de 300 ms en mi HONOR 400.
- Tests de dominio: % de mes, intensidad del año en los límites (39/40, 69/70, 99/100), estados de semana, cálculo de "tendrás N años", cuenta atrás y horas de preparación de una meta.

## 6. Entrega
1. Tests en verde, compila, instalada en mi móvil.
2. Commits por vista (`feat: vista mes`, `feat: vista año`, `feat: vista vida`, `feat: metas`) y `git push` a `main`.
3. Resumen con una captura de cada vista.

---

## Prueba en el móvil (para Jesús)
1. Pestaña Tiempo > MES: ves tus hábitos por días, hoy recuadrado. Toca la celda de hoy de un hábito y se marca.
2. AÑO: arriba "2026 · 94 % gastado"; los días que marcaste se ven más claros.
3. VIDA: se abre centrada en tu semana actual, que late. Toca una semana futura y dice qué edad tendrás.
4. METAS: crea "Examen" para dentro de 30 días en Profesión. Marca un hábito de Profesión y vuelve: suben las horas de preparación.
5. Intenta crear una cuarta meta: no te deja y te dice por qué.
