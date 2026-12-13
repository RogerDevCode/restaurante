#!/usr/bin/env python3
"""Monta los actos 1 (Swing) y 2 (PWA) del episodio V1 en el crudo que
consume render_leccion.py en modo serie "caja":

  /tmp/kilo/video-raw-caja/V1/{video.mp4,inicio.txt,driver.log}

Los VIDEO_PASO del Acto 1 vienen del driver Robot (epoch - inicio.txt);
los del Acto 2 vienen de pasos.json (t relativo), desplazados por la
duración del Acto 1. Ambos segmentos se normalizan a 1920x1080@30.
"""
import json
import re
import subprocess
import sys
from pathlib import Path

RAW_V1 = Path("/tmp/kilo/video-raw-v1")
DESTINO = Path("/tmp/kilo/video-raw-caja/V1")
BASE_MS = 1797114000000


def correr(cmd):
    res = subprocess.run(cmd, capture_output=True, text=True)
    if res.returncode != 0:
        print("CMD:", " ".join(cmd), file=sys.stderr)
        print(res.stdout[-3000:], file=sys.stderr)
        print(res.stderr[-3000:], file=sys.stderr)
        raise SystemExit("falló: " + cmd[0])


def duracion(ruta: Path) -> float:
    res = subprocess.run(
        ["ffprobe", "-v", "error", "-show_entries", "format=duration",
         "-of", "default=nw=1:nk=1", str(ruta)],
        capture_output=True, text=True, check=True)
    return float(res.stdout.strip())


def normalizar(origen: Path, destino: Path) -> None:
    correr(["ffmpeg", "-y", "-v", "error", "-i", str(origen),
            "-vf", "scale=1920:1080:force_original_aspect_ratio=decrease,"
                   "pad=1920:1080:(ow-iw)/2:(oh-ih)/2,fps=30,setsar=1,format=yuv420p",
            "-c:v", "libx264", "-preset", "veryfast", "-crf", "19", "-an", str(destino)])


def main() -> None:
    acto1 = RAW_V1 / "acto1"
    acto2 = RAW_V1 / "acto2"
    video1 = acto1 / "video.mp4"
    video2 = acto2 / "video.webm"
    for requerido in (video1, acto1 / "inicio.txt", acto1 / "driver.log", video2, acto2 / "pasos.json"):
        if not requerido.exists():
            raise SystemExit(f"falta {requerido}; grabe primero con videos/tools/grabar_v1.sh")

    DESTINO.mkdir(parents=True, exist_ok=True)
    seg1 = RAW_V1 / "seg1.mp4"
    seg2 = RAW_V1 / "seg2.mp4"
    normalizar(video1, seg1)
    normalizar(video2, seg2)
    d1 = duracion(seg1)
    d2 = duracion(seg2)
    lista = RAW_V1 / "concat.txt"
    lista.write_text(f"file '{seg1}'\nfile '{seg2}'\n", encoding="utf-8")
    montado = DESTINO / "video.mp4"
    correr(["ffmpeg", "-y", "-v", "error", "-f", "concat", "-safe", "0",
            "-i", str(lista), "-c:v", "libx264", "-preset", "veryfast", "-crf", "19",
            "-pix_fmt", "yuv420p", "-an", str(montado)])
    total = duracion(montado)
    print(f"acto1={d1:.1f}s acto2={d2:.1f}s montado={total:.1f}s")

    inicio1 = float((acto1 / "inicio.txt").read_text().strip())
    patron = re.compile(r"VIDEO_PASO\t(\d+)\t([^\t]+)\t(.+)")
    pasos = []
    for linea in (acto1 / "driver.log").read_text(encoding="utf-8", errors="replace").splitlines():
        m = patron.search(linea)
        if m:
            pasos.append((int(m.group(1)) / 1000.0 - inicio1, m.group(2).strip(), m.group(3).strip()))
    datos2 = json.loads((acto2 / "pasos.json").read_text(encoding="utf-8"))
    for p in datos2["pasos"]:
        pasos.append((d1 + float(p["t"]), p["titulo"], p["narracion"]))
    pasos.sort(key=lambda x: x[0])
    if not pasos:
        raise SystemExit("sin pasos en ninguno de los dos actos")

    (DESTINO / "inicio.txt").write_text(f"{BASE_MS / 1000.0:.3f}\n", encoding="utf-8")
    lineas = [f"VIDEO_PASO\t{BASE_MS + int(round(t * 1000))}\t{titulo}\t{narracion}"
              for t, titulo, narracion in pasos]
    (DESTINO / "driver.log").write_text("\n".join(lineas) + "\n", encoding="utf-8")
    print(f"pasos={len(pasos)} -> {DESTINO}")
    for t, titulo, _ in pasos:
        print(f"  {t:7.1f}s {titulo}")


if __name__ == "__main__":
    main()
