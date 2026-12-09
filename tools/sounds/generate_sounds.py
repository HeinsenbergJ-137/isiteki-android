"""Genera los sonidos propios de Isiteki (Fase 5, D-030; hito de la Fase 8, D-034) en app/src/main/res/raw.

Reproducible y sin descargas: solo la biblioteca estándar de Python. Tonos puros (seno con un
armónico suave) con envolvente de ataque y caída cortos, nada estridente. Salida en WAV PCM
de 16 bits mono a 22.050 Hz: SoundPool lo reproduce igual que un OGG y no hace falta ningún
codificador instalado.

Uso, desde la raíz del repo:  python tools/sounds/generate_sounds.py
"""

import math
import struct
import wave
from pathlib import Path

RATE = 22050
OUT = Path(__file__).resolve().parents[2] / "app" / "src" / "main" / "res" / "raw"

# Notas (Hz)
C5, E5, G5, A5, C6, E6 = 523.25, 659.25, 783.99, 880.00, 1046.50, 1318.51


def tone(freq, start, length, gain=0.5, attack=0.008, release=None):
    """Una nota: (inicio s, duración s) con envolvente lineal de ataque y caída exponencial."""
    release = release if release is not None else length
    return (freq, start, length, gain, attack, release)


def render(notes, total):
    n = int(total * RATE)
    buf = [0.0] * n
    for freq, start, length, gain, attack, release in notes:
        first = int(start * RATE)
        count = int(length * RATE)
        for i in range(count):
            idx = first + i
            if idx >= n:
                break
            t = i / RATE
            env = min(1.0, t / attack) * math.exp(-4.0 * t / release)
            # Seno con un segundo armónico suave: más cálido que un seno puro.
            s = math.sin(2 * math.pi * freq * t) + 0.18 * math.sin(4 * math.pi * freq * t)
            buf[idx] += gain * env * s
    # Fundido final de 10 ms para que no haya clic.
    fade = int(0.010 * RATE)
    for i in range(fade):
        buf[n - 1 - i] *= i / fade
    peak = max(1e-9, max(abs(x) for x in buf))
    scale = 0.7 / peak  # deja margen: nunca satura
    return [int(max(-1.0, min(1.0, x * scale)) * 32767) for x in buf]


def write(name, samples):
    OUT.mkdir(parents=True, exist_ok=True)
    with wave.open(str(OUT / f"{name}.wav"), "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes(struct.pack(f"<{len(samples)}h", *samples))


SOUNDS = {
    # 120 ms: dos notas ascendentes (cada hábito marcado).
    "marca": ([tone(E5, 0.000, 0.060), tone(A5, 0.055, 0.065)], 0.120),
    # 400 ms: tres notas ascendentes (el primer hábito del día, «DÍA QUE CUENTA»).
    "dia_cuenta": ([tone(C5, 0.00, 0.14), tone(E5, 0.12, 0.14), tone(G5, 0.24, 0.16)], 0.400),
    # 800 ms: acorde que sube y se abre (todos los hábitos de hoy).
    "dia_completo": (
        [
            tone(C5, 0.00, 0.80, 0.35),
            tone(E5, 0.08, 0.72, 0.35),
            tone(G5, 0.16, 0.64, 0.35),
            tone(C6, 0.26, 0.54, 0.35),
            tone(E6, 0.36, 0.44, 0.25),
        ],
        0.800,
    ),
    # 1,2 s: dos pulsos claros (aviso de hábito con hora).
    "aviso_habito": ([tone(A5, 0.00, 0.40, release=0.35), tone(A5, 0.55, 0.60, release=0.45)], 1.200),
    # 1 s: tres notas que bajan y suben (fin del enfoque, Fase 7).
    "fin_enfoque": ([tone(G5, 0.00, 0.30), tone(C5, 0.30, 0.30), tone(C6, 0.60, 0.40, release=0.35)], 1.000),
    # 1,5 s: arpegio que sube de dos en dos y se queda abierto (celebración grande de un hito, Fase 8).
    "hito": (
        [
            tone(C5, 0.00, 0.30, 0.40),
            tone(G5, 0.10, 0.30, 0.40),
            tone(E5, 0.30, 1.20, 0.30, release=1.0),
            tone(C6, 0.40, 1.10, 0.30, release=1.0),
            tone(G5, 0.50, 1.00, 0.25, release=0.9),
            tone(E6, 0.62, 0.88, 0.22, release=0.8),
        ],
        1.500,
    ),
}


if __name__ == "__main__":
    for name, (notes, total) in SOUNDS.items():
        write(name, render(notes, total))
        print(f"{name}.wav · {int(total * 1000)} ms")
