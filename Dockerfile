# Stage 1: Build and test with Gradle and JDK 21
FROM gradle:8.14.3-jdk21 AS build
USER root
WORKDIR /workspace

COPY build.gradle settings.gradle ./
COPY src ./src

RUN gradle --no-daemon test bootJar

# Stage 2: Run only the executable Spring Boot JAR on JRE 21
FROM eclipse-temurin:21-jre AS runtime
WORKDIR /app

COPY --from=build /workspace/build/libs/app.jar ./app.jar

ENV PORT=10000
EXPOSE 10000

USER 10001:10001
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
