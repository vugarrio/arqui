# ---------- STAGE 1: Builder ----------
FROM eclipse-temurin:25-jre-alpine AS builder

WORKDIR /app

COPY arqui-notification-ms-bootstrap/target/arqui-notification-ms-bootstrap-*.jar app.jar

# Boot 4 ELIMINÓ '-Djarmode=layertools' (deprecado desde 3.3, borrado en 4.0): con él el
# build falla con "Unsupported jarmode 'layertools'". El reemplazo es 'jarmode=tools', y
# su 'extract --layers' deja el jar de la aplicación en application/ con Class-Path
# relativo a lib/, así que se arranca con 'java -jar app.jar' y NO con JarLauncher.
RUN java -Djarmode=tools -jar app.jar extract --layers --destination extracted && \
    rm app.jar

# ---------- STAGE 2: Runtime ----------
FROM eclipse-temurin:25-jre-alpine

LABEL description="Notification Service - Hexagonal Architecture" \
      version="1.0.0"

# Create non-root user
RUN adduser -D appuser && \
    apk add --no-cache ca-certificates

WORKDIR /app

ENV SERVER_PORT=8082

# Copy layers from builder - order matters for caching.
# En Boot 4 la capa spring-boot-loader va vacía (el loader viaja dentro del jar).
COPY --from=builder --chown=appuser:appuser /app/extracted/dependencies/ ./
COPY --from=builder --chown=appuser:appuser /app/extracted/snapshot-dependencies/ ./
COPY --from=builder --chown=appuser:appuser /app/extracted/application/ ./

# Set JVM options for container
ENV JAVA_OPTS="-XX:+UseContainerSupport \
               -XX:InitialRAMPercentage=50 \
               -XX:MaxRAMPercentage=75 \
               -XX:MaxMetaspaceSize=256m \
               -XX:+UseStringDeduplication \
               -XX:+ExitOnOutOfMemoryError"

EXPOSE ${SERVER_PORT}

HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
    CMD wget -qO- http://localhost:${SERVER_PORT}/actuator/health || exit 1

USER appuser

# exec replaces the shell with the JVM process so SIGTERM is forwarded correctly (graceful shutdown).
# Boot 4: el jar extraído se lanza directo; JarLauncher ya no aplica a esta estructura.
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
