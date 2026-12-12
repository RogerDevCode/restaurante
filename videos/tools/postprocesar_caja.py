#!/usr/bin/env python3
"""Postproduccion de la serie de caja (C1-C7) del tutorial (plan F5).

Lee los marcadores VIDEO_PASO del driver Robot (epoch ms), genera la
narracion TTS (espeak es-la, plan B de D1), la mezcla en los instantes
de cada paso, quema un rotulo con el titulo del paso y escribe el mp4
final, el .srt, un poster y el guion en texto en videos/caja/.

Uso: python3 postprocesar_caja.py [C1 C2 ...]   (sin args: todos)
"""
import json
import os
import re
import shutil
import subprocess
import sys
import wave

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
RAW = os.environ.get("VIDEO_RAW_DIR_CAJA", "/tmp/kilo/video-raw-caja")
OUT = os.path.join(ROOT, "videos", "caja")
FUENTE = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"

EPISODIOS = {
    "C1": ("Atención de mesas y envío de comandas", "atencion-de-mesas-y-envio-de-comandas"),
    "C2": ("Cobro simple en dólares", "cobro-simple-en-dolares"),
    "C3": ("Pago mixto y desglose de impuestos", "pago-mixto-y-desglose-de-impuestos"),
    "C4": ("Reimprimir y reenviar desde caja", "reimprimir-y-reenviar-desde-caja"),
    "C5": ("Las tres anulaciones: fuga sin pago", "anulaciones-fuga-sin-pago"),
    "C6": ("Arqueo, Corte X y Cierre Z", "arqueo-corte-x-y-cierre-z"),
    "C7": ("Consultar el historial del día", "consultar-el-historial-del-dia"),
}


def correr(cmd):
    print("+", " ".join(cmd[:5]), "...", flush=True)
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


def leer_pasos(carpeta, codigo):
    with open(os.path.join(carpeta, "inicio.txt")) as f:
        inicio = float(f.read().strip())
    pasos = []
    patron = re.compile(r"VIDEO_PASO\t(\d+)\t([^\t]+)\t(.+)")
    with open(os.path.join(carpeta, "driver.log"), encoding="utf-8", errors="replace") as f:
        for linea in f:
            m = patron.search(linea)
            if m:
                pasos.append({
                    "t": int(m.group(1)) / 1000.0 - inicio,
                    "titulo": m.group(2).strip(),
                    "narracion": m.group(3).strip(),
                })
    assert pasos, f"sin marcadores VIDEO_PASO en {codigo}"
    return pasos


def procesar(codigo):
    titulo_ep, slug = EPISODIOS[codigo]
    carpeta = os.path.join(RAW, codigo)
    pasos = leer_pasos(carpeta, codigo)
    video = os.path.join(carpeta, "video.mp4")
    tmp = os.path.join(carpeta, "tts")
    os.makedirs(tmp, exist_ok=True)
    os.makedirs(OUT, exist_ok=True)

    segmentos = []
    for i, paso in enumerate(pasos):
        wav = os.path.join(tmp, f"seg{i:02d}.wav")
        correr(["espeak", "-v", "es-la", "-s", "152", "-w", wav, paso["narracion"]])
        segmentos.append((paso, wav, duracion_wav(wav)))

    dur_video = duracion(video)
    fin_audio = segmentos[-1][0]["t"] + segmentos[-1][2] + 1.0
    pad = max(0.0, fin_audio - dur_video)
    total = max(dur_video, fin_audio)

    # Rotulos quemados: un drawtext por paso, visible hasta el paso siguiente.
    cadena = f"[0:v]tpad=stop_mode=clone:stop_duration={pad:.2f},setpts=PTS-STARTPTS"
    for i, (paso, _, segdur) in enumerate(segmentos):
        txt = os.path.join(tmp, f"rotulo{i:02d}.txt")
        with open(txt, "w", encoding="utf-8") as f:
            f.write(f"{codigo} · {paso['titulo']}")
        fin = (segmentos[i + 1][0]["t"] if i + 1 < len(segmentos)
               else paso["t"] + segdur + 1.5)
        opt_font = f"fontfile={FUENTE}:" if os.path.exists(FUENTE) else ""
        cadena += (f",drawtext={opt_font}"
                   f"textfile={txt}:fontsize=30:fontcolor=white:"
                   f"box=1:boxcolor=black@0.6:boxborderw=12:x=24:y=20:"
                   f"enable='between(t,{paso['t']:.2f},{fin:.2f})'")
    cadena += ",format=yuv420p[v]"

    mezcla = [f"[1:a]atrim=0:{total:.2f},asetpts=PTS-STARTPTS[a0]"]
    for i, (paso, _, _) in enumerate(segmentos):
        ms = int(paso["t"] * 1000)
        mezcla.append(f"[{i + 2}:a]adelay={ms}:all=1,apad=whole_dur={total:.2f}[a{i + 1}]")
    entradas = "".join(f"[a{j}]" for j in range(len(segmentos) + 1))
    mezcla.append(f"{entradas}amix=inputs={len(segmentos) + 1}:duration=first:normalize=0[a]")

    nombre = f"{codigo}-{slug}"
    mp4 = os.path.join(OUT, nombre + ".mp4")
    cmd = ["ffmpeg", "-y", "-i", video,
           "-f", "lavfi", "-i", "anullsrc=channel_layout=stereo:sample_rate=44100"]
    for _, wav, _ in segmentos:
        cmd += ["-i", wav]
    cmd += ["-filter_complex", cadena + ";" + ";".join(mezcla),
            "-map", "[v]", "-map", "[a]", "-t", f"{total:.2f}",
            "-c:v", "libx264", "-preset", "medium", "-crf", "19",
            "-c:a", "aac", "-b:a", "128k", "-movflags", "+faststart", mp4]
    correr(cmd)

    lineas = []
    for i, (paso, _, segdur) in enumerate(segmentos):
        ini = paso["t"]
        fin = ini + segdur + 0.4
        lineas.append(str(i + 1))
        lineas.append(f"{srt_ts(ini)} --> {srt_ts(max(fin, ini + 0.8))}")
        lineas.append(paso["narracion"])
        lineas.append("")
    with open(os.path.join(OUT, nombre + ".srt"), "w", encoding="utf-8") as f:
        f.write("\n".join(lineas))

    correr(["ffmpeg", "-y", "-ss", "5", "-i", mp4, "-frames:v", "1",
            "-vf", "scale=640:-1", os.path.join(OUT, nombre + "-poster.jpg")])

    with open(os.path.join(OUT, nombre + "-guion.txt"), "w", encoding="utf-8") as f:
        f.write(f"{codigo} — {titulo_ep}\n\n")
        for i, paso in enumerate(pasos, 1):
            f.write(f"{i}. [{paso['titulo']}] {paso['narracion']}\n")

    print(f"EPISODIO_{codigo}_OK: {mp4} ({total:.1f}s, pasos={len(pasos)})", flush=True)


def main():
    codigos = [c.upper() for c in sys.argv[1:]]
    if not codigos:
        codigos = sorted(d for d in os.listdir(RAW)
                         if os.path.isdir(os.path.join(RAW, d)) and d in EPISODIOS)
    for requerido in ("ffmpeg", "ffprobe", "espeak"):
        assert shutil.which(requerido), f"falta {requerido}"
    for codigo in codigos:
        procesar(codigo)
    print("POSTPRODUCCION_CAJA_OK", flush=True)


if __name__ == "__main__":
    main()
