#!/usr/bin/env bash
# Lance LUM en local : PostgreSQL + RabbitMQ (Docker), les trois services Java et le front Vite.
# Usage : scripts/dev.sh [start|stop|status|reset]   — journaux dans .run/*.log
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
RUN="$ROOT/.run"
mkdir -p "$RUN"

start() {
  docker compose -f "$ROOT/compose.yaml" up -d --wait
  if [ ! -f "$ROOT/services/catalog/target/catalog.jar" ] || [ "${REBUILD:-0}" = 1 ]; then
    (cd "$ROOT/services" && mvn -q -DskipTests install)
  fi
  for s in catalog characters analysis; do
    if [ -f "$RUN/$s.pid" ] && kill -0 "$(cat "$RUN/$s.pid")" 2>/dev/null; then
      echo "$s déjà lancé"
      continue
    fi
    nohup java -jar "$ROOT/services/$s/target/$s.jar" >"$RUN/$s.log" 2>&1 &
    echo $! >"$RUN/$s.pid"
    echo "$s lancé (journal : .run/$s.log)"
  done
  if [ ! -d "$ROOT/frontend/node_modules" ]; then (cd "$ROOT/frontend" && npm install --no-audit --no-fund); fi
  if ! { [ -f "$RUN/frontend.pid" ] && kill -0 "$(cat "$RUN/frontend.pid")" 2>/dev/null; }; then
    # Binaire Vite lancé directement (pas via npx) avec exec : le sous-shell devient le serveur Vite, donc le PID enregistré est le sien
    # et aucun processus intermédiaire ne garde la sortie du terminal ouverte.
    (cd "$ROOT/frontend" && exec nohup ./node_modules/.bin/vite --port 5173 --strictPort) >"$RUN/frontend.log" 2>&1 &
    echo $! >"$RUN/frontend.pid"
  fi
  echo "Attente des sondes de santé…"
  for port in 8081 8082 8083; do
    for _ in $(seq 1 60); do
      curl -sf "http://localhost:$port/actuator/health/readiness" >/dev/null && break
      sleep 1
    done
  done
  status
  echo "Interface : http://localhost:5173  (démo : python3 tools/seed_demo.py)"
}

stop() {
  for s in frontend analysis characters catalog; do
    if [ -f "$RUN/$s.pid" ]; then
      pid="$(cat "$RUN/$s.pid")"
      pkill -P "$pid" 2>/dev/null || true   # processus enfants éventuels
      kill "$pid" 2>/dev/null || true
      rm -f "$RUN/$s.pid"
      echo "$s arrêté"
    fi
  done
  docker compose -f "$ROOT/compose.yaml" stop
}

status() {
  for p in "catalog 8081" "characters 8082" "analysis 8083"; do
    set -- $p
    printf '%-11s %s\n' "$1" "$(curl -s "http://localhost:$2/actuator/health" || echo indisponible)"
  done
}

# Repart d'une base vide et recharge la démonstration (efface TOUTES les données locales).
reset() {
  if [ "${YES:-0}" != 1 ]; then
    read -r -p "Effacer toutes les données locales et recharger la démo ? [o/N] " answer
    case "$answer" in o|O|oui|y|Y) ;; *) echo "Annulé."; exit 0 ;; esac
  fi
  stop
  docker compose -f "$ROOT/compose.yaml" down -v
  start
  python3 "$ROOT/tools/seed_demo.py"
}

case "${1:-start}" in
  start) start ;;
  stop) stop ;;
  status) status ;;
  reset) reset ;;
  *) echo "Usage : $0 [start|stop|status|reset]"; exit 1 ;;
esac
