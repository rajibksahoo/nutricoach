# Build
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
# Dependencies first, so a source-only change reuses this layer.
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src src
# Tests need Postgres and run in CI, not here.
RUN mvn -B -q package -DskipTests

# Run
FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system app
USER app
COPY --from=build /app/target/nutricoach-*.jar app.jar
# Leave a quarter of the container's memory for non-heap use. The port comes from $PORT (default 8080).
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
