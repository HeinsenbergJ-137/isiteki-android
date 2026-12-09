# Buzón de ideas

> **IMPORTANTE: estas ideas NO se implementan automáticamente.**
> Son propuestas pendientes de evaluar. Ningún agente (Claude, Codex) ni desarrollador debe programarlas sin la aprobación explícita del equipo. El protocolo completo está en `AGENTS.md`, en la sección "Protocolo del buzón de ideas".

Estados: PROPUESTA · EN EVALUACIÓN · APROBADA · DESCARTADA

---

## Ideas inspiradas en el tracker analógico

### 1. Directiva Mensual bajo el personaje

- **Estado**: PROPUESTA
- **Idea**: mostrar debajo del personaje la directiva (el objetivo principal) del mes en curso, como la frase guía que se escribe en la cabecera de un tracker en papel.
- **Preguntas abiertas**: ¿la escribe el usuario o sale de sus metas? ¿Se puede editar durante el mes?

### 2. Eje X sincronizado: cuadrícula + sueño

- **Estado**: APROBADA (2026-12-07; **confirmada de forma explícita por el equipo el 2026-12-08**) → [D-008](DECISIONS.md). El sueño se registra a mano en la revisión matutina (D-007).
- **Confirmado (2026-12-08)**: el sueño de la revisión del día D (noche de D a D+1) se dibuja en D+1, el día en que uno se despierta; ver D-008.
- **Idea**: la cuadrícula de hábitos y el registro de sueño comparten el mismo eje X (los días del mes), alineados columna a columna como en el tracker analógico, para ver de un vistazo cómo influye el descanso en el cumplimiento.
- **Preguntas abiertas**: hoy no se registra el sueño. ¿Entrada manual u otra fuente? ¿Cómo se ve en una pantalla de móvil estrecha?

### 3. Tope de 3 metas mensuales

- **Estado**: PROPUESTA
- **Idea**: limitar a 3 las metas activas por mes, para forzar el foco y evitar sobrecargarse.
- **Preguntas abiertas**: ¿qué relación tienen las metas mensuales con las misiones diarias y con el XP?

### 4. Cola "Próximo Mes"

- **Estado**: PROPUESTA
- **Idea**: una cola donde aparcar metas o misiones que no caben este mes (por ejemplo, por el tope de 3) para retomarlas el mes siguiente.
- **Preguntas abiertas**: ¿se activan solas al empezar el mes o el usuario las elige? Depende de la idea 3.

### 5. Log de Momentos Memorables al tocar un día

- **Estado**: APROBADA (2026-12-07; **confirmada de forma explícita por el equipo el 2026-12-08**) → [D-008](DECISIONS.md). Texto de 1 línea, privado, capturado en la revisión matutina.
- **Idea**: al tocar un día de la cuadrícula se abre un registro breve de lo memorable de ese día, como las anotaciones al margen de un tracker en papel.
- **Preguntas abiertas**: ¿texto libre corto o también fotos? ¿Se comparte con el otro usuario o es privado?

## Ideas del lenguaje SISTEMA (Fase 4, D-026)

Propuestas apuntadas con la especificación de la Fase 4. Ninguna se implementa sin aprobación explícita.

### 6. Rangos por área

- **Estado**: PROPUESTA
- **Idea**: dar a los niveles de cada área un nombre visible de rango: E, D, C, B, A, S y, desde 1.000 h, DOMINIO.
- **Por qué encaja**: el sistema ya habla de niveles y DOMINIO (D-015); un rango corto se lee en 1 segundo y mantiene el tono de sistema sin añadir reglas nuevas.
- **Fase**: 6 (Tiempo).
- **Preguntas abiertas**: ¿qué horas corresponden a cada letra? ¿Sustituye al número de nivel o lo acompaña?

### 7. Ventana de estado en la pestaña Yo

- **Estado**: PROPUESTA
- **Idea**: una ventana de sistema con las horas por área como atributos del personaje (Mente, Cuerpo, Profesión, Familia).
- **Por qué encaja**: las 4 áreas ya son los atributos del personaje (D-015) y `SystemWindow` existe desde la Fase 4.
- **Fase**: 7 (Yo y celebraciones).

### 8. Títulos ganados por hitos reales

- **Estado**: PROPUESTA
- **Idea**: títulos como «Constante» o «Madrugador», que solo se ganan con hitos reales (rachas, revisiones a tiempo).
- **Por qué encaja**: recompensa solo progreso real, sin azar (reglas de trabajo); da algo nuevo cada pocas semanas (D-024, punto 3).
- **Fase**: 7 (Yo y celebraciones).
- **Preguntas abiertas**: ¿qué hitos exactos? ¿Se pueden perder?

### 9. Aviso de subida de nivel como ventana de sistema

- **Estado**: PROPUESTA
- **Idea**: al subir de nivel un área, una ventana de sistema con la aparición con brillo, en vez de un aviso normal.
- **Por qué encaja**: es un hito grande, el único caso en que las reglas de interfaz admiten un aviso que hay que cerrar.
- **Fase**: 7 (Yo y celebraciones).

### 10. Misiones ocultas

- **Estado**: PROPUESTA
- **Idea**: logros que no se anuncian hasta que se cumplen (por ejemplo, 30 revisiones de la mañana seguidas).
- **Por qué encaja**: novedad sin premios al azar: siempre se ganan con algo real (D-024, punto 3, «logros ocultos»).
- **Fase**: después de la 7.
- **Preguntas abiertas**: ¿cuántas? ¿Se ve que existen aunque no se sepa cuáles son?
