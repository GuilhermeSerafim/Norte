FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
COPY src src
RUN mvn --batch-mode --no-transfer-progress verify

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /build/target/norte-api-*.jar /app/norte-api.jar
ENV SERVER_ADDRESS=0.0.0.0
USER 10001:10001
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=55.0", "-jar", "/app/norte-api.jar"]
