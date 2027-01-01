FROM eclipse-temurin:17-jdk-jammy AS build
WORKDIR /src
COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle ./gradle
COPY gateway ./gateway
COPY core ./core
RUN chmod +x gradlew && ./gradlew --no-daemon :gateway:installDist

FROM eclipse-temurin:17-jre-jammy
WORKDIR /app
RUN useradd --system --uid 10001 --create-home appuser \
    && mkdir -p /data \
    && chown -R appuser:appuser /data /app
COPY --from=build --chown=appuser:appuser /src/gateway/build/install/gateway /app/gateway
ENV PORT=8080 DB_PATH=/data/gateway.db
VOLUME ["/data"]
EXPOSE 8080
USER appuser
HEALTHCHECK --interval=30s --timeout=5s --start-period=15s --retries=3 \
    CMD curl -fsS "http://127.0.0.1:${PORT}/healthz" || exit 1
ENTRYPOINT ["/app/gateway/bin/gateway"]
