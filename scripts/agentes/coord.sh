#!/usr/bin/env bash
# coord.sh — Coordinación de agentes LLM concurrentes en el repositorio Restaurante 2026.
#
# Estado compartido entre TODOS los worktrees en <git-common-dir>/coord (no versionado).
# Claims de edición con lease + heartbeat; locks de recursos singleton con flock (se liberan solos).
set -euo pipefail

COORD_DIR="${COORD_DIR:-}"
if [ -z "$COORD_DIR" ]; then
  if dir_comun=$(git rev-parse --path-format=absolute --git-common-dir 2>/dev/null); then
    COORD_DIR="$dir_comun/coord"
  else
    echo "coord.sh: ejecutar dentro del repositorio git" >&2
    exit 2
  fi
fi
CLAIMS_DIR="$COORD_DIR/claims"
LOCKS_DIR="$COORD_DIR/resource-locks"
MUTEX="$COORD_DIR/mutex.lock"
TTL_DEFECTO="${COORD_TTL_DEFECTO:-1800}"
shopt -s nullglob

mkdir -p "$CLAIMS_DIR" "$LOCKS_DIR"

uso() {
  cat <<'EOF'
Uso: coord.sh <comando> [opciones]

  status
      Lista claims activos, worktrees y estado de recursos bloqueados.

  claim --task "<descripción>" --paths "a,b,dir/" [--owner X] [--ttl 1800]
        [--branch rama] [--notes "..." ]
      Registra un claim atómico. Falla (exit 1) si otro owner tiene un claim
      activo solapado. Imprime el id del claim por stdout (sin ruido).

  heartbeat <id>          Renueva el lease del claim.
  release <id> | release --owner <owner>
                          Libera un claim (o todos los de un owner).

  check --owner <owner> <ruta>...
                          Verifica rutas contra claims ajenos (exit 1 si hay conflicto).

  check-staged --owner <owner>
                          Verifica lo staged en git (lo usa .githooks/pre-commit).

  with-lock <recurso> -- <comando...>
                          Ejecuta el comando con flock exclusivo del recurso
                          (BD 3307, xvfb-99, puerto-49200, empaquetado, graphify...).
                          Espera COORD_LOCK_WAIT segundos (por defecto 300).

  resources               Lista recursos y si están libres/ocupados.

Variables: COORD_OWNER (nombre único del agente), COORD_DIR, COORD_LOCK_WAIT,
           COORD_TTL_DEFECTO, COORD_PID (PID que representa al agente).
EOF
}

fallo() { echo "coord.sh: $*" >&2; exit 2; }

validar_owner() {
  case "$1" in
    ''|*[!A-Za-z0-9._-]*) fallo "owner inválido: '$1' (use [A-Za-z0-9._-])" ;;
  esac
}

valor_campo() {
  local f=$1 k=$2 v=""
  v=$(grep -m1 "^${k}=" "$f" 2>/dev/null | cut -d= -f2- || true)
  printf '%s' "$v"
}

escribir_claim() {
  local f=$1 id=$2 owner=$3 task=$4 branch=$5 worktree=$6 pid=$7 ttl=$8
  shift 8
  local paths="$1" notes="$2" ahora
  ahora=$(date +%s)
  local tmp="${f}.tmp.$$"
  {
    printf 'id=%s\n' "$id"
    printf 'owner=%s\n' "$owner"
    printf 'task=%s\n' "$task"
    printf 'branch=%s\n' "$branch"
    printf 'worktree=%s\n' "$worktree"
    printf 'pid=%s\n' "$pid"
    printf 'started=%s\n' "$ahora"
    printf 'heartbeat=%s\n' "$ahora"
    printf 'ttl=%s\n' "$ttl"
    printf 'paths=%s\n' "$paths"
    printf 'notes=%s\n' "$notes"
  } > "$tmp"
  mv -f "$tmp" "$f"
}

tomar_mutex() {
  exec 9>"$MUTEX"
  if ! flock -w 30 9; then
    fallo "no se pudo obtener el mutex de coordinación ($MUTEX) en 30s"
  fi
}

claim_vigente() {
  local f=$1 hb ttl pid ahora edad
  hb=$(valor_campo "$f" heartbeat)
  ttl=$(valor_campo "$f" ttl)
  pid=$(valor_campo "$f" pid)
  [ -n "$hb" ] && [ -n "$ttl" ] || return 1
  ahora=$(date +%s)
  edad=$((ahora - hb))
  [ "$edad" -le "$ttl" ] && return 0
  if [ "$edad" -gt $((ttl * 2)) ]; then return 1; fi
  if [ -n "$pid" ] && ! kill -0 "$pid" 2>/dev/null; then return 1; fi
  return 0
}

limpiar_expirados() {
  local f id owner
  for f in "$CLAIMS_DIR"/*.claim; do
    if ! claim_vigente "$f"; then
      id=$(valor_campo "$f" id)
      owner=$(valor_campo "$f" owner)
      rm -f "$f"
      echo "coord: claim vencido liberado: ${id:-?} (owner=${owner:-?})" >&2
    fi
  done
}

solapa_ruta() {
  local a=${1#./} b=${2#./}
  [ -z "$a" ] || [ -z "$b" ] && return 1
  [ "$a" = "$b" ] && return 0
  [[ "$a" == "$b"/* ]] && return 0
  [[ "$b" == "$a"/* ]] && return 0
  # globs: el patrón puede venir en a o en b
  # shellcheck disable=SC2053
  [[ "$a" == $b ]] && return 0
  # shellcheck disable=SC2053
  [[ "$b" == $a ]] && return 0
  return 1
}

claims_solapados() {
  local owner_nuevo=$1 rutas_nuevas=$2 f id owner task rutas_viejas cp np
  local IFS=','
  local nuevas=() viejas=()
  read -r -a nuevas <<< "$rutas_nuevas"
  for f in "$CLAIMS_DIR"/*.claim; do
    claim_vigente "$f" || continue
    owner=$(valor_campo "$f" owner)
    [ "$owner" = "$owner_nuevo" ] && continue
    rutas_viejas=$(valor_campo "$f" paths)
    read -r -a viejas <<< "$rutas_viejas"
    for cp in "${viejas[@]}"; do
      for np in "${nuevas[@]}"; do
        if solapa_ruta "$cp" "$np"; then
          id=$(valor_campo "$f" id)
          task=$(valor_campo "$f" task)
          echo "conflicto: '${np}' se solapa con '${cp}' del claim ${id} (owner=${owner}; tarea=${task})" >&2
          return 0
        fi
      done
    done
  done
  return 1
}

cmd_status() {
  tomar_mutex
  limpiar_expirados
  local f id owner task branch paths hb ttl ahora quedan
  echo "Worktrees:"
  git worktree list 2>/dev/null | sed 's/^/  /' || true
  echo "Claims activos:"
  local hay=0
  for f in "$CLAIMS_DIR"/*.claim; do
    hay=1
    id=$(valor_campo "$f" id)
    owner=$(valor_campo "$f" owner)
    task=$(valor_campo "$f" task)
    branch=$(valor_campo "$f" branch)
    paths=$(valor_campo "$f" paths)
    hb=$(valor_campo "$f" heartbeat)
    ttl=$(valor_campo "$f" ttl)
    ahora=$(date +%s)
    quedan=$((ttl - (ahora - hb)))
    echo "  - ${id} owner=${owner} rama=${branch} vence_en=${quedan}s"
    echo "    tarea: ${task}"
    echo "    rutas: ${paths}"
    echo "    worktree: $(valor_campo "$f" worktree)"
  done
  [ "$hay" -eq 1 ] || echo "  (ninguno)"
  cmd_resources
}

cmd_resources() {
  local lf nombre estado
  echo "Recursos (flock):"
  local hay=0
  for lf in "$LOCKS_DIR"/*.lock; do
    hay=1
    nombre=${lf##*/}
    nombre=${nombre%.lock}
    if ( exec 8>"$lf"; flock -n 8 ) 2>/dev/null; then
      estado=libre
    else
      estado=OCUPADO
    fi
    echo "  - ${nombre}: ${estado}"
  done
  [ "$hay" -eq 1 ] || echo "  (ninguno)"
}

cmd_claim() {
  local owner="${COORD_OWNER:-$(id -un)}" task="" paths="" ttl="$TTL_DEFECTO"
  local branch="" notes="" ahora
  while [ $# -gt 0 ]; do
    case "$1" in
      --task) task=${2:-}; shift 2 ;;
      --paths) paths=${2:-}; shift 2 ;;
      --owner) owner=${2:-}; shift 2 ;;
      --ttl) ttl=${2:-}; shift 2 ;;
      --branch) branch=${2:-}; shift 2 ;;
      --notes) notes=${2:-}; shift 2 ;;
      *) fallo "opción desconocida en claim: $1" ;;
    esac
  done
  validar_owner "$owner"
  [ -n "$task" ] || fallo "claim requiere --task"
  [ -n "$paths" ] || fallo "claim requiere --paths"
  case "$ttl" in ''|*[!0-9]*) fallo "--ttl debe ser entero positivo" ;; esac
  [ "$ttl" -gt 0 ] || fallo "--ttl debe ser positivo"
  task=$(printf '%s' "$task" | tr '\n' ' ')
  notes=$(printf '%s' "$notes" | tr '\n' ' ')
  paths=$(printf '%s' "$paths" | tr -d ' ')

  tomar_mutex
  limpiar_expirados
  if conflictos=$(claims_solapados "$owner" "$paths"); then
    [ -n "$conflictos" ] && echo "$conflictos" >&2
    echo "claim rechazado; elija otras rutas o espere/libere el claim ajeno" >&2
    exit 1
  fi
  if [ -z "$branch" ]; then
    branch=$(git branch --show-current 2>/dev/null || true)
  fi
  local worktree pid id f
  worktree=$(git rev-parse --show-toplevel 2>/dev/null || pwd)
  pid="${COORD_PID:-$PPID}"
  ahora=$(date +%s)
  id="${owner}-${ahora}-${RANDOM}"
  f="$CLAIMS_DIR/${id}.claim"
  escribir_claim "$f" "$id" "$owner" "$task" "$branch" "$worktree" "$pid" "$ttl" "$paths" "$notes"
  echo "claim=${id} owner=${owner} rutas=${paths}" >&2
  printf '%s\n' "$id"
}

cmd_release() {
  local id="" owner=""
  while [ $# -gt 0 ]; do
    case "$1" in
      --owner) owner=${2:-}; shift 2 ;;
      *) id=$1; shift ;;
    esac
  done
  tomar_mutex
  limpiar_expirados
  if [ -n "$owner" ]; then
    validar_owner "$owner"
    local f o liberados=0
    for f in "$CLAIMS_DIR"/*.claim; do
      o=$(valor_campo "$f" owner)
      if [ "$o" = "$owner" ]; then
        rm -f "$f"
        liberados=$((liberados + 1))
      fi
    done
    echo "claims liberados de ${owner}: ${liberados}" >&2
    return 0
  fi
  [ -n "$id" ] || fallo "release requiere <id> o --owner <owner>"
  local f="$CLAIMS_DIR/${id}.claim"
  if [ ! -f "$f" ]; then
    echo "coord: claim no encontrado: ${id}" >&2
    exit 1
  fi
  rm -f "$f"
  echo "claim liberado: ${id}" >&2
}

cmd_heartbeat() {
  [ $# -eq 1 ] || fallo "heartbeat requiere <id>"
  local id=$1 f="$CLAIMS_DIR/$1.claim"
  tomar_mutex
  if [ ! -f "$f" ] || ! claim_vigente "$f"; then
    [ -f "$f" ] && rm -f "$f"
    echo "coord: claim inexistente o vencido: ${id}" >&2
    exit 1
  fi
  local ahora tmp
  ahora=$(date +%s)
  tmp="${f}.tmp.$$"
  sed "s/^heartbeat=.*/heartbeat=${ahora}/" "$f" > "$tmp"
  mv -f "$tmp" "$f"
  echo "heartbeat=${id}" >&2
}

cmd_check() {
  local owner="${COORD_OWNER:-}" rutas=()
  while [ $# -gt 0 ]; do
    case "$1" in
      --owner) owner=${2:-}; shift 2 ;;
      *) rutas+=("$1"); shift ;;
    esac
  done
  [ "${#rutas[@]}" -gt 0 ] || fallo "check requiere rutas"
  [ -n "$owner" ] && validar_owner "$owner"
  tomar_mutex
  limpiar_expirados
  local f id cowner task cpaths cp np conflicto=0
  for f in "$CLAIMS_DIR"/*.claim; do
    claim_vigente "$f" || continue
    cowner=$(valor_campo "$f" owner)
    [ "$cowner" = "$owner" ] && continue
    cpaths=$(valor_campo "$f" paths)
    id=$(valor_campo "$f" id)
    task=$(valor_campo "$f" task)
    local IFS=','
    local viejas=()
    read -r -a viejas <<< "$cpaths"
    for cp in "${viejas[@]}"; do
      for np in "${rutas[@]}"; do
        if solapa_ruta "$cp" "$np"; then
          echo "conflicto: '${np}' está en claim ${id} (owner=${cowner:-?}; tarea=${task})" >&2
          conflicto=1
        fi
      done
    done
  done
  return "$conflicto"
}

HOT_FILES=(
  "src/Vista/Sistema.java"
  "src/Modelo/PedidosDao.java"
  "restaurante-backend/src/main/java/com/restaurante/backend/pedidos/RepositorioPedidosJdbc.java"
  "src/infraestructura/MigradorEsquemaJdbc.java"
  "BD.sql"
  "actualizar_bd.sql"
  "db/migrations/actualizar_bd.sql"
  "bitacora-contexto-produccion.md"
  "AGENTS.md"
  "pom.xml"
  "build.xml"
)

es_hot() {
  local r=$1 h
  for h in "${HOT_FILES[@]}"; do
    [ "$r" = "$h" ] && return 0
  done
  return 1
}

cmd_check_staged() {
  local owner="${COORD_OWNER:-}"
  while [ $# -gt 0 ]; do
    case "$1" in
      --owner) owner=${2:-}; shift 2 ;;
      *) fallo "opción desconocida en check-staged: $1" ;;
    esac
  done
  [ -n "$owner" ] && validar_owner "$owner" || owner="__sin_owner__"

  local staged=() r
  while IFS= read -r -d '' r; do
    staged+=("$r")
  done < <(git diff --cached --name-only -z --diff-filter=ACMRD 2>/dev/null || true)
  [ "${#staged[@]}" -gt 0 ] || return 0

  tomar_mutex
  limpiar_expirados

  local f id cowner task cpaths cp np conflicto=0
  for r in "${staged[@]}"; do
    for f in "$CLAIMS_DIR"/*.claim; do
      claim_vigente "$f" || continue
      cowner=$(valor_campo "$f" owner)
      [ "$cowner" = "$owner" ] && continue
      cpaths=$(valor_campo "$f" paths)
      id=$(valor_campo "$f" id)
      task=$(valor_campo "$f" task)
      local IFS=','
      local viejas=()
      read -r -a viejas <<< "$cpaths"
      for cp in "${viejas[@]}"; do
        if solapa_ruta "$cp" "$r"; then
          echo "conflicto: '${r}' staged está en claim ${id} (owner=${cowner:-?}; tarea=${task})" >&2
          conflicto=1
        fi
      done
    done
  done

  # Aviso (no bloqueante) por archivos calientes sin claim propio.
  for r in "${staged[@]}"; do
    if es_hot "$r"; then
      local cubierto=0
      for f in "$CLAIMS_DIR"/*.claim; do
        claim_vigente "$f" || continue
        [ "$(valor_campo "$f" owner)" = "$owner" ] || continue
        cpaths=$(valor_campo "$f" paths)
        local IFS=','
        local propias=()
        read -r -a propias <<< "$cpaths"
        for cp in "${propias[@]}"; do
          if solapa_ruta "$cp" "$r"; then
            cubierto=1
            break 2
          fi
        done
      done
      if [ "$cubierto" -eq 0 ]; then
        echo "aviso: archivo caliente '${r}' sin claim propio de ${owner}" >&2
      fi
    fi
  done
  return "$conflicto"
}

cmd_with_lock() {
  [ $# -ge 3 ] && [ "$2" = "--" ] || fallo "with-lock requiere: <recurso> -- <comando...>"
  local recurso=$1
  shift 2
  case "$recurso" in
    ''|*[!A-Za-z0-9._-]*) fallo "nombre de recurso inválido: '$recurso'" ;;
  esac
  local lockfile="$LOCKS_DIR/${recurso}.lock"
  local espera="${COORD_LOCK_WAIT:-300}"
  exec 8>"$lockfile"
  if ! flock -w "$espera" 8; then
    echo "coord: recurso '${recurso}' ocupado tras ${espera}s; reintente o espere al otro agente" >&2
    exit 75
  fi
  "$@" 8>&-
}

comando=${1:-}
[ $# -gt 0 ] && shift
case "$comando" in
  status) cmd_status ;;
  resources) cmd_resources ;;
  claim) cmd_claim "$@" ;;
  release) cmd_release "$@" ;;
  heartbeat) cmd_heartbeat "$@" ;;
  check) cmd_check "$@" ;;
  check-staged) cmd_check_staged "$@" ;;
  with-lock) cmd_with_lock "$@" ;;
  -h|--help|help|'') uso ;;
  *) echo "coord.sh: comando desconocido: $comando" >&2; uso >&2; exit 2 ;;
esac
