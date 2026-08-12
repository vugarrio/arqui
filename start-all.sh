#!/usr/bin/env bash
# ================================================================
# Arranque de desarrollo: micros + web SIN contenedores.
# Todos los servicios comparten UNA ventana de Terminal.app, cada uno en su PESTAÑA:
#   - logs en vivo en la pestaña (y copia en .logs/<servicio>.log)
#   - Ctrl+C en esa pestaña cancela SOLO ese servicio
#   - abrir pestañas necesita permiso de Accesibilidad para Terminal (macOS lo pide
#     la primera vez; si se deniega, el script avisa y cae a una ventana por servicio)
#
# La infraestructura (postgres, redis, redisinsight, mailpit, kafka, kafka-ui) y el backend
# de observabilidad (lgtm: Grafana+Loki+Tempo+Prometheus, plan
# docs/plans/2026-07-12-observabilidad-lgtm.md) sí van en Docker: si no está
# levantada, este script la arranca automáticamente.
#
# Servicios:
#   gateway          :8080  (Java 25, punto único de entrada /api/**)
#   user-ms          :8081  (Java 21)
#   notification-ms  :8082  (Java 25)
#   catalog-ms       :8083  (Java 25, gRPC :9090)
#   product-ms       :8085  (Java 25, Boot 4)
#   order-ms         :8084  (Java 25, Boot 4)
#   billing-ms       :8086  (Java 25, Boot 4, facturación fase 4)
#   web (Vite)       :5174
#   cms (Vite)       :5175
#
# Al final abre en el navegador la web y los Swagger de los micros
# que hayan arrancado bien; si alguno falla, muestra su error.
# ================================================================
set -uo pipefail

WORKSPACE_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
LOGS_DIR="$WORKSPACE_DIR/.logs"
mkdir -p "$LOGS_DIR"

JAVA21=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home
JAVA25=/Library/Java/JavaVirtualMachines/temurin-25.jdk/Contents/Home

BOLD=$(tput bold 2>/dev/null || true); RESET=$(tput sgr0 2>/dev/null || true)
GREEN=$(tput setaf 2 2>/dev/null || true); RED=$(tput setaf 1 2>/dev/null || true)

ok()   { echo "  ${GREEN}✓${RESET} $*"; }
fail() { echo "  ${RED}✗${RESET} $*"; }
info() { echo "${BOLD}$*${RESET}"; }

RESULT=0

# ─── 1. Infraestructura (Docker): postgres, redis, mailpit ──────────────────
info "[infra] Levantando infraestructura Docker (idempotente: si ya está, no hace nada)..."
if ! docker compose -f "$WORKSPACE_DIR/docker/docker-compose.yml" up -d > /dev/null 2>&1; then
  fail "No se pudo levantar la infraestructura. ¿Está Docker arrancado?"
  exit 1
fi
printf "  Esperando a PostgreSQL"
for _ in $(seq 1 30); do
  docker exec arqui_postgres pg_isready -U arqui_owner -d userdb > /dev/null 2>&1 && break
  printf "."; sleep 1
done
echo ""
ok "Infraestructura lista (postgres :5432, redis :6379, redisinsight :5540, mailpit :1025/:8025, kafka :9092, kafka-ui :8090)"

# Grafana tarda ~15-25s en su primer arranque. No es bloqueante: los micros
# arrancan igual y los exporters OTLP reintentan solos hasta que esté.
printf "  Esperando a Grafana (lgtm)"
GRAFANA_UP=0
for _ in $(seq 1 30); do
  curl -sf http://localhost:3000/api/health > /dev/null 2>&1 && { GRAFANA_UP=1; break; }
  printf "."; sleep 1
done
echo ""
if [ "$GRAFANA_UP" -eq 1 ]; then
  ok "Observabilidad lista (Grafana :3000, OTLP :4317/:4318)"
else
  fail "Grafana no responde aún en :3000 — los micros arrancan igual; la telemetría se reengancha sola"
fi

# ─── 2. Builds (rápido fallar aquí, con el error a la vista) ─────────────────
build() {
  local name="$1" dir="$2" java_home="$3"
  local log="$LOGS_DIR/build-${name}.log"
  info "[${name}] Compilando..."
  # Quality gates (spotbugs, checkstyle, pmd, jacoco) desactivados: este script
  # es para arrancar en desarrollo, no para validar — eso es trabajo del CI
  #
  # maven.test.skip y NO -DskipTests: desde Boot 4.1 el plugin de Spring Boot solo
  # reacciona a maven.test.skip para saltarse el procesado AOT de los tests. Con
  # -DskipTests los tests no se ejecutan, pero el AOT de tests sí corre — build más
  # lento sin ningún beneficio. maven.test.skip además ni siquiera los compila.
  if JAVA_HOME="$java_home" mvn -f "$dir/pom.xml" install -Dmaven.test.skip=true -q \
      -Dspotbugs.skip=true -Dcheckstyle.skip=true -Dpmd.skip=true -Djacoco.skip=true \
      > "$log" 2>&1; then
    ok "Build OK"
  else
    fail "BUILD FALLIDO — últimas líneas de $log:"
    grep -E "ERROR|BUILD FAILURE" "$log" | head -10 | sed 's/^/      /'
    exit 1
  fi
}

# La plataforma va PRIMERO: los micros Boot 4 consumen sus artefactos del repo local
build "arqui-platform"  "$WORKSPACE_DIR/arqui-platform"        "$JAVA25"
build "catalog-ms"      "$WORKSPACE_DIR/arqui-catalog-ms"      "$JAVA25"
build "user-ms"         "$WORKSPACE_DIR/arqui-user-ms"         "$JAVA21"
build "notification-ms" "$WORKSPACE_DIR/arqui-notification-ms" "$JAVA25"
build "product-ms"      "$WORKSPACE_DIR/arqui-product-ms"      "$JAVA25"
build "order-ms"        "$WORKSPACE_DIR/arqui-order-ms"        "$JAVA25"
build "billing-ms"      "$WORKSPACE_DIR/arqui-billing-ms"      "$JAVA25"
build "gateway"         "$WORKSPACE_DIR/arqui-gateway"         "$JAVA25"

if [ ! -d "$WORKSPACE_DIR/arqui-web/node_modules" ]; then
  info "[web] node_modules no existe. Ejecutando npm install..."
  (cd "$WORKSPACE_DIR/arqui-web" && npm install --silent) || { fail "npm install falló"; exit 1; }
fi

# ─── 3. Lanzar cada servicio en una pestaña de una ventana de Terminal ───────

# Si el puerto está ocupado, muestra quién lo ocupa y cómo liberarlo
port_free() {
  local name="$1" port="$2"
  local pids
  pids=$(lsof -ti tcp:"$port" -sTCP:LISTEN 2>/dev/null | tr '\n' ' ')
  if [ -n "$pids" ]; then
    fail "${name}: el puerto :${port} ya está ocupado por:"
    lsof -i tcp:"$port" -sTCP:LISTEN -P 2>/dev/null | tail -n +2 \
      | awk '{print "      PID "$2"  ("$1")"}' | sort -u
    echo "      Libéralo con:  kill ${pids}"
    return 1
  fi
}

# Todos los servicios comparten UNA ventana; cada uno en su pestaña. La 1ª pestaña
# crea la ventana (guardamos su id); las siguientes abren pestaña nueva con Cmd+T
# (System Events) sobre ESA ventana y ejecutan ahí.
#
# El título de cada pestaña se fija con `custom title` (AppleScript) al NOMBRE del
# servicio, para leer de un vistazo a quién pertenece en la barra de pestañas — en
# vez del comando mvn/npm en curso (el escape \e]1;<name>\a no gana esa batalla si
# el perfil de Terminal muestra la actividad del proceso).
#
# El título se fija sobre la REFERENCIA de pestaña que devuelve `do script`, en la
# misma transacción AppleScript que la lanza. Antes se calculaba su índice con
# `count of tabs` y se aplicaba diferido (sleep 2.5 en background), y de ahí venían
# los títulos que salían solo "en algunas": ese índice asume que la pestaña nueva es
# siempre la última de ESA ventana, y deja de ser cierto en dos casos reales — si el
# Cmd+T no llegó a crear la pestaña (delay corto bajo carga, `do script` reutiliza la
# actual y el conteo no sube) o si el foco cambió de ventana mientras arrancaba (el
# `front window` deja de ser el nuestro). En ambos el título se escribía en la pestaña
# equivocada, y con el osascript silenciado (2>/dev/null) el fallo no se veía.
# La referencia no tiene ese problema: apunta a donde el proceso corre de verdad.
#
# El servicio corre en la pestaña (tee duplica el log a .logs/ para diagnóstico);
# Ctrl+C ahí lo cancela. Las { } agrupan el comando: si el cd falla, va también al log.
TERM_WINDOW_ID=""       # id de la ventana compartida (la fija la 1ª pestaña)
TABS_UNAVAILABLE=0      # 1 si Cmd+T falló (sin Accesibilidad) → fallback a ventanas

launch_terminal() {
  local name="$1" cmd="$2"
  local log="$LOGS_DIR/${name}.log"
  : > "$log"   # limpiar log anterior
  local run="echo '═══ ${name} ═══  (Ctrl+C para detener)'; { ${cmd}; } 2>&1 | tee '${log}'"

  # Primera pestaña, o fallback: ventana nueva (en fallback, cada servicio es su ventana)
  if [ -z "$TERM_WINDOW_ID" ] || [ "$TABS_UNAVAILABLE" -eq 1 ]; then
    local wid
    wid=$(osascript 2>/dev/null <<EOF
tell application "Terminal"
  activate
  set theTab to do script "${run}"
  set custom title of theTab to "${name}"
  return id of front window
end tell
EOF
)
    # En fallback cada servicio es su propia ventana: no se comparte id.
    if [ "$TABS_UNAVAILABLE" -ne 1 ]; then
      TERM_WINDOW_ID="$wid"
    fi
    return
  fi

  # Pestaña nueva en la ventana compartida: seleccionarla, Cmd+T y ejecutar ahí.
  # Los delay dan margen a que la pestaña nueva exista antes del "do script".
  # El título se fija sobre la pestaña que devuelve `do script` — no sobre un índice
  # calculado — y en la misma transacción, así no hay ventana de carrera. Su stderr va
  # a un fichero para distinguir "sin Accesibilidad" (keystroke falla) de un arranque OK.
  local saerr="$LOGS_DIR/.sa-err" ok
  ok=$(osascript 2>"$saerr" <<EOF
tell application "Terminal"
  activate
  set index of window id ${TERM_WINDOW_ID} to 1
end tell
delay 0.2
tell application "System Events" to keystroke "t" using command down
delay 0.4
tell application "Terminal"
  set theTab to do script "${run}" in front window
  set custom title of theTab to "${name}"
  return "ok"
end tell
EOF
)
  local err; err=$(cat "$saerr" 2>/dev/null); rm -f "$saerr"

  # Sin permiso de Accesibilidad el keystroke falla: avisar UNA vez y, a partir de
  # aquí, abrir una ventana por servicio (mejor eso que no arrancar).
  if [ -n "$err" ] || [ "$ok" != "ok" ]; then
    TABS_UNAVAILABLE=1
    fail "No pude abrir la pestaña de ${name} (¿falta permiso de Accesibilidad para Terminal?)."
    echo "      Actívalo en Ajustes → Privacidad y seguridad → Accesibilidad → Terminal"
    echo "      y reejecuta; mientras, este servicio y los siguientes van en su propia ventana."
    launch_terminal "$name" "$cmd"   # reintento: caerá por la rama de ventana nueva
    return
  fi
}

# launch <name> <port> <cmd> → solo lanza si el puerto está libre
LAUNCHED=""
launch() {
  local name="$1" port="$2" cmd="$3"
  if port_free "$name" "$port"; then
    launch_terminal "$name" "$cmd"
    LAUNCHED="$LAUNCHED $name"
    sleep 1   # margen para que Terminal procese cada do script en su ventana
  else
    RESULT=1
  fi
}

info ""
info "Abriendo una ventana de Terminal con una pestaña por servicio..."

launch "user-ms" 8081 \
  "cd '$WORKSPACE_DIR/arqui-user-ms/arqui-user-ms-bootstrap' && JAVA_HOME='$JAVA21' mvn spring-boot:run"

launch "gateway" 8080 \
  "cd '$WORKSPACE_DIR/arqui-gateway' && JAVA_HOME='$JAVA25' mvn spring-boot:run"

launch "notification-ms" 8082 \
  "cd '$WORKSPACE_DIR/arqui-notification-ms/arqui-notification-ms-bootstrap' && JAVA_HOME='$JAVA25' mvn spring-boot:run"

launch "catalog-ms" 8083 \
  "cd '$WORKSPACE_DIR/arqui-catalog-ms/catalog-bootstrap' && JAVA_HOME='$JAVA25' mvn spring-boot:run"

launch "product-ms" 8085 \
  "cd '$WORKSPACE_DIR/arqui-product-ms/arqui-product-ms-bootstrap' && JAVA_HOME='$JAVA25' mvn spring-boot:run"

launch "order-ms" 8084 \
  "cd '$WORKSPACE_DIR/arqui-order-ms/arqui-order-ms-bootstrap' && JAVA_HOME='$JAVA25' mvn spring-boot:run"

launch "billing-ms" 8086 \
  "cd '$WORKSPACE_DIR/arqui-billing-ms/arqui-billing-ms-bootstrap' && JAVA_HOME='$JAVA25' mvn spring-boot:run"

# --strictPort: si el 5174 está ocupado Vite falla con error claro
# en lugar de saltar a otro puerto en silencio
launch "web" 5174 \
  "cd '$WORKSPACE_DIR/arqui-web' && npm run dev:web"

launch "cms" 5175 \
  "cd '$WORKSPACE_DIR/arqui-web' && npm run dev:cms"

# ─── 4. Esperar readiness, informar y abrir navegador ────────────────────────
# Devuelve 0 si el health responde antes del timeout; si detecta un fallo en
# el log o se agota el tiempo, muestra el error y devuelve 1.
wait_ready() {
  local name="$1" url="$2" timeout="$3"
  local log="$LOGS_DIR/${name}.log"
  local elapsed=0
  while [ "$elapsed" -lt "$timeout" ]; do
    if curl -sf "$url" > /dev/null 2>&1; then
      return 0
    fi
    if grep -qE "APPLICATION FAILED TO START|BUILD FAILURE|EADDRINUSE|is already in use|npm ERR" "$log" 2>/dev/null; then
      return 1
    fi
    sleep 2; elapsed=$((elapsed + 2))
  done
  return 1
}

show_error() {
  local name="$1"
  local log="$LOGS_DIR/${name}.log"
  fail "${name} NO arrancó — diagnóstico de ${log}:"
  # Primero las causas raíz típicas; si no hay, las últimas líneas con ERROR
  if grep -qE "Port .* was already in use|EADDRINUSE|is already in use" "$log" 2>/dev/null; then
    grep -E "Port .* was already in use|EADDRINUSE|is already in use" "$log" | head -2 | sed 's/^/      /'
  elif grep -q "APPLICATION FAILED TO START" "$log" 2>/dev/null; then
    grep -A 12 "APPLICATION FAILED TO START" "$log" | head -15 | sed 's/^/      /'
  else
    grep -E "ERROR|Caused by|npm ERR" "$log" | tail -8 | sed 's/^/      /'
    [ -s "$log" ] || echo "      (log vacío: el proceso no llegó a escribir)"
  fi
}

info ""
info "Esperando a que los servicios estén listos (los Spring tardan ~20-40s)..."

OPEN_URLS=()

check_service() {
  local name="$1" health="$2" timeout="$3"; shift 3
  case " $LAUNCHED " in
    *" $name "*) ;;
    *) echo "  - ${name} no se lanzó (puerto ocupado, ver arriba)"; return ;;
  esac
  if wait_ready "$name" "$health" "$timeout"; then
    ok "$name listo"
    local u
    for u in "$@"; do echo "      $u"; OPEN_URLS+=("$u"); done
  else
    show_error "$name"
    RESULT=1
  fi
}


check_service "user-ms"         "http://localhost:8081/actuator/health" 120 \
  "http://localhost:8081/swagger-ui/index.html"
check_service "gateway"         "http://localhost:8080/actuator/health" 120
check_service "notification-ms" "http://localhost:8082/actuator/health" 120 \
  "http://localhost:8082/swagger-ui/index.html"
# catalog sirve TODO bajo el context-path /api/v1 (también actuator y swagger)
check_service "catalog-ms"      "http://localhost:8083/api/v1/actuator/health" 150 \
  "http://localhost:8083/api/v1/openapi/ui.html"
check_service "product-ms"      "http://localhost:8085/actuator/health" 120 \
  "http://localhost:8085/swagger-ui/index.html"
check_service "order-ms"        "http://localhost:8084/actuator/health" 120 \
  "http://localhost:8084/swagger-ui/index.html"
check_service "billing-ms"      "http://localhost:8086/actuator/health" 120 \
  "http://localhost:8086/swagger-ui/index.html"
check_service "web"             "http://localhost:5174/" 60 \
  "http://localhost:5174"
check_service "cms"             "http://localhost:5175/" 60 \
  "http://localhost:5175"

# ─── 5. Abrir navegador con lo que haya arrancado bien ───────────────────────
if [ "${#OPEN_URLS[@]}" -gt 0 ]; then
  info ""
  info "Abriendo navegador..."
  for u in "${OPEN_URLS[@]}"; do open "$u"; done
fi

info ""
if [ "$RESULT" -eq 0 ]; then
  ok "Todo arrancado. Cada servicio tiene su pestaña de Terminal (Ctrl+C para pararlo)."
else
  fail "Algún servicio falló (detalle arriba). Los demás siguen corriendo en sus pestañas."
fi
echo "  Logs persistentes en .logs/  ·  Mailpit UI: http://localhost:8025  ·  pgAdmin: http://localhost:5050"
echo "  Kafka UI: http://localhost:8090  ·  RedisInsight: http://localhost:5540  (carrito cart:*, caché y Pub/Sub 'web-notifications' del SSE)"

# ─── 6. Observabilidad (piloto: de momento solo product-ms emite telemetría) ─
info ""
info "Observabilidad — Grafana (usuario anónimo, sin login):"
echo "      Home:     http://localhost:3000"
echo "      Métricas: http://localhost:3000/a/grafana-metricsdrilldown-app   (Prometheus)"
echo "      Trazas:   http://localhost:3000/a/grafana-exploretraces-app      (Tempo)"
echo "      Logs:     http://localhost:3000/a/grafana-lokiexplore-app        (Loki)"
echo "      Explore:  http://localhost:3000/explore   (consultas libres a los 3 datasources)"
echo "      En una traza de Tempo, el botón 'Logs for this span' salta a Loki por traceId."
exit "$RESULT"
