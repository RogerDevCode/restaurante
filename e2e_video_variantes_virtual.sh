#!/usr/bin/env bash
#
# e2e_video_variantes_virtual.sh — Graba el video real (960x540) con voz
# Santiago (edge-tts es-CL-LorenzoNeural) en Xvfb :99 usando e2e_dia_completo_virtual.sh.
set -euo pipefail

cd "$(dirname "$0")"
ROOT="$(pwd)"
SALIDA_MP4="${1:-$ROOT/videos/serie-2026/V2-modal-unificado-variantes.mp4}"

VIDEO_SALIDA_MP4="$SALIDA_MP4" ./e2e_dia_completo_virtual.sh Vista.VideoVariantesUnificadoE2EVirtual

ffprobe -v error -show_entries format=duration,size -show_entries stream=codec_name,width,height \
    -of default=noprint_wrappers=1 "$SALIDA_MP4"
echo "VIDEO_VARIANTES_FINAL_OK: $SALIDA_MP4"
