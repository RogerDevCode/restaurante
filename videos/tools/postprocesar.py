#!/usr/bin/env python3
"""Postproduccion de episodios del tutorial (plan F5).

Toma el video crudo de Playwright (videos/tools/grabar_pwa.py) y los
pasos narrados (pasos.json), genera la narracion con TTS espeak en
espanol (plan B de D1: voz real no disponible en este entorno), la
mezcla con ffmpeg en los instantes de cada paso y escribe el mp4
final, el .srt de subtitulos, un poster y el guion en texto.

Uso: python3 postprocesar.py M4        (o sin args: todos los crudos)
"""
import json
import os
import shutil
import subprocess
import sys
import wave

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
RAW = os.environ.get("VIDEO_RAW_DIR", "/tmp/kilo/video-raw")
OUT = os.path.join(ROOT, "videos", "mesonero")

SLUGS = {
    "M1": "ingreso-pin-y-seleccion-de-mesa",
    "M2": "armar-una-comanda",
    "M3": "indicaciones-y-variantes",
    "M4": "enviar-a-cocina",
    "M5": "comandas-enviadas-reimprimir-y-reenviar",
    "M6": "mesa-ocupada-y-precuenta",
}


def correr(cmd):
    print("+", " ".join(cmd[:6]), "...", flush=True)
    subprocess.run(cmd, check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)


def duracion(ruta):
    salida = subprocess.run(
        ["ffprobe", "-v", "quiet", "-show_entries", "format=duration",
         "-of", "csv=p=0", ruta], capture_output=True, text=True, check=True)
    return float(salida.stdout.strip())


def duracion_wav(ruta):
    with wave.open(ruta, "rb") as w:
        return w.getnframes() / float(w.getframerate())


def srt_ts(segundos):
    ms = int(round(segundos * 1000))
    h, ms = divmod(ms, 3600000)
    m, ms = divmod(ms, 60000)
    s, ms = divmod(ms, 1000)
    return f"{h:02d}:{m:02d}:{s:02d},{ms:03d}"


def procesar(codigo):
    carpeta = os.path.join(RAW, codigo)
    with open(os.path.join(carpeta, "pasos.json"), encoding="utf-8") as f:
        datos = json.load(f)
    pasos = datos["pasos"]
    titulo = datos["titulo"]
    video = os.path.join(carpeta, "video.webm")
    tmp = os.path.join(carpeta, "tts")
    os.makedirs(tmp, exist_ok=True)

    segmentos = []
    for i, paso in enumerate(pasos):
        wav = os.path.join(tmp, f"seg{i:02d}.wav")
        correr(["espeak", "-v", "es-la", "-s", "152", "-w", wav, paso["narracion"]])
        segmentos.append((paso, wav, duracion_wav(wav)))

    dur_video = duracion(video)
    fin_audio = segmentos[-1][0]["t"] + segmentos[-1][2] + 1.0
    pad = max(0.0, fin_audio - dur_video)
    total = max(dur_video, fin_audio)

    nombre = f"{codigo}-{SLUGS[codigo]}"
    os.makedirs(OUT, exist_ok=True)
    mp4 = os.path.join(OUT, nombre + ".mp4")

    cmd = ["ffmpeg", "-y", "-i", video,
           "-f", "lavfi", "-i", "anullsrc=channel_layout=stereo:sample_rate=44100"]
    for _, wav, _ in segmentos:
        cmd += ["-i", wav]
    filtros = [f"[0:v]tpad=stop_mode=clone:stop_duration={pad:.2f},"
               f"setpts=PTS-STARTPTS,format=yuv420p[v]"]
    mezcla = ["[1:a]atrim=0:" + f"{total:.2f}" + ",asetpts=PTS-STARTPTS[a0]"]
    for i, (paso, _, _) in enumerate(segmentos):
        ms = int(paso["t"] * 1000)
        idx = i + 2
        mezcla.append(f"[{idx}:a]adelay={ms}:all=1,apad=whole_dur={total:.2f}[a{i + 1}]")
    entradas = "".join(f"[a{j}]" for j in range(len(segmentos) + 1))
    mezcla.append(f"{entradas}amix=inputs={len(segmentos) + 1}:duration=first:normalize=0[a]")
    cmd += ["-filter_complex", ";".join(filtros + mezcla),
            "-map", "[v]", "-map", "[a]", "-t", f"{total:.2f}",
            "-c:v", "libx264", "-preset", "medium", "-crf", "19",
            "-c:a", "aac", "-b:a", "128k", "-movflags", "+faststart", mp4]
    correr(cmd)

    # Subtitulos .srt
    lineas = []
    for i, (paso, _, segdur) in enumerate(segmentos):
        ini = paso["t"]
        fin = ini + segdur + 0.4
        if i + 1 < len(segmentos):
            fin = max(fin, min(segmentos[i + 1][0]["t"] - 0.05, ini + segdur + 0.4))
        lineas.append(str(i + 1))
        lineas.append(f"{srt_ts(ini)} --> {srt_ts(max(fin, ini + 0.8))}")
        lineas.append(paso["narracion"])
        lineas.append("")
    with open(os.path.join(OUT, nombre + ".srt"), "w", encoding="utf-8") as f:
        f.write("\n".join(lineas))

    # Poster para el indice
    correr(["ffmpeg", "-y", "-ss", "3", "-i", mp4, "-frames:v", "1",
            "-vf", "scale=640:-1", os.path.join(OUT, nombre + "-poster.jpg")])

    # Guion en texto (entregable F1 versionado junto al video)
    with open(os.path.join(OUT, nombre + "-guion.txt"), "w", encoding="utf-8") as f:
        f.write(f"{codigo} — {titulo}\n\n")
        for i, paso in enumerate(pasos, 1):
            f.write(f"{i}. [{paso['titulo']}] {paso['narracion']}\n")

    print(f"EPISODIO_{codigo}_OK: {mp4} ({total:.1f}s)", flush=True)


def main():
    codigos = [c.upper() for c in sys.argv[1:]]
    if not codigos:
        codigos = sorted(d for d in os.listdir(RAW)
                         if os.path.isdir(os.path.join(RAW, d)) and d in SLUGS)
    for requerido in ("ffmpeg", "ffprobe", "espeak"):
        assert shutil.which(requerido), f"falta {requerido}"
    for codigo in codigos:
        procesar(codigo)
    print("POSTPRODUCCION_OK", flush=True)


if __name__ == "__main__":
    main()
