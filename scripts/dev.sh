#!/usr/bin/env bash
# Lance LUM en local : PostgreSQL + RabbitMQ (Docker), les trois services Java et le front Vite.
# Usage : scripts/dev.sh [start|stop|status|backup|restore [dossier]|wipe]   — journaux dans .run/*.log
# Les données vivent dans le volume Docker « pgdata » : elles survivent à stop/start. Les sauvegardes sont dans backups/.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
RUN="$ROOT/.run"
BACKUPS="$ROOT/backups"
COMPOSE="docker compose -f $ROOT/compose.yaml"
mkdir -p "$RUN"

# Charge .env (le crée depuis .env.example au premier lancement) et exporte son contenu aux services.
load_env() {
  if [ ! -f "$ROOT/.env" ]; then
    cp "$ROOT/.env.example" "$ROOT/.env"
    echo "→ .env créé depuis .env.example."
    echo "  Ouvrez-le, choisissez l'e-mail et le mot de passe administrateur, puis relancez : scripts/dev.sh start"
    exit 1
  fi
  set -a
  # shellcheck disable=SC1091
  . "$ROOT/.env"
  set +a
  # Clé de signature des sessions : fichier hors dépôt, réutilisé d'un démarrage à l'autre (voir TokenConfig).
  export LUM_JWT_KEY_FILE="${LUM_JWT_KEY_FILE:-$ROOT/.keys/jwt-key.json}"
  if [ "${LUM_ADMIN_PASSWORD:-}" = "changez-ce-mot-de-passe" ]; then
    echo "⚠ LUM_ADMIN_PASSWORD a encore la valeur de l'exemple : changez-la dans .env AVANT le premier démarrage (elle n'est lue qu'à la création du compte)."
  fi
}

start() {
  load_env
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
  echo "Interface : http://localhost:5173"
}

stop_apps() {
  for s in frontend analysis characters catalog; do
    if [ -f "$RUN/$s.pid" ]; then
      pid="$(cat "$RUN/$s.pid")"
      pkill -P "$pid" 2>/dev/null || true   # processus enfants éventuels
      kill "$pid" 2>/dev/null || true
      rm -f "$RUN/$s.pid"
      echo "$s arrêté"
    fi
  done
}

stop() {
  stop_apps
  $COMPOSE stop
}

status() {
  for p in "catalog 8081" "characters 8082" "analysis 8083"; do
    set -- $p
    printf '%-11s %s\n' "$1" "$(curl -s "http://localhost:$2/actuator/health" || echo indisponible)"
  done
}

# Démarre PostgreSQL seul si nécessaire (sauvegarde, restauration).
ensure_db() {
  $COMPOSE up -d --wait postgres
}

# Sauvegarde complète (les 3 schémas) dans backups/<horodatage><suffixe>/lum.dump ; affiche le dossier créé.
do_backup() {
  local dir="$BACKUPS/$(date +%Y%m%d-%H%M%S)${1:-}"
  mkdir -p "$dir"
  if ! $COMPOSE exec -T postgres pg_dump -U lum -d lum -Fc >"$dir/lum.dump"; then
    rm -rf "$dir"
    echo "Échec de la sauvegarde." >&2
    return 1
  fi
  # Vérifie que l'archive est lisible avant de la déclarer valide.
  if ! $COMPOSE exec -T postgres pg_restore -l <"$dir/lum.dump" >/dev/null; then
    echo "Sauvegarde illisible, conservée pour examen : $dir" >&2
    return 1
  fi
  echo "$dir"
}

backup() {
  ensure_db
  dir="$(do_backup)"
  echo "Sauvegarde créée : $dir ($(du -h "$dir/lum.dump" | cut -f1))"
}

# Demande de taper un mot exact (ou le fournit via LUM_CONFIRM pour les scripts).
confirm_word() {
  local word="$1" prompt="$2" answer
  if [ "${LUM_CONFIRM:-}" = "$word" ]; then return 0; fi
  read -r -p "$prompt (tapez $word pour confirmer) : " answer
  [ "$answer" = "$word" ] || { echo "Annulé."; exit 0; }
}

# Remplace les données actuelles par une sauvegarde (la dernière par défaut). Une sauvegarde de l'état actuel est faite avant.
restore() {
  local src="${1:-}"
  if [ -z "$src" ]; then
    src="$(ls -1d "$BACKUPS"/*/ 2>/dev/null | sort | tail -1 || true)"
    src="${src%/}"
  fi
  [ -n "$src" ] && [ -f "$src/lum.dump" ] || { echo "Aucune sauvegarde trouvée (dossier attendu : $BACKUPS/<horodatage>/lum.dump)." >&2; exit 1; }
  echo "Sauvegarde à restaurer : $src"
  confirm_word RESTAURER "Les données actuelles seront remplacées"
  ensure_db
  stop_apps
  safety="$(do_backup -avant-restauration)"
  echo "État actuel sauvegardé dans : $safety"
  $COMPOSE exec -T postgres pg_restore -U lum -d lum --clean --if-exists --no-owner <"$src/lum.dump"
  echo "Restauration terminée. Relancez : scripts/dev.sh start"
}

# Repart d'une base vide. Destructif : sauvegarde automatique avant, puis confirmation en tapant EFFACER.
wipe() {
  echo "Cette commande efface TOUTES les données locales (volume Docker pgdata)."
  confirm_word EFFACER "Confirmation"
  ensure_db
  safety="$(do_backup -avant-wipe)"
  echo "Sauvegarde automatique : $safety"
  stop
  $COMPOSE down -v
  echo "Données effacées. Relancez : scripts/dev.sh start (le compte administrateur de .env sera recréé)."
}

case "${1:-start}" in
  start) start ;;
  stop) stop ;;
  status) status ;;
  backup) backup ;;
  restore) restore "${2:-}" ;;
  wipe) wipe ;;
  *) echo "Usage : $0 [start|stop|status|backup|restore [dossier]|wipe]"; exit 1 ;;
esac
