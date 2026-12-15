# syntax=docker/dockerfile:1

# ---- build stage: Maven + JDK, produces the fat jar ----
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build

# Dependencies first, so this layer is cached until pom.xml changes.
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
# Tests run in CI (they need Docker for Testcontainers), not inside the image build.
RUN mvn -B -q -DskipTests package && mv target/neraca-*.jar app.jar

# ---- runtime stage: JRE only, non-root ----
FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S neraca && adduser -S neraca -G neraca
WORKDIR /app
COPY --from=build /build/app.jar app.jar
USER neraca
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
