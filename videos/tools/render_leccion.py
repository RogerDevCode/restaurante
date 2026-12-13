#!/usr/bin/env python3
"""Render de lecciones del tutorial con estructura didáctica y voz neural.

Técnica: Primeros Principios de Instrucción de Merrill, operacionalizados como
    problema -> activación -> demostración completa -> desglose -> práctica
    guiada -> prueba de transferencia -> resumen.
Cada episodio dura 5-8 minutos y contiene una pausa real de práctica.

Entradas:
  - video crudo de /tmp/kilo/video-raw (M) o /tmp/kilo/video-raw-caja (C)
  - marcadores de pasos (pasos.json o driver.log)
  - definición de lección en videos/tools/lecciones/<CODIGO>.json

Salida por defecto: videos/pilotos/<CODIGO>-<slug>-piloto.{mp4,srt,jpg,txt}

Uso:
  python3 videos/tools/render_leccion.py M4
  python3 videos/tools/render_leccion.py C2 --voz es-VE-SebastianNeural
  python3 videos/tools/render_leccion.py M4 --forzar
"""
from __future__ import annotations

import argparse
import hashlib
import json
import math
import os
import re
import shutil
import subprocess
import sys
from dataclasses import dataclass, field
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
VIDEOS = ROOT / "videos"
TOOLS = Path(__file__).resolve().parent
LECCIONES = TOOLS / "lecciones"
RAW_M = Path(os.environ.get("VIDEO_RAW_DIR", "/tmp/kilo/video-raw"))
RAW_C = Path(os.environ.get("VIDEO_RAW_DIR_CAJA", "/tmp/kilo/video-raw-caja"))
WORK = Path(os.environ.get("VIDEO_WORK", "/tmp/opencode/render_video"))

W, H, FPS = 1920, 1080, 30
BARRA = 62  # alto de la barra superior (overlay); el video va debajo
FUENTE_BOLD = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
FUENTE_REG = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"

# Paleta del índice HTML de videos.
BG = (15, 20, 25)
CARD = (26, 33, 41)
CARD2 = (34, 43, 54)
INK = (232, 238, 244)
MUTED = (147, 164, 181)
AMBER = (224, 164, 88)
TEAL = (79, 157, 143)
GREEN = (110, 200, 150)
RED = (225, 110, 105)

VOZ_DEFECTO = "es-VE-PaolaNeural"
RATE_DEFECTO = "-5%"


def correr(cmd: list[str], *, descripcion: str = "") -> None:
    if descripcion:
        print(f"  · {descripcion}", flush=True)
    res = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
    if res.returncode != 0:
        print("CMD: " + " ".join(cmd), file=sys.stderr)
        print(res.stdout[-4000:], file=sys.stderr)
        print(res.stderr[-4000:], file=sys.stderr)
        raise RuntimeError(f"falló: {descripcion or cmd[0]}")


def duracion(ruta: Path) -> float:
    res = subprocess.run(
        ["ffprobe", "-v", "error", "-show_entries", "format=duration",
         "-of", "default=nw=1:nk=1", str(ruta)],
        capture_output=True, text=True, check=True)
    valor = res.stdout.strip()
    return float(valor) if valor and valor != "N/A" else 0.0


def fuente(tam: int, negrita: bool = False) -> ImageFont.FreeTypeFont:
    return ImageFont.truetype(FUENTE_BOLD if negrita else FUENTE_REG, tam)


def envolver(draw: ImageDraw.ImageDraw, texto: str, fnt: ImageFont.FreeTypeFont,
             ancho: int) -> list[str]:
    palabras = texto.split()
    lineas: list[str] = []
    actual = ""
    for palabra in palabras:
        prueba = (actual + " " + palabra).strip()
        if draw.textlength(prueba, font=fnt) <= ancho:
            actual = prueba
        else:
            if actual:
                lineas.append(actual)
            actual = palabra
    if actual:
        lineas.append(actual)
    return lineas or [""]


def acortar(texto: str, maximo: int) -> str:
    if len(texto) <= maximo:
        return texto
    corte = texto[:maximo].rsplit(" ", 1)[0].rstrip(" ,.;:")
    return corte + "…"


def dibujar_parrafo(draw: ImageDraw.ImageDraw, texto: str, fnt: ImageFont.FreeTypeFont,
                    x: int, y: int, ancho: int, color=INK, interlineado: float = 1.32,
                    max_lineas: int | None = None) -> int:
    lineas = envolver(draw, texto, fnt, ancho)
    if max_lineas and len(lineas) > max_lineas:
        lineas = lineas[:max_lineas]
        lineas[-1] = acortar(lineas[-1], max(20, len(lineas[-1]) - 1))
    alto = int(fnt.size * interlineado)
    for linea in lineas:
        draw.text((x, y), linea, font=fnt, fill=color)
        y += alto
    return y


def tarjeta(ruta: Path, *, kicker: str, titulo: str, lineas: list[str] | None = None,
            estilo: str = "normal", pie: str | None = None, codigo: str | None = None,
            acento=AMBER, pausa_segundos: int | None = None) -> None:
    img = Image.new("RGB", (W, H), BG)
    d = ImageDraw.Draw(img)
    d.rectangle([0, 0, W, 12], fill=acento)

    if codigo:
        caja = (1592, 72, 1848, 156)
        d.rounded_rectangle(caja, radius=18, fill=CARD, outline=acento, width=3)
        f_cod = fuente(44, True)
        ancho = d.textlength(codigo, font=f_cod)
        d.text(((caja[0] + caja[2] - ancho) / 2, 88), codigo, font=f_cod, fill=acento)

    d.text((120, 150), kicker.upper(), font=fuente(33, True), fill=acento)

    if estilo == "cita":
        y = dibujar_parrafo(d, titulo, fuente(55, True), 120, 230, 1580, INK, 1.28)
    elif estilo == "prueba":
        y = dibujar_parrafo(d, titulo, fuente(52, True), 120, 222, 1580, INK, 1.24)
        y += 30
        for linea in lineas or []:
            f_op = fuente(40)
            d.rounded_rectangle((120, y - 8, 1800, y + 58), radius=12, fill=CARD)
            d.text((150, y), linea, font=f_op, fill=INK)
            y += 78
    elif estilo == "resumen":
        y = dibujar_parrafo(d, titulo, fuente(58, True), 120, 220, 1580, INK, 1.26)
        y += 34
        for i, linea in enumerate(lineas or [], start=1):
            f_num = fuente(54, True)
            d.text((120, y - 6), f"{i}", font=f_num, fill=acento)
            y = dibujar_parrafo(d, linea, fuente(40), 190, y, 1580, INK, 1.32)
            y += 26
    else:
        y = dibujar_parrafo(d, titulo, fuente(64, True), 120, 222, 1580, INK, 1.24)
        y += 34
        for linea in lineas or []:
            d.ellipse((124, y + 14, 140, y + 30), fill=acento)
            y = dibujar_parrafo(d, linea, fuente(40), 170, y, 1580, INK, 1.32)
            y += 22

    if pausa_segundos is not None:
        centro_x, centro_y, radio = 960, 610, 182
        d.ellipse((centro_x - radio, centro_y - radio, centro_x + radio, centro_y + radio),
                  outline=acento, width=8)
        d.text((120, 842), "Cuando termines, continúa el video.",
               font=fuente(34), fill=MUTED)

    d.line((120, 1004, 1800, 1004), fill=(46, 57, 71), width=2)
    if pie:
        d.text((120, 958), pie, font=fuente(27), fill=MUTED)
    d.text((120, 1022), "Restaurante 2026 · Tutorial interno · datos de demostración",
           font=fuente(22), fill=(100, 115, 130))
    ruta.parent.mkdir(parents=True, exist_ok=True)
    img.save(ruta)


def tarjeta_pausa(ruta: Path, *, kicker: str, titulo: str, instruccion: str,
                  segundos: int, codigo: str, acento=AMBER) -> None:
    tarjeta(ruta, kicker=kicker, titulo=titulo, lineas=[instruccion], estilo="normal",
            pie=f"PAUSA · {segundos} segundos", codigo=codigo, acento=acento,
            pausa_segundos=segundos)


def overlay(ruta: Path, *, paso: int, total: int, titulo: str, caption: str = "",
            demo: bool = False) -> None:
    """Barra compacta en la franja superior: no tapa pestañas ni botones."""
    img = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    acento = TEAL if demo else AMBER

    alto = 62
    d.rectangle((0, 0, W, alto), fill=(15, 20, 25, 252))
    d.rectangle((0, alto - 3, W, alto), fill=acento)

    etiqueta = "DEMOSTRACIÓN COMPLETA" if demo else f"PASO {paso} DE {total}"
    f_et = fuente(23, True)
    d.text((34, 18), etiqueta, font=f_et, fill=acento)
    x = 34 + int(d.textlength(etiqueta, font=f_et)) + 26
    d.rectangle((x - 15, 15, x - 13, alto - 15), fill=(70, 84, 98))
    d.text((x, 12), acortar(titulo, 74), font=fuente(30, True), fill=INK)

    ruta.parent.mkdir(parents=True, exist_ok=True)
    img.save(ruta)


def calcular_crop(objetivo: dict) -> tuple[int, int, int, int]:
    """Recorte 16:9 centrado en el componente, con margen para respirar."""
    x, y = float(objetivo["x"]), float(objetivo["y"])
    w, h = float(objetivo["w"]), float(objetivo["h"])
    cx, cy = x + w / 2, y + h / 2
    crop_w = max(w * 2.6, 560.0)
    crop_h = crop_w * 9 / 16
    if crop_h < h * 1.5:
        crop_h = h * 1.5
        crop_w = crop_h * 16 / 9
    if crop_w > W:
        crop_w, crop_h = float(W), float(H)
    ox = min(max(cx - crop_w / 2, 0.0), W - crop_w)
    oy = min(max(cy - crop_h / 2, 0.0), H - crop_h)
    # El centro del objetivo queda entre el 20 % y el 82 % del alto final:
    # nunca bajo la barra superior ni pegado al borde inferior.
    oy = min(max(oy, cy - crop_h * 0.82), cy - crop_h * 0.20)
    oy = min(max(oy, 0.0), H - crop_h)
    return int(round(ox)), int(round(oy)), int(round(crop_w)), int(round(crop_h))


def dibujar_resalte(ruta: Path, crop: tuple[int, int, int, int], objetivo: dict) -> None:
    """PNG 1920x1080 con elipse (botón/switch) o flecha (campo) sobre el objetivo ya ampliado."""
    ox, oy, cw, ch = crop
    img = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    color = AMBER + (255,)
    mx0 = (float(objetivo["x"]) - ox) / cw * W
    my0 = (float(objetivo["y"]) - oy) / ch * H
    mx1 = (float(objetivo["x"]) + float(objetivo["w"]) - ox) / cw * W
    my1 = (float(objetivo["y"]) + float(objetivo["h"]) - oy) / ch * H
    pad = 14
    pad_y = min(60.0, max(14.0, (my1 - my0) * 0.35))
    if objetivo.get("tipo", "elipse") == "flecha" and mx0 > 360:
        tipx, tipy = mx0 - 26, (my0 + my1) / 2
        d.rectangle((tipx - 300, tipy - 15, tipx - 58, tipy + 15), fill=color)
        d.polygon([(tipx, tipy), (tipx - 70, tipy - 42), (tipx - 70, tipy + 42)], fill=color)
    elif objetivo.get("tipo", "elipse") == "flecha":
        tipx, tipy = (mx0 + mx1) / 2, my0 - 26
        d.rectangle((tipx - 15, max(70, tipy - 240), tipx + 15, tipy - 58), fill=color)
        d.polygon([(tipx, tipy), (tipx - 42, tipy - 70), (tipx + 42, tipy - 70)], fill=color)
    else:
        d.ellipse((mx0 - pad, my0 - pad_y, mx1 + pad, my1 + pad_y), outline=color, width=9)
    ruta.parent.mkdir(parents=True, exist_ok=True)
    img.save(ruta)


def tts(texto: str, cache: Path, voz: str, rate: str) -> tuple[Path, float]:
    cache.mkdir(parents=True, exist_ok=True)
    clave = hashlib.sha256(f"{voz}|{rate}|{texto}".encode("utf-8")).hexdigest()[:24]
    mp3 = cache / f"{clave}.mp3"
    wav = cache / f"{clave}.wav"
    if not mp3.exists():
        correr([sys.executable, "-m", "edge_tts", "--voice", voz, f"--rate={rate}",
                "--text", texto, "--write-media", str(mp3)],
               descripcion=f"voz {len(texto)} caracteres")
    if not wav.exists():
        correr(["ffmpeg", "-y", "-v", "error", "-i", str(mp3), "-ar", "48000",
                "-ac", "2", "-c:a", "pcm_s16le", str(wav)],
               descripcion="normalizando voz a wav")
    return wav, duracion(wav)


def render_estatico(imagen: Path, segundos: float, salida: Path,
                    extra_filtro: str | None = None) -> None:
    filtro = "scale=1920:1080,fps=30,format=yuv420p"
    if extra_filtro:
        filtro += "," + extra_filtro
    correr(["ffmpeg", "-y", "-v", "error", "-loop", "1", "-framerate", "30",
            "-i", str(imagen), "-t", f"{segundos:.3f}", "-vf", filtro,
            "-c:v", "libx264", "-preset", "veryfast", "-crf", "20",
            "-pix_fmt", "yuv420p", "-an", str(salida)],
           descripcion=f"tarjeta {segundos:.1f}s")


def render_clip(raw: Path, inicio: float, base: float, salida: Path,
                capa: Path | None = None, freeze: float = 0.0,
                progreso: bool = False, total_progreso: float = 1.0,
                zoom_crop: tuple[int, int, int, int] | None = None,
                resalte: Path | None = None) -> None:
    # La barra superior ocupa los primeros 62 px: el crudo se escala debajo
    # para no tapar las pestañas ni el encabezado de la aplicación.
    # Con zoom, el crop llena el cuadro y la barra va encima.
    if zoom_crop:
        zx, zy, zw, zh = zoom_crop
        filtro_base = (f"crop={zw}:{zh}:{zx}:{zy},scale=1920:1080,fps=30,"
                       "setsar=1,format=yuv420p")
    else:
        filtro_base = (f"scale=1920:{H - BARRA}:force_original_aspect_ratio=decrease,"
                       f"pad={W}:{H}:(ow-iw)/2:{BARRA},fps=30,setsar=1,format=yuv420p")
    total = base + freeze
    if capa:
        fc = f"[0:v]{filtro_base}[base];[base][1:v]overlay=0:0:format=auto[top]"
        actual = "top"
        if resalte:
            fc += ";[top][2:v]overlay=0:0:format=auto[hl]"
            actual = "hl"
        if freeze > 0:
            fc += f";[{actual}]tpad=stop_mode=clone:stop_duration={freeze:.3f}[fz]"
            actual = "fz"
        if progreso:
            fc += (f";[{actual}]drawbox=x=0:y=1068:w='iw*t/{max(total_progreso, 0.1):.3f}'"
                   ":h=12:color=0xE0A458@0.9:t=fill[v]")
        else:
            fc += f";[{actual}]null[v]"
        cmd = ["ffmpeg", "-y", "-v", "error", "-ss", f"{inicio:.3f}", "-t", f"{base:.3f}",
               "-i", str(raw), "-loop", "1", "-i", str(capa)]
        if resalte:
            cmd += ["-loop", "1", "-i", str(resalte)]
        cmd += ["-filter_complex", fc, "-map", "[v]", "-t", f"{total:.3f}",
                "-c:v", "libx264", "-preset", "veryfast", "-crf", "20",
                "-pix_fmt", "yuv420p", "-an", str(salida)]
        correr(cmd, descripcion=f"clip paso {inicio:.1f}s +{base:.1f}s freeze {freeze:.1f}s")
    else:
        filtro = filtro_base
        if freeze > 0:
            filtro += f",tpad=stop_mode=clone:stop_duration={freeze:.3f}"
        correr(["ffmpeg", "-y", "-v", "error", "-ss", f"{inicio:.3f}", "-t", f"{base:.3f}",
                "-i", str(raw), "-vf", filtro, "-t", f"{total:.3f}",
                "-c:v", "libx264", "-preset", "veryfast", "-crf", "20",
                "-pix_fmt", "yuv420p", "-an", str(salida)],
               descripcion=f"clip {inicio:.1f}s +{base:.1f}s")


def render_pausa(imagen: Path, segundos: int, salida: Path, retardo: float = 0.0,
                 total: float | None = None) -> None:
    total = total if total is not None else float(segundos)
    expr = f"max(0\\,{segundos}-max(0\\,t-{retardo:.3f}))"
    filtro = (
        f"drawtext=fontfile={FUENTE_BOLD}:"
        f"text='%{{eif\\:{expr}\\:d}}':"
        "fontsize=190:fontcolor=0xE0A458:x=(w-text_w)/2:y=515,"
        f"drawbox=x=0:y=1068:w='iw*min(1\\,t/{max(total, 0.1):.3f})'"
        ":h=12:color=0xE0A458@0.9:t=fill"
    )
    render_estatico(imagen, float(total), salida, filtro)


@dataclass
class Beat:
    clave: str
    seccion: str
    tipo: str  # tarjeta | clip | pausa
    titulo: str
    narracion: str = ""
    estilo: str = "normal"
    lineas: list[str] = field(default_factory=list)
    acento: tuple = AMBER
    pie: str | None = None
    imagen: Path | None = None
    raw_inicio: float = 0.0
    raw_base: float = 0.0
    capa: Path | None = None
    freeze: float = 0.0
    progreso: bool = False
    total_progreso: float = 1.0
    pausa_segundos: int | None = None
    retardo_pausa: float = 0.0
    audios: list[tuple[float, str]] = field(default_factory=list)
    zoom_crop: tuple[int, int, int, int] | None = None
    resalte: Path | None = None
    # calculado
    video: Path | None = None
    duracion_video: float = 0.0
    inicio_linea: float = 0.0
    cues: list[tuple[float, float, str]] = field(default_factory=list)


def marcadores(codigo: str, serie: str) -> tuple[Path, float, list[dict]]:
    if serie == "mesonero":
        carpeta = RAW_M / codigo
        raw = carpeta / "video.webm"
        with open(carpeta / "pasos.json", encoding="utf-8") as f:
            datos = json.load(f)
        pasos = [{"t": float(p["t"]), "titulo": p["titulo"], "narracion": p["narracion"]}
                 for p in datos["pasos"]]
    else:
        carpeta = RAW_C / codigo
        raw = carpeta / "video.mp4"
        inicio = float((carpeta / "inicio.txt").read_text().strip())
        pasos = []
        patron = re.compile(r"VIDEO_PASO\t(\d+)\t([^\t]+)\t(.+)")
        for linea in (carpeta / "driver.log").read_text(encoding="utf-8",
                                                       errors="replace").splitlines():
            m = patron.search(linea)
            if m:
                pasos.append({"t": int(m.group(1)) / 1000.0 - inicio,
                              "titulo": m.group(2).strip(),
                              "narracion": m.group(3).strip()})
    pasos.sort(key=lambda p: p["t"])
    return raw, duracion(raw), pasos


def construir(codigo: str, spec: dict, voz: str, rate: str, forzar: bool,
              sin_desglose: bool = False, directo: bool = False) -> list[Beat]:
    serie = spec["serie"]
    raw, raw_dur, pasos = marcadores(codigo, serie)
    t0 = max(0.0, pasos[0]["t"] - 1.0)
    t_fin = min(raw_dur, pasos[-1]["t"] + 7.0)
    cache = WORK / codigo / "tts"
    tarjetas = WORK / codigo / "tarjetas"
    clips = WORK / codigo / "clips"
    for d in (tarjetas, clips):
        d.mkdir(parents=True, exist_ok=True)

    beats: list[Beat] = []

    def add_tarjeta(clave, seccion, kicker, titulo, narracion, **kw):
        img = tarjetas / f"{clave}.png"
        tarjeta(img, kicker=kicker, titulo=titulo, codigo=codigo,
                lineas=kw.pop("lineas", []), estilo=kw.pop("estilo", "normal"),
                pie=kw.pop("pie", None), acento=kw.pop("acento", AMBER))
        beats.append(Beat(clave=clave, seccion=seccion, tipo="tarjeta", titulo=titulo,
                          narracion=narracion, imagen=img, **kw))

    add_tarjeta("01-titulo", "Título", "Tutorial", f"{codigo} · {spec['titulo']}",
                f"{codigo}. {spec['titulo']}. Tutorial para {spec['rol']}.",
                lineas=[spec["rol"],
                        "Una sola operación, paso a paso, sin rodeos." if directo
                        else "Una sola operación, explicada y practicada."],
                pie="Vea el video completo antes de practicar.")
    add_tarjeta("02-objetivo", "Objetivo", "Objetivo",
                "Al final de este video podrás…",
                "Al final de este video vas a poder: " + " ".join(spec["objetivo"]),
                lineas=spec["objetivo"])
    if not directo:
        add_tarjeta("03-problema", "Problema", "El problema", spec["gancho"],
                    spec["gancho"], estilo="cita", acento=AMBER,
                    pie="Piense en su turno real mientras mira el ejemplo.")

        act = spec["activacion"]
        img = tarjetas / "04-activacion.png"
        tarjeta_pausa(img, kicker="Piensa", titulo="Pausa y decide",
                      instruccion=act["pregunta"], segundos=act["pausa"],
                      codigo=codigo, acento=AMBER)
        beats.append(Beat(clave="04-activacion", seccion="Activación", tipo="pausa",
                          titulo="Pausa y decide", imagen=img,
                          narracion="Pausa el video y piensa: " + act["pregunta"],
                          pausa_segundos=act["pausa"]))
        add_tarjeta("05-respuesta", "Activación", "Respuesta", act["respuesta"],
                    "La respuesta es: " + act["respuesta"], estilo="cita", acento=GREEN,
                    pie="Si acertaste, el resto del video te confirmará el criterio.")

    if not directo:
        # Demostración completa: el flujo real, sin cortes.
        capa_demo = tarjetas / "capa-demo.png"
        overlay(capa_demo, paso=0, total=len(pasos), titulo="El flujo completo, sin cortes",
                demo=True)
        audios_demo = [(max(0.0, p["t"] - t0), p["narracion"]) for p in pasos]
        beats.append(Beat(clave="06-demo", seccion="Demostración", tipo="clip",
                          titulo="Demostración completa", raw_inicio=t0,
                          raw_base=max(3.0, t_fin - t0), capa=capa_demo,
                          progreso=True, total_progreso=max(3.0, t_fin - t0),
                          audios=audios_demo, narracion=""))

    if directo:
        zooms = spec.get("zooms", [])
        for i, paso in enumerate(pasos):
            siguiente = pasos[i + 1]["t"] if i + 1 < len(pasos) else raw_dur
            inicio_seg = max(0.0, paso["t"] - 0.7)
            fin_seg = min(raw_dur, siguiente - 0.15)
            if fin_seg - inicio_seg < 2.5:
                fin_seg = min(raw_dur, inicio_seg + 2.5)
            capa = tarjetas / f"capa-flujo-{i + 1:02d}.png"
            titulos = spec.get("titulos_desglose", [])
            rotulo = (titulos[i] if i < len(titulos) else paso["titulo"])
            overlay(capa, paso=i + 1, total=len(pasos), titulo=rotulo)
            objetivo = zooms[i] if i < len(zooms) else None
            crop_z = resalte_z = None
            if objetivo:
                crop_z = calcular_crop(objetivo)
                resalte_z = tarjetas / f"resalte-{i + 1:02d}.png"
                dibujar_resalte(resalte_z, crop_z, objetivo)
            beats.append(Beat(clave=f"06-flujo-{i + 1:02d}", seccion="Flujo",
                              tipo="clip", titulo=rotulo, raw_inicio=inicio_seg,
                              raw_base=max(2.5, fin_seg - inicio_seg), capa=capa,
                              zoom_crop=crop_z, resalte=resalte_z,
                              narracion=(spec["desglose"][i] if i < len(spec["desglose"])
                                         else paso["narracion"])))
    else:
        # Desglose paso a paso, con repetición deliberada y explicación del porqué.
        # Con --sin-desglose se omite: el flujo se muestra una sola vez, narrado
        # por los audios_demo de cada paso.
        for i, paso in enumerate(pasos if not sin_desglose else []):
            siguiente = pasos[i + 1]["t"] if i + 1 < len(pasos) else raw_dur
            inicio = max(0.0, paso["t"] - 0.7)
            fin = min(raw_dur, siguiente - 0.15)
            if fin - inicio < 2.5:
                fin = min(raw_dur, inicio + 2.5)
            capa = tarjetas / f"capa-paso-{i + 1:02d}.png"
            titulos = spec.get("titulos_desglose", [])
            rotulo = (titulos[i] if i < len(titulos) else paso["titulo"])
            overlay(capa, paso=i + 1, total=len(pasos), titulo=rotulo)
            beats.append(Beat(clave=f"07-desglose-{i + 1:02d}", seccion="Desglose",
                              tipo="clip", titulo=rotulo, raw_inicio=inicio,
                              raw_base=max(2.5, fin - inicio), capa=capa,
                              narracion=(spec["desglose"][i] if i < len(spec["desglose"])
                                         else paso["narracion"])))

    add_tarjeta("08-error", "Error frecuente", "Error frecuente", spec["error"],
                "Ojo con este error: " + spec["error"], estilo="cita", acento=RED,
                pie="Si lo detecta a tiempo, corrija antes de despachar.")

    for j, extra in enumerate(spec.get("extras", []), start=1):
        narr = extra.get("narracion") or (extra["titulo"] + ". " + " ".join(extra["lineas"]))
        add_tarjeta(f"08b-extra-{j}", extra.get("kicker", "Verificación"),
                    extra.get("kicker", "Verificación"), extra["titulo"], narr,
                    lineas=extra["lineas"], pie=extra.get("pie"),
                    acento=extra.get("acento", TEAL))

    if not directo:
        pr = spec["practica"]
        add_tarjeta("09-practica", "Práctica guiada", "Ahora hazlo tú",
                    "Práctica guiada", pr["instruccion"], lineas=[pr["instruccion"]],
                    pie="Tenga la aplicación abierta antes de continuar.")
        img = tarjetas / "10-pausa-practica.png"
        tarjeta_pausa(img, kicker="Práctica guiada", titulo="Hazlo ahora",
                      instruccion="Realiza la operación en tu equipo. El video espera.",
                      segundos=pr["pausa"], codigo=codigo, acento=TEAL)
        beats.append(Beat(clave="10-pausa-practica", seccion="Práctica guiada", tipo="pausa",
                          titulo="Hazlo ahora", imagen=img,
                          narracion="Pausa el video. Tienes treinta segundos para hacerlo en tu equipo.",
                          pausa_segundos=pr["pausa"]))
        add_tarjeta("11-resultado", "Práctica guiada", "Comprueba",
                    pr["resultado"], pr["resultado"], acento=GREEN,
                    pie="Si no coincide, repita el desglose antes de seguir.")

        q = spec["prueba"]
        add_tarjeta("12-prueba", "Prueba", "Prueba de transferencia", q["pregunta"],
                    q["pregunta"] + " " + " ".join(q["opciones"]), estilo="prueba",
                    lineas=q["opciones"], pie="Elija una opción antes de continuar.")
        img = tarjetas / "13-pausa-prueba.png"
        tarjeta_pausa(img, kicker="Prueba", titulo="Elige una opción",
                      instruccion="Pausa el video y decide. Después verás la respuesta.",
                      segundos=5, codigo=codigo, acento=AMBER)
        beats.append(Beat(clave="13-pausa-prueba", seccion="Prueba", tipo="pausa",
                          titulo="Elige una opción", imagen=img,
                          narracion="Pausa el video y elige. Tienes cinco segundos.",
                          pausa_segundos=5))
        respuesta_limpia = q["respuesta"].rstrip(". ")
        add_tarjeta("14-respuesta-prueba", "Prueba", "Respuesta correcta", q["respuesta"],
                    "La respuesta correcta es " + respuesta_limpia + ". " + q["explicacion"],
                    lineas=[q["explicacion"]], acento=GREEN,
                    pie="Aplique el mismo criterio en su próximo turno.")

    if not directo:
        add_tarjeta("15-resumen", "Resumen", "Resumen",
                    "Tres reglas para no equivocarte", "Resumen. " + " ".join(spec["resumen"]),
                    estilo="resumen", lineas=spec["resumen"],
                    pie=f"Siguiente: {spec['siguiente']}")
        add_tarjeta("16-fin", "Cierre", "Fin", f"Has completado {codigo}",
                    f"Has completado {codigo}. " + spec["siguiente"],
                    lineas=(["Aplique el mismo criterio en su próximo turno.", f"Siguiente: {spec['siguiente']}"]
                            if directo else
                            ["Repite la práctica hasta que te salga sin mirar.", f"Siguiente: {spec['siguiente']}"]),
                    acento=TEAL, pie="Guarda este video para consultarlo en el turno.")

    # Genera voz y calcula duración de cada beat antes de renderizar.
    for beat in beats:
        cues: list[tuple[float, str]] = []
        if beat.audios:
            cues = beat.audios
        elif beat.narracion:
            cues = [(0.6, beat.narracion)]
        for offset, texto in cues:
            wav, dur = tts(texto, cache, voz, rate)
            beat.cues.append((offset, dur, texto))
            if dur > 0.3:
                pass
        if beat.tipo == "pausa":
            fin_voz = max((o + d for o, d, _ in beat.cues), default=0.0)
            beat.retardo_pausa = fin_voz
            beat.duracion_video = fin_voz + float(beat.pausa_segundos or 5)
        elif beat.tipo == "tarjeta":
            fin_voz = max((o + d for o, d, _ in beat.cues), default=0.0)
            beat.duracion_video = max(3.2, fin_voz + (0.5 if directo else 1.4))
        else:
            beat.duracion_video = beat.raw_base

    # Para los clips, la voz manda: si no cabe, se congela el último cuadro.
    for beat in beats:
        if beat.tipo != "clip":
            continue
        fin_voz = max((o + d + 0.5 for o, d, _ in beat.cues), default=0.0)
        if fin_voz > beat.duracion_video:
            beat.freeze = fin_voz - beat.duracion_video
            if directo:
                beat.freeze = min(beat.freeze, 3.0)
            beat.progreso = False
        else:
            beat.freeze = 0.0

    # Renderiza cada beat. Un clip cacheado solo se reutiliza si aún cubre su voz:
    # al cambiar la narración, el cache viejo se rehace.
    for beat in beats:
        salida = clips / f"{beat.clave}.mp4"
        fin_voz = max((o + d for o, d, _ in beat.cues), default=0.0)
        if beat.tipo == "pausa":
            requerido = fin_voz + float(beat.pausa_segundos or 5)
        elif beat.tipo == "tarjeta":
            requerido = max(3.2, fin_voz + (0.5 if directo else 1.4))
        else:
            requerido = fin_voz + 0.5
        if salida.exists() and not forzar and duracion(salida) + 0.05 >= requerido:
            beat.video = salida
            beat.duracion_video = duracion(salida)
            continue
        if beat.tipo == "tarjeta":
            render_estatico(beat.imagen, beat.duracion_video, salida)
        elif beat.tipo == "pausa":
            render_pausa(beat.imagen, beat.pausa_segundos or 5, salida,
                         retardo=beat.retardo_pausa, total=beat.duracion_video)
        else:
            render_clip(raw, beat.raw_inicio, beat.raw_base, salida,
                        capa=beat.capa, freeze=beat.freeze,
                        progreso=beat.progreso, total_progreso=beat.total_progreso,
                        zoom_crop=beat.zoom_crop, resalte=beat.resalte)
        beat.video = salida
        beat.duracion_video = duracion(salida)

    return beats


def escribir_srt(beats: list[Beat], salida: Path) -> None:
    def ts(seg: float) -> str:
        ms = int(round(seg * 1000))
        h, ms = divmod(ms, 3600000)
        m, ms = divmod(ms, 60000)
        s, ms = divmod(ms, 1000)
        return f"{h:02d}:{m:02d}:{s:02d},{ms:03d}"

    cues: list[tuple[float, float, str]] = []
    for beat in beats:
        for offset, dur, texto in beat.cues:
            inicio = beat.inicio_linea + offset
            cues.append((inicio, inicio + max(0.9, dur), texto))
    cues.sort(key=lambda c: c[0])
    ajustadas: list[tuple[float, float, str]] = []
    for i, (ini, fin, texto) in enumerate(cues):
        if i + 1 < len(cues) and fin > cues[i + 1][0] - 0.05:
            fin = max(ini + 0.8, cues[i + 1][0] - 0.05)
        ajustadas.append((ini, fin, texto))

    lineas = []
    for i, (ini, fin, texto) in enumerate(ajustadas, start=1):
        envueltas = envolver(ImageDraw.Draw(Image.new("RGB", (10, 10))),
                             texto, fuente(28), 1600)[:2]
        lineas.extend([str(i), f"{ts(ini)} --> {ts(max(fin, ini + 0.8))}",
                       "\n".join(envueltas), ""])
    salida.write_text("\n".join(lineas), encoding="utf-8")


def escribir_guion(codigo: str, spec: dict, beats: list[Beat], salida: Path) -> None:
    lineas = [f"{codigo} — {spec['titulo']}", f"Rol: {spec['rol']}", ""]
    for beat in beats:
        mm, ss = divmod(int(beat.inicio_linea), 60)
        lineas.append(f"[{mm:02d}:{ss:02d}] {beat.seccion} · {beat.titulo} "
                      f"({beat.duracion_video:.1f}s)")
        if beat.cues:
            for _, _, texto in beat.cues:
                lineas.append(f"  Narración: {texto}")
        lineas.append("")
    salida.write_text("\n".join(lineas), encoding="utf-8")


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("codigo")
    ap.add_argument("--voz", default=os.environ.get("VIDEO_VOZ", VOZ_DEFECTO))
    ap.add_argument("--rate", default=os.environ.get("VIDEO_RATE", RATE_DEFECTO))
    ap.add_argument("--forzar", action="store_true")
    ap.add_argument("--salida-dir", default=str(VIDEOS / "pilotos"))
    ap.add_argument("--sufijo", default="-piloto",
                    help="Sufijo del nombre de archivo; vacío para la serie final")
    ap.add_argument("--sin-desglose", action="store_true",
                    help="Solo demostración completa narrada, sin repetir el desglose")
    ap.add_argument("--directo", action="store_true",
                    help="Formato directo: intro breve, flujo único con zoom por paso y resumen, sin preguntas ni pausas")
    args = ap.parse_args()

    codigo = args.codigo.upper()
    archivo = LECCIONES / f"{codigo}.json"
    if not archivo.exists():
        print(f"No existe la lección {archivo}", file=sys.stderr)
        return 2
    spec = json.loads(archivo.read_text(encoding="utf-8"))
    print(f"== {codigo} · {spec['titulo']} · voz {args.voz} ==", flush=True)

    beats = construir(codigo, spec, args.voz, args.rate, args.forzar,
                      sin_desglose=args.sin_desglose, directo=args.directo)
    cursor = 0.0
    for beat in beats:
        beat.inicio_linea = cursor
        cursor += beat.duracion_video
    total = cursor

    work = WORK / codigo
    lista = work / "concat.txt"
    lista.write_text("".join(f"file '{b.video.as_posix()}'\n" for b in beats),
                     encoding="utf-8")
    concat = work / "concat.mp4"
    # Siempre re-codificar al concatenar: el stream-copy con +genpts dejaba
    # DTS duplicados en las uniones de segmento (error "non monotonically
    # increasing dts" al decodificar los crudos WebM de la serie mesonero).
    correr(["ffmpeg", "-y", "-v", "error", "-f", "concat", "-safe", "0",
            "-i", str(lista), "-c:v", "libx264", "-preset", "veryfast",
            "-crf", "20", "-pix_fmt", "yuv420p", "-fps_mode", "cfr",
            "-r", str(FPS), "-an", str(concat)],
           descripcion="concatenando video (re-codificado)")

    # Mezcla de voz: cada cue se coloca en su instante absoluto.
    entradas: list[Path] = []
    filtros: list[str] = [f"[0:a]atrim=0:{total:.3f},asetpts=PTS-STARTPTS[a0]"]
    indice = 1
    for beat in beats:
        for offset, _, _ in beat.cues:
            # localizar el wav ya generado por hash
            pass
        for offset, dur, texto in beat.cues:
            if dur <= 0.2:
                continue
            clave = hashlib.sha256(f"{args.voz}|{args.rate}|{texto}".encode()).hexdigest()[:24]
            wav = WORK / codigo / "tts" / f"{clave}.wav"
            entradas.append(wav)
            ms = int(round((beat.inicio_linea + offset) * 1000))
            filtros.append(f"[{indice}:a]adelay={ms}|{ms},apad=whole_dur={total:.3f}"
                           f"[a{indice}]")
            indice += 1

    if entradas:
        partes = "".join(f"[a{i}]" for i in range(indice))
        filtros.append(f"{partes}amix=inputs={indice}:duration=first:normalize=0[mix]")
        filtros.append(f"[mix]loudnorm=I=-16:TP=-1.5:LRA=11,apad=whole_dur={total:.3f}[a]")
        cmd = ["ffmpeg", "-y", "-v", "error", "-f", "lavfi",
               "-i", f"anullsrc=channel_layout=stereo:sample_rate=48000",
               "-t", f"{total:.3f}"]
        for wav in entradas:
            cmd += ["-i", str(wav)]
        cmd += ["-filter_complex", ";".join(filtros), "-map", "[a]",
                "-c:a", "pcm_s16le", "-ar", "48000", str(work / "audio.wav")]
        correr(cmd, descripcion=f"mezclando {len(entradas)} locuciones")
        audio = work / "audio.wav"
    else:
        audio = None

    salida_dir = Path(args.salida_dir)
    salida_dir.mkdir(parents=True, exist_ok=True)
    base = f"{codigo}-{spec['slug']}{args.sufijo}"
    final = salida_dir / f"{base}.mp4"
    cmd = ["ffmpeg", "-y", "-v", "error", "-i", str(concat)]
    if audio:
        cmd += ["-i", str(audio)]
    cmd += ["-map", "0:v"]
    if audio:
        cmd += ["-map", "1:a", "-c:a", "aac", "-b:a", "160k", "-ar", "48000"]
    cmd += ["-c:v", "copy", "-shortest", "-movflags", "+faststart", str(final)]
    correr(cmd, descripcion="empaquetando mp4 final")

    escribir_srt(beats, salida_dir / f"{base}.srt")
    escribir_guion(codigo, spec, beats, salida_dir / f"{base}-guion.txt")
    correr(["ffmpeg", "-y", "-v", "error", "-ss", "1.5", "-i", str(final),
            "-frames:v", "1", "-vf", "scale=640:-1",
            str(salida_dir / f"{base}-poster.jpg")],
           descripcion="portada")

    print(f"LECCION_OK {codigo} -> {final} ({duracion(final):.1f}s, {total:.1f}s timeline)",
          flush=True)
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except KeyboardInterrupt:
        sys.exit(130)
    except Exception as exc:
        print(f"LECCION_FALLO: {type(exc).__name__}: {exc}", file=sys.stderr)
        sys.exit(1)
