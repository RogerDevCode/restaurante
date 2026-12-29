#!/usr/bin/env python3
"""Ensambla tutorial_operaciones_mesa_1_a_5_HD.mp4 (+ .srt y hoja de contactos).

- Sintetiza narración con edge-tts (cache SHA-256 en /tmp/opencode/tts_cache_operaciones_mesa/).
- Dibuja elipses luminosas + flechas direccionales + etiqueta en las coordenadas
  EXACTAS emitidas por el driver Java (timestamps.json -> escenas[].focos[]).
- Coloca lower-third en zona segura (derecha del menú lateral, arriba de la barra de estado).
- Alinea duración audio/video con tpad (clona último frame si el TTS supera la toma).
- Normaliza audio (loudnorm), genera .srt exacto y aplica fade-out limpio al cierre.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import math
import subprocess
import sys
from pathlib import Path
from typing import Any

from PIL import Image, ImageDraw, ImageFont

FONT_BOLD = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
FONT_REG = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
CACHE_TTS = Path("/tmp/opencode/tts_cache_operaciones_mesa")

# Paleta coherente con el sistema (teal + ámbar de alto contraste para atención)
COLOR_ELIPSE = (255, 193, 7, 255)       # ámbar brillante
COLOR_ELIPSE_GLOW = (255, 193, 7, 85)
COLOR_FLECHA = (255, 87, 34, 255)       # naranja intenso (visible sobre teal, rojo, blanco)
COLOR_PILL_BG = (6, 63, 63, 232)        # verde petróleo marca
COLOR_PILL_BORDE = (0, 179, 164, 255)
COLOR_TEXTO = (255, 255, 255, 255)
COLOR_SUBTEXTO = (209, 242, 235, 255)


def run(cmd: list[str], check: bool = True) -> subprocess.CompletedProcess[str]:
    return subprocess.run(cmd, check=check, text=True, capture_output=True)


def ffprobe_duration(path: Path) -> float:
    out = run([
        "ffprobe", "-v", "error", "-show_entries", "format=duration",
        "-of", "default=noprint_wrappers=1:nokey=1", str(path),
    ]).stdout.strip()
    return float(out) if out else 0.0


def synthesize_tts(text: str, voice: str, rate: str, cache_dir: Path) -> Path:
    cache_dir.mkdir(parents=True, exist_ok=True)
    key = hashlib.sha256(f"{voice}|{rate}|{text}".encode("utf-8")).hexdigest()[:20]
    mp3 = cache_dir / f"{key}.mp3"
    if mp3.exists() and mp3.stat().st_size > 1000:
        return mp3
    run(["edge-tts", "--voice", voice, f"--rate={rate}", "--text", text, "--write-media", str(mp3)])
    if not mp3.exists() or mp3.stat().st_size < 1000:
        raise RuntimeError(f"TTS vacío para: {text[:50]}")
    return mp3


def load_font(path: str, size: int) -> ImageFont.FreeTypeFont:
    return ImageFont.truetype(path, size)


def draw_arrow(draw: ImageDraw.ImageDraw, x1: float, y1: float, x2: float, y2: float,
               color: tuple[int, int, int, int], width: int = 5, head_len: float = 18.0) -> None:
    # Sombra oscura sutil para legibilidad sobre cualquier fondo
    shadow = (0, 0, 0, 150)
    angle = math.atan2(y2 - y1, x2 - x1)
    wing = 0.48
    lx = x2 - head_len * math.cos(angle - wing)
    ly = y2 - head_len * math.sin(angle - wing)
    rx = x2 - head_len * math.cos(angle + wing)
    ry = y2 - head_len * math.sin(angle + wing)
    for dx, dy, col in [(2, 2, shadow), (0, 0, color)]:
        draw.line([(x1 + dx, y1 + dy), (x2 + dx, y2 + dy)], fill=col, width=width)
        draw.polygon([(x2 + dx, y2 + dy), (lx + dx, ly + dy), (rx + dx, ry + dy)], fill=col)


def render_lower_third(width: int, height: int, titulo: str, subtitulo: str, out_png: Path) -> None:
    img = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)
    f_tit = load_font(FONT_BOLD, 14)
    f_sub = load_font(FONT_REG, 11)
    tw = draw.textbbox((0, 0), titulo, font=f_tit)[2]
    sw = draw.textbbox((0, 0), subtitulo, font=f_sub)[2]
    pill_w = min(width - 250, max(tw, sw) + 34)
    pill_h = 40
    # Zona segura: a la derecha del menú lateral (x >= 232) y sobre el borde inferior (678..718),
    # sin tapar nunca btnOperacionesMesa (y = 638..676) ni Usuarios/Inventario.
    area_izq = 232
    area_der = width - 16
    px = area_izq + max(0, ((area_der - area_izq) - pill_w) // 2)
    py = height - pill_h - 2
    draw.rounded_rectangle([px + 2, py + 2, px + pill_w + 2, py + pill_h + 2],
                           radius=10, fill=(0, 0, 0, 105))
    draw.rounded_rectangle([px, py, px + pill_w, py + pill_h],
                           radius=10, fill=COLOR_PILL_BG, outline=COLOR_PILL_BORDE, width=2)
    draw.text((px + 16, py + 4), titulo, font=f_tit, fill=COLOR_TEXTO)
    draw.text((px + 16, py + 22), subtitulo, font=f_sub, fill=COLOR_SUBTEXTO)
    img.save(out_png)


def render_focus_overlay(width: int, height: int, foco: dict[str, Any], out_png: Path) -> None:
    img = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)
    x = int(foco["x"])
    y = int(foco["y"])
    w = max(24, int(foco["w"]))
    h = max(20, int(foco["h"]))
    etiqueta = str(foco.get("etiqueta", "")).strip()

    pad_x = max(8, min(16, int(w * 0.08)))
    pad_y = max(6, min(12, int(h * 0.22)))
    ex1 = max(6, min(width - 26, x - pad_x))
    ey1 = max(6, min(height - 26, y - pad_y))
    ex2 = max(ex1 + 20, min(width - 6, x + w + pad_x))
    ey2 = max(ey1 + 20, min(height - 6, y + h + pad_y))

    # Halo translúcido + doble elipse anti-aliased nítida
    draw.ellipse([ex1 - 4, ey1 - 4, ex2 + 4, ey2 + 4], outline=COLOR_ELIPSE_GLOW, width=8)
    draw.ellipse([ex1 + 2, ey1 + 2, ex2 + 2, ey2 + 2], outline=(0, 0, 0, 125), width=4)
    draw.ellipse([ex1, ey1, ex2, ey2], outline=COLOR_ELIPSE, width=4)

    f_lbl = load_font(FONT_BOLD, 13)
    bw, bh = 0, 0
    if etiqueta:
        bb = draw.textbbox((0, 0), etiqueta, font=f_lbl)
        bw, bh = (bb[2] - bb[0]) + 20, (bb[3] - bb[1]) + 10

    # Elegir lado inteligente:
    # 1) Elementos en cabecera (ey1 < 95): apuntar desde abajo para no tapar combos de cabecera.
    # 2) Elementos anchos (w >= 380): colocar arriba o abajo, nunca invadir el menú lateral.
    # 3) Elementos compactos: derecha preferida si cabe, luego izquierda si respeta sidebar (x >= 198).
    cx = (ex1 + ex2) / 2
    cy = (ey1 + ey2) / 2
    espacio_der = width - ex2
    espacio_izq_libre = ex1 - 198
    espacio_arr = ey1
    espacio_aba = (height - 48) - ey2
    arrow_h = 52
    arrow_v = 38

    if ey1 < 95 and espacio_aba >= bh + arrow_v + 12:
        align = "bottom"
        tx2, ty2 = cx, ey2 + 3
        tx1, ty1 = cx, ey2 + arrow_v
    elif w >= 380:
        if espacio_aba >= bh + arrow_v + 14:
            align = "bottom"
            tx2, ty2 = cx, ey2 + 3
            tx1, ty1 = cx, ey2 + arrow_v
        else:
            align = "top"
            tx2, ty2 = cx, ey1 - 3
            tx1, ty1 = cx, max(28, ey1 - arrow_v)
    elif espacio_der >= bw + arrow_h + 18:
        align = "right"
        tx2, ty2 = ex2 + 3, cy
        tx1, ty1 = min(width - bw - 14, ex2 + arrow_h), cy
    elif espacio_izq_libre >= bw + arrow_h + 14:
        align = "left"
        tx2, ty2 = ex1 - 3, cy
        tx1, ty1 = max(202 + bw, ex1 - arrow_h), cy
    elif espacio_arr >= bh + arrow_v + 10:
        align = "top"
        tx2, ty2 = cx, ey1 - 3
        tx1, ty1 = cx, max(28, ey1 - arrow_v)
    else:
        align = "bottom"
        tx2, ty2 = cx, ey2 + 3
        tx1, ty1 = cx, min(height - 56 - bh, ey2 + arrow_v)

    draw_arrow(draw, tx1, ty1, tx2, ty2, COLOR_FLECHA, width=5, head_len=16)

    if etiqueta:
        if align == "left":
            bx = max(196, int(tx1 - bw + 4))
            by = max(8, min(height - 50 - bh, int(ty1 - bh // 2)))
        elif align == "right":
            bx = min(width - bw - 8, int(tx1 - 4))
            by = max(8, min(height - 50 - bh, int(ty1 - bh // 2)))
        elif align == "top":
            bx = max(196, min(width - bw - 8, int(tx1 - bw // 2)))
            by = max(6, int(ty1 - bh - 3))
        else:
            bx = max(196, min(width - bw - 8, int(tx1 - bw // 2)))
            by = min(height - 48 - bh, int(ty1 + 3))
        draw.rounded_rectangle([bx + 2, by + 2, bx + bw + 2, by + bh + 2], radius=8, fill=(0, 0, 0, 125))
        draw.rounded_rectangle([bx, by, bx + bw, by + bh], radius=8,
                               fill=(255, 87, 34, 244), outline=(255, 255, 255, 235), width=2)
        draw.text((bx + 10, by + 4), etiqueta, font=f_lbl, fill=(255, 255, 255, 255))

    img.save(out_png)


def format_srt_time(seconds: float) -> str:
    ms = int(round(max(0.0, seconds) * 1000))
    hh = ms // 3_600_000
    mm = (ms % 3_600_000) // 60_000
    ss = (ms % 60_000) // 1000
    rem = ms % 1000
    return f"{hh:02d}:{mm:02d}:{ss:02d},{rem:03d}"


def split_srt_lines(text: str, max_chars: int = 84) -> str:
    words = text.split()
    lines: list[str] = []
    cur = ""
    for w in words:
        if cur and len(cur) + 1 + len(w) > max_chars:
            lines.append(cur)
            cur = w
        else:
            cur = f"{cur} {w}".strip()
    if cur:
        lines.append(cur)
    return "\n".join(lines[:3]) if len(lines) <= 3 else "\n".join([lines[0], " ".join(lines[1:])])


def build_scene_segment(
    mkv: Path,
    sc_guion: dict[str, Any],
    sc_ts: dict[str, Any],
    tts_mp3: Path,
    work_dir: Path,
    width: int,
    height: int,
    fps: int,
) -> tuple[Path, float]:
    sc_id = sc_guion["id"]
    t_ini = max(0.0, float(sc_ts["inicio_s"]))
    t_fin = max(t_ini + 0.5, float(sc_ts["fin_s"]))
    dur_video = t_fin - t_ini
    dur_audio = ffprobe_duration(tts_mp3)
    target_dur = max(dur_video, dur_audio + 0.5)
    pad_dur = max(0.0, target_dur - dur_video)

    lt_png = work_dir / f"{sc_id}_lt.png"
    render_lower_third(width, height, sc_guion["titulo"], sc_guion["subtitulo"], lt_png)

    inputs = ["-ss", f"{t_ini:.3f}", "-t", f"{dur_video:.3f}", "-i", str(mkv), "-i", str(lt_png)]
    focos = sc_ts.get("focos", [])
    foco_pngs: list[tuple[int, float, float]] = []
    idx_in = 2
    for n, f in enumerate(focos):
        f_png = work_dir / f"{sc_id}_foco_{n}.png"
        render_focus_overlay(width, height, f, f_png)
        inputs.extend(["-i", str(f_png)])
        rel_ini = max(0.0, min(dur_video, float(f.get("t_inicio", t_ini)) - t_ini))
        rel_fin = min(dur_video, max(rel_ini + 0.5, float(f.get("t_fin", t_fin)) - t_ini))
        foco_pngs.append((idx_in, rel_ini, rel_fin))
        idx_in += 1

    inputs.extend(["-i", str(tts_mp3)])
    idx_audio = idx_in

    vchain = [
        f"[0:v]scale={width}:{height}:flags=lanczos,fps={fps},format=rgba"
        + (f",tpad=stop_mode=clone:stop_duration={pad_dur:.3f}" if pad_dur > 0.02 else "")
        + "[v0]"
    ]
    # Overlays de foco (elipse + flecha + etiqueta) en su ventana exacta
    prev = "v0"
    for k, (inp_i, r_ini, r_fin) in enumerate(foco_pngs):
        nxt = f"vf{k}"
        vchain.append(
            f"[{prev}][{inp_i}:v]overlay=0:0:enable='between(t,{r_ini:.3f},{r_fin:.3f})'[{nxt}]"
        )
        prev = nxt
    # Lower-third persistente durante toda la escena
    vchain.append(f"[{prev}][1:v]overlay=0:0,format=yuv420p[vout]")

    # Audio TTS con silencio al final para calzar exactamente con target_dur
    vchain.append(
        f"[{idx_audio}:a]aresample=48000,aformat=channel_layouts=stereo,"
        f"apad=whole_dur={target_dur:.3f}[aout]"
    )

    seg_mp4 = work_dir / f"{sc_id}.mp4"
    cmd = [
        "ffmpeg", "-y", "-v", "warning",
        *inputs,
        "-filter_complex", ";".join(vchain),
        "-map", "[vout]", "-map", "[aout]",
        "-t", f"{target_dur:.3f}",
        "-c:v", "libx264", "-preset", "veryfast", "-crf", "19", "-pix_fmt", "yuv420p",
        "-c:a", "aac", "-b:a", "128k", "-ar", "48000", "-ac", "2",
        str(seg_mp4),
    ]
    run(cmd)
    return seg_mp4, ffprobe_duration(seg_mp4)


def make_contact_sheet(video: Path, out_png: Path, cols: int = 4, rows: int = 3) -> None:
    dur = ffprobe_duration(video)
    total = cols * rows
    tmp = out_png.parent / f"{out_png.stem}_frames"
    tmp.mkdir(parents=True, exist_ok=True)
    thumbs: list[Image.Image] = []
    for i in range(total):
        t = min(max(0.2, dur * (i + 0.5) / total), max(0.2, dur - 0.5))
        fp = tmp / f"f_{i:02d}.png"
        run([
            "ffmpeg", "-y", "-v", "error", "-ss", f"{t:.2f}", "-i", str(video),
            "-frames:v", "1", "-vf", "scale=480:270", str(fp),
        ])
        thumbs.append(Image.open(fp).convert("RGB"))
    sheet = Image.new("RGB", (cols * 480, rows * 270), (20, 20, 20))
    for i, im in enumerate(thumbs):
        sheet.paste(im, ((i % cols) * 480, (i // cols) * 270))
    sheet.save(out_png)


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--guion", required=True, type=Path)
    ap.add_argument("--mkv", type=Path)
    ap.add_argument("--timestamps", type=Path)
    ap.add_argument("--salida-mp4", type=Path)
    ap.add_argument("--salida-srt", type=Path)
    ap.add_argument("--contact-sheet", type=Path, default=Path("/tmp/opencode/contact_sheet_operaciones_mesa.png"))
    ap.add_argument("--work-dir", type=Path, default=Path("/tmp/opencode/video_mesas_build"))
    ap.add_argument("--dry-run", action="store_true", help="Solo valida guión, sintetiza TTS cacheado y genera SRT")
    args = ap.parse_args()

    guion = json.loads(args.guion.read_text(encoding="utf-8"))
    voz = guion["voz"]
    vel = guion.get("velocidad", "+0%")
    width, height = guion.get("resolucion", [1280, 720])
    fps = int(guion.get("fps", 24))
    fade_out_s = float(guion.get("fade_out_s", 1.5))
    salida_mp4 = args.salida_mp4 or Path(guion["salida_mp4"])
    salida_srt = args.salida_srt or Path(guion["salida_srt"])
    escenas = guion["escenas"]

    tts_paths: dict[str, Path] = {}
    srt_lines: list[str] = []
    t_cursor = 0.0
    for idx, sc in enumerate(escenas, start=1):
        mp3 = synthesize_tts(sc["locucion"], voz, vel, CACHE_TTS)
        dur = ffprobe_duration(mp3)
        tts_paths[sc["id"]] = mp3
        if args.dry_run:
            srt_lines.append(
                f"{idx}\n{format_srt_time(t_cursor)} --> {format_srt_time(t_cursor + dur)}\n"
                f"{split_srt_lines(sc['locucion'])}\n"
            )
            t_cursor += dur + 0.5
        print(f"TTS {sc['id']}: {dur:.2f}s")

    if args.dry_run:
        salida_srt.parent.mkdir(parents=True, exist_ok=True)
        salida_srt.write_text("\n".join(srt_lines), encoding="utf-8")
        print(f"DRY_RUN_OK total_audio={t_cursor:.1f}s srt={salida_srt}")
        return 0

    if not args.mkv or not args.timestamps:
        print("ERROR: --mkv y --timestamps son obligatorios fuera de --dry-run", file=sys.stderr)
        return 2

    ts_raw = json.loads(args.timestamps.read_text(encoding="utf-8"))
    ts_map = {e["id"]: e for e in ts_raw["escenas"]}
    faltan = [sc["id"] for sc in escenas if sc["id"] not in ts_map]
    if faltan:
        raise RuntimeError(f"Faltan escenas en timestamps.json: {faltan}")

    work = args.work_dir
    work.mkdir(parents=True, exist_ok=True)
    segmentos: list[Path] = []
    srt_real: list[str] = []
    acum = 0.0
    for idx, sc in enumerate(escenas, start=1):
        sc_id = sc["id"]
        seg, seg_dur = build_scene_segment(
            args.mkv, sc, ts_map[sc_id], tts_paths[sc_id], work, width, height, fps
        )
        segmentos.append(seg)
        aud_dur = ffprobe_duration(tts_paths[sc_id])
        srt_real.append(
            f"{idx}\n{format_srt_time(acum)} --> {format_srt_time(acum + min(aud_dur, seg_dur))}\n"
            f"{split_srt_lines(sc['locucion'])}\n"
        )
        print(f"SEG {sc_id}: video={seg_dur:.2f}s audio={aud_dur:.2f}s focos={len(ts_map[sc_id].get('focos', []))}")
        acum += seg_dur

    concat_txt = work / "concat.txt"
    concat_txt.write_text("\n".join(f"file '{p.resolve()}'" for p in segmentos) + "\n", encoding="utf-8")
    joined = work / "joined.mp4"
    run(["ffmpeg", "-y", "-v", "warning", "-f", "concat", "-safe", "0", "-i", str(concat_txt),
         "-c", "copy", str(joined)])

    total_dur = ffprobe_duration(joined)
    fade_start = max(0.0, total_dur - fade_out_s)
    salida_mp4.parent.mkdir(parents=True, exist_ok=True)
    run([
        "ffmpeg", "-y", "-v", "warning", "-i", str(joined),
        "-vf", f"fade=t=out:st={fade_start:.3f}:d={fade_out_s:.3f},format=yuv420p",
        "-af", f"loudnorm=I=-16:TP=-1.5:LRA=11,afade=t=out:st={fade_start:.3f}:d={fade_out_s:.3f}",
        "-c:v", "libx264", "-preset", "medium", "-crf", "20", "-pix_fmt", "yuv420p",
        "-c:a", "aac", "-b:a", "128k", "-ar", "48000", "-ac", "2",
        "-movflags", "+faststart",
        str(salida_mp4),
    ])

    salida_srt.parent.mkdir(parents=True, exist_ok=True)
    salida_srt.write_text("\n".join(srt_real), encoding="utf-8")
    make_contact_sheet(salida_mp4, args.contact_sheet)
    final_dur = ffprobe_duration(salida_mp4)
    print(f"ENSAMBLADO_OK mp4={salida_mp4} dur={final_dur:.2f}s size={salida_mp4.stat().st_size} srt={salida_srt} sheet={args.contact_sheet}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
