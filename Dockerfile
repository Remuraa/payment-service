# ---- build ----
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -B dependency:go-offline
COPY src ./src
RUN mvn -B package -DskipTests
# ---- runtime ----
FROM eclipse-temurin:25-jre
WORKDIR /app
RUN groupadd --system --gid 999 app && \
    useradd --system --uid 999 --gid app app
COPY --from=build --chown=app:app \
    /app/target/payment-service-*.jar app.jar
USER 999:999
EXPOSE 8082
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
