FROM eclipse-temurin:17-jdk-jammy AS build
WORKDIR /src
COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle ./gradle
COPY gateway ./gateway
COPY core ./core
RUN chmod +x gradlew && ./gradlew --no-daemon :gateway:installDist

FROM eclipse-temurin:17-jre-jammy
WORKDIR /app
COPY --from=build /src/gateway/build/install/gateway /app/gateway
ENV PORT=8080 DB_PATH=/data/gateway.db
VOLUME ["/data"]
EXPOSE 8080
ENTRYPOINT ["/app/gateway/bin/gateway"]
