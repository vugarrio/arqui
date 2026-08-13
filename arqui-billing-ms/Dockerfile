# billing-ms — imagen para el modo --docker de start-all.sh (opción B del plan de QA
# de rendimiento: límites reales de cpu/memoria por micro).
#
# Requisito: el jar debe existir en arqui-billing-ms-bootstrap/target/.

# ---------- STAGE 1: Builder ----------
FROM eclipse-temurin:25-jre-alpine AS builder

WORKDIR /build

COPY arqui-billing-ms-bootstrap/target/arqui-billing-ms-bootstrap-*.jar app.jar

# Boot 4 eliminó 'jarmode=layertools'; el reemplazo es 'jarmode=tools', y su salida se
# arranca con 'java -jar app.jar' (no con JarLauncher). Detalle en arqui-order-ms/Dockerfile.
RUN java -Djarmode=tools -jar app.jar extract --layers --destination extracted

# ---------- STAGE 2: Runtime ----------
FROM eclipse-temurin:25-jre-alpine

LABEL description="Billing Service - factura simplificada inmutable y PDF" \
      version="1.0.0"

RUN adduser -D appuser && \
    apk add --no-cache ca-certificates

WORKDIR /app

ENV SERVER_PORT=8086

COPY --from=builder --chown=appuser:appuser /build/extracted/dependencies/ ./
COPY --from=builder --chown=appuser:appuser /build/extracted/snapshot-dependencies/ ./
COPY --from=builder --chown=appuser:appuser /build/extracted/application/ ./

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

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
