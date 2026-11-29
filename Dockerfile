# Multi-stage build: compile with the JDK, run on a slim JRE as a non-root user.
FROM eclipse-temurin:17-jdk-jammy AS build
WORKDIR /workspace

# Resolve dependencies first so they are cached between source-only changes.
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
RUN ./gradlew --no-daemon dependencies > /dev/null

COPY src src
RUN ./gradlew --no-daemon bootJar -x test \
    && cp "$(ls build/libs/*.jar | grep -v -- '-plain.jar')" /workspace/app.jar

FROM eclipse-temurin:17-jre-jammy
RUN useradd --system --uid 1001 --no-create-home app
WORKDIR /app
COPY --from=build /workspace/app.jar app.jar
USER app

EXPOSE 8080
# Size the heap from the container memory limit; restart cleanly instead of limping on after OOM.
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
