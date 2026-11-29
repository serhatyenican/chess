# Docker image for the Spring app (#117). Two stages: the first builds the jar with the JDK, the second runs it with
# only the JRE, so the image holds no Gradle, compiler or source code.

# --- Build stage ---
FROM eclipse-temurin:25-jdk AS build
WORKDIR /workspace

# The wrapper and build files first, then the sources: Docker reuses these layers while only the code changes.
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
COPY src/main src/main

# Tests are CI's job. The cache mount keeps Gradle's downloads (the wrapper distribution and the dependencies) between
# builds on the same machine; it is not part of the image.
RUN --mount=type=cache,target=/root/.gradle ./gradlew --no-daemon bootJar

# Split the jar into layers (dependencies, Spring Boot's loader, our code), so a code change only changes the last
# layer of the runtime image, and a deploy downloads only that.
RUN cp build/libs/*.jar application.jar \
    && java -Djarmode=tools -jar application.jar extract --layers --destination extracted

# --- Runtime stage ---
FROM eclipse-temurin:25-jre

# curl only for the health check below: the base image has neither curl nor wget.
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*

# Run as a non-root user, so a hole in the app doesn't give root in the container.
RUN groupadd --system chess && useradd --system --gid chess --no-create-home chess
WORKDIR /application

# From the least to the most often changed layer.
COPY --from=build /workspace/extracted/dependencies/ ./
COPY --from=build /workspace/extracted/spring-boot-loader/ ./
COPY --from=build /workspace/extracted/snapshot-dependencies/ ./
COPY --from=build /workspace/extracted/application/ ./

USER chess
EXPOSE 8080

# Flyway migrates the database at start-up, so give the app time before failed checks count.
HEALTHCHECK --interval=10s --timeout=3s --start-period=60s --retries=3 \
    CMD curl --fail --silent http://localhost:8080/actuator/health || exit 1

# The heap may use up to half the memory the container sees (the JVM's default is a quarter). On the server's 2 GB
# (ADR 0013) that leaves about 1 GB for the JVM's own memory, Postgres and the system. Set here, so it's easy to tune.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=50", "-jar", "application.jar"]
