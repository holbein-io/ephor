FROM --platform=$BUILDPLATFORM eclipse-temurin:25-jdk-alpine@sha256:22edbb1021420ae6e248519d1af07577742314d67d4c60fcbb2e285b7e47fa78 AS build

WORKDIR /workspace

COPY gradlew gradlew
COPY gradle gradle
COPY build.gradle build.gradle
COPY gradle.properties gradle.properties
COPY settings.gradle settings.gradle
COPY api/build.gradle api/build.gradle
# Gradle 9 refuses a settings include without its directory.
COPY dashboard/build.gradle dashboard/build.gradle

RUN chmod +x gradlew && ./gradlew :api:dependencies --no-daemon || true

COPY api/src api/src

RUN ./gradlew :api:bootJar --no-daemon -x test

FROM eclipse-temurin:25-jre-alpine@sha256:69c2a26e9894016e274c880fa542956d005b3755f84db765145185e87405bd89

RUN addgroup -S app && adduser -S app -G app

WORKDIR /app

COPY --from=build /workspace/api/build/libs/*.jar app.jar

RUN chown -R app:app /app
USER app

# Compact object headers shrink the heap; the heap limit follows the container's memory.
ENV JAVA_TOOL_OPTIONS="-XX:+UseCompactObjectHeaders -XX:MaxRAMPercentage=75"

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "app.jar"]
