# Build:  docker build -t protocol-service .
# Run:    docker run --rm -p 8080:8080 protocol-service
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /src
COPY . .
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -DskipTests package

FROM eclipse-temurin:17-jre
RUN useradd --system --uid 10001 app
USER 10001
WORKDIR /app
COPY --from=build /src/protocol-service/target/protocol-service-*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
