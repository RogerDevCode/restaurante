#!/usr/bin/env python3
"""
Monta el video final 960x540 con voz neural Santiago (edge-tts es-CL-LorenzoNeural)
a partir de:
  - video_raw.mp4 (captura x11grab de Xvfb)
  - inicio.txt (epoch en segundos del arranque de ffmpeg)
  - driver.log (marcadores VIDEO_PASO|epoch_ms|id|narracion)

Uso:
  python3 videos/tools/montar_video_variantes.py \
      <video_raw.mp4> <inicio.txt> <driver.log> <salida.mp4> [workdir_audio]
"""
import json
import os
import pathlib
import subprocess
import sys
import tempfile


VOZ = os.environ.get("VIDEO_VOZ_TTS", "es-CL-LorenzoNeural")
RITMO = os.environ.get("VIDEO_RITMO_TTS", "+5%")


def duracion_media(ruta: pathlib.Path) -> float:
    out = subprocess.check_output(
        [
            "ffprobe",
            "-v",
            "error",
            "-show_entries",
            "format=duration",
            "-of",
            "default=noprint_wrappers=1:nokey=1",
            str(ruta),
        ],
        text=True,
    ).strip()
    return float(out)


def sintetizar(texto: str, destino: pathlib.Path) -> float:
    cmd = [
        "edge-tts",
        "--voice",
        VOZ,
        f"--rate={RITMO}",
        "--text",
        texto,
        "--write-media",
        str(destino),
    ]
    res = subprocess.run(cmd, capture_output=True, text=True)
    if res.returncode != 0:
        # Respaldo con voz del proyecto si la voz primaria falla
        cmd_fb = [
            "edge-tts",
            "--voice",
            "es-VE-SebastianNeural",
            f"--rate={RITMO}",
            "--text",
            texto,
            "--write-media",
            str(destino),
        ]
        subprocess.run(cmd_fb, check=True)
    return duracion_media(destino)


def main() -> None:
    if len(sys.argv) < 5:
        print("Uso: montar_video_variantes.py <raw.mp4> <inicio.txt> <driver.log> <salida.mp4> [workdir]", file=sys.stderr)
        sys.exit(2)

    raw_mp4 = pathlib.Path(sys.argv[1])
    inicio_txt = pathlib.Path(sys.argv[2])
    driver_log = pathlib.Path(sys.argv[3])
    salida_mp4 = pathlib.Path(sys.argv[4])
    work_dir = pathlib.Path(sys.argv[5]) if len(sys.argv) > 5 else pathlib.Path(tempfile.mkdtemp(prefix="tts_var_"))
    work_dir.mkdir(parents=True, exist_ok=True)
    salida_mp4.parent.mkdir(parents=True, exist_ok=True)

    t0 = float(inicio_txt.read_text(encoding="utf-8").strip())
    dur_video = duracion_media(raw_mp4)

    pasos = []
    for linea in driver_log.read_text(encoding="utf-8", errors="replace").splitlines():
        if not linea.startswith("VIDEO_PASO|"):
            continue
        partes = linea.split("|", 3)
        if len(partes) < 4:
            continue
        epoch_s = int(partes[1]) / 1000.0
        paso_id = partes[2].strip()
        narracion = partes[3].strip()
        t_rel = max(0.3, epoch_s - t0)
        pasos.append((paso_id, t_rel, narracion))

    if not pasos:
        raise RuntimeError("No se encontraron marcadores VIDEO_PASO en " + str(driver_log))

    clips = []
    fin_anterior = 0.0
    for idx, (paso_id, t_rel, narracion) in enumerate(pasos):
        mp3 = work_dir / f"{idx:02d}_{paso_id}.mp3"
        dur_clip = sintetizar(narracion, mp3)
        inicio_audio = max(t_rel, fin_anterior + 0.35)
        fin_anterior = inicio_audio + dur_clip
        clips.append((paso_id, mp3, inicio_audio, dur_clip))
        print(f"TTS  {paso_id}: t={inicio_audio:.2f}s (dur={dur_clip:.2f}s) -> {narracion}", flush=True)

    dur_total_audio = fin_anterior + 0.8
    extra_pad = max(0.0, dur_total_audio - dur_video)

    # Construir filtro complejo ffmpeg:
    # - Input 0: video crudo (escalado 960x540 + tpad si el audio termina después)
    # - Inputs 1..N: clips mp3 con adelay + amix
    cmd = ["ffmpeg", "-y", "-v", "warning", "-i", str(raw_mp4)]
    for _, mp3, _, _ in clips:
        cmd.extend(["-i", str(mp3)])

    filtros = []
    v_filter = "[0:v]scale=960:540:flags=lanczos"
    if extra_pad > 0.05:
        v_filter += f",tpad=stop_mode=clone:stop_duration={extra_pad:.2f}"
    v_filter += "[vout]"
    filtros.append(v_filter)

    etiquetas_audio = []
    for i, (_, _, inicio_audio, _) in enumerate(clips, start=1):
        delay_ms = int(round(inicio_audio * 1000))
        etiqueta = f"a{i}"
        filtros.append(f"[{i}:a]adelay={delay_ms}|{delay_ms}[{etiqueta}]")
        etiquetas_audio.append(f"[{etiqueta}]")

    filtros.append(
        "".join(etiquetas_audio)
        + f"amix=inputs={len(clips)}:duration=longest:normalize=0,volume=1.15[aout]"
    )

    cmd.extend(
        [
            "-filter_complex",
            ";".join(filtros),
            "-map",
            "[vout]",
            "-map",
            "[aout]",
            "-c:v",
            "libx264",
            "-preset",
            "medium",
            "-crf",
            "24",
            "-pix_fmt",
            "yuv420p",
            "-c:a",
            "aac",
            "-b:a",
            "128k",
            "-movflags",
            "+faststart",
            str(salida_mp4),
        ]
    )
    subprocess.run(cmd, check=True)
    print(f"VIDEO_MONTADO_OK: {salida_mp4} (dur={max(dur_video, dur_total_audio):.1f}s)", flush=True)


if __name__ == "__main__":
    main()
