# Buzón de ideas

> **IMPORTANTE: estas ideas NO se implementan automáticamente.**
> Son propuestas pendientes de evaluar. Ningún agente (Claude, Codex) ni desarrollador debe programarlas sin la aprobación explícita del equipo. El protocolo completo está en `AGENTS.md`, en la sección "Protocolo del buzón de ideas".

Estados: PROPUESTA · EN EVALUACIÓN · APROBADA · DESCARTADA

---

## Ideas inspiradas en el tracker analógico

### 1. Directiva Mensual bajo el personaje

- **Estado**: APROBADA (2026-12-09, aprobada por Jesús) como **«Mantra»** del mes → [D-031](DECISIONS.md). Lo escribe el usuario (≤ 40), se edita solo en el mes en curso y se ve en Mes, no bajo el personaje.
- **Idea**: mostrar debajo del personaje la directiva (el objetivo principal) del mes en curso, como la frase guía que se escribe en la cabecera de un tracker en papel.
- **Preguntas abiertas**: ¿la escribe el usuario o sale de sus metas? ¿Se puede editar durante el mes?

### 2. Eje X sincronizado: cuadrícula + sueño

- **Estado**: APROBADA (2026-12-07; **confirmada de forma explícita por el equipo el 2026-12-08**) → [D-008](DECISIONS.md). El sueño se registra a mano en la revisión matutina (D-007).
- **Confirmado (2026-12-08)**: el sueño de la revisión del día D (noche de D a D+1) se dibuja en D+1, el día en que uno se despierta; ver D-008.
- **Idea**: la cuadrícula de hábitos y el registro de sueño comparten el mismo eje X (los días del mes), alineados columna a columna como en el tracker analógico, para ver de un vistazo cómo influye el descanso en el cumplimiento.
- **Preguntas abiertas**: hoy no se registra el sueño. ¿Entrada manual u otra fuente? ¿Cómo se ve en una pantalla de móvil estrecha?

### 3. Tope de 3 metas mensuales

- **Estado**: APROBADA (2026-12-09, aprobada por Jesús) como **«Tres objetivos del mes»** → [D-031](DECISIONS.md). Solo texto (≤ 60), se marcan al lograrlos y **no tienen relación con las horas**: no dan tiempo ni tocan la racha ni la semana.
- **Idea**: limitar a 3 las metas activas por mes, para forzar el foco y evitar sobrecargarse.
- **Preguntas abiertas**: ¿qué relación tienen las metas mensuales con las misiones diarias y con el XP?

### 4. Cola "Próximo Mes"

- **Estado**: EN EVALUACIÓN (2026-12-11) → [D-039](DECISIONS.md): pendiente de conversar.
- **Idea**: una cola donde aparcar metas o misiones que no caben este mes (por ejemplo, por el tope de 3) para retomarlas el mes siguiente.
- **Preguntas abiertas**: ¿se activan solas al empezar el mes o el usuario las elige? Depende de la idea 3.
- **Nota (D-039)**: recomendación de Claude: descartar («Prepara el mes» ya cubre lo que no cabe). Se decide al conversarla.

### 5. Log de Momentos Memorables al tocar un día

- **Estado**: APROBADA (2026-12-07; **confirmada de forma explícita por el equipo el 2026-12-08**) → [D-008](DECISIONS.md). Texto de 1 línea, privado, capturado en la revisión matutina.
- **Idea**: al tocar un día de la cuadrícula se abre un registro breve de lo memorable de ese día, como las anotaciones al margen de un tracker en papel.
- **Preguntas abiertas**: ¿texto libre corto o también fotos? ¿Se comparte con el otro usuario o es privado?

## Ideas del lenguaje SISTEMA (Fase 4, D-026)

Propuestas apuntadas con la especificación de la Fase 4. Ninguna se implementa sin aprobación explícita.

### 6. Rangos por área

- **Estado**: APROBADA (2026-12-11, aprobada por Jesús) → [D-039](DECISIONS.md): el rango (E, D, C, B, A, S y DOMINIO) acompaña al nivel de área en Personaje; no es un hito ni da nada.
- **Idea**: dar a los niveles de cada área un nombre visible de rango: E, D, C, B, A, S y, desde 1.000 h, DOMINIO.
- **Por qué encaja**: el sistema ya habla de niveles y DOMINIO (D-015); un rango corto se lee en 1 segundo y mantiene el tono de sistema sin añadir reglas nuevas.
- **Fase**: 6 (Tiempo).
- **Preguntas abiertas**: ¿qué horas corresponden a cada letra? ¿Sustituye al número de nivel o lo acompaña?

### 7. Ventana de estado en la pestaña Yo

- **Estado**: EN EVALUACIÓN (2026-12-11) → [D-039](DECISIONS.md): pendiente de conversar.
- **Idea**: una ventana de sistema con las horas por área como atributos del personaje (Mente, Cuerpo, Profesión, Familia).
- **Por qué encaja**: las 4 áreas ya son los atributos del personaje (D-015) y `SystemWindow` existe desde la Fase 4.
- **Fase**: 7 (Yo y celebraciones).
- **Nota (D-039)**: recomendación de Claude: descartar (Personaje ya muestra las horas por área (D-033)). Se decide al conversarla.

### 8. Títulos ganados por hitos reales

- **Estado**: PROPUESTA
- **Idea**: títulos como «Constante» o «Madrugador», que solo se ganan con hitos reales (rachas, revisiones a tiempo).
- **Por qué encaja**: recompensa solo progreso real, sin azar (reglas de trabajo); da algo nuevo cada pocas semanas (D-024, punto 3).
- **Fase**: después de la Fase 10 (Amigos) → [D-039](DECISIONS.md): se diseña junto con la 10 y los hitos de D-034 cuando los amigos puedan verlos, para no tener tres sistemas de premios.
- **Preguntas abiertas**: ¿qué hitos exactos? ¿Se pueden perder?

### 9. Aviso de subida de nivel como ventana de sistema

- **Estado**: APROBADA (2026-12-09, aprobada por Jesús al pedir la especificación de la Fase 8) como **celebración grande de los hitos** → [D-034](DECISIONS.md). Cubre los niveles de área, el nivel global, las rachas y el DOMINIO; cada hito se celebra una sola vez en la vida.
- **Idea**: al subir de nivel un área, una ventana de sistema con la aparición con brillo, en vez de un aviso normal.
- **Por qué encaja**: es un hito grande, el único caso en que las reglas de interfaz admiten un aviso que hay que cerrar.
- **Fase**: 7 (Yo y celebraciones).

### 10. Misiones ocultas

- **Estado**: PROPUESTA
- **Idea**: logros que no se anuncian hasta que se cumplen (por ejemplo, 30 revisiones de la mañana seguidas).
- **Por qué encaja**: novedad sin premios al azar: siempre se ganan con algo real (D-024, punto 3, «logros ocultos»).
- **Fase**: después de la Fase 10 (Amigos) → [D-039](DECISIONS.md): se diseña junto con la 8 y los hitos de D-034 cuando los amigos puedan verlos, para no tener tres sistemas de premios.
- **Preguntas abiertas**: ¿cuántas? ¿Se ve que existen aunque no se sepa cuáles son?

## Ideas de la priorización del pulido (Fase 5, 2026-12-09)

Anotaciones del equipo que no entran ahora. Ninguna se implementa sin aprobación explícita.

### 11. Hábitos con número

- **Estado**: PROPUESTA
- **Idea**: hábitos que se registran con una cantidad, como «Redes (minutos)» de la plantilla en papel.
- **Por qué esperar**: cambia el modelo de datos y el cálculo de la semana (D-015, D-020); mejor cuando el resto esté estable.
- **Fase**: después de la Fase 10 (Amigos) → [D-039](DECISIONS.md): cambia horas, semana y racha; va cuando el resto esté estable.

### 12. Reflexión del mes

- **Estado**: APROBADA (2026-12-11, aprobada por Jesús) → [D-039](DECISIONS.md): primer paso opcional de «Prepara el mes» al cerrar el mes, con `SALTAR`; local y privada.
- **Idea**: al cerrar el mes, puntuar Foco, Energía y Avance de 1 a 10.
- **Por qué esperar**: haría «Prepara el mes» más largo de 1 minuto.
- **Fase**: 6 (Mes) o después, si «Prepara el mes» lo admite.

### 13. Hábito protagonista del mes

- **Estado**: APROBADA (2026-12-11, aprobada por Jesús) → [D-039](DECISIONS.md): paso opcional de un toque en «Prepara el mes», editable en Mes; brillo en Mes y borde en Hoy.
- **Idea**: elegir un hábito que manda ese mes y se destaca en Mes y en Hoy.
- **Por qué esperar**: el mismo motivo que la 12: alarga «Prepara el mes».
- **Fase**: 6 (Mes) o después.

### 14. Fondo de pantalla con la vida en semanas

- **Estado**: EN EVALUACIÓN (2026-12-11) → [D-039](DECISIONS.md): pendiente de conversar.
- **Idea**: un fondo de pantalla del móvil con la vida en semanas y la actual brillando.
- **Por qué esperar**: un fondo animado es un trabajo aparte; la vista VIDA de Mes va antes.
- **Fase**: después de la 6.
- **Nota (D-039)**: recomendación de Claude: descartar (VIDA en Mes ya cumple esa función; un fondo fijo se vuelve invisible). Se decide al conversarla.

### 15. Calendarios de objetivos e hitos

- **Estado**: APROBADA (2026-12-11, aprobada por Jesús) → [D-039](DECISIONS.md): fechas marcadas en Mes > VIDA (tabla local `life_marks`), sin avisos.
- **Idea**: marcar en el calendario de vida objetivos y fechas (cumpleaños, aniversarios).
- **Por qué esperar**: encaja en Mes > VIDA, que aún no existe.
- **Fase**: después de la 6.

### 16. Minutos reales del temporizador

- **Estado**: EN EVALUACIÓN (2026-12-11) → [D-039](DECISIONS.md): pendiente de conversar.
- **Idea**: que el temporizador de enfoque sume los minutos que duró de verdad, no los del hábito.
- **Por qué esperar**: cambiaría D-015 (las horas son los minutos del hábito) y abre la puerta a inflar el tiempo.
- **Fase**: 7 (Enfoque) como muy pronto, con revisión de Codex.
- **Nota (D-039)**: recomendación de Claude: descartar (rompe D-015 y permite inflar horas). Se decide al conversarla.

### 17. Bloquear apps durante el enfoque

- **Estado**: EN EVALUACIÓN (2026-12-11) → [D-039](DECISIONS.md): pendiente de conversar.
- **Idea**: bloquear apps elegidas mientras corre el temporizador, como en el cuaderno del método.
- **Por qué esperar**: es complejo en Android y pide permisos delicados (accesibilidad o uso de apps).
- **Fase**: después de la 7.
- **Nota (D-039)**: recomendación de Claude: descartar (Android ya trae el «Modo concentración»; los permisos son delicados en Play). Se decide al conversarla.

### 18. Alarma a pantalla completa por hábito

- **Estado**: APROBADA (2026-12-12, aprobada por Jesús) → [D-041](DECISIONS.md): Fase 10, como opción por tarea y por hábito (`AVISO` o `ALARMA`), con excepción registrada a D-030 y a «nada de popups». Hecha en [D-042](DECISIONS.md).
- **Idea**: opción por hábito para que su aviso sea una alarma a pantalla completa, como un despertador.
- **Por qué esperar**: demasiado agresiva para 5 hábitos al día (D-029); se añade si se echa de menos.
- **Fase**: después de la 5, si el equipo la pide tras usar los avisos.
- **Nota (D-039)**: recomendación de Claude: descartar (genera presión; Android 14 limita la pantalla completa a alarmas y llamadas). Se decide al conversarla.

## Ideas del camino al MCP (Fase 9, 2026-12-12)

### 19. Tareas sueltas e inbox

- **Estado**: APROBADA (2026-12-12, pedida y aprobada por Jesús) → [D-041](DECISIONS.md): Fase 9.
- **Idea**: tareas que se hacen una vez, con inbox para capturarlas, día y hora para programarlas y aviso a su hora, al estilo de *Getting Things Done*. No dan horas ni tocan racha.
- **Fase**: 9.

### 20. Servidor MCP para organizar el día conversando

- **Estado**: APROBADA (2026-12-12, pedida y aprobada por Jesús) → [D-041](DECISIONS.md): Fase 12, después de Cuentas. Estaba en el backlog del roadmap.
- **Idea**: un servidor MCP propio y remoto para que un asistente (Claude) vea las tareas de hoy y el inbox, y cree, programe y complete tareas mientras se conversa.
- **Por qué esperar**: necesita las tareas en la nube y una cuenta por usuario (Fase 11).
- **Fase**: 12.

### 21. Tres tareas principales del día

- **Estado**: PROPUESTA (2026-12-12, Claude)
- **Idea**: en Hoy, elegir hasta 3 tareas principales; más de 3 solo avisa. Pocas y claras se cumplen más.
- **Por qué esperar**: añade una marca por tarea y otro paso; primero hay que usar las tareas a secas.
- **Fase**: después de la 9, tras la prueba en el móvil.

### 22. Vaciar el inbox en la revisión matutina

- **Estado**: PROPUESTA (2026-12-12, Claude)
- **Idea**: un paso opcional de la revisión (o del plan del día) que enseña el inbox y pide ponerle día a cada tarea. Convierte el clarificar en ritual diario, y es donde encajará el asistente del MCP.
- **Por qué esperar**: alarga la revisión, que hoy no se confirma sin ánimo (D-035); se decide tras usar TAREAS unos días.
- **Fase**: después de la 9.

### 23. Sonido al completar una tarea

- **Estado**: APROBADA (2026-12-12, aprobada por Jesús; Codex recomendaba no hacerlo) → [D-041](DECISIONS.md): Fase 9, hecha.
- **Idea**: que completar una tarea suene como marcar un hábito (`marca`).
- **Nota**: Codex recomendaba reservar el sonido a los hábitos, para que el progreso del personaje siga sonando distinto. Se usa solo `marca`, nunca los sonidos de día.
