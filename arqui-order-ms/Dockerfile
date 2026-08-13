# order-ms — imagen para el modo --docker de start-all.sh (opción B del plan de QA
# de rendimiento: límites reales de cpu/memoria por micro).
#
# Requisito: el jar debe existir en arqui-order-ms-bootstrap/target/. Lo construye
# start-all.sh antes de invocar el build; a mano sería `mvn install -Dmaven.test.skip=true`.

# ---------- STAGE 1: Builder ----------
FROM eclipse-temurin:25-jre-alpine AS builder

WORKDIR /build

COPY arqui-order-ms-bootstrap/target/arqui-order-ms-bootstrap-*.jar app.jar

# Boot 4 ELIMINÓ '-Djarmode=layertools' (estaba deprecado desde 3.3); el reemplazo es
# 'jarmode=tools'. Y su 'extract --layers' produce una estructura DISTINTA a la de Boot 3:
# el jar de la aplicación queda en application/ con un Class-Path relativo a lib/, de modo
# que se arranca con 'java -jar app.jar' y NO con org.springframework.boot.loader.launch.JarLauncher.
# Copiar el patrón antiguo aquí da un contenedor que compila y falla al arrancar.
RUN java -Djarmode=tools -jar app.jar extract --layers --destination extracted

# ---------- STAGE 2: Runtime ----------
FROM eclipse-temurin:25-jre-alpine

LABEL description="Order Service - carrito, checkout, stock, cupones, pagos" \
      version="1.0.0"

RUN adduser -D appuser && \
    apk add --no-cache ca-certificates

WORKDIR /app

ENV SERVER_PORT=8084

# Una capa por tipo de contenido: las dependencias cambian poco y se cachean; el código
# de la aplicación cambia en cada build. En Boot 4 la capa spring-boot-loader va vacía
# (el loader viaja dentro del jar), por eso no se copia.
COPY --from=builder --chown=appuser:appuser /build/extracted/dependencies/ ./
COPY --from=builder --chown=appuser:appuser /build/extracted/snapshot-dependencies/ ./
COPY --from=builder --chown=appuser:appuser /build/extracted/application/ ./

# UseContainerSupport: la JVM respeta el cgroup, así que availableProcessors(), los hilos
# de GC y el pool de virtual threads se calculan sobre el `cpus:` del compose.
# MaxRAMPercentage sí tiene sentido AQUÍ (a diferencia del modo --perf en el host): el
# porcentaje se aplica sobre el mem_limit del contenedor, no sobre los 32 GB de la máquina.
ENV JAVA_OPTS="-XX:+UseContainerSupport \
               -XX:InitialRAMPercentage=50 \
               -XX:MaxRAMPercentage=75 \
               -XX:MaxMetaspaceSize=256m \
               -XX:+UseStringDeduplication \
               -XX:+ExitOnOutOfMemoryError"

EXPOSE ${SERVER_PORT}

HEALTHCHECK --interval=30s --timeout=5s --start-period=90s --retries=3 \
    CMD wget -qO- http://localhost:${SERVER_PORT}/actuator/health || exit 1

USER appuser

# exec: la JVM sustituye al shell, así que recibe SIGTERM y apaga con gracia
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
