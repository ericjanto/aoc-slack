FROM gradle:8.4-jdk17 AS build
WORKDIR /workspace
COPY build.gradle.kts settings.gradle.kts ./
COPY src ./src
RUN gradle --no-daemon clean test bootJar

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /workspace/build/libs/aoc-slack.jar app.jar
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
